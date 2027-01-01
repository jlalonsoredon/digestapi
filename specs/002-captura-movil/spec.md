# Especificación: captura en el móvil

**Carpeta**: `specs/002-captura-movil`

**Creada**: 2026-12-31

**Estado**: aprobada por el usuario el 2026-12-31, con las propuestas marcadas (P). Cambio decidido por él el mismo día: se
admiten las métricas de ML Kit (RF-020 y CE-007). Ampliada el 2027-01-01 con los cambios de
[`003-api-envio-consulta`](../003-api-envio-consulta/spec.md), marcados **(003)** y aún sin programar

**Origen**: entrevista del 2026-12-31 (13 preguntas), decisiones de `docs/MEMORIA.md` y diseño aprobado el mismo día
([`diseno.png`](diseno.png)).

App para Android de uso propio. Cubre desde escanear un producto hasta dejarlo aprobado como «pendiente de enviar». Todo
ocurre en el móvil; el envío a la API va en la especificación `003`.

Lo marcado con **(P)** no salió en la entrevista: lo propuso Claude para completar los huecos y el usuario lo aprobó con
esta especificación.

## Escenarios de uso y pruebas

### Historia 1 - Capturar un producto (prioridad: P1)

En la tienda o en casa, el usuario escanea el código, fotografía los ingredientes, ajusta el recorte y guarda un borrador
para revisarlo con calma.

**Por qué esta prioridad**: sin captura no hay nada que revisar.

**Prueba independiente**: en modo avión, escanear un producto, hacerle dos fotos y encontrar el borrador al volver a abrir la
app.

**Criterios de aceptación**:

1. **Dado** un código EAN-13, EAN-8 o UPC, **cuando** entra en el recuadro de la cámara, **entonces** se lee solo y se pasa a
   la foto.
2. **Dado** un código escrito a mano con la cifra de control equivocada, **cuando** se confirma, **entonces** la app lo dice y
   no sigue.
3. **Dado** un código interno de tienda, **cuando** se lee o se escribe, **entonces** la app explica por qué no sirve y no
   deja capturarlo.
4. **Dada** una foto, **cuando** el usuario ajusta el recorte y guarda, **entonces** queda un borrador con el código, la foto
   entera y el recorte, y la lectura empieza sola.
5. **Dado** un borrador con una foto, **cuando** el usuario añade otras, **entonces** puede llegar a cuatro, cada una con su
   recorte. Con cuatro ya no se ofrece añadir más.
6. **Dada** una foto que puede salir borrosa, **cuando** se muestra el recorte, **entonces** la app avisa y deja repetirla o
   guardarla.
7. **Dado** el móvil sin conexión, **cuando** se captura un producto, **entonces** todo funciona igual y el borrador queda
   «sin comprobar en Open Food Facts».
8. **Dado** un código que ya tiene un borrador, **cuando** se escanea, **entonces** se abre ese borrador y no se crea otro.

---

### Historia 2 - Revisar y aprobar (prioridad: P1)

El usuario recorre cinco pasos, Texto, Lista, Contiene, Trazas y Aprobar, con la foto a la vista en todos.

**Por qué esta prioridad**: la revisión humana es lo que hace fiable el dato.

**Prueba independiente**: con un borrador ya leído, completar los pasos y comprobar que el producto queda aprobado con
exactamente lo que se confirmó.

**Criterios de aceptación**:

1. **Dado** un borrador leído, **cuando** se abre Texto, **entonces** se ven juntos el recorte y el texto, que se puede
   corregir.
2. **Dado** un lector que falla o no devuelve texto, **cuando** se abre Texto, **entonces** el campo está vacío, la app lo dice
   y se puede escribir a mano.
3. **Dado** el texto «emulgente (lecitina de soja), sal», **cuando** se abre Lista, **entonces** hay tres ingredientes, con
   «lecitina de soja» dentro de «emulgente».
4. **Dada** una lista mal separada, **cuando** el usuario une, separa o cambia de nivel un ingrediente, **entonces** cambia la
   lista y el texto sigue igual.
5. **Dada** una lista corregida a mano, **cuando** el usuario va a cambiar el texto, **entonces** la app avisa de que perderá
   esos arreglos. Si sigue, la lista se rehace y hay que revisar otra vez Lista, Contiene y Trazas.
