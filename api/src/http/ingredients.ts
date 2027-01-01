import { findById, findByName, readTable, tableVersion } from "../storage/ingredients";
import { readBody } from "./body";
import { json, Refusal } from "./responses";
import type { Call, Route } from "./router";

const MAX_LENGTH = 500;
const SOURCE = {
  license: "ODbL-1.0",
  attribution: "Contiene datos de Open Food Facts (https://world.openfoodfacts.org), con licencia ODbL 1.0.",
};

/** La tabla de ingredientes, pública. */
export const ingredientRoutes: Route[] = [
  { method: "POST", path: "/v1/ingredients/search", key: null, limit: "ingredientSearch", handle: search },
  { method: "GET", path: "/v1/ingredients/download", key: null, limit: "ingredientDownload", handle: download },
];

async function search({ request, env }: Call): Promise<Response> {
  const { name, id } = await readBody(request);
  const wanted = name ?? id;
  if (typeof wanted !== "string" || wanted.length > MAX_LENGTH || (name !== undefined && id !== undefined)) {
    throw new Refusal("invalid_request");
  }
  const { version, results } = await (name === undefined ? findById : findByName)(env.DB, wanted);
  return json({ tableVersion: version, ...SOURCE, results });
}

async function download({ request, env }: Call): Promise<Response> {
  const known = (request.headers.get("If-None-Match") ?? "").split(",").map((tag) => tag.trim().replace(/^W\//u, ""));
  const current = `"${await tableVersion(env.DB)}"`;
  if (known.includes(current)) return new Response(null, { status: 304, headers: { ETag: current, "Cache-Control": "no-store" } });

  const { version, synonyms, newIngredients, catalog } = await readTable(env.DB, env.FILES);
  const start = JSON.stringify({ tableVersion: version, ...SOURCE, synonyms, newIngredients }).slice(0, -1);
  const headers = { "Content-Type": "application/json", "Cache-Control": "no-store", ETag: `"${version}"` };
  return new Response(joined(`${start},"catalog":`, catalog, "}"), { headers });
}

/** Añade lo que va antes y después sin leer lo de en medio, que es casi toda la tabla. */
function joined(start: string, middle: ReadableStream, end: string): ReadableStream {
  const { readable, writable } = new IdentityTransformStream();
  const encoder = new TextEncoder();
  const write = async (text: string) => {
    const writer = writable.getWriter();
    await writer.write(encoder.encode(text));
    writer.releaseLock();
  };
  const send = async () => {
    await write(start);
    await middle.pipeTo(writable, { preventClose: true });
    await write(end);
    await writable.close();
  };
  // Si se corta, quien descarga recibe un JSON incompleto y no lo da por bueno.
  send().catch((error: unknown) => writable.abort(error).catch(() => undefined));
  return readable;
}
