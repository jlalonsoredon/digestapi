# Contrato: consulta, `/v1/`

Para Digestario y para quien use la tabla de ingredientes. JSON en UTF-8 y solo HTTPS. Dentro de `/v1/` solo se añaden campos: quien la
use debe ignorar los que no conozca.

## Producto

`POST /v1/products/lookup`, con `Authorization: Bearer {clave de consulta}` y cuerpo `{"barcode": "…"}`.

```json
{
  "status": "approved",
  "barcode": "8400000000017",
  "name": "Galletas de ejemplo",
  "brand": null,
  "ingredientsText": "Harina de trigo, emulgente (lecitina de soja), zzz",
  "ingredients": [
    {"text": "Harina de trigo", "level": 0, "ingredientId": "en:wheat-flour", "recognized": true},
    {"text": "emulgente", "level": 0, "ingredientId": "en:emulsifier", "recognized": true},
    {"text": "lecitina de soja", "level": 1, "ingredientId": "en:soya-lecithin", "recognized": true},
    {"text": "zzz", "level": 0, "ingredientId": "digestapi:12", "recognized": false}
  ],
  "contains": {"state": "listed", "allergens": ["GLUTEN", "SOY"]},
  "traces": {"state": "unchecked", "allergens": []},
  "doubts": [],
  "reviewedAt": "2027-01-01T10:00:00Z",
  "version": 1,
  "source": "Digestapi"
}
```

- `status`: `approved`, `needs_review` o `withdrawn`. Con `needs_review`, `doubts` trae al menos un
  `{"allergen": "MILK", "ingredient": "…"}`.
- `state`: `listed`, `none_stated` (la etiqueta no indica ninguno) o `unchecked` (sin comprobar).
- Retirado: solo `{"status": "withdrawn", "barcode": "…", "withdrawnAt": "…"}`.
- Los identificadores del ejemplo son ilustrativos. Los nombres de los 14 alérgenos son los de la app.

## Ingredientes, sin clave

`POST /v1/ingredients/search`, con `{"name": "…"}` o `{"id": "…"}`. Devuelve `tableVersion`, `license`, `attribution` y `results`, que
puede tener varios o ninguno:

```json
{"id": "en:wheat-flour", "name": "Harina de trigo", "names": ["…"], "synonyms": ["…"],
 "classified": true, "allergens": {"state": "linked", "list": ["GLUTEN"]}}
```

- `allergens.state`: `linked`, `none_linked` (el catálogo no le asocia ninguno, lo que **no** significa que no lleve) o `unchecked`, que
  es el de todos los nuevos.
- Un identificador absorbido por un sinónimo devuelve el ingrediente de destino.

`GET /v1/ingredients/download` devuelve la tabla: `tableVersion`, `license`, `attribution`, `synonyms` (con `formerId` si fue un
ingrediente nuevo), `newIngredients` y `catalog`. Lleva `ETag`; con `If-None-Match` y sin cambios, responde `304` sin cuerpo.

## Errores

`{"error": "…"}`, con estos valores:

| HTTP | `error` | Cuándo |
|---|---|---|
| 400 | `invalid_barcode` | Cifra de control o formato incorrectos, o código interno de tienda |
| 400 | `invalid_request` | Cuerpo que no se entiende |
| 401 | `invalid_key` | Sin clave, equivocada o anulada. Se mira antes que el código |
| 403 | `wrong_key_type` | Clave de otro tipo |
| 403 | `https_required` | Petición sin cifrar |
| 404 | `not_found` | Solo si el código es válido y no está |
| 404 | `unknown_route` | La dirección no existe |
| 429 | `too_many_requests` | Límite superado. `Retry-After` con los segundos de espera |
| 500, 503 | `server_error` | Cualquier fallo interno. Nunca lleva detalles |

Un producto solo falta de verdad con `404` **y** `not_found`; cualquier otra cosa es «no se ha podido comprobar».
