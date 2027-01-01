import { isAllergen } from "../domain/allergens";
import { parseBarcode } from "../domain/barcode";
import type { Doubt } from "../domain/doubts";
import { nameKey } from "../domain/names";
import { isText, parseDate, parseVersion } from "../domain/version";
import type { Env } from "../env";
import { addVersion, type Applied, findApplied, productExists, recover, resolve, versionExists, withdraw } from "../storage/changes";
import { missingPhotos } from "../storage/photos";
import { addSynonym, removeSynonym } from "../storage/synonyms";
import { type Body, readBody } from "./body";
import { json, Refusal } from "./responses";
import type { Call } from "./router";

const MAX_BYTES = 512 * 1024;
const MAX_ID = 100;
const MAX_NAME = 500;
const MAX_REASON = 2000;

/** Aplica un cambio de la app, entero o nada. Repetirlo da la misma respuesta y no cambia nada más. */
export async function applyChange({ request, env }: Call): Promise<Response> {
  const body = await readBody(request, MAX_BYTES);
  const { changeId, type } = body;
  if (!isText(changeId, MAX_ID)) throw rejected("changeId", "Falta el identificador del cambio");
  const apply = typeof type === "string" ? TYPES.get(type) : undefined;
  if (!apply) throw rejected("type", "Ese cambio no existe");
  return json((await findApplied(env.DB, changeId)) ?? (await apply(env, changeId, body)));
}

type Apply = (env: Env, changeId: string, body: Body) => Promise<Applied>;

const TYPES = new Map<string, Apply>([
  ["version", applyVersion],
  ["withdraw", applyWithdrawal],
  ["recover", async (env, changeId, body) => recover(env.DB, changeId, await knownBarcode(env, body))],
  ["synonym", applySynonym],
  ["undo_synonym", async (env, changeId, { name }) => removeSynonym(env.DB, changeId, nameIn(name, "name"))],
  ["check", applyCheck],
]);

async function applyVersion(env: Env, changeId: string, body: Body): Promise<Applied> {
  const barcode = barcodeOf(body);
  const base = body["baseNumber"] ?? 0;
  if (typeof base !== "number" || !Number.isInteger(base) || base < 0) throw rejected("baseNumber", "No se sabe de qué versión parte");
  const parsed = parseVersion(body["version"], base + 1);
  if ("rejected" in parsed) throw new Refusal("rejected", parsed.rejected);
  const accepted = acceptedIn(body["accepted"] ?? []);
  const photos = await missingPhotos(env.FILES, parsed.version.photos);
  if (photos.length > 0) throw new Refusal("missing_photo", { photos });

  const outcome = await addVersion(env.DB, changeId, barcode, parsed.version, accepted);
  if ("result" in outcome) return outcome;
  if (outcome.conflict === "gap") throw rejected("baseNumber", "El servidor no tiene la versión de la que parte");
  throw new Refusal(outcome.conflict, { number: outcome.number });
}

async function applyWithdrawal(env: Env, changeId: string, body: Body): Promise<Applied> {
  const { reason } = body;
  if (!isText(reason, MAX_REASON)) throw rejected("reason", "Falta el motivo");
  const at = dateIn(body);
  return withdraw(env.DB, changeId, await knownBarcode(env, body), reason, at);
}

async function applySynonym(env: Env, changeId: string, body: Body): Promise<Applied> {
  const { name, ingredientId } = body;
  const key = nameIn(name, "name");
  if (!isText(ingredientId, MAX_NAME)) throw rejected("ingredientId", "Falta el ingrediente");
  const outcome = await addSynonym(env.DB, changeId, { key, name: String(name).trim(), ingredientId, createdAt: dateIn(body) });
  if ("result" in outcome) return outcome;
  if (outcome.conflict === "taken") throw new Refusal("synonym_taken", { ingredientId: outcome.ingredientId });
  throw outcome.conflict === "in_catalog"
    ? rejected("name", "Ese nombre ya está en el catálogo")
    : rejected("ingredientId", "El ingrediente no está en el catálogo");
}

async function applyCheck(env: Env, changeId: string, body: Body): Promise<Applied> {
  const { version, allergen, synonym, reviewer } = body;
  if (!isAllergen(allergen)) throw rejected("allergen", "El alérgeno no es válido");
  const doubt = { allergen, synonym: nameIn(synonym, "synonym") };
  if (!isText(reviewer, MAX_NAME)) throw rejected("reviewer", "Falta quién lo revisa");
  const at = dateIn(body);
  const barcode = await knownBarcode(env, body);
  if (typeof version !== "number" || !(await versionExists(env.DB, barcode, version))) throw rejected("version", "Esa versión no está");
  return resolve(env.DB, changeId, barcode, version, doubt, reviewer, at);
}

/** Dudas que se vieron al aprobar y se dieron por buenas. */
function acceptedIn(value: unknown): Doubt[] {
  const sent: unknown[] = Array.isArray(value) ? value : [null];
  return sent.map((found) => {
    const { allergen, synonym } = (found ?? {}) as Body;
    if (!isAllergen(allergen)) throw rejected("accepted", "Las dudas dadas por buenas no son válidas");
    return { allergen, synonym: nameIn(synonym, "accepted") };
  });
}

/** El nombre, como se compara. */
function nameIn(value: unknown, field: string): string {
  const key = isText(value, MAX_NAME) ? nameKey(value) : "";
  if (key === "") throw rejected(field, "Falta el nombre o no es válido");
  return key;
}

function dateIn(body: Body): number {
  const at = parseDate(body["at"]);
  if (at === null) throw rejected("at", "La fecha no es válida");
  return at;
}

function barcodeOf({ barcode }: Body): string {
  const result = typeof barcode === "string" ? parseBarcode(barcode) : undefined;
  if (!result || "error" in result) throw rejected("barcode", "El código no es válido");
  return result.barcode;
}

async function knownBarcode(env: Env, body: Body): Promise<string> {
  const barcode = barcodeOf(body);
  if (!(await productExists(env.DB, barcode))) throw rejected("barcode", "El producto no está en el servidor");
  return barcode;
}

const rejected = (field: string, reason: string) => new Refusal("rejected", { field, reason });
