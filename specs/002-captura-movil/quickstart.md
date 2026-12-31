# Guía de comprobación: captura en el móvil

Todo con productos inventados. Los comandos se ejecutan desde `capture-app/`.

## Preparar

1. Exportar la tabla de ingredientes con el script de `scripts/`, desde el catálogo de Digestario, que solo se lee.
2. Tener abierto el emulador de Android.

## Pruebas automáticas

| Comando | Comprueba |
|---|---|
| `./gradlew :domain:test` | Reglas |
| `./gradlew :app:testDebugUnitTest` | Red, copia y permisos |
| `./gradlew :app:connectedDebugAndroidTest` | Base de datos, fotos y pantallas |
| `./gradlew lint` | Avisos, que cuentan como errores |

## Recorridos a mano

1. **Capturar y aprobar** (historias 1 y 2): en modo avión, crear un borrador, escribir el texto, corregir la lista, confirmar los
   alérgenos y aprobar. Cerrar la app a mitad y seguir donde estaba.
2. **Alérgenos**: desmarcar uno detectado y ver el aviso; comprobar que no se sigue sin elegir nada.
3. **Repetidos** (historia 3): escanear el mismo código y crear una versión con cada motivo.
4. **Sinónimos** (historia 4): guardar uno que afecte a un borrador y a un aprobado, y deshacerlo.
5. **Copia** (historia 5): guardar, borrar los datos de la app, recuperar y comparar (CE-006). Repetir con un archivo dañado.
6. **Red** (CE-007): revisar las conexiones de una sesión completa. Solo deben salir Open Food Facts, con el código, y las
   métricas de ML Kit.
7. **Aspecto**: comparar con [`diseno.png`](diseno.png) en claro y oscuro, y con la letra al 200 %.

## En el móvil, cuando se pueda instalar

Escanear envases reales, ajustar el aviso de foto borrosa y medir CE-001 y CE-002.
