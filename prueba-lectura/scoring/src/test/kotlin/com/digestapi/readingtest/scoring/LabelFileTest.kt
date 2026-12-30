package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LabelFileTest {
    private val table = IngredientTable(mapOf("nueces" to setOf(Allergen.NUTS)))

    @Test
    fun `lee ingredientes, contiene y trazas`() {
        val label = LabelFile.parse("07", "INGREDIENTES: harina de trigo, sal.\nCONTIENE: gluten\nTRAZAS: soja, nueces\n", table)
        assertEquals("07", label.id)
        assertEquals("harina de trigo, sal.", label.ingredientsText)
        assertEquals(setOf(Allergen.GLUTEN), label.allergens[Place.INGREDIENTS])
        assertEquals(setOf(Allergen.SOY, Allergen.NUTS), label.allergens[Place.TRACES])
    }

    @Test
    fun `no indica ninguno es un conjunto vacio`() {
        val label = LabelFile.parse("03", "INGREDIENTES: agua\r\nCONTIENE: no indica ninguno\r\nTRAZAS: no indica ninguno", table)
        assertEquals(mapOf(Place.INGREDIENTS to emptySet(), Place.TRACES to emptySet()), label.allergens)
    }

    @Test
    fun `un alergeno que no se reconoce es un error`() {
        assertFailsWith<IllegalArgumentException> {
            LabelFile.parse("01", "INGREDIENTES: agua\nCONTIENE: glutem\nTRAZAS: no indica ninguno", table)
        }
    }

    @Test
    fun `una linea que falta es un error y no un no indica`() {
        assertFailsWith<IllegalArgumentException> { LabelFile.parse("01", "INGREDIENTES: agua\nCONTIENE: gluten", table) }
    }
}
