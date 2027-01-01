# Especificación: envío y consulta de la API

**Carpeta**: `specs/003-api-envio-consulta`

**Creada**: 2027-01-01

**Estado**: aprobada por el usuario el 2027-01-01, con las propuestas marcadas (P), los cambios en la `002` y la enmienda 2.0.2

**Origen**: entrevista del 2027-01-01 (12 preguntas) y decisiones de `docs/MEMORIA.md`.

Cubre el recorrido desde que se aprueba un producto en la app de captura hasta la respuesta que recibirá Digestario. Incluye
el servidor y los cambios que necesita la app.

Lo marcado con **(P)** no salió en la entrevista: lo propone Claude para completar los huecos y el usuario lo aprobó con
esta especificación.

## Escenarios de uso y pruebas

### Historia 1 - Enviar lo aprobado (prioridad: P1)

Al aprobar un producto, la app lo manda al servidor sin que el usuario haga nada más.

**Por qué esta prioridad**: sin envío, el servidor no tiene datos.

**Prueba independiente**: aprobar un producto sin conexión, recuperarla y comprobar que llega una sola vez, completo y con sus
fotos.

**Criterios de aceptación**:

1. **Dada** la clave guardada y conexión, **cuando** se aprueba un producto, **entonces** se envía solo y pasa a «enviado»
   cuando el servidor lo confirma.
2. **Dado** el móvil sin conexión, **cuando** se aprueba, **entonces** queda «pendiente de enviar» y se envía solo al volver la
   conexión, aunque la app no esté abierta **(P)**.
3. **Dado** un envío que falla, **cuando** se mira el producto, **entonces** se ve el motivo y un botón para reintentar. La app
   también lo reintenta sola.
4. **Dado** el ajuste «enviar solo con wifi» activado, **cuando** solo hay datos móviles, **entonces** no se envía y la app
   dice que espera una wifi. De serie está desactivado.
5. **Dado** un envío cuya confirmación se pierde, **cuando** la app lo repite, **entonces** el servidor no crea otra versión ni
   otras fotos y lo confirma.
6. **Dado** un envío a medias, **cuando** se consulta ese código, **entonces** la respuesta es la misma que antes de empezar.
7. **Dado** un envío incompleto o incoherente, **cuando** llega, **entonces** el servidor lo rechaza entero, dice el motivo y la
   app lo enseña, sin reintentarlo sola **(P)**.
8. **Dado** un producto retirado o recuperado en la app, **cuando** hay conexión, **entonces** ese cambio también se envía solo.
9. **Dados** productos aprobados antes de tener servidor, **cuando** se guarda la clave por primera vez, **entonces** se envían
   todos con sus versiones, en orden, además de los sinónimos, los ingredientes nuevos y las retiradas.

---

### Historia 2 - Consultar un producto (prioridad: P1)

Digestario pide un producto por su código y recibe los datos aprobados.

**Por qué esta prioridad**: es el fin del proyecto.

**Prueba independiente**: con un producto en cada estado, consultar sus códigos y uno que no existe, y comparar las respuestas.

**Criterios de aceptación**:

1. **Dado** un producto aprobado, **cuando** se consulta su código con una clave válida, **entonces** se recibe su última versión
   con los datos de RF-011, sin los de RF-012.
2. **Dado** un producto con alérgenos o trazas «sin comprobar», **cuando** se consulta, **entonces** la respuesta lo dice así y
   no se confunde con «no indica ninguno».
3. **Dado** un producto «por revisar», **cuando** se consulta, **entonces** se reciben los datos aprobados, la marca y los
   alérgenos en duda, separados de los confirmados.
4. **Dado** un producto retirado, **cuando** se consulta, **entonces** se reciben solo el código, «retirado» y la fecha.
5. **Dado** un producto retirado que se recupera, **cuando** se consulta, **entonces** se recibe otra vez su última versión.
6. **Dado** un código válido que no está, **cuando** se consulta, **entonces** la respuesta es «no encontrado».
7. **Dado** un código con la cifra de control equivocada, **cuando** se consulta, **entonces** la respuesta es «código no
   válido», no «no encontrado» **(P)**.
8. **Dada** una consulta sin clave o con una que no vale, **cuando** llega, **entonces** se rechaza sin decir si el producto
   existe.
