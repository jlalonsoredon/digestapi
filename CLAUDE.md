# Digestapi

Base de datos propia de productos con sus ingredientes, para los que no los tienen en Open Food Facts. Tendrá una app de
captura (código de barras y foto de la etiqueta) y una API que consultará Digestario.

- **Fase actual:** desarrollo. App de captura y API hechas y probadas en local; faltan publicar la API de prueba y la prueba de lectura, en pausa.
- Las decisiones están en `docs/MEMORIA.md` y los principios, en `.specify/memory/constitution.md`. `INICIO.md` es el punto
  de partida, con el contexto y los datos comprobados.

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
5. **Lo desconocido nunca se presenta como seguro.** Un dato que falta es «sin comprobar», nunca «no contiene». Lo
   capturado no llega a la API sin revisión humana; lo importado va marcado «sin revisar» y nunca pisa lo aprobado.
6. **Privacidad.** No registrar quién consulta qué. La API nunca entrega las fotos a Digestario.

Si una tarea exige saltarse alguna regla, parar y preguntar.

## Decidido

- App de captura en Kotlin nativo, solo para Android y de uso propio.
- API en TypeScript sobre Cloudflare Workers, con D1 para los datos y R2 para las fotos.
- App y API en este repositorio, en carpetas separadas. Proyecto aparte de Digestario.
- Base de datos propia, sin aportar los datos a Open Food Facts.
- Código con licencia MIT; los datos, sin licencia todavía.

El resto de decisiones está en `docs/MEMORIA.md`. El lector de etiquetas se elige con la prueba de 20 etiquetas. No dar por
hecho lo que no figure allí.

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
