import { isHash } from "../domain/version";
import { openPhoto, savePhoto } from "../storage/photos";
import { noContent, Refusal } from "./responses";
import type { Call, Route } from "./router";

const MAX_BYTES = 15 * 1024 * 1024;

/** Las fotos solo se ven y se guardan con la clave de escritura. */
export const photoRoutes: Route[] = [
  { method: "PUT", path: "/v1/capture/photos/{hash}", key: "CAPTURE", limit: null, handle: save },
  { method: "GET", path: "/v1/capture/photos/{hash}", key: "CAPTURE", limit: null, handle: open },
];

async function save({ request, env, params }: Call): Promise<Response> {
  const hash = hashIn(params);
  const length = Number(request.headers.get("Content-Length") ?? NaN);
  if (!(length > 0 && length <= MAX_BYTES)) throw rejected("Está vacía o pasa de 15 MB");
  const bytes = await request.arrayBuffer();
  const start = new Uint8Array(bytes, 0, Math.min(3, bytes.byteLength));
  if (start[0] !== 0xff || start[1] !== 0xd8 || start[2] !== 0xff) throw rejected("No es un JPEG");
  if (!(await savePhoto(env.FILES, hash, bytes))) throw rejected("No coincide con su huella");
  return noContent();
}

async function open({ env, params }: Call): Promise<Response> {
  const photo = await openPhoto(env.FILES, hashIn(params));
  if (!photo) throw new Refusal("not_found");
  return new Response(photo.body, { headers: { "Content-Type": "image/jpeg", "Cache-Control": "no-store" } });
}

function hashIn({ hash }: Record<string, string>): string {
  if (!isHash(hash)) throw new Refusal("invalid_request");
  return hash;
}

const rejected = (reason: string) => new Refusal("rejected", { field: "photo", reason });
