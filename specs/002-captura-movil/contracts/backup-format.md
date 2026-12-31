# Contrato: archivo de copia, versión 1

Un ZIP llamado `digestapi-AAAA-MM-DD.zip`, sin cifrar.

```text
manifest.json     # formato, versión, fecha, número de productos y huella de cada fichero
products.json     # productos con todas sus versiones, retirados incluidos
synonyms.json     # sinónimos y revisiones de alérgenos
new-ingredients.json   # nombres sin reconocer y productos donde aparecen; informativo
photos/{sha256}.jpg
```

- `manifest.json` lleva `"format": "digestapi-backup"` y `"version": 1`. Los campos son los de
  [data-model.md](../data-model.md), con fechas en ISO 8601.
- Cada fecha es la hora UTC. `position` es el orden dentro de cada lista, y las fotos de una versión se nombran por su huella.
- `synonyms.json` lleva dos listas, `synonyms` y `allergenChecks`. Cada revisión es de una versión y de un sinónimo que están en la
  misma copia. Las apps anteriores a la historia 4 rechazan una copia que traiga algo en ellas, para no perderlo sin decirlo.
- Los borradores no entran.

**Guardar:** se escribe entero y se vuelve a leer para comprobarlo. Solo entonces cuenta como copia terminada.

**Recuperar:** primero se comprueba todo y después se escribe, en una sola operación.

| Caso | Resultado |
|---|---|
| No es un ZIP, falta un fichero o no cuadra una huella | Se rechaza entero, sin cambios |
| Versión posterior a la que conoce la app | Se rechaza y se pide actualizar la app |
| Nombre de fichero no previsto, o ruta fuera de `photos/` | Se rechaza entero |
| Dato que incumple `data-model.md` | Se rechaza entero |
| Campo desconocido, o foto que ningún producto usa | Se rechaza entero |
| Producto que ya está en el móvil | No se toca y se cuenta |
| Producto que solo está como borrador | Se añade, y el borrador pasa a ser su versión nueva, «ha cambiado la etiqueta» |
| Sinónimo que no está en el móvil | Se añade, con el mismo efecto que al guardarlo a mano |
| Sinónimo que ya existe con otro ingrediente, o nombre que la tabla ya da a otro | Se conserva el del móvil y se avisa |
| Revisión de alérgenos | Se añade si su producto se ha añadido y su sinónimo ha quedado igual. Si no, se vuelve a preguntar |
