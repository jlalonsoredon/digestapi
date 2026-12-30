package com.digestapi.readingtest.scoring

/** Nombres de ingredientes con los alérgenos que contienen, más los nombres de los 14 alérgenos. */
class IngredientTable(names: Map<String, Set<Allergen>>) {
    private val entries: Map<String, Set<Allergen>> = buildMap {
        fun add(name: String, allergens: Set<Allergen>) = merge(plainWords(name).trim(), allergens) { a, b -> a + b }
        names.forEach { (name, allergens) -> add(name, allergens) }
        Allergen.entries.forEach { add(it.label, setOf(it)) }
        add("frutos secos", setOf(Allergen.NUTS))
    }
    private val longest = entries.keys.maxOf { it.split(' ').size }

    /** Alérgenos del texto y nombres que los delatan. En cada posición vale el nombre más largo. */
    fun find(text: String): Map<Allergen, Set<String>> {
        val found = mutableMapOf<Allergen, MutableSet<String>>()
        IngredientSplitter.split(text).forEach { item ->
            val words = plainWords(item).trim().split(' ')
            var start = 0
            while (start < words.size) {
                val size = (minOf(longest, words.size - start) downTo 1)
                    .firstOrNull { words.subList(start, start + it).joinToString(" ") in entries }
                if (size != null) {
                    val name = words.subList(start, start + size).joinToString(" ")
                    entries.getValue(name).forEach { found.getOrPut(it) { mutableSetOf() } += name }
                }
                start += size ?: 1
            }
        }
        return found
    }

    companion object {
        /** Una línea por nombre: nombre, tabulador y alérgenos separados por comas. */
        fun parse(tsv: String) = IngredientTable(
            tsv.lineSequence().filter { it.isNotBlank() }.associate { line ->
                val (name, allergens) = line.split('\t')
                name to allergens.split(',').filter { it.isNotBlank() }.mapTo(mutableSetOf()) { Allergen.valueOf(it.trim()) }
            },
        )
    }
}
