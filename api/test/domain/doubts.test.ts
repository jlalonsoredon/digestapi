import { env } from "cloudflare:workers";
import { expect, it } from "vitest";
import shared from "../../../shared-tests/doubts.json";
import { parseCatalog } from "../../scripts/lib/catalog";
import type { Allergen } from "../../src/domain/allergens";
import { candidateKeys, doubtsOf, MAX_WORDS } from "../../src/domain/doubts";
import { nameKey, searchKey, wordsOf } from "../../src/domain/names";

const known = new Map<string, Allergen[] | null>();
for (const { name, ingredientId } of shared.synonyms) {
  const allergens = shared.catalog.find((found) => found.id === ingredientId)?.allergens ?? [];
  known.set(nameKey(name), allergens as Allergen[]);
}
for (const { names } of shared.catalog) for (const name of names) known.set(searchKey(name), null);

it.each(shared.cases)("caso compartido: $about", ({ items, contains, doubts }) => {
  // Solo se sabe de lo que se ha preguntado a la base.
  const asked = new Map([...known].filter(([key]) => candidateKeys(items).includes(key)));
  expect(doubtsOf(items, contains as Allergen[], asked).map(({ allergen, synonym }) => `${allergen} ${synonym}`)).toEqual(doubts);
});

it("pregunta por el nombre entero y por sus trozos, sin pasar por encima de un signo", () => {
  expect(candidateKeys(["Polvo de lacto (2 %)", "a, b"]).sort()).toEqual(
    ["2", "a", "a b", "b", "de", "de lacto", "lacto", "polvo", "polvo de", "polvo de lacto", "polvo de lacto 2"].sort(),
  );
  expect(candidateKeys(["***"])).toEqual([]);
});

it("un texto enorme sin signos no dispara las combinaciones", () => {
  expect(candidateKeys([Array.from({ length: 3000 }, (_, index) => `p${String(index)}`).join(" ")]).length).toBeLessThan(70_000);
});

it.skipIf(env.TEST_CATALOG === "")("ningún nombre de la tabla real pasa del máximo de palabras", () => {
  const longest = parseCatalog(env.TEST_CATALOG).ingredients.flatMap(({ names }) => names.map((name) => wordsOf(name).length));
  expect(Math.max(...longest)).toBeLessThanOrEqual(MAX_WORDS);
});
