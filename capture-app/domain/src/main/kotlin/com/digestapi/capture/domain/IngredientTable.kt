package com.digestapi.capture.domain

data class Ingredient(val id: String, val name: String, val allergens: Set<Allergen>)

/** Alérgeno detectado y palabras de la etiqueta que lo motivan. */
data class AllergenHit(val allergen: Allergen, val words: String)

/** Nombre con alérgenos, como se compara, y su lugar en el texto. */
internal data class AllergenMatch(val key: String, val allergens: Set<Allergen>, val range: IntRange)

/** Tabla de ingredientes con todos sus nombres y los sinónimos guardados. Nunca enlaza por parecido. */
class IngredientTable private constructor(
    val version: String,
    private val byName: Map<String, Ingredient>,
    private val allergensByName: Map<String, Set<Allergen>>,
    private val byId: Map<String, Ingredient>,
    /** Los sinónimos en uso, por su nombre. */
    private val synonyms: Map<String, Synonym> = emptyMap(),
    original: IngredientTable? = null,
) {
    /** La tabla sin ningún sinónimo. */
    private val original: IngredientTable = original ?: this
    private val longest = allergensByName.keys.maxOf { it.split(' ').size }

    fun recognize(text: String): Ingredient? = recognizedKey(text)?.let(byName::getValue)

    private fun recognizedKey(text: String) = searchKey(text).takeIf { it in byName } ?: nameKey(text).takeIf { it in byName }

    /**
     * La misma tabla con estos sinónimos y ningún otro. Un nombre que ya está en ella no cambia, y un sinónimo cuyo ingrediente no
     * está no se usa.
     */
    fun withSynonyms(synonyms: List<Synonym>): IngredientTable {
        val used = synonyms.filter { it.name !in original.byName && it.ingredientId in byId }.associateBy { it.name }
        val inherited = used.mapValues { (name, synonym) -> byId.getValue(synonym.ingredientId).allergens + original.allergensByName[name].orEmpty() }
        return IngredientTable(
            version, original.byName + used.mapValues { byId.getValue(it.value.ingredientId) }, original.allergensByName + inherited, byId, used, original,
        )
    }

    fun ingredient(id: String): Ingredient? = byId[id]

    val size get() = byId.size

    /** Alérgenos que traen los sinónimos a un ingrediente de la lista, sea su nombre entero o parte de él. */
    fun synonymAllergens(text: String): List<AllergenDoubt> =
        (listOfNotNull(recognizedKey(text)) + matchesIn(text).map { it.key }).distinct().mapNotNull { synonyms[it] }.flatMap { synonym ->
            byId.getValue(synonym.ingredientId).allergens.sorted().map { AllergenDoubt(it, synonym) }
        }

    /** Alérgenos que hoy se detectan en [name] y dejarían de detectarse si fuera otro nombre de [ingredient]. */
    fun lostWith(name: String, ingredient: Ingredient): Set<Allergen> = original.allergensIn(name).map { it.allergen }.toSet() - ingredient.allergens

    /** Ingredientes de la tabla con algún nombre que tenga palabras que empiecen por lo escrito. El más ajustado, primero. */
    fun search(written: String): List<Ingredient> {
        val wanted = wordsOf(written).map { it.key }
        val key = wanted.joinToString(" ")
        if (key.length < MIN_SEARCH) return emptyList()
        return original.byName.entries.filter { (name, _) ->
            val words = name.split(' ')
            wanted.all { start -> words.any { it.startsWith(start) } }
        }.sortedWith(compareBy({ it.key != key }, { !it.key.startsWith(key) }, { it.key.length }, { it.key })).map { it.value }.distinctBy { it.id }
    }

    fun unrecognized(items: List<ListItem>): List<ListItem> = items.filter { recognize(it.text) == null }

    fun allergensIn(text: String): List<AllergenHit> = matchesIn(text).flatMap { match ->
        match.allergens.sorted().map { AllergenHit(it, text.substring(match.range)) }
    }.distinct()

    /** En cada posición vale el nombre más largo, sin pasar por encima de un signo. */
    internal fun matchesIn(text: String): List<AllergenMatch> {
        val words = wordsOf(text)
        val matches = mutableListOf<AllergenMatch>()
        var start = 0
        while (start < words.size) {
            var limit = 1
            while (limit < longest && start + limit < words.size && !signBetween(text, words[start + limit - 1], words[start + limit])) limit++
            val size = (limit downTo 1).firstOrNull { keyOf(words, start, it) in allergensByName }
            if (size != null) {
                val key = keyOf(words, start, size)
                val allergens = allergensByName.getValue(key)
                if (allergens.isNotEmpty()) matches += AllergenMatch(key, allergens, words[start].range.first..words[start + size - 1].range.last)
            }
            start += size ?: 1
        }
        return matches
    }

    private fun keyOf(words: List<Word>, start: Int, size: Int) = words.subList(start, start + size).joinToString(" ") { it.key }

    private fun signBetween(text: String, left: Word, right: Word) =
        text.substring(left.range.last + 1, right.range.first).any { it in SIGNS }

    companion object {
        private const val SIGNS = ",;:.()[]"
        private const val MIN_SEARCH = 2

        /** Primera línea, `#version`; después: identificador, 1 si es el nombre principal, nombre y alérgenos. */
        fun parse(tsv: String): IngredientTable {
            val lines = tsv.lineSequence().filter { it.isNotBlank() }.map { it.split('\t') }.toList()
            val header = lines.firstOrNull()
            require(header != null && header.size == 2 && header[0] == "#version" && header[1].isNotBlank()) { "Falta la versión de la tabla" }
            val rows = lines.drop(1).map { fields ->
                require(fields.size == 4 && fields[0].isNotBlank() && fields[1] in setOf("0", "1") && searchKey(fields[2]).isNotEmpty()) {
                    "Línea no válida: $fields"
                }
                val allergens = fields[3].split(',').filter { it.isNotBlank() }.map { Allergen.valueOf(it.trim()) }.toSet()
                Row(fields[0], fields[1] == "1", fields[2], allergens)
            }
            val primary = rows.filter { it.primary }.associateBy { it.id }
            val byName = mutableMapOf<String, Ingredient>()
            val allergensByName = mutableMapOf<String, Set<Allergen>>()
            // Si dos ingredientes comparten nombre, vale el que lo tiene como principal; los alérgenos se suman.
            rows.sortedByDescending { it.primary }.forEach { row ->
                val key = searchKey(row.name)
                byName.putIfAbsent(key, Ingredient(row.id, (primary[row.id] ?: row).name, row.allergens))
                allergensByName.merge(key, row.allergens) { a, b -> a + b }
            }
            Allergen.entries.forEach { allergen -> allergensByName.merge(searchKey(allergen.label), setOf(allergen)) { a, b -> a + b } }
            allergensByName.merge("frutos secos", setOf(Allergen.NUTS)) { a, b -> a + b }
            val byId = rows.groupBy { it.id }.mapValues { (id, names) ->
                Ingredient(id, (primary[id] ?: names.first()).name, names.flatMap { it.allergens }.toSet())
            }
            return IngredientTable(header[1], byName, allergensByName, byId)
        }

        private class Row(val id: String, val primary: Boolean, val name: String, val allergens: Set<Allergen>)
    }
}

private val PERCENTAGE = Regex("\\(?\\s*(?:(?:m[ií]n|m[aá]x)\\.?\\s*)?\\d+(?:[.,]\\d+)?\\s*%\\s*\\)?", RegexOption.IGNORE_CASE)

/** Nombre de un ingrediente como se compara, sin porcentajes. */
internal fun nameKey(text: String): String = searchKey(text.replace(PERCENTAGE, " "))
