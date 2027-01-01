import { env } from "cloudflare:workers";
import { beforeAll, expect, it } from "vitest";
import { readKnown, unchanged, whileChanging } from "../../src/storage/doubts";
import { loadCatalog } from "../catalog";
import { barcode, send } from "../products";

beforeAll(() => loadCatalog());

const read = async () =>
  (await env.DB.prepare("SELECT revision, (SELECT count(*) FROM version) AS versions FROM table_state").first<{ revision: number; versions: number }>()) ??
  { revision: -1, versions: -1 };
const write = () => env.DB.prepare("INSERT INTO applied_change VALUES (?, '{}', 1)").bind(crypto.randomUUID());
const total = () => env.DB.prepare("SELECT count(*) AS total FROM applied_change").first<number>("total");

it("si la tabla cambia después de mirarla, no se guarda nada", async () => {
  const { seen } = await readKnown(env.DB, ["lacto"]);
  await env.DB.batch([unchanged(env.DB, seen), write()]);
  await env.DB.prepare("INSERT INTO synonym VALUES ('lacto', 'Lacto', 'en:milk', 1)").run();
  await env.DB.prepare("UPDATE table_state SET revision = revision + 1").run();
  const before = await total();
  await expect(env.DB.batch([unchanged(env.DB, seen), write()])).rejects.toThrow("id = 1");
  expect(await total()).toBe(before);
});

it("si llega otra versión, solo falla a quien le importan las versiones", async () => {
  await send(barcode(1), null, { items: [{ text: "Azúcar", level: 0 }] });
  const seen = await read();
  await send(barcode(2), null, { items: [{ text: "Azúcar", level: 0 }] });
  expect((await read()).revision).toBe(seen.revision);
  await env.DB.batch([unchanged(env.DB, { revision: seen.revision }), write()]);
  await expect(env.DB.batch([unchanged(env.DB, seen), write()])).rejects.toThrow("id = 1");
});

it("lo que choca se repite con los datos nuevos, y los demás errores no", async () => {
  const old = { revision: -5 };
  let turns = 0;
  await whileChanging(async () => {
    turns++;
    await env.DB.batch([unchanged(env.DB, turns < 3 ? old : { revision: (await read()).revision })]);
  });
  expect(turns).toBe(3);

  turns = 0;
  await expect(whileChanging(() => (turns++, env.DB.batch([unchanged(env.DB, old)])))).rejects.toThrow("id = 1");
  expect(turns).toBe(5);
  turns = 0;
  await expect(whileChanging(() => (turns++, Promise.reject(new Error("avería"))))).rejects.toThrow("avería");
  expect(turns).toBe(1);
});
