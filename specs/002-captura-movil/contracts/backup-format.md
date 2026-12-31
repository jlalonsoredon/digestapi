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
- Los borradores no entran.

**Guardar:** se escribe entero y se vuelve a leer para comprobarlo. Solo entonces cuenta como copia terminada.

**Recuperar:** primero se comprueba todo y después se escribe, en una sola operación.

| Caso | Resultado |
|---|---|
| No es un ZIP, falta un fichero o no cuadra una huella | Se rechaza entero, sin cambios |
| Versión posterior a la que conoce la app | Se rechaza y se pide actualizar la app |
| Nombre de fichero no previsto, o ruta fuera de `photos/` | Se rechaza entero |
| Dato que incumple `data-model.md` | Se rechaza entero |
| Producto que ya está en el móvil | No se toca y se cuenta |
| Sinónimo que ya existe con otro ingrediente | Se conserva el del móvil y se avisa |
