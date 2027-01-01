import type { Allergen } from "../domain/allergens";
import { doubtsOf } from "../domain/doubts";
import { namesOf } from "../domain/names";
import { type Applied, applyOnce } from "./changes";
import { readKnown, replaceDoubts, SEEN, type Seen, splitAllergens, unchanged, whileChanging } from "./doubts";
import { addNewIngredients, andRevision, refreshVisible } from "./newIngredients";

export interface Synonym {
  /** Forma con la que se compara. */
  key: string;
  name: string;
  ingredientId: string;
  createdAt: number;
}

export type SynonymOutcome = Applied | { conflict: "taken"; ingredientId: string } | { conflict: "in_catalog" } | { conflict: "not_catalog" };

const DONE: Applied = { result: "applied" };

/** Última versión de un producto que lleva el nombre, entero o dentro de otro más largo. */
interface Affected {
  barcode: string;
  number: number;
  texts: string[];
  marked: Allergen[];
}

/** También los retirados, por si se recuperan. */
const AFFECTED = `
  WITH found AS (
    SELECT DISTINCT barcode, number FROM version_item
    WHERE (instr(' ' || key || ' ', ' ' || ?1 || ' ') > 0 OR instr(' ' || name_key || ' ', ' ' || ?1 || ' ') > 0)
      AND number = (SELECT max(number) FROM version AS last WHERE last.barcode = version_item.barcode)
  )
  SELECT barcode, number,
    (SELECT json_group_array(text) FROM version_item AS item WHERE item.barcode = found.barcode AND item.number = found.number) AS texts,
    (SELECT json_group_array(allergen) FROM version_allergen AS marked
      WHERE marked.barcode = found.barcode AND marked.number = found.number AND place = 'CONTAINS') AS marked
  FROM found`;

async function readAround(db: D1Database, key: string, ingredientId: string | null) {
  const [state, existing, target, named, found] = await db.batch([
    db.prepare(SEEN),
    db.prepare("SELECT ingredient_id FROM synonym WHERE key = ?").bind(key),
    db.prepare("SELECT allergens FROM ingredient WHERE id = ? AND kind = 'CATALOG'").bind(ingredientId),
    db.prepare("SELECT 1 FROM catalog_name WHERE key = ? LIMIT 1").bind(key),
    db.prepare(AFFECTED).bind(key),
  ]);
  const [seen] = (state?.results ?? []) as Required<Seen>[];
  if (!seen) throw new Error("Falta la versión de la tabla");
  const rows = (found?.results ?? []) as { barcode: string; number: number; texts: string; marked: string }[];
  return {
    seen,
    current: ((existing?.results ?? []) as { ingredient_id: string }[])[0]?.ingredient_id,
    allergens: ((target?.results ?? []) as { allergens: string }[])[0]?.allergens,
    inCatalog: (named?.results.length ?? 0) > 0,
    affected: rows.map(
      ({ texts, marked, ...version }): Affected => ({
        ...version,
        texts: JSON.parse(texts) as string[],
        marked: JSON.parse(marked) as Allergen[],
      }),
    ),
  };
}

/** Las dudas de todas esas versiones cuando el nombre pase a traer estos alérgenos, o a no ser sinónimo de nada. */
async function recalculated(db: D1Database, affected: Affected[], key: string, allergens: Allergen[] | undefined) {
  const { known } = await readKnown(db, affected.flatMap(({ texts }) => texts));
  if (known.get(key) !== null) {
    if (allergens) known.set(key, allergens);
    else known.delete(key);
  }
  return replaceDoubts(
    db,
    affected.map(({ barcode, number, texts, marked }) => ({ barcode, number, doubts: doubtsOf(texts, marked, known) })),
  );
}

/** Vale al momento para todos los productos, porque el enlace se resuelve al consultarlos. Solo se apuntan las dudas. */
export const addSynonym = (db: D1Database, changeId: string, { key, name, ingredientId, createdAt }: Synonym): Promise<SynonymOutcome> =>
  whileChanging(async () => {
    const { seen, current, allergens, inCatalog, affected } = await readAround(db, key, ingredientId);
    if (allergens === undefined) return { conflict: "not_catalog" };
    if (inCatalog) return { conflict: "in_catalog" };
    if (current !== undefined && current !== ingredientId) return { conflict: "taken", ingredientId: current };
    if (current !== undefined) return applyOnce(db, changeId, DONE, []);
    return applyOnce(db, changeId, DONE, [
      unchanged(db, seen),
      ...andRevision(db, db.prepare("INSERT INTO synonym VALUES (?, ?, ?, ?)").bind(key, name, ingredientId, createdAt)),
      ...(await recalculated(db, affected, key, splitAllergens(allergens))),
      ...refreshVisible(db),
    ]);
  });

/** El ingrediente vuelve a ser nuevo, con el identificador que tuvo. Si nunca lo fue, entra ahora. */
export const removeSynonym = (db: D1Database, changeId: string, key: string): Promise<Applied> =>
  whileChanging(async () => {
    const { seen, current, affected } = await readAround(db, key, null);
    if (current === undefined) return applyOnce(db, changeId, DONE, []);
    const again = affected.flatMap(({ texts }) => texts.map(namesOf)).filter((names) => names.key === key || names.nameKey === key);
    return applyOnce(db, changeId, DONE, [
      unchanged(db, seen),
      ...andRevision(db, db.prepare("DELETE FROM synonym WHERE key = ?").bind(key)),
      ...(await recalculated(db, affected, key, undefined)),
      ...addNewIngredients(db, again),
      ...refreshVisible(db),
    ]);
  });

export async function listSynonyms(db: D1Database): Promise<Synonym[]> {
  const { results } = await db
    .prepare("SELECT key, original_name AS name, ingredient_id AS ingredientId, created_at AS createdAt FROM synonym ORDER BY key")
    .all<Synonym>();
  return results;
}
