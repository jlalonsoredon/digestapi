import { env, exports } from "cloudflare:workers";
import { beforeAll, expect, it } from "vitest";
import { loadCatalog } from "../catalog";
import { newIp, request } from "./helpers";

interface Found {
  id: string;
  name: string;
  names: string[];
  synonyms: string[];
  classified: boolean;
  allergens: { state: string; list: string[] };
}
interface Table {
  tableVersion: string;
  license: string;
  attribution: string;
  synonyms: { name: string; ingredientId: string; formerId?: string }[];
  newIngredients: Found[];
  catalog: Found[];
}

const fetch = (...options: Parameters<typeof request>) => exports.default.fetch(request(...options));
const search = async (body: unknown) => {
  const response = await fetch("/v1/ingredients/search", { body });
  return { status: response.status, body: await response.json<{ tableVersion: string; results: Found[] }>() };
};
const ids = async (body: unknown) => (await search(body)).body.results.map((found) => found.id);
const download = (headers: Record<string, string> = {}) => {
  const call = request("/v1/ingredients/download");
  for (const [name, value] of Object.entries(headers)) call.headers.set(name, value);
  return exports.default.fetch(call);
};

beforeAll(async () => {
  await loadCatalog();
  await env.DB.batch(
    [
      "INSERT INTO ingredient (id, kind, name, key, number, visible) VALUES ('digestapi:1', 'NEW', 'Lecitex', 'lecitex', 1, 0)",
      "INSERT INTO ingredient (id, kind, name, key, number, visible) VALUES ('digestapi:2', 'NEW', 'Extracto raro', 'extracto raro', 2, 1)",
      "INSERT INTO ingredient (id, kind, name, key, number, visible) VALUES ('digestapi:3', 'NEW', 'Azucra', 'azucra', 3, 0)",
      "INSERT INTO synonym VALUES ('lecitex', 'Lecitex', 'en:soya-lecithin', 1)",
      "INSERT INTO synonym VALUES ('sacarosa', 'Sacarosa', 'en:sugar', 1)",
    ].map((sql) => env.DB.prepare(sql)),
  );
});

it("encuentra lo mismo por nombre, por sinónimo y por identificador", async () => {
  const lecithin = {
    id: "en:soya-lecithin", name: "Lecitina de soja", names: ["Lecitina de soja", "E322 de soja"], synonyms: ["Lecitex"],
    classified: true, allergens: { state: "linked", list: ["SOY"] },
  };
  for (const body of [
    { name: "Lecitina de soja" }, { name: "  LECITINA  de SOJA" }, { name: "e322 de soja" }, { name: "lecitex" },
    { name: "Lecitex (2 %)" }, { id: "en:soya-lecithin" },
  ]) {
    expect((await search(body)).body, JSON.stringify(body)).toEqual({
      tableVersion: "v1.1", license: "ODbL-1.0", attribution: expect.stringContaining("Open Food Facts") as string, results: [lecithin],
    });
  }
});

it("no enlaza por parecido", async () => {
  for (const name of ["lecitina", "lecitexa", "soja", "azucre", "***"]) expect(await ids({ name }), name).toEqual([]);
  expect(await ids({ id: "en:SUGAR" })).toEqual([]);
});

it("un nombre de varios ingredientes los devuelve todos, primero el que lo tiene como principal", async () => {
  expect(await ids({ name: "nombre común" })).toEqual(["en:shared-main", "en:shared-other"]);
});

it("no tener alérgenos asociados no es «no contiene», y lo nuevo está sin comprobar", async () => {
  expect((await search({ name: "azúcar" })).body.results[0]?.allergens).toEqual({ state: "none_linked", list: [] });
  expect((await search({ name: "extracto raro" })).body.results).toEqual([
    {
      id: "digestapi:2", name: "Extracto raro", names: ["Extracto raro"], synonyms: [], classified: false,
      allergens: { state: "unchecked", list: [] },
    },
  ]);
});

it("el identificador absorbido por un sinónimo lleva al correcto, y lo retirado no sale", async () => {
  expect(await ids({ id: "digestapi:1" })).toEqual(["en:soya-lecithin"]);
  expect(await ids({ id: "digestapi:3" })).toEqual([]);
  expect(await ids({ name: "azucra" })).toEqual([]);
});

it.each([{}, { name: "a", id: "b" }, { name: 3 }, { name: "x".repeat(501) }, [], "x", null])("petición no válida (%#)", async (body) => {
  expect(await search(body)).toEqual({ status: 400, body: { error: "invalid_request" } });
});

it("un cuerpo que no es JSON, o enorme, tampoco vale", async () => {
  for (const body of ["{", "", JSON.stringify({ name: "a", more: "x".repeat(20_000) })]) {
    const call = new Request("https://example.com/v1/ingredients/search", { method: "POST", body, headers: { "CF-Connecting-IP": newIp() } });
    const response = await exports.default.fetch(call);
    expect([response.status, await response.json()]).toEqual([400, { error: "invalid_request" }]);
  }
});

it("la descarga trae toda la tabla y no dice de qué producto viene nada", async () => {
  const response = await download();
  expect(response.status).toBe(200);
  expect(response.headers.get("Content-Type")).toContain("application/json");
  const table = await response.json<Table>();
  expect(Object.keys(table).sort()).toEqual(["attribution", "catalog", "license", "newIngredients", "synonyms", "tableVersion"]);
  expect(table).toMatchObject({ tableVersion: "v1.1", license: "ODbL-1.0" });
  expect(table.catalog).toHaveLength(6);
  expect(table.synonyms).toEqual([
    { name: "Lecitex", ingredientId: "en:soya-lecithin", formerId: "digestapi:1" },
    { name: "Sacarosa", ingredientId: "en:sugar" },
  ]);
  expect(table.newIngredients.map((found) => found.id)).toEqual(["digestapi:2"]);
});

it("lo descargado coincide con la búsqueda", async () => {
  const table = await (await download()).json<Table>();
  const synonymsOf = (id: string) => table.synonyms.filter((found) => found.ingredientId === id).map((found) => found.name);
  for (const found of [...table.catalog, ...table.newIngredients]) {
    const expected = { ...found, synonyms: synonymsOf(found.id) };
    expect((await search({ id: found.id })).body.results).toEqual([expected]);
    for (const name of [...found.names, ...expected.synonyms]) expect((await search({ name })).body.results).toContainEqual(expected);
  }
});

it("quien ya tiene la última versión no la descarga otra vez", async () => {
  const first = await download();
  const tag = first.headers.get("ETag") ?? "";
  await first.body?.cancel();
  expect(tag).toBe('"v1.1"');
  for (const header of [tag, `W/${tag}`, `"otra", ${tag}`]) {
    const again = await download({ "If-None-Match": header });
    expect([again.status, await again.text(), again.headers.get("ETag")]).toEqual([304, "", tag]);
  }
  await env.DB.prepare("UPDATE table_state SET revision = revision + 1").run();
  const changed = await download({ "If-None-Match": tag });
  expect(changed.status).toBe(200);
  expect((await changed.json<Table>()).tableVersion).toBe("v1.2");
});

it("sin el fichero del catálogo responde con un error, no con una tabla a medias", async () => {
  await env.FILES.delete("tables/catalog-v1.json");
  const response = await download();
  expect([response.status, await response.json()]).toEqual([500, { error: "server_error" }]);
});
