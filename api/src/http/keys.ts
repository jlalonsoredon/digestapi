import { sha256 } from "../domain/hash";
import { findKeyType, type KeyType } from "../storage/keys";

const MAX_LENGTH = 200;

export type KeyCheck = KeyType | "none" | "invalid";

export async function checkKey(request: Request, db: D1Database): Promise<KeyCheck> {
  const header = request.headers.get("Authorization");
  if (header === null) return "none";
  const key = /^Bearer ([\w-]+)$/u.exec(header)?.[1];
  if (key === undefined || key.length > MAX_LENGTH) return "invalid";
  return (await findKeyType(db, await sha256(key))) ?? "invalid";
}
