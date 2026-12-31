# Tareas: captura en el móvil

**Entrada**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md),
[contracts/](contracts/)

Rutas desde `capture-app/`, salvo que se indique otra. `D` es `domain/src/main/kotlin/com/digestapi/capture/domain`, `DT` su
carpeta de pruebas, `A` es `app/src/main/kotlin/com/digestapi/capture`, `AT` sus pruebas en el ordenador y `AI` sus pruebas en
el emulador. **[P]**: se puede hacer a la vez que otras. **[H1]…[H6]**: historia de la especificación. Las reglas de cada campo
son las de `data-model.md`. Cada prueba se ejecuta y se ve fallar antes de escribir su código.

## Fase 1: Viabilidad (si algo falla, parar y consultar)

- [x] T001 Crear el proyecto Gradle con los módulos `domain/` y `app/`, Android Lint y avisos como errores en
  `settings.gradle.kts`, `build.gradle.kts`, `domain/build.gradle.kts`, `app/build.gradle.kts` y `.gitignore`
- [x] T002 Prueba del manifiesto final en `AT/ManifestTest.kt`: solo los permisos previstos, sin copia automática y sin
  conexiones sin cifrar (RF-019 y RF-020); después, `app/src/main/AndroidManifest.xml` y `app/src/main/res/xml/`
- [x] T003 Prueba de que Room 3 abre una base mínima y ML Kit lee sin conexión un EAN-13 inventado, en `AI/EnginesSmokeTest.kt`

## Fase 2: Base común

- [x] T004 [P] Pruebas de cifra de control, UPC-A, UPC-E, EAN-8 y prefijos internos (RF-001 a RF-003) en `DT/BarcodeTest.kt`
- [x] T005 Códigos en `D/Barcode.kt`, según `data-model.md`, `Producto.barcode`
- [x] T006 [P] Pruebas de búsqueda en la tabla: mayúsculas, espacios, tildes, nombre más largo y nada por parecido (RF-008), en
  `DT/IngredientTableTest.kt`
- [x] T007 Tabla y los 14 alérgenos en `D/IngredientTable.kt` y `D/Allergen.kt`
- [x] T008 [P] Pruebas de separación con niveles, «y», porcentajes, decimales y paréntesis descuadrados (RF-006 y RF-007) en
  `DT/IngredientListTest.kt`
- [x] T009 Lista con niveles en `D/IngredientList.kt`, según `data-model.md`, `VersionItem.position`, `VersionItem.level` y
  `VersionItem.text`
- [x] T010 Script que exporta la tabla desde el catálogo de Digestario en `scripts/export-ingredients.mjs`, y tarea de Gradle que
  la añade o falla con un mensaje claro en `app/build.gradle.kts`
- [x] T011 Estilo claro y oscuro, letra y piezas comunes en `A/ui/theme/` y `A/ui/components/`, con prueba de contraste y de que
  no hay coral en `AT/ui/ThemeTest.kt` (RF-023 a RF-025)

## Fase 3: Historia 1 - Capturar un producto (P1)

**Prueba independiente**: en modo avión, código, dos fotos y el borrador sigue al volver a abrir.

- [x] T012 [P] [H1] Pruebas del borrador: fotos de una a cuatro, orden, un borrador por código y pasos que se repiten, en
  `DT/DraftTest.kt`
- [x] T013 [H1] Borrador en `D/Draft.kt`, según `data-model.md`, `Draft` completo, `DraftPhoto.position` y tabla de cambios
- [x] T014 [P] [H1] Pruebas de guardar, cerrar y abrir borradores, y del espacio agotado, en `AI/storage/DraftStoreTest.kt`
- [x] T015 [H1] Base de datos versión 1 y borradores en `A/storage/CaptureDatabase.kt` y `A/storage/DraftStore.kt`, con el esquema en
  `app/schemas/`
- [x] T016 [P] [H1] Pruebas de fotos: recorte a resolución original, giro, sin metadatos y ficheros sobrantes (RF-018), en
  `AI/storage/PhotoStoreTest.kt`