9. **Dado** un fallo interno, **cuando** se consulta, **entonces** la respuesta es un error, nunca «no encontrado».

---

### Historia 3 - Consultar y descargar los ingredientes (prioridad: P1)

Cualquiera puede buscar un ingrediente o descargar la tabla entera.

**Por qué esta prioridad**: los productos enlazan con esta tabla, y Digestario puede usarla sin conexión.

**Prueba independiente**: buscar un ingrediente por su nombre y por un sinónimo, descargar la tabla y comprobar que coinciden.

**Criterios de aceptación**:

1. **Dado** un ingrediente de la tabla, **cuando** se busca por su nombre, por un sinónimo o por su identificador, sin clave,
   **entonces** se recibe el mismo ingrediente, con sus nombres y sus alérgenos.
2. **Dado** un nombre con mayúsculas o espacios distintos, **cuando** se busca, **entonces** se encuentra igual. Uno solo
   parecido no se devuelve como si fuera el mismo.
3. **Dado** un nombre que corresponde a varios ingredientes, **cuando** se busca, **entonces** se reciben todos **(P)**.
4. **Dada** la tabla, **cuando** se descarga, **entonces** el archivo trae todos los ingredientes y sinónimos, el número de
   versión, la licencia ODbL y la mención a Open Food Facts. No dice de qué producto viene ninguno.
5. **Dado** quien ya tiene la última versión, **cuando** pregunta si hay cambios, **entonces** la respuesta lo dice sin enviar
   otra vez la tabla.
6. **Dado** un ingrediente nuevo en un producto aprobado, **cuando** el servidor acepta el envío, **entonces** aparece en la
   tabla «sin clasificar» y con los alérgenos «sin comprobar».
7. **Dado** un ingrediente nuevo que se guarda como sinónimo de otro, **cuando** se pide su identificador antiguo, **entonces**
   se recibe el ingrediente correcto, y ya no figura como nuevo.

---

### Historia 4 - Saber al escanear si ya está (prioridad: P1)

La app mira primero en Open Food Facts y después en nuestra base, aunque el producto no esté en ese móvil.

**Por qué esta prioridad**: evita guardar lo que ya está y permite cambiar de móvil sin recuperar nada a mano.

**Prueba independiente**: con la app recién instalada y la clave puesta, escanear un código de cada caso.

**Criterios de aceptación**:

1. **Dado** un producto con ingredientes en Open Food Facts, **cuando** se escanea, **entonces** la app lo dice y no hay que
   hacer nada, como hasta ahora.
2. **Dado** un producto que allí no está, o está sin ingredientes, y sí está en nuestra base, **cuando** se escanea,
   **entonces** la app dice «Ya está en la base, no hay que hacer nada», con la fecha de revisión y dos botones opcionales: «Ha
   cambiado la etiqueta» y «Corrijo un error». Si no se pulsa ninguno, no se guarda nada.
3. **Dado** un producto que no está en ninguna de las dos, **cuando** se escanea, **entonces** empieza la captura.
4. **Dado** «Corrijo un error» en un producto que no está en el móvil, **cuando** se pulsa, **entonces** se parte de los datos y
   las fotos que tiene el servidor.
5. **Dado** el móvil sin conexión o el servidor sin responder en 5 segundos **(P)**, **cuando** se escanea, **entonces** se
   captura igualmente y queda «sin comprobar en la base». Se comprueba sola cuando haya conexión.
6. **Dado** un borrador capturado así, **cuando** se descubre que ya está en la base, **entonces** la app avisa y deja borrarlo o
   seguir como versión nueva, eligiendo el motivo **(P)**.
7. **Dado** un producto ya aprobado en ese caso, **cuando** se va a enviar, **entonces** el envío se detiene y la app pregunta:
   enviarlo como versión nueva, con su motivo, o no enviarlo y conservar la versión del servidor. Nunca pisa la anterior
   **(P)**.
8. **Dado** un producto retirado en el servidor, **cuando** se escanea, **entonces** la app lo dice y ofrece recuperarlo **(P)**.

---

### Historia 5 - Sinónimos para toda la base (prioridad: P2)

Un sinónimo guardado en la app vale para todos los productos del servidor, estén o no en ese móvil.

**Por qué esta prioridad**: mejora los datos, pero no hace falta para enviarlos ni consultarlos.

