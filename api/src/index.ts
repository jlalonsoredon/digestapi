import type { Env } from "./env";
import { captureRoutes } from "./http/capture";
import { ingredientRoutes } from "./http/ingredients";
import { createRouter } from "./http/router";

export { RequestCounter } from "./http/limits";

export default { fetch: createRouter([...ingredientRoutes, ...captureRoutes]) } satisfies ExportedHandler<Env>;
