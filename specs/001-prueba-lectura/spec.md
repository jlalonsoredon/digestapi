# Especificación: prueba de lectura

**Carpeta**: `specs/001-prueba-lectura`

**Creada**: 2026-12-30

**Estado**: aprobada por el usuario el 2026-12-30, con las propuestas marcadas (P). Cambio aprobado el mismo día: los
alérgenos se detectan con la tabla de ingredientes, sin una lista aparte (RF-009 a RF-011)

**Origen**: entrevista del 2026-12-30 (7 preguntas) y criterios aprobados el 2026-12-28 (`docs/MEMORIA.md` y
`docs/prueba-lectura.md`).

Herramienta desechable para elegir qué lector de texto usará la app de captura. No forma parte del producto: su código va
en una carpeta aparte y no se reutiliza en la app final.

**Lectores de esta fase:** PaddleOCR y Tesseract (sin telemetría) y ML Kit, todos en el móvil.

Lo marcado con **(P)** no salió en la entrevista: lo propuso Claude y el usuario lo aprobó con esta
especificación.

## Escenarios de uso y pruebas

### Historia 1 - Leer las 20 etiquetas con los tres lectores (prioridad: P1)

El usuario marca en el móvil, una sola vez por foto, el rectángulo con los ingredientes y las trazas en castellano. Después
lanza la lectura, y los tres lectores procesan los mismos 20 recortes.

**Por qué esta prioridad**: sin lecturas no hay nada que comparar.

**Prueba independiente**: con las 20 fotos en el móvil, marcar los recortes, lanzar la lectura y obtener 60 textos.

**Criterios de aceptación**:

1. **Dada** una foto sin recorte, **cuando** el usuario marca el rectángulo y lo guarda, **entonces** el recorte queda
   asociado a su número y sigue ahí al cerrar y abrir la app.
2. **Dada** una foto de lado, **cuando** el usuario la gira antes de recortar, **entonces** los lectores reciben el recorte
   ya girado **(P)**.
3. **Dados** los 20 recortes, **cuando** se lanza la lectura, **entonces** queda un texto por cada lector y etiqueta, sin
   retocar, junto con la versión del lector.
4. **Dado** el móvil en modo avión, **cuando** se lanza la lectura, **entonces** termina igual en los tres lectores.
5. **Dado** un lector que falla o no devuelve texto en una etiqueta, **cuando** termina la lectura, **entonces** la etiqueta
   figura como «sin lectura», cuenta como fallada y las demás siguen adelante.

---

### Historia 2 - Saber qué lectores leen bien (prioridad: P1)

El usuario obtiene un informe que compara cada lectura con el texto correcto y dice qué lectores cumplen las condiciones de
alérgenos e ingredientes.

**Por qué esta prioridad**: el informe decide la elección, así que el recuento tiene que ser fiable.

**Prueba independiente**: con textos inventados de resultado conocido, comprobar que el informe da los números esperados.

**Criterios de aceptación** (con textos de ejemplo):

1. **Dada** la etiqueta «harina de trigo, sal», **cuando** se lee «HARINA DE TRIGO,sal», **entonces** los dos ingredientes
   están bien.
2. **Dado** «harina de trigo 6,4%», **cuando** se lee «harina de trigo 64%», **entonces** ese ingrediente está mal.
3. **Dado** «azúcar», **cuando** se lee «azucar», **entonces** ese ingrediente está mal.
4. **Dado** «salsa (agua, sal)», **cuando** se lee «salsa agua, sal», **entonces** los tres ingredientes están bien y se
   anotan dos signos mal leídos.
5. **Dado** «agua, sal, azúcar», **cuando** se lee «agua, azúcar», **entonces** hay dos bien y uno mal: el que falta no
   arrastra a los siguientes.
6. **Dado** «agua, sal», **cuando** se lee «agua, sal, limón», **entonces** los dos están bien y «limón» figura como texto
   sobrante.
