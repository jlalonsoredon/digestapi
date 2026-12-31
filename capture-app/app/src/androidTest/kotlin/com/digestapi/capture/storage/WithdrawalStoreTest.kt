package com.digestapi.capture.storage

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.ui.drawLabel
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class WithdrawalStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-retirada")
    private val photos = PhotoStore(folder.also { it.deleteRecursively() })
    private val at = Instant.ofEpochMilli(5_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore

    @BeforeTest
    fun open() {
        context.deleteDatabase("retirada.db")
        database = CaptureDatabase.open(context, "retirada.db")
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase("retirada.db")
    }

    private suspend fun draft(barcode: Barcode): Draft {
        val file = photos.newFile().also { drawLabel(it) }
        return Draft.start(barcode, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText("sal").also { drafts.save(it) }
    }

    private suspend fun approve(draft: Draft): Version {
        val ready = draft.confirm(Step.TEXT).confirm(Step.LIST).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { drafts.save(it) }
        return products.approve(ready, "Ana", at, "t")
    }

    @Test
    fun borrarUnBorradorDevuelveLoQueHabia() = runBlocking {
        val draft = draft(bread)
        val other = draft(soup)
        assertEquals(draft, drafts.delete(bread))
        assertNull(drafts.find(bread))
        assertEquals(other, drafts.find(soup))
        assertNull(drafts.delete(bread))
        assertEquals(other.photos.map { it.file }.toSet(), drafts.photoFiles())
    }

    @Test
    fun borrarUnaVersionNuevaNoCambiaLaAnterior() = runBlocking {
        val version = approve(draft(bread))
        val fixing = products.correct(version, at)
        drafts.delete(bread)
        fixing.photos.forEach { photos.delete(it.file) }
        assertNull(drafts.find(bread))
        assertEquals(listOf(version), products.versions(bread))
        assertEquals(version.photos.map { it.file }.toSet(), folder.list().orEmpty().toSet())
    }

    @Test
    fun retirarDejaDeContarloYConservaVersionesYFotos() = runBlocking {
        val version = approve(draft(bread))
        approve(draft(soup))
        val files = folder.list().orEmpty().toSet()
        val withdrawn = products.withdraw(bread, "Ya no se vende", at)
        assertEquals(Withdrawal(at, "Ya no se vende"), withdrawn?.withdrawal)
        assertEquals(withdrawn, products.find(bread))
        assertEquals(1, products.approvedCount.first())
        assertEquals(listOf(version), products.versions(bread))
        assertEquals(files, folder.list().orEmpty().toSet())
        assertNull(products.find(soup)?.withdrawal)
    }

    @Test
    fun recuperarLoDejaComoAntes() = runBlocking {
        approve(draft(bread))
        val before = products.find(bread)
        products.withdraw(bread, "Me equivoqué", at)
        assertEquals(before, products.recover(bread))
        assertEquals(before, products.find(bread))
        assertEquals(1, products.approvedCount.first())
    }

    @Test
    fun sinMotivoNoCambiaNada() = runBlocking {
        approve(draft(bread))
        assertFailsWith<IllegalArgumentException> { products.withdraw(bread, " ", at) }
        assertEquals(1, products.approvedCount.first())
    }

    @Test
    fun unProductoQueNoEstaNoSeRetira() = runBlocking {
        assertNull(products.find(bread))
        assertNull(products.withdraw(bread, "Motivo", at))
        assertNull(products.recover(bread))
    }

    @Test
    fun aprobarUnBorradorQueYaTeniaLoRecupera() = runBlocking {
        val version = approve(draft(bread))
        val fixing = products.correct(version, at)
        products.withdraw(bread, "Me equivoqué", at)
        assertEquals(2, approve(fixing).number)
        assertNull(products.find(bread)?.withdrawal)
        assertEquals(1, products.approvedCount.first())
    }
}
