# Tareas: envío y consulta de la API

**Entrada**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md),
[contracts/](contracts/), [quickstart.md](quickstart.md)

Rutas desde la raíz. `S` es `api/src`, `ST` es `api/test`, `D` es `capture-app/domain/src/main/kotlin/com/digestapi/capture/domain`,
`DT` su carpeta de pruebas, `A` es `capture-app/app/src/main/kotlin/com/digestapi/capture`, `AT` sus pruebas en el ordenador y `AI` sus
pruebas en el emulador. **[P]**: se puede hacer a la vez que otras. **[H1]…[H6]**: historia de la especificación. Las reglas de cada
campo son las de `data-model.md`. Cada prueba se ejecuta y se ve fallar antes de escribir su código.

## Fase 1: Viabilidad (si algo falla, parar y consultar)

- [x] T001 Crear el proyecto en `api/package.json`, `api/tsconfig.json`, `api/eslint.config.js`, `api/vitest.config.ts` y
  `api/wrangler.jsonc`, con registros y estadísticas de Wrangler desactivados y versiones fijas en `api/package-lock.json`
- [x] T002 Prueba de los motores simulados en `ST/engines.test.ts`: un lote de D1 que falla no deja nada, R2 rechaza una huella que no
  cuadra, y un contador se borra con su alarma
- [x] T003 [P] Prueba de la configuración en `ST/config.test.ts`: registros desactivados, sin claves ni identificadores de cuenta, y
  bases distintas para pruebas y producción (RF-025 y RF-028)

## Fase 2: Base común

- [x] T004 [P] Casos inventados de códigos, nombres y alérgenos en duda en `shared-tests/barcodes.json`, `shared-tests/names.json` y
  `shared-tests/doubts.json`, y prueba de que la app ya los cumple en `DT/SharedCasesTest.kt`
- [x] T005 [P] Pruebas de códigos y nombres con esos casos en `ST/domain/barcode.test.ts` y `ST/domain/names.test.ts`
- [x] T006 Códigos y nombres en `S/domain/barcode.ts` y `S/domain/names.ts`, según `data-model.md`, `Product.barcode`,
  `VersionItem.key` y `VersionItem.nameKey`
- [x] T007 Pruebas del esquema en `ST/storage/migrations.test.ts`: se crea desde cero y cada restricción rechaza lo que debe
- [x] T008 Esquema en `api/migrations/0001_initial.sql`, según `data-model.md`, todas las tablas de «Servidor (D1)»

## Fase 3: Historia 6 - Claves y límites, en el servidor (P1)

**Prueba independiente**: cada operación sin clave, con cada tipo y con una anulada; superar cada límite.

- [x] T009 [P] [H6] Pruebas de claves (criterios 4 y 5, RF-020) en `ST/http/keys.test.ts`
- [x] T010 [P] [H6] Pruebas del contador en `ST/http/limits.test.ts`: cifras de RF-023, espera, ventana, IPv6, borrado y que la clave de
  escritura correcta no cuenta (RF-024 y RF-025)
- [x] T011 [H6] Claves en `S/http/keys.ts` y `S/storage/keys.ts`, según `data-model.md`, `ApiKey.hash`, `ApiKey.type` y
  `ApiKey.revokedAt`
- [x] T012 [H6] Contador en `S/http/limits.ts`, con las cifras en `api/wrangler.jsonc`
- [x] T013 [H6] Pruebas y código de las rutas, los errores del contrato y el rechazo sin cifrar (RF-010 y RF-026) en
  `ST/http/router.test.ts`, `S/http/router.ts`, `S/http/responses.ts` y `S/index.ts`
- [x] T014 [H6] Script para crear y anular claves en `api/scripts/keys.mjs`, con prueba en `ST/scripts/keys.test.ts`: enseña la clave una
  vez y no la escribe en ningún fichero

## Fase 4: Historia 3 - Ingredientes (P1)

**Prueba independiente**: buscar por nombre y por sinónimo, descargar y comprobar que coinciden.

- [x] T015 [P] [H3] Pruebas de la carga del catálogo en `ST/scripts/catalog.test.ts`: 6.901 ingredientes y 9.822 nombres si está
  `datos/`, y una tabla inventada siempre
