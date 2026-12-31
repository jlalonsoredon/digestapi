package com.digestapi.capture.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteException
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class ApprovalStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "aprobar.db"
    private val folder = File(context.cacheDir, "fotos-aprobar")
    private val photos = PhotoStore(folder)
    private val barcode = Barcode.restore("8412345678905")
    private val at = Instant.ofEpochMilli(9_000)
    private lateinit var database: CaptureDatabase
    private val drafts get() = DraftStore(database)
    private fun products(photos: PhotoStore = this.photos) = ProductStore(database, photos)

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase(name)
        database = CaptureDatabase.open(context, name)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase(name)
    }

    private fun photo(): String {
        val file = photos.newFile()
        val image = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return file.name
    }

    private fun draft() = Draft.start(barcode, DraftPhoto(photo(), CropArea(0f, 0f, 0.5f, 1f)), Instant.EPOCH)
        .addPhoto(DraftPhoto(photo(), CropArea.FULL)).named("Galletas", "Marca").editText("relleno (leche), sal")
        .confirm(Step.TEXT).confirm(Step.LIST)
        .answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.GLUTEN))).confirm(Step.CONTAINS)
        .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)

    private suspend fun ProductStore.approve(draft: Draft) = approve(draft, "Ana", at, "tabla-1")

    @Test
    fun loAprobadoSigueIgualAlVolverAAbrir() = runBlocking {
        val draft = draft().also { drafts.save(it) }
        val approved = products().approve(draft)
        database.close()
        database = CaptureDatabase.open(context, name)
        assertEquals(listOf(approved), products().versions(barcode))
        assertEquals(1, approved.number)
        assertEquals(Reason.FIRST, approved.reason)
        assertEquals(listOf(ListItem("relleno", 0), ListItem("leche", 1), ListItem("sal", 0)), approved.items)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.GLUTEN)), approved.contains)
        assertEquals(AllergenAnswer.Unchecked, approved.traces)
        assertEquals("Ana" to at, approved.reviewer to approved.approvedAt)
        assertEquals(1, products().approvedCount.first())
        assertNull(drafts.find(barcode))
    }

    @Test
    fun quedanLosRecortesEnSuOrdenYSeBorranLasFotosEnteras() = runBlocking {
        val draft = draft().also { drafts.save(it) }
        val approved = products().approve(draft)
        assertEquals(approved.photos.map { it.file }.toSet(), folder.list().orEmpty().toSet())
        assertEquals(approved.photos.map { it.file }.toSet(), products().photoFiles())
        val widths = approved.photos.map { BitmapFactory.decodeFile(photos.file(it.file).path).width }
        assertEquals(listOf(200, 400), widths)
    }

    @Test
    fun siFallaUnaFotoNoSeApruebaNada() = runBlocking {
        val draft = draft().also { drafts.save(it) }
        var written = 0
        val failing = PhotoStore(folder) { file ->
            if (written++ == 0) file.outputStream() else object : OutputStream() {
                override fun write(b: Int) = throw IOException("Sin espacio")
            }
        }
        assertFailsWith<IOException> { products(failing).approve(draft) }
        assertUntouched(draft)
    }

    @Test
    fun siFallaLaBaseNoSeApruebaNada() = runBlocking {
        val long = draft().editText("sal ".repeat(200_000)).confirm(Step.TEXT).confirm(Step.LIST)
            .answerContains(AllergenAnswer.NoneStated).confirm(Step.CONTAINS).answerTraces(AllergenAnswer.NoneStated).confirm(Step.TRACES)
        drafts.save(long)
        database.useWriterConnection { connection -> connection.usePrepared("PRAGMA max_page_count = 1") { it.step() } }
        assertFailsWith<SQLiteException> { products().approve(long) }
        assertUntouched(long)
    }

    private suspend fun assertUntouched(draft: Draft) {
        assertEquals(draft, drafts.find(barcode))
        assertEquals(emptyList(), products().versions(barcode))
        assertEquals(0, products().approvedCount.first())
        assertEquals(draft.photos.map { it.file }.toSet(), folder.list().orEmpty().toSet())
    }

    @Test
    fun noSeApruebaAlgoDistintoDeLoGuardado() = runBlocking {
        val seen = draft()
        val changed = seen.editText("sal")
        drafts.save(changed)
        assertFailsWith<IllegalStateException> { products().approve(seen) }
        assertUntouched(changed)
    }

    @Test
    fun noSeApruebaUnBorradorIncompleto() = runBlocking {
        val incomplete = draft().named("", "")
        drafts.save(incomplete)
        assertFailsWith<IllegalStateException> { products().approve(incomplete) }
        assertUntouched(incomplete)
    }

    @Test
    fun unaVersionNuevaNoTocaLaAnterior() = runBlocking {
        val first = products().approve(draft().also { drafts.save(it) })
        val again = draft()
        val second = with(again) {
            Draft.restore(
                barcode, createdAt, Reason.LABEL_CHANGED, 1, photos, "Otro nombre", brand, text, textEdited, items, itemsEdited, contains,
                traces, confirmed, offStatus,
            )
        }
        drafts.save(second)
        assertEquals(2, products().approve(second).number)
        assertEquals(first, products().versions(barcode).first())
        assertEquals(1, products().approvedCount.first())
        assertTrue(first.photos.all { photos.file(it.file).exists() })
    }

    @Test
    fun elAliasSeGuardaYSePuedeCambiar() = runBlocking {
        assertNull(products().reviewer.first())
        products().rename(" Ana ")
        assertEquals("Ana", products().reviewer.first())
        val approved = products().approve(draft().also { drafts.save(it) })
        products().rename("Eva")
        assertEquals("Eva", products().reviewer.first())
        assertEquals("Ana", products().versions(approved.barcode).single().reviewer)
    }

    @Test
    fun corregirNoTocaLaVersionNiSusFotos() = runBlocking {
        val first = products().approve(draft().also { drafts.save(it) })
        val before = first.photos.associate { it.file to photos.file(it.file).readBytes().toList() }
        val fix = products().correct(first, at)
        assertEquals(fix, drafts.find(barcode))
        assertEquals(Reason.ERROR_FIXED, fix.reason)
        assertEquals(2, fix.photos.size)
        assertEquals(listOf(first), products().versions(barcode))
        val ready = fix.named("Bien escrito", "").confirm(Step.TEXT).confirm(Step.LIST).confirm(Step.CONTAINS).confirm(Step.TRACES)
        drafts.save(ready)
        val second = products().approve(ready)
        assertEquals(listOf(1 to "Galletas", 2 to "Bien escrito"), products().versions(barcode).map { it.number to it.name })
        assertEquals(first.photos.map { it.sha256 }, second.photos.map { it.sha256 })
        assertEquals(before, first.photos.associate { it.file to photos.file(it.file).readBytes().toList() })
        assertEquals((first.photos + second.photos).map { it.file }.toSet(), folder.list().orEmpty().toSet())
    }

    @Test
    fun corregirNoPisaUnBorradorQueYaExiste() = runBlocking {
        val first = products().approve(draft().also { drafts.save(it) })
        val fix = products().correct(first, at)
        val files = folder.list().orEmpty().toSet()
        assertFailsWith<IllegalStateException> { products().correct(first, at) }
        assertEquals(fix, drafts.find(barcode))
        assertEquals(files, folder.list().orEmpty().toSet())
    }

    @Test
    fun comprobarEnOpenFoodFactsMientrasSeApruebaNoLoImpide() = runBlocking {
        val seen = draft()
        drafts.save(seen.checkedInOff(OffStatus.ABSENT))
        assertEquals(1, products().approve(seen).number)
    }
}
