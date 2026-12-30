// Exporta los nombres en castellano del catálogo de Digestario y los alérgenos que contienen.
// Uso: node scripts/export-ingredients.mjs RUTA/ingredient-catalog.db
// Los datos son ODbL (Open Food Facts) y se quedan en datos/, fuera del repositorio.
import { mkdirSync, writeFileSync } from 'node:fs'
import { DatabaseSync } from 'node:sqlite'
import { fileURLToPath } from 'node:url'

const ALLERGENS = {
  gluten: 'GLUTEN', crustaceans: 'CRUSTACEANS', eggs: 'EGG', fish: 'FISH', peanuts: 'PEANUT', soybeans: 'SOY', milk: 'MILK',
  nuts: 'NUTS', celery: 'CELERY', mustard: 'MUSTARD', sesame: 'SESAME', sulphites: 'SULPHITES', lupin: 'LUPIN',
  molluscs: 'MOLLUSCS',
}
if (!process.argv[2]) throw new Error('Falta la ruta del catálogo')
const db = new DatabaseSync(process.argv[2], { readOnly: true })
const rows = db.prepare(`
  SELECT n.name, c.component FROM catalog_name n
  LEFT JOIN catalog_component c ON c.entry_id = n.entry_id AND c.value = 'contains'
  WHERE n.lang = 'es'`).all()
const table = new Map()
for (const { name, component } of rows) {
  const key = name.replace(/\s+/g, ' ').trim()
  if (!table.has(key)) table.set(key, new Set())
  if (component in ALLERGENS) table.get(key).add(ALLERGENS[component])
}
const seen = new Set([...table.values()].flatMap((set) => [...set]))
const absent = Object.values(ALLERGENS).filter((allergen) => !seen.has(allergen))
if (absent.length) throw new Error(`Sin ingredientes para: ${absent}`)
const folder = fileURLToPath(new URL('../../datos/prueba-lectura/referencia/', import.meta.url))
mkdirSync(folder, { recursive: true })
const lines = [...table].sort(([a], [b]) => (a < b ? -1 : 1)).map(([name, set]) => `${name}\t${[...set].sort().join(',')}\n`)
writeFileSync(`${folder}ingredientes.tsv`, lines.join(''))
console.log(`${table.size} nombres exportados`)