- [x] T016 [H3] Carga en `api/scripts/catalog.mjs`, que deja el SQL y el fichero de descarga fuera del repositorio, según
  `data-model.md`, `Ingredient.id`, `Ingredient.kind`, `CatalogName.key` y `CatalogName.ingredientId`
- [x] T017 [P] [H3] Pruebas de búsqueda y descarga (criterios 1 a 7, CE-006) en `ST/http/ingredients.test.ts`
- [x] T018 [H3] Búsqueda y descarga en `S/storage/ingredients.ts` y `S/http/ingredients.ts`, según `data-model.md`,
  `Ingredient.allergens`, `Ingredient.visible` y `TableState`

## Fase 5: Historias 1 y 2 - Recibir y consultar, en el servidor (P1)

**Prueba independiente**: enviar un producto cortando a mitad y consultarlo en cada estado.

- [x] T019 [P] [H1] Pruebas de comprobación de una versión (RF-005) en `ST/domain/version.test.ts`
- [x] T020 [H1] Comprobación en `S/domain/version.ts`, según `data-model.md`, `Version` completo, `VersionItem`, `VersionAllergen` y
  `VersionPhoto.sha256`
- [x] T021 [P] [H1] Pruebas de fotos en `ST/http/photos.test.ts`: huella, tamaño, repetición y clave de consulta rechazada (RF-022)
- [x] T022 [H1] Fotos en `S/storage/photos.ts` y `S/http/photos.ts`
- [x] T023 [P] [H1] Pruebas de cambios en `ST/http/changes.test.ts`: versión, retirada y recuperación, repetición, orden, conflicto, foto
  que falta y fallo a mitad (criterios 5 a 8 y RF-002 a RF-004)
- [x] T024 [H1] Cambios en `S/storage/changes.ts`, `S/storage/products.ts` y `S/http/changes.ts`, según `data-model.md`,
  `Version.fingerprint`, `AppliedChange.changeId`, `Product.withdrawnAt`, `Product.withdrawnReason` e `Ingredient.key`
- [x] T025 [P] [H2] Pruebas de la consulta pública en `ST/http/products.test.ts`: criterios 1 a 9, forma exacta de cada respuesta y
  ausencia de lo que prohíbe RF-012
- [x] T026 [H2] Consulta en `S/http/products.ts`, con los enlaces resueltos al leer
- [x] T027 [H1] Pruebas y código de la consulta de la app y la comprobación de la clave en `ST/http/capture.test.ts` y
  `S/http/capture.ts`, según `contracts/capture-api.md`

## Fase 6: Historia 5 - Sinónimos y dudas, en el servidor (P2)

**Prueba independiente**: un sinónimo que afecta a tres productos, guardarlo y deshacerlo.

- [x] T028 [P] [H5] Pruebas de dudas con los casos compartidos en `ST/domain/doubts.test.ts`
- [x] T029 [H5] Dudas en `S/domain/doubts.ts`, según `data-model.md`, `Doubt`
- [x] T030 [P] [H5] Pruebas de sinónimos y revisiones (criterios 1, 2, 4 y 5) en `ST/http/synonyms.test.ts`, también con nombre ya
  ocupado e identificador antiguo
- [x] T031 [H5] Sinónimos y revisiones en `S/storage/synonyms.ts` y `S/http/changes.ts`, y las listas de la app en `S/http/capture.ts`,
  según `data-model.md`, `Synonym.key` y `Synonym.ingredientId`
- [x] T032 Servidor local con datos inventados y comandos exactos en `specs/003-api-envio-consulta/quickstart.md`

## Fase 7: Diseño de las pantallas nuevas

- [x] T033 Diseño de ajustes, estado de los envíos, producto que ya está y conflicto en
  `specs/003-api-envio-consulta/diseno.png`. **No seguir con pantallas hasta que el usuario lo apruebe**

## Fase 8: Historias 1 y 6 - La app envía (P1)

**Prueba independiente**: aprobar sin conexión, recuperarla y que llegue una sola vez.

