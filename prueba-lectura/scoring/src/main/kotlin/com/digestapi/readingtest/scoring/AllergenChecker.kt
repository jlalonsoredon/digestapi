package com.digestapi.readingtest.scoring

data class PlacedAllergen(val allergen: Allergen, val place: Place)

data class AllergenResult(
    val missed: Set<PlacedAllergen>,
    val invented: Set<PlacedAllergen>,
    val hasReading: Boolean = true,
) {
    val correct get() = hasReading && missed.isEmpty() && invented.isEmpty()
}

/** [generalWords]: palabras que delatan cada alérgeno en cualquier etiqueta; sirven para detectar los inventados. */
class AllergenChecker(private val generalWords: AllergenWords) {
    fun check(reference: LabelReference, read: String): AllergenResult {
        val segments = splitPlaces(clean(read)).mapValues { plainWords(it.value) }
        val missed = mutableSetOf<PlacedAllergen>()
        val invented = mutableSetOf<PlacedAllergen>()
        Place.entries.forEach { place ->
            val segment = segments.getValue(place)
            val expected = reference.words[place].orEmpty()
            expected.filterValues { words -> words.none { plainWords(it) in segment } }
                .keys.mapTo(missed) { PlacedAllergen(it, place) }
            val printed = if (place == Place.INGREDIENTS) plainWords(clean(reference.ingredientsText)) else " "
            generalWords.filterKeys { it !in expected }
                .filterValues { words -> words.map(::plainWords).any { it in segment && it !in printed } }
                .keys.mapTo(invented) { PlacedAllergen(it, place) }
        }
        return AllergenResult(missed, invented)
    }
}
