import { env } from "cloudflare:workers";
import { expect, it } from "vitest";
import { checkKey } from "../../src/http/keys";
import { newKey, request } from "./helpers";

const check = (key?: string) => checkKey(request("/", key === undefined ? {} : { key }), env.DB);

it("reconoce cada tipo de clave", async () => {
  expect(await check(await newKey("CAPTURE"))).toBe("CAPTURE");
  expect(await check(await newKey("READ"))).toBe("READ");
});

it("sin clave no hay nada que comprobar", async () => {
  expect(await check()).toBe("none");
});

it.each(["", "x", "dgr_inventada", "ñ", "a".repeat(5000)])("rechaza una que no existe (%#)", async (key) => {
  const headers = { Authorization: `Bearer ${encodeURIComponent(key)}` };
  expect(await checkKey(new Request("https://example.com", { headers }), env.DB)).toBe("invalid");
});

it("solo admite Bearer", async () => {
  const key = await newKey("READ");
  expect(await checkKey(new Request("https://example.com", { headers: { Authorization: key } }), env.DB)).toBe("invalid");
  expect(await checkKey(new Request("https://example.com", { headers: { Authorization: `Basic ${key}` } }), env.DB)).toBe("invalid");
});

it("anular una no afecta a las demás", async () => {
  const [first, second] = [await newKey("READ", "primera"), await newKey("READ", "segunda")];
  await env.DB.prepare("UPDATE api_key SET revoked_at = 1 WHERE label = 'primera'").run();
  expect(await check(first)).toBe("invalid");
  expect(await check(second)).toBe("READ");
});

it("la base no guarda la clave en claro", async () => {
  const key = await newKey("CAPTURE", "secreta");
  const rows = JSON.stringify((await env.DB.prepare("SELECT * FROM api_key").all()).results);
  expect(rows).toContain("secreta");
  expect(rows).not.toContain(key);
  expect(rows).not.toContain(key.slice(4));
});
