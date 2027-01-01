import { expect, it } from "vitest";
import cases from "../../../shared-tests/barcodes.json";
import { parseBarcode } from "../../src/domain/barcode";

it.each(cases)("código «$written»", ({ written, barcode, error }) => {
  expect(parseBarcode(written)).toEqual(error === undefined ? { barcode } : { error });
});
