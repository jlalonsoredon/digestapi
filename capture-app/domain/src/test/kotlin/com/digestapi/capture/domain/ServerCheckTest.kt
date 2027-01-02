package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Historia 4: qué se mira al escanear y cómo se resuelve un conflicto. */
class ServerCheckTest {
    private val at = Instant.ofEpochMilli(1_000)
    private val bread = Barcode.restore("8412345678905")
    private val withdrawal = Withdrawal(at, "x")

    private fun version(number: Int, name: String, reason: Reason = if (number == 1) Reason.FIRST else Reason.LABEL_CHANGED) = Version(
        bread, number, name, "", "sal", listOf(ListItem("sal", 0)), AllergenAnswer.Unchecked, AllergenAnswer.Unchecked,
        listOf(VersionPhoto("$name.jpg", "00")), reason, "Ana", at, "t",
    )

    private fun check(number: Int) = AllergenCheck(bread, number, Allergen.SOY, "raro", "Ana", at)
    private fun names(product: Product) = product.versions.map { "${it.number} ${it.name} ${it.reason}" }

    @Test
    fun `primero cuenta Open Food Facts y después la base`() {
        OffStatus.entries.forEach { off ->
            BaseStatus.entries.forEach { base ->
                val expected = when {
                    off == OffStatus.PRESENT -> ScanStep.IN_OFF
                    base == BaseStatus.PRESENT -> ScanStep.IN_BASE
                    else -> ScanStep.CAPTURE
                }
                assertEquals(expected, scanStep(off, base), "$off $base")
            }
        }
    }

    @Test
    fun `el borrador recuerda si falta mirarlo en la base`() {
        val draft = Draft.start(bread, DraftPhoto("a.jpg", CropArea.FULL), at)
        assertEquals(BaseStatus.UNCHECKED, draft.baseStatus)
        assertEquals(BaseStatus.PRESENT, draft.checkedInBase(BaseStatus.PRESENT).baseStatus)
        assertEquals(draft, draft.checkedInBase(BaseStatus.PRESENT).checkedInBase(BaseStatus.UNCHECKED))
    }

    @Test
    fun `un borrador que ya estaba sigue como versión nueva, con su motivo y sus datos`() {
        val draft = Draft.start(bread, DraftPhoto("a.jpg", CropArea.FULL), at).named("Pan", "").editText("sal").confirm(Step.TEXT)
        listOf(Reason.LABEL_CHANGED, Reason.ERROR_FIXED).forEach { reason ->
            assertEquals(draft.copy(reason = reason, baseVersion = 2), draft.continuing(2, reason))
        }
        assertFailsWith<IllegalArgumentException> { draft.continuing(2, Reason.FIRST) }
    }

    @Test
    fun `la mía se pone detrás de las del servidor, con el motivo elegido`() {
        val conflict = Conflict(
            server = Product(listOf(version(1, "S1"), version(2, "S2"))),
            local = Product(listOf(version(1, "M1"))),
            waiting = listOf(Change.VersionAdded(bread, 1)),
        )
        assertEquals(listOf("M1"), conflict.mine.map { it.name })
        val solved = conflict.sendAsNew(Reason.ERROR_FIXED)
        assertEquals(listOf("1 S1 FIRST", "2 S2 LABEL_CHANGED", "3 M1 ERROR_FIXED"), names(solved.product))
        assertEquals(listOf<Change>(Change.VersionAdded(bread, 3)), solved.changes)
        assertEquals(mapOf(1 to 3), solved.moved)
        assertFailsWith<IllegalArgumentException> { conflict.sendAsNew(Reason.FIRST) }
    }

    @Test
    fun `si hay varias sin enviar, van todas detrás y solo la primera cambia de motivo`() {
        val waiting = listOf(
            Change.VersionAdded(bread, 2), Change.Checked(check(1)), Change.VersionAdded(bread, 3), Change.Checked(check(3)), Change.Withdrawn(bread, withdrawal),
        )
        val conflict = Conflict(
            server = Product(listOf(version(1, "S1"), version(2, "S2"), version(3, "S3"))),
            local = Product(listOf(version(1, "S1"), version(2, "M2"), version(3, "M3", Reason.ERROR_FIXED)), withdrawal),
            waiting = waiting,
        )
        val solved = conflict.sendAsNew(Reason.LABEL_CHANGED)
        assertEquals(
            listOf("1 S1 FIRST", "2 S2 LABEL_CHANGED", "3 S3 LABEL_CHANGED", "4 M2 LABEL_CHANGED", "5 M3 ERROR_FIXED"), names(solved.product),
        )
        assertEquals(withdrawal, solved.product.withdrawal)
        assertEquals(
            listOf(
                Change.VersionAdded(bread, 4), Change.Checked(check(1)), Change.VersionAdded(bread, 5), Change.Checked(check(5)),
                Change.Withdrawn(bread, withdrawal),
            ),
            solved.changes,
        )
        assertEquals(mapOf(2 to 4, 3 to 5), solved.moved)
    }

    @Test
    fun `si estaba retirado en el servidor, antes se recupera, una sola vez`() {
        val server = Product(listOf(version(1, "S1")), withdrawal)
        val local = Product(listOf(version(1, "M1")))
        val added = Change.VersionAdded(bread, 1)
        val expected = listOf(Change.Recovered(bread), Change.VersionAdded(bread, 2))
        listOf(listOf(added), listOf(Change.Recovered(bread), added)).forEach { waiting ->
            val solved = Conflict(server, local, waiting).sendAsNew(Reason.LABEL_CHANGED)
            assertEquals(expected, solved.changes)
            assertEquals(null, solved.product.withdrawal)
        }
    }

    @Test
    fun `no enviarla deja lo del servidor y nada pendiente`() {
        val server = Product(listOf(version(1, "S1"), version(2, "S2")), withdrawal)
        val solved = Conflict(server, Product(listOf(version(1, "M1"))), listOf(Change.VersionAdded(bread, 1))).keepServer()
        assertEquals(Resolution(server, emptyList(), emptyMap()), solved)
    }

    @Test
    fun `traer lo del servidor conserva lo que falte por enviar de otra cosa`() {
        val server = Product(listOf(version(1, "S1"), version(2, "S2")))
        val waiting = listOf(Change.Checked(check(1)))
        val solved = Conflict(server, Product(listOf(version(1, "S1"))), waiting).sendAsNew(Reason.LABEL_CHANGED)
        assertEquals(Resolution(server, waiting, emptyMap()), solved)
    }

    @Test
    fun `las diferencias se marcan por palabras enteras`() {
        fun changed(from: String, to: String) = wordsOnlyIn(from, to).map { from.substring(it) }
        assertEquals(listOf("(52 %)"), changed("Caldo de pescado (52 %), fideos, sal.", "Caldo de pescado (48 %), fideos, huevo, sal."))
        assertEquals(listOf("(48 %)", "huevo"), changed("Caldo de pescado (48 %), fideos, huevo, sal.", "Caldo de pescado (52 %), fideos, sal."))
        assertEquals(emptyList(), changed("sal, agua", "sal, agua"))
        assertEquals(listOf("sal, agua"), changed("sal, agua", ""))
        assertEquals(emptyList(), changed("", "sal"))
    }
}
