import { expect, it } from "vitest";
import cases from "../../../shared-tests/names.json";
import { nameKey, searchKey } from "../../src/domain/names";

it.each(cases)("nombre «$text»", ({ text, key, nameKey: withoutPercentage }) => {
  expect(searchKey(text)).toBe(key);
  expect(nameKey(text)).toBe(withoutPercentage);
});