- [x] T017 [H1] Fotos en `A/storage/PhotoStore.kt`
- [x] T018 [P] [H1] Pruebas de la medida de foto borrosa con imágenes inventadas en `DT/SharpnessTest.kt`
- [x] T019 [H1] Medida en `D/Sharpness.kt`
- [x] T020 [H1] Interfaz del lector, con líneas y palabras con posición opcional, y su ausencia, en `A/reading/LabelReader.kt`, con
  pruebas en `AT/reading/LabelReaderTest.kt` (RF-005)
- [x] T021 [H1] Pruebas de las pantallas de inicio, código, foto y recorte (criterios 1 a 8) en `AI/ui/CaptureFlowTest.kt`
- [x] T022 [H1] Cámara y pantallas en `A/camera/`, `A/ui/home/` y `A/ui/capture/`

## Fase 4: Historia 2 - Revisar y aprobar (P1)

**Prueba independiente**: de un borrador leído a un producto aprobado con lo confirmado.

- [x] T023 [P] [H2] Pruebas de unir, separar y cambiar de nivel sin tocar las palabras en `DT/ListEditingTest.kt` (criterios 4 y 5)
- [x] T024 [H2] Corrección de la lista en `D/ListEditing.kt`
- [x] T025 [P] [H2] Pruebas de propuesta de alérgenos, motivos, trazas, los tres estados y avisos (RF-011 a RF-014) en
  `DT/AllergenProposalTest.kt`
- [x] T026 [H2] Propuesta en `D/AllergenProposal.kt`, según `data-model.md`, `Draft.containsState`, `Draft.tracesState` y
  `VersionAllergen.place`
- [x] T027 [H2] Comprobar CE-004 con los 20 textos correctos de `datos/prueba-lectura/`, sin subir nada, en
  `DT/RealLabelsTest.kt`, que se omite si faltan los datos
- [x] T028 [P] [H2] Pruebas de las condiciones para aprobar y de que una versión no se modifica (RF-015 y RF-016) en
  `DT/ApprovalTest.kt`
- [x] T029 [H2] Aprobación y versiones en `D/Approval.kt` y `D/Version.kt`, según `data-model.md`, `Version.number`, `Version.name`,
  `Version.text`, `Version.reason`, `Version.reviewer`, `Version.approvedAt`, `Version.tableVersion`, `Version.containsState`,
  `Version.tracesState` y `VersionPhoto.position`
- [x] T030 [P] [H2] Pruebas de aprobar en una sola operación, también cortada a la mitad, en `AI/storage/ApprovalStoreTest.kt`
- [x] T031 [H2] Productos y versiones en `A/storage/ProductStore.kt`
- [x] T032 [H2] Pruebas de los cinco pasos (criterios 1 a 13) en `AI/ui/ReviewFlowTest.kt`
- [x] T033 [H2] Pantallas de revisión y alias en `A/ui/review/`

## Fase 5: Historia 3 - Evitar trabajo repetido (P2)

**Prueba independiente**: avisos con respuestas simuladas, con y sin conexión.

- [x] T034 [P] [H3] Pruebas del contrato `open-food-facts.md`, con cabeceras, redirecciones y espera, en
  `AT/network/OffClientTest.kt`
- [x] T035 [H3] Consulta en `A/network/OffClient.kt`, según `data-model.md`, `Draft.offStatus`
- [x] T036 [P] [H3] Pruebas de comprobar después, de uno en uno y sin pasar del límite, en `AT/network/PendingChecksTest.kt`
- [x] T037 [H3] Comprobación posterior en `A/network/PendingChecks.kt`
- [x] T038 [P] [H3] Pruebas de versión nueva con cada motivo en `DT/NewVersionTest.kt`
- [x] T039 [H3] Versión nueva en `D/NewVersion.kt`, según `data-model.md`, `Draft.reason` y `Draft.baseVersion`
- [x] T040 [H3] Pruebas y pantallas de los dos avisos (criterios 1 a 8) en `AI/ui/RepeatedProductTest.kt` y `A/ui/repeated/`

