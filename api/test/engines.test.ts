import { runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { env, exports } from "cloudflare:workers";
import { expect, it } from "vitest";

it("un lote de D1 que falla no deja nada", async () => {
  await env.DB.exec("CREATE TABLE sample (id INTEGER PRIMARY KEY)");
  const insert = env.DB.prepare("INSERT INTO sample VALUES (?)");

  await expect(env.DB.batch([insert.bind(1), insert.bind(2), insert.bind(1)])).rejects.toThrow("UNIQUE");

  expect(await env.DB.prepare("SELECT count(*) AS total FROM sample").first("total")).toBe(0);
});

it("R2 rechaza una foto cuya huella no cuadra", async () => {
  const photo = new TextEncoder().encode("foto inventada");
  const sha256 = await crypto.subtle.digest("SHA-256", photo);

  await env.FILES.put("good", photo, { sha256 });
  await expect(env.FILES.put("bad", new TextEncoder().encode("otra"), { sha256 })).rejects.toThrow();

  expect(await env.FILES.head("good")).not.toBeNull();
  expect(await env.FILES.head("bad")).toBeNull();
});

it("el contador se borra entero con su alarma", async () => {
  const counter = env.COUNTERS.getByName("sample");
  await runInDurableObject(counter, async (_, state) => {
    await state.storage.put("count", 3);
    await state.storage.setAlarm(Date.now() + 60_000);
  });

  expect(await runDurableObjectAlarm(counter)).toBe(true);

  await runInDurableObject(counter, async (_, state) => {
    expect((await state.storage.list()).size).toBe(0);
    expect(await state.storage.getAlarm()).toBeNull();
  });
});

it("el servidor responde a una dirección desconocida", async () => {
  const response = await exports.default.fetch("https://example.com/");
  expect(response.status).toBe(404);
  expect(await response.json()).toEqual({ error: "unknown_route" });
});
