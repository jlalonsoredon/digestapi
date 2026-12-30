# Tareas: prueba de lectura

**Entrada**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md)

Rutas desde `prueba-lectura/`, salvo que se indique otra. **[P]**: se puede hacer a la vez que otras. **[H1]…[H3]**: historia
de la especificación. Cada prueba se ejecuta y se ve fallar antes de escribir su código.

## Fase 1: Viabilidad (si algo falla, parar y consultar)

- [x] T001 Comprobar en el ordenador que OpenCV 5 carga y ejecuta los dos modelos de PaddleOCR con una imagen de texto
  inventado, y anotar el resultado en `specs/001-prueba-lectura/research.md` (I1)
- [x] T002 Crear el proyecto Gradle con los módulos `scoring/` y `app/`, Android Lint y avisos como errores en
  `settings.gradle.kts`, y excluir del repositorio modelos y compilación en `.gitignore`
- [x] T003 Script que descarga los modelos y comprueba su huella SHA-256 en `scripts/fetch-models.ps1`
- [x] T004 Prueba de que el manifiesto final no pide Internet en `app/src/test/.../ManifestTest.kt`, y retirar el permiso en
  `app/src/main/AndroidManifest.xml`
- [ ] T005 Comprobar en el móvil, con permiso del usuario, que los tres motores cargan sin permiso de Internet, en
  `app/src/androidTest/.../EnginesSmokeTest.kt`. Hecho en el emulador el 2026-12-30; falta en el móvil

## Fase 2: Base común

- [x] T006 Tipos de etiqueta, lectura, corrección e informe, según `data-model.md`, en `scoring/src/main/kotlin/.../Model.kt`

## Fase 3: Historia 2 - Saber qué lectores leen bien (P1)

Va antes que la historia 1 porque la referencia tiene que estar aprobada antes de la primera lectura.
**Prueba independiente**: textos inventados de resultado conocido.

- [x] T007 [P] [H2] Pruebas de separación de ingredientes, con la «y», los porcentajes y la coma decimal, en
  `scoring/src/test/kotlin/.../IngredientSplitterTest.kt`
- [x] T008 [H2] Separación de ingredientes en `scoring/src/main/kotlin/.../IngredientSplitter.kt`
- [x] T009 [P] [H2] Pruebas de los criterios 1 a 6 en `scoring/src/test/kotlin/.../IngredientMatcherTest.kt`
- [x] T010 [H2] Comparación de ingredientes en `scoring/src/main/kotlin/.../IngredientMatcher.kt`
- [x] T011 [P] [H2] Pruebas de los criterios 7 a 10 y de los casos límite de trazas y de otros idiomas en
  `scoring/src/test/kotlin/.../AllergenCheckerTest.kt`
- [x] T012 [H2] Comprobación de alérgenos en `scoring/src/main/kotlin/.../AllergenChecker.kt`
- [x] T013 [P] [H2] Pruebas del criterio 11, de «sin lectura» y de CE-002 en `scoring/src/test/kotlin/.../ReportTest.kt`
- [x] T014 [H2] Informe en `scoring/src/main/kotlin/.../Report.kt`
- [x] T015 [H2] Exportar la tabla de ingredientes a `datos/prueba-lectura/referencia/` en `scripts/export-ingredients.mjs`
- [x] T028 [H2] Pruebas de la detección con la tabla (RF-009 a RF-011) en `scoring/src/test/kotlin/.../IngredientTableTest.kt`
  y de la lectura de `NN.txt` en `scoring/src/test/kotlin/.../LabelFileTest.kt`; adaptar los datos de partida de T011
- [x] T029 [H2] Detección con la tabla en `scoring/src/main/kotlin/.../IngredientTable.kt` y lectura de `NN.txt` en
  `scoring/src/main/kotlin/.../LabelFile.kt`; comprobar que los 20 textos correctos dan sus alérgenos confirmados

## Fase 4: Historia 1 - Leer las 20 etiquetas (P1)

**Prueba independiente**: 20 recortes y 60 textos en el móvil.

- [x] T016 [P] [H1] Pruebas de los pasos intermedios de PaddleOCR frente a la salida de la versión oficial en
  `app/src/androidTest/.../PaddleReaderTest.kt`
- [x] T017 [H1] Interfaz común y adaptador de PaddleOCR en `app/src/main/kotlin/.../readers/PaddleReader.kt`
- [x] T018 [P] [H1] Prueba y adaptador de Tesseract en `app/src/main/kotlin/.../readers/TesseractReader.kt`
- [x] T019 [P] [H1] Prueba y adaptador de ML Kit en `app/src/main/kotlin/.../readers/MlKitReader.kt`
- [x] T020 [H1] Pruebas y guardado de recortes y lecturas, con «sin lectura» y la huella de los ajustes, en
  `app/src/main/kotlin/.../storage/LabelStore.kt`
- [x] T021 [H1] Pantalla de recorte y giro en `app/src/main/kotlin/.../ui/CropScreen.kt`
- [x] T022 [H1] «Leer todo» e informe en `app/src/main/kotlin/.../ui/ReportScreen.kt`
- [ ] T023 [H1] El usuario marca los 20 recortes; lectura única e informe en `datos/prueba-lectura/`

## Fase 5: Historia 3 - Tiempo de corrección (P2, solo si algún lector pasa)

**Prueba independiente**: 20 correcciones y su media.

- [ ] T024 [H3] Pruebas del cronómetro con pausa, del orden de candidatos y del límite de 120 segundos en
  `scoring/src/test/kotlin/.../CorrectionTest.kt`
- [ ] T025 [H3] Cronómetro y elección en `scoring/src/main/kotlin/.../Correction.kt`
- [ ] T026 [H3] Pantalla de corrección en `app/src/main/kotlin/.../ui/CorrectionScreen.kt`

## Fase 6: Cierre

- [ ] T027 Pasar la guía `specs/001-prueba-lectura/quickstart.md` y anotar el lector elegido en `docs/MEMORIA.md`

## Dependencias

T001 → T002 → T003 a T005 → T006 → historia 2 → T023. Los lectores (T016 a T019) pueden avanzar a la vez que la historia 2.
La historia 3 solo empieza si algún lector pasa en T023.
