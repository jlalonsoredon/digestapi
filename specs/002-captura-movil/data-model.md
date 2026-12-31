# Modelo de datos: captura en el móvil

Base SQLite versión 4: la 1 solo tenía los borradores, la 2 añade productos, versiones y el alias, la 3, la fecha de la última copia, y la 4, los sinónimos y las revisiones de alérgenos. Las fotos van en ficheros y la base guarda su nombre y su huella. Fechas en UTC.

## Producto

| Campo | Regla |
|---|---|
| `barcode` | Clave. 13 cifras, u 8 si es EAN-8; cifra de control correcta y sin prefijo interno |
| `withdrawnAt`, `withdrawnReason` | Los dos vacíos o los dos con valor |

**Estado**, calculado: retirado, si tiene fecha de retirada; por revisar, si un sinónimo trae un alérgeno sin confirmar;
aprobado, en los demás casos.

Retirar pide un motivo y no toca las versiones ni las fotos. Un producto retirado no admite versiones nuevas hasta recuperarlo. Si
ya tenía un borrador, se conserva: al aprobarlo, con aviso previo, el producto deja de estar retirado.

## Version

No se modifica después de crearla.

| Campo | Regla |
|---|---|
| `barcode`, `number` | Clave. Empieza en 1 y sube de uno en uno. Vale la mayor |
| `name` | Obligatorio |
| `brand` | Opcional |
| `text` | Obligatorio, tal como se confirmó |
| `reason` | Primera captura, ha cambiado la etiqueta o corrijo un error. La primera, solo en el número 1 |
| `reviewer`, `approvedAt` | Obligatorios |
| `tableVersion` | Tabla de ingredientes usada al revisar |
| `containsState`, `tracesState` | `LISTED`, `NONE_STATED` o `UNCHECKED` |

- **VersionItem**: `position`, `level` y `text`. Las palabras son las del texto y en su orden.
- **VersionAllergen**: `place` (contiene o trazas) y uno de los 14 alérgenos. Hay al menos uno si el estado es `LISTED` y
  ninguno en los otros dos.
- **VersionPhoto**: `position` de 1 a 4, `file` y `sha256`. Hay al menos una.

## Draft

Uno por código como máximo.

| Campo | Regla |
|---|---|
| `barcode` | Clave |
| `reason`, `baseVersion` | Motivo y versión de la que parte, si la hay |
| `name`, `brand`, `text` | Pueden estar vacíos |
| `textEdited`, `itemsEdited` | Para avisar antes de perder correcciones |
| `createdAt` | Obligatorio |
| `textConfirmed`, `itemsConfirmed`, `containsConfirmed`, `tracesConfirmed` | Pasos hechos, en orden. El paso actual es el primero sin hacer |
| `containsState`, `tracesState` | Como en la versión, o vacío si no se ha elegido |
| `offStatus` | Sin comprobar, no los tiene o los tiene |

Borrarlo quita también sus fotos. Las versiones aprobadas tienen las suyas y no cambian.

- **DraftPhoto**: `position`, foto entera, rectángulo del recorte, si puede salir borrosa, texto leído y resultado de la lectura.
- **DraftItem** y **DraftAllergen**: como los de la versión.

**Cambios que obligan a repetir pasos:**

| Cambia | Vuelve a quedar sin confirmar |
|---|---|
| Fotos o recortes | Texto, Lista, Contiene y Trazas |
| Texto | Lista, Contiene y Trazas |
| Lista, a mano o por un sinónimo | Lista, Contiene y Trazas |

## Reviewer

Una sola fila con el alias de quien revisa ahora. Cada versión guarda el suyo, así que cambiarlo no afecta a lo aprobado.

## Synonym

`name` (clave, normalizado), `originalName`, `ingredientId` y `createdAt`. No puede coincidir con un nombre que ya esté en la
tabla: si una tabla posterior ya lo trae, vale la tabla. Si su ingrediente deja de estar en la tabla, el nombre queda sin
reconocer. Deshacerlo lo borra, con sus revisiones de alérgenos.

Hereda los alérgenos de su ingrediente. También cuenta dentro de un ingrediente más largo que lo lleve entero, como los demás
nombres. Antes de guardarlo se avisa si con él deja de proponerse algún alérgeno que ese nombre daba hasta entonces.

Un borrador vuelve a la lista si ya la tenía revisada y el sinónimo cambia lo que reconoce o los alérgenos que propone.

## AllergenCheck

Resultado de mirar un producto «por revisar» y confirmar que está bien: versión, alérgeno, sinónimo que lo trajo, alias y fecha.
Con eso deja de salir. Un producto está por revisar si, en su última versión, un sinónimo trae un alérgeno que no está en
«Contiene» y no hay revisión de ese alérgeno y ese sinónimo. Al aprobar con uno sin marcar, ya confirmado dos veces, la revisión
se guarda a la vez que la versión.

## BackupState

Fecha de la última copia terminada. El aviso sale si hay una versión aprobada después de esa copia y hace más de 7 días.
Al recuperar en una app sin productos aprobados, pasa a ser la fecha de esa copia, porque ya lo contiene todo.

**Ingredientes nuevos:** no se guardan aparte; son los nombres de las versiones que no están en la tabla ni en los sinónimos.

## Aprobar

En una sola operación: comprobar RF-015, crear la versión con sus recortes, borrar el borrador y, después, sus fotos enteras. Si
se corta a la mitad, al abrir la app se borran los ficheros que nadie usa y no se pierde nada confirmado.
