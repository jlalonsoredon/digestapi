// Envía productos inventados, uno en cada estado, a un servidor local en marcha. Se puede repetir.
//   CAPTURE_KEY=… node scripts/sample.mjs [http://127.0.0.1:8787]
import { createHash } from "node:crypto";

const server = process.argv[2] ?? "http://127.0.0.1:8787";
const key = process.env.CAPTURE_KEY;
if (!key) fail("Falta CAPTURE_KEY, la clave de escritura local");
if (!["127.0.0.1", "localhost"].includes(new URL(server).hostname)) fail("Solo para el servidor local");

const AT = "2027-01-01T10:00:00.000Z";
const photo = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff]), Buffer.from("foto inventada")]);
const hash = createHash("sha256").update(photo).digest("hex");

async function call(method, path, body) {
  const response = await fetch(`${server}/v1/capture/${path}`, { method, body, headers: { Authorization: `Bearer ${key}` } });
  const text = await response.text();
  if (!response.ok) fail(`${path}: ${response.status} ${text}`);
}

/** El identificador sale del contenido, así que repetirlo no cambia nada. */
function change(body) {
  const changeId = createHash("sha256").update(JSON.stringify(body)).digest("hex");
  return call("POST", "changes", JSON.stringify({ changeId, ...body }));
}

const product = (barcode, name, items, contains) =>
  change({
    type: "version", barcode, baseNumber: null,
    version: {
      name, brand: "Marca inventada", text: items.join(", "), items: items.map((text) => ({ text, level: 0 })),
      contains: contains.length > 0 ? { state: "listed", allergens: contains } : { state: "none_stated", allergens: [] },
      traces: { state: "unchecked", allergens: [] }, photos: [hash], reason: "FIRST", reviewer: "Ejemplo", approvedAt: AT, tableVersion: "ejemplo",
    },
  });

await call("PUT", `photos/${hash}`, photo);
await product("8400000000017", "Galletas inventadas", ["Harina de trigo", "azúcar", "lecitina de soja"], ["GLUTEN", "SOY"]);
await product("8400000000024", "Batido inventado", ["Agua", "lactopolvo inventado (3 %)"], []);
await product("8400000000031", "Sopa retirada", ["Agua", "sal"], []);
await change({ type: "synonym", name: "Lactopolvo inventado", ingredientId: "en:milk", at: AT });
await change({ type: "withdraw", barcode: "8400000000031", reason: "Ejemplo de retirada", at: AT });
console.log("\n8400000000017 aprobado\n8400000000024 por revisar (leche)\n8400000000031 retirado\n");

function fail(message) {
  console.error(message);
  process.exit(1);
}
