export type BarcodeError = "WrongCheckDigit" | "StoreInternal" | "NotAProductCode";

/** Código de producto: 13 cifras, u 8 si es EAN-8. Un UPC lleva un cero delante. */
export function parseBarcode(written: string): { barcode: string } | { error: BarcodeError } {
  const digits = written.replace(/\s/gu, "");
  if (!/^(?:\d{8}|\d{12,13})$/u.test(digits)) return { error: "NotAProductCode" };
  const barcode = digits.length === 12 ? `0${digits}` : digits;
  if (!hasValidCheckDigit(barcode)) return { error: "WrongCheckDigit" };
  return isStoreInternal(barcode) ? { error: "StoreInternal" } : { barcode };
}

function hasValidCheckDigit(barcode: string): boolean {
  let sum = 0;
  for (let index = 0; index < barcode.length; index++) {
    sum += Number(barcode.charAt(barcode.length - 1 - index)) * (index % 2 === 0 ? 1 : 3);
  }
  return sum % 10 === 0;
}

function isStoreInternal(barcode: string): boolean {
  return (barcode.length === 8 ? /^(?:0|2)/u : /^(?:02|04|2)/u).test(barcode);
}
