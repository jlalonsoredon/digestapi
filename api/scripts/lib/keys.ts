import { sha256 } from "../../src/domain/hash.ts";
import type { KeyType } from "../../src/storage/keys.ts";

const PREFIX = { CAPTURE: "dgc_", READ: "dgr_" };

/** Una clave nueva y lo que se guarda en la base, que solo lleva su huella. */
export async function createKey(type: KeyType, label: string, now: number): Promise<{ key: string; sql: string }> {
  const name = quoted(label);
  const random = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32))));
  const key = PREFIX[type] + random.replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
  const sql = `INSERT INTO api_key (hash, type, label, created_at) VALUES ('${await sha256(key)}', '${type}', ${name}, ${String(now)})`;
  return { key, sql };
}

export const revokeSql = (label: string, now: number): string =>
  `UPDATE api_key SET revoked_at = ${String(now)} WHERE label = ${quoted(label)} AND revoked_at IS NULL`;

function quoted(label: string): string {
  if (!label.trim() || /\p{Cc}/u.test(label)) throw new Error("El nombre de la clave no puede estar vacío ni llevar saltos de línea");
  return `'${label.replaceAll("'", "''")}'`;
}
