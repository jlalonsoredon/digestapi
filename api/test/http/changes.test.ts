import { env } from "cloudflare:workers";
import { beforeAll, expect, it } from "vitest";
import { loadCatalog } from "../catalog";
import { barcode, captureLookup, change, content, lookup, savePhoto, send } from "../products";

const total = (table: string) => env.DB.prepare(`SELECT count(*) AS total FROM ${table}`).first<number>("total");
const ingredient = (key: string) => env.DB.prepare("SELECT id, name, visible FROM ingredient WHERE key = ?").bind(key).first();
const revision = () => env.DB.prepare("SELECT revision FROM table_state").first<number>("revision");

beforeAll(() => loadCatalog());

it("guarda una versión y dice su número", async () => {
  const code = barcode(1);
  expect(await send(code)).toEqual({ status: 200, body: { result: "applied", number: 1 } });
  expect(await send(code, 1)).toEqual({ status: 200, body: { result: "applied", number: 2 } });
  const { body } = await captureLookup(code);
  expect(body["versions"]).toHaveLength(2);
});

it("repetir un envío no cambia nada", async () => {
  const code = barcode(2);
  const version = content([await savePhoto("repetida")]);
  const body = { changeId: crypto.randomUUID(), type: "version", barcode: code, baseNumber: null, version };
  const first = await change(body);
  const before = [await total("version"), await total("version_item"), await total("ingredient"), await revision()];
  expect(await change(body)).toEqual(first);
  // Otro móvil con la misma copia recuperada: otro identificador, mismo contenido.
  expect(await change({ ...body, changeId: crypto.randomUUID() })).toEqual(first);
  expect([await total("version"), await total("version_item"), await total("ingredient"), await revision()]).toEqual(before);
});

it("dos envíos a la vez del mismo cambio dejan una sola versión", async () => {
  const code = barcode(3);
  const version = content([await savePhoto("a la vez")]);
  const body = { changeId: crypto.randomUUID(), type: "version", barcode: code, baseNumber: null, version };
  const answers = await Promise.all([change(body), change(body), change({ ...body, changeId: crypto.randomUUID() })]);
  expect(answers).toEqual(Array(3).fill({ status: 200, body: { result: "applied", number: 1 } }));
});

it("si el servidor tiene otra versión, no la pisa", async () => {
  const code = barcode(4);
  await send(code);
  const version = content([await savePhoto("otra")], { name: "Otro nombre" });
  expect(await change({ type: "version", barcode: code, baseNumber: null, version })).toEqual({
    status: 409, body: { error: "newer_version", number: 1 },
  });
  await send(code, 1);
  expect(await change({ type: "version", barcode: code, baseNumber: 1, version: { ...version, reason: "LABEL_CHANGED" } })).toEqual({
    status: 409, body: { error: "newer_version", number: 2 },
  });
  expect((await lookup(code)).body).toMatchObject({ name: "Galletas", version: 2 });
});

it("dos móviles distintos a la vez: uno entra y el otro se entera", async () => {
  const code = barcode(5);
  const photos = [await savePhoto("dos")];
  const answers = await Promise.all(
    ["Uno", "Dos"].map((name) => change({ type: "version", barcode: code, baseNumber: null, version: content(photos, { name }) })),
  );
  expect(answers.map((answer) => answer.status).sort()).toEqual([200, 409]);
});

it("una versión que parte de otra que no está se rechaza", async () => {
  const version = content([await savePhoto("hueco")], { reason: "ERROR_FIXED" });
  expect(await change({ type: "version", barcode: barcode(6), baseNumber: 3, version })).toMatchObject({
    status: 422, body: { error: "rejected", field: "baseNumber" },
  });
});

it("sin sus fotos no se guarda nada, y se sabe cuáles faltan", async () => {
  const code = barcode(7);
  const missing = "c".repeat(64);
  const version = content([await savePhoto("está"), missing]);
  expect(await change({ type: "version", barcode: code, baseNumber: null, version })).toEqual({
    status: 409, body: { error: "missing_photo", photos: [missing] },
  });
  expect((await lookup(code)).status).toBe(404);
});

it("un fallo a mitad no deja nada y se puede repetir", async () => {
  const code = barcode(8);
  const body = { changeId: crypto.randomUUID(), type: "version", barcode: code, baseNumber: null, version: content([await savePhoto("fallo")]) };
  const before = [await total("product"), await total("version"), await total("version_item"), await total("applied_change")];
  await env.DB.prepare("CREATE TRIGGER broken BEFORE INSERT ON version_photo BEGIN SELECT RAISE(ABORT, 'avería'); END").run();
  expect(await change(body)).toEqual({ status: 500, body: { error: "server_error" } });
  expect((await lookup(code)).status).toBe(404);
  expect([await total("product"), await total("version"), await total("version_item"), await total("applied_change")]).toEqual(before);
  await env.DB.prepare("DROP TRIGGER broken").run();
  expect(await change(body)).toEqual({ status: 200, body: { result: "applied", number: 1 } });
});

