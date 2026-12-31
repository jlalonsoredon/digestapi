package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Historia 6: criterios 2 y 3. */
class WithdrawalTest {
    private val at = Instant.ofEpochMilli(5_000)
    private val product = Product(
        listOf(
            Version(
                Barcode.restore("8412345678905"), 1, "Pan", "", "sal", listOf(ListItem("sal", 0)), AllergenAnswer.Unchecked, AllergenAnswer.Unchecked,
                listOf(VersionPhoto("a.jpg", "00")), Reason.FIRST, "Ana", Instant.EPOCH, "t",
            ),
        ),
    )

    @Test
    fun `retirar guarda el motivo y la fecha y conserva las versiones`() {
        val withdrawn = product.withdraw("  Ya no se vende ", at)
        assertEquals(Withdrawal(at, "Ya no se vende"), withdrawn.withdrawal)
        assertEquals(product.versions, withdrawn.versions)
    }

    @Test
    fun `sin motivo no se retira`() {
        listOf("", "  ").forEach { assertFailsWith<IllegalArgumentException> { product.withdraw(it, at) } }
    }

    @Test
    fun `al recuperarlo vuelve a estar como antes`() {
        assertEquals(product, product.copy(withdrawal = Withdrawal(at, "Ya no se vende")).recover())
    }

    @Test
    fun `un retirado no se retira otra vez y uno aprobado no se recupera`() {
        assertFailsWith<IllegalStateException> { product.copy(withdrawal = Withdrawal(at, "Uno")).withdraw("Otro", at) }
        assertFailsWith<IllegalStateException> { product.recover() }
    }
}
