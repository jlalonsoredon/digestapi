# Digestapi: punto de partida

Resumen de la idea hablada el 2026-12-27, para retomarla en otra conversación.

> **Actualizado el 2026-12-28:** la entrevista ya está hecha. Las decisiones vigentes están en `docs/MEMORIA.md` y prevalecen
> sobre este documento, que se conserva por el contexto y los datos comprobados.

## Para el asistente que lo retome

- Responder siempre en castellano y hacer **una sola pregunta por mensaje**, con una respuesta recomendada.
- No programar nada todavía: primero la revisión de la ODbL y la prueba de lectura, después las especificaciones.
- Separar lo decidido de lo propuesto: lo segundo aún no lo ha aprobado el usuario.
- Este proyecto es independiente de Digestario (`E:\desarrollos\digestario`). No cambiar nada allí desde aquí.
- Hacer commits, subir a GitHub, crear cuentas o instalar cosas, solo con permiso.

## El problema

Digestario es un diario de alimentos y molestias digestivas para Android. Al escanear un producto, consulta Open Food
Facts, pero a muchos les faltan los ingredientes. Sin ellos no se pueden ver sus componentes (gluten, lactosa…) ni
usarlos bien en el análisis.

## La idea

1. **App de captura**, aparte de Digestario: lee el código de barras y mira si Open Food Facts tiene los ingredientes.
2. Si faltan, se hace una foto a la etiqueta, se lee el texto y se corrige y aprueba.
3. El producto se guarda en una **base de datos propia**, con una **API**.
4. **Digestario** consulta primero Open Food Facts y, solo si no hay ingredientes, esa API.

## Decisiones

Las propuestas y preguntas que había aquí se resolvieron en la entrevista. Ver `docs/MEMORIA.md`.

## Lo más incierto

- **La lectura de etiquetas:** letra pequeña, envases curvos, brillos y varios idiomas. Conviene probarla con unas 20
  etiquetas reales antes de construir nada más: si sale mal, cambia todo el diseño.
- **Pasar de texto a lista:** «harina de trigo (gluten), azúcar, emulgente (lecitina de soja)» tiene que acabar en
  ingredientes con subingredientes, enlazados con el catálogo. Solo con el texto, Digestario podría mostrarlo, pero no
  analizarlo.

## Lo que implica en Digestario

Se haría allí, con su propia especificación y con la aprobación del usuario:

- Cambiar dos reglas de su `CLAUDE.md` y su constitución: «Local-first… sin backend» y «Red mínima», que hoy solo
  permite consultar Open Food Facts.
- Privacidad: la API recibiría el código y la IP de quien consulta. Propuesto: no guardar registros, pedir permiso antes
  de la primera consulta, poder desactivarla y declararlo en Google Play.
- Si la API no responde, todo debe seguir funcionando como ahora.
- Guardar la respuesta en el móvil, en tablas separadas de las de Open Food Facts, e indicar de dónde sale cada dato.

Ficheros de Digestario que conviene leer:

| Fichero | Para qué |
|---|---|
| `CLAUDE.md` y `docs/MEMORIA.md` | Reglas, forma de trabajar y decisiones |
| `src/network/off-client.ts` | Cómo consulta Open Food Facts |
| `src/domain/off-ingredients.ts` | La lista de ingredientes que entiende: posición, ingrediente padre, nivel, identificador (p. ej. `en:onion`), texto y porcentaje |
| `src/domain/barcode.ts` | Códigos de barras |
| `catalog/` | Catálogo de ingredientes, con los identificadores de Open Food Facts |
| `modules/barcode-scanner/` | Lector propio con CameraX y zxing-cpp, quizá reutilizable |

## Datos comprobados el 2026-12-27

Pueden cambiar: revisarlos antes de decidir.

- **Workers, plan gratuito:** 100.000 peticiones al día y 10 ms de procesador por petición. El de pago, desde 5 $ al mes.
- **D1, plan gratuito:** 500 MB por base, 5 GB en total, 5 millones de filas leídas y 100.000 escritas al día, y 7 días
  para volver atrás. Al pasar el límite diario, las consultas fallan hasta el día siguiente. De pago, 10 GB por base.
- **PostgreSQL:** las páginas de Cloudflare consultadas no ofrecen uno propio; haría falta otro proveedor, conectado con
  Hyperdrive.
- **Open Food Facts:** los datos tienen licencia ODbL y las fotos, CC BY-SA. Para escribir hace falta una cuenta.

Fuentes: [Workers](https://developers.cloudflare.com/workers/platform/pricing/),
[precios de D1](https://developers.cloudflare.com/d1/platform/pricing/),
[límites de D1](https://developers.cloudflare.com/d1/platform/limits/),
[Hyperdrive](https://developers.cloudflare.com/hyperdrive/) y
[API de Open Food Facts](https://openfoodfacts.github.io/openfoodfacts-server/api/).

## Sin comprobar

- Si D1 permite elegir una región europea, y qué exige el RGPD en este caso.
- Qué lectores de texto funcionan en el móvil sin enviar datos fuera. Digestario descartó ML Kit porque envía telemetría
  a Google; aquí se admite en la prueba de lectura.
- Yuka tiene productos que faltan en Open Food Facts, pero no se conoce una API pública suya. No copiar sus datos sin
  permiso; sí se puede fotografiar el envase.
- Cómo afecta la licencia ODbL a una base que se usa junto a Open Food Facts. Por prudencia, no mezclar sus datos con los
  propios.

## Orden propuesto

1. Entrevista y constitución 1.0.0 (hechas).
2. Revisión de la licencia ODbL del catálogo y prueba de lectura con 20 etiquetas.
3. Especificación de la API y de la app de captura, y después programarlas.
4. Cambio en Digestario, con su propia especificación.
