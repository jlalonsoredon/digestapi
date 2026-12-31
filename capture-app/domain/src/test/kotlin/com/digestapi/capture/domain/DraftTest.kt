package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftTest {
    private val barcode = Barcode.restore("8412345678905")
    private val area = CropArea(0.1f, 0.2f, 0.9f, 0.8f)

    private fun photo(file: String) = DraftPhoto(file, area)
    private fun draft() = Draft.start(barcode, photo("a.jpg"), Instant.EPOCH)
    private fun reviewed() = draft().withReading("a.jpg", area, "sal, soja").confirm(Step.TEXT).confirm(Step.LIST)
        .answerContains(AllergenAnswer.Listed(setOf(Allergen.SOY))).confirm(Step.CONTAINS)
        .answerTraces(AllergenAnswer.NoneStated).confirm(Step.TRACES)

    @Test
    fun `empieza sin comprobar y sin nada confirmado`() {
        val draft = draft()
        assertEquals(OffStatus.UNCHECKED, draft.offStatus)
        assertEquals(Reason.FIRST, draft.reason)
        assertEquals(Step.TEXT, draft.step)
        assertEquals(emptySet(), draft.confirmed)
        assertNull(draft.contains)
        assertNull(draft.traces)
        assertEquals(ReadState.PENDING, draft.photos.single().reading)
    }

    @Test
    fun `admite hasta cuatro fotos y conserva el orden`() {
        val full = draft().addPhoto(photo("b.jpg")).addPhoto(photo("c.jpg")).also { assertTrue(it.canAddPhoto) }.addPhoto(photo("d.jpg"))
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg"), full.photos.map { it.file })
        assertFalse(full.canAddPhoto)
        assertFailsWith<IllegalStateException> { full.addPhoto(photo("e.jpg")) }
    }

    @Test
    fun `no se puede quitar la única foto`() {
        assertEquals(listOf("b.jpg"), draft().addPhoto(photo("b.jpg")).removePhoto("a.jpg").photos.map { it.file })
        assertFailsWith<IllegalStateException> { draft().removePhoto("a.jpg") }
    }

    @Test
    fun `une los textos en el orden de las fotos aunque se lean al revés`() {
        val read = draft().addPhoto(photo("b.jpg")).withReading("b.jpg", area, "sal").withReading("a.jpg", area, "azúcar,")
        assertEquals("azúcar,\nsal", read.text)
        assertEquals(listOf("azúcar", "sal"), read.items.map { it.text })
    }

    @Test
    fun `una lectura no pisa lo escrito a mano`() {
        val read = draft().editText("escrito").withReading("a.jpg", area, "leído")
        assertEquals("escrito", read.text)
        assertEquals(ReadState.READ, read.photos.single().reading)
    }

    @Test
    fun `si la lectura falla queda anotado y el texto sigue igual`() {
        val failed = draft().editText("escrito").recrop("a.jpg", CropArea.FULL, false).withReading("a.jpg", CropArea.FULL, null)
        assertEquals(ReadState.FAILED, failed.photos.single().reading)
        assertEquals("escrito", failed.text)
    }

    @Test
    fun `descarta la lectura de un recorte anterior o de una foto quitada`() {
        val recropped = draft().recrop("a.jpg", CropArea.FULL, false)
        assertEquals(recropped, recropped.withReading("a.jpg", area, "viejo"))
        assertEquals(recropped, recropped.withReading("z.jpg", area, "otra"))
    }

    @Test
    fun `solo avisa de que se perderá el texto si se corrigió a mano`() {
        assertFalse(draft().withReading("a.jpg", area, "sal").textEdited)
        assertTrue(draft().withReading("a.jpg", area, "sal").editText("sal marina").textEdited)
        assertFalse(draft().editText("").textEdited)
    }

    @Test
    fun `cambiar las fotos obliga a repetir todos los pasos`() {
        val expected = emptySet<Step>()
        assertEquals(4, reviewed().confirmed.size)
        assertEquals(expected, reviewed().addPhoto(photo("b.jpg")).confirmed)
        assertEquals(expected, reviewed().recrop("a.jpg", CropArea.FULL, false).confirmed)
        assertEquals(expected, reviewed().addPhoto(photo("b.jpg")).removePhoto("b.jpg").confirmed)
        assertNull(reviewed().addPhoto(photo("b.jpg")).contains)
    }

    @Test
    fun `cambiar el texto rehace la lista y mantiene confirmado solo lo que no depende de ella`() {
        val changed = reviewed().editText("sal, leche")
        assertEquals(listOf("sal", "leche"), changed.items.map { it.text })
        assertEquals(emptySet(), changed.confirmed - Step.TEXT)
        assertNull(changed.contains)
        assertNull(changed.traces)
    }

    @Test
    fun `cambiar la lista no toca el texto`() {
        val changed = reviewed().editItems(listOf(ListItem("sal, soja", 0)))
        assertEquals("sal, soja", changed.text)
        assertTrue(changed.itemsEdited)
        assertEquals(setOf(Step.TEXT), changed.confirmed)
        assertNull(changed.contains)
    }

    @Test
    fun `los pasos se confirman en orden`() {
        assertFailsWith<IllegalStateException> { draft().confirm(Step.LIST) }
        assertFailsWith<IllegalStateException> { draft().confirm(Step.TEXT) }
        val listed = draft().editText("sal").confirm(Step.TEXT).confirm(Step.LIST)
        assertEquals(Step.CONTAINS, listed.step)
        assertFailsWith<IllegalStateException> { listed.confirm(Step.CONTAINS) }
        assertEquals(Step.APPROVE, reviewed().step)
    }

    @Test
    fun `una lista de alérgenos no puede estar vacía`() {
        assertFailsWith<IllegalArgumentException> { AllergenAnswer.Listed(emptySet()) }
    }

    @Test
    fun `el recorte queda dentro de la foto y no se da la vuelta`() {
        assertFailsWith<IllegalArgumentException> { CropArea(0.5f, 0f, 0.4f, 1f) }
        assertFailsWith<IllegalArgumentException> { CropArea(-0.1f, 0f, 1f, 1f) }
    }
}
