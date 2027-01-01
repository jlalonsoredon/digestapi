// Carga la tabla de ingredientes en la base y deja preparada su descarga. Se puede repetir.
//   node scripts/catalog.mjs                      en local
//   node scripts/catalog.mjs --env staging
// Los ficheros intermedios quedan en datos/, que no se sube al repositorio.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { catalogFile, catalogSql, downloadPart, parseCatalog } from "./lib/catalog.ts";
import { BUCKETS, target, wrangler } from "./lib/wrangler.mjs";

const { values } = parseArgs({ options: { env: { type: "string" } } });
const place = target(values.env);
const path = (relative) => fileURLToPath(new URL(relative, import.meta.url));
const catalog = parseCatalog(readFileSync(path("../../datos/app-captura/ingredients.tsv"), "utf8"));

mkdirSync(path("../../datos/api/"), { recursive: true });
const [sqlFile, downloadFile] = [path("../../datos/api/catalog.sql"), path("../../datos/api/catalog.json")];
writeFileSync(sqlFile, catalogSql(catalog).join(";\n") + ";\n");
writeFileSync(downloadFile, downloadPart(catalog));

// Primero el fichero: la base no puede anunciar una versión que no se pueda descargar.
const bucket = BUCKETS[values.env ?? "local"];
wrangler("r2", "object", "put", `${bucket}/${catalogFile(catalog.version)}`, "--file", downloadFile, place.at(-1));
wrangler("d1", "execute", "DB", ...place, "--yes", "--file", sqlFile);
console.log(`\nCatálogo ${catalog.version}: ${catalog.ingredients.length} ingredientes.\n`);
