import { env, exports } from "cloudflare:workers";
import { beforeEach, expect, it } from "vitest";
import shared from "../../../shared-tests/doubts.json";
import { loadCatalog } from "../catalog";
import { barcode, capture, captureLookup, change, content, lookup, read, savePhoto, send } from "../products";
import { request } from "./helpers";

const AT = "2027-01-05T10:00:00.000Z";
const applied = { status: 200, body: { result: "applied" } };
const items = (...texts: string[]) => ({ items: texts.map((text) => ({ text, level: 0 })) });
const none = { contains: { state: "none_stated", allergens: [] } };

const save = (name: string, ingredientId: string) => change({ type: "synonym", name, ingredientId, at: AT });
const undo = (name: string) => change({ type: "undo_synonym", name });
const check = (code: string, changes: Record<string, unknown> = {}) =>
  change({ type: "check", barcode: code, version: 1, allergen: "MILK", synonym: "lacto", reviewer: "Ana", at: AT, ...changes });
const get = async (path: string, key?: string) => {
  const response = await exports.default.fetch(request(path, { key: key ?? (await capture()) }));
  return { status: response.status, body: await response.json<Record<string, unknown>>() };
};
const search = async (body: unknown) => {
  const response = await exports.default.fetch(request("/v1/ingredients/search", { body }));
  return response.json<{ tableVersion: string; results: { id: string; synonyms: string[] }[] }>();
};
const product = async (code: string) =>
  (await lookup(code)).body as { status: string; doubts: unknown[]; ingredients: { ingredientId: string | null; recognized: boolean }[] };
const revision = () => env.DB.prepare("SELECT revision FROM table_state").first<number>("revision");

// Cada prueba usa nombres y códigos propios; los sinónimos no se quedan de una a otra.
beforeEach(async () => {
  await loadCatalog();
  await env.DB.prepare("DELETE FROM synonym").run();
});

it("un sinónimo vale para todos los productos que lo llevan, sin tocar lo aprobado", async () => {
  const codes = [barcode(1), barcode(2), barcode(3)];
  await send(codes[0] ?? "", null, { ...items("Lacto (2 %)"), ...none });
  await send(codes[1] ?? "", null, { ...items("Azúcar", "polvo de LACTO"), ...none });
  await send(codes[2] ?? "", null, { ...items("lacto"), contains: { state: "listed", allergens: ["MILK"] } });
  const other = barcode(4);
  await send(other, null, { ...items("lactosuero"), ...none });
  const before = await Promise.all(codes.map(async (code) => (await captureLookup(code)).body["versions"]));

  expect(await save("Lacto", "en:milk")).toEqual(applied);

  const doubts = [{ allergen: "MILK", ingredient: "Lacto" }];
  expect(await product(codes[0] ?? "")).toMatchObject({ status: "needs_review", doubts, contains: { state: "none_stated", allergens: [] } });
  expect((await product(codes[0] ?? "")).ingredients).toMatchObject([{ ingredientId: "en:milk", recognized: true }]);
  expect(await product(codes[1] ?? "")).toMatchObject({ status: "needs_review", doubts });
  expect(await product(codes[2] ?? "")).toMatchObject({ status: "approved", doubts: [] });
  expect(await product(other)).toMatchObject({ status: "approved", doubts: [] });
  expect(await Promise.all(codes.map(async (code) => (await captureLookup(code)).body["versions"]))).toEqual(before);
});

it("al deshacerlo vuelve a estar sin clasificar, con su identificador de antes, y se van sus dudas", async () => {
  const code = barcode(10);
  await send(code, null, { ...items("Lacto"), ...none });
  const former = (await product(code)).ingredients[0]?.ingredientId ?? "";
  expect(former).toMatch(/^digestapi:\d+$/u);
  await save("LACTO (3 %)", "en:milk");
  expect((await search({ id: former })).results.map((found) => found.id)).toEqual(["en:milk"]);
  expect((await search({ name: "lacto" })).results).toMatchObject([{ id: "en:milk", synonyms: ["LACTO (3 %)"] }]);

  expect(await undo("lacto")).toEqual(applied);
  expect(await product(code)).toMatchObject({ status: "approved", doubts: [], ingredients: [{ ingredientId: former, recognized: false }] });
  expect((await search({ id: former })).results.map((found) => found.id)).toEqual([former]);
});

it("si el producto llegó con el sinónimo ya guardado, al deshacerlo su ingrediente entra como nuevo", async () => {
  const code = barcode(11);
  await save("Recién", "en:milk");
  await send(code, null, { ...items("Recién (4 %)"), ...none });
  expect(await product(code)).toMatchObject({ status: "needs_review", ingredients: [{ ingredientId: "en:milk" }] });
  await undo("Recién");
  const [item] = (await product(code)).ingredients;
  expect(item).toMatchObject({ recognized: false, ingredientId: expect.stringMatching(/^digestapi:\d+$/u) as string });
  expect((await search({ name: "recién" })).results).toMatchObject([{ id: item?.ingredientId, name: "Recién" }]);
});

