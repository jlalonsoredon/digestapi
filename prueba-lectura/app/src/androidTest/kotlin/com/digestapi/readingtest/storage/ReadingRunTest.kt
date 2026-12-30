package com.digestapi.readingtest.storage

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.readingtest.readers.MlKitReader
import com.digestapi.readingtest.readers.PaddleReader
import com.digestapi.readingtest.readers.TesseractReader
import com.digestapi.readingtest.readers.TestImages
import com.digestapi.readingtest.readers.TextReader
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

class FakeReader(override val id: String, override val settings: String = "a", private val answer: () -> String) : TextReader {
    var reads = 0
    override val version = "1"
    override fun close() = Unit
    override fun read(image: Bitmap): String {
        reads++
        return answer()
    }
}

@RunWith(AndroidJUnit4::class)
class ReadingRunTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "prueba-lectura")
    private val store = LabelStore(root)

    @Before
    fun prepare() {
        root.deleteRecursively()
        File(root, "referencia").mkdirs()
        store.table.writeText("harina de maíz\t\nagua\t\n")
        listOf("01", "02").forEach { id ->
            store.photo(id).writeText("foto")
            store.text(id).writeText("INGREDIENTES: harina de maíz 6,4%, agua, leche\nCONTIENE: leche\nTRAZAS: no indica ninguno\n")
            store.saveCrop(id) { TestImages.image("plana").compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @After
    fun clean() {
        root.deleteRecursively()
    }

    @Test
    fun unLectorQueFallaNoParaLosDemas() {
        val good = FakeReader("bueno") { "harina de maíz 6,4%, agua, leche" }
        val progress = mutableListOf<Int>()
        readAll(store, listOf(FakeReader("roto") { error("se ha roto") }, FakeReader("vacio") { " \n" }, good)) { done, total ->
            assertEquals(6, total)
            progress += done
        }
        assertEquals((1..6).toList(), progress)
        assertNull(store.reading("roto", "01")!!.text)
        assertContains(store.reading("roto", "02")!!.error!!, "se ha roto")
        assertNull(store.reading("vacio", "01")!!.text)
        assertEquals("harina de maíz 6,4%, agua, leche", store.reading("bueno", "02")!!.text)
    }

    @Test
    fun alRepetirSoloLeeLoQueFalta() {
        val reader = FakeReader("a") { "agua" }
        store.saveReading(StoredReading("01", "a", "1", "a", "sal", null))
        repeat(2) { readAll(store, listOf(reader)) { _, _ -> } }
        assertEquals(1, reader.reads)
        assertEquals("sal", store.reading("a", "01")!!.text)
    }

    @Test
    fun noEmpiezaSiFaltaUnRecorte() {
        store.crop("02")!!.delete()
        assertFailsWith<IllegalStateException> { readAll(store, listOf(FakeReader("a") { "agua" })) { _, _ -> } }
        assertFalse(store.readingStarted())
    }

    @Test
    fun elInformeSaleIgualAlRepetirlo() {
        assertFailsWith<IllegalStateException> { buildReport(store, listOf("a")) }
        readAll(store, listOf(FakeReader("a") { "harina de maíz 6,4%, agua, leche" })) { _, _ -> }
        val first = buildReport(store, listOf("a"))
        assertContains(first, "| a | 2/2 | 6/6 | 100,00 % |")
        assertFalse("Aviso" in first)
        assertEquals(first, buildReport(store, listOf("a")))
        assertEquals(first, File(root, "informe.md").readText())
        assertContains(File(root, "informe.json").readText(), "\"lector\"")
    }

    @Test
    fun elInformeAvisaSiCambiaLaReferenciaOLosAjustes() {
        store.saveReading(StoredReading("01", "a", "1", "otros", "agua", null))
        readAll(store, listOf(FakeReader("a") { "agua" })) { _, _ -> }
        store.table.appendText("sal\t\n")
        val report = buildReport(store, listOf("a"))
        assertContains(report, "**Aviso:** Han cambiado")
        assertContains(report, "**Aviso:** «a»")
    }

    @Test
    fun losTresLectoresLeenElMismoRecorte() {
        val readers = listOf(PaddleReader(context), TesseractReader(context), MlKitReader())
        readAll(store, readers) { _, _ -> }
        readers.forEach { reader ->
            reader.close()
            assertContains(store.reading(reader.id, "01")!!.text!!, "6,4%")
        }
    }
}
