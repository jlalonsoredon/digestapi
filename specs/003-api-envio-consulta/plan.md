# Plan: envío y consulta de la API

**Fecha**: 2027-01-01 | **Especificación**: [spec.md](spec.md) | **Estado**: aprobado por el usuario el 2027-01-01

## Resumen

Un servidor pequeño en Cloudflare, sin bibliotecas de terceros en lo que se publica, con las reglas separadas de la base de
datos y de la red. La app gana una cola de envíos que trabaja sola y una pantalla de ajustes. Todo se programa y se prueba en el
ordenador; no hace falta cuenta hasta la primera publicación.

## Contexto técnico

- **Servidor**: TypeScript 6.0 en modo estricto sobre Cloudflare Workers, con D1 para los datos y R2 para las fotos
- **Límites por IP**: un contador en Durable Objects, incluido en el plan gratuito ([research.md](research.md), I2)
- **App**: la de la `002`, con WorkManager para enviar en segundo plano y el almacén de claves de Android
- **Pruebas del servidor**: Vitest con el complemento de Cloudflare, que simula D1, R2 y los contadores en el ordenador
- **Pruebas de la app**: como en la `002`, contra un servidor simulado y, al final, contra el servidor local
- **Rendimiento**: 95 de cada 100 consultas en menos de 1 segundo (CE-003)
- **Límites del plan gratuito**: 10 ms de cálculo por petición, 100.000 peticiones y 100.000 filas escritas al día
- **Tamaño**: 6.901 ingredientes con 9.822 nombres, y unos cientos de productos

## Comprobación de la constitución

| Principio | Cumple | Cómo |
|---|---|---|
| I. Especificación | Sí | Aprobada el 2027-01-01 |
| II. TDD | Sí | Cada criterio se escribe antes como prueba. Las migraciones se prueban desde cero y desde la versión anterior |
| III. Sin secretos | Sí | El servidor guarda solo la huella de cada clave. Las claves las crea el usuario en su terminal |
| IV. Fuentes con permiso | Sí | El catálogo se carga desde `datos/`, fuera del repositorio, y se publica con ODbL y mención |
| V. Lo desconocido | Sí | Estados explícitos en cada respuesta; «ninguno asociado» y «sin comprobar» son distintos de «no contiene» |
| VI. Trazabilidad | Sí | Versiones que no se modifican, con alias, fecha, motivo y fotos |
| VII. Privacidad | Sí | El código va en el cuerpo de la petición, no en la dirección; registros desactivados; IP convertida en huella y borrada |
| VIII. Contrato estable | Sí | `/v1/` y una prueba que fija la forma de cada respuesta |

Revisada después del diseño: sin incumplimientos.

## Estructura

```text
api/
├── src/
│   ├── domain/      # reglas sin Cloudflare: códigos, comprobación de versiones, nombres y dudas
│   ├── storage/     # D1 y R2
│   ├── http/        # rutas, claves, límites y respuestas
│   └── index.ts
├── migrations/      # esquema de D1, numerado
├── scripts/         # cargar el catálogo y crear o anular claves
├── test/
└── wrangler.jsonc
shared-tests/        # casos inventados que deben dar lo mismo en la app y en el servidor
capture-app/
├── domain/          # + cola de envíos y conflicto de versiones
└── app/
    ├── sync/        # nuevo: cliente del servidor, envío en segundo plano y clave cifrada
    └── ui/settings/ # nuevo: clave, wifi y estado de los envíos
```

Las reglas de nombres, códigos y alérgenos en duda existen dos veces, en Kotlin y en TypeScript. `shared-tests/` evita que se
separen: los dos lados ejecutan los mismos casos.

## Orden de trabajo

1. **Viabilidad**: servidor vacío que pase una prueba con D1, R2 y el contador simulados; comprobar que compila con las versiones
   elegidas. Si algo falla, parar y consultar.
2. **Base**: reglas compartidas, esquema, claves y límites (historia 6).
3. **Ingredientes**: cargar el catálogo, buscar y descargar (historia 3).
4. **Recibir y consultar** (historias 1 y 2, parte del servidor).
5. **Sinónimos y dudas en el servidor** (historia 5). Aquí el servidor está completo en local.
6. **Diseño de las pantallas nuevas**, que el usuario aprueba antes de programarlas: ajustes, estado de los envíos, producto que ya
   está y conflicto.
7. **App**: clave y cola de envíos (1 y 6), escaneo (4) y sinónimos (5).
8. **Recorrido completo** en el emulador contra el servidor local, con cortes de conexión.
9. **Publicación de prueba**, cuando el usuario tenga la cuenta. Necesita permiso aparte.

## Qué hay que instalar (requiere permiso del usuario)

| Dónde | Qué |
|---|---|
| `api/`, solo para desarrollar | `wrangler`, `vitest`, `@cloudflare/vitest-plugin`, `@cloudflare/workers-types`, `typescript`, `eslint` y `typescript-eslint` |
| `capture-app/` | `androidx.work` (WorkManager), de Google |

Todo es gratuito y no necesita cuenta. Se desactivan las estadísticas de uso de Wrangler. Node 26 ya está instalado.

## Lo que hará el usuario más adelante

- Para la publicación de prueba: crear la cuenta de Cloudflare y contratar R2. Se cobra lo que pase de 10 GB al mes.
- Crear las claves con el script, en su terminal, y pegar la de escritura en la app.
- Antes de abrirla a Digestario: comprar el dominio y preguntar a Open Food Facts.

## Riesgos

- **10 ms de cálculo**: en el ordenador no se reproduce ese límite. El diseño evita el trabajo pesado, pero se mide en la
  publicación de prueba. Si no bastara, el plan de pago se consulta antes con el usuario.
- **Cupo diario**: si se agota, la API responde con un error, nunca «no encontrado», y la app reintenta.
- **Estadísticas del dominio propio**: Cloudflare puede mostrar direcciones e IP de las visitas. Por eso el código va en el
  cuerpo. Se comprueba al poner el dominio.
- **Borrar lo aprobado por error**: la API no tiene ninguna operación que borre productos o versiones.
