# Investigación: captura en el móvil

Consultado el 2026-12-31. Lo que no está probado se marca como tal.

## I1. Códigos de barras: ML Kit

- **Decisión**: ML Kit con el modelo incluido en la app, limitado a EAN-13, EAN-8, UPC-A y UPC-E. Funciona sin conexión.
- **Motivo**: está hecho para leer códigos en movimiento con la cámara y se integra con CameraX.
- **Qué envía**: [métricas de uso y rendimiento y datos del móvil](https://developers.google.com/ml-kit/android-data-disclosure) a
  Google, como el modelo y la versión de Android. Las imágenes y los códigos leídos
  [no salen del móvil](https://developers.google.com/ml-kit/terms). El usuario lo aceptó el 2026-12-31, porque en esta app no
  hay datos privados. El zoom automático, que envía más datos, no se activa.
- **Alternativa**: ZXing 3.6.0, sin telemetría, si ML Kit falla.
- **Probado** en el emulador, en modo avión y con un código dibujado. Falta la cámara del móvil.

## I2. Códigos internos de tienda

- **Decisión**: rechazar en EAN-13 los prefijos 020–029, 040–049 y 200–299, los UPC-A equivalentes, y en EAN-8 los prefijos
  000–099 y 200–299.
- **Motivo**: [GS1](https://gs1.org/prefixes) los reserva para circulación restringida, dentro de una empresa o una región. Para
  EAN-8 la fuente encontrada es la norma Tag Data Standard de GS1, de 2016.
- **UPC-E**: se expande a UPC-A antes de comprobarlo. Todo se guarda con 13 cifras, menos EAN-8, que conserva las suyas.

## I3. Open Food Facts

- **Decisión**: una consulta por producto a `api/v3/product/`, pidiendo solo código, nombre e ingredientes. «Tiene
  ingredientes» si `ingredients_text_es` o, si falta, `ingredients_text` no está vacío.
- **Motivo**: es lo que hace Digestario en `src/network/off-client.ts`, comprobado hoy. Así las dos apps coinciden.
- **Límite**: [15 consultas de producto por minuto](https://openfoodfacts.github.io/openfoodfacts-server/api/). Los borradores
  pendientes se comprueban de uno en uno, con 5 segundos entre ellos.
- **Identificación**: exigen un `User-Agent` propio y piden un correo de contacto. Se envía solo `Digestapi/versión`, sin
  correo ni usuario, por RF-020. Si algún día lo rechazan, se consulta.

## I4. Enlaces con la tabla: calculados, no guardados

- **Decisión**: cada versión guarda las palabras, el nivel y el orden de sus ingredientes. El enlace se calcula al mostrarlos,
  con la tabla y los sinónimos del momento.
- **Motivo**: guardar o deshacer un sinónimo llega a todos los productos sin modificar ninguna versión aprobada. Es lo que pide
  la historia 4.
- **Consecuencia**: los alérgenos confirmados se guardan aparte y nunca se recalculan. Cada versión anota con qué versión de la
  tabla se revisó.

## I5. Tabla de ingredientes dentro de la app

- **Decisión**: un script exporta del catálogo de Digestario los nombres en castellano, el identificador, cuál es el principal y
  los alérgenos. El resultado queda en `datos/`, fuera del repositorio, y se añade al compilar. Sin él, la compilación falla con
  un mensaje claro; las pruebas usan una tabla inventada.
- **Motivo**: la regla de no subir `datos/`. Nutrientes y componentes digestivos no hacen falta aquí.
- **Búsqueda**: igual que en la prueba de lectura, sin contar mayúsculas ni espacios de más y con el nombre más largo. Los
  sinónimos guardados entran en la misma búsqueda.
- **Tildes**: no cuentan al buscar un ingrediente ni un alérgeno, pero nunca se quitan del texto guardado.

## I6. Base de datos

- **Decisión**: Room 3.0.3, con el esquema de cada versión guardado en el repositorio y una prueba por migración.
- **Motivo**: comprueba las consultas al compilar y es la línea actual; usa solo
  [KSP y el nuevo acceso a SQLite](https://developer.android.com/training/data-storage/room/migration-2-to-3).
- **Probado** el 2026-12-31 en el emulador, con Kotlin 2.5.0.

## I7. Fotos

- **Decisión**: la foto entera y los recortes van en la carpeta privada de la app. El recorte se saca a la resolución original y
  se guarda en JPEG de calidad 95, sin copiar los datos que añade la cámara.
- **Copia automática de Android**: desactivada, tanto en la nube como al pasar de un móvil a otro.
- **Foto borrosa**: se mide, por trozos, el mayor salto entre dos píxeles vecinos frente al contraste del trozo. En Kotlin y sin
  bibliotecas. La misma medida sirve para «Se lee bien» en la cámara. Sustituye a la varianza del laplaciano, que no separaba
  bien el desenfoque ligero.
- **Probado** con las 20 fotos de la prueba de lectura: avisa en 2, las menos nítidas, y en las 20 si se desenfocan. Falta
  ajustarlo con la cámara de la app. No distingue un texto de cualquier otro dibujo nítido.

## I8. Lector intercambiable

- **Decisión**: una interfaz que recibe un recorte y devuelve líneas y palabras, con su posición si la conoce. Sin posición, el
  subrayado de alérgenos sale en el texto y no en la foto (RF-014).
- **Mientras no se elija**: no hay lector, y la app se comporta como cuando la lectura falla: texto a mano.

## I9. Versiones comprobadas en los repositorios oficiales

CameraX 1.7.0, Room 3.0.3, ML Kit (códigos de barras) 17.3.0, KSP 2.3.16 y Kotlin Serialization 1.13.0. El resto, como en la prueba de lectura.

## I10. Teclado sin correcciones

- **Decisión**: el texto de la etiqueta, el nombre y la marca se escriben en campos marcados como «contraseña visible» y sin
  sugerencias.
- **Motivo**: el teclado de Google cambió «extracto» por «extractor» en el emulador, aunque el campo pedía no corregir ni sugerir.
  El texto tiene que ser literal. Comprobado el 2026-12-31: con esta marca ya no cambia nada. Falta mirarlo con el teclado del
  móvil.

## I11. Corregir un error sin tocar la versión anterior

- **Decisión**: el borrador usa copias de los recortes, byte a byte si el fichero solo contiene la imagen. No conserva «no indica
  ninguno», que se vuelve a elegir, y hay que confirmar otra vez los cinco pasos.
- **Motivo**: guardar otra vez el JPEG le quitaría calidad, y borrar el borrador no debe dejar sin foto lo aprobado. «No indica
  ninguno» solo lo marca el usuario.
- Comprobado el 2026-12-31 en el emulador, con consultas reales: Open Food Facts también responde 200, con los ingredientes
  vacíos, para un código inventado (8412345678905). El contrato ya lo trata como «no los tiene».
