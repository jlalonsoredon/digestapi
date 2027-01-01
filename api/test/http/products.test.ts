import { env, exports } from "cloudflare:workers";
import { beforeAll, expect, it } from "vitest";
import { loadCatalog } from "../catalog";
import { barcode, capture, change, content, lookup, read, savePhoto, send } from "../products";
import { request } from "./helpers";

beforeAll(() => loadCatalog());

it("entrega la última versión aprobada, con esta forma exacta", async () => {
  const code = barcode(1);
  await send(code, null, { name: "Antigua" });
  await send(code, 1, {
    brand: "", approvedAt: "2027-01-03T09:30:00.000Z",
    text: "Azúcar (emulgente (lecitina de soja 2 %)), zzz, (1 %)",
    items: [{ text: "Azúcar", level: 0 }, { text: "E322 de soja", level: 1 }, { text: "zzz", level: 0 }, { text: "(1 %)", level: 0 }],
  });
  const { id } = (await env.DB.prepare("SELECT id FROM ingredient WHERE key = 'zzz'").first<{ id: string }>()) ?? { id: "" };
  expect(id).toMatch(/^digestapi:\d+$/u);
  expect(await lookup(code)).toEqual({
    status: 200,
    body: {
      status: "approved",
      barcode: code,
      name: "Galletas",
      brand: null,
      ingredientsText: "Azúcar (emulgente (lecitina de soja 2 %)), zzz, (1 %)",
      ingredients: [
        { text: "Azúcar", level: 0, ingredientId: "en:sugar", recognized: true },
        { text: "E322 de soja", level: 1, ingredientId: "en:soya-lecithin", recognized: true },
        { text: "zzz", level: 0, ingredientId: id, recognized: false },
        { text: "(1 %)", level: 0, ingredientId: null, recognized: false },
      ],
      contains: { state: "listed", allergens: ["SOY"] },
      traces: { state: "unchecked", allergens: [] },
      doubts: [],
      reviewedAt: "2027-01-03T09:30:00.000Z",
      version: 2,
      source: "Digestapi",
    },
  });
});

it("no entrega el alias, las fotos, los motivos ni otras versiones", async () => {
  const code = barcode(2);
  const photo = await savePhoto("secreta");
  await change({ type: "version", barcode: code, baseNumber: null, version: content([photo], { reviewer: "Aliasúnico", name: "Primera" }) });
  await send(code, 1, { reviewer: "Aliasúnico", reason: "LABEL_CHANGED" });
  const active = JSON.stringify((await lookup(code)).body);
  await change({ type: "withdraw", barcode: code, reason: "Motivoúnico", at: "2027-01-02T00:00:00.000Z" });
  const withdrawn = JSON.stringify((await lookup(code)).body);
  for (const hidden of ["Aliasúnico", photo, "photo", "Primera", "LABEL_CHANGED", "Motivoúnico", "reviewer"]) {
    expect(active, hidden).not.toContain(hidden);
    expect(withdrawn, hidden).not.toContain(hidden);
  }
});

it("distingue «no indica ninguno» de «sin comprobar»", async () => {
  const code = barcode(3);
  await send(code, null, { contains: { state: "none_stated", allergens: [] } });
  expect((await lookup(code)).body).toMatchObject({
    contains: { state: "none_stated", allergens: [] }, traces: { state: "unchecked", allergens: [] },
  });
});

it("por revisar: los datos aprobados y, aparte, el alérgeno en duda", async () => {
  const code = barcode(4);
  await send(code);
  await env.DB.batch([
    env.DB.prepare("INSERT INTO synonym VALUES ('zzz', 'Zzz', 'en:milk', 1)"),
    env.DB.prepare("INSERT INTO doubt VALUES (?, 1, 'MILK', 'zzz', NULL, NULL)").bind(code),
  ]);
  const { body } = await lookup(code);
  expect(body).toMatchObject({
    status: "needs_review", name: "Galletas", contains: { state: "listed", allergens: ["SOY"] }, doubts: [{ allergen: "MILK", ingredient: "Zzz" }],
  });
  await env.DB.prepare("UPDATE doubt SET reviewer = 'Ana', checked_at = 1").run();
  expect((await lookup(code)).body).toMatchObject({ status: "approved", doubts: [] });
});

it("un UPC y su EAN-13 son el mismo producto", async () => {
  await send("0012345000065");
  expect((await lookup("012345000065")).body).toMatchObject({ barcode: "0012345000065" });
  expect((await lookup("0012345000065")).body).toMatchObject({ barcode: "0012345000065" });
});

it("no encontrado no se confunde con código no válido ni con petición no válida", async () => {
  expect(await lookup(barcode(999))).toEqual({ status: 404, body: { error: "not_found" } });
  for (const code of ["8412345678906", "2000000000015", "abc"]) {
    expect(await lookup(code), code).toEqual({ status: 400, body: { error: "invalid_barcode" } });
  }
  const call = request("/v1/products/lookup", { key: await read(), body: { code: "x" } });
  const response = await exports.default.fetch(call);
  expect([response.status, await response.json()]).toEqual([400, { error: "invalid_request" }]);
});

it("sin una clave de consulta válida no dice si el producto existe", async () => {
  const code = barcode(5);
  await send(code);
  const ask = async (barcodeAsked: string, key?: string) => {
    const response = await exports.default.fetch(request("/v1/products/lookup", { body: { barcode: barcodeAsked }, ...(key ? { key } : {}) }));
    return [response.status, await response.json()];
  };
  for (const key of [undefined, "falsa", await capture()]) expect(await ask(code, key)).toEqual(await ask(barcode(998), key));
});

it("con la clave de consulta no hay otra forma de llegar a los productos", async () => {
  const key = await read();
  for (const path of ["/v1/products", "/v1/products/list", `/v1/products/${barcode(1)}`]) {
    expect((await exports.default.fetch(request(path, { key }))).status, path).toBe(404);
  }
  expect((await exports.default.fetch(request("/v1/capture/products/lookup", { key, body: { barcode: barcode(1) } }))).status).toBe(403);
  expect((await exports.default.fetch(request("/v1/capture/changes", { key, body: {} }))).status).toBe(403);
});