## Fase 6: Historia 5 - Copiar y recuperar (P2)

**Prueba independiente**: copiar, app limpia, recuperar y comparar.

- [x] T041 [P] [H5] Pruebas de todos los casos del contrato `backup-format.md` en `DT/BackupTest.kt`
- [x] T042 [H5] Formato y validación en `D/Backup.kt`, según `data-model.md`, `VersionPhoto.sha256`
- [x] T043 [P] [H5] Pruebas de ida y vuelta, archivo dañado y copia cortada (CE-006) en `AI/storage/BackupStoreTest.kt`
- [x] T044 [H5] Guardar y recuperar en `A/storage/BackupStore.kt`
- [x] T045 [H5] Pruebas y pantallas de copia y aviso a los 7 días en `DT/BackupReminderTest.kt`, `D/BackupReminder.kt`,
  `AI/ui/BackupScreenTest.kt` y `A/ui/backup/`, según `data-model.md`, `BackupState`

## Fase 7: Historia 4 - Guardar sinónimos (P2)

**Prueba independiente**: tres productos con el mismo ingrediente sin reconocer, uno aprobado.

- [ ] T046 [P] [H4] Pruebas de guardar, heredar alérgenos, efecto en borradores y aprobados, y deshacer en `DT/SynonymsTest.kt`
- [ ] T047 [H4] Sinónimos en `D/Synonyms.kt`, según `data-model.md`, `Synonym.name`, `Synonym.ingredientId` y `AllergenCheck`
- [ ] T048 [H4] Migración si cambia el esquema, con su prueba, y almacenamiento en `A/storage/SynonymStore.kt` y
  `AI/storage/SynonymStoreTest.kt`
- [ ] T057 [H4] Sinónimos y revisiones de alérgenos en la copia, con sus pruebas de guardar, recuperar y conservar el del móvil si
  no coinciden, en `D/Backup.kt` y `A/storage/BackupStore.kt`. Hasta entonces la app rechaza una copia que los lleve
- [ ] T049 [H4] Pruebas y pantallas de búsqueda, confirmación, «por revisar» e ingredientes nuevos en
  `AI/ui/SynonymFlowTest.kt` y `A/ui/synonyms/` (RF-009 y RF-010)

## Fase 8: Historia 6 - Borrar y retirar (P3)

**Prueba independiente**: borrar un borrador, retirar un aprobado y recuperarlo.

- [ ] T050 [P] [H6] Pruebas de borrar, retirar y recuperar en `DT/WithdrawalTest.kt` y `AI/storage/WithdrawalStoreTest.kt`
- [ ] T051 [H6] Retirada en `D/Withdrawal.kt` y `A/storage/ProductStore.kt`, según `data-model.md`, `Producto.withdrawnAt` y
  `Producto.withdrawnReason`
- [ ] T052 [H6] Pruebas y pantallas en `AI/ui/WithdrawalFlowTest.kt` y `A/ui/product/`

## Fase 9: Cierre

- [ ] T053 Recorridos de `specs/002-captura-movil/quickstart.md` en el emulador, con capturas en claro, oscuro y letra al 200 %
- [ ] T054 Adaptador del lector elegido en `A/reading/`, cuando termine `specs/001-prueba-lectura/`. Si da la posición de las
  palabras, guardarla y subrayar los alérgenos también sobre la foto (RF-014); hasta entonces se subrayan en el texto
- [ ] T055 En el móvil, con permiso del usuario: cámara, aviso de foto borrosa, CE-001 y CE-002
- [ ] T056 Actualizar `docs/MEMORIA.md` y `CLAUDE.md`

## Dependencias

Fase 1 → fase 2 → H1 → H2. Después, H3, H5 y H6 no dependen entre sí. H4 necesita H2. El plan pone H5 antes que H4 para tener
copia antes de usar la app con productos reales. T054 espera a la prueba de lectura y T055 a T054.

**A la vez:** las pruebas marcadas [P] de una misma fase, por ejemplo T004, T006 y T008.

**Primera entrega útil:** fases 1 a 4, con el texto escrito a mano.