7. **Dada** una etiqueta con trigo dos veces, **cuando** se lee «trigo» y «trlgo» entre los ingredientes, **entonces** el
   gluten cuenta como leído y el ingrediente mal leído cuenta como fallo.
8. **Dada** una etiqueta con trigo una sola vez, **cuando** se lee «trlgo», **entonces** la etiqueta falla en alérgenos.
9. **Dado** «puede contener soja», **cuando** la soja aparece leída entre los ingredientes y no en esa frase, **entonces** la
   etiqueta falla en alérgenos.
10. **Dada** una etiqueta sin leche, **cuando** se lee «leche», **entonces** la etiqueta falla en alérgenos por inventar uno.
11. **Dado** un lector con 19 etiquetas correctas en alérgenos y 95 % de ingredientes, **cuando** se genera el informe,
    **entonces** pasa. Con 18 etiquetas, o con 94,9 %, no pasa.

---

### Historia 3 - Medir el tiempo de corrección (prioridad: P2)

El usuario corrige en el móvil las lecturas del lector candidato, viendo el recorte al lado, y la app mide cuánto tarda.

**Por qué esta prioridad**: solo hace falta si algún lector pasa la historia 2.

**Prueba independiente**: con un lector que haya pasado, corregir las 20 etiquetas y obtener la media.

**Criterios de aceptación**:

1. **Dado** un lector que no ha pasado la historia 2, **cuando** se abre la corrección, **entonces** no se ofrece.
2. **Dada** una etiqueta del candidato, **cuando** el usuario la abre, corrige y pulsa «Listo», **entonces** se guardan el
   texto corregido y el tiempo entre abrirla y pulsar.
3. **Dada** una corrección a medias, **cuando** el usuario sale de la app, **entonces** el tiempo se detiene hasta que vuelve
   **(P)**.
4. **Dadas** las 20 correcciones, **cuando** la media es menor de 120 segundos, **entonces** el lector aprueba y la prueba
   termina. Si es de 120 segundos o más, se pasa al siguiente candidato.
5. **Dado** que ningún lector aprueba, **cuando** termina la fase, **entonces** el informe lo dice y se pasa a decidir con el
   usuario la fase de la nube, sin enviar nada.

### Casos límite

- **Pizza barbacoa (`05`):** el texto rodea el envase y el recorte es casi toda la foto. Se cuenta como las demás.
- **Varios idiomas o texto ajeno dentro del recorte:** lo que sobre cuenta como texto sobrante. Un alérgeno leído ahí en
  otro idioma no cuenta como inventado **(P)**.
- **Etiqueta sin frase de trazas:** si el lector lee una que no existe, falla en alérgenos.
- **Error encontrado en un texto correcto después de leer:** se para, el usuario decide mirando la foto o el envase, se
  anota el cambio y se recalculan todos los lectores.

## Requisitos

### Lectura

- **RF-001**: el usuario marca un único recorte por foto. Los tres lectores reciben exactamente ese recorte.
- **RF-002**: los lectores se usan con sus ajustes normales para texto en castellano o en alfabeto latino, fijados antes de
  la primera lectura. No se afinan con estas 20 etiquetas **(P)**.
- **RF-003**: se guarda el texto tal como lo devuelve cada lector, sin correcciones automáticas.
- **RF-004**: las fotos, los recortes y los textos no salen del móvil y del ordenador del usuario, y no se suben al
  repositorio.
- **RF-005**: antes de instalar cada lector se comprueban en fuentes oficiales su licencia y qué datos envía. Si PaddleOCR o
  Tesseract no tienen licencia válida o envían datos, quedan fuera y se avisa al usuario. De ML Kit se anota qué envía.

### Recuento

- **RF-006**: un ingrediente está bien si coinciden todas sus letras, tildes, números y porcentajes, y aparece en su sitio de
  la lista. No cuentan mayúsculas, espacios ni saltos de línea. Cada subingrediente cuenta como uno más. La palabra «y» separa
  ingredientes igual que una coma.