6. **Dado** «harina de trigo» en la lista, **cuando** se abre Contiene, **entonces** «Gluten» sale marcado, el primero y con el
   motivo «harina de trigo».
7. **Dado** «puede contener trazas de huevo», **cuando** se abren los pasos de alérgenos, **entonces** «Huevo» sale propuesto en
   Trazas y no en Contiene.
8. **Dado** un alérgeno detectado, **cuando** el usuario lo desmarca, **entonces** su fila pasa a aviso. Al confirmar el paso,
   la app lo pregunta otra vez y después deja seguir.
9. **Dada** una etiqueta donde la app no detecta alérgenos, **cuando** se abre el paso, **entonces** no hay nada elegido: el
   usuario tiene que marcar alguno, «No indica ninguno» o «Sin comprobar» para seguir.
10. **Dado** un ingrediente sin reconocer, **cuando** se abre Contiene, **entonces** la app avisa: «Hay 1 ingrediente sin
    reconocer. Mira si es un alérgeno».
11. **Dado** un producto sin nombre, sin texto, sin foto o con un paso de alérgenos sin confirmar, **cuando** se abre Aprobar,
    **entonces** no se puede aprobar y la app dice qué falta.
12. **Dado** un producto completo, **cuando** se aprueba, **entonces** queda «pendiente de enviar» con el alias, la fecha y el
    motivo de la versión, y se borran las fotos enteras.
13. **Dada** una revisión a medias, **cuando** se cierra la app, **entonces** al volver sigue en el mismo paso con todo lo
    hecho.

---

### Historia 3 - Evitar trabajo repetido (prioridad: P2)

La app avisa si Open Food Facts ya tiene los ingredientes o si el producto ya está aprobado en el móvil.

**Por qué esta prioridad**: ahorra tiempo, pero la captura funciona sin ella.

**Prueba independiente**: con respuestas simuladas de Open Food Facts, comprobar los avisos con y sin conexión.

**Criterios de aceptación**:

1. **Dado** un código con ingredientes en Open Food Facts, **cuando** se escanea con conexión, **entonces** se muestran y se
   ofrece escanear otro o capturarlo igualmente.
2. **Dado** un borrador sin comprobar, **cuando** se abre la app con conexión, **entonces** se comprueba y, si allí están los
   ingredientes, el borrador muestra el aviso. No se borra solo.
3. **Dado** un producto sin comprobar en Open Food Facts, **cuando** se aprueba, **entonces** la app lo recuerda y deja
   aprobar.
4. **Dado** un error de Open Food Facts o una espera de más de 5 segundos **(P)**, **cuando** se escanea, **entonces** se sigue
   como sin conexión.
5. **Dado** un producto aprobado en el móvil o en el servidor, **cuando** se escanea, **entonces** la app dice «Ya está en la
   base, no hay que hacer nada» y deja dos botones opcionales, «Ha cambiado la etiqueta» y «Corrijo un error». Si no se pulsa
   ninguno, no se guarda nada **(003)**.
6. **Dado** «corrijo un error», **cuando** empieza la versión nueva, **entonces** parte de los datos y los recortes que ya hay,
   sin pedir otra foto.
7. **Dado** «ha cambiado la etiqueta», **cuando** empieza la versión nueva, **entonces** pide fotos nuevas.
8. **Dada** una versión nueva sin aprobar, **cuando** se consulta el producto, **entonces** sigue valiendo la anterior.

---

### Historia 4 - Guardar sinónimos (prioridad: P2)

El usuario indica que un ingrediente sin reconocer es otro nombre de uno que está en la tabla.

**Por qué esta prioridad**: cada sinónimo mejora todas las capturas siguientes, pero no hace falta para aprobar.

**Prueba independiente**: con tres productos que lleven el mismo ingrediente sin reconocer, uno de ellos aprobado, guardar el
sinónimo y comprobar el efecto en los tres.

**Criterios de aceptación**:

1. **Dado** un ingrediente sin reconocer, **cuando** el usuario lo toca, **entonces** puede dejarlo así o buscar en la tabla. La
   app no propone ninguno por parecido.
2. **Dado** un ingrediente elegido en la búsqueda, **cuando** se va a guardar, **entonces** se ven los alérgenos que heredará el
   sinónimo y hay que confirmarlo.
