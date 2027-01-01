import { type Allergen, isAllergen, sortedAllergens } from "./allergens";
import { sha256 } from "./hash";
import { nameKey, searchKey, withoutPercentage } from "./names";

export const REASONS = ["FIRST", "LABEL_CHANGED", "ERROR_FIXED"] as const;
export type Reason = (typeof REASONS)[number];
export type AnswerState = "LISTED" | "NONE_STATED" | "UNCHECKED";

export interface Answer {
  state: AnswerState;
  allergens: Allergen[];
}

export interface VersionItem {
  text: string;
  level: number;
  key: string;
  nameKey: string;
  /** El texto sin el porcentaje del final. */
  name: string;
}

export interface Version {
  number: number;
  name: string;
  brand: string;
  text: string;
  items: VersionItem[];
  contains: Answer;
  traces: Answer;
  /** Huellas, en orden. */
  photos: string[];
  reason: Reason;
  reviewer: string;
  approvedAt: number;
  tableVersion: string;
}

export interface Rejection {
  field: string;
  reason: string;
}

const MAX_PHOTOS = 4;
const MAX_ITEMS = 1000;
const MAX_TEXT = 20_000;
const MAX_NAME = 500;

export const isHash = (value: unknown): value is string => typeof value === "string" && /^[0-9a-f]{64}$/u.test(value);

/** Una versión con todo lo que exige aprobarla, aunque la app ya lo haya comprobado. */
export function parseVersion(body: unknown, number: number): { version: Version } | { rejected: Rejection } {
  if (typeof body !== "object" || body === null || Array.isArray(body)) return rejected("version", "Falta la versión");
  const sent = body as Record<string, unknown>;

  const { name, brand, text, photos, reason, reviewer, tableVersion } = sent;
  if (!isText(name, MAX_NAME)) return rejected("name", "Falta el nombre o es demasiado largo");
  if (typeof brand !== "string" || brand.length > MAX_NAME) return rejected("brand", "La marca no es válida");
  if (!isText(text, MAX_TEXT)) return rejected("text", "Falta el texto o es demasiado largo");
  const items = parseItems(sent["items"]);
  if (!items) return rejected("items", "La lista de ingredientes no es válida");
  const contains = parseAnswer(sent["contains"]);
  if (!contains) return rejected("contains", "La respuesta de «Contiene» no es válida");
  const traces = parseAnswer(sent["traces"]);
  if (!traces) return rejected("traces", "La respuesta de «Trazas» no es válida");
  if (!Array.isArray(photos) || photos.length < 1 || photos.length > MAX_PHOTOS || !photos.every(isHash)) {
    return rejected("photos", "Una versión lleva de una a cuatro fotos");
  }
  if (!isReason(reason)) return rejected("reason", "El motivo no es válido");
  if ((number === 1) !== (reason === "FIRST")) return rejected("reason", "Solo la primera versión es la primera captura");
  if (!isText(reviewer, MAX_NAME)) return rejected("reviewer", "Falta quién lo revisa");
  const approvedAt = parseDate(sent["approvedAt"]);
  if (approvedAt === null) return rejected("approvedAt", "La fecha no es válida");
  if (!isText(tableVersion, MAX_NAME)) return rejected("tableVersion", "Falta la versión de la tabla");

  return { version: { number, name, brand, text, items, contains, traces, photos, reason, reviewer, approvedAt, tableVersion } };
}

/** Igual solo si lo es todo el contenido. */
export const fingerprint = (barcode: string, version: Version): Promise<string> =>
  sha256(
    JSON.stringify([
      barcode, version.number, version.name, version.brand, version.text, version.items.map(({ text, level }) => [text, level]),
      version.contains.state, version.contains.allergens, version.traces.state, version.traces.allergens, version.photos,
      version.reason, version.reviewer, version.approvedAt, version.tableVersion,
    ]),
  );

export const isText = (value: unknown, max: number): value is string =>
  typeof value === "string" && value.trim() !== "" && value.length <= max;

/** Fecha ISO 8601 en UTC, en milisegundos. */
export function parseDate(value: unknown): number | null {
  if (typeof value !== "string" || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/u.test(value)) return null;
  const time = Date.parse(value);
  return Number.isNaN(time) ? null : time;
}

const isReason = (value: unknown): value is Reason => (REASONS as readonly unknown[]).includes(value);

function parseItems(value: unknown): VersionItem[] | null {
  if (!Array.isArray(value) || value.length > MAX_ITEMS) return null;
  const items: VersionItem[] = [];
  for (const sent of value as unknown[]) {
    const { text, level } = (sent ?? {}) as Record<string, unknown>;
    if (!isText(text, MAX_TEXT) || typeof level !== "number" || !Number.isInteger(level) || level < 0) return null;
    items.push({ text, level, key: searchKey(text), nameKey: nameKey(text), name: withoutPercentage(text) });
  }
  return items;
}

function parseAnswer(value: unknown): Answer | null {
  const { state, allergens } = (value ?? {}) as Record<string, unknown>;
  if (!Array.isArray(allergens) || !allergens.every(isAllergen)) return null;
  const sorted = sortedAllergens(allergens);
  if (sorted.length !== allergens.length) return null;
  if (state === "listed") return sorted.length > 0 ? { state: "LISTED", allergens: sorted } : null;
  if (sorted.length > 0) return null;
  if (state === "none_stated") return { state: "NONE_STATED", allergens: [] };
  return state === "unchecked" ? { state: "UNCHECKED", allergens: [] } : null;
}

const rejected = (field: string, reason: string): { rejected: Rejection } => ({ rejected: { field, reason } });
