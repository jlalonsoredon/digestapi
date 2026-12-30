# Datos: prueba de lectura

Todo son ficheros locales. En el ordenador, en `datos/prueba-lectura/` (fuera del repositorio); en el móvil, en la carpeta
privada de la app.

| Fichero | Contenido | Quién lo crea |
|---|---|---|
| `NN.jpg` | Foto | Usuario (ya existe) |
| `NN.txt` | Texto correcto: `INGREDIENTES`, `CONTIENE`, `TRAZAS` | Usuario (ya existe) |
| `referencia/ingredientes.tsv` | Nombre en castellano y alérgenos que contiene, separados por comas (ODbL, de Open Food Facts) | `scripts/export-ingredients.mjs`, desde el catálogo de Digestario |
| `recortes/NN.png` | Recorte girado, sin pérdida | App |
| `lecturas/LECTOR/NN.json` | Texto literal, lector, versión, ajustes y error si lo hay | App |
| `correcciones/LECTOR/NN.json` | Texto corregido y milisegundos | App |
| `lectores.txt`, `huella.txt` | Lectores usados y huella de textos, tabla y recortes al empezar a leer | App |
| `informe.md`, `informe.json` | Resultado | Recuento |

`LECTOR` es `paddleocr`, `tesseract` o `mlkit`.

## Reglas del recuento

**Separar los ingredientes del texto correcto**

- Separan los signos: coma, punto y coma, dos puntos, punto final, paréntesis y corchetes. La coma entre dos cifras no.
- La palabra «y» suelta separa igual que una coma, siempre (decisión del usuario, 2026-12-30): «sal y acidulante» son dos
  ingredientes. Si se lee mal, cuenta como signo mal leído, no como fallo de un ingrediente.
- Un porcentaje o una cantidad entre paréntesis se une al ingrediente anterior.

**Comparar**

1. En los dos textos se pasa a minúsculas y se quitan espacios, saltos de línea, guiones de final de línea y signos. Se
   conserva la coma entre cifras.
2. Se busca cada ingrediente entero en la lectura, en el mismo orden, y se elige la combinación con más aciertos.
3. Un acierto tiene que empezar y acabar en un límite de palabra o junto a otro acierto: «sal» no vale dentro de «salsa».
4. Lo que no pertenece a ningún acierto es texto sobrante o mal leído, salvo la «y» que separa.

**Alérgenos**

- La frase «puede(n) contener» separa los dos sitios: antes, ingredientes; después, trazas.
- Los que lleva cada etiqueta salen de `CONTIENE` y `TRAZAS` de `NN.txt`. Un nombre que no se reconoce ahí es un error.
- En la lectura se buscan nombres completos de la tabla, sin contar tildes ni mayúsculas y sin pasar de un signo o de una «y»
  al ingrediente siguiente. Entre varios posibles vale el más largo.
- A la tabla se le suman los nombres de los 14 alérgenos y «frutos secos» (frutos de cáscara).
- Inventado: un nombre leído que lleva un alérgeno que la etiqueta no tiene en ese sitio y que no está en el texto correcto.

## Estados

- **Etiqueta**: sin recorte → recortada → leída.
- **Lector**: leído → pasa o no pasa el recuento → (si pasa) en corrección → aprobado o no aprobado.
- Al empezar la primera lectura, los ajustes y la referencia quedan fijados con una huella. Si cambia algo, el informe avisa.
