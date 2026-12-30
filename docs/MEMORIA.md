# Memoria del proyecto

Estado y decisiones de Digestapi. Mantener por debajo de 100 líneas.
**Nunca anotar claves ni datos personales.** Reglas: ver `CLAUDE.md`. No repetirlas aquí.

## Estado actual (2026-12-30)

- [x] Base: `CLAUDE.md`, Spec Kit 1.4.7, skills de proceso y repositorio público en GitHub
  (`origin`, `master`).
- [x] Entrevista general (19 preguntas).
- [x] Constitución 1.0.0 ratificada por el usuario el 2026-12-28; enmienda 2.0.0 aprobada el 2026-12-30.
- [x] Revisión de la licencia ODbL del catálogo: ver `docs/licencia-odbl.md`. No queda claro que guardar solo los
  identificadores evite abrir la base.
- [ ] Consulta a Open Food Facts sobre el catálogo: aplazada por el usuario el 2026-12-28. El 2026-12-30 decidió usar
  el catálogo (ver decisiones). Hay que preguntar antes de abrir la API a Digestario.
- [ ] Antes de importar el fichero de la AESAN: confirmar por escrito sus condiciones de reutilización.
- [x] Las 20 etiquetas de la prueba de lectura, con foto y texto correcto confirmados por el usuario (2026-12-30), en
  `datos/prueba-lectura/` (solo en local). Guía y forma de contar aprobadas en `docs/prueba-lectura.md`.
- [ ] Prueba de lectura (`specs/001-prueba-lectura/`): especificación y plan aprobados el 2026-12-30. Hechos el recuento y la
  detección de alérgenos con la tabla de ingredientes; hechos los tres lectores y las pantallas
  de recorte, lectura e informe (probados en el emulador). Falta la lectura real en el móvil. Después,
  comparar los lectores y elegir uno.
- [ ] Especificación de la API y de la app de captura.

## Decisiones

