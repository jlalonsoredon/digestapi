import { env } from "cloudflare:workers";
import { expect, it } from "vitest";
import { catalogSql, downloadPart, parseCatalog } from "../../scripts/lib/catalog";
import { findById } from "../../src/storage/ingredients";
import { loadCatalog, TABLE } from "../catalog";

const all = async (sql: string) => (await env.DB.prepare(sql).all()).results;

it("reúne los nombres y los alérgenos de cada ingrediente", () => {
  const { version, ingredients } = parseCatalog(TABLE);
  expect(version).toBe("v1");
  expect(ingredients).toHaveLength(6);
  expect(ingredients[1]).toEqual({
    id: "en:soya-lecithin", name: "Lecitina de soja", names: ["Lecitina de soja", "E322 de soja"], allergens: ["SOY"],
  });
  expect(ingredients[3]).toMatchObject({ name: "Surimi", allergens: ["CRUSTACEANS", "EGG", "FISH"] });
});

it.each([
  ["sin versión", "en:sugar\t1\tAzúcar\t"],
  ["versión vacía", "#version\t"],
  ["campos de menos", "#version\tv\nen:sugar\t1\tAzúcar"],
  ["nombre sin palabras", "#version\tv\nen:sugar\t1\t**\t"],
  ["alérgeno desconocido", "#version\tv\nen:sugar\t1\tAzúcar\tWHEAT"],
  ["sin nombre principal", "#version\tv\nen:sugar\t0\tAzúcar\t"],
  ["dos principales", "#version\tv\nen:sugar\t1\tAzúcar\t\nen:sugar\t1\tSacarosa\t"],
  ["identificador de los nuevos", "#version\tv\ndigestapi:1\t1\tAzúcar\t"],
])("rechaza una tabla mal formada: %s", (_, table) => {
  expect(() => parseCatalog(table)).toThrow("Tabla no válida");
});

it("se puede cargar dos veces sin repetir nada, y cambia la versión", async () => {
  await loadCatalog();
  await loadCatalog();
  expect(await all("SELECT count(*) AS total FROM ingredient")).toEqual([{ total: 6 }]);
  expect(await all("SELECT count(*) AS total FROM catalog_name")).toEqual([{ total: 9 }]);
  expect(await all("SELECT key, name, is_primary FROM catalog_name WHERE ingredient_id = 'en:surimi' ORDER BY key")).toEqual([
    { key: "palitos d mar", name: "Palitos d'mar", is_primary: 0 },
    { key: "surimi", name: "Surimi", is_primary: 1 },
  ]);
  expect(await all("SELECT catalog_version, revision FROM table_state")).toEqual([{ catalog_version: "v1", revision: 2 }]);
});

it("la parte de la descarga distingue «ninguno asociado»", () => {
  const part = JSON.parse(downloadPart(parseCatalog(TABLE))) as unknown[];
  expect(part[0]).toEqual({
    id: "en:sugar", name: "Azúcar", names: ["Azúcar"], classified: true, allergens: { state: "none_linked", list: [] },
  });
  expect(part[1]).toMatchObject({ allergens: { state: "linked", list: ["SOY"] } });
});

it.skipIf(env.TEST_CATALOG === "")("la tabla real entra completa y cada orden cabe en D1", async () => {
  const catalog = parseCatalog(env.TEST_CATALOG);
  expect(catalog.ingredients).toHaveLength(6901);
  const statements = catalogSql(catalog);
  for (const sql of statements) expect(new TextEncoder().encode(sql).length).toBeLessThan(100_000);
  await env.DB.batch(statements.map((sql) => env.DB.prepare(sql)));
  expect(await all("SELECT count(*) AS total FROM ingredient")).toEqual([{ total: 6901 }]);
  expect(await all("SELECT count(*) AS total FROM catalog_name")).toEqual([{ total: 9822 }]);
});

it.skipIf(env.TEST_CATALOG === "")("en la tabla real, cada ingrediente sale igual en la búsqueda y en la descarga", async () => {
  await loadCatalog(env.TEST_CATALOG);
  const part = JSON.parse(downloadPart(parseCatalog(env.TEST_CATALOG))) as { id: string; names: string[] }[];
  const several = part.filter((found) => found.names.length > 2);
  expect(several.length).toBeGreaterThan(100);
  const found = await Promise.all(several.slice(0, 300).map(({ id }) => findById(env.DB, id)));
  expect(found.map(({ results }) => results[0])).toEqual(several.slice(0, 300).map((entry) => ({ ...entry, synonyms: [] })));
});
