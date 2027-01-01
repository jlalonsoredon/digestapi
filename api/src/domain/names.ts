const WORD = /[\p{L}\p{M}\p{N}]+/gu;
const PERCENTAGE = /\(?[ \t\n\v\f\r]*(?:(?:m[ií]n|m[aá]x)\.?[ \t\n\v\f\r]*)?\d+(?:[.,]\d+)?[ \t\n\v\f\r]*%[ \t\n\v\f\r]*\)?/giu;

export interface Word {
  /** En minúsculas y sin tildes. */
  key: string;
  start: number;
  end: number;
}

export function wordsOf(text: string): Word[] {
  return [...text.matchAll(WORD)].map((match) => ({
    key: match[0].normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase(),
    start: match.index,
    end: match.index + match[0].length,
  }));
}

/** Forma con la que se comparan los nombres. */
export function searchKey(text: string): string {
  return wordsOf(text)
    .map((word) => word.key)
    .join(" ");
}

/** La misma, sin porcentajes. */
export function nameKey(text: string): string {
  return searchKey(text.replace(PERCENTAGE, " "));
}

const FINAL_PERCENTAGE =
  /[ \t\n\v\f\r]*\(?[ \t\n\v\f\r]*(?:(?:m[ií]n|m[aá]x)\.?[ \t\n\v\f\r]*)?\d+(?:[.,]\d+)?[ \t\n\v\f\r]*%[ \t\n\v\f\r]*\)?$/iu;

/** Lo escrito en la etiqueta sin el porcentaje del final. */
export const withoutPercentage = (text: string): string => text.replace(FINAL_PERCENTAGE, "").trim() || text.trim();

/** Las formas de un ingrediente de la etiqueta. */
export interface Names {
  key: string;
  nameKey: string;
  /** El texto sin el porcentaje del final. */
  name: string;
}

export const namesOf = (text: string): Names => ({ key: searchKey(text), nameKey: nameKey(text), name: withoutPercentage(text) });
