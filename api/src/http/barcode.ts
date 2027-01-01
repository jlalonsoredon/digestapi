import { parseBarcode } from "../domain/barcode";
import { readBody } from "./body";
import { Refusal } from "./responses";

/** El código por el que se pregunta, ya comprobado. */
export async function barcodeIn(request: Request): Promise<string> {
  const { barcode } = await readBody(request);
  if (typeof barcode !== "string") throw new Refusal("invalid_request");
  const result = parseBarcode(barcode);
  if ("error" in result) throw new Refusal("invalid_barcode");
  return result.barcode;
}