it("solo se quitan las dudas que venían de ese sinónimo", async () => {
  const code = barcode(12);
  await send(code, null, { ...items("lacto", "barrita"), ...none });
  await save("Lacto", "en:milk");
  await save("Barrita", "en:surimi");
  expect((await product(code)).doubts).toHaveLength(4);
  await undo("Barrita");
  expect((await product(code)).doubts).toEqual([{ allergen: "MILK", ingredient: "Lacto" }]);
});

it("un sinónimo más largo tapa al corto, y al deshacerlo la duda vuelve", async () => {
  const code = barcode(13);
  await send(code, null, { ...items("polvo de lacto dulce"), ...none });
  await save("Lacto", "en:milk");
  await save("Lacto dulce", "en:sugar");
  expect(await product(code)).toMatchObject({ status: "approved", doubts: [] });
  await undo("Lacto dulce");
  expect(await product(code)).toMatchObject({ status: "needs_review", doubts: [{ allergen: "MILK", ingredient: "Lacto" }] });
});

it("la duda se quita al confirmar que está bien, y solo para esa versión", async () => {
  const code = barcode(14);
  await send(code, null, { ...items("lacto"), ...none });
  await save("Lacto", "en:milk");
  for (const changes of [{ allergen: "SOY" }, { synonym: "otro" }]) {
    expect(await check(code, changes)).toEqual(applied);
    expect((await product(code)).status).toBe("needs_review");
  }
  expect(await check(code)).toEqual(applied);
  expect(await check(code, { reviewer: "Otra" })).toEqual(applied);
  expect(await product(code)).toMatchObject({ status: "approved", doubts: [] });
  expect((await captureLookup(code)).body).toMatchObject({
    doubts: [], checks: [{ version: 1, allergen: "MILK", synonym: "lacto", reviewer: "Ana", at: AT }],
  });
  // Otro sinónimo del mismo producto no reabre lo ya mirado.
  await save("lacto extra", "en:milk");
  expect((await product(code)).status).toBe("approved");

  await send(code, 1, { ...items("lacto"), ...none });
  expect((await product(code)).status).toBe("needs_review");
});

it("o con una versión nueva que lo marca", async () => {
  const code = barcode(15);
  await send(code, null, { ...items("lacto"), ...none });
  await save("Lacto", "en:milk");
  await send(code, 1, { ...items("lacto"), contains: { state: "listed", allergens: ["MILK"] } });
  expect(await product(code)).toMatchObject({ status: "approved", doubts: [], version: 2 });
});

it("lo que ya se dio por bueno al aprobar no llega como duda", async () => {
  await save("Lacto", "en:milk");
  await save("Barrita", "en:surimi");
  const version = content([await savePhoto("aceptada")], { ...items("lacto", "barrita"), ...none });
  const accepted = [{ allergen: "MILK", synonym: "lacto" }, { allergen: "EGG", synonym: "barrita" }, { allergen: "SOY", synonym: "no está" }];
  const body = { type: "version", barcode: barcode(16), baseNumber: null, version };
  expect(await change({ ...body, accepted })).toEqual({ status: 200, body: { result: "applied", number: 1 } });
  const { body: saved } = await captureLookup(barcode(16));
  expect((saved["doubts"] as { allergen: string }[]).map((doubt) => doubt.allergen).sort()).toEqual(["CRUSTACEANS", "FISH"]);
  expect(saved["checks"]).toHaveLength(2);
  expect(saved["checks"]).toContainEqual({ version: 1, allergen: "MILK", synonym: "lacto", reviewer: "Ana", at: "2027-01-01T10:00:00.000Z" });

  for (const wrong of ["x", [null], [{ allergen: "WHEAT", synonym: "lacto" }], [{ allergen: "MILK" }]]) {
    expect(await change({ ...body, barcode: barcode(17), accepted: wrong })).toMatchObject({ status: 422, body: { field: "accepted" } });
  }
});

it("un producto retirado no sale por revisar, pero al recuperarlo la duda sigue ahí", async () => {
  const code = barcode(18);
  await send(code, null, { ...items("lacto"), ...none });
  await change({ type: "withdraw", barcode: code, reason: "x", at: AT });
  await save("Lacto", "en:milk");
  expect((await product(code)).status).toBe("withdrawn");
  expect(JSON.stringify((await get("/v1/capture/doubts")).body)).not.toContain(code);
  await change({ type: "recover", barcode: code });
  expect((await product(code)).status).toBe("needs_review");
});

it("repetirlo no cambia nada, y el mismo nombre no puede ser de dos ingredientes", async () => {
  const body = { changeId: crypto.randomUUID(), type: "synonym", name: "Doble", ingredientId: "en:milk", at: AT };
  expect(await change(body)).toEqual(applied);
  const before = await revision();
  expect(await change(body)).toEqual(applied);
  expect(await save("DOBLE (1 %)", "en:milk")).toEqual(applied);
  expect(await save("doble", "en:sugar")).toEqual({ status: 409, body: { error: "synonym_taken", ingredientId: "en:milk" } });
  expect(await revision()).toBe(before);
  expect((await search({ name: "doble" })).results.map((found) => found.id)).toEqual(["en:milk"]);

  expect(await undo("doble")).toEqual(applied);
  expect(await revision()).toBe((before ?? 0) + 1);
  expect(await undo("doble")).toEqual(applied);
  expect(await revision()).toBe((before ?? 0) + 1);
  expect(await save("doble", "en:sugar")).toEqual(applied);
});

