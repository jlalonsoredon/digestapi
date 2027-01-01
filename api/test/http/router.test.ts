import { env, exports } from "cloudflare:workers";
import { expect, it } from "vitest";
import { createRouter } from "../../src/http/router";
import { json } from "../../src/http/responses";
import { newIp, newKey, request } from "./helpers";

const router = createRouter([
  { method: "POST", path: "/v1/read", key: "READ", limit: "products", handle: () => json({ ok: true }) },
  { method: "GET", path: "/v1/open", key: null, limit: "ingredientDownload", handle: () => json({ ok: true }) },
  { method: "GET", path: "/v1/write/{name}", key: "CAPTURE", limit: null, handle: ({ params }) => json(params) },
  { method: "GET", path: "/v1/broken", key: null, limit: null, handle: () => Promise.reject(new Error("detalle interno")) },
]);
const send = async (...options: Parameters<typeof request>) => {
  const response = await router(request(...options), env);
  return { status: response.status, body: await response.json<unknown>(), headers: response.headers };
};
const post = { body: {} };

it("sin clave, con una falsa o con una anulada, no deja pasar", async () => {
  const revoked = await newKey("READ", "anulada");
  await env.DB.prepare("UPDATE api_key SET revoked_at = 1 WHERE label = 'anulada'").run();
  for (const key of [undefined, "falsa", revoked]) {
    expect(await send("/v1/read", key === undefined ? post : { ...post, key })).toMatchObject({ status: 401, body: { error: "invalid_key" } });
  }
});

it("cada clave sirve solo para lo suyo", async () => {
  const [read, capture] = [await newKey("READ"), await newKey("CAPTURE")];
  expect(await send("/v1/read", { ...post, key: read })).toMatchObject({ status: 200 });
  expect(await send("/v1/write/foto", { key: capture })).toMatchObject({ status: 200, body: { name: "foto" } });
  expect(await send("/v1/write/foto", { key: read })).toMatchObject({ status: 403, body: { error: "wrong_key_type" } });
  expect(await send("/v1/read", { ...post, key: capture })).toMatchObject({ status: 403, body: { error: "wrong_key_type" } });
});

it("al pasarse dice cuánto hay que esperar", async () => {
  const ip = newIp();
  for (let index = 0; index < 10; index++) expect((await send("/v1/open", { ip })).status).toBe(200);
  const blocked = await send("/v1/open", { ip });
  expect(blocked).toMatchObject({ status: 429, body: { error: "too_many_requests" } });
  expect(Number(blocked.headers.get("Retry-After"))).toBeGreaterThan(3500);
});

it("las claves erróneas tienen su límite, también donde no hace falta clave", async () => {
  const ip = newIp();
  for (let index = 0; index < 5; index++) {
    expect((await send("/v1/read", { ...post, ip, key: "falsa" })).status).toBe(401);
    expect((await send("/v1/open", { ip, key: "falsa" })).status).toBe(401);
  }
  expect((await send("/v1/read", { ...post, ip, key: "falsa" })).status).toBe(429);
  expect((await send("/v1/read", { ...post, ip, key: await newKey("READ") })).status).toBe(200);
});

it("con la clave de escritura no hay límite", async () => {
  const [ip, key] = [newIp(), await newKey("CAPTURE")];
  for (let index = 0; index < 12; index++) expect((await send("/v1/open", { ip, key })).status).toBe(200);
});

it("una dirección o un método que no existen", async () => {
  for (const [path, options] of [["/", {}], ["/v1/read", {}], ["/v1/write/a/b", {}], ["/v1/write/", {}], ["/v2/open", {}]] as const) {
    expect(await send(path, options), path).toMatchObject({ status: 404, body: { error: "unknown_route" } });
  }
});

it("un parámetro mal codificado no es un fallo interno", async () => {
  expect(await send("/v1/write/%E0%A4%A", { key: await newKey("CAPTURE") })).toMatchObject({ status: 404, body: { error: "unknown_route" } });
});

it("rechaza lo que llega sin cifrar, salvo en local", async () => {
  const plain = request("/v1/open", { origin: "http://api.example.com" });
  const refused = await router(plain.clone(), { ...env, ALLOW_HTTP: false });
  expect([refused.status, await refused.json()]).toEqual([403, { error: "https_required" }]);
  expect((await router(plain, { ...env, ALLOW_HTTP: true })).status).toBe(200);
});

it("un fallo interno no cuenta nada de lo que ha pasado", async () => {
  expect(await send("/v1/broken")).toMatchObject({ status: 500, body: { error: "server_error" } });
  const broken = { ...env, DB: null as unknown as D1Database };
  const response = await router(request("/v1/read", { ...post, key: "x" }), broken);
  expect([response.status, await response.json()]).toEqual([500, { error: "server_error" }]);
});

it("nada se guarda en cachés intermedias", async () => {
  expect((await send("/v1/open")).headers.get("Cache-Control")).toBe("no-store");
  expect((await send("/v1/nada")).headers.get("Cache-Control")).toBe("no-store");
});

it("el servidor comprueba la clave de la app", async () => {
  const call = async (key: string) => (await exports.default.fetch(request("/v1/capture/session", { key }))).status;
  expect(await call(await newKey("CAPTURE"))).toBe(204);
  expect(await call(await newKey("READ"))).toBe(403);
  expect(await call("falsa")).toBe(401);
});
