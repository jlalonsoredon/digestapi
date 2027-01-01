import { expect, it } from "vitest";
import { parseVersion } from "../../src/domain/version";
import { content } from "../products";

const SHA = "a".repeat(64);
const parse = (changes: Record<string, unknown> = {}, number = 1) => parseVersion(content([SHA], changes), number);

it("acepta una versión completa", () => {
  expect(parse()).toEqual({
    version: {
      number: 1, name: "Galletas", brand: "Marca", text: "Azúcar, lecitina de soja (2 %), zzz",
      items: [
        { text: "Azúcar", level: 0, key: "azucar", nameKey: "azucar", name: "Azúcar" },
        { text: "lecitina de soja (2 %)", level: 0, key: "lecitina de soja 2", nameKey: "lecitina de soja", name: "lecitina de soja" },
        { text: "zzz", level: 0, key: "zzz", nameKey: "zzz", name: "zzz" },
      ],
      contains: { state: "LISTED", allergens: ["SOY"] },
      traces: { state: "UNCHECKED", allergens: [] },
      photos: [SHA], reason: "FIRST", reviewer: "Ana", approvedAt: Date.UTC(2027, 0, 1, 10), tableVersion: "v1",
    },
  });
});

it("la marca puede faltar y la lista puede estar vacía", () => {
  expect(parse({ brand: "" })).toHaveProperty("version.brand", "");
  expect(parse({ items: [] })).toHaveProperty("version.items", []);
  expect(parse({ contains: { state: "none_stated", allergens: [] } })).toHaveProperty("version.contains.state", "NONE_STATED");
});

it.each([
  ["name", { name: " " }],
  ["name", { name: 5 }],
  ["name", { name: "x".repeat(501) }],
  ["brand", { brand: null }],
  ["text", { text: "" }],
  ["text", { text: "x".repeat(20_001) }],
  ["items", { items: "Azúcar" }],
  ["items", { items: [{ text: " ", level: 0 }] }],
  ["items", { items: [{ text: "Azúcar", level: -1 }] }],
  ["items", { items: [{ text: "Azúcar", level: 1.5 }] }],
  ["items", { items: [null] }],
  ["items", { items: Array(1001).fill({ text: "a", level: 0 }) }],
  ["contains", { contains: { state: "listed", allergens: [] } }],
  ["contains", { contains: { state: "none_stated", allergens: ["MILK"] } }],
  ["contains", { contains: { state: "unchecked", allergens: ["MILK"] } }],
  ["contains", { contains: { state: "listed", allergens: ["WHEAT"] } }],
  ["contains", { contains: { state: "listed", allergens: ["MILK", "MILK"] } }],
  ["contains", { contains: undefined }],
  ["traces", { traces: { state: "no", allergens: [] } }],
  ["photos", { photos: [] }],
  ["photos", { photos: Array(5).fill(SHA) }],
  ["photos", { photos: ["../otra"] }],
  ["photos", { photos: ["A".repeat(64)] }],
  ["reason", { reason: "OTHER" }],
  ["reason", { reason: "ERROR_FIXED" }],
  ["reviewer", { reviewer: "" }],
  ["approvedAt", { approvedAt: "ayer" }],
  ["approvedAt", { approvedAt: 5 }],
  ["approvedAt", { approvedAt: "2027-01-01" }],
  ["tableVersion", { tableVersion: "" }],
])("dice qué campo falla: %s %j", (field, changes) => {
  expect(parse(changes)).toEqual({ rejected: { field, reason: expect.stringMatching(/\w/u) as string } });
});

it("solo la primera es la primera captura", () => {
  expect(parse({}, 2)).toHaveProperty("rejected.field", "reason");
  expect(parse({ reason: "LABEL_CHANGED" }, 2)).toHaveProperty("version.number", 2);
});

it("lo que no es una versión", () => {
  for (const body of [null, 3, [], undefined]) expect(parseVersion(body, 1)).toHaveProperty("rejected.field", "version");
});
