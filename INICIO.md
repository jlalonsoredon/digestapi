# Digestapi: punto de partida

Resumen de la idea hablada el 2026-12-27, para retomarla en otra conversación.
**No hay nada creado, especificado ni contratado.** «Digestapi» es solo el nombre de la carpeta.

## Para el asistente que lo retome

- Responder siempre en castellano y hacer **una sola pregunta por mensaje**, con una respuesta recomendada.
- No programar nada todavía: primero la entrevista, después las reglas del proyecto y la especificación.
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

## Decidido por el usuario

| Decisión | Motivo |
|---|---|
| App y proyecto aparte, en su propia carpeta | Es otra aplicación, con otro fin |
| Base de datos propia, en vez de añadir los datos a Open Food Facts | No quiere que cualquiera pueda editar o meter mal los ingredientes |
| Cloudflare Workers para la API y D1 para los datos | Todo en un servicio; D1 es SQLite, como en Digestario, y migrar a PostgreSQL sería sencillo |

## Propuesto, sin decidir

- **Lectura del texto en el móvil**, no en el servidor.
- **Nada entra sin revisión humana**, sobre todo los alérgenos: un error de lectura puede ser un riesgo.
- **Datos de cada producto:** código, nombre, marca, texto de ingredientes, lista separada, alérgenos, trazas y fecha de
  revisión.
- **Clave de escritura** solo en la app de captura; nunca en Digestario.
- **Un dominio propio para la API:** permite cambiar de servidor sin actualizar las apps instaladas.
- **Para poder migrar:** SQL estándar, consultas en un solo módulo, migraciones versionadas y lógica separada de Cloudflare.
- **Contrato con versión** entre la API y Digestario, para que un cambio aquí no rompa la otra app.
- **Exportación propia periódica** de los datos, además de lo que ofrezca D1.

## Preguntas para la entrevista

1. ¿Quién puede añadir y aprobar productos: solo el usuario o también personas autorizadas?
2. ¿Qué se guarda de cada producto? ¿Se conserva la foto?
3. ¿Con qué se lee el texto de la etiqueta?
4. ¿Cómo se separan los ingredientes y se enlazan con el catálogo de Digestario?
5. ¿Qué pasa cuando el fabricante cambia los ingredientes y mantiene el código?
6. ¿La consulta de la API es pública o necesita alguna protección contra abusos?
7. ¿Qué pasa si más adelante Open Food Facts ya tiene los ingredientes?
8. ¿La app de captura es solo para Android? ¿Se publica o es de uso propio?
9. ¿Qué nombre, repositorio y licencias tendrán la app y los datos?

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
  a Google; aquí habría que decidir si se aplica la misma regla.
- Yuka tiene productos que faltan en Open Food Facts, pero no se conoce una API pública suya. No copiar sus datos sin
  permiso; sí se puede fotografiar el envase.
- Cómo afecta la licencia ODbL a una base que se usa junto a Open Food Facts. Por prudencia, no mezclar sus datos con los
  propios.

## Orden propuesto

1. Entrevista y reglas del proyecto.
2. Prueba de lectura con unas 20 etiquetas.
3. Especificación de la API y de la app de captura, y después programarlas.
4. Cambio en Digestario, con su propia especificación.

## Para empezar

Abrir una conversación nueva en `E:\desarrollos\digestapi` y escribir:

> Lee INICIO.md y empieza la entrevista, con una pregunta cada vez.
