import { type Doubt, doubtsOf } from "../domain/doubts";
import { fingerprint, type Version } from "../domain/version";
import { readKnown, replaceDoubts, resolveDoubt, unchanged, whileChanging } from "./doubts";
import { addNewIngredients, refreshVisible } from "./newIngredients";

/** Lo que se contesta a un cambio aplicado. */
export interface Applied {
  result: "applied";
  number?: number;
}

export type VersionOutcome = Applied | { conflict: "newer_version" | "withdrawn"; number: number } | { conflict: "gap" };

const remember = (db: D1Database, changeId: string, applied: Applied): D1PreparedStatement =>
  db.prepare("INSERT INTO applied_change VALUES (?, ?, ?)").bind(changeId, JSON.stringify(applied), Date.now());

export async function findApplied(db: D1Database, changeId: string): Promise<Applied | null> {
  const result = await db.prepare("SELECT result FROM applied_change WHERE change_id = ?").bind(changeId).first<string>("result");
  return result === null ? null : (JSON.parse(result) as Applied);
}

/** Aplica el cambio y lo recuerda, todo o nada. Si otra petición se ha adelantado con el mismo, contesta lo mismo que ella. */
export async function applyOnce(db: D1Database, changeId: string, applied: Applied, statements: D1PreparedStatement[]): Promise<Applied> {
  try {
    await db.batch([...statements, remember(db, changeId, applied)]);
    return applied;
  } catch (error) {
    const earlier = await findApplied(db, changeId);
    if (earlier) return earlier;
    throw error;
  }
}

interface Current {
  number: number;
  withdrawn_at: number | null;
  same: number;
}

/** Añade una versión detrás de la que hay. Si no es la que esperaba el móvil, no toca nada. [accepted] son las dudas ya miradas. */
export const addVersion = (db: D1Database, changeId: string, barcode: string, version: Version, accepted: Doubt[]): Promise<VersionOutcome> =>
  whileChanging(() => tryToAdd(db, changeId, barcode, version, accepted));

async function tryToAdd(db: D1Database, changeId: string, barcode: string, version: Version, accepted: Doubt[]): Promise<VersionOutcome> {
  const print = await fingerprint(barcode, version);
  const conflict = async (): Promise<VersionOutcome | null> => {
    const current = await db
      .prepare(
        `SELECT withdrawn_at, (SELECT coalesce(max(number), 0) FROM version WHERE barcode = ?1) AS number,
          EXISTS (SELECT 1 FROM version WHERE barcode = ?1 AND number = ?2 AND fingerprint = ?3) AS same
         FROM product WHERE barcode = ?1`,
      )
      .bind(barcode, version.number, print)
      .first<Current>();
    if (current?.same) return { result: "applied", number: version.number };
    if (current && current.withdrawn_at !== null) return { conflict: "withdrawn", number: current.number };
    const last = current?.number ?? 0;
    if (last >= version.number) return { conflict: "newer_version", number: last };
    return last + 1 < version.number ? { conflict: "gap" } : null;
  };

  const before = await conflict();
  if (before) return before;
  const texts = version.items.map((item) => item.text);
  const { seen, known } = await readKnown(db, texts);
  const check = { reviewer: version.reviewer, at: version.approvedAt };
  const doubts = doubtsOf(texts, version.contains.allergens, known).map((doubt) =>
    accepted.some(({ allergen, synonym }) => allergen === doubt.allergen && synonym === doubt.synonym) ? { ...doubt, check } : doubt,
  );
  try {
    return await applyOnce(db, changeId, { result: "applied", number: version.number }, [
      unchanged(db, seen),
      ...versionStatements(db, barcode, version, print),
      ...replaceDoubts(db, [{ barcode, number: version.number, doubts }]),
    ]);
  } catch (error) {
    // Otra petición ha cambiado el producto entre la comprobación y el guardado.
    const after = await conflict();
    if (after) return after;
    throw error;
  }
}

function versionStatements(db: D1Database, barcode: string, version: Version, print: string): D1PreparedStatement[] {
  const { number, name, brand, text, items, contains, traces, photos, reason, reviewer, approvedAt, tableVersion } = version;
  const allergens = [
    ...contains.allergens.map((allergen) => ["CONTAINS", allergen]),
    ...traces.allergens.map((allergen) => ["TRACES", allergen]),
  ];
  return [
    db.prepare("INSERT INTO product (barcode) VALUES (?) ON CONFLICT DO NOTHING").bind(barcode),
    db
      .prepare(
        `INSERT INTO version (barcode, number, name, brand, text, reason, reviewer, approved_at, table_version, contains_state, traces_state,
          fingerprint) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(barcode, number, name, brand, text, reason, reviewer, approvedAt, tableVersion, contains.state, traces.state, print),
    db
      .prepare(
        `INSERT INTO version_item (barcode, number, position, level, text, key, name_key)
         SELECT ?1, ?2, key, value ->> 'level', value ->> 'text', value ->> 'key', value ->> 'nameKey' FROM json_each(?3)`,
      )
      .bind(barcode, number, JSON.stringify(items)),
    db
      .prepare("INSERT INTO version_allergen SELECT ?1, ?2, value ->> 0, value ->> 1 FROM json_each(?3)")
      .bind(barcode, number, JSON.stringify(allergens)),
    db.prepare("INSERT INTO version_photo SELECT ?1, ?2, key + 1, value FROM json_each(?3)").bind(barcode, number, JSON.stringify(photos)),
    ...addNewIngredients(db, items),
    ...refreshVisible(db),
  ];
}

export async function productExists(db: D1Database, barcode: string): Promise<boolean> {
  return (await db.prepare("SELECT 1 FROM product WHERE barcode = ?").bind(barcode).first()) !== null;
}

export const withdraw = (db: D1Database, changeId: string, barcode: string, reason: string, at: number): Promise<Applied> =>
  applyOnce(db, changeId, { result: "applied" }, [
    db.prepare("UPDATE product SET withdrawn_at = ?, withdrawn_reason = ? WHERE barcode = ?").bind(at, reason, barcode),
    ...refreshVisible(db),
  ]);

export const recover = (db: D1Database, changeId: string, barcode: string): Promise<Applied> =>
  applyOnce(db, changeId, { result: "applied" }, [
    db.prepare("UPDATE product SET withdrawn_at = NULL, withdrawn_reason = NULL WHERE barcode = ?").bind(barcode),
    ...refreshVisible(db),
  ]);

export async function versionExists(db: D1Database, barcode: string, number: number): Promise<boolean> {
  return (await db.prepare("SELECT 1 FROM version WHERE barcode = ? AND number = ?").bind(barcode, number).first()) !== null;
}

export const resolve = (
  db: D1Database, changeId: string, barcode: string, number: number, doubt: Doubt, reviewer: string, at: number,
): Promise<Applied> => applyOnce(db, changeId, { result: "applied" }, [resolveDoubt(db, barcode, number, doubt, reviewer, at)]);
