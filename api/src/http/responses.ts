/** Valores de `error` del contrato. Una respuesta nunca lleva detalles internos. */
const STATUS = {
  invalid_barcode: 400,
  invalid_request: 400,
  invalid_key: 401,
  wrong_key_type: 403,
  https_required: 403,
  not_found: 404,
  unknown_route: 404,
  too_many_requests: 429,
  server_error: 500,
} as const;

export type ErrorCode = keyof typeof STATUS;

const NO_STORE = { "Cache-Control": "no-store" };

export const json = (body: unknown, status = 200, headers: Record<string, string> = {}): Response =>
  Response.json(body, { status, headers: { ...NO_STORE, ...headers } });

export const noContent = (): Response => new Response(null, { status: 204, headers: NO_STORE });

export const failure = (error: ErrorCode, headers: Record<string, string> = {}): Response => json({ error }, STATUS[error], headers);

/** Para dejar de atender una petición desde cualquier punto. */
export class Refusal extends Error {
  constructor(readonly code: ErrorCode) {
    super(code);
  }
}
