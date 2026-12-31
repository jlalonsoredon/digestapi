package com.digestapi.capture.domain

data class Ingredient(val id: String, val name: String, val allergens: Set<Allergen>)

/** Alérgeno detectado y palabras de la etiqueta que lo motivan. */
data class AllergenHit(val allergen: Allergen, val words: String)

/** Nombre con alérgenos y su lugar en el texto. */
internal data class AllergenMatch(val allergens: Set<Allergen>, val range: IntRange)

/** Tabla de ingredientes con todos sus nombres. Nunca enlaza por parecido. */
class IngredientTable private constructor(
    val version: String,
    private val byName: Map<String, Ingredient>,
    private val allergensByName: Map<String, Set<Allergen>>,
) {
    private val longest = allergensByName.keys.maxOf { it.split(' ').size }

    fun recognize(text: String): Ingredient? = byName[searchKey(text)] ?: byName[searchKey(text.replace(PERCENTAGE, " "))]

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
                val allergens = allergensByName.getValue(keyOf(words, start, size))
                if (allergens.isNotEmpty()) matches += AllergenMatch(allergens, words[start].range.first..words[start + size - 1].range.last)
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
        private val PERCENTAGE = Regex("\\(?\\s*(?:(?:m[ií]n|m[aá]x)\\.?\\s*)?\\d+(?:[.,]\\d+)?\\s*%\\s*\\)?", RegexOption.IGNORE_CASE)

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
            return IngredientTable(header[1], byName, allergensByName)
        }

        private class Row(val id: String, val primary: Boolean, val name: String, val allergens: Set<Allergen>)
    }
}
