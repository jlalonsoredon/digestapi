# Digestapi

Base de datos propia de productos con sus ingredientes, para los que no los tienen en Open Food Facts. Tendrá una app de
captura (código de barras y foto de la etiqueta) y una API que consultará Digestario.

- **Fase actual:** definición. Sin especificación aprobada y sin código.
- La idea completa, lo propuesto y las preguntas abiertas están en `INICIO.md`.

## Forma de trabajar con el usuario

- Responder siempre en castellano.
- En las entrevistas, **una sola pregunta por mensaje**, con una respuesta recomendada. Esto prevalece sobre las rondas
  de preguntas de la skill `grilling`.
- Separar lo decidido de lo propuesto. Lo propuesto no se da por aprobado.
- Commits, subidas a GitHub, cuentas, servicios de pago e instalaciones, solo con permiso.
- Proyecto independiente de Digestario (`E:\desarrollos\digestario`): se puede leer, pero no cambiar nada allí desde aquí.

## Reglas innegociables

1. **La especificación manda.** No programar una función sin especificación aprobada.
2. **TDD obligatorio**, sin alterar las pruebas para que pasen.
3. **Sin claves en el repositorio**, que es público, ni en logs.
4. **Fuentes con permiso.** No importar ni publicar datos de terceros sin revisar sus condiciones de uso. `datos/` no se
   sube al repositorio.

Si una tarea exige saltarse alguna regla, parar y preguntar.

## Decidido

- App de captura y proyecto aparte de Digestario.
- Base de datos propia, sin aportar los datos a Open Food Facts.
- Cloudflare Workers para la API y D1 para los datos.

El resto (lenguaje, app, lectura del texto, revisión, licencias…) está pendiente de la entrevista. No darlo por hecho.

## Flujo de trabajo: Spec-Driven Development (Spec Kit)

- Principios → especificar → planificar → tareas → implementar.
- Skills: `/speckit-constitution`, `/speckit-specify`, `/speckit-plan`, `/speckit-tasks`, `/speckit-implement`.
- Una especificación por función, en `specs/NNN-nombre/`.
- Antes de escribir o rehacer una especificación, entrevistar al usuario con `grill-me`. No decidir por él el alcance ni
  las reglas.
- Si cambia el comportamiento, se actualiza primero la especificación.
- Cada criterio de aceptación debe poder comprobarse.

## Pruebas

- Escribir las pruebas antes que el código, a partir de los criterios de aceptación; ejecutarlas y comprobar que fallan;
  después, el código mínimo para que pasen, y refactorizar en verde.
- Prohibido debilitar aserciones, cambiar valores esperados, saltar, desactivar o borrar pruebas, o simular la unidad
  probada. Si una prueba parece incorrecta, parar y preguntar; si el fallo viene de la especificación, actualizarla
  primero.
- Antes de dar una tarea por terminada: tipos, lint y pruebas en verde.
- Ante un fallo, buscar la causa raíz con `systematic-debugging`.

## Convenciones

- Código e identificadores en inglés. Interfaz, especificaciones y documentación en castellano.
- Lógica de dominio separada de la interfaz, del almacenamiento y de la red.
- Cambios de esquema siempre mediante migraciones versionadas.

## Memoria del proyecto

Al cerrar una fase o decidir algo, actualizar `docs/MEMORIA.md`.

@docs/MEMORIA.md