3. **Dado** un sinónimo guardado, **cuando** aparece en otra captura, con mayúsculas o espacios distintos, **entonces** se
   reconoce.
4. **Dado** un borrador con la lista ya revisada, **cuando** un sinónimo la cambia, **entonces** hay que revisar otra vez Lista,
   Contiene y Trazas.
5. **Dado** un producto aprobado, **cuando** un sinónimo le afecta, **entonces** el ingrediente queda reconocido sin crear una
   versión, y el texto y los alérgenos confirmados siguen igual.
6. **Dado** ese producto, **cuando** el ingrediente trae un alérgeno que no está marcado, **entonces** pasa a «por revisar»,
   arriba en el inicio. El usuario mira la foto y confirma que está bien o crea una versión con «corrijo un error» **(P)**.
7. **Dado** un sinónimo, **cuando** se deshace, **entonces** el ingrediente vuelve a «sin reconocer» en todos los productos, con
   el mismo efecto sobre los borradores. En los aprobados no cambia ningún alérgeno.
8. **Dado** un sinónimo guardado o deshecho, **cuando** llega al servidor, **entonces** su efecto y «por revisar» alcanzan a
   todos los productos del servidor, no solo a los de este móvil **(003)**.

---

### Historia 5 - Copiar y recuperar (prioridad: P2)

Mientras no exista el envío, el usuario guarda lo aprobado en un archivo y puede recuperarlo en otro móvil.

**Por qué esta prioridad**: protege el trabajo hecho, que solo está en el móvil.

**Prueba independiente**: guardar la copia, instalar la app limpia, recuperar y comparar.

**Criterios de aceptación**:

1. **Dados** productos aprobados, **cuando** se guarda la copia, **entonces** el usuario elige la carpeta y queda un solo
   archivo, después de avisarle de que contiene las fotos y no va cifrado **(P)**.
2. **Dada** una copia, **cuando** se recupera en una app vacía, **entonces** están todos los productos con sus versiones, fotos,
   alérgenos, fechas y sinónimos.
3. **Dada** una app con productos, **cuando** se recupera una copia, **entonces** se añaden los que faltan, no se toca ninguno
   de los que ya hay y la app dice cuántos ha añadido y cuántos ha dejado igual **(P)**.
4. **Dado** un archivo dañado o de otro tipo, **cuando** se intenta recuperar, **entonces** la app lo dice y no cambia nada.
5. **Dada** una versión aprobada hace más de 7 días y sin copiar, **cuando** se abre el inicio, **entonces** aparece el aviso.
   Con 7 días o menos, no.
6. **Dada** una copia que no termina, **cuando** falla, **entonces** la app lo dice y el aviso sigue.

---

### Historia 6 - Borrar y retirar (prioridad: P3)

**Por qué esta prioridad**: hace falta pocas veces.

**Prueba independiente**: borrar un borrador, retirar un aprobado y recuperarlo.

**Criterios de aceptación**:

1. **Dado** un borrador, **cuando** se borra y se confirma, **entonces** desaparece con sus fotos. Si era una versión nueva, la
   anterior no cambia.
2. **Dado** un producto aprobado, **cuando** se retira, **entonces** hay que escribir un motivo, deja de estar «pendiente de
   enviar» y conserva sus versiones y fotos.
3. **Dado** un producto retirado, **cuando** se recupera, **entonces** vuelve a estar como antes.
4. **Dado** un producto aprobado, **cuando** se busca cómo borrarlo, **entonces** solo se ofrece retirarlo.

### Casos límite

- **Etiqueta en varios idiomas:** el usuario recorta solo el castellano.
- **Fotos que se solapan:** el texto repetido no se quita solo; lo corrige el usuario.
- **Fotos añadidas, quitadas o recortadas de nuevo después de corregir el texto:** la app avisa antes de sustituirlo **(P)**.
- **Sin espacio en el móvil:** la app lo dice y no deja un borrador ni una copia a medias **(P)**.
- **Permiso de cámara denegado:** la app explica para qué hace falta y deja escribir el código, pero no capturar sin foto
  **(P)**.
- **Alérgeno que está a la vez en ingredientes y en trazas:** se propone en los dos pasos.
- **Producto retirado que se escanea:** la app enseña el motivo y ofrece recuperarlo **(P)**.

