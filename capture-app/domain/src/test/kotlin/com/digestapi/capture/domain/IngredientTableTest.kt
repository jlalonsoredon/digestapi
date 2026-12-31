package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class IngredientTableTest {
    private val table = IngredientTable.parse(
        """
        #version	prueba-1
        en:wheat-flour	1	Harina de trigo	GLUTEN
        en:palm-oil	1	Aceite de palma	
        en:palm-oil	0	Aceite vegetal de palma	
        en:milk	1	Leche	MILK
        en:coconut-milk	1	Leche de coco	
        en:sugar	1	Azúcar	
        en:e322	1	E322	
        en:surimi	1	Surimi	FISH,CRUSTACEANS
        """.trimIndent(),
    )

    @Test
    fun `conserva la versión de la tabla`() = assertEquals("prueba-1", table.version)

    @Test
    fun `no cuentan mayúsculas, tildes ni espacios de más`() =
        listOf("Harina de trigo", "HARINA  DE TRIGO", " harina de trigo ").forEach {
            assertEquals("en:wheat-flour", table.recognize(it)?.id, it)
        }

    @Test
    fun `reconoce sin tildes`() = assertEquals("en:sugar", table.recognize("AZUCAR")?.id)

    @Test
    fun `otro nombre lleva al mismo ingrediente con su nombre principal`() {
        val found = table.recognize("aceite vegetal de palma")
        assertEquals("en:palm-oil", found?.id)
        assertEquals("Aceite de palma", found?.name)
    }

    @Test
    fun `el porcentaje no impide reconocerlo`() =
        listOf("harina de trigo (62 %)", "harina de trigo 62%", "62,5 % harina de trigo", "harina de trigo (mín. 5 %)").forEach {
            assertEquals("en:wheat-flour", table.recognize(it)?.id, it)
        }

    @Test
    fun `los números que forman parte del nombre se respetan`() {
        assertEquals("en:e322", table.recognize("E322")?.id)
        assertNull(table.recognize("E32"))
    }

    @Test
    fun `no enlaza por parecido`() =
        listOf("harina", "harina de trlgo", "harina de trigo integral", "aceite de palmiste", "").forEach {
            assertNull(table.recognize(it), it)
        }

    @Test
    fun `da los alérgenos y las palabras que los motivan`() =
        assertEquals(
            listOf(AllergenHit(Allergen.GLUTEN, "HARINA de trigo"), AllergenHit(Allergen.CRUSTACEANS, "surimi"), AllergenHit(Allergen.FISH, "surimi")),
            table.allergensIn("HARINA de trigo ecológica con surimi"),
        )

    @Test
    fun `vale el nombre más largo`() {
        assertEquals(emptyList(), table.allergensIn("leche de coco"))
        assertEquals(listOf(AllergenHit(Allergen.MILK, "leche")), table.allergensIn("leche de vaca"))
    }

    @Test
    fun `conoce los nombres de los 14 alérgenos y frutos secos`() {
        Allergen.entries.forEach { allergen ->
            assertEquals(listOf(allergen), table.allergensIn(allergen.label).map { it.allergen }, allergen.label)
        }
        assertEquals(listOf(Allergen.NUTS), table.allergensIn("frutos secos").map { it.allergen })
    }

    @Test
    fun `rechaza una tabla dañada`() {
        listOf("", "en:milk	1	Leche	MILK", "#version	1\nen:milk	1	Leche", "#version	1\nen:milk	1	Leche	LACTOSA").forEach {
            assertFailsWith<IllegalArgumentException>(it) { IngredientTable.parse(it) }
        }
    }
}
