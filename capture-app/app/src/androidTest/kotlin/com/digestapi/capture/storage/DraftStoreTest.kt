package com.digestapi.capture.storage

import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteException
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.Step
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DraftStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "prueba.db"
    private lateinit var database: CaptureDatabase
    private val store get() = DraftStore(database)

    private val area = CropArea(0.1f, 0.2f, 0.9f, 0.8f)
    private fun draft(code: String = "8412345678905", at: Long = 1_000) =
        Draft.start(Barcode.restore(code), DraftPhoto("a.jpg", area, blurry = true), Instant.ofEpochMilli(at))

    @BeforeTest
    fun open() {
        context.deleteDatabase(name)
        database = CaptureDatabase.open(context, name)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase(name)
    }

    @Test
    fun elBorradorSigueIgualAlVolverAAbrir() = runBlocking {
        val saved = draft().addPhoto(DraftPhoto("b.jpg", CropArea.FULL)).withReading("a.jpg", area, "relleno (LECHE), soja")
            .named("Galletas", "Marca")
            .confirm(Step.TEXT).confirm(Step.LIST)
            .answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.SOY))).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked)
        store.save(saved)
        database.close()
        database = CaptureDatabase.open(context, name)
        assertEquals(saved, store.find(saved.barcode))
    }

    @Test
    fun hayUnSoloBorradorPorCodigo() = runBlocking {
        store.save(draft())
        store.save(draft().editText("sal"))
        assertEquals(listOf("sal"), store.drafts.first().map { it.text })
    }

    @Test
    fun saleElMasRecientePrimero() = runBlocking {
        store.save(draft(at = 1))
        store.save(draft("96385074", at = 2))
        assertEquals(listOf("96385074", "8412345678905"), store.drafts.first().map { it.barcode.value })
    }

    @Test
    fun unCambioParteDeLoUltimoGuardado() = runBlocking {
        store.save(draft())
        store.update(draft().barcode) { it.editText("sal") }
        store.update(draft().barcode) { it.named("Pan", "") }
        assertEquals("sal" to "Pan", store.find(draft().barcode)?.let { it.text to it.name })
        assertNull(store.update(Barcode.restore("96385074")) { it })
    }

    @Test
    fun sinEspacioNoQuedaNadaAMedias() = runBlocking {
        store.save(draft())
        database.useWriterConnection { connection -> connection.usePrepared("PRAGMA max_page_count = 1") { it.step() } }
        assertFailsWith<SQLiteException> { store.save(draft().editText("sal ".repeat(200_000))) }
        assertEquals(draft(), store.find(draft().barcode))
    }
}
