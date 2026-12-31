package com.digestapi.capture.domain

/** Alérgeno detectado, con las palabras de la etiqueta que lo motivan. */
data class FoundAllergen(val allergen: Allergen, val reasons: List<String>)

/** Lo detectado en una parte de la etiqueta. [marks] son los lugares de [text] que lo motivan. */
data class PlaceProposal(val text: String, val found: List<FoundAllergen>, val marks: List<IntRange>) {
    /** Lo detectado que la respuesta no recoge: hay que confirmarlo otra vez. */
    fun unmarked(answer: AllergenAnswer?): List<Allergen> {
        val marked = (answer as? AllergenAnswer.Listed)?.allergens.orEmpty()
        return found.map { it.allergen }.filter { it !in marked }
    }
}

/** Propuesta de alérgenos de una etiqueta. No detectar ninguno nunca equivale a «no indica ninguno». */
data class AllergenProposal(val contains: PlaceProposal, val traces: PlaceProposal) {
    companion object {
        /** Un sinónimo de [items] cuenta aunque sus palabras no vayan seguidas en la etiqueta; entonces no hay nada que subrayar. */
        fun of(label: String, table: IngredientTable, items: List<ListItem> = emptyList()): AllergenProposal {
            val parts = LabelParts.of(label)
            val contains = place(listOf(parts.ingredients, parts.contains), table)
            val known = contains.found.map { it.allergen }
            val others = items.flatMap { item -> table.synonymAllergens(item.text).map { it.allergen to item.name } }
                .filter { it.first !in known }.groupBy({ it.first }, { it.second }).map { FoundAllergen(it.key, it.value.distinct()) }
            return AllergenProposal(contains.copy(found = contains.found + others), place(listOf(parts.traces), table))
        }

        private fun place(parts: List<String>, table: IngredientTable): PlaceProposal {
            val text = StringBuilder()
            val matches = parts.filter { it.isNotEmpty() }.flatMap { part ->
                if (text.isNotEmpty()) text.append('\n')
                val start = text.length
                text.append(part)
                table.matchesIn(part).map { it.copy(range = it.range.first + start..it.range.last + start) }
            }
            val reasons = linkedMapOf<Allergen, MutableList<String>>()
            matches.forEach { match ->
                val words = text.substring(match.range.first, match.range.last + 1).replace(Regex("\\s+"), " ")
                match.allergens.sorted().forEach { allergen ->
                    val known = reasons.getOrPut(allergen) { mutableListOf() }
                    if (known.none { searchKey(it) == searchKey(words) }) known += words
                }
            }
            return PlaceProposal(text.toString(), reasons.map { FoundAllergen(it.key, it.value.toList()) }, matches.map { it.range })
        }
    }
}

/** Confirma la lista y, la primera vez, marca lo detectado. Lo que viene de la versión que se corrige se conserva. */
fun Draft.confirmList(table: IngredientTable): Draft {
    if (Step.LIST in confirmed) return this
    val proposal = AllergenProposal.of(text, table, items)
    fun answer(place: PlaceProposal) =
        place.found.map { it.allergen }.toSet().takeIf { it.isNotEmpty() }?.let { AllergenAnswer.Listed(it) }
    return answerContains(contains ?: answer(proposal.contains)).answerTraces(traces ?: answer(proposal.traces)).confirm(Step.LIST)
}

fun Draft.toggleContains(allergen: Allergen) = answerContains(contains.toggling(allergen))

fun Draft.toggleTraces(allergen: Allergen) = answerTraces(traces.toggling(allergen))

/** Al quitar el último no queda nada elegido: «no indica ninguno» solo lo elige el usuario. */
private fun AllergenAnswer?.toggling(allergen: Allergen): AllergenAnswer? {
    val marked = (this as? AllergenAnswer.Listed)?.allergens.orEmpty()
    val changed = if (allergen in marked) marked - allergen else marked + allergen
    return if (changed.isEmpty()) null else AllergenAnswer.Listed(changed)
}
