import { existsSync, readFileSync } from "node:fs";
import { cloudflareTest, readD1Migrations } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

// La tabla real está fuera del repositorio. Sin ella, sus pruebas se saltan y quedan las de la tabla inventada.
const table = `${import.meta.dirname}/../datos/app-captura/ingredients.tsv`;
const TEST_CATALOG = existsSync(table) ? readFileSync(table, "utf8") : "";

export default defineConfig({
  plugins: [
    cloudflareTest(async () => ({
      remoteBindings: false,
      wrangler: { configPath: "./wrangler.jsonc" },
      miniflare: { bindings: { IP_SALT: "sal de prueba", TEST_CATALOG, TEST_MIGRATIONS: await readD1Migrations(`${import.meta.dirname}/migrations`) } },
    })),
  ],
  test: { setupFiles: ["./test/apply-migrations.ts"] },
});
