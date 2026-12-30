package com.digestapi.readingtest.scoring

data class PlacedAllergen(val allergen: Allergen, val place: Place)

data class AllergenResult(
    val missed: Set<PlacedAllergen>,
    val invented: Set<PlacedAllergen>,
    val hasReading: Boolean = true,
) {
    val correct get() = hasReading && missed.isEmpty() && invented.isEmpty()
}

class AllergenChecker(private val table: IngredientTable) {
    fun check(reference: LabelReference, read: String): AllergenResult {
        val segments = splitPlaces(clean(read))
        val missed = mutableSetOf<PlacedAllergen>()
        val invented = mutableSetOf<PlacedAllergen>()
        Place.entries.forEach { place ->
            val found = table.find(segments.getValue(place))
            val expected = reference.allergens[place].orEmpty()
            (expected - found.keys).mapTo(missed) { PlacedAllergen(it, place) }
            val printed = if (place == Place.INGREDIENTS) plainWords(clean(reference.ingredientsText)) else " "
            found.filter { (allergen, names) -> allergen !in expected && names.any { " $it " !in printed } }
                .keys.mapTo(invented) { PlacedAllergen(it, place) }
        }
        return AllergenResult(missed, invented)
    }
}
