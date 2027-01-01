import { listDoubtful } from "../storage/doubts";
import { readProduct, type StoredProduct } from "../storage/products";
import { listSynonyms } from "../storage/synonyms";
import { barcodeIn } from "./barcode";
import { applyChange } from "./changes";
import { photoRoutes } from "./photos";
import { isoDate, openDoubts, publicAnswer, statusOf } from "./products";
import { json, noContent, Refusal } from "./responses";
import type { Call, Route } from "./router";

/** Lo que solo puede hacer la app de captura. */
export const captureRoutes: Route[] = [
  { method: "GET", path: "/v1/capture/session", key: "CAPTURE", limit: null, handle: noContent },
  { method: "POST", path: "/v1/capture/products/lookup", key: "CAPTURE", limit: null, handle: lookup },
  { method: "POST", path: "/v1/capture/changes", key: "CAPTURE", limit: null, handle: applyChange },
  { method: "GET", path: "/v1/capture/doubts", key: "CAPTURE", limit: null, handle: doubtful },
  { method: "GET", path: "/v1/capture/synonyms", key: "CAPTURE", limit: null, handle: synonyms },
  ...photoRoutes,
];

async function lookup({ request, env }: Call): Promise<Response> {
  const product = await readProduct(env.DB, await barcodeIn(request), false);
  if (!product) throw new Refusal("not_found");
  return json(wholeProduct(product));
}

async function doubtful({ env }: Call): Promise<Response> {
  return json({ products: await listDoubtful(env.DB) });
}

async function synonyms({ env }: Call): Promise<Response> {
  const saved = await listSynonyms(env.DB);
  return json({ synonyms: saved.map(({ name, ingredientId, createdAt }) => ({ name, ingredientId, at: isoDate(createdAt) })) });
}

/** Todo lo que hace falta para tener el producto en otro móvil, con los nombres con que se envió. */
function wholeProduct(product: StoredProduct): object {
  const { barcode, withdrawn, versions, doubts } = product;
  return {
    barcode,
    status: statusOf(product),
    withdrawnAt: withdrawn && isoDate(withdrawn.at),
    withdrawnReason: withdrawn && withdrawn.reason,
    versions: versions.map(({ items, contains, traces, approvedAt, ...version }) => ({
      ...version,
      items: items.map(({ text, level }) => ({ text, level })),
      contains: publicAnswer(contains),
      traces: publicAnswer(traces),
      approvedAt: isoDate(approvedAt),
    })),
    doubts: openDoubts(product).map(({ number, allergen, synonym }) => ({ version: number, allergen, synonym })),
    checks: doubts.flatMap(({ number, allergen, synonym, check }) =>
      check ? [{ version: number, allergen, synonym, reviewer: check.reviewer, at: isoDate(check.at) }] : [],
    ),
  };
}