| Fecha | Decisión | Motivo |
|---|---|---|
| 2026-12-27 | App y proyecto aparte de Digestario | Es otra aplicación, con otro fin |
| 2026-12-27 | Base de datos propia, sin aportar a Open Food Facts | Que nadie más pueda editar o meter mal los ingredientes |
| 2026-12-27 | Cloudflare Workers y D1 | Todo en un servicio; D1 es SQLite y migrar sería sencillo |
| 2026-12-27 | Mismo procedimiento que Digestario: SDD con Spec Kit y TDD | Petición del usuario |
| 2026-12-27 | Al principio, solo el usuario añade y aprueba productos; cada uno guarda quién lo revisó y cuándo | Evita cuentas y permisos; un error en un alérgeno puede ser un riesgo |
| 2026-12-28 | De cada producto: código, nombre, texto literal de ingredientes, quién lo revisó y cuándo; marca opcional; alérgenos y trazas aparte, distinguiendo «no indica ninguno» de «sin comprobar». Sin nutrientes, categorías, precio ni tiendas | Lo mínimo que revisar a mano; un dato que falta no debe parecer un «no contiene» |
| 2026-12-28 | Se conserva la foto recortada de ingredientes y alérgenos como prueba privada; la API nunca la entrega a Digestario | Comprobar un dato dudoso o repetir la lectura sin el envase |
| 2026-12-28 | App de captura solo para Android y de uso propio, sin publicarla en Google Play | Solo el usuario añade productos; si se autoriza a más personas, se podría publicar entonces |
| 2026-12-28 | En la prueba de lectura se comparan tres tipos: lector en el móvil sin telemetría, ML Kit e IA en la nube con visión. El lector se elige con los resultados; cualquier pago, con permiso previo | Solo se envían fotos de envases y la app es de uso propio, así que no se aplica la regla de Digestario contra ML Kit |
| 2026-12-28 | Digestapi prepara al capturar la lista de ingredientes con niveles e identificadores, y el usuario la revisa. Lo no reconocido queda sin identificador y marcado, sin impedir la aprobación. El texto literal es la referencia; si la lista se rehace, se revisa otra vez | Que Digestario pueda analizar el producto con datos comprobados |
| 2026-12-28 | Cada captura aprobada crea una versión con su foto, fecha y motivo («ha cambiado la etiqueta» o «corrijo un error»); las anteriores se conservan. La API entrega la última, siempre con su fecha de revisión | Los fabricantes cambian la receta sin cambiar el código, y una corrección no debe confundirse con una receta anterior |
| 2026-12-28 | La consulta de la API exige una clave incluida en Digestario, distinta de la de escritura, que solo tiene la app de captura | Elección del usuario, sabiendo que la clave se puede extraer de la app instalada |
| 2026-12-28 | Consulta de la API: límite por IP; solo por código y de uno en uno, sin listado, búsqueda ni descarga completa; sin registrar quién consulta qué; varias claves válidas a la vez para poder cambiarlas; la clave se añade al compilar Digestario, nunca en un repositorio | La clave sola protege poco; esto dificulta el abuso y la copia de la base |
| 2026-12-28 | Digestario consulta primero Open Food Facts y Digestapi solo si allí faltan los ingredientes, aunque el producto esté aquí. El producto se conserva en Digestapi, no se mezclan ingredientes de las dos fuentes y se indica de dónde salen | Elección del usuario; mantiene la idea inicial |
| 2026-12-28 | Fotos en Cloudflare R2, en un espacio privado; solo se ven desde la app de captura con su clave. La suscripción la contrata el usuario cuando haga falta | No se pierden con el móvil. Consultado el 2026-12-28: 10 GB al mes gratis y después 0,0185 $ por GB al mes |
| 2026-12-28 | Captura en dos pasos: código y foto crean un borrador en el móvil, también sin conexión; después se revisa, se aprueba y se envía. La app avisa si la foto no se lee bien o si Open Food Facts ya tiene los ingredientes. Un borrador sin aprobar se pierde con el móvil | Poder revisar con calma, fuera de la tienda |
| 2026-12-28 | Alérgenos: la app propone y el usuario confirma junto a la foto, en un paso obligatorio; lista cerrada de los 14 de la UE; «contiene» y «trazas» separados; «no indica ninguno» solo lo marca el usuario; aviso si no cuadran con los ingredientes; se puede aprobar «sin comprobar», que nunca se muestra como «no contiene» | Es el dato con más riesgo |
| 2026-12-28 | App en Kotlin nativo y API en TypeScript sobre Workers, en este repositorio y en carpetas separadas. Sustituye a «TypeScript en todo», elegido antes ese mismo día | Petición del usuario |
| 2026-12-28 | Importar entero el fichero de la AESAN y publicarlo como «sin revisar», solo después de confirmar que sus condiciones lo permiten. Es una excepción a que todo lo apruebe antes el usuario | Elección del usuario: cubre muchos productos de golpe, aunque sean etiquetas de 2022 |
| 2026-12-28 | Productos importados: siempre marcados «sin revisar», con fuente y año; alérgenos y trazas «sin comprobar»; lista separada automáticamente, o solo el texto si no se puede separar bien; no se importan los que no tienen ingredientes; lo aprobado por el usuario manda y una importación nunca lo pisa | No presentar como comprobado lo que nadie ha revisado |
| 2026-12-28 | Copias: exportación semanal automática a R2 (se guardan las 8 últimas) y descarga manual al ordenador con las fotos; formato abierto (SQL o JSON); la app avisa si pasa más de un mes sin descargar; se prueba la restauración antes de darla por terminada | D1 gratuito solo permite volver atrás 7 días; la descarga protege si se pierde la cuenta |
| 2026-12-28 | API en un dominio propio, que compra el usuario antes de que Digestario la use; durante el desarrollo, la dirección gratuita de Cloudflare. Versión en la dirección (`/v1/`): dentro de una versión solo se añaden datos; un cambio incompatible crea otra y la anterior sigue funcionando | Poder cambiar de servidor o de contrato sin romper las apps instaladas |
| 2026-12-28 | Prueba de lectura con 20 etiquetas variadas. Un lector aprueba si no omite ni inventa alérgenos en al menos 19, acierta al menos el 95 % de los ingredientes y corregir lleva menos de 2 minutos de media. Si aprueban varios: antes el lector sin telemetría, luego ML Kit y luego la IA en la nube. Si ninguno aprueba, se replantea la captura | Fijar el listón antes de ver los resultados |
| 2026-12-28 | Nombre: Digestapi, para el proyecto, la API y la app. Código con licencia MIT. Datos y fotos, fuera del repositorio y sin licencia hasta comprobar las condiciones de la AESAN y las obligaciones de la ODbL | Si la ODbL obligara a abrir los datos, se consulta al usuario antes de usar el catálogo |
| 2026-12-28 | Preguntar a Open Food Facts antes de usar los identificadores del catálogo. Si no responden o hay que abrir la base, Digestapi entregaría la lista solo con texto y Digestario la enlazaría | No está claro que enlazar por identificador evite la obligación de la ODbL |
| 2026-12-30 | Prueba de lectura con una especificación corta propia, en `specs/001-prueba-lectura/`; su código, en una carpeta aparte, no se reutiliza en la app final | La constitución no permite programar sin especificación aprobada |
| 2026-12-30 | Todos los lectores reciben el mismo recorte de cada foto, marcado una vez por el usuario | Medir solo la lectura, no la búsqueda de la lista entre idiomas y tablas |
| 2026-12-30 | Prueba por fases: primero PaddleOCR, Tesseract y ML Kit en el móvil; solo si ninguno aprueba, la nube, con Claude y Gemini como candidatos. Matiza la comparación de tres tipos del 2026-12-28 | Si aprueba uno del móvil, no hace falta pagar ni enviar fotos |
| 2026-12-30 | Recuento de la prueba: un alérgeno está leído si aparece bien al menos una vez en su sitio; el 95 % de ingredientes, sobre el total, con la «y» como separador igual que la coma; el tiempo solo se mide en los lectores que pasen lo anterior, primero los que no tienen telemetría, y se para en el primero que apruebe | Concretar el listón antes de ver los resultados |
| 2026-12-30 | PaddleOCR se ejecuta con OpenCV, no con ONNX Runtime, y la app de prueba no tiene permiso de Internet | ONNX Runtime trae la telemetría activada de serie, también en Android; así ningún lector puede enviar nada |
| 2026-12-30 | Dos tablas en el mismo servidor, las dos con API para Digestario. INGREDIENTES: el catálogo de Digestario tal como está, ampliado con los ingredientes que falten de los productos escaneados; pública (ODbL). PRODUCTOS: los escaneados que no están completos en Open Food Facts, enlazados a la tabla de ingredientes; no pública. Sustituye a no usar el catálogo hasta tener respuesta y, solo para los ingredientes, a la consulta únicamente por código | Petición del usuario. Los 6.901 ingredientes vienen de Open Food Facts, así que la lista ampliada sigue siendo ODbL; no está claro si el enlace alcanza a los productos |
| 2026-12-30 | Los alérgenos se detectan con la tabla de ingredientes, sin una lista aparte; las frases «contiene…» y «puede contener…» se leen con los nombres de los 14 alérgenos. En la prueba de lectura ya se usa así | Petición del usuario. Comprobado: con los 20 textos correctos salen todos los alérgenos confirmados y ninguno de más |

## Hallazgos por valorar

- `datos/aesan-2022/BasedatosWeb.xlsx` (solo en local): 29.573 productos comercializados en España en 2022, todos con Kantar
  Worldpanel como fuente. Códigos válidos y sin repetir; 9 sin ingredientes y 1.744 listas con paréntesis descuadrados; sin
  alérgenos ni trazas. **Sin comprobar:** condiciones de uso y cuántos faltan en Open Food Facts.
