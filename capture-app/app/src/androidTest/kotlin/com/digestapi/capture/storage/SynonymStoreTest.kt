package com.digestapi.capture.storage

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.domain.doubts
import com.digestapi.capture.ui.drawLabel
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class SynonymStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val photos = PhotoStore(File(context.cacheDir, "fotos-sinonimos").also { it.deleteRecursively() })
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t\nen:soya\t1\tSoja\tSOY")
    private val at = Instant.ofEpochMilli(5_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val cake = Barcode.restore("5901234123457")
    private val rare = Synonym("Raro", "en:soya", at)
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var synonyms: SynonymStore

    @BeforeTest
    fun open() {
        context.deleteDatabase("sinonimos.db")
        database = CaptureDatabase.open(context, "sinonimos.db")
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
        synonyms = SynonymStore(database)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase("sinonimos.db")
    }

    private suspend fun reviewed(barcode: Barcode, text: String): Draft {
        val file = photos.newFile().also { drawLabel(it) }
        return Draft.start(barcode, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText(text).confirm(Step.TEXT)
            .confirmList(table).answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK))).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { drafts.save(it) }
    }

    @Test
    fun guardarloCambiaSoloLosBorradoresQueLoLlevan() = runBlocking {
        val with = reviewed(bread, "sal, raro")
        val without = reviewed(soup, "sal")
        assertEquals(true, synonyms.save(rare, table))
        assertEquals(listOf(rare), synonyms.synonyms.first())
        val changed = checkNotNull(drafts.find(bread))
        assertEquals(setOf(Step.TEXT), changed.confirmed)
        assertEquals(null to null, changed.contains to changed.traces)
        assertEquals(with.photos to with.items, changed.photos to changed.items)
        assertEquals(without, drafts.find(soup))
    }

    @Test
    fun deshacerloTieneElMismoEfecto() = runBlocking {
        synonyms.save(rare, table)
        val linked = table.withSynonyms(listOf(rare))
        val file = photos.newFile().also { drawLabel(it) }
        drafts.save(
            Draft.start(bread, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText("raro").confirm(Step.TEXT).confirmList(linked),
        )
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.SOY)), drafts.find(bread)?.contains)
        synonyms.undo("raro", table)
        assertEquals(emptyList(), synonyms.synonyms.first())
        assertEquals(setOf(Step.TEXT) to null, drafts.find(bread)?.let { it.confirmed to it.contains })
    }

    @Test
    fun noSustituyeUnNombreQueYaSeReconoce() = runBlocking {
        assertEquals(false, synonyms.save(Synonym("SAL", "en:soya", at), table))
        synonyms.save(rare, table)
        assertEquals(false, synonyms.save(Synonym("raro", "en:salt", at), table))
        assertEquals(listOf(rare), synonyms.synonyms.first())
    }

    @Test
    fun loAprobadoNoCambia() = runBlocking {
        val version = products.approve(reviewed(bread, "sal, raro"), "Ana", at, "t")
        synonyms.save(rare, table)
        assertEquals(listOf(version), products.versions(bread))
        val linked = table.withSynonyms(synonyms.synonyms.first())
        assertEquals(1, version.doubts(linked, synonyms.checks.first()).size)
        synonyms.undo("raro", table)
        assertEquals(listOf(version), products.versions(bread))
    }

    @Test
    fun alAprobarSinMarcarloQuedaRevisado() = runBlocking {
        synonyms.save(rare, table)
        val linked = table.withSynonyms(listOf(rare))
        val draft = reviewed(bread, "raro")
        val version = products.approve(draft, "Ana", at, "t", draft.doubts(linked))
        assertEquals(listOf(AllergenCheck(bread, 1, Allergen.SOY, "raro", "Ana", at)), synonyms.checks.first())
        assertEquals(emptyList(), version.doubts(linked, synonyms.checks.first()))
    }

    @Test
    fun deshacerloBorraSusRevisiones() = runBlocking {
        products.approve(reviewed(bread, "raro"), "Ana", at, "t")
        synonyms.save(rare, table)
        val check = AllergenCheck(bread, 1, Allergen.SOY, "raro", "Ana", at)
        synonyms.confirm(listOf(check))
        synonyms.confirm(listOf(check))
        assertEquals(listOf(check), synonyms.checks.first())
        synonyms.undo("raro", table)
        assertEquals(emptyList(), synonyms.checks.first())
    }

    @Test
    fun losProductosSalenConTodasSusVersiones() = runBlocking {
        val first = products.approve(reviewed(cake, "sal"), "Ana", at, "t")
        assertEquals(listOf(listOf(first)), products.approved.first().map { it.versions })
    }
}
