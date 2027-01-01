# Contrato: app de captura, `/v1/capture/`

Solo con la clave de escritura, en `Authorization: Bearer`. Errores como en [`public-api.md`](public-api.md#errores), más los de abajo.
Con esta clave no se aplican los límites por IP.

| Petición | Para qué |
|---|---|
| `GET /session` | Comprobar la clave. Responde `204` |
| `POST /products/lookup` | Producto entero, con todas sus versiones, alias, motivos, huellas de las fotos y dudas |
| `GET /doubts` | Productos por revisar: código, nombre y dudas |
| `GET /synonyms` | Sinónimos guardados, con su fecha |
| `GET /photos/{sha256}` | Ver una foto |
| `PUT /photos/{sha256}` | Guardar una foto JPEG. Repetirla no cambia nada |
| `POST /changes` | Aplicar un cambio |

- `GET /doubts`: `{"products": [{"barcode", "name", "version", "doubts": [{"allergen", "synonym", "ingredient"}]}]}`. `synonym` es la forma con
  la que se compara e `ingredient`, como se escribió. Los retirados no salen.
- `GET /synonyms`: `{"synonyms": [{"name", "ingredientId", "at"}]}`.

La tabla de ingredientes se baja de la descarga pública.

## Cambios

Cada petición lleva uno: `{"changeId": "…", "type": "…", …}`.

| `type` | Datos |
|---|---|
| `version` | `barcode`, `baseNumber` (versión de la que parte, o vacío), `version` (contenido y huellas de las fotos ya subidas) y `accepted`, opcional: las dudas que se dieron por buenas al aprobar, cada una con `allergen` y `synonym` |
| `withdraw` | `barcode`, `reason` y `at` |
| `recover` | `barcode` |
| `synonym` | `name`, `ingredientId` (del catálogo) y `at` |
| `undo_synonym` | `name` |
| `check` | `barcode`, `version`, `allergen`, `synonym`, `reviewer` y `at`. Si esa duda ya no existe, se da por aplicado |

Los ingredientes nuevos no se mandan aparte: el servidor los saca de la lista de cada versión.

| Resultado | Respuesta | Qué hace la app |
|---|---|---|
| Aplicado, o ya lo estaba | `200`, con el número de versión si procede | Lo quita de la cola |
| Falta una foto | `409 missing_photo` | La sube y repite |
| El servidor tiene una versión posterior | `409 newer_version` | Pregunta al usuario |
| El producto está retirado | `409 withdrawn` | Pregunta al usuario |
| El nombre ya es sinónimo de otro | `409 synonym_taken`, con su `ingredientId` | Pide deshacer el anterior |
| Datos incompletos o incoherentes | `422 rejected`, con `field` y `reason` | Lo enseña y no lo repite |
| Clave anulada | `401` | Para la cola y pide otra |
| Sin red, `429`, `500` o `503` | | Reintenta sola |
