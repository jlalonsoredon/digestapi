# Contrato: consulta a Open Food Facts

Única consulta que hace la app (RF-020).

- **Petición**: `GET https://world.openfoodfacts.org/api/v3/product/{código}` con
  `fields=code,product_name,product_name_es,ingredients_text,ingredients_text_es`.
- **Cabecera**: `User-Agent: Digestapi/{versión}`. Sin cookies ni ningún dato del usuario o del móvil.
- **Espera máxima**: 5 segundos en total. Solo HTTPS y sin seguir redirecciones a otro servidor.

| Respuesta | Resultado |
|---|---|
| 200 con ingredientes no vacíos | Los tiene: se muestran el nombre y los ingredientes |
| 200 sin ingredientes, o 404 | No los tiene |
| Otro código, respuesta que no se entiende, sin red o fuera de tiempo | Sin comprobar |

Los textos recibidos solo se muestran en el aviso. Nunca se guardan ni se copian al producto (constitución, IV).
