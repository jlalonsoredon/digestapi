package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportTest {
    private val builder = ReportBuilder(AllergenChecker(mapOf(Allergen.MILK to listOf("leche"))))
    private val milk = mapOf(Place.INGREDIENTS to mapOf(Allergen.MILK to listOf("leche")))

    private fun result(allergensCorrect: Int, ingredientsCorrect: Int, total: Int) = ReaderResult(
        "x",
        List(20) { index ->
            val ok = index < allergensCorrect
            val missed = if (ok) emptySet() else setOf(PlacedAllergen(Allergen.MILK, Place.INGREDIENTS))
            val first = index == 0
            LabelResult(
                "$index",
                true,
                MatchResult(
                    List(if (first) ingredientsCorrect else 0) { "a" },
                    List(if (first) total - ingredientsCorrect else 0) { "b" },
                    emptyList(),
                    0,
                ),
                AllergenResult(missed, emptySet()),
            )
        },
    )

    @Test
    fun `11 pasa con 19 etiquetas y el 95 por ciento`() = assertTrue(result(19, 950, 1000).passes)

    @Test
    fun `11 no pasa con 18 etiquetas`() = assertFalse(result(18, 1000, 1000).passes)

    @Test
    fun `11 no pasa con el 94,9 por ciento`() = assertFalse(result(20, 949, 1000).passes)

    @Test
    fun `sin lectura falla en todo y no se pierde la etiqueta`() {
        val references = listOf(LabelReference("01", "leche, sal", milk), LabelReference("02", "sal", emptyMap()))
        val results = builder.build(references, listOf(Reading("01", "x", null)), listOf("x"))
        val labels = results.single().labels
        assertEquals(listOf("01", "02"), labels.map { it.labelId })
        labels.forEach {
            assertFalse(it.hasReading)
            assertFalse(it.allergens.correct)
        }
        assertEquals(3, results.single().ingredientsTotal)
        assertEquals(0, results.single().ingredientsCorrect)
    }

    @Test
    fun `cada lector recibe solo sus lecturas y repetir da lo mismo`() {
        val references = listOf(LabelReference("01", "leche, sal", milk))
        val readings = listOf(Reading("01", "a", "leche, sal"), Reading("01", "b", "sal"))
        val results = builder.build(references, readings, listOf("a", "b"))
        assertEquals(listOf(2, 1), results.map { it.ingredientsCorrect })
        assertEquals(listOf(1, 0), results.map { it.allergenLabelsCorrect })
        assertEquals(results, builder.build(references, readings, listOf("a", "b")))
    }
}