**Prueba independiente**: con tres productos en el servidor que lleven el mismo ingrediente sin reconocer y solo uno en el
móvil, guardar el sinónimo y comprobar los tres.

**Criterios de aceptación**:

1. **Dado** un sinónimo nuevo, **cuando** llega al servidor, **entonces** el ingrediente queda enlazado en todos los productos
   que lo llevan, sin crear versiones ni cambiar textos o alérgenos confirmados.
2. **Dado** uno de esos productos, **cuando** el ingrediente trae un alérgeno que no está marcado en «Contiene»,
   **entonces** pasa a «por revisar» con ese alérgeno en duda.
3. **Dado** un producto «por revisar», **cuando** la app tiene conexión, **entonces** sale arriba en el inicio, aunque no esté en
   ese móvil, y se puede abrir con su foto.
4. **Dado** ese producto, **cuando** el usuario confirma que está bien o crea una versión con «Corrijo un error», **entonces** la
   marca desaparece también en la API.
5. **Dado** un sinónimo que se deshace, **cuando** llega al servidor, **entonces** el ingrediente vuelve a «sin clasificar», con
   su identificador de antes, y se quitan las dudas que venían solo de ese sinónimo.
6. **Dada** una versión nueva de la tabla en el servidor, **cuando** la app tiene conexión, **entonces** la descarga y la usa sin
   conexión, con sus sinónimos. Un borrador ya revisado que cambie por ello se revisa otra vez.

---

### Historia 6 - Claves y límites (prioridad: P1)

**Por qué esta prioridad**: el servidor está en Internet y la clave de escritura permite cambiar los datos.

**Prueba independiente**: probar cada operación sin clave, con la de consulta, con la de escritura y con una anulada, y superar
cada límite.

**Criterios de aceptación**:

1. **Dada** la app sin clave, **cuando** el usuario la escribe o la pega en Ajustes, **entonces** se comprueba con el servidor y
   se guarda cifrada. Después no se vuelve a enseñar entera.
2. **Dada** la app sin clave, **cuando** se captura y se aprueba, **entonces** todo funciona y los envíos quedan pendientes.
3. **Dada** una clave anulada, **cuando** la app intenta enviar, **entonces** se para, pide otra y no pierde nada.
4. **Dada** la clave de consulta, **cuando** se intenta enviar algo o ver una foto, **entonces** se rechaza.
5. **Dadas** dos claves de consulta válidas, **cuando** se anula una, **entonces** la otra sigue funcionando.
6. **Dado** un límite superado, **cuando** llega otra petición, **entonces** la respuesta dice «demasiadas consultas» y cuánto
   hay que esperar, nunca «no encontrado».

### Casos límite

- **Sin espacio o sin cuota en el servidor:** la API responde con un error y la app deja el envío pendiente, con el motivo.
- **Servidor con datos más nuevos que el móvil**, por ejemplo al volver a usar un móvil antiguo: se trata como el criterio 7 de
  la historia 4 **(P)**.
- **El mismo nombre como sinónimo de dos ingredientes:** el servidor lo rechaza y la app pide deshacer antes el anterior **(P)**.
- **Ingrediente nuevo mal escrito que se corrige:** si ya no lo lleva la última versión de ningún producto activo, deja de salir
  en la búsqueda y en la descarga **(P)**.
- **Copia manual recuperada en otro móvil:** sus productos se envían como los demás y los que ya están no se repiten.
- **Cambio de la clave a otro servidor:** no se contempla; la dirección va en la app **(P)**.

## Requisitos

### Envío

- **RF-001**: la app DEBE enviar sola cada versión aprobada con sus recortes, los sinónimos guardados o deshechos, los
  ingredientes nuevos, las retiradas, las recuperaciones y las revisiones confirmadas. Los borradores NUNCA se envían.
- **RF-002**: las versiones y los cambios de un producto DEBEN aplicarse en el orden en que se hicieron. El motivo de una
  retirada se guarda en el servidor, pero solo lo ve la app **(P)**.
- **RF-003**: repetir un envío NO DEBE cambiar nada en el servidor.
- **RF-004**: un envío DEBE aplicarse entero o no aplicarse.
- **RF-005**: el servidor DEBE comprobar por su cuenta lo que exige la aprobación en la app (RF-001 a RF-004, RF-012 y RF-015
  de la especificación 002) y que cada foto ha llegado sin daños.