it("dos a la vez con el mismo nombre: uno entra y el otro se entera", async () => {
  const answers = await Promise.all([save("A la vez", "en:milk"), save("A la vez", "en:sugar")]);
  expect(answers.map((answer) => answer.status).sort()).toEqual([200, 409]);
});

it("una versión y un sinónimo a la vez no dejan la duda sin apuntar", async () => {
  for (let turn = 0; turn < 8; turn++) {
    const name = `cruce${String(turn)}`;
    const code = barcode(100 + turn);
    const [, answer] = await Promise.all([send(code, null, { ...items(name), ...none }), save(name, "en:milk")]);
    expect(answer).toEqual(applied);
    expect((await product(code)).status, name).toBe("needs_review");
  }
});

it("solo enlaza con el catálogo y nunca cambia un nombre que ya está en él", async () => {
  await send(barcode(20), null, items("Cosa nueva"));
  const added = (await search({ name: "cosa nueva" })).results[0]?.id;
  for (const [name, id, field] of [
    ["Azúcar", "en:milk", "name"], [" azucar (5 %)", "en:milk", "name"], ["(5 %)", "en:milk", "name"], ["", "en:milk", "name"],
    ["x".repeat(501), "en:milk", "name"], ["raro", "en:unknown", "ingredientId"], ["raro", added, "ingredientId"], ["raro", 3, "ingredientId"],
  ]) {
    expect(await change({ type: "synonym", name, ingredientId: id, at: AT }), String(name)).toMatchObject({ status: 422, body: { error: "rejected", field } });
  }
  expect(await change({ type: "synonym", name: "raro", ingredientId: "en:milk", at: "ayer" })).toMatchObject({ status: 422, body: { field: "at" } });
  expect(await change({ type: "undo_synonym", name: 3 })).toMatchObject({ status: 422, body: { field: "name" } });
});

it("rechaza una revisión incompleta o de algo que no está", async () => {
  const code = barcode(21);
  await send(code);
  for (const [changes, field] of [
    [{ barcode: barcode(98) }, "barcode"], [{ version: 2 }, "version"], [{ version: "1" }, "version"], [{ allergen: "WHEAT" }, "allergen"],
    [{ synonym: "" }, "synonym"], [{ reviewer: " " }, "reviewer"], [{ at: 3 }, "at"],
  ] as const) {
    expect(await check(code, changes), field).toMatchObject({ status: 422, body: { error: "rejected", field } });
  }
});

it("la app recibe los productos por revisar y los sinónimos", async () => {
  const code = barcode(22);
  await send(code, null, { ...items("lacto"), ...none, name: "Antigua" });
  await send(code, 1, { ...items("lacto"), ...none, name: "Batido" });
  await save("Lacto", "en:milk");
  const { status, body } = await get("/v1/capture/doubts");
  expect(status).toBe(200);
  expect((body["products"] as { barcode: string }[]).filter((found) => found.barcode === code)).toEqual([
    { barcode: code, name: "Batido", version: 2, doubts: [{ allergen: "MILK", synonym: "lacto", ingredient: "Lacto" }] },
  ]);
  expect(await get("/v1/capture/synonyms")).toEqual({ status: 200, body: { synonyms: [{ name: "Lacto", ingredientId: "en:milk", at: AT }] } });
  await check(code, { version: 2 });
  expect(JSON.stringify((await get("/v1/capture/doubts")).body)).not.toContain(code);
  for (const path of ["/v1/capture/doubts", "/v1/capture/synonyms"]) expect((await get(path, await read())).status).toBe(403);
});

it("enlaces y dudas salen como en los casos compartidos con la app", async () => {
  const table = shared.catalog.flatMap(({ id, names, allergens }) =>
    names.map((name, index) => [id, index === 0 ? "1" : "0", name, allergens.join()].join("\t")),
  );
  await loadCatalog(["#version\tcompartido", ...table].join("\n"));
  for (const { name, ingredientId } of shared.synonyms) expect(await save(name, ingredientId)).toEqual(applied);
  for (const [index, { about, items: texts, contains, links, doubts }] of shared.cases.entries()) {
    const code = barcode(200 + index);
    const answer = contains.length > 0 ? { contains: { state: "listed", allergens: contains } } : none;
    await send(code, null, { ...items(...texts), ...answer });
    const found = (await product(code)).ingredients.map(({ ingredientId, recognized }) => (recognized ? ingredientId : null));
    expect(found, about).toEqual(links);
    const { body } = await captureLookup(code);
    expect((body["doubts"] as { allergen: string; synonym: string }[]).map((doubt) => `${doubt.allergen} ${doubt.synonym}`), about).toEqual(doubts);
  }
});
