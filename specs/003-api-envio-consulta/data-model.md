# Modelo de datos: envío y consulta de la API

Fechas en UTC. Códigos como en la `002`: 13 cifras, u 8 si es EAN-8; un UPC se guarda con un cero delante.

## Servidor (D1)

### Product

| Campo | Regla |
|---|---|
| `barcode` | Clave |
| `withdrawnAt`, `withdrawnReason` | Los dos vacíos o los dos con valor. El motivo solo lo ve la app |

**Estado**, calculado: retirado, si tiene fecha; por revisar, si su última versión tiene dudas sin resolver; aprobado, en los demás
casos.

### Version, VersionItem, VersionAllergen y VersionPhoto

Como en [la `002`](../002-captura-movil/data-model.md#version), con las mismas reglas, y no se modifican. Cambios:

| Campo | Regla |
|---|---|
| `Version.fingerprint` | Huella del contenido, para reconocer una versión repetida |
| `VersionItem.key`, `VersionItem.nameKey` | Forma con la que se compara, con porcentaje y sin él |
| `VersionPhoto.sha256` | Nombre del objeto en R2. Máximo, 15 MB |

El número es el siguiente al último. La clave `barcode` + `number` impide que dos envíos ocupen el mismo.

### Ingredient

| Campo | Regla |
|---|---|
| `id` | Clave. El del catálogo, o `digestapi:` y un número para los nuevos. Nunca se reutiliza |
| `kind` | `CATALOG` o `NEW` |
| `name` | Nombre principal; en los nuevos, el de la etiqueta |
| `allergens` | Lista. En los nuevos, siempre vacía y «sin comprobar» |
| `key` | Solo en los nuevos, única: la forma con la que se compara |
| `visible` | Falso si es nuevo y lo ha absorbido un sinónimo o ya no lo lleva la última versión de ningún producto activo |

**CatalogName**: `key`, `name`, `ingredientId` y si es el principal. Un nombre puede ser de varios ingredientes; en un producto
vale el que lo tiene como principal, como en la app.

### Synonym

`key` (clave), `originalName`, `ingredientId` (siempre del catálogo) y `createdAt`. No puede coincidir con un nombre del catálogo ni
existir ya con otro ingrediente. Al guardarlo, el ingrediente nuevo con esa `key` deja de verse y su identificador lleva al de
destino. Al deshacerlo, vuelve con el mismo.

### Doubt

`barcode`, `number`, `allergen`, `synonymKey` y, si está resuelta, `reviewer` y `checkedAt`. Solo cuentan las de la última versión. Se
borran con su sinónimo. Cargar otra versión del catálogo no las recalcula: si cambian los alérgenos de un ingrediente con sinónimos, hay que
resolverlo antes de esa carga.

### TableState

Una fila con la versión del catálogo y un contador, que sube con cada cambio visible en la tabla.

### AppliedChange

`changeId` (clave), resultado y fecha. Se guarda en el mismo lote que el cambio.

### ApiKey

`hash` (clave), `type` (`CAPTURE` o `READ`), `label`, `createdAt` y `revokedAt`.

### Fuera de D1

- **R2**, privado: `photos/{sha256}` y `tables/catalog-{versión}.json`.
- **Contador**, uno por huella de IP: operación, número de peticiones y fin de la ventana. Se borra solo.

## App (Room, versión 5)

### OutgoingChange

| Campo | Regla |
|---|---|
| `changeId` | Clave, al azar |
| `position` | Orden en que se hizo |
| `type` | Versión, retirada, recuperación, sinónimo, sinónimo deshecho o revisión de duda |
| `subject` | Código o nombre al que se refiere |
| `state` | Pendiente, rechazado o en conflicto |
| `error` | Motivo del último fallo, sin datos de la clave |

Se crea en la misma operación que el cambio y se borra cuando el servidor confirma. Un producto sin filas está «enviado». Un
cambio rechazado o en conflicto detiene los siguientes del mismo producto o sinónimo, no los demás.

La migración de la 4 a la 5 apunta todo lo ya aprobado, en su orden. Recuperar una copia manual apunta lo que añade.

### Otros cambios

- **Draft.baseStatus**: sin comprobar en la base, no está o ya está.
- **RemoteDoubt**: productos por revisar que no están en el móvil. No se guardan: se piden al servidor cuando hay conexión. Al abrir uno, se trae
  entero al móvil, con sus fotos.
- **Settings**: `wifiOnly`, falso de serie. La clave va cifrada en un fichero aparte, fuera de la base y de la copia manual.
- **Tabla de ingredientes**: la última descargada, en un fichero; si no hay, la que va dentro de la app. Los nuevos sin clasificar no
  cuentan como reconocidos.

### Conflicto

El servidor tiene una versión que el móvil no conoce, o el producto está retirado allí.

| Elección | Resultado |
|---|---|
| Enviar como versión nueva | La app trae las versiones del servidor y pone la suya detrás, con el motivo elegido. Si estaba retirado, antes se recupera |
| No enviarla | La app se queda con las del servidor y borra la suya, tras confirmarlo |

Es el único caso en que una versión aprobada cambia de número o se borra, y solo si nunca llegó a enviarse.
