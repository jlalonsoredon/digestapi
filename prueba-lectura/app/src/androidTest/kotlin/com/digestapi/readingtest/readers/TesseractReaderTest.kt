package com.digestapi.readingtest.readers

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TesseractReaderTest {
    private val reader = TesseractReader(InstrumentationRegistry.getInstrumentation().targetContext)

    @After
    fun close() = reader.close()

    @Test
    fun leeTodasLasLineas() {
        val text = reader.read(TestImages.image("plana"))
        listOf("6,4%", "azúcar", "corrector de acidez", "limón", "cacahuete").forEach { assertContains(text, it) }
        assertTrue(text.trim().lines().size >= 4, text)
    }

    @Test
    fun sirveParaVariasImagenes() {
        val first = reader.read(TestImages.image("plana"))
        reader.read(TestImages.image("columnas"))
        assertEquals(first, reader.read(TestImages.image("plana")))
        assertTrue(first.isNotBlank())
    }

    @Test
    fun sinTextoDevuelveVacio() {
        assertEquals("", reader.read(TestImages.blank()).trim())
        assertEquals("tesseract", reader.id)
        assertTrue(reader.version.isNotBlank() && reader.settings.isNotBlank())
    }
}
