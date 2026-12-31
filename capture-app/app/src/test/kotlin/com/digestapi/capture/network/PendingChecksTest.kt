package com.digestapi.capture.network

import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.OffStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class PendingChecksTest {
    private val codes = listOf("8412345678905", "96385074", "4006381333931").map(Barcode::restore)
    private val pending = codes.toMutableList()
    private val log = mutableListOf<String>()

    private fun checks(result: (Barcode) -> OffResult) = PendingChecks(
        pending = { pending.toList() },
        lookup = OffLookup { code -> result(code).also { log += "consulta ${code.value}" } },
        save = { code, status ->
            log += "$status"
            pending -= code
        },
        pause = { log += "espera $it" },
    )

    @Test
    fun `comprueba de uno en uno y con cinco segundos entre medias`() = runBlocking {
        checks { if (it == codes[0]) OffResult.Present("a", "b") else OffResult.Absent }.run()
        assertEquals(
            listOf(
                "consulta 8412345678905", "${OffStatus.PRESENT}", "espera 5000", "consulta 96385074", "${OffStatus.ABSENT}", "espera 5000",
                "consulta 4006381333931", "${OffStatus.ABSENT}",
            ),
            log,
        )
    }

    @Test
    fun `lo que no se puede comprobar se queda igual y no se repite en la misma vuelta`() = runBlocking {
        val checks = checks { if (it == codes[0]) OffResult.Unknown else OffResult.Absent }
        checks.run()
        assertEquals(listOf(codes[0]), pending)
        assertEquals(3, log.count { it.startsWith("consulta") })
        checks.run()
        assertEquals(4, log.count { it.startsWith("consulta") })
    }

    @Test
    fun `sin nada pendiente no consulta`() = runBlocking {
        pending.clear()
        checks { OffResult.Absent }.run()
        assertEquals(emptyList(), log)
    }

    @Test
    fun `incluye lo que se captura mientras tanto`() = runBlocking {
        val late = pending.removeAt(2)
        checks { if (it == codes[1]) pending += late; OffResult.Absent }.run()
        assertEquals(emptyList(), pending)
    }
}
