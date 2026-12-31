# Plan: captura en el móvil

**Fecha**: 2026-12-31 | **Especificación**: [spec.md](spec.md) | **Estado**: aprobado por el usuario el 2026-12-31

## Resumen

Una app Android con las reglas en un módulo aparte, sin Android, que se prueba en el ordenador. Los datos van en una base
SQLite dentro del móvil y las fotos en ficheros privados. El lector de etiquetas es una pieza intercambiable: hasta elegirlo,
el texto se escribe a mano.

## Contexto técnico

- **Lenguaje**: Kotlin 2.5.0, con Jetpack Compose para las pantallas
- **Cámara**: CameraX 1.7.0. **Códigos de barras**: ML Kit, con el modelo incluido en la app
  ([research.md](research.md), I1)
- **Almacenamiento**: Room 3.0.3 sobre SQLite, con migraciones versionadas ([data-model.md](data-model.md))
- **Red**: Open Food Facts, con lo que trae Android, y las métricas de ML Kit ([contrato](contracts/open-food-facts.md))
- **Copia**: un archivo ZIP con JSON y fotos ([contrato](contracts/backup-format.md))
- **Pruebas**: JUnit en el ordenador para las reglas; en el emulador, para la base de datos y las pantallas
- **Destino**: Android 14 o posterior; móvil de referencia, realme GT 6
- **Límites**: todo sin conexión menos la consulta a Open Food Facts; ni datos ni fotos reales en el repositorio

## Comprobación de la constitución

| Principio | Cumple | Cómo |
|---|---|---|
| I. Especificación | Sí | Aprobada el 2026-12-31 |
| II. TDD | Sí | Cada criterio se escribe antes como prueba. Reglas separadas de pantallas, almacenamiento y red |
| III. Sin secretos | Sí | No hay claves en esta fase |
| IV. Fuentes con permiso | Sí | Tabla de ingredientes ODbL, citando a Open Food Facts; el fichero no se sube |
| V. Lo desconocido | Sí | Nada sale como «no contiene» sin que lo marque el usuario. Sinónimos según la aclaración 2.0.1 |
| VI. Trazabilidad | Sí | Versiones que no se modifican, con alias, fecha, motivo y recortes |
| VII. Privacidad | Sí | Sin copia en la nube. Las métricas de ML Kit no llevan fotos, textos ni códigos; el usuario las acepta. Una prueba vigila los permisos |
| VIII. Contrato de la API | No aplica | No hay API en esta fase |

Revisada después del diseño: sin incumplimientos.

## Estructura

```text
capture-app/
├── domain/        # reglas en Kotlin puro: códigos, lista, alérgenos, versiones, sinónimos y copia
└── app/
    ├── camera/    # escanear, hacer la foto y medir si sale borrosa
    ├── reading/   # el lector, detrás de una interfaz
    ├── storage/   # base de datos, fotos y archivo de copia
    ├── network/   # Open Food Facts
    └── ui/        # pantallas y estilo
```

No se reutiliza el código de `prueba-lectura/`, como se decidió el 2026-12-30: las reglas que coinciden, como separar
ingredientes o buscar el nombre más largo, se escriben de nuevo con sus pruebas.

## Orden de trabajo

1. **Viabilidad**: proyecto vacío que compile con Room y CameraX, y ML Kit leyendo códigos inventados sin conexión. Si algo falla, parar y
   consultar.
2. **Reglas**: códigos, lista con niveles, alérgenos y condiciones para aprobar.
3. **Almacenamiento**: borradores, versiones y fotos.
4. **Capturar** (historia 1), con el texto a mano.
5. **Revisar y aprobar** (historia 2). Aquí la app ya sirve para probarla en el emulador.
6. **Open Food Facts y versiones nuevas** (historia 3).
7. **Copiar y recuperar** (historia 5). Va antes de usarla con productos reales.
8. **Sinónimos** (historia 4).
9. **Borrar y retirar** (historia 6).
10. **Lector elegido**, cuando termine la prueba `001`, y medida de los tiempos en el móvil.

## Qué hay que instalar (requiere permiso del usuario)

| Dónde | Qué |
|---|---|
| Ordenador | Bibliotecas del proyecto desde Maven Central y Google: CameraX, ML Kit, Room con su generador (KSP), Kotlin Serialization y las de prueba |
| Repositorio | La letra Plus Jakarta Sans, con su licencia abierta (OFL) |
| Móvil | Nada por ahora. La app se instalará más adelante, con otro permiso |

Todo es gratuito y no necesita cuentas. Se usa el emulador que ya está en el ordenador.

## Riesgos

- **Cámara**: el emulador no demuestra que lea bien códigos ni fotos reales. Falta probarla en el móvil.
- **Aviso de foto borrosa**: el límite se fija con imágenes inventadas y habrá que ajustarlo con fotos reales. Solo avisa.
- **Sin cable**: si el móvil no se puede conectar, la app también se puede instalar abriendo en él su archivo APK. Se decide
  cuando toque.
