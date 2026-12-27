# Memoria del proyecto

Estado y decisiones de Digestapi. Mantener por debajo de 100 líneas.
**Nunca anotar claves ni datos personales.** Reglas: ver `CLAUDE.md`. No repetirlas aquí.

## Estado actual (2026-12-27)

- [x] Base: `CLAUDE.md`, Spec Kit 1.4.7, constitución 0.1.0 (borrador), skills de proceso y repositorio público en GitHub
  (`origin`, `master`).
- [ ] Entrevista y ratificación de la constitución (1.0.0).
- [ ] Prueba de lectura con unas 20 etiquetas reales.
- [ ] Especificación de la API y de la app de captura.

## Decisiones

| Fecha | Decisión | Motivo |
|---|---|---|
| 2026-12-27 | App y proyecto aparte de Digestario | Es otra aplicación, con otro fin |
| 2026-12-27 | Base de datos propia, sin aportar a Open Food Facts | Que nadie más pueda editar o meter mal los ingredientes |
| 2026-12-27 | Cloudflare Workers y D1 | Todo en un servicio; D1 es SQLite y migrar sería sencillo |
| 2026-12-27 | Mismo procedimiento que Digestario: SDD con Spec Kit y TDD | Petición del usuario |

## Hallazgos por valorar

- `datos/aesan-2022/BasedatosWeb.xlsx` (solo en local): alimentos y bebidas comercializados en España, 2022, unas 29.500
  filas con EAN, nombre, marca, lista de ingredientes y nutrientes. Las primeras filas citan como fuente a Kantar
  Worldpanel. Podría cubrir muchos productos sin fotografiarlos. **Sin comprobar:** condiciones de uso, calidad y cuántos
  faltan en Open Food Facts.
