# Digestapi

Base de datos propia de productos con sus ingredientes, para los que no los tienen en
[Open Food Facts](https://world.openfoodfacts.org/). Tendrá una app de captura, que leerá el código de barras y la
etiqueta, y una API que consultará Digestario, un diario de alimentos y molestias digestivas.

## Estado

En definición: todavía no hay especificaciones ni código. La app de captura será para Android, en Kotlin, y la API, en
TypeScript sobre Cloudflare Workers. El punto de partida está en [`INICIO.md`](INICIO.md).

## Desarrollo

El proyecto sigue Spec-Driven Development con [Spec Kit](https://github.com/github/spec-kit) y TDD: las pruebas se
escriben antes que el código y no se modifican para hacerlas pasar.

Flujo por función: especificar → planificar → tareas → implementar.

- Principios: [`.specify/memory/constitution.md`](.specify/memory/constitution.md)
- Guía para el asistente de desarrollo: [`CLAUDE.md`](CLAUDE.md)
- Estado y decisiones: [`docs/MEMORIA.md`](docs/MEMORIA.md)

## Licencia

Código: [MIT](LICENSE). Los datos de productos y las fotos no se incluyen en este repositorio ni están cubiertos por esa
licencia.
