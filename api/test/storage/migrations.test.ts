import { env } from "cloudflare:workers";
import { beforeEach, expect, it } from "vitest";

const CODE = "8412345678905";
const SHA = "a".repeat(64);
const run = (sql: string, ...values: unknown[]) => env.DB.prepare(sql).bind(...values).run();

const product = (barcode: string, at: number | null = null, reason: string | null = null) =>
  run("INSERT INTO product VALUES (?, ?, ?)", barcode, at, reason);

const version = (changes: Record<string, unknown> = {}) => {
  const row = {
    barcode: CODE, number: 1, name: "Pan", brand: "", text: "Harina", reason: "FIRST", reviewer: "Ana", approved_at: 1,
    table_version: "t", contains_state: "NONE_STATED", traces_state: "UNCHECKED", fingerprint: SHA, ...changes,
  };
  return run(`INSERT INTO version (${Object.keys(row).join()}) VALUES (${Object.keys(row).fill("?").join()})`, ...Object.values(row));
};

beforeEach(async () => {
  const last = await env.DB.prepare("SELECT 1 FROM product WHERE barcode = ?").bind(CODE).first();
  if (last) return;
  await product(CODE);
  await version();
});

it("retirar lleva fecha y motivo, o ninguno de los dos", async () => {
  await expect(product("96385074", 1, null)).rejects.toThrow("CHECK");
  await expect(product("96385074", null, "x")).rejects.toThrow("CHECK");
  await expect(product("96385074", 1, "  ")).rejects.toThrow("CHECK");
  await expect(product("123")).rejects.toThrow("CHECK");
  await product("96385074", 1, "ya no se vende");
});

it.each([
  ["nombre vacío", { name: " " }],
  ["texto vacío", { text: "" }],
  ["sin revisor", { reviewer: " " }],
  ["motivo desconocido", { reason: "OTHER" }],
  ["la segunda no es la primera captura", { reason: "FIRST" }],
  ["estado desconocido", { contains_state: "NO" }],
  ["huella no válida", { fingerprint: "abc" }],
])("rechaza una versión: %s", async (_, changes) => {
  await expect(version({ number: 2, reason: "ERROR_FIXED", ...changes })).rejects.toThrow("CHECK");
});

it("el número es siempre el siguiente", async () => {
  await expect(version({ number: 3, reason: "ERROR_FIXED" })).rejects.toThrow("version_gap");
  await expect(version()).rejects.toThrow("version_gap");
  await expect(version({ barcode: "4006381333931" })).rejects.toThrow("FOREIGN KEY");
});

it("lo aprobado no se modifica ni se borra", async () => {
  await run("INSERT INTO version_item VALUES (?, 1, 0, 0, 'Harina', 'harina', 'harina')", CODE);
  await run("INSERT INTO version_allergen VALUES (?, 1, 'CONTAINS', 'GLUTEN')", CODE);
  await run("INSERT INTO version_photo VALUES (?, 1, 1, ?)", CODE, SHA);
  for (const table of ["version", "version_item", "version_allergen", "version_photo"]) {
    await expect(run(`UPDATE ${table} SET number = 9`), table).rejects.toThrow("immutable");
    await expect(run(`DELETE FROM ${table}`), table).rejects.toThrow("immutable");
  }
  await expect(run("DELETE FROM product")).rejects.toThrow("immutable");
});

it("un producto retirado no admite versiones hasta recuperarlo", async () => {
  await run("UPDATE product SET withdrawn_at = 5, withdrawn_reason = 'x' WHERE barcode = ?", CODE);
  await expect(version({ number: 2, reason: "ERROR_FIXED" })).rejects.toThrow("withdrawn");
  await run("UPDATE product SET withdrawn_at = NULL, withdrawn_reason = NULL WHERE barcode = ?", CODE);
});

it("de una a cuatro fotos, y solo alérgenos conocidos", async () => {
  await expect(run("INSERT INTO version_photo VALUES (?, 1, 5, ?)", CODE, SHA)).rejects.toThrow("CHECK");
  await expect(run("INSERT INTO version_photo VALUES (?, 1, 2, 'x')", CODE)).rejects.toThrow("CHECK");
  await expect(run("INSERT INTO version_allergen VALUES (?, 1, 'TRACES', 'WHEAT')", CODE)).rejects.toThrow("CHECK");
  await expect(run("INSERT INTO version_allergen VALUES (?, 1, 'OTHER', 'MILK')", CODE)).rejects.toThrow("CHECK");
});

it("los ingredientes nuevos se numeran sin repetir y no llevan alérgenos", async () => {
  const add = (id: string, kind: string, key: string | null, number: number | null, allergens: string) =>
    run("INSERT INTO ingredient (id, kind, name, key, number, allergens) VALUES (?, ?, 'x', ?, ?, ?)", id, kind, key, number, allergens);
  await add("en:milk", "CATALOG", null, null, "MILK");
  await add("digestapi:1", "NEW", "raro", 1, "");
  await expect(add("digestapi:2", "NEW", "raro", 2, "")).rejects.toThrow("UNIQUE");
  await expect(add("digestapi:1", "NEW", "otro", 1, "")).rejects.toThrow("UNIQUE");
  await expect(add("digestapi:3", "NEW", "otro", 2, "")).rejects.toThrow("CHECK");
  await expect(add("digestapi:2", "NEW", "otro", 2, "MILK")).rejects.toThrow("CHECK");
  await expect(add("digestapi:2", "NEW", null, 2, "")).rejects.toThrow("CHECK");
  await expect(run("DELETE FROM ingredient WHERE kind = 'NEW'")).rejects.toThrow("immutable");
});

it("un sinónimo apunta al catálogo y se lleva sus dudas al borrarse", async () => {
  const add = (key: string, id: string) => run("INSERT INTO synonym VALUES (?, ?, ?, 1)", key, key, id);
  await expect(add("lacto", "digestapi:1")).rejects.toThrow("not_catalog");
  await expect(add("lacto", "en:none")).rejects.toThrow("not_catalog");
  await run("INSERT INTO catalog_name VALUES ('leche', 'Leche', 'en:milk', 1)");
  await expect(add("leche", "en:milk")).rejects.toThrow("already_in_catalog");
  await add("lacto", "en:milk");
  await expect(add("lacto", "en:milk")).rejects.toThrow("UNIQUE");

  await run("INSERT INTO doubt VALUES (?, 1, 'MILK', 'lacto', NULL, NULL)", CODE);
  await expect(run("UPDATE doubt SET reviewer = 'Ana'")).rejects.toThrow("CHECK");
  await run("DELETE FROM synonym WHERE key = 'lacto'");
  expect(await env.DB.prepare("SELECT count(*) AS total FROM doubt").first("total")).toBe(0);
});

it("la versión de la tabla es una sola fila y las claves tienen dos tipos", async () => {
  expect(await env.DB.prepare("SELECT * FROM table_state").all().then((found) => found.results)).toEqual([
    { id: 1, catalog_version: "", revision: 0 },
  ]);
  await expect(run("INSERT INTO table_state VALUES (2, '', 0)")).rejects.toThrow("CHECK");
  await expect(run("INSERT INTO api_key VALUES (?, 'ADMIN', 'x', 1, NULL)", SHA)).rejects.toThrow("CHECK");
  await expect(run("INSERT INTO api_key VALUES ('clave en claro', 'READ', 'x', 1, NULL)")).rejects.toThrow("CHECK");
  await run("INSERT INTO api_key VALUES (?, 'READ', 'x', 1, NULL)", SHA);
});
