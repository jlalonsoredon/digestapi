# Guía de comprobación: envío y consulta de la API

Todo con productos inventados y en local, sin cuenta de Cloudflare.

## Preparar

Desde `api/`, en PowerShell. La base local queda en `api/.wrangler/`, fuera del repositorio. Cada clave se enseña una sola vez.

```powershell
npm ci
Copy-Item .dev.vars.example .dev.vars
npx wrangler d1 migrations apply DB --local
node scripts/catalog.mjs
node scripts/keys.mjs create capture "local"
node scripts/keys.mjs create read "local-consulta"
npx wrangler dev
```

El catálogo se lee de `datos/app-captura/ingredients.tsv`, que no está en el repositorio. Con el servidor en marcha, en otro terminal,
tres productos inventados: uno aprobado, uno por revisar y uno retirado.

```powershell
$env:CAPTURE_KEY = "la clave de escritura"
node scripts/sample.mjs
```

Consultar uno:

```powershell
$body = '{"barcode":"8400000000024"}'
Invoke-RestMethod http://127.0.0.1:8787/v1/products/lookup -Method Post -Body $body -Headers @{ Authorization = "Bearer la clave de consulta" }
```

Para que la app del emulador llegue al servidor local, añadir esta línea a `capture-app/local.properties`, que no se sube al repositorio, y
volver a compilar. Solo la versión de desarrollo admite conexiones sin cifrar, y únicamente a `localhost`.

```properties
server.url=http://localhost:8787
```

Con el emulador abierto, y otra vez cada vez que se reinicie:

```powershell
adb reverse tcp:8787 tcp:8787
```

Después, en la app, Ajustes → pegar la clave de escritura.

## Pruebas automáticas

| Dónde | Comando | Comprueba |
|---|---|---|
| `api/` | `npm run typecheck`, `npm run lint`, `npm test` | Tipos, estilo, reglas, base, rutas y contratos |
| `capture-app/` | Los de la [`002`](../002-captura-movil/quickstart.md) | Cola, conflictos, clave y pantallas |
| Los dos | `shared-tests/`, dentro de los anteriores | Que la app y el servidor comparan nombres, códigos y dudas igual |

## Recorridos

Con el servidor local y el emulador:

1. **Envío** (historia 1 y CE-002): aprobar 20 productos cortando la conexión en momentos distintos. Llegan los 20, una sola vez.
2. **Estados** (historia 2 y CE-004): consultar uno aprobado, uno por revisar, uno retirado, uno que no existe y un código mal
   escrito, y provocar un fallo interno.
3. **Ingredientes** (historia 3 y CE-006): comparar la descarga con la búsqueda de cada nombre.
4. **Móvil nuevo** (historia 4 y CE-005): borrar los datos de la app, poner la clave y escanear todos los productos.
5. **Conflicto** (historia 4): aprobar sin conexión uno que ya está y probar las dos respuestas.
6. **Sinónimos** (historia 5): guardar y deshacer uno que afecte a productos que no están en el móvil.
7. **Claves** (historia 6): cada operación sin clave, con cada tipo y con una anulada; superar cada límite.
8. **Rastro** (CE-007): revisar la base, el espacio de fotos y la configuración de registros después de todo lo anterior.

### Resultado del 2027-01-02, en local

| Recorrido | Resultado |
|---|---|
| 1 | 20 productos con 214 conexiones cortadas en momentos distintos, también después de que el servidor aplicara el cambio: llegan los 20, una sola vez |
| 2 | Cada estado con su respuesta. El fallo interno lo cubren las pruebas automáticas |
| 3 | 45 nombres al azar: la búsqueda y la descarga coinciden en los 45 |
| 4 | App sin datos: reconoce el aprobado, el retirado y el que está por revisar |
| 5 | Las dos respuestas, y también con el producto retirado en el servidor |
| 6 | El sinónimo pone en duda los tres productos; al confirmarlo o deshacerlo, la duda desaparece |
| 7 | Cada operación rechaza la clave que no le corresponde; los cuatro límites cortan |
| 8 | La base no tiene IP ni consultas, y los registros están apagados. Falta repetirlo en Cloudflare |

## Con la publicación de prueba

Medir CE-001, CE-003 y el cálculo de cada petición, que en local no se limita, y repetir el recorrido 8 en el panel de Cloudflare.
