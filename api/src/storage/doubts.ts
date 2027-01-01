import type { Allergen } from "../domain/allergens";
import { candidateKeys, type Doubt } from "../domain/doubts";

/** Lo que había al calcular las dudas. Si cambia antes de guardarlas, hay que calcularlas otra vez. */
export interface Seen {
  revision: number;
  /** Solo si también importan las versiones que lleguen. */
  versions?: number;
}

export const SEEN = "SELECT revision, (SELECT count(*) FROM version) AS versions FROM table_state";

/** Lo que dicen de estos ingredientes el catálogo y los sinónimos. */
export async function readKnown(db: D1Database, texts: string[]): Promise<{ seen: Seen; known: Map<string, Allergen[] | null> }> {
  const [state, names] = await db.batch([
    db.prepare("SELECT revision FROM table_state"),
    db
      .prepare(
        `WITH wanted AS (SELECT value AS key FROM json_each(?))
         SELECT key, NULL AS allergens FROM wanted WHERE EXISTS (SELECT 1 FROM catalog_name WHERE catalog_name.key = wanted.key)
         UNION ALL
         SELECT synonym.key, allergens FROM wanted JOIN synonym ON synonym.key = wanted.key JOIN ingredient ON id = ingredient_id
         WHERE NOT EXISTS (SELECT 1 FROM catalog_name WHERE catalog_name.key = wanted.key)`,
      )
      .bind(JSON.stringify(candidateKeys(texts))),
  ]);
  const [seen] = (state?.results ?? []) as { revision: number }[];
  if (!seen) throw new Error("Falta la versión de la tabla");
  const rows = (names?.results ?? []) as { key: string; allergens: string | null }[];
  return { seen, known: new Map(rows.map(({ key, allergens }) => [key, allergens === null ? null : splitAllergens(allergens)])) };
}

export const splitAllergens = (joined: string): Allergen[] => joined.split(",").filter(Boolean) as Allergen[];

/** Hace fallar el lote entero, con la regla de que solo hay una fila, si algo ha cambiado desde que se miró. */
export const unchanged = (db: D1Database, { revision, versions }: Seen): D1PreparedStatement =>
  db
    .prepare(
      `INSERT INTO table_state SELECT 2, '', 0 FROM table_state
       WHERE revision <> ?1 OR (?2 IS NOT NULL AND (SELECT count(*) FROM version) <> ?2)`,
    )
    .bind(revision, versions ?? null);

const MAX_TURNS = 5;

/** Repite lo que se ha calculado con datos que otra petición acaba de cambiar. */
export async function whileChanging<T>(work: () => Promise<T>): Promise<T> {
  for (let turn = 1; ; turn++) {
    try {
      return await work();
    } catch (error) {
      const outdated = error instanceof Error && error.message.includes("CHECK constraint failed: id = 1");
      if (!outdated || turn === MAX_TURNS) throw error;
    }
  }
}

export interface VersionDoubts {
  barcode: string;
  number: number;
  doubts: (Doubt & { check?: { reviewer: string; at: number } })[];
}

/** Deja en cada versión estas dudas y las que alguien ya miró. */
export function replaceDoubts(db: D1Database, versions: VersionDoubts[]): D1PreparedStatement[] {
  const rows = versions.flatMap(({ barcode, number, doubts }) =>
    doubts.map(({ allergen, synonym, check }) => [barcode, number, allergen, synonym, check?.reviewer ?? null, check?.at ?? null]),
  );
  return [
    db
      .prepare(
        `DELETE FROM doubt WHERE reviewer IS NULL
         AND (barcode, number) IN (SELECT value ->> 0, value ->> 1 FROM json_each(?))`,
      )
      .bind(JSON.stringify(versions.map(({ barcode, number }) => [barcode, number]))),
    db
      .prepare(
        `INSERT INTO doubt (barcode, number, allergen, synonym_key, reviewer, checked_at)
         SELECT value ->> 0, value ->> 1, value ->> 2, value ->> 3, value ->> 4, value ->> 5 FROM json_each(?) WHERE true
         ON CONFLICT DO NOTHING`,
      )
      .bind(JSON.stringify(rows)),
  ];
}

/** Alguien confirma que está bien. Vale la primera vez; si esa duda ya no existe, no hay nada que hacer. */
export const resolveDoubt = (db: D1Database, barcode: string, number: number, doubt: Doubt, reviewer: string, at: number): D1PreparedStatement =>
  db
    .prepare(
      `UPDATE doubt SET reviewer = ?, checked_at = ?
       WHERE barcode = ? AND number = ? AND allergen = ? AND synonym_key = ? AND reviewer IS NULL`,
    )
    .bind(reviewer, at, barcode, number, doubt.allergen, doubt.synonym);

export interface DoubtfulProduct {
  barcode: string;
  name: string;
  version: number;
  doubts: (Doubt & { ingredient: string })[];
}

/** Productos activos cuya última versión tiene dudas que nadie ha mirado. */
export async function listDoubtful(db: D1Database): Promise<DoubtfulProduct[]> {
  const { results } = await db
    .prepare(
      `SELECT barcode, version.name, number, allergen, synonym_key, original_name
       FROM doubt JOIN product USING (barcode) JOIN version USING (barcode, number) JOIN synonym ON synonym.key = synonym_key
       WHERE doubt.reviewer IS NULL AND withdrawn_at IS NULL
         AND number = (SELECT max(number) FROM version AS last WHERE last.barcode = doubt.barcode)
       ORDER BY barcode, synonym_key, allergen`,
    )
    .all<{ barcode: string; name: string; number: number; allergen: Allergen; synonym_key: string; original_name: string }>();
  const products = new Map<string, DoubtfulProduct>();
  for (const { barcode, name, number, allergen, synonym_key, original_name } of results) {
    const product = products.get(barcode) ?? { barcode, name, version: number, doubts: [] };
    product.doubts.push({ allergen, synonym: synonym_key, ingredient: original_name });
    products.set(barcode, product);
  }
  return [...products.values()];
}

