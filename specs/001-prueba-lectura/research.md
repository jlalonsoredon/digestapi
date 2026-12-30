# Investigación: prueba de lectura

Consultado el 2026-12-30 en las fuentes oficiales. Lo que no está probado se marca como tal.

## I1. Motor de PaddleOCR: OpenCV, no ONNX Runtime

- **Decisión**: modelos oficiales [`PP-OCRv5_mobile_det_onnx`](https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx)
  (4,8 MB) y [`latin_PP-OCRv5_mobile_rec_onnx`](https://huggingface.co/PaddlePaddle/latin_PP-OCRv5_mobile_rec_onnx)
  (8 MB), licencia Apache 2.0, ejecutados con OpenCV 5.1.0 (Apache 2.0, en Maven Central).
- **Motivo**: ONNX Runtime, el motor habitual, activa la telemetría de serie en sus versiones oficiales, también en
  Android ([Privacy.md](https://github.com/microsoft/onnxruntime/blob/main/docs/Privacy.md)). Usarlo contradiría que este es
  un lector sin telemetría. OpenCV hace falta de todos modos para tratar la imagen.
- **Comprobado**: el diccionario del modelo incluye tildes, ñ, ü, %, paréntesis y corchetes.
- **Probado el 2026-12-30**: OpenCV 5.1.0 ejecuta los dos modelos. En el ordenador leyó sin errores cuatro líneas de texto
  inventado, con tildes, ñ, ü y decimales. En el emulador de Android también cargan y se ejecutan.
- **Descartado**: ONNX Runtime sin telemetría, compilado por nosotros (mucho trabajo para una prueba).

## I2. Tesseract

- **Decisión**: Tesseract4Android 4.9.0 (Tesseract 5.5.1, Apache 2.0) desde JitPack, con `spa.traineddata` de
  `tessdata_best` (13,6 MB, Apache 2.0).
- **Motivo**: es la biblioteca ya preparada, y `best` da prioridad a la precisión.
- **Descartado**: `tessdata_fast` (2,3 MB), hecho para ganar velocidad.

## I3. ML Kit

- **Decisión**: `com.google.mlkit:text-recognition:16.0.1`, con el modelo latino incluido en la app.
- **Qué envía**: según sus [condiciones](https://developers.google.com/ml-kit/terms), las imágenes y los resultados no salen
  del móvil, pero manda a Google métricas de uso y rendimiento. La
  [declaración de datos](https://developers.google.com/ml-kit/android-data-disclosure) añade información del dispositivo y de
  la app.

## I4. Garantía de que nada sale del móvil

- **Decisión**: la app de prueba se compila **sin permiso de Internet**, y se quita aunque lo pida una biblioteca. Una prueba
  automática lo comprueba en el manifiesto final.
- **Motivo**: así Android impide el envío a los tres lectores, sin depender de sus promesas.
- **Probado el 2026-12-30** en el emulador: ML Kit añade el permiso, se retira al compilar y lee igual sin él. Falta
  repetirlo en el móvil.

## I5. Fidelidad de la adaptación de PaddleOCR

No hay una biblioteca oficial en Kotlin: hay que programar los pasos entre los dos modelos. Un error ahí parecería un fallo
del lector. Por eso se siguen los parámetros publicados con cada modelo (`inference.yml`) y se compara la salida con la de
PaddleOCR oficial en el ordenador, con imágenes de texto inventado, **no** con las 20 etiquetas.

- **Probado el 2026-12-30** en el emulador, con seis imágenes (plana, pequeña, inclinada, oscura, dos columnas y borrosa): el
  texto es idéntico al de la referencia, también los errores de la borrosa, y las cajas difieren como mucho en un píxel.
- **Límite de la referencia**: usa el código oficial de PaddleOCR 3.8.0 para los pasos entre modelos, pero ejecuta los
  modelos con OpenCV, como la app. El Control de aplicaciones de Windows bloquea el motor de Paddle en este ordenador y no se
  ha desactivado. La crea `prueba-lectura/scripts/make-paddle-reference.py`.
- **Ajustes**: los de serie de PaddleOCR 3.8.0 para los dos modelos. Sin los modelos opcionales que giran o enderezan la página
  y las líneas: no están en el plan, y el giro lo hace el usuario al recortar.
- **Tesseract** usa la segmentación automática, la normal del programa.

## I6. Herramientas disponibles

Ya están en el ordenador: Android Studio, SDK 37, `adb`, Java 17 y Gradle 9.6.0. Versiones estables para el proyecto: Android
Gradle Plugin 9.5.3 y Compose BOM 2026.09.00 (las
posteriores exigen instalar el SDK 37.1).
