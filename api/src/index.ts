import type { Env } from "./env";

export { RequestCounter } from "./http/limits";

export default {
  fetch: () => Response.json({ error: "unknown_route" }, { status: 404 }),
} satisfies ExportedHandler<Env>;
