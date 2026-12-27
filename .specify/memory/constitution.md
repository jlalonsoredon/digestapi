# Constitución de Digestapi

> **Borrador, sin ratificar.** Recoge la forma de trabajar de Digestario y lo ya decidido. Los principios sobre los datos
> se añadirán tras la entrevista, con la aprobación del responsable del proyecto.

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

**Justificación:** el repositorio es público.

### IV. Fuentes con permiso

- NO se importan ni se publican datos de terceros sin revisar y documentar antes sus condiciones de uso.

**Justificación:** la base de datos será pública o la usarán otras apps; un dato sin permiso la compromete entera.

## Restricciones técnicas decididas

- App de captura y proyecto aparte de Digestario.
- Base de datos propia, sin aportar los datos a Open Food Facts.
- Cloudflare Workers para la API y D1 para los datos.
- Código e identificadores en inglés; interfaz, especificaciones y documentación en castellano.

## Pendiente de la entrevista

- Quién añade y aprueba productos, y si nada entra sin revisión humana.
- Tratamiento de alérgenos y trazas, y de los datos desconocidos.
- Privacidad: qué se guarda de quien consulta la API.
- Protección de la escritura y de la consulta.
- Contrato con versión entre la API y Digestario.
- Licencias del código y de los datos.

## Flujo de trabajo y control de calidad

- Antes de escribir una especificación se entrevista al responsable del proyecto.
- En cada `tasks.md`, las tareas de prueba van antes que las de implementación que cubren.
- Cada plan (`/speckit-plan`) DEBE pasar la comprobación de esta constitución antes de generar tareas.

## Gobernanza

- Esta constitución prevalece sobre cualquier otra práctica del proyecto. `CLAUDE.md` DEBE ser coherente con ella.
- Si una tarea exige saltarse algún principio, se DEBE parar y preguntar. No hay excepciones implícitas.
- **Enmiendas:** se documentan en este fichero con su impacto y las aprueba el responsable del proyecto.
- **Versionado semántico:** MAYOR para eliminar o redefinir principios; MENOR para añadirlos o ampliarlos; PARCHE para
  aclaraciones. La primera versión ratificada será la 1.0.0.

**Versión**: 0.1.0 (borrador) | **Ratificada**: pendiente | **Última enmienda**: 2026-12-27
