package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApprovalTest {
    private val barcode = Barcode.restore("8412345678905")
    private val at = Instant.ofEpochMilli(5_000)
    private val photos = listOf(VersionPhoto("b.jpg", "0".repeat(64)))
    private fun empty(reason: Reason = Reason.FIRST) = Draft.restore(
        barcode, Instant.EPOCH, reason, if (reason == Reason.FIRST) null else 1, listOf(DraftPhoto("a.jpg", CropArea.FULL)), "", "", "",
        false, emptyList(), false, null, null, emptySet(), OffStatus.UNCHECKED,
    )

    private fun complete(reason: Reason = Reason.FIRST) = empty(reason).named(" Galletas ", " ").editText("relleno (leche), sal\n")
        .confirm(Step.TEXT).confirm(Step.LIST)
        .answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK))).confirm(Step.CONTAINS)
        .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)

    private fun approve(draft: Draft, previous: Int? = null, reviewer: String = "Ana", photos: List<VersionPhoto> = this.photos) =
        Approval.approve(draft, photos, previous, reviewer, at, "tabla-1")

    @Test
    fun `dice todo lo que falta`() {
        assertEquals(listOf(Missing.NAME, Missing.TEXT, Missing.LIST, Missing.CONTAINS, Missing.TRACES), Approval.missing(empty()))
        assertEquals(listOf(Missing.NAME), Approval.missing(complete().named("  ", "Marca")))
        assertEquals(listOf(Missing.LIST, Missing.CONTAINS, Missing.TRACES), Approval.missing(complete().editText("sal")))
        assertEquals(listOf(Missing.CONTAINS), Approval.missing(complete().answerContains(AllergenAnswer.NoneStated)))
        assertEquals(listOf(Missing.TRACES), Approval.missing(complete().answerTraces(AllergenAnswer.NoneStated)))
        assertEquals(emptyList(), Approval.missing(complete()))
    }

    @Test
    fun `no se aprueba si falta algo`() {
        listOf(
            empty(), complete().named("", ""), complete().editText(""), complete().editItems(complete().items),
            complete().answerContains(AllergenAnswer.Unchecked), complete().answerTraces(AllergenAnswer.Unchecked),
        ).forEach { assertFailsWith<IllegalStateException> { approve(it) } }
    }

    @Test
    fun `la versión guarda exactamente lo confirmado`() {
        val version = approve(complete())
        assertEquals(
            Version(
                barcode, 1, "Galletas", "", "relleno (leche), sal\n",
                listOf(ListItem("relleno", 0), ListItem("leche", 1), ListItem("sal", 0)),
                AllergenAnswer.Listed(setOf(Allergen.MILK)), AllergenAnswer.Unchecked, photos, Reason.FIRST, "Ana", at, "tabla-1",
            ),
            version,
        )
    }

    @Test
    fun `las versiones van de una en una y solo la primera es primera captura`() {
        assertEquals(3, approve(complete(Reason.ERROR_FIXED), previous = 2).number)
        assertFailsWith<IllegalArgumentException> { approve(complete(), previous = 1) }
        assertFailsWith<IllegalArgumentException> { approve(complete(Reason.LABEL_CHANGED)) }
    }

    @Test
    fun `necesita alias y un recorte por foto`() {
        assertFailsWith<IllegalArgumentException> { approve(complete(), reviewer = " ") }
        assertFailsWith<IllegalArgumentException> { approve(complete(), photos = emptyList()) }
        assertFailsWith<IllegalArgumentException> { approve(complete(), photos = photos + VersionPhoto("c.jpg", "1".repeat(64))) }
    }

    @Test
    fun `una versión no cambia aunque cambien las listas con las que se creó`() {
        val items = mutableListOf(ListItem("sal", 0))
        val crops = photos.toMutableList()
        val version = Version(
            barcode, 1, "Sal", "", "sal", items, AllergenAnswer.NoneStated, AllergenAnswer.NoneStated, crops, Reason.FIRST, "Ana", at, "t",
        )
        items.clear()
        crops.clear()
        assertEquals(listOf(ListItem("sal", 0)), version.items)
        assertEquals(photos, version.photos)
    }

    @Test
    fun `ninguna versión puede existir sin lo obligatorio`() {
        fun version(name: String = "Sal", text: String = "sal", number: Int = 1, photos: List<VersionPhoto> = this.photos) = Version(
            barcode, number, name, "", text, emptyList(), AllergenAnswer.Unchecked, AllergenAnswer.Unchecked, photos, Reason.FIRST, "Ana", at, "t",
        )
        version()
        assertFailsWith<IllegalArgumentException> { version(name = " ") }
        assertFailsWith<IllegalArgumentException> { version(text = " ") }
        assertFailsWith<IllegalArgumentException> { version(number = 0) }
        assertFailsWith<IllegalArgumentException> { version(photos = emptyList()) }
    }
}
