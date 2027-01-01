import type { Env } from "../env";
import type { KeyType } from "../storage/keys";
import { checkKey } from "./keys";
import { countRequest, type Operation } from "./limits";
import { failure, Refusal } from "./responses";

export interface Call {
  request: Request;
  env: Env;
  params: Record<string, string>;
}

export interface Route {
  method: "GET" | "POST" | "PUT";
  /** Con `{nombre}` en las partes que cambian. */
  path: string;
  /** Clave que hace falta, o ninguna. */
  key: KeyType | null;
  limit: Operation | null;
  handle: (call: Call) => Response | Promise<Response>;
}

export function createRouter(routes: Route[]): (request: Request, env: Env) => Promise<Response> {
  return async (request, env) => {
    try {
      return await respond(routes, request, env);
    } catch (error) {
      return error instanceof Refusal ? failure(error.code, {}, error.details) : failure("server_error");
    }
  };
}

async function respond(routes: Route[], request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  if (url.protocol !== "https:" && !env.ALLOW_HTTP) return failure("https_required");
  const found = findRoute(routes, request.method, url.pathname);
  if (!found) return failure("unknown_route");
  const { route, params } = found;

  const limited = async (operation: Operation): Promise<Response | null> => {
    const result = await countRequest(env, request.headers.get("CF-Connecting-IP") ?? "", operation);
    return result.allowed ? null : failure("too_many_requests", { "Retry-After": String(result.retryAfter) });
  };

  const key = await checkKey(request, env.DB);
  if (key === "invalid" || (key === "none" && route.key)) return (await limited("wrongKey")) ?? failure("invalid_key");
  if (route.key && key !== route.key) return failure("wrong_key_type");
  const blocked = route.limit && key !== "CAPTURE" ? await limited(route.limit) : null;
  return blocked ?? (await route.handle({ request, env, params }));
}

function findRoute(routes: Route[], method: string, path: string): { route: Route; params: Record<string, string> } | null {
  for (const route of routes) {
    const params = route.method === method ? matchPath(route.path, path) : null;
    if (params) return { route, params };
  }
  return null;
}

function matchPath(pattern: string, path: string): Record<string, string> | null {
  const expected = pattern.split("/");
  const parts = path.split("/");
  if (expected.length !== parts.length) return null;
  const params: Record<string, string> = {};
  for (const [index, name] of expected.entries()) {
    const part = parts[index] ?? "";
    if (!name.startsWith("{")) {
      if (name !== part) return null;
      continue;
    }
    const value = decode(part);
    if (!value) return null;
    params[name.slice(1, -1)] = value;
  }
  return params;
}

function decode(part: string): string | null {
  try {
    return decodeURIComponent(part);
  } catch {
    return null;
  }
}
