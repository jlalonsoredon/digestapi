import { expect, it } from "vitest";
import source from "../wrangler.jsonc?raw";

interface Target {
  name: string;
  d1_databases: { binding: string; database_name: string }[];
  r2_buckets: { binding: string; bucket_name: string }[];
  vars?: Record<string, unknown>;
}
interface Config extends Target {
  send_metrics: boolean;
  observability: { enabled: boolean; logs: { enabled: boolean; invocation_logs: boolean }; traces: { enabled: boolean } };
  env: Record<"staging" | "production", Target & { observability?: unknown }>;
}

const config = JSON.parse(source.replace(/^\s*\/\/.*$/gm, "")) as Config;
const targets = [config, config.env.staging, config.env.production];

it("no se guarda ningún registro de las peticiones", () => {
  expect(config.observability).toEqual({
    enabled: false,
    logs: { enabled: false, invocation_logs: false },
    traces: { enabled: false },
  });
  // Un entorno hereda los registros de la raíz si no los cambia.
  expect(config.env.staging.observability).toBeUndefined();
  expect(config.env.production.observability).toBeUndefined();
  expect(config.send_metrics).toBe(false);
});

it("las pruebas y la producción no comparten nada", () => {
  const names = (pick: (target: Target) => string | undefined) => new Set(targets.map(pick)).size;
  expect(names((target) => target.name)).toBe(3);
  expect(names((target) => target.d1_databases[0]?.database_name)).toBe(3);
  expect(names((target) => target.r2_buckets[0]?.bucket_name)).toBe(3);
});

it("la configuración no lleva claves ni datos de la cuenta", () => {
  expect(source).not.toMatch(/account_id|secret|token|api_key|[0-9a-f]{32}|\.workers\.dev/i);
});

it("los límites son los mismos en todas partes, y sin cifrar solo se admite en local", () => {
  const limits = {
    products: { requests: 60, seconds: 60 },
    ingredientSearch: { requests: 60, seconds: 60 },
    ingredientDownload: { requests: 10, seconds: 3600 },
    wrongKey: { requests: 10, seconds: 60 },
  };
  expect(targets.map((target) => target.vars)).toEqual([
    { ALLOW_HTTP: true, LIMITS: limits },
    { ALLOW_HTTP: false, LIMITS: limits },
    { ALLOW_HTTP: false, LIMITS: limits },
  ]);
});
