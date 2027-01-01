import { env, exports } from "cloudflare:workers";
import { newKey, request } from "./http/helpers";

/** Foto inventada: los tres primeros bytes de un JPEG y un texto. */
export function photo(text: string): Uint8Array<ArrayBuffer> {
  return new Uint8Array([0xff, 0xd8, 0xff, ...new TextEncoder().encode(text)]);
}

export async function hashOf(bytes: Uint8Array<ArrayBuffer>): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  return Array.from(digest, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

export async function savePhoto(text: string): Promise<string> {
  const bytes = photo(text);
  const hash = await hashOf(bytes);
  await env.FILES.put(`photos/${hash}`, bytes);
  return hash;
}

/** Código válido a partir de un número. */
export function barcode(number: number): string {
  const body = `84${String(number).padStart(10, "0")}`;
  let sum = 0;
  for (let index = 0; index < 12; index++) sum += Number(body.charAt(index)) * (index % 2 === 0 ? 1 : 3);
  return body + String((10 - (sum % 10)) % 10);
}

export const content = (photos: string[], changes: Record<string, unknown> = {}) => ({
  name: "Galletas",
  brand: "Marca",
  text: "Azúcar, lecitina de soja (2 %), zzz",
  items: [
    { text: "Azúcar", level: 0 },
    { text: "lecitina de soja (2 %)", level: 0 },
    { text: "zzz", level: 0 },
  ],
  contains: { state: "listed", allergens: ["SOY"] },
  traces: { state: "unchecked", allergens: [] },
  photos,
  reason: "FIRST",
  reviewer: "Ana",
  approvedAt: "2027-01-01T10:00:00.000Z",
  tableVersion: "v1",
  ...changes,
});

let captureKey: Promise<string> | undefined;
let readKey: Promise<string> | undefined;
export const capture = () => (captureKey ??= newKey("CAPTURE", "app"));
export const read = () => (readKey ??= newKey("READ", "digestario"));

export interface Answer {
  status: number;
  body: Record<string, unknown>;
}

async function call(path: string, key: string, body: unknown): Promise<Answer> {
  const response = await exports.default.fetch(request(path, { key, body }));
  return { status: response.status, body: await response.json<Record<string, unknown>>() };
}

export const change = async (body: Record<string, unknown>) =>
  call("/v1/capture/changes", await capture(), { changeId: crypto.randomUUID(), ...body });
export const lookup = async (code: string) => call("/v1/products/lookup", await read(), { barcode: code });
export const captureLookup = async (code: string) => call("/v1/capture/products/lookup", await capture(), { barcode: code });

/** Envía una versión y comprueba que se ha aceptado. */
export async function send(code: string, baseNumber: number | null = null, changes: Record<string, unknown> = {}): Promise<Answer> {
  const reason = baseNumber === null ? "FIRST" : "ERROR_FIXED";
  const version = content([await savePhoto(code)], { reason, ...changes });
  const answer = await change({ type: "version", barcode: code, baseNumber, version });
  if (answer.status !== 200) throw new Error(JSON.stringify(answer));
  return answer;
}

