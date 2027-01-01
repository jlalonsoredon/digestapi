// Crea o anula claves. La clave se enseña una sola vez y no se guarda en ningún sitio: en la base solo queda su huella.
//   node scripts/keys.mjs create capture "móvil"        en la base local
//   node scripts/keys.mjs create read "Digestario" --env staging
//   node scripts/keys.mjs revoke "móvil" --env production
import { parseArgs } from "node:util";
import { createKey, revokeSql } from "./lib/keys.ts";
import { target, wrangler } from "./lib/wrangler.mjs";

const USAGE = "Uso: keys.mjs create capture|read NOMBRE | revoke NOMBRE  [--env staging|production]";
const { values, positionals } = parseArgs({ allowPositionals: true, options: { env: { type: "string" } } });
const [action, ...rest] = positionals;
if (values.env !== undefined && !["staging", "production"].includes(values.env)) fail(USAGE);

if (action === "create" && ["capture", "read"].includes(rest[0]) && rest.length === 2) {
  const { key, sql } = await createKey(rest[0].toUpperCase(), rest[1], Date.now());
  execute(sql);
  console.log(`\nClave de ${rest[0] === "capture" ? "escritura" : "consulta"} «${rest[1]}». Cópiala ahora, no se vuelve a enseñar:\n\n${key}\n`);
} else if (action === "revoke" && rest.length === 1) {
  execute(revokeSql(rest[0], Date.now()));
  console.log(`\nClave «${rest[0]}» anulada.\n`);
} else fail(USAGE);

function execute(sql) {
  wrangler("d1", "execute", "DB", ...target(values.env), "--yes", "--command", sql);
}

function fail(message) {
  console.error(message);
  process.exit(1);
}
