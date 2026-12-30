package com.digestapi.readingtest.scoring

data class LabelResult(
    val labelId: String,
    val hasReading: Boolean,
    val ingredients: MatchResult,
    val allergens: AllergenResult,
)

data class ReaderResult(val reader: String, val labels: List<LabelResult>) {
    val allergenLabelsCorrect get() = labels.count { it.allergens.correct }
    val ingredientsCorrect get() = labels.sumOf { it.ingredients.matched.size }
    val ingredientsTotal get() = ingredientsCorrect + labels.sumOf { it.ingredients.missed.size }

    /** Al menos 19 etiquetas correctas en alérgenos y el 95 % de los ingredientes, sin redondear. */
    val passes get() = allergenLabelsCorrect >= 19 && ingredientsCorrect * 100 >= ingredientsTotal * 95
}

class ReportBuilder(private val checker: AllergenChecker) {
    fun build(references: List<LabelReference>, readings: List<Reading>, readers: List<String>): List<ReaderResult> =
        readers.map { reader ->
            val texts = readings.filter { it.reader == reader }.associate { it.labelId to it.text }
            ReaderResult(reader, references.map { result(it, texts[it.id]) })
        }

    private fun result(reference: LabelReference, text: String?) = LabelResult(
        reference.id,
        text != null,
        IngredientMatcher.match(reference.ingredientsText, text.orEmpty()),
        checker.check(reference, text.orEmpty()).copy(hasReading = text != null),
    )
}
