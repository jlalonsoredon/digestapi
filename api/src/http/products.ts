import type { Answer } from "../domain/version";
import { readProduct, type StoredDoubt, type StoredProduct } from "../storage/products";
import { barcodeIn } from "./barcode";
import { json, Refusal } from "./responses";
import type { Call, Route } from "./router";

/** Lo que consulta Digestario: por código y de uno en uno. */
export const productRoutes: Route[] = [
  { method: "POST", path: "/v1/products/lookup", key: "READ", limit: "products", handle: lookup },
];

async function lookup({ request, env }: Call): Promise<Response> {
  const product = await readProduct(env.DB, await barcodeIn(request), true);
  if (!product) throw new Refusal("not_found");
  return json(publicProduct(product));
}

export const isoDate = (time: number): string => new Date(time).toISOString();

export const publicAnswer = ({ state, allergens }: Answer) => ({ state: state.toLowerCase(), allergens });

export const publicDoubt = ({ allergen, ingredient }: StoredDoubt) => ({ allergen, ingredient });

/** Las de la última versión que nadie ha mirado. */
export function openDoubts({ versions, doubts }: StoredProduct): StoredDoubt[] {
  const last = versions.at(-1)?.number;
  return doubts.filter((doubt) => doubt.number === last && !doubt.check);
}

export function statusOf(product: StoredProduct): "approved" | "needs_review" | "withdrawn" {
  if (product.withdrawn) return "withdrawn";
  return openDoubts(product).length > 0 ? "needs_review" : "approved";
}

/** Solo lo que Digestario puede ver: ni alias, ni fotos, ni motivos, ni otras versiones. */
function publicProduct(product: StoredProduct): object {
  const status = statusOf(product);
  const { barcode, withdrawn, versions } = product;
  if (withdrawn) return { status, barcode, withdrawnAt: isoDate(withdrawn.at) };
  const last = versions.at(-1);
  if (!last) throw new Error("Producto sin versiones");
  return {
    status,
    barcode,
    name: last.name,
    brand: last.brand.trim() || null,
    ingredientsText: last.text,
    ingredients: last.items.map(({ text, level, ingredientId, recognized }) => ({ text, level, ingredientId, recognized })),
    contains: publicAnswer(last.contains),
    traces: publicAnswer(last.traces),
    doubts: openDoubts(product).map(publicDoubt),
    reviewedAt: isoDate(last.approvedAt),
    version: last.number,
    source: "Digestapi",
  };
}
