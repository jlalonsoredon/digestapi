# Prueba de lectura: 20 etiquetas

Sirve para elegir el lector de texto. Los criterios para aprobar están en `docs/MEMORIA.md`. Las fotos y los textos se guardan
en `datos/prueba-lectura/`, que no se sube al repositorio.

## Qué etiquetas

Los productos son ejemplos: vale cualquiera que tenga la misma dificultad. Mejor de marcas distintas.

| N.º | Dificultad | Ejemplo | Hecha |
|---|---|---|---|
| 01 | Fácil: caja plana, letra normal | Galletas | [x] |
| 02 | Fácil: caja plana, lista larga | Cereales de desayuno | [ ] |
| 03 | Fácil: pocos ingredientes y ningún alérgeno | Tomate triturado en brik | [ ] |
| 04 | Letra muy pequeña | Chicles o caramelos | [ ] |
| 05 | Letra muy pequeña y lista larga | Barrita de cereales | [ ] |
| 06 | Letra muy pequeña en un sobre | Sopa o salsa en polvo | [ ] |
| 07 | Lata curva | Atún o mejillones en conserva | [x] |
| 08 | Bote de cristal curvo | Salsa pesto | [x] |
| 09 | Botella curva | Salsa de soja | [ ] |
| 10 | Tarrina pequeña y curva | Yogur de sabores | [x] |
| 11 | Plástico con brillos | Embutido en lonchas | [x] |
| 12 | Bolsa metalizada con brillos | Patatas fritas de sabores | [ ] |
| 13 | Bolsa arrugada | Pan de molde | [x] |
| 14 | Envase de congelado, con escarcha o humedad | Croquetas o pizza | [ ] |
| 15 | Varios idiomas seguidos | Chocolate importado | [x] |
| 16 | Varios idiomas y letra pequeña | Producto de una tienda internacional | [x] |
| 17 | Poco contraste: texto claro o fondo de color | Refresco o bebida vegetal | [x] |
| 18 | Subingredientes con muchos paréntesis | Helado o tarta | [x] |
| 19 | Muchos números E | Golosinas o salsa preparada | [x] |
| 20 | Etiqueta pegada, impresa en la tienda | Comida preparada o repostería | [ ] |

Entre todas debe haber:

- al menos 10 de los 14 alérgenos: gluten, crustáceos, huevo, pescado, cacahuete, soja, leche, frutos de cáscara, apio,
  mostaza, sésamo, sulfitos, altramuces y moluscos;
- al menos 6 con trazas («puede contener…»);
- al menos 3 sin ningún alérgeno;
- al menos 5 con los alérgenos destacados en negrita o mayúsculas.

## Cómo hacer las fotos

1. Con el móvil que usarás para capturar y su cámara normal, sin filtros ni modo documento.
2. Desactiva la ubicación en la cámara: algunas fotos se enviarán a un servicio en la nube.
3. Que se vean enteros los ingredientes, los alérgenos y las trazas, y nada personal alrededor.
4. Como las harías en la tienda: si sale borrosa, repítela, pero no prepares luces ni aplanes el envase.
5. Si el texto da la vuelta al envase, haz dos fotos: `07a.jpg` y `07b.jpg`.
6. No las recortes ni las envíes por mensajería, que las comprime. Pásalas por cable.
7. Nómbralas con su número: `01.jpg`, `02.jpg`…

## El texto correcto

Para cada etiqueta, un fichero `01.txt` escrito **mirando el envase, antes de ver lo que lee ningún lector**:

```text
INGREDIENTES: (tal como aparece en la etiqueta, en castellano)
CONTIENE: gluten, leche
TRAZAS: frutos de cáscara
```

Si la etiqueta no indica alérgenos o trazas, se escribe `no indica ninguno`. Conserva el envase hasta terminar la prueba.

## Cómo se cuenta (aprobado el 2026-12-28)

- Un ingrediente está bien si coinciden todas sus letras, tildes, números y porcentajes. No cuentan mayúsculas, espacios ni saltos de
  línea.
- Un subingrediente cuenta como un ingrediente más.
- «Contiene» y «trazas» se comprueban por separado; confundirlos es un fallo de alérgenos.
- Todos los lectores usan las mismas fotos.
