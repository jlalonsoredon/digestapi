package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Historia 1, criterios 3 y 7, y RF-002: orden, bloqueo por producto, reintento y rechazo. */
class OutgoingTest {
    private val at = Instant.ofEpochMilli(1_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val lacto = Synonym("Lacto (2 %)", "en:milk", at)

    private fun queue(vararg changes: Change) = changes.mapIndexed { index, change -> OutgoingChange("c$index", index + 1L, change) }
    private fun List<OutgoingChange>.with(index: Int, state: ChangeState) = mapIndexed { i, it -> if (i == index) it.copy(state = state) else it }

    /** Los que saldrían si todos llegaran bien. */
    private fun List<OutgoingChange>.sent(): List<String> = generateSequence(next()) { last ->
        filter { it.position > last.position }.let { rest -> (filter { it.state != ChangeState.PENDING } + rest).distinct().sortedBy { it.position }.next() }
    }.map { it.id }.toList()

    @Test
    fun `salen en el orden en que se hicieron`() {
        val changes = queue(Change.VersionAdded(bread, 1), Change.VersionAdded(soup, 1), Change.Withdrawn(bread, Withdrawal(at, "x")))
        assertEquals(listOf("c0", "c1", "c2"), changes.sent())
        assertEquals(listOf("c0", "c1", "c2"), changes.reversed().sortedBy { it.position }.sent())
        assertEquals("c0", changes.reversed().next()?.id)
        assertNull(emptyList<OutgoingChange>().next())
    }

    @Test
    fun `uno rechazado o en conflicto detiene los siguientes de su producto, no los demás`() {
        val changes = queue(
            Change.VersionAdded(bread, 1), Change.VersionAdded(soup, 1), Change.VersionAdded(bread, 2), Change.Recovered(bread),
            Change.Withdrawn(soup, Withdrawal(at, "x")),
        )
        listOf(ChangeState.REJECTED, ChangeState.CONFLICT).forEach { assertEquals(listOf("c1", "c4"), changes.with(0, it).sent(), "$it") }
    }

    @Test
    fun `lo mismo con un sinónimo y las revisiones que dependen de él`() {
        val check = Change.Checked(AllergenCheck(bread, 1, Allergen.MILK, "lacto", "Ana", at))
        val changes = queue(Change.SynonymSaved(lacto), Change.SynonymSaved(Synonym("Otro", "en:salt", at)), check, Change.SynonymUndone("lacto"))
        assertEquals(listOf("c1"), changes.with(0, ChangeState.CONFLICT).sent())
        val product = queue(Change.VersionAdded(bread, 1), check)
        assertEquals(emptyList(), product.with(0, ChangeState.REJECTED).sent())
    }

    @Test
    fun `un sinónimo y un producto con el mismo nombre no se confunden`() {
        val changes = queue(Change.SynonymSaved(Synonym("96385074", "en:salt", at)), Change.VersionAdded(soup, 1))
        assertEquals(listOf("c1"), changes.with(0, ChangeState.REJECTED).sent())
    }

    @Test
    fun `lo que falla en esta vuelta se deja para la siguiente, con lo que va detrás`() {
        val changes = queue(Change.VersionAdded(bread, 1), Change.VersionAdded(bread, 2), Change.VersionAdded(soup, 1))
        assertEquals("c2", changes.next(failed = setOf("c0"))?.id)
        assertNull(changes.next(failed = setOf("c0", "c2")))
        assertEquals("c0", changes.next()?.id)
    }

    @Test
    fun `cada respuesta deja el cambio como toca`() {
        val change = queue(Change.VersionAdded(bread, 1)).single()
        assertNull(change.after(SendResult.Applied, at))
        // El problema es de la clave, no del cambio.
        assertEquals(change, change.after(SendResult.KeyRefused, at))
        mapOf(
            SendResult.NewerVersion(3) to (ChangeState.CONFLICT to Problem(ProblemKind.NEWER_VERSION, "3", at)),
            SendResult.ServerWithdrawn to (ChangeState.CONFLICT to Problem(ProblemKind.WITHDRAWN, "", at)),
            SendResult.SynonymTaken("en:salt") to (ChangeState.CONFLICT to Problem(ProblemKind.SYNONYM_TAKEN, "en:salt", at)),
            SendResult.Rejected("Falta el nombre") to (ChangeState.REJECTED to Problem(ProblemKind.REJECTED, "Falta el nombre", at)),
            SendResult.Failed(ProblemKind.SERVER) to (ChangeState.PENDING to Problem(ProblemKind.SERVER, "", at)),
        ).forEach { (result, expected) ->
            val after = change.after(result, at)
            assertEquals(expected, after?.state to after?.problem, "$result")
            assertEquals(change, after?.copy(state = ChangeState.PENDING, problem = null), "$result")
        }
    }

    @Test
    fun `reintentar quita el rechazo, pero no decide un conflicto`() {
        val change = queue(Change.VersionAdded(bread, 1)).single()
        assertEquals(change, change.after(SendResult.Rejected("x"), at)?.retried())
        assertEquals(change, change.after(SendResult.Failed(ProblemKind.NETWORK), at)?.retried())
        val conflict = change.after(SendResult.NewerVersion(2), at)
        assertEquals(conflict, conflict?.retried())
    }
}