- **RF-006**: un producto solo figura como «enviado» cuando el servidor lo ha confirmado.
- **RF-007**: «solo con wifi» afecta a los envíos, no a la comprobación al escanear **(P)**.

### Consulta de productos

- **RF-008**: los productos DEBEN consultarse con clave, por código y de uno en uno. Con la clave de consulta NO DEBE haber
  listado, búsqueda ni descarga.
- **RF-009**: un UPC y su EAN-13 equivalente DEBEN dar el mismo producto.
- **RF-010**: la API DEBE distinguir estos resultados: encontrado, por revisar, retirado, no encontrado, código no válido, clave
  no válida, demasiadas consultas y error del servidor.
- **RF-011**: de un producto se entregan: código, nombre, marca si la hay, texto literal, lista con niveles e identificadores,
  alérgenos, trazas, estado, alérgenos en duda, fecha de revisión, número de versión y procedencia («Digestapi»). Lo no
  reconocido va marcado como tal.
- **RF-012**: NO se entregan a Digestario: el alias, las fotos ni su existencia, las versiones anteriores, el motivo del cambio
  ni el de la retirada.
- **RF-013**: «contiene» y «trazas» DEBEN indicar cada uno si hay una lista, si la etiqueta no indica ninguno o si está sin
  comprobar.

### Ingredientes

- **RF-014**: la tabla DEBE partir del catálogo de Digestario tal como está (6.901 ingredientes) y ampliarse con los nuevos y
  los sinónimos.
- **RF-015**: la búsqueda y la descarga NO piden clave. Indican la licencia ODbL y citan a Open Food Facts.
- **RF-016**: la búsqueda DEBE mirar nombres y sinónimos, sin contar mayúsculas ni espacios de más, y NO DEBE enlazar por
  parecido.
- **RF-017**: un ingrediente nuevo DEBE tener identificador propio, distinguible de los del catálogo, y figurar «sin
  clasificar» y con los alérgenos «sin comprobar», nunca como si no tuviera.
- **RF-018**: un identificador publicado NUNCA se reutiliza para otro ingrediente **(P)**.
- **RF-019**: cualquier cambio en la tabla DEBE cambiar su número de versión.

### Claves, límites y privacidad

- **RF-020**: la clave de escritura y las de consulta DEBEN ser distintas. Pueden valer varias a la vez y anularse por separado.
  El servidor NO las guarda en claro **(P)**.
- **RF-021**: la clave de escritura NUNCA va en el repositorio, en el instalador, en la copia manual ni en los logs.
- **RF-022**: las fotos DEBEN guardarse en un espacio privado y verse solo con la clave de escritura.
- **RF-023**: límites por IP, que se cambian en la configuración:

  | Operación | Límite |
  |---|---|
  | Consulta de productos | 60 por minuto |
  | Búsqueda de ingredientes | 60 por minuto |
  | Descarga de la tabla | 10 por hora |
  | Claves erróneas, en cualquier operación | 10 por minuto |

- **RF-024**: con la clave de escritura correcta no se aplican los límites, para no cortar un envío largo **(P)**.
- **RF-025**: la IP solo se usa para contar y se borra al terminar el plazo. NO se registra qué código o ingrediente se consulta,
  ni junto a la IP ni por separado.
- **RF-026**: toda la comunicación DEBE ir cifrada; sin cifrar se rechaza **(P)**.

### Contrato y entornos

- **RF-027**: la dirección DEBE llevar la versión (`/v1/`), y dentro de ella solo se añaden datos.
- **RF-028**: las pruebas DEBEN usar una base y unas fotos separadas de las reales.
- **RF-029**: los cambios en las tablas del servidor se hacen con migraciones versionadas y probadas.

### Datos principales

- **Producto**: código, estado (aprobado, por revisar o retirado), fecha del estado y versiones.
- **Versión**: número, nombre, marca, texto, lista, contiene, trazas, fotos, alias, fecha y motivo.
- **Duda**: producto, alérgeno, ingrediente que la causa y si está resuelta.
- **Ingrediente**: identificador, nombres, sinónimos, alérgenos y si está sin clasificar.
- **Clave**: tipo (escritura o consulta), fecha y si está anulada.

