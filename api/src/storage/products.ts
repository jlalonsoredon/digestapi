import type { Allergen } from "../domain/allergens";
import { sortedAllergens } from "../domain/allergens";
import type { Answer, AnswerState, Reason } from "../domain/version";

export interface StoredItem {
  text: string;
  level: number;
  /** El del catálogo, suyo o por un sinónimo; si no, el del ingrediente nuevo, si lo hay. */
  ingredientId: string | null;
  recognized: boolean;
}

export interface StoredVersion {
  number: number;
  name: string;
  brand: string;
  text: string;
  items: StoredItem[];
  contains: Answer;
  traces: Answer;
  photos: string[];
  reason: Reason;
  reviewer: string;
  approvedAt: number;
  tableVersion: string;
}

export interface StoredDoubt {
  number: number;
  allergen: Allergen;
  /** Forma con la que se compara el sinónimo que la causa, y cómo se escribió. */
  synonym: string;
  ingredient: string;
  check: { reviewer: string; at: number } | null;
}

export interface StoredProduct {
  barcode: string;
  withdrawn: { at: number; reason: string } | null;
  /** De la primera a la última; al menos una. */
  versions: StoredVersion[];
  doubts: StoredDoubt[];
}

/** Un nombre de varios ingredientes es del que lo tiene como principal. */
const linkOf = (key: string): string => `
  (SELECT ingredient_id FROM catalog_name WHERE catalog_name.key = ${key} ORDER BY is_primary DESC, ingredient_id LIMIT 1),
  (SELECT ingredient_id FROM synonym WHERE synonym.key = ${key})`;

const ITEMS = `
  SELECT number, text, level, coalesce(${linkOf("version_item.key")}, ${linkOf("version_item.name_key")}) AS known,
    (SELECT id FROM ingredient WHERE ingredient.key = version_item.name_key) AS added
  FROM version_item WHERE barcode = ?1 AND number >= ?2 ORDER BY number, position`;

interface VersionRow {
  number: number;
  name: string;
  brand: string;
  text: string;
  reason: Reason;
  reviewer: string;
  approved_at: number;
  table_version: string;
  contains_state: AnswerState;
  traces_state: AnswerState;
}

/** Con `onlyLast`, solo su última versión. */
export async function readProduct(db: D1Database, barcode: string, onlyLast: boolean): Promise<StoredProduct | null> {
  const row = await db
    .prepare("SELECT withdrawn_at, withdrawn_reason, (SELECT max(number) FROM version WHERE barcode = ?1) AS last FROM product WHERE barcode = ?1")
    .bind(barcode)
    .first<{ withdrawn_at: number | null; withdrawn_reason: string | null; last: number }>();
  if (!row) return null;
  const from = onlyLast ? row.last : 1;
  const rows = async <T>(sql: string) => (await db.prepare(sql).bind(barcode, from).all<T>()).results;
  const [versions, items, allergens, photos, doubts] = await Promise.all([
    rows<VersionRow>("SELECT * FROM version WHERE barcode = ?1 AND number >= ?2 ORDER BY number"),
    rows<{ number: number; text: string; level: number; known: string | null; added: string | null }>(ITEMS),
    rows<{ number: number; place: string; allergen: Allergen }>("SELECT * FROM version_allergen WHERE barcode = ?1 AND number >= ?2"),
    rows<{ number: number; sha256: string }>("SELECT * FROM version_photo WHERE barcode = ?1 AND number >= ?2 ORDER BY number, position"),
    rows<{ number: number; allergen: Allergen; synonym_key: string; original_name: string; reviewer: string | null; checked_at: number | null }>(
      `SELECT doubt.*, original_name FROM doubt JOIN synonym ON synonym.key = synonym_key
       WHERE barcode = ?1 AND number >= ?2 ORDER BY number, synonym_key, allergen`,
    ),
  ]);

  const answer = (number: number, place: string, state: AnswerState): Answer => ({
    state,
    allergens: sortedAllergens(allergens.filter((found) => found.number === number && found.place === place).map((found) => found.allergen)),
  });
  return {
    barcode,
    withdrawn: row.withdrawn_at === null ? null : { at: row.withdrawn_at, reason: row.withdrawn_reason ?? "" },
    versions: versions.map((version) => ({
      number: version.number,
      name: version.name,
      brand: version.brand,
      text: version.text,
      items: items
        .filter((item) => item.number === version.number)
        .map(({ text, level, known, added }) => ({ text, level, ingredientId: known ?? added, recognized: known !== null })),
      contains: answer(version.number, "CONTAINS", version.contains_state),
      traces: answer(version.number, "TRACES", version.traces_state),
      photos: photos.filter((photo) => photo.number === version.number).map((photo) => photo.sha256),
      reason: version.reason,
      reviewer: version.reviewer,
      approvedAt: version.approved_at,
      tableVersion: version.table_version,
    })),
    doubts: doubts.map(({ number, allergen, synonym_key, original_name, reviewer, checked_at }) => ({
      number,
      allergen,
      synonym: synonym_key,
      ingredient: original_name,
      check: reviewer === null || checked_at === null ? null : { reviewer, at: checked_at },
    })),
  };
}
