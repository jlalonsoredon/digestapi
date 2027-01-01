import { type Allergen, isAllergen, sortedAllergens } from "../../src/domain/allergens.ts";
import { catalogIngredient } from "../../src/domain/ingredient.ts";
import { searchKey } from "../../src/domain/names.ts";

export { catalogFile } from "../../src/domain/ingredient.ts";

interface CatalogEntry {
  id: string;
  name: string;
  /** El principal, el primero; los demás, en orden alfabético, como en la búsqueda. */
  names: string[];
  allergens: Allergen[];
}

export interface Catalog {
  version: string;
  ingredients: CatalogEntry[];
}

/** Por debajo de los 100 KB que admite D1 en cada orden. */
const MAX_VALUES = 50_000;

/** Lee la tabla que usa la app: `#version` y, después, identificador, 1 si es el nombre principal, nombre y alérgenos. */
export function parseCatalog(tsv: string): Catalog {
  const [header, ...rows] = tsv.split(/\r?\n/u).filter((line) => line.trim() !== "").map((line) => line.split("\t"));
  const version = header?.length === 2 && header[0] === "#version" ? header[1] : undefined;
  if (!version) throw invalid("falta la versión");

  const found = new Map<string, { primary: string[]; others: string[]; allergens: Allergen[] }>();
  for (const row of rows) {
    const [id = "", primary = "", name = "", allergens = ""] = row;
    const list = allergens.split(",").filter(Boolean);
    const valid = row.length === 4 && id && !id.startsWith("digestapi:") && /^[01]$/u.test(primary) && searchKey(name);
    if (!valid || !list.every(isAllergen)) throw invalid(row.join(" | "));
    const entry = found.get(id) ?? { primary: [], others: [], allergens: [] };
    entry[primary === "1" ? "primary" : "others"].push(name);
    entry.allergens.push(...list);
    found.set(id, entry);
  }
  const ingredients = Array.from(found, ([id, { primary, others, allergens }]) => {
    const [name] = primary;
    if (name === undefined || primary.length > 1) throw invalid(`${id} no tiene un solo nombre principal`);
    return { id, name, names: [name, ...others.sort()], allergens: sortedAllergens(allergens) };
  });
  return { version, ingredients };
}

/** Órdenes que dejan la base con este catálogo. Se pueden repetir. */
export function catalogSql({ version, ingredients }: Catalog): string[] {
  const names = ingredients.flatMap(({ id, names }) =>
    names.map((name, index) => row(searchKey(name), name, id, index === 0 ? 1 : 0)),
  );
  return [
    "DELETE FROM catalog_name",
    ...inserts(
      "INSERT INTO ingredient (id, kind, name, allergens) VALUES ",
      ingredients.map(({ id, name, allergens }) => row(id, "CATALOG", name, allergens.join())),
      " ON CONFLICT (id) DO UPDATE SET name = excluded.name, allergens = excluded.allergens",
    ),
    ...inserts("INSERT INTO catalog_name (key, name, ingredient_id, is_primary) VALUES ", names, ""),
    // Los que ya no están, salvo que un sinónimo apunte a ellos.
    `DELETE FROM ingredient WHERE kind = 'CATALOG' AND id NOT IN (SELECT ingredient_id FROM catalog_name)
      AND id NOT IN (SELECT ingredient_id FROM synonym)`,
    `UPDATE table_state SET catalog_version = ${quoted(version)}, revision = revision + 1`,
  ];
}

export const downloadPart = ({ ingredients }: Catalog): string =>
  JSON.stringify(ingredients.map(({ id, name, names, allergens }) => catalogIngredient(id, name, names, allergens)));

function inserts(start: string, rows: string[], end: string): string[] {
  const statements: string[] = [];
  let values: string[] = [];
  let size = 0;
  for (const value of rows) {
    if (size > MAX_VALUES) {
      statements.push(start + values.join() + end);
      values = [];
      size = 0;
    }
    values.push(value);
    size += value.length + 1;
  }
  return values.length > 0 ? [...statements, start + values.join() + end] : statements;
}

const row = (...values: (string | number)[]): string =>
  `(${values.map((value) => (typeof value === "number" ? String(value) : quoted(value))).join()})`;

const quoted = (text: string): string => `'${text.replaceAll("'", "''")}'`;

const invalid = (detail: string): Error => new Error(`Tabla no válida: ${detail}`);
