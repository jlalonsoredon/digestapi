import { fingerprint, type Version } from "../domain/version";

/** Lo que se contesta a un cambio aplicado. */
export interface Applied {
  result: "applied";
  number?: number;
}

export type VersionOutcome = Applied | { conflict: "newer_version" | "withdrawn"; number: number } | { conflict: "gap" };

const LATEST = "SELECT max(number) FROM version AS last WHERE last.barcode = version_item.barcode";

/**
 * Un ingrediente nuevo se ve mientras lo lleve la última versión de algún producto activo y nadie lo haya guardado como sinónimo.
 * Nunca se borra: así su identificador no vuelve a usarse.
 */
const SHOWN = `(
  EXISTS (
    SELECT 1 FROM version_item JOIN product USING (barcode)
    WHERE version_item.name_key = ingredient.key AND product.withdrawn_at IS NULL AND version_item.number = (${LATEST})
  )
  AND NOT EXISTS (SELECT 1 FROM synonym WHERE synonym.key = ingredient.key)
  AND NOT EXISTS (SELECT 1 FROM catalog_name WHERE catalog_name.key = ingredient.key)
)`;

export const refreshVisible = (db: D1Database): D1PreparedStatement[] =>
  andRevision(db, db.prepare(`UPDATE ingredient SET visible = ${SHOWN} WHERE kind = 'NEW' AND visible <> ${SHOWN}`));

/** Si la orden cambia algo de la tabla de ingredientes, cambia también su versión (RF-019). Van seguidas en el mismo lote. */
export const andRevision = (db: D1Database, statement: D1PreparedStatement): D1PreparedStatement[] => [
  statement,
  db.prepare("UPDATE table_state SET revision = revision + 1 WHERE changes() > 0"),
];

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

/** Añade una versión detrás de la que hay. Si no es la que esperaba el móvil, no toca nada. */
export async function addVersion(db: D1Database, changeId: string, barcode: string, version: Version): Promise<VersionOutcome> {
  const print = await fingerprint(barcode, version);
  const check = async (): Promise<VersionOutcome | null> => {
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

  const before = await check();
  if (before) return before;
  try {
    return await applyOnce(db, changeId, { result: "applied", number: version.number }, versionStatements(db, barcode, version, print));
  } catch (error) {
    // Otra petición ha cambiado el producto entre la comprobación y el guardado.
    const after = await check();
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
    ...andRevision(db, db.prepare(NEW_INGREDIENTS).bind(JSON.stringify(items))),
    ...refreshVisible(db),
  ];
}

/** Los de la lista que nadie conoce todavía, numerados a partir del último. */
const NEW_INGREDIENTS = `
  INSERT INTO ingredient (id, kind, name, key, number)
  SELECT 'digestapi:' || number, 'NEW', name, name_key, number FROM (
    SELECT name, name_key, (SELECT coalesce(max(number), 0) FROM ingredient) + row_number() OVER (ORDER BY position) AS number
    FROM (
      SELECT min(key) AS position, value ->> 'name' AS name, value ->> 'nameKey' AS name_key FROM json_each(?1) AS item
      WHERE value ->> 'nameKey' <> ''
        AND NOT EXISTS (SELECT 1 FROM catalog_name WHERE catalog_name.key IN (item.value ->> 'key', item.value ->> 'nameKey'))
        AND NOT EXISTS (SELECT 1 FROM synonym WHERE synonym.key IN (item.value ->> 'key', item.value ->> 'nameKey'))
        AND NOT EXISTS (SELECT 1 FROM ingredient WHERE ingredient.key = item.value ->> 'nameKey')
      GROUP BY value ->> 'nameKey'
    )
  )`;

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
