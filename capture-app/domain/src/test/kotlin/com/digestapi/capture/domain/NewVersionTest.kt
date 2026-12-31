package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewVersionTest {
    private val at = Instant.ofEpochMilli(9_000)
    private val table = IngredientTable.parse("#version\tt\nen:milk\t1\tLeche\tMILK\nen:salt\t1\tSal\t")
    private fun version(
        contains: AllergenAnswer = AllergenAnswer.Listed(setOf(Allergen.EGG)),
        traces: AllergenAnswer = AllergenAnswer.Unchecked,
        items: List<ListItem> = listOf(ListItem("leche", 0), ListItem("sal", 0)),
    ) = Version(
        Barcode.restore("8412345678905"), 1, "Galletas", "Marca", "leche, sal", items, contains, traces,
        listOf(VersionPhoto("a.jpg", "0"), VersionPhoto("b.jpg", "1")), Reason.FIRST, "Ana", Instant.EPOCH, "t",
    )

    private fun fix(version: Version = version()) = NewVersion.errorFixed(version, listOf("c.jpg", "d.jpg"), at)

    @Test
    fun `corregir un error parte de los datos y los recortes que ya hay`() {
        val draft = fix()
        assertEquals(Reason.ERROR_FIXED to 1, draft.reason to draft.baseVersion)
        assertEquals(listOf("Galletas", "Marca", "leche, sal"), listOf(draft.name, draft.brand, draft.text))
        assertEquals(version().items, draft.items)
        assertEquals(listOf("c.jpg", "d.jpg"), draft.photos.map { it.file })
        assertTrue(draft.photos.all { it.crop == CropArea.FULL && it.reading == ReadState.READ })
        assertEquals(OffStatus.UNCHECKED, draft.offStatus)
        assertEquals(at, draft.createdAt)
    }

    @Test
    fun `hay que revisar otra vez todos los pasos`() {
        assertEquals(emptySet(), fix().confirmed)
        assertEquals(Step.TEXT, fix().step)
    }

    @Test
    fun `conserva los alérgenos anteriores al confirmar la lista`() {
        val draft = fix().confirm(Step.TEXT).confirmList(table)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.EGG)), draft.contains)
        assertEquals(AllergenAnswer.Unchecked, draft.traces)
    }

    @Test
    fun `si cambia el texto se vuelve a proponer`() {
        val draft = fix().editText("leche").confirm(Step.TEXT).confirmList(table)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.MILK)), draft.contains)
        assertNull(draft.traces)
    }

    @Test
    fun `no indica ninguno nunca sale ya elegido`() {
        val draft = fix(version(AllergenAnswer.NoneStated, AllergenAnswer.NoneStated))
        assertNull(draft.contains)
        assertNull(draft.traces)
    }

    @Test
    fun `avisa si la lista estaba corregida a mano`() {
        assertEquals(false, fix().itemsEdited)
        assertEquals(true, fix(version(items = listOf(ListItem("leche, sal", 0)))).itemsEdited)
    }

    @Test
    fun `una foto más se añade al texto que ya hay`() {
        val photo = DraftPhoto("e.jpg", CropArea.FULL)
        assertTrue(fix().textEdited)
        assertEquals("leche, sal\nagua", fix().addPhoto(photo).withReading("e.jpg", CropArea.FULL, "agua").text)
    }

    @Test
    fun `necesita una copia de cada recorte`() {
        assertFailsWith<IllegalArgumentException> { NewVersion.errorFixed(version(), listOf("c.jpg"), at) }
        assertFailsWith<IllegalArgumentException> { NewVersion.errorFixed(version(), listOf("a.jpg", "b.jpg"), at) }
    }

    @Test
    fun `si ha cambiado la etiqueta empieza con la foto nueva y sin el texto anterior`() {
        val draft = NewVersion.labelChanged(version(), DraftPhoto("n.jpg", CropArea.FULL), at)
        assertEquals(Reason.LABEL_CHANGED to 1, draft.reason to draft.baseVersion)
        assertEquals("Galletas" to "Marca", draft.name to draft.brand)
        assertEquals("" to emptyList(), draft.text to draft.items)
        assertNull(draft.contains)
        assertNull(draft.traces)
        assertEquals(listOf("n.jpg"), draft.photos.map { it.file })
        assertEquals(ReadState.PENDING, draft.photos.single().reading)
    }

    @Test
    fun `lo comprobado en Open Food Facts no cambia nada más`() {
        val draft = fix().confirm(Step.TEXT)
        val checked = draft.checkedInOff(OffStatus.PRESENT)
        assertEquals(OffStatus.PRESENT, checked.offStatus)
        assertEquals(draft, checked.checkedInOff(OffStatus.UNCHECKED))
    }
}
