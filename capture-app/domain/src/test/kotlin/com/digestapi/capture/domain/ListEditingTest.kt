package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ListEditingTest {
    private fun items(vararg items: Pair<String, Int>) = items.map { (text, level) -> ListItem(text, level) }

    @Test
    fun `une con el siguiente usando lo que hay entre los dos en el texto`() {
        val text = "Ingredientes: agua, hierro y calcio, sal"
        assertEquals(items("agua" to 0, "hierro y calcio" to 0, "sal" to 0), ListEditing.join(IngredientList.parse(text), 1, text))
    }

    @Test
    fun `al unir distingue dos ingredientes iguales`() {
        val text = "sal, agua; sal y pimienta"
        assertEquals(items("sal" to 0, "agua" to 0, "sal y pimienta" to 0), ListEditing.join(IngredientList.parse(text), 2, text))
    }

    @Test
    fun `une un ingrediente partido entre dos líneas`() {
        val text = "aceite. de\noliva"
        assertEquals(items("aceite. de oliva" to 0), ListEditing.join(IngredientList.parse(text), 0, text))
    }

    @Test
    fun `al unir con lo que lleva dentro conserva el paréntesis entero`() {
        val text = "emulgente (lecitina), sal"
        assertEquals(items("emulgente (lecitina)" to 0, "sal" to 0), ListEditing.join(IngredientList.parse(text), 0, text))
    }

    @Test
    fun `al unir no quedan niveles sueltos`() {
        val text = "a (b (c)), d"
        assertEquals(items("a (b" to 0, "c" to 1, "d" to 0), ListEditing.join(IngredientList.parse(text), 0, text))
    }

    @Test
    fun `el último no se puede unir con nada`() {
        assertFailsWith<IllegalArgumentException> { ListEditing.join(items("sal" to 0), 0, "sal") }
    }

    @Test
    fun `ofrece separar entre cada dos palabras`() {
        assertEquals(
            listOf("harina" to "de trigo", "harina de" to "trigo"),
            ListEditing.splits(ListItem("harina de trigo", 0)),
        )
        assertEquals(emptyList(), ListEditing.splits(ListItem("sal", 0)))
    }

    @Test
    fun `separa sin perder palabras y en el mismo nivel`() {
        val list = items("relleno" to 0, "azúcar cacao" to 1, "sal" to 0)
        assertEquals(items("relleno" to 0, "azúcar" to 1, "cacao" to 1, "sal" to 0), ListEditing.split(list, 1, 0))
    }

    @Test
    fun `la coma y la y que quedan en el corte son separadores`() {
        assertEquals(listOf("hierro" to "calcio"), ListEditing.splits(ListItem("hierro y calcio", 0)))
        assertEquals(listOf("sal" to "agua"), ListEditing.splits(ListItem("sal, agua", 0)))
        assertEquals(listOf("emulgente" to "lecitina"), ListEditing.splits(ListItem("emulgente (lecitina)", 0)))
    }

    @Test
    fun `no separa una cantidad de su ingrediente`() {
        assertEquals(listOf("harina" to "trigo (62,5 %)"), ListEditing.splits(ListItem("harina trigo (62,5 %)", 0)))
        assertEquals(listOf("harina" to "trigo 62 %"), ListEditing.splits(ListItem("harina trigo 62 %", 0)))
    }

    @Test
    fun `mete un ingrediente dentro del anterior con todo lo que lleva`() {
        val list = items("a" to 0, "b" to 0, "c" to 1, "d" to 0)
        assertTrue(ListEditing.canIndent(list, 1))
        assertEquals(items("a" to 0, "b" to 1, "c" to 2, "d" to 0), ListEditing.indent(list, 1))
    }

    @Test
    fun `solo se puede bajar un nivel respecto al anterior`() {
        val list = items("a" to 0, "b" to 1)
        assertFalse(ListEditing.canIndent(list, 0))
        assertFalse(ListEditing.canIndent(list, 1))
        assertFailsWith<IllegalArgumentException> { ListEditing.indent(list, 1) }
    }

    @Test
    fun `saca un ingrediente un nivel con todo lo que lleva`() {
        val list = items("a" to 0, "b" to 1, "c" to 2, "d" to 0)
        assertEquals(items("a" to 0, "b" to 0, "c" to 1, "d" to 0), ListEditing.outdent(list, 1))
        assertFalse(ListEditing.canOutdent(list, 0))
        assertFailsWith<IllegalArgumentException> { ListEditing.outdent(list, 0) }
    }

    @Test
    fun `corregir la lista no cambia el texto del borrador`() {
        val text = "hierro y calcio"
        val draft = Draft.start(Barcode.restore("8412345678905"), DraftPhoto("a.jpg", CropArea.FULL), java.time.Instant.EPOCH).editText(text)
        val edited = draft.editItems(ListEditing.join(draft.items, 0, draft.text))
        assertEquals(text, edited.text)
        assertTrue(edited.itemsEdited)
    }

    @Test
    fun `la cantidad se muestra aparte del nombre`() {
        assertEquals("harina de trigo" to "62 %", ListItem("harina de trigo (62 %)", 0).let { it.name to it.quantity })
        assertEquals("cacao" to "mín. 5,5%", ListItem("cacao mín. 5,5%", 0).let { it.name to it.quantity })
        assertEquals("sal" to null, ListItem("sal", 0).let { it.name to it.quantity })
        assertEquals("E322" to null, ListItem("E322", 0).let { it.name to it.quantity })
        assertEquals("5 %" to null, ListItem("5 %", 0).let { it.name to it.quantity })
    }
}
