# Uso del catálogo de Digestario (ODbL) en Digestapi

Revisión del 2026-12-28. Es una lectura razonada de la licencia, no asesoramiento legal.

## Conclusión

- **No está claro que baste con guardar solo los identificadores** para no tener que abrir la base de datos. La licencia
  deja una vía razonable, pero Open Food Facts resume la obligación de forma más amplia.
- **Copiar más que los identificadores** (nombres, alérgenos, jerarquía) dentro de los productos aumenta mucho el riesgo.
- Si la base tuviera que ser ODbL, chocaría con la decisión de impedir la descarga completa.

## Qué se ha comprobado

| Fuente | Qué dice, resumido |
|---|---|
| Catálogo de Digestario | Deriva de la taxonomía de Open Food Facts; sus datos son ODbL |
| ODbL 4.4 | Una base derivada que se usa públicamente debe tener la misma licencia. Pasar una parte sustancial a otra base crea una derivada |
| ODbL 1.0 y 4.5 a | Si la base ODbL forma parte de una colección de bases independientes, la obligación solo alcanza a esa parte |
| ODbL 1.0 | Extraer muchas veces partes pequeñas puede equivaler a extraer una parte sustancial |
| ODbL 4.6 | Quien usa públicamente una base derivada debe ofrecerla entera, o sus cambios, en un formato legible por máquina |
| ODbL 4.7 | Se puede poner acceso con clave, pero sin restringir los derechos que da la licencia |
| Guía de OpenStreetMap | Enlazar datos propios con los suyos mediante una clave no obliga a abrir los propios. Es de otro proyecto y no vincula a Open Food Facts |
| Preguntas frecuentes de Open Food Facts | Si se combinan sus datos con otras bases, la resultante debe publicarse como datos abiertos. No distingue el caso de enlazar por identificador |

## Diseño que reduce el riesgo (propuesto, sin aprobar)

1. El catálogo va en tablas aparte, sin mezclar, con su licencia y su atribución.
2. Cada producto guarda solo el identificador y el texto propio de la etiqueta. No se copian nombres, alérgenos ni jerarquía.
3. Los avisos de alérgenos usan una lista propia, no la del catálogo.
4. Las correcciones del catálogo se hacen en el de Digestario, que ya se publica con ODbL.
5. La API atribuye el catálogo a Open Food Facts y enlaza la licencia.

## Pendiente

- Preguntar a Open Food Facts (`reuse@openfoodfacts.org`) si este diseño obliga a abrir la base de productos.

## Fuentes

- [Texto de la ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/)
- [Condiciones de uso de Open Food Facts](https://world.openfoodfacts.org/terms-of-use)
- [Preguntas frecuentes de Open Food Facts](https://world.openfoodfacts.org/faq)
- [Licencias de los datos de Open Food Facts](https://openfoodfacts.github.io/openfoodfacts-server/api/tutorials/license-be-on-the-legal-side)
- [Guía de OpenStreetMap sobre bases colectivas](https://osmfoundation.org/wiki/Licence/Community_Guidelines/Collective_Database_Guideline_Guideline)
