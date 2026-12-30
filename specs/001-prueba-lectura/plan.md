# Plan: prueba de lectura

**Fecha**: 2026-12-30 | **Especificación**: [spec.md](spec.md) | **Estado**: aprobado por el usuario el 2026-12-30

## Resumen

Una app Android mínima recorta, lee y mide el tiempo; un módulo aparte, sin dependencias de Android, hace el recuento y se
prueba en el ordenador. Los tres lectores funcionan sin conexión, en una app sin permiso de Internet.

## Contexto técnico

- **Lenguaje**: Kotlin, con Jetpack Compose para las pantallas
- **Lectores**: PaddleOCR PP-OCRv5 con OpenCV 5.1.0, Tesseract4Android 4.9.0 y ML Kit 16.0.1 ([research.md](research.md))
- **Almacenamiento**: ficheros locales ([data-model.md](data-model.md))
- **Pruebas**: JUnit para el recuento y la lógica; pruebas en el móvil para los lectores
- **Destino**: un único móvil, realme GT 6 (arm64). Instalación por cable, sin publicar
- **Límites**: sin red; ninguna foto, recorte ni lectura en el repositorio

## Comprobación de la constitución

| Principio | Cumple | Cómo |
|---|---|---|
| I. Especificación | Sí | Aprobada el 2026-12-30 |
| II. TDD | Sí | Cada criterio del recuento se escribe antes como prueba. El recuento va separado de la interfaz |
| III. Sin secretos | Sí | No hay claves |
| IV. Fuentes con permiso | Sí | Licencias comprobadas; `datos/` sigue fuera del repositorio |
| V. Lo desconocido | Sí | Una lectura fallida es «sin lectura», no una etiqueta sin alérgenos |
| VI. Trazabilidad | Sí | Se guardan el texto literal, la versión y los ajustes |
| VII. Privacidad | Sí | Sin permiso de Internet |
| VIII. Contrato de la API | No aplica | No hay API |

Revisada después del diseño: sin incumplimientos.

## Estructura

```text
prueba-lectura/            # carpeta aparte; se puede borrar al terminar
├── scoring/               # recuento: Kotlin puro, con sus pruebas
└── app/                   # recortar, leer, ver el informe y corregir
    └── readers/           # un adaptador por lector, con la misma interfaz
```

Los modelos se descargan con un script que comprueba su huella. No se suben al repositorio.

## Orden de trabajo

1. **Viabilidad**: comprobar que OpenCV ejecuta los dos modelos y que ML Kit funciona sin permiso de Internet. Si algo falla,
   parar y consultar antes de seguir.
2. **Recuento**: pruebas a partir de los 11 criterios de la historia 2, y después el código.
3. **Referencia**: generar los ingredientes separados y las palabras de alérgenos, y que el usuario los apruebe.
4. **Lectores**: los tres adaptadores, comprobados con imágenes de texto inventado.
5. **Recortes, lectura e informe** en el móvil.
6. **Corrección con cronómetro**, solo si algún lector pasa el recuento.

## Qué hay que instalar (requiere permiso del usuario)

| Dónde | Qué |
|---|---|
| Ordenador | Bibliotecas del proyecto (Maven, Google y JitPack), modelos de PaddleOCR y Tesseract, y PaddleOCR oficial para Python en un entorno aislado |
| Móvil | La app de prueba, por cable, con la depuración USB activada por el usuario |

Todo es gratuito y no necesita cuentas.

## Riesgos

- **OpenCV con los modelos de PaddleOCR**: sin probar. Alternativa: ncnn.
- **Adaptación de PaddleOCR**: un error nuestro parecería un fallo del lector. Se compara con la versión oficial (I5).
- **Una sola lectura con las 20 etiquetas**: no se cambian ajustes después de ver los resultados.
