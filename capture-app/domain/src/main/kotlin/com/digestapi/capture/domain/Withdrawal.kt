package com.digestapi.capture.domain

import java.time.Instant

/** Cuándo y por qué se retiró un producto. */
data class Withdrawal(val at: Instant, val reason: String) {
    init {
        require(reason.isNotBlank()) { "Falta el motivo de la retirada" }
    }
}

/** Deja de contar como aprobado, sin tocar sus versiones. */
fun Product.withdraw(reason: String, at: Instant): Product {
    check(withdrawal == null) { "Ya está retirado" }
    return copy(withdrawal = Withdrawal(at, reason.trim()))
}

fun Product.recover(): Product {
    checkNotNull(withdrawal) { "No está retirado" }
    return copy(withdrawal = null)
}
