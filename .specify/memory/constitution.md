# Constitución de Digestapi

> Recoge lo decidido en la entrevista del 2026-12-28; el detalle está en `docs/MEMORIA.md`.

Digestapi es una base de datos propia de productos con sus ingredientes, para los que no los tienen en Open Food Facts,
con una app de captura y una API que consultará Digestario.

## Principios fundamentales

### I. La especificación manda

- Se sigue Spec-Driven Development: principios → especificar → planificar → tareas → implementar.
- Una especificación por función. NO se programa ninguna función sin especificación aprobada.
- Si cambia el comportamiento, primero se actualiza la especificación y después el código.
- Cada criterio de aceptación DEBE poder comprobarse.

**Justificación:** mantiene el alcance controlado y deja trazabilidad.

### II. Desarrollo guiado por pruebas y calidad verificable (INNEGOCIABLE)

- Se sigue TDD con el ciclo rojo-verde-refactorizar:
  1. Las pruebas se escriben **antes** que el código de producción, a partir de los criterios de aceptación.
  2. Se ejecutan y DEBE comprobarse que fallan (rojo) por el motivo esperado.
  3. Solo entonces se escribe el código mínimo para que pasen (verde).
  4. Se refactoriza manteniendo todas las pruebas en verde.
- NO se escribe código de producción sin una prueba que falle y lo justifique.
- Las pruebas NO DEBEN alterarse para conseguir que pasen. Está prohibido debilitar aserciones, cambiar los valores
  esperados, saltar, desactivar, marcar como pendientes o borrar pruebas, o simular (mock) la unidad que se prueba.
- Si una prueba es incorrecta, se DEBE parar y explicar el motivo. Solo puede cambiarse con aprobación explícita del
  responsable del proyecto y, si el fallo viene de la especificación, se actualiza primero la especificación.
- Una tarea solo está terminada con tipos, lint y pruebas en verde.
- La lógica de dominio DEBE estar separada de la interfaz, del almacenamiento y de la red.
- Los cambios de esquema DEBEN hacerse mediante migraciones versionadas y probadas.

**Justificación:** escribir la prueba primero obliga a concretar el comportamiento, y mantenerla intacta garantiza que el
código lo cumple y no al revés.

### III. Sin secretos en el repositorio (INNEGOCIABLE)

- Las claves y credenciales NUNCA pueden aparecer en el código, en el repositorio ni en logs.
- La clave de escritura solo la tiene la app de captura. La de consulta es distinta y se añade al compilar Digestario.

**Justificación:** el repositorio es público.

### IV. Fuentes con permiso

- NO se importan ni se publican datos de terceros sin revisar y documentar antes sus condiciones de uso.
- Los datos y las fotos NO se suben al repositorio.
- NO se mezclan en un mismo producto ingredientes de Digestapi y de Open Food Facts, y siempre se indica de dónde salen.

**Justificación:** un dato sin permiso compromete la base entera.

### V. Lo desconocido nunca se presenta como seguro (INNEGOCIABLE)

- Un dato que falta DEBE figurar como «sin comprobar», nunca como «no contiene».
- Solo una persona puede marcar que la etiqueta no indica alérgenos o trazas. «Contiene» y «trazas» van separados.
- En los productos capturados, NADA llega a la API sin revisión humana junto a la foto, con un paso obligatorio para los
  alérgenos.
- **Única excepción:** los datos importados de una fuente permitida pueden publicarse marcados como «sin revisar», con su
  fuente y su año, y con alérgenos y trazas «sin comprobar». NUNCA pueden sustituir a lo aprobado por una persona.
- Un ingrediente no reconocido queda sin enlazar con ninguno conocido. Puede entrar en la tabla con identificador propio,
  marcado «sin clasificar» y con los alérgenos «sin comprobar»; la app y la API NO lo enlazan por parecido. Solo una persona
  puede guardarlo como sinónimo de otro, viendo antes los alérgenos que hereda. Un sinónimo NUNCA cambia por sí solo los alérgenos
  confirmados de un producto.

**Justificación:** un error en un alérgeno puede ser un riesgo para la salud.

### VI. Trazabilidad

- El texto literal de la etiqueta es la referencia. La lista de ingredientes se deriva de él.
- Cada producto aprobado DEBE guardar quién lo revisó y cuándo, y conservar su foto como prueba privada.
- Un cambio crea una versión nueva con fecha y motivo. Las anteriores se conservan.
- La API DEBE entregar la fecha de revisión, o la fuente y el año si el dato es importado.