## Requisitos

### Código y captura

- **RF-001**: la app DEBE aceptar solo EAN-13, EAN-8 y UPC con la cifra de control correcta, escaneados o escritos.
- **RF-002**: un UPC y su EAN-13 equivalente, con un cero delante, DEBEN tratarse como el mismo producto **(P)**.
- **RF-003**: DEBEN rechazarse los códigos reservados para uso interno: EAN-13 que empiezan por 02, 04 o de 20 a 29, los UPC
  equivalentes y los EAN-8 que empiezan por 0 o 2 **(P)**.
- **RF-004**: cada producto DEBE tener entre una y cuatro fotos, cada una con su recorte. Los textos se unen en el orden de las
  fotos.
- **RF-005**: la lectura DEBE hacerse en el móvil y sin conexión. El lector DEBE poder cambiarse sin modificar el resto de la
  app.

### Lista e ingredientes

- **RF-006**: el texto DEBE guardarse tal como lo confirma el usuario. La lista se deriva de él y contiene sus mismas palabras.
- **RF-007**: la lista DEBE conservar los niveles y el orden. Un paréntesis después de un ingrediente abre un nivel; la coma y
  la «y» separan.
- **RF-008**: la app DEBE reconocer los ingredientes con la tabla que lleva dentro y los sinónimos guardados, sin contar
  mayúsculas ni espacios de más. NO DEBE enlazar por parecido. La tabla se actualiza desde el servidor; la que va dentro sirve
  hasta la primera descarga **(003)**.
- **RF-009**: lo no reconocido DEBE quedar marcado y en una lista de ingredientes nuevos, con los productos donde aparece. No
  impide aprobar.
- **RF-010**: un sinónimo DEBE elegirlo y confirmarlo el usuario, valer para todos los productos y poder deshacerse.

### Alérgenos

- **RF-011**: la app DEBE proponer los alérgenos con la tabla de ingredientes, más los nombres de los 14 alérgenos y «frutos
  secos» en las frases «contiene…» y «puede contener…». Entre varios nombres vale el más largo: «leche de coco» no es «leche».
- **RF-012**: «Contiene» y «Trazas» DEBEN confirmarse por separado. En cada uno vale una lista de alérgenos, «No indica ninguno»
  o «Sin comprobar», y solo una de las tres.
- **RF-013**: «No indica ninguno» NUNCA puede salir elegido sin que lo toque el usuario. «Sin comprobar» NUNCA puede mostrarse
  como «no contiene».
- **RF-014**: cada alérgeno propuesto DEBE mostrar qué palabras de la etiqueta lo motivan. Si el lector da su posición, también
  se subrayan sobre la foto; si no, en el texto.

### Aprobación y versiones

- **RF-015**: para aprobar DEBE haber código, nombre, texto, al menos una foto y los dos pasos de alérgenos confirmados. La
  marca es opcional.
- **RF-016**: cada versión aprobada DEBE guardar su contenido, sus recortes, el alias de quien revisa, la fecha y el motivo:
  primera captura, «ha cambiado la etiqueta» o «corrijo un error». No se modifica después, salvo los enlaces de RF-010.
- **RF-017**: el alias se pide la primera vez y se puede cambiar **(P)**. Los cambios no afectan a lo ya aprobado.

### Fotos y privacidad

- **RF-018**: la foto entera DEBE borrarse al aprobar. El recorte se conserva con su calidad original, sin datos de lugar ni
  del móvil.
- **RF-019**: las fotos DEBEN guardarse dentro de la app, fuera de la galería. Ni las fotos ni los datos entran en la copia
  automática de Android en la nube **(P)**.
- **RF-020**: la app DEBE consultar solo Open Food Facts y enviarle solo el código de barras, sin ningún dato del usuario. Se
  admiten las métricas de uso y rendimiento que ML Kit manda a Google, que no incluyen fotos, textos ni códigos. Sin
  publicidad, y sin otras estadísticas ni avisos de fallos a terceros. Además se conecta al servidor de Digestapi para lo que
  dice la `003` **(003)**.

### Copia

- **RF-021**: la copia DEBE incluir los productos aprobados y retirados, con todas sus versiones y recortes, los sinónimos y la
  lista de ingredientes nuevos. Los borradores no entran, y la app lo dice al guardarla **(P)**.