- [x] T034 [P] [H1] Pruebas de la cola en `DT/OutgoingTest.kt`: orden, bloqueo por producto, reintento y rechazo
- [x] T035 [H1] Cola en `D/Outgoing.kt`, según `data-model.md`, `OutgoingChange` completo
- [x] T036 [P] [H1] Pruebas de la migración de la 4 a la 5 y de la cola guardada en `AI/storage/OutgoingStoreTest.kt`
- [x] T037 [H1] Base versión 5 en `A/storage/CaptureDatabase.kt`, `A/storage/OutgoingTables.kt` y `A/storage/OutgoingStore.kt`; cada
  aprobación, retirada, sinónimo, revisión y copia recuperada apunta su cambio en la misma operación
- [x] T038 [P] [H6] Pruebas de la clave cifrada en `AI/sync/KeyVaultTest.kt`: no aparece en claro, ni en la copia, ni en los errores
- [x] T039 [H6] Clave en `A/sync/KeyVault.kt`
- [x] T040 [P] [H1] Pruebas del cliente con un servidor simulado en `AT/sync/ServerClientTest.kt`: cada respuesta del contrato
- [x] T041 [H1] Cliente en `A/sync/ServerClient.kt`, con la dirección en `capture-app/local.properties`
- [x] T042 [H1] Pruebas y código del envío en segundo plano, con red o solo con wifi, en `AI/sync/SendWorkerTest.kt` y
  `A/sync/SendWorker.kt`; actualizar los permisos previstos en `AT/ManifestTest.kt`
- [x] T043 [H6] Pruebas y pantallas de ajustes y estado de los envíos en `AI/ui/SettingsFlowTest.kt` y `A/ui/settings/`,
  con el alias, los cuatro últimos caracteres de la clave y los textos nuevos sobre las fotos

## Fase 9: Historia 4 - Saber al escanear si ya está (P1)

**Prueba independiente**: app recién instalada, con clave, y un código de cada caso.

- [x] T044 [P] [H4] Pruebas del orden de comprobación y del conflicto en `DT/ServerCheckTest.kt`
- [x] T045 [H4] Comprobación y conflicto en `D/ServerCheck.kt`, según `data-model.md`, `Draft.baseStatus` y «Conflicto»
- [x] T046 [H4] Pruebas y código para traer un producto del servidor, con sus fotos, en `AI/storage/AdoptProductTest.kt` y
  `A/storage/ProductStore.kt`
- [x] T047 [H4] Pruebas y pantallas (criterios 1 a 8) en `AI/ui/ServerCheckFlowTest.kt`, `A/ui/repeated/` y `A/ui/CaptureViewModel.kt`

## Fase 10: Historia 5 - Sinónimos para toda la base, en la app (P2)

**Prueba independiente**: un producto por revisar que no está en el móvil aparece en el inicio y se resuelve.

- [x] T048 [P] [H5] Pruebas de la tabla descargada en `AI/sync/TableSyncTest.kt`: se usa sin conexión, los nuevos no cuentan como
  reconocidos y una descarga dañada no sustituye a la buena
- [x] T049 [H5] Tabla y sinónimos del servidor en `A/sync/TableSync.kt`
- [x] T050 [H5] Pruebas y pantallas de productos por revisar en `AI/ui/RemoteDoubtFlowTest.kt`, `A/ui/home/` y `A/ui/synonyms/`, según
  `data-model.md`, `RemoteDoubt`

## Fase 11: Cierre

- [x] T051 Recorridos 1 a 8 de `specs/003-api-envio-consulta/quickstart.md` con el emulador y el servidor local
- [x] T052 Actualizar `docs/MEMORIA.md`, `CLAUDE.md` y `README.md`
- [ ] T053 Publicación de prueba, con permiso y cuando el usuario tenga la cuenta: CE-001, CE-003, cálculo por petición y registros, con
  los resultados en `specs/003-api-envio-consulta/quickstart.md`

## Dependencias

Fases 1 → 2 → 3 → 4 → 5 → 6: el servidor completo. Las fases 8 a 10 necesitan la 5 y la aprobación de la 7; la 10 necesita también la 6.
En la 8, las tareas sin pantallas (T034 a T042) no esperan al diseño. T053 espera a la cuenta.

**A la vez:** las pruebas marcadas [P] de una misma fase, por ejemplo T009 y T010.

**Primera entrega útil:** fases 1 a 5 y la 8; lo aprobado llega al servidor y se puede consultar.
