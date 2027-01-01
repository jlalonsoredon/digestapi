import { parseBarcode } from "../domain/barcode";
import { isText, parseDate, parseVersion } from "../domain/version";
import type { Env } from "../env";
import { addVersion, type Applied, findApplied, productExists, recover, withdraw } from "../storage/changes";
import { missingPhotos } from "../storage/photos";
import { type Body, readBody } from "./body";
import { json, Refusal } from "./responses";
import type { Call } from "./router";

const MAX_BYTES = 512 * 1024;
const MAX_ID = 100;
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
]);

async function applyVersion(env: Env, changeId: string, body: Body): Promise<Applied> {
  const barcode = barcodeOf(body);
  const base = body["baseNumber"] ?? 0;
  if (typeof base !== "number" || !Number.isInteger(base) || base < 0) throw rejected("baseNumber", "No se sabe de qué versión parte");
  const parsed = parseVersion(body["version"], base + 1);
  if ("rejected" in parsed) throw new Refusal("rejected", parsed.rejected);
  const photos = await missingPhotos(env.FILES, parsed.version.photos);
  if (photos.length > 0) throw new Refusal("missing_photo", { photos });

  const outcome = await addVersion(env.DB, changeId, barcode, parsed.version);
  if ("result" in outcome) return outcome;
  if (outcome.conflict === "gap") throw rejected("baseNumber", "El servidor no tiene la versión de la que parte");
  throw new Refusal(outcome.conflict, { number: outcome.number });
}

async function applyWithdrawal(env: Env, changeId: string, body: Body): Promise<Applied> {
  const { reason } = body;
  if (!isText(reason, MAX_REASON)) throw rejected("reason", "Falta el motivo");
  const at = parseDate(body["at"]);
  if (at === null) throw rejected("at", "La fecha no es válida");
  return withdraw(env.DB, changeId, await knownBarcode(env, body), reason, at);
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