it("rechaza entero lo incompleto y dice el motivo", async () => {
  const code = barcode(9);
  const version = content([await savePhoto("mal")], { name: "" });
  expect(await change({ type: "version", barcode: code, baseNumber: null, version })).toEqual({
    status: 422, body: { error: "rejected", field: "name", reason: expect.any(String) as string },
  });
  expect(await change({ type: "version", barcode: "8412345678906", baseNumber: null, version })).toMatchObject({
    status: 422, body: { error: "rejected", field: "barcode" },
  });
  for (const body of [{ type: "delete" }, { changeId: "", type: "recover", barcode: code }, { type: "version", barcode: code, baseNumber: 0.5, version }]) {
    expect((await change(body)).status, JSON.stringify(body)).toBe(422);
  }
  expect((await lookup(code)).status).toBe(404);
});

it("retira y recupera, y repetirlo no cambia nada", async () => {
  const code = barcode(10);
  await send(code);
  const withdrawal = { type: "withdraw", barcode: code, reason: "Ya no se vende", at: "2027-01-02T00:00:00.000Z" };
  const applied = { status: 200, body: { result: "applied" } };
  expect(await change(withdrawal)).toEqual(applied);
  expect(await change(withdrawal)).toEqual(applied);
  expect((await lookup(code)).body).toEqual({ status: "withdrawn", barcode: code, withdrawnAt: "2027-01-02T00:00:00.000Z" });
  expect((await captureLookup(code)).body).toMatchObject({ status: "withdrawn", withdrawnReason: "Ya no se vende" });

  expect(await change({ type: "recover", barcode: code })).toEqual(applied);
  expect(await change({ type: "recover", barcode: code })).toEqual(applied);
  expect((await lookup(code)).body).toMatchObject({ status: "approved", version: 1 });
});

it("una retirada repetida después de recuperar no vuelve a retirar", async () => {
  const code = barcode(11);
  await send(code);
  const withdrawal = { changeId: crypto.randomUUID(), type: "withdraw", barcode: code, reason: "x", at: "2027-01-02T00:00:00.000Z" };
  await change(withdrawal);
  await change({ type: "recover", barcode: code });
  await change(withdrawal);
  expect((await lookup(code)).body["status"]).toBe("approved");
});

it("no admite versiones de un producto retirado, ni retirar sin motivo o sin producto", async () => {
  const code = barcode(12);
  await send(code);
  await change({ type: "withdraw", barcode: code, reason: "x", at: "2027-01-02T00:00:00.000Z" });
  const version = content([await savePhoto("retirado")], { reason: "ERROR_FIXED" });
  expect(await change({ type: "version", barcode: code, baseNumber: 1, version })).toEqual({ status: 409, body: { error: "withdrawn", number: 1 } });

  const at = "2027-01-02T00:00:00.000Z";
  expect(await change({ type: "withdraw", barcode: code, reason: " ", at })).toMatchObject({ status: 422, body: { field: "reason" } });
  expect(await change({ type: "withdraw", barcode: barcode(99), reason: "x", at })).toMatchObject({ status: 422, body: { field: "barcode" } });
  expect(await change({ type: "recover", barcode: barcode(99) })).toMatchObject({ status: 422, body: { field: "barcode" } });
});

it("un ingrediente sin reconocer entra como nuevo una sola vez, sin su porcentaje", async () => {
  const items = ["Extracto raro (5 %)", "extracto RARO", "Azúcar", "(3 %)", "Otra cosa"].map((text) => ({ text, level: 0 }));
  const before = await revision();
  await send(barcode(20), null, { items });
  expect(await ingredient("extracto raro")).toMatchObject({ name: "Extracto raro", visible: 1 });
  expect(await ingredient("otra cosa")).toMatchObject({ visible: 1 });
  expect(await ingredient("azucar")).toBeNull();
  const after = await revision();
  expect(after).toBeGreaterThan(before ?? 0);

  await send(barcode(21), null, { items });
  expect(await revision()).toBe(after);
  const ids = (await env.DB.prepare("SELECT id FROM ingredient WHERE kind = 'NEW'").all<{ id: string }>()).results.map((row) => row.id);
  expect(new Set(ids).size).toBe(ids.length);
});

it("si ningún producto activo lo lleva ya, deja de verse, y vuelve con el mismo identificador", async () => {
  const code = barcode(22);
  const item = (text: string) => ({ items: [{ text, level: 0 }] });
  await send(code, null, item("Azucra"));
  const first = await ingredient("azucra");
  expect(first).toMatchObject({ visible: 1 });
  await send(code, 1, item("Azúcar"));
  expect(await ingredient("azucra")).toMatchObject({ visible: 0 });
  await send(code, 2, item("azucra"));
  expect(await ingredient("azucra")).toEqual(first);
  await change({ type: "withdraw", barcode: code, reason: "x", at: "2027-01-02T00:00:00.000Z" });
  expect(await ingredient("azucra")).toMatchObject({ visible: 0 });
  await change({ type: "recover", barcode: code });
  expect(await ingredient("azucra")).toMatchObject({ visible: 1 });
});
