# Investigación: envío y consulta de la API

Consultado el 2027-01-01 en la documentación de Cloudflare.

## I1. Herramientas

- **Decisión**: TypeScript 6.0, Vitest 5 con `@cloudflare/vitest-plugin`, ESLint 10 y Wrangler 4. Ninguna biblioteca en lo que se
  publica.
- **Motivo**: el complemento ejecuta las pruebas en el mismo motor que Workers y simula D1, R2 y Durable Objects sin cuenta.
  `typescript-eslint` todavía no admite TypeScript 7. Son pocas rutas y pocos datos que comprobar.
- **Descartado**: `vitest-pool-workers`, al que sustituye el complemento; Hono y Zod, que añaden dependencias y cálculo.

## I2. Límite por IP

- **Decisión**: un Durable Object por IP, con ventanas fijas de un minuto o una hora. Se identifica con una huella de la IP hecha
  con un secreto (en IPv6, del bloque /64). Una alarma borra todo al acabar la última ventana.
- **Motivo**: hace falta contar por hora y decir cuánto hay que esperar. Cloudflare lo recomienda para límites exactos y entra en
  el plan gratuito.
- **Descartado**: el límite incorporado en Workers, que solo admite 10 o 60 segundos, es aproximado y cuenta por separado en cada
  centro de datos; y contar en D1, que mezclaría las IP con los datos.

## I3. Descarga de ingredientes

- **Decisión**: el catálogo se guarda ya preparado en R2 al cargarlo. Al descargar, el servidor pone delante la cabecera, los
  sinónimos y los nuevos, que son pocos, y envía el resto sin procesarlo. La versión une la del catálogo y un contador de cambios.
- **Motivo**: el plan gratuito da 10 ms de cálculo; componer toda la tabla en cada descarga los podría superar.
- **Descartado**: generarla entera desde D1 en cada petición.

## I4. Guardar todo o nada

- **Decisión**: primero llegan las fotos, cada una con su huella SHA-256, que R2 comprueba al guardarla. Después llega el cambio, que
  se aplica en un solo lote de D1. Una foto sin versión no se ve en ninguna consulta.
- **Motivo**: un lote de D1 se aplica entero o no se aplica, y R2 hace la comprobación sin gastar cálculo.
- **Descartado**: enviar fotos y datos juntos, que obliga a repetirlo todo si se corta.

## I5. Repeticiones y conflictos

- **Decisión**: cada cambio lleva un identificador propio y el servidor recuerda los aplicados. Cada versión dice además de qué
  número parte; si el servidor ya tiene otra, no se aplica y la app pregunta. Si la que tiene es idéntica, se da por recibida.
- **Motivo**: cubre la confirmación perdida, la copia recuperada en otro móvil y el producto capturado sin conexión.

## I6. Dónde se calculan los sinónimos

- **Decisión**: el producto guarda las palabras de la etiqueta y el enlace se resuelve al consultarlo. Las dudas de alérgenos sí se
  guardan, y se recalculan al llegar una versión, un sinónimo o una revisión.
- **Motivo**: un sinónimo vale al momento para todos los productos sin modificarlos, y deshacerlo no deja restos.
- **Detalle**: se siguen las reglas de la app, con el nombre más largo primero, buscando en la base solo las combinaciones de
  palabras de cada ingrediente, sin cargar la tabla entera.

## I7. Código en el cuerpo, no en la dirección

- **Decisión**: las consultas de productos y la búsqueda usan `POST` con el dato en el cuerpo. Se desactivan los registros de
  Workers, que vienen activados y guardan la dirección de cada petición. El código no escribe ningún registro propio.
- **Motivo**: las direcciones acaban en registros y estadísticas; los cuerpos, no.
- **Descartado**: `GET /products/{código}`, más habitual, pero deja escrito qué se consulta.

## I8. Claves

- **Decisión**: 256 bits al azar. El servidor guarda su huella SHA-256, el tipo, una etiqueta y la fecha de anulación. El usuario
  las crea con un script que la enseña una vez en su terminal. En el móvil se cifra con una clave del almacén de Android.
- **Motivo**: con una clave larga y al azar, la huella basta y no consume cálculo. Anular una no afecta a las demás.

## I9. Envío desde la app

- **Decisión**: una cola en la base de la app y WorkManager para vaciarla, con la condición de red o de wifi. Espera cada vez más
  entre reintentos. Un rechazo por datos no se reintenta.
- **Motivo**: sobrevive a cerrar la app y a reiniciar el móvil, y respeta la batería.
- **Detalle**: la dirección del servidor se pone al compilar, en un fichero local que no se sube: la gratuita de Cloudflare puede
  llevar el nombre de la cuenta.
