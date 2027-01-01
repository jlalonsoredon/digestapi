import { type Allergen, sortedAllergens } from "./allergens";
import { nameKey, searchKey, type Word, wordsOf } from "./names";

/** Alérgeno que trae un sinónimo y que no está marcado en «Contiene». */
export interface Doubt {
  allergen: Allergen;
  /** Forma con la que se compara. */
  synonym: string;
}

/** Lo que se sabe de cada nombre: los alérgenos del ingrediente si es un sinónimo, o nulo si es del catálogo, que manda. */
export type KnownNames = ReadonlyMap<string, readonly Allergen[] | null>;

const SIGNS = /[,;:.()[\]]/u;

/** Palabras del nombre más largo que se busca dentro de otro. El más largo del catálogo tiene 14. */
export const MAX_WORDS = 20;

/** Los 14, como los escribe la app. También tapan a un sinónimo más corto. */
const ALLERGEN_NAMES = new Set(
  [
    "gluten", "crustáceos", "huevo", "pescado", "cacahuete", "soja", "leche", "frutos de cáscara", "frutos secos", "apio", "mostaza", "sésamo",
    "sulfitos", "altramuces", "moluscos",
  ].map(searchKey),
);

/** Todos los nombres por los que hay que preguntar a la base para saber las dudas de estos ingredientes. */
export function candidateKeys(texts: readonly string[]): string[] {
  const keys = new Set<string>();
  for (const text of new Set(texts)) {
    keys.add(searchKey(text)).add(nameKey(text));
    for (const run of runsOf(text)) {
      for (let start = 0; start < run.length; start++) {
        let key = "";
        for (const word of run.slice(start, start + MAX_WORDS)) {
          key = key === "" ? word : `${key} ${word}`;
          keys.add(key);
        }
      }
    }
  }
  keys.delete("");
  return [...keys];
}

/** Las mismas reglas que la app: cuenta el nombre entero y, dentro de él, en cada posición el nombre más largo. */
export function doubtsOf(texts: readonly string[], marked: readonly Allergen[], known: KnownNames): Doubt[] {
  const found = new Set<string>();
  for (const text of new Set(texts)) {
    const whole = [searchKey(text), nameKey(text)].find((key) => known.has(key));
    if (whole !== undefined) found.add(whole);
    for (const run of runsOf(text)) for (const key of longestNames(run, known)) found.add(key);
  }
  return [...found].flatMap((synonym) =>
    sortedAllergens(known.get(synonym) ?? [])
      .filter((allergen) => !marked.includes(allergen))
      .map((allergen) => ({ allergen, synonym })),
  );
}

function* longestNames(run: string[], known: KnownNames): Generator<string> {
  let start = 0;
  while (start < run.length) {
    let size = Math.min(MAX_WORDS, run.length - start);
    let key = "";
    for (; size > 0; size--) {
      key = run.slice(start, start + size).join(" ");
      if (known.has(key) || ALLERGEN_NAMES.has(key)) break;
    }
    if (size > 0) yield key;
    start += Math.max(size, 1);
  }
}

/** Las palabras seguidas, cortadas en cada signo. */
function runsOf(text: string): string[][] {
  const runs: string[][] = [];
  let last: Word | undefined;
  for (const word of wordsOf(text)) {
    const run = runs.at(-1);
    if (!run || !last || SIGNS.test(text.slice(last.end, word.start))) runs.push([word.key]);
    else run.push(word.key);
    last = word;
  }
  return runs;
}
