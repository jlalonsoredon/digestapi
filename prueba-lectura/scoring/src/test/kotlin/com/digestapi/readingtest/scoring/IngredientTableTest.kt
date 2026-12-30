package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientTableTest {
    private val table = IngredientTable(
        mapOf(
            "Harina de trigo" to setOf(Allergen.GLUTEN),
            "Azúcar" to emptySet(),
            "Leche de coco" to emptySet(),
            "Lácteo" to setOf(Allergen.MILK),
        ),
    )

    private fun found(text: String) = table.find(text).keys

    @Test
    fun `encuentra el alergeno de un ingrediente sin contar tildes ni mayusculas`() {
        assertEquals(setOf(Allergen.GLUTEN), found("azucar, HARINA DE\nTRIGO 68%"))
        assertEquals(setOf(Allergen.MILK), found("suero LACTEO en polvo"))
    }

    @Test
    fun `vale el nombre mas largo`() {
        assertEquals(emptySet(), found("leche de coco"))
        assertEquals(setOf(Allergen.MILK), found("leche de coco, leche"))
    }

    @Test
    fun `un nombre no pasa de un signo al ingrediente siguiente`() =
        assertEquals(setOf(Allergen.MILK), found("leche, de coco"))

    @Test
    fun `solo palabras completas`() = assertEquals(emptySet(), found("arroz glutinoso, lechera"))

    @Test
    fun `reconoce las frases con el nombre de cualquiera de los 14`() {
        Allergen.entries.forEach { assertEquals(setOf(it), found("aromas (contienen ${it.label})")) }
        assertEquals(setOf(Allergen.NUTS), found("puede contener frutos secos"))
    }

    @Test
    fun `lee la tabla exportada`() {
        val parsed = IngredientTable.parse("salsa\tGLUTEN,SOY\r\nagua\t\n")
        assertEquals(setOf(Allergen.GLUTEN, Allergen.SOY), parsed.find("salsa, agua").keys)
        assertEquals(emptySet(), parsed.find("agua").keys)
    }
}
