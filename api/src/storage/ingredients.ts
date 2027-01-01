import type { Allergen } from "../domain/allergens";
import { catalogFile, catalogIngredient, newIngredient, type PublicIngredient } from "../domain/ingredient";
import { nameKey, searchKey } from "../domain/names";

export type FoundIngredient = PublicIngredient & { synonyms: string[] };

interface IngredientRow {
  id: string;
  kind: "CATALOG" | "NEW";
  name: string;
  allergens: string;
  /** En JSON. */
  names: string;
  synonyms: string;
}

const DETAILS = `
  SELECT id, kind, name, allergens,
    (SELECT json_group_array(name) FROM
      (SELECT name FROM catalog_name WHERE ingredient_id = ingredient.id ORDER BY is_primary DESC, name)) AS names,
    (SELECT json_group_array(original_name) FROM
      (SELECT original_name FROM synonym WHERE ingredient_id = ingredient.id ORDER BY key)) AS synonyms
  FROM ingredient`;

const TABLE_VERSION = "SELECT catalog_version || '.' || revision AS version, catalog_version FROM table_state";

/** Todos los que tienen ese nombre, también como sinónimo. Nunca por parecido. */
export async function findByName(db: D1Database, written: string): Promise<{ version: string; results: FoundIngredient[] }> {
  const found = await find(db, searchKey(written));
  return found.results.length > 0 ? found : find(db, nameKey(written));
}

async function find(db: D1Database, key: string) {
  const query = db
    .prepare(
      `${DETAILS} JOIN (
        SELECT ingredient_id, max(is_primary) AS is_primary FROM catalog_name WHERE key = ?1 GROUP BY ingredient_id
        UNION ALL SELECT ingredient_id, 1 FROM synonym WHERE key = ?1
        UNION ALL SELECT id, 1 FROM ingredient WHERE key = ?1 AND visible = 1
      ) ON ingredient_id = id ORDER BY is_primary DESC, id`,
    )
    .bind(key);
  return withVersion(db, query);
}

/** El identificador de un ingrediente nuevo que ya es sinónimo de otro lleva a ese otro. */
export async function findById(db: D1Database, id: string) {
  const query = db
    .prepare(
      `${DETAILS} WHERE id = coalesce(
        (SELECT synonym.ingredient_id FROM ingredient AS old JOIN synonym ON synonym.key = old.key WHERE old.id = ?1), ?1)
      AND visible = 1`,
    )
    .bind(id);
  return withVersion(db, query);
}

async function withVersion(db: D1Database, query: D1PreparedStatement) {
  const [state, found] = await db.batch([db.prepare(TABLE_VERSION), query]);
  const [row] = (state?.results ?? []) as { version: string }[];
  if (!row) throw new Error("Falta la versión de la tabla");
  return { version: row.version, results: ((found?.results ?? []) as IngredientRow[]).map(toIngredient) };
}

function toIngredient({ id, kind, name, allergens, names, synonyms }: IngredientRow): FoundIngredient {
  const ingredient =
    kind === "NEW"
      ? newIngredient(id, name)
      : catalogIngredient(id, name, JSON.parse(names) as string[], allergens.split(",").filter(Boolean) as Allergen[]);
  return { ...ingredient, synonyms: JSON.parse(synonyms) as string[] };
}

export async function tableVersion(db: D1Database): Promise<string> {
  const version = await db.prepare(TABLE_VERSION).first<string>("version");
  if (version === null) throw new Error("Falta la versión de la tabla");
  return version;
}

export interface TableSynonym {
  name: string;
  ingredientId: string;
  /** El que tuvo mientras fue un ingrediente nuevo. */
  formerId?: string;
}

/** Lo que cambia entre cargas del catálogo y el fichero con el resto, ya preparado. */
export async function readTable(db: D1Database, files: R2Bucket) {
  const [state, synonyms, added] = await db.batch([
    db.prepare(TABLE_VERSION),
    db.prepare(
      `SELECT original_name, ingredient_id, ingredient.id AS former_id FROM synonym
       LEFT JOIN ingredient ON ingredient.key = synonym.key ORDER BY synonym.key`,
    ),
    db.prepare("SELECT id, name FROM ingredient WHERE kind = 'NEW' AND visible = 1 ORDER BY number"),
  ]);
  const [row] = (state?.results ?? []) as { version: string; catalog_version: string }[];
  const catalog = row && (await files.get(catalogFile(row.catalog_version)));
  if (!catalog) throw new Error("Falta el catálogo");
  return {
    version: row.version,
    synonyms: ((synonyms?.results ?? []) as { original_name: string; ingredient_id: string; former_id: string | null }[]).map(
      (found): TableSynonym => ({
        name: found.original_name,
        ingredientId: found.ingredient_id,
        ...(found.former_id === null ? {} : { formerId: found.former_id }),
      }),
    ),
    newIngredients: ((added?.results ?? []) as { id: string; name: string }[]).map(({ id, name }) => newIngredient(id, name)),
    catalog: catalog.body,
  };
}