- **RF-007**: los signos de puntuación no hacen fallar un ingrediente y se cuentan aparte. La coma decimal sí forma parte del
  número.
- **RF-008**: el porcentaje de ingredientes se calcula sobre el total de las 20 etiquetas, sin redondear. El informe da
  también el de cada etiqueta.
- **RF-009**: los alérgenos que lleva cada etiqueta, en ingredientes y en trazas, son los que el usuario confirmó en su texto
  correcto. En las lecturas se detectan con la tabla de ingredientes de Digestario y sus alérgenos, más los nombres de los 14
  alérgenos y «frutos secos», que cubren las frases «contiene…» y «puede contener…». No hay otra lista de alérgenos.
- **RF-010**: un alérgeno está leído si en su sitio aparece completo al menos un nombre que lo lleve. Entre varios nombres
  posibles vale el más largo: «leche de coco» no es «leche». Solo para esto no cuentan las tildes.
- **RF-011**: una etiqueta falla en alérgenos si se omite, se inventa o se cambia de sitio al menos uno. Un nombre que ya está en el texto
  correcto no cuenta como inventado.
- **RF-012**: un lector pasa el recuento con al menos 19 etiquetas correctas en alérgenos y al menos el 95 % de los
  ingredientes bien.
- **RF-013**: el informe muestra, por lector y etiqueta, los alérgenos fallados, los ingredientes mal leídos, los signos y el
  texto sobrante.
- **RF-014**: los textos correctos no se cambian después de la primera lectura, salvo por el caso límite previsto.

### Corrección y elección

- **RF-015**: solo se corrigen lecturas de lectores que hayan pasado el recuento, en este orden: primero los que no tienen
  telemetría y después ML Kit. Entre PaddleOCR y Tesseract va antes el de mayor porcentaje de ingredientes **(P)**.
- **RF-016**: la corrección muestra a la vez el recorte y el texto leído.
- **RF-017**: el primer lector con una media menor de 2 minutos es el elegido y no se miden más.

### Datos principales

- **Etiqueta**: número, foto, recorte y texto correcto (ingredientes, contiene y trazas).
- **Lectura**: etiqueta, lector con su versión y texto devuelto.
- **Tabla de ingredientes**: nombre en castellano y alérgenos que contiene.
- **Corrección**: lectura, texto corregido y segundos.
- **Informe**: resultado por lector y por etiqueta.

## Criterios de éxito

- **CE-001**: hay 60 resultados, uno por cada lector y etiqueta, contando los «sin lectura». Serán menos solo si un lector
  queda fuera por RF-005.
- **CE-002**: repetir el recuento con las mismas lecturas da el mismo informe.
- **CE-003**: el usuario puede comprobar cualquier fallo del informe comparando el texto correcto con el leído, sin más
  explicación.
- **CE-004**: al terminar hay un lector elegido o la conclusión de que ninguno del móvil aprueba.
- **CE-005**: ninguna foto se ha enviado a un servicio externo.

## Fuera de esta especificación

- La lectura en la nube. Si hace falta, Claude y Gemini son los candidatos, y antes se consultan el coste, las condiciones y
  el permiso del usuario.
- Separar la lista en niveles, enlazar ingredientes, ampliar la tabla, leer códigos de barras y enviar nada a la API.
- Encontrar automáticamente la lista dentro de la foto.

## Supuestos

- Móvil de la prueba: realme GT 6 (RMX3851), versión de sistema 16.0.5. Se supone que corresponde a Android 16; se comprueba
  antes de empezar.
- Las fotos actuales llegaron reducidas por el chat. Si el usuario conserva en el móvil los originales de esas mismas tomas,
  se usan ellos para los tres lectores; si falta alguno, se usa la foto actual para los tres **(P)**.
- El usuario es la única persona que usa la herramienta.
- Instalar programas en el ordenador o en el móvil requiere su permiso.
