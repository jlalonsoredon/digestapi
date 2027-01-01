import { noContent } from "./responses";
import type { Route } from "./router";

/** Lo que solo puede hacer la app de captura. */
export const captureRoutes: Route[] = [
  { method: "GET", path: "/v1/capture/session", key: "CAPTURE", limit: null, handle: noContent },
];
