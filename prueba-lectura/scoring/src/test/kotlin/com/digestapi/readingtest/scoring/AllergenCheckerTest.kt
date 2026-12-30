package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AllergenCheckerTest {
    private val checker = AllergenChecker(
        mapOf(
            Allergen.GLUTEN to listOf("trigo", "cebada"),
            Allergen.MILK to listOf("leche", "queso"),
            Allergen.SOY to listOf("soja"),
            Allergen.NUTS to listOf("frutos de cáscara", "nuez"),
        ),
    )

    private fun label(text: String, ingredients: AllergenWords = emptyMap(), traces: AllergenWords = emptyMap()) =
        LabelReference("01", text, mapOf(Place.INGREDIENTS to ingredients, Place.TRACES to traces))

    private val gluten = mapOf(Allergen.GLUTEN to listOf("trigo"))
    private val soy = mapOf(Allergen.SOY to listOf("soja"))

    @Test
    fun `7 basta con leerlo bien una vez`() =
        assertTrue(checker.check(label("harina de trigo, almidón de trigo", gluten), "harina de trigo, almidón de trlgo").correct)

    @Test
    fun `8 mal leido la unica vez es una omision`() {
        val result = checker.check(label("harina de trigo", gluten), "harina de trlgo")
        assertEquals(setOf(PlacedAllergen(Allergen.GLUTEN, Place.INGREDIENTS)), result.missed)
    }

    @Test
    fun `9 cambiado de sitio es un fallo`() {
        val result = checker.check(label("agua", traces = soy), "agua, soja. Puede contener")
        assertEquals(setOf(PlacedAllergen(Allergen.SOY, Place.TRACES)), result.missed)
        assertEquals(setOf(PlacedAllergen(Allergen.SOY, Place.INGREDIENTS)), result.invented)
    }

    @Test
    fun `10 inventar uno es un fallo`() {
        val result = checker.check(label("agua"), "agua, leche")
        assertEquals(setOf(PlacedAllergen(Allergen.MILK, Place.INGREDIENTS)), result.invented)
    }

    @Test
    fun `una frase de trazas que no existe es un fallo`() {
        val result = checker.check(label("agua"), "agua. Puede contener soja")
        assertEquals(setOf(PlacedAllergen(Allergen.SOY, Place.TRACES)), result.invented)
    }

    @Test
    fun `no cuentan tildes, mayusculas ni saltos de linea`() {
        val nuts = mapOf(Allergen.NUTS to listOf("frutos de cáscara"))
        assertTrue(checker.check(label("agua", traces = nuts), "agua. PUEDEN\nCONTENER FRUTOS DE\nCASCARA").correct)
    }

    @Test
    fun `otro idioma no cuenta como inventado`() =
        assertTrue(checker.check(label("harina de trigo", gluten), "harina de trigo. farinha de trigo, leite").correct)

    @Test
    fun `una palabra del texto correcto no es un alergeno inventado`() =
        assertTrue(checker.check(label("nuez moscada"), "nuez moscada").correct)
}
