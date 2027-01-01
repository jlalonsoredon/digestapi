import type { RequestCounter } from "./http/limits";

export interface Env {
  DB: D1Database;
  FILES: R2Bucket;
  COUNTERS: DurableObjectNamespace<RequestCounter>;
}
