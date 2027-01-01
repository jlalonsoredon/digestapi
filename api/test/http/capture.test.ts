import { beforeAll, expect, it } from "vitest";
import { loadCatalog } from "../catalog";
import { barcode, captureLookup, change, content, savePhoto } from "../products";

beforeAll(() => loadCatalog());

it("la app recibe el producto entero, igual que lo envió", async () => {
  const code = barcode(1);
  const photos = [await savePhoto("uno"), await savePhoto("dos")];
  const first = content(photos);
  const second = content([photos[1] ?? ""], { reason: "LABEL_CHANGED", name: "Nueva", traces: { state: "listed", allergens: ["MILK", "NUTS"] } });
  await change({ type: "version", barcode: code, baseNumber: null, version: first });
  await change({ type: "version", barcode: code, baseNumber: 1, version: second });
  expect(await captureLookup(code)).toEqual({
    status: 200,
    body: {
      barcode: code, status: "approved", withdrawnAt: null, withdrawnReason: null,
      versions: [{ number: 1, ...first }, { number: 2, ...second }],
      doubts: [], checks: [],
    },
  });
});

it("lo que no está y lo que no es un código", async () => {
  expect(await captureLookup(barcode(2))).toEqual({ status: 404, body: { error: "not_found" } });
  expect(await captureLookup("123")).toEqual({ status: 400, body: { error: "invalid_barcode" } });
});
