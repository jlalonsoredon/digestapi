export type KeyType = "CAPTURE" | "READ";

export async function findKeyType(db: D1Database, hash: string): Promise<KeyType | null> {
  return db.prepare("SELECT type FROM api_key WHERE hash = ? AND revoked_at IS NULL").bind(hash).first<KeyType>("type");
}
