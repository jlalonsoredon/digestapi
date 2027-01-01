import { execFileSync } from "node:child_process";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const script = join(dirname(createRequire(import.meta.url).resolve("wrangler/package.json")), "bin", "wrangler.js");

export const BUCKETS = { local: "digestapi-local", staging: "digestapi-staging", production: "digestapi" };

/** Dónde actúa: en local si no se dice otra cosa. */
export function target(env) {
  if (env === undefined) return ["--local"];
  if (env !== "staging" && env !== "production") throw new Error("El entorno es staging o production");
  return ["--env", env, "--remote"];
}

export function wrangler(...args) {
  execFileSync(process.execPath, [script, ...args], {
    cwd: fileURLToPath(new URL("../..", import.meta.url)),
    env: { ...process.env, WRANGLER_HIDE_BANNER: "true" },
    stdio: ["ignore", "ignore", "inherit"],
  });
}
