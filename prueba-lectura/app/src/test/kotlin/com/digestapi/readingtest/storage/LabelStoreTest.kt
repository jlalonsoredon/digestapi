package com.digestapi.readingtest.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LabelStoreTest {
    private val root = createTempDirectory().toFile()
    private val store = LabelStore(root)

    @AfterTest
    fun clean() {
        root.deleteRecursively()
    }

    private fun label(id: String, text: String = "INGREDIENTES: agua\nCONTIENE: no indica ninguno\nTRAZAS: no indica ninguno") {
        File(root, "$id.jpg").writeText("foto")
        File(root, "$id.txt").writeText(text)
    }

    private fun reading(id: String, text: String?) = StoredReading(id, "x", "1", "normal", text, if (text == null) "fallo" else null)

    @Test
    fun `solo cuentan las etiquetas numeradas con foto y texto`() {
        label("02")
        label("01")
        File(root, "03.jpg").writeText("foto")
        File(root, "nata.jpg").writeText("foto")
        assertEquals(listOf("01", "02"), store.ids())
    }

    @Test
    fun `el recorte sigue ahi al abrir otra vez`() {
        label("01")
        assertNull(store.crop("01"))
        store.saveCrop("01") { it.write(byteArrayOf(1, 2)) }
        assertEquals(listOf<Byte>(1, 2), LabelStore(root).crop("01")!!.readBytes().toList())
    }

    @Test
    fun `un recorte que falla al guardarse no deja restos ni pisa el anterior`() {
        store.saveCrop("01") { it.write(1) }
        assertFailsWith<IllegalStateException> { store.saveCrop("01") { error("sin espacio") } }
        assertEquals(1, store.crop("01")!!.length())
        assertEquals(1, store.crop("01")!!.parentFile!!.list()!!.size)
    }

    @Test
    fun `guarda la lectura literal y el error`() {
        val literal = "Azúcar  \"6,4%\"\n\tsal\\ "
        store.saveReading(reading("01", literal))
        store.saveReading(reading("02", null))
        val again = LabelStore(root)
        assertEquals(literal, again.reading("x", "01")!!.text)
        assertEquals(reading("02", null), again.reading("x", "02"))
        assertNull(again.reading("x", "03"))
    }

    @Test
    fun `una lectura no se puede repetir ni cambiar el recorte despues`() {
        store.saveCrop("01") { it.write(1) }
        store.saveReading(reading("01", "agua"))
        assertFailsWith<IllegalStateException> { store.saveReading(reading("01", "otra")) }
        assertFailsWith<IllegalStateException> { store.saveCrop("01") { it.write(2) } }
        assertTrue(store.readingStarted())
    }

    @Test
    fun `la huella cambia con el texto, la tabla o el recorte`() {
        label("01")
        File(root, "referencia").mkdirs()
        val table = File(root, "referencia/ingredientes.tsv").apply { writeText("agua\t\n") }
        store.saveCrop("01") { it.write(1) }
        val first = store.fingerprint()
        assertEquals(first, LabelStore(root).fingerprint())
        table.writeText("sal\t\n")
        val second = store.fingerprint()
        label("01", "otro")
        val third = store.fingerprint()
        store.saveCrop("01") { it.write(2) }
        assertEquals(4, setOf(first, second, third, store.fingerprint()).size)
        assertNotEquals("", first)
    }

    @Test
    fun `la huella se fija una sola vez y avisa si algo cambia`() {
        label("01")
        store.fixFingerprint()
        assertTrue(store.unchanged())
        label("01", "otro")
        store.fixFingerprint()
        assertTrue(!store.unchanged())
    }
}
