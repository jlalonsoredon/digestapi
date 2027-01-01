import type { Env } from "./env";
import { captureRoutes } from "./http/capture";
import { ingredientRoutes } from "./http/ingredients";
import { productRoutes } from "./http/products";
import { createRouter } from "./http/router";

export { RequestCounter } from "./http/limits";

export default { fetch: createRouter([...productRoutes, ...ingredientRoutes, ...captureRoutes]) } satisfies ExportedHandler<Env>;
