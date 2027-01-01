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

La tabla de ingredientes se baja de la descarga pública.

## Cambios

Cada petición lleva uno: `{"changeId": "…", "type": "…", …}`.

| `type` | Datos |
|---|---|
| `version` | Código, `baseNumber` (versión de la que parte, o vacío), contenido, fotos ya subidas y dudas que se dieron por buenas al aprobar |
| `withdraw` | Código, motivo y fecha |
| `recover` | Código |
| `synonym` | Nombre, ingrediente del catálogo y fecha |
| `undo_synonym` | Nombre |
| `check` | Código, versión, alérgeno, sinónimo, alias y fecha |

Los ingredientes nuevos no se mandan aparte: el servidor los saca de la lista de cada versión.

| Resultado | Respuesta | Qué hace la app |
|---|---|---|
| Aplicado, o ya lo estaba | `200`, con el número de versión si procede | Lo quita de la cola |
| Falta una foto | `409 missing_photo` | La sube y repite |
| El servidor tiene una versión posterior | `409 newer_version` | Pregunta al usuario |
| El producto está retirado | `409 withdrawn` | Pregunta al usuario |
| El nombre ya es sinónimo de otro | `409 synonym_taken` | Pide deshacer el anterior |
| Datos incompletos o incoherentes | `422 rejected`, con `field` y `reason` | Lo enseña y no lo repite |
| Clave anulada | `401` | Para la cola y pide otra |
| Sin red, `429`, `500` o `503` | | Reintenta sola |
