# Guía de comprobación: prueba de lectura

## Requisitos

- Móvil realme GT 6 con la depuración USB activada por el usuario y conectado por cable.
- `referencia/ingredientes.tsv`, creado con `scripts/export-ingredients.mjs`.

## Pasos

1. **Pruebas automáticas**, desde `prueba-lectura/`: `./gradlew :scoring:test :app:testDebugUnitTest :app:lintDebug`.
   Resultado: todo en verde.
2. **Instalar**: `./gradlew :app:installDebug`, y copiar las etiquetas con `scripts/device-files.ps1 push`.
3. **Sin conexión**: con el móvil en modo avión, leer una imagen de texto inventado. Resultado: tres textos.
4. **Recortes**: elegir cada foto, girarla si hace falta y marcar el rectángulo. Resultado: 20 de 20.
5. **Leer**: pulsar «Leer todo» una sola vez. Resultado: 60 lecturas o «sin lectura».
6. **Informe**: consultar qué lectores pasan. Repetirlo da lo mismo. Se trae al ordenador con
   `scripts/device-files.ps1 pull`.
7. **Corregir**: solo si alguno pasa. Resultado: media de tiempo y lector elegido, o ninguno.

Las reglas y los ficheros están en [data-model.md](data-model.md).
