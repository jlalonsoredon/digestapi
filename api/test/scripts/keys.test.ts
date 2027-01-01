import { env } from "cloudflare:workers";
import { expect, it } from "vitest";
import { createKey, revokeSql } from "../../scripts/lib/keys";

it("cada clave es distinta, larga y dice su tipo", async () => {
  const [first, second] = [await createKey("CAPTURE", "móvil", 1), await createKey("READ", "Digestario", 1)];
  expect(first.key).toMatch(/^dgc_[\w-]{43}$/u);
  expect(second.key).toMatch(/^dgr_[\w-]{43}$/u);
  expect((await createKey("READ", "Digestario", 1)).key).not.toBe(second.key);
});

it("lo que va a la base no lleva la clave", async () => {
  const { key, sql } = await createKey("CAPTURE", "móvil", 1);
  expect(sql).not.toContain(key.slice(4));
});

it("guarda y anula por su nombre", async () => {
  const { sql } = await createKey("READ", "l'app", 5);
  await env.DB.prepare(sql).run();
  await env.DB.prepare((await createKey("READ", "otra", 5)).sql).run();
  await env.DB.prepare(revokeSql("l'app", 9)).run();
  const { results } = await env.DB.prepare("SELECT label, type, created_at, revoked_at FROM api_key ORDER BY label").all();
  expect(results).toEqual([
    { label: "l'app", type: "READ", created_at: 5, revoked_at: 9 },
    { label: "otra", type: "READ", created_at: 5, revoked_at: null },
  ]);
});

it("rechaza un nombre vacío o con saltos de línea", async () => {
  await expect(createKey("READ", " ", 1)).rejects.toThrow("nombre");
  await expect(createKey("READ", "a\nb", 1)).rejects.toThrow("nombre");
  expect(() => revokeSql("", 1)).toThrow("nombre");
});
