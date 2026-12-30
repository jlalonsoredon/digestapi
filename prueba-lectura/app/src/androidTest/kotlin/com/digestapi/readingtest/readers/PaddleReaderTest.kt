package com.digestapi.readingtest.readers

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** La adaptación da lo mismo que los pasos oficiales de PaddleOCR, también cuando se equivocan. */
@RunWith(AndroidJUnit4::class)
class PaddleReaderTest {
    private val reader = PaddleReader(InstrumentationRegistry.getInstrumentation().targetContext)

    @After
    fun close() = reader.close()

    @Test
    fun plana() = assertSameAsOfficial("plana")

    @Test
    fun pequena() = assertSameAsOfficial("pequena")

    @Test
    fun inclinada() = assertSameAsOfficial("inclinada")

    @Test
    fun oscura() = assertSameAsOfficial("oscura")

    @Test
    fun columnas() = assertSameAsOfficial("columnas")

    @Test
    fun borrosa() = assertSameAsOfficial("borrosa")

    @Test
    fun elTextoSonLasLineasEnOrden() = assertEquals(
        TestImages.reference("columnas").joinToString("\n") { it.text },
        reader.read(TestImages.image("columnas")),
    )

    @Test
    fun sinTextoDevuelveVacio() {
        assertEquals("", reader.read(TestImages.blank()))
        assertEquals("paddleocr", reader.id)
    }

    private fun assertSameAsOfficial(name: String) {
        val expected = TestImages.reference(name)
        val actual = reader.readLines(TestImages.image(name))
        assertEquals(expected.map { it.text }, actual.map { it.text })
        expected.zip(actual).forEach { (official, ours) ->
            val apart = official.box.zip(ours.box).maxOf { (a, b) -> abs(a - b) }
            assertTrue(apart <= 1, "$name: ${official.box} frente a ${ours.box}")
        }
    }
}
