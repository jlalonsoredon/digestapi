import { listDurableObjectIds, runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { env } from "cloudflare:workers";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { clientNetwork, countRequest } from "../../src/http/limits";

const START = Date.UTC(2100, 0, 1);
beforeEach(() => vi.useFakeTimers({ now: START, toFake: ["Date"] }));
afterEach(() => vi.useRealTimers());

const times = async (total: number, ip: string, operation: Parameters<typeof countRequest>[2]) => {
  const results = [];
  for (let index = 0; index < total; index++) results.push(await countRequest(env, ip, operation));
  return results;
};

it.each([
  ["products", 60, 60],
  ["ingredientSearch", 60, 60],
  ["ingredientDownload", 10, 3600],
  ["wrongKey", 10, 60],
] as const)("%s: %i cada %i segundos", async (operation, limit, seconds) => {
  const ip = `203.0.113.${String(limit + seconds + operation.length)}`.replace(/\d+$/u, (last) => String(Number(last) % 250));
  expect(await times(limit, ip, operation)).toEqual(Array(limit).fill({ allowed: true }));

  vi.setSystemTime(START + 20_500);
  expect(await countRequest(env, ip, operation)).toEqual({ allowed: false, retryAfter: seconds - 20 });

  vi.setSystemTime(START + seconds * 1000);
  expect(await countRequest(env, ip, operation)).toEqual({ allowed: true });
});

it("cada IP y cada operación cuentan aparte", async () => {
  await times(10, "192.0.2.1", "ingredientDownload");
  expect(await countRequest(env, "192.0.2.1", "ingredientDownload")).toMatchObject({ allowed: false });
  expect(await countRequest(env, "192.0.2.2", "ingredientDownload")).toEqual({ allowed: true });
  expect(await countRequest(env, "192.0.2.1", "products")).toEqual({ allowed: true });
});

it("en IPv6 cuenta el bloque entero", () => {
  expect(clientNetwork("2001:db8:1:2:3:4:5:6")).toBe("2001:db8:1:2");
  expect(clientNetwork("2001:0db8:0001:0002::1")).toBe("2001:db8:1:2");
  expect(clientNetwork("2001:db8::1")).toBe("2001:db8:0:0");
  expect(clientNetwork("::1")).toBe("0:0:0:0");
  expect(clientNetwork("192.0.2.1")).toBe("192.0.2.1");
});

it("no guarda la IP y se borra al acabar la última ventana", async () => {
  const ip = "192.0.2.77";
  const before = new Set((await listDurableObjectIds(env.COUNTERS)).map(String));
  await countRequest(env, ip, "products");
  await countRequest(env, ip, "ingredientDownload");
  const created = (await listDurableObjectIds(env.COUNTERS)).filter((id) => !before.has(String(id)));
  expect(created).toHaveLength(1);
  const [id] = created;
  if (!id) throw new Error("Falta el contador");
  const counter = env.COUNTERS.get(id);

  await runInDurableObject(counter, async (_, state) => {
    expect(JSON.stringify([...(await state.storage.list())])).not.toContain(ip);
    expect(await state.storage.getAlarm()).toBe(START + 3_600_000);
  });
  vi.setSystemTime(START + 3_600_000);
  expect(await runDurableObjectAlarm(counter)).toBe(true);
  await runInDurableObject(counter, async (_, state) => {
    expect((await state.storage.list()).size).toBe(0);
  });
});

it("sin el secreto que oculta la IP no cuenta nada: falla", async () => {
  await expect(countRequest({ ...env, IP_SALT: "" }, "192.0.2.9", "products")).rejects.toThrow("IP_SALT");
});
