package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ReportTextTest {
    private val table = IngredientTable(emptyMap())
    private val references = listOf(
        LabelReference("01", "leche, sal, agua", mapOf(Place.INGREDIENTS to setOf(Allergen.MILK))),
        LabelReference("02", "sal", emptyMap()),
    )
    private val readings = listOf(Reading("01", "a", "lecne, sal agua, limón. Puede contener soja"), Reading("02", "a", null))
    private val results = ReportBuilder(AllergenChecker(table)).build(references, readings, listOf("a"))

    private fun text(warnings: List<String> = emptyList()) = reportText(results, references, readings, warnings)

    @Test
    fun `resume cada lector y dice si pasa`() {
        assertContains(text(), "| a | 0/2 | 2/4 | 50,00 % | no |")
    }

    @Test
    fun `el porcentaje no se redondea hacia arriba`() {
        assertEquals("94,99 %", percent(94_999, 100_000))
        assertEquals("100,00 %", percent(7, 7))
        assertEquals("0,00 %", percent(0, 0))
    }

    @Test
    fun `detalla los fallos con el texto correcto y el leido`() {
        val text = text()
        listOf(
            "omitido: leche (ingredientes)",
            "inventado: soja (trazas)",
            "Ingredientes mal leídos: leche",
            "limón",
            "leche, sal, agua",
            "lecne, sal agua, limón. Puede contener soja",
            "2/3",
            "Signos mal leídos:",
            "sin lectura",
        ).forEach { assertContains(text, it) }
    }

    @Test
    fun `muestra los avisos solo si los hay`() {
        assertContains(text(listOf("La referencia ha cambiado")), "La referencia ha cambiado")
        assertFalse("Aviso" in text())
    }
}
