import { env, exports } from "cloudflare:workers";
import { expect, it } from "vitest";
import { capture, hashOf, photo, read } from "../products";

const call = async (method: string, hash: string, key: string, body?: BodyInit, headers: Record<string, string> = {}) =>
  exports.default.fetch(
    new Request(`https://example.com/v1/capture/photos/${hash}`, { method, body: body ?? null, headers: { Authorization: `Bearer ${key}`, ...headers } }),
  );
const error = async (response: Response) => [response.status, await response.json()];

it("guarda una foto, la devuelve igual, y repetirla no cambia nada", async () => {
  const bytes = photo("una");
  const hash = await hashOf(bytes);
  expect((await call("PUT", hash, await capture(), bytes)).status).toBe(204);
  const saved = await env.FILES.head(`photos/${hash}`);
  expect((await call("PUT", hash, await capture(), bytes)).status).toBe(204);
  expect((await env.FILES.head(`photos/${hash}`))?.uploaded).toEqual(saved?.uploaded);

  const response = await call("GET", hash, await capture());
  expect(response.status).toBe(200);
  expect(response.headers.get("Content-Type")).toBe("image/jpeg");
  expect(response.headers.get("Cache-Control")).toBe("no-store");
  expect(new Uint8Array(await response.arrayBuffer())).toEqual(bytes);
});

it("rechaza la que llega dañada", async () => {
  const hash = await hashOf(photo("original"));
  expect(await error(await call("PUT", hash, await capture(), photo("dañada")))).toEqual([
    422, { error: "rejected", field: "photo", reason: "No coincide con su huella" },
  ]);
  expect(await env.FILES.head(`photos/${hash}`)).toBeNull();
});

it("rechaza lo que no es un JPEG, lo vacío y lo enorme", async () => {
  const text = new TextEncoder().encode("no es una foto");
  expect((await call("PUT", await hashOf(text), await capture(), text)).status).toBe(422);
  const empty = new Uint8Array();
  expect((await call("PUT", await hashOf(empty), await capture(), empty)).status).toBe(422);
  const big = new Uint8Array(15 * 1024 * 1024 + 1);
  big.set([0xff, 0xd8, 0xff]);
  expect((await call("PUT", await hashOf(big), await capture(), big)).status).toBe(422);
});

it("el nombre solo puede ser una huella", async () => {
  for (const name of ["x", "A".repeat(64), "..%2Ftables%2Fcatalog-v1.json"]) {
    expect(await error(await call("PUT", name, await capture(), photo("x"))), name).toEqual([400, { error: "invalid_request" }]);
    expect(await error(await call("GET", name, await capture())), name).toEqual([400, { error: "invalid_request" }]);
  }
  expect(await error(await call("GET", "b".repeat(64), await capture()))).toEqual([404, { error: "not_found" }]);
});

it("con la clave de consulta no se ven ni se guardan", async () => {
  const bytes = photo("privada");
  const hash = await hashOf(bytes);
  await call("PUT", hash, await capture(), bytes);
  expect((await call("GET", hash, await read())).status).toBe(403);
  expect((await call("PUT", hash, await read(), bytes)).status).toBe(403);
});