## Criterios de éxito

- **CE-001**: con conexión, un producto aprobado se puede consultar en menos de 1 minuto sin tocar nada **(P)**.
- **CE-002**: 20 productos enviados con cortes de conexión a propósito llegan completos, sin faltar ni repetirse ninguno.
- **CE-003**: 95 de cada 100 consultas de un producto se responden en menos de 1 segundo **(P)**.
- **CE-004**: en ningún caso de prueba un dato «sin comprobar», un producto «por revisar» o un fallo se recibe como «no
  contiene» o «no encontrado».
- **CE-005**: una app recién instalada, solo con la clave, reconoce al escanear todos los productos del servidor.
- **CE-006**: la tabla descargada coincide con lo que devuelve la búsqueda para cada ingrediente y sinónimo.
- **CE-007**: después de una sesión completa, en los datos y los registros del servidor no se puede saber qué se consultó ni
  desde qué IP.

## Cambios en la app de captura

Incorporados a la `002` el 2027-01-01:

- **Historia 3, criterio 5:** el producto se busca también en el servidor y, si está, no hay que hacer nada; la versión nueva es
  opcional.
- **Historia 4:** los sinónimos y «por revisar» alcanzan a todos los productos del servidor.
- **RF-008:** la tabla de ingredientes se actualiza desde el servidor; la que va dentro sirve hasta la primera descarga.
- **RF-020 y CE-007:** la app se conecta también al servidor de Digestapi.
- **RF-023:** «Ya está en este móvil» pasa a «Ya está en la base, no hay que hacer nada». Hace falta un apartado para la clave,
  el ajuste de wifi y el estado de los envíos, que no están en el `diseno.png` de la 002.
- **Pantallas nuevas:** DEBEN seguir el [`diseno.png`](diseno.png) de esta especificación, aprobado por el usuario el 2027-01-01. Con él
  aprobó también tres detalles: de la clave guardada se enseñan solo los cuatro últimos caracteres; el alias se puede cambiar en Ajustes;
  y los textos que dicen que las fotos no salen del móvil pasan a decir que se envían solo al servidor privado y que Digestario no las
  recibe.
- La copia manual y su aviso semanal siguen igual hasta la segunda especificación de la API.

## Cambios en la constitución

Enmienda 2.0.2, aprobada por el usuario el 2027-01-01. Son dos aclaraciones:

- **Principio V.** Dice que un ingrediente no reconocido «queda sin identificador», pero en la entrevista se decidió que los
  nuevos entren en la tabla con uno propio. Queda así:
  > Un ingrediente no reconocido queda sin enlazar con ninguno conocido. Puede entrar en la tabla con identificador propio,
  > marcado «sin clasificar» y con los alérgenos «sin comprobar»; la app y la API NO lo enlazan por parecido.
- **Principio VII.** Dice que los PRODUCTOS se consultan sin listado. La app necesita saber cuáles están «por revisar». Se
  añade:
  > Estos límites se aplican a la clave de consulta. Con la de escritura, la app de captura puede además pedir la lista de
  > productos por revisar y ver las fotos.

## Fuera de esta especificación

- Copias semanales en la nube, descarga al ordenador y prueba de restauración: segunda especificación, que DEBE estar terminada
  antes de que Digestario use la API.
- Importar el fichero de la AESAN.
- Los cambios en Digestario, que es otro proyecto.
- Clasificar a mano los ingredientes nuevos, salvo guardarlos como sinónimo.
- Actualizar el catálogo inicial con datos nuevos de Open Food Facts **(P)**.
- Más de una persona añadiendo productos.

## Supuestos y dependencias

- Para programar y probar en el ordenador no hace falta cuenta. Para publicar, el usuario crea la de Cloudflare y contrata R2;
  el dominio lo compra antes de que Digestario use la API.
- Cloudflare trata las IP de quien se conecta para prestar el servicio. RF-025 y CE-007 se refieren a lo que guarda Digestapi;
  al planificar se comprueba qué registros propios activa de serie, para desactivarlos.
- Antes de abrir la API a Digestario hay que preguntar a Open Food Facts por la ODbL. No impide programar ni probar.
- Las pruebas en el móvil real dependen de poder conectarlo.
