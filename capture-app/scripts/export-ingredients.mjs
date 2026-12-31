// Exporta del catálogo de Digestario la tabla de ingredientes que lleva la app: nombres en castellano y alérgenos.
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
const version = db.prepare("SELECT value FROM catalog_meta WHERE key = 'version'").get()?.value
if (!version) throw new Error('El catálogo no indica su versión')

const allergens = new Map()
for (const { entry_id: id, component } of db.prepare("SELECT entry_id, component FROM catalog_component WHERE value = 'contains'").all()) {
  if (component in ALLERGENS) allergens.set(id, [...(allergens.get(id) ?? []), ALLERGENS[component]])
}
const names = db.prepare(`
  SELECT n.entry_id AS id, n.is_primary AS main, n.name FROM catalog_name n
  JOIN catalog_entry e ON e.id = n.entry_id
  WHERE n.lang = 'es' AND e.status = 'active'
  ORDER BY n.entry_id, n.is_primary DESC, n.name`).all()

const exported = new Set(names.flatMap(({ id }) => allergens.get(id) ?? []))
const absent = Object.values(ALLERGENS).filter((allergen) => !exported.has(allergen))
if (absent.length) throw new Error(`Sin ingredientes para: ${absent}`)

const lines = names.map(({ id, main, name }) =>
  [id, main, name.replace(/\s+/g, ' ').trim(), (allergens.get(id) ?? []).sort().join(',')].join('\t'))
const folder = fileURLToPath(new URL('../../datos/app-captura/', import.meta.url))
mkdirSync(folder, { recursive: true })
writeFileSync(`${folder}ingredients.tsv`, `#version\t${version}\n${lines.join('\n')}\n`)
console.log(`${lines.length} nombres de ${new Set(names.map(({ id }) => id)).size} ingredientes, versión ${version}`)
