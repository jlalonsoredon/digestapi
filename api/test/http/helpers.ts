import { env } from "cloudflare:workers";
import type { KeyType } from "../../src/storage/keys";
import { createKey } from "../../scripts/lib/keys";

/** Crea una clave en la base simulada y la devuelve. */
export async function newKey(type: KeyType, label: string = type): Promise<string> {
  const { key, sql } = await createKey(type, label, Date.now());
  await env.DB.prepare(sql).run();
  return key;
}

let lastIp = 0;

/** Una IP distinta cada vez, de un bloque reservado para ejemplos. */
export const newIp = (): string => `198.51.100.${String(++lastIp)}`;

export function request(path: string, options: { method?: string; key?: string; ip?: string; body?: unknown; origin?: string } = {}) {
  const headers = new Headers({ "CF-Connecting-IP": options.ip ?? newIp() });
  if (options.key !== undefined) headers.set("Authorization", `Bearer ${options.key}`);
  const method = options.method ?? (options.body === undefined ? "GET" : "POST");
  const body = options.body === undefined ? null : JSON.stringify(options.body);
  return new Request(`${options.origin ?? "https://api.example.com"}${path}`, { method, headers, body });
}
