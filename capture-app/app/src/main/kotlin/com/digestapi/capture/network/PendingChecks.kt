package com.digestapi.capture.network

import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.OffStatus

/** Comprueba en Open Food Facts lo que se capturó sin conexión. Lo que falla se queda sin comprobar hasta la próxima vez. */
class PendingChecks(
    private val pending: suspend () -> List<Barcode>,
    private val lookup: OffLookup,
    private val save: suspend (Barcode, OffStatus) -> Unit,
    private val pause: suspend (Long) -> Unit,
) {
    suspend fun run() {
        val tried = mutableSetOf<Barcode>()
        while (true) {
            val next = pending().firstOrNull { it !in tried } ?: return
            if (tried.isNotEmpty()) pause(BETWEEN)
            tried += next
            lookup.lookup(next).status.takeIf { it != OffStatus.UNCHECKED }?.let { save(next, it) }
        }
    }

    private companion object {
        /** Doce por minuto, por debajo de las quince que admite el servidor. */
        const val BETWEEN = 5_000L
    }
}

val OffResult.status
    get() = when (this) {
        is OffResult.Present -> OffStatus.PRESENT
        OffResult.Absent -> OffStatus.ABSENT
        OffResult.Unknown -> OffStatus.UNCHECKED
    }
