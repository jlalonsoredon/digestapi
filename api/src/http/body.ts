import { Refusal } from "./responses";

const MAX_BYTES = 16 * 1024;

export type Body = Record<string, unknown>;

/** El cuerpo de la petición, que tiene que ser un objeto JSON. */
export async function readBody(request: Request, maxBytes = MAX_BYTES): Promise<Body> {
  if (Number(request.headers.get("Content-Length") ?? 0) > maxBytes) throw new Refusal("invalid_request");
  const text = await request.text();
  if (text.length > maxBytes) throw new Refusal("invalid_request");
  const body = parse(text);
  if (typeof body !== "object" || body === null || Array.isArray(body)) throw new Refusal("invalid_request");
  return body as Body;
}

function parse(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
