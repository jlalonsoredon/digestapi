package com.digestapi.capture.reading

import android.graphics.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class LabelReaderTest {
    private val photo = object : LabelPhoto {
        override fun bitmap(): Bitmap = error("En estas pruebas no hace falta la imagen")
    }

    private fun reader(answer: () -> LabelReading) = object : LabelReader {
        override suspend fun read(photo: LabelPhoto) = answer()
    }

    @Test
    fun `sin lector no hay texto`() = runBlocking { assertNull((null as LabelReader?).textOf(photo)) }

    @Test
    fun `une palabras y líneas en su orden, con posición o sin ella`() = runBlocking {
        val reading = LabelReading(
            listOf(
                ReadLine(listOf(ReadWord("harina"), ReadWord("de", WordBox(1, 2, 3, 4)))),
                ReadLine(listOf(ReadWord("TRIGO"))),
            ),
        )
        assertEquals("harina de\nTRIGO", reader { reading }.textOf(photo))
    }

    @Test
    fun `un lector que falla o no encuentra nada es como si no hubiera lector`() = runBlocking {
        assertNull(reader { error("fallo") }.textOf(photo))
        assertNull(reader { throw OutOfMemoryError() }.textOf(photo))
        assertNull(reader { LabelReading(emptyList()) }.textOf(photo))
        assertNull(reader { LabelReading(listOf(ReadLine(listOf(ReadWord(" "))))) }.textOf(photo))
    }

    @Test
    fun `cerrar la pantalla no cuenta como un fallo de lectura`() {
        assertFailsWith<CancellationException> { runBlocking { reader { throw CancellationException() }.textOf(photo) } }
    }
}