- **RF-022**: el formato DEBE ser abierto y llevar un número de versión, para poder leerlo en el futuro **(P)**.

### Aspecto

- **RF-023**: las pantallas DEBEN seguir `diseno.png`, en claro y oscuro según el ajuste del móvil. Cambian tres textos, porque
  aún no hay envío: «Aprobar y enviar» pasa a «Aprobar»; el aviso de la copia habla de la copia manual; y «Ya está en
  Digestapi» pasa a «Ya está en este móvil» **(P)**. Con el envío, este último pasa a «Ya está en la base, no hay que hacer
  nada», y se añaden la clave, el ajuste de wifi y el estado de los envíos **(003)**.
- **RF-024**: la app NO DEBE usar el coral de Digestario. Todo aviso lleva icono y texto, no solo color.
- **RF-025**: lo que se pulsa DEBE medir al menos 48 dp, los textos tener un contraste de 4,5:1 o más, y todo poder usarse con
  el lector de pantalla y con la letra del sistema al 200 % **(P)**.

### Datos principales

- **Producto**: código, estado (aprobado, por revisar o retirado) y versiones.
- **Borrador**: código, fotos enteras, recortes, textos, paso en el que está y si se ha comprobado en Open Food Facts.
- **Versión**: nombre, marca, texto, lista, contiene, trazas, recortes, alias, fecha y motivo.
- **Ingrediente de la lista**: palabras de la etiqueta, nivel, orden y enlace a la tabla, si lo tiene.
- **Sinónimo**: nombre nuevo, ingrediente de la tabla y fecha.
- **Ingrediente nuevo**: nombre y productos donde aparece.

## Criterios de éxito

- **CE-001**: capturar un producto con una foto, desde el inicio hasta el borrador, lleva menos de 1 minuto **(P)**.
- **CE-002**: con el lector elegido, revisar y aprobar lleva menos de 3 minutos de media en 10 productos reales **(P)**.
- **CE-003**: ningún producto puede llegar a aprobado sin los datos de RF-015, por ningún camino de la app.
- **CE-004**: con los 20 textos correctos de la prueba de lectura se proponen todos los alérgenos y trazas confirmados y
  ninguno de más.
- **CE-005**: en modo avión funciona todo menos la comprobación en Open Food Facts.
- **CE-006**: una copia recuperada en una app vacía da los mismos productos, versiones, fotos y sinónimos.
- **CE-007**: en una sesión completa solo hay conexiones a Open Food Facts, con el código de barras, las métricas de ML Kit a
  Google y las del servidor de Digestapi **(003)**.

## Cambio en la constitución

El principio V dice: «Un ingrediente no reconocido queda sin identificador; NO se enlaza por parecido». El usuario aprobó
el 2026-12-31 esta aclaración, versión 2.0.1:

> Un ingrediente no reconocido queda sin identificador; la app y la API NO lo enlazan por parecido. Solo una persona puede
> guardarlo como sinónimo de otro, viendo antes los alérgenos que hereda. Un sinónimo NUNCA cambia por sí solo los alérgenos
> confirmados de un producto.

## Fuera de esta especificación

- La API, el envío y las claves, que van en la `003`, y la copia semanal en la nube.
- Pasar los sinónimos y los ingredientes nuevos al servidor, y buscar allí por sinónimo: va en la `003`.
- Importar el fichero de la AESAN.
- Elegir el lector, que depende de la prueba `001`.
- El icono de la app, que se aprobará aparte.
- Productos sin código de barras o con código interno de tienda.

## Supuestos y dependencias

- El usuario es la única persona que usa la app. Android 14 o posterior; móvil de referencia, realme GT 6.
- La tabla de ingredientes es la del catálogo de Digestario (6.901 ingredientes), con licencia ODbL. La app cita a Open Food
  Facts como fuente. El fichero no se sube a este repositorio sin decidirlo antes.
- «Tener los ingredientes» en Open Food Facts significa lo mismo que en Digestario. Se comprueba en su código al planificar
  **(P)**.
- CE-002 y el uso real dependen de elegir un lector. Hasta entonces se puede programar y probar todo lo demás con textos
  preparados o escritos a mano.
- Probar en el móvil necesita que el usuario pueda instalar la app en él, por cable o de otra forma.
