import type { Names } from "../domain/names";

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

/** Los de la lista que nadie conoce todavía, numerados a partir del último. */
const ADD = `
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

export const addNewIngredients = (db: D1Database, items: Names[]): D1PreparedStatement[] =>
  andRevision(db, db.prepare(ADD).bind(JSON.stringify(items)));
