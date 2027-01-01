import type { Limits, RequestCounter } from "./http/limits";

export interface Env {
  DB: D1Database;
  FILES: R2Bucket;
  COUNTERS: DurableObjectNamespace<RequestCounter>;
  LIMITS: Limits;
  /** Solo en local. */
  ALLOW_HTTP: boolean;
  /** Secreto con el que se oculta la IP. */
  IP_SALT: string;
}