**Justificación:** los fabricantes cambian la receta sin cambiar el código, y cualquier dato debe poder comprobarse.

### VII. Privacidad y protección de la consulta

- NO se registra quién consulta qué. La IP solo se usa para limitar las peticiones.
- La consulta de PRODUCTOS exige clave y es por código de barras, de uno en uno: sin listado, búsqueda ni descarga
  completa. Estos límites se aplican a la clave de consulta. Con la de escritura, la app de captura puede además pedir la
  lista de productos por revisar y ver las fotos.
- La tabla de INGREDIENTES es pública: puede listarse y DEBE poder descargarse entera, con licencia ODbL y citando a Open
  Food Facts.
- La API NUNCA entrega las fotos a Digestario.

**Justificación:** los productos que alguien consulta pueden revelar datos de salud, y la clave sola protege poco.

### VIII. Contrato estable

- La dirección de la API lleva la versión (`/v1/`). Dentro de una versión solo se añaden datos: no se quitan ni cambian de
  significado.
- Un cambio incompatible DEBE crear otra versión, y la anterior sigue funcionando mientras haya apps que la usen.

**Justificación:** no se puede obligar a que todos los móviles se actualicen a la vez.

## Restricciones técnicas decididas

- App de captura y proyecto aparte de Digestario.
- App en Kotlin nativo, solo para Android y de uso propio.
- API en TypeScript sobre Cloudflare Workers, con D1 para los datos y R2, en un espacio privado, para las fotos.
- App y API en este repositorio, en carpetas separadas.
- Base de datos propia, sin aportar los datos a Open Food Facts.
- Copia semanal automática y descarga manual, en formato abierto y con la restauración probada.
- Código e identificadores en inglés; interfaz, especificaciones y documentación en castellano.
- Código con licencia MIT. La tabla de INGREDIENTES, con licencia ODbL. Los demás datos no tienen licencia
  asignada.

## Pendiente de comprobar

- Si enlazar PRODUCTOS con INGREDIENTES obliga a publicar PRODUCTOS por la licencia ODbL. Se DEBE preguntar a Open Food
  Facts antes de abrir la API a Digestario; no impide especificar ni desarrollar. Si obliga, se quita el enlace.
- Las condiciones de reutilización del fichero de la AESAN, antes de importarlo.
- La licencia de los datos de PRODUCTOS, que depende de las dos anteriores.

## Flujo de trabajo y control de calidad

- Antes de escribir una especificación se entrevista al responsable del proyecto.
- En cada `tasks.md`, las tareas de prueba van antes que las de implementación que cubren.
- Cada plan (`/speckit-plan`) DEBE pasar la comprobación de esta constitución antes de generar tareas.

## Gobernanza

- Cada plan y cada revisión de código DEBEN comprobar que se cumple.
- Esta constitución prevalece sobre cualquier otra práctica del proyecto. `CLAUDE.md` DEBE ser coherente con ella.
- Si una tarea exige saltarse algún principio, se DEBE parar y preguntar. No hay excepciones implícitas.
- **Enmiendas:** se documentan en este fichero con su impacto y las aprueba el responsable del proyecto.
- **Versionado semántico:** MAYOR para eliminar o redefinir principios; MENOR para añadirlos o ampliarlos; PARCHE para
  aclaraciones.

### Enmiendas

- **2.0.2 (2027-01-01), aprobada por el responsable del proyecto.** Aclara en el principio V que un ingrediente nuevo puede
  tener identificador propio, sin clasificar, y en el VII que los límites de consulta son los de la clave de consulta. Impacto:
  `specs/002-captura-movil/` y `specs/003-api-envio-consulta/`.
- **2.0.1 (2026-12-31), aprobada por el responsable del proyecto.** Aclara en el principio V que una persona puede guardar
  sinónimos. Impacto: `specs/002-captura-movil/` y la especificación de la API, aún sin escribir.
- **2.0.0 (2026-12-30), aprobada por el responsable del proyecto.** El principio VII limita a PRODUCTOS la consulta solo
  por código, y la tabla de INGREDIENTES pasa a ser pública. La consulta a Open Food Facts deja de bloquear la
  especificación y pasa a ser requisito para abrir la API a Digestario. Impacto: especificación de la API, aún sin escribir.

**Versión**: 2.0.2 | **Ratificada**: 2026-12-28 | **Última enmienda**: 2027-01-01
