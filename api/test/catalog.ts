import { env } from "cloudflare:workers";
import { catalogFile, catalogSql, downloadPart, parseCatalog } from "../scripts/lib/catalog";

/** Tabla inventada con el mismo formato que la real. */
export const TABLE = [
  "#version\tv1",
  "en:sugar\t1\tAzúcar\t",
  "en:soya-lecithin\t0\tE322 de soja\tSOY",
  "en:soya-lecithin\t1\tLecitina de soja\tSOY",
  "en:milk\t1\tLeche\tMILK",
  "en:surimi\t1\tSurimi\tFISH,EGG",
  "en:surimi\t0\tPalitos d'mar\tCRUSTACEANS",
  "en:shared-main\t1\tNombre común\t",
  "en:shared-other\t1\tOtro principal\t",
  "en:shared-other\t0\tNombre común\t",
].join("\n");

export async function loadCatalog(table = TABLE): Promise<void> {
  const catalog = parseCatalog(table);
  await env.FILES.put(catalogFile(catalog.version), downloadPart(catalog));
  await env.DB.batch(catalogSql(catalog).map((sql) => env.DB.prepare(sql)));
}
