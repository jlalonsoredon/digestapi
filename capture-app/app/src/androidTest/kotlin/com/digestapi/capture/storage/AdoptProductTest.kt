package com.digestapi.capture.storage

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.Conflict
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.domain.doubts
import com.digestapi.capture.sync.FakeServer
import com.digestapi.capture.sync.add
import com.digestapi.capture.ui.drawLabel
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Historia 4, criterios 4, 6 y 7. */
class AdoptProductTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-traer")
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t\nen:soya\t1\tSoja\tSOY")
    private val at = Instant.ofEpochMilli(5_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val server = FakeServer()
    private lateinit var photos: PhotoStore
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var synonyms: SynonymStore
    private lateinit var outgoing: OutgoingStore

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        photos = PhotoStore(folder)
        context.deleteDatabase("traer.db")
        database = CaptureDatabase.open(context, "traer.db")
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
        synonyms = SynonymStore(database)
        outgoing = OutgoingStore(database)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase("traer.db")
    }

    private fun fetch(sha256: String) = server.stored[sha256] ?: throw IOException("sin red")
    private fun files() = folder.list().orEmpty().toSet()
    private suspend fun waiting() = outgoing.changes.first().map { it.change }
    private fun Product.withoutFiles() = copy(versions = versions.map { v -> v.withPhotos(v.photos.map { VersionPhoto("", it.sha256) }) })

    private suspend fun draft(barcode: Barcode, name: String, text: String = "sal") =
        Draft.start(barcode, DraftPhoto(photos.newFile().also { drawLabel(it) }.name, CropArea.FULL), Instant.EPOCH).named(name, "").editText(text)
            .also { drafts.save(it) }

    private suspend fun approve(barcode: Barcode, name: String, text: String = "sal") {
        val known = table.withSynonyms(synonyms.synonyms.first())
        val ready = draft(barcode, name, text).confirm(Step.TEXT).confirmList(known).answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK)))
            .confirm(Step.CONTAINS).answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)
        drafts.save(ready)
        products.approve(ready, "Ana", at, "t", ready.doubts(known))
    }

    @Test
    fun seTraeEnteroConSusFotosYSinNadaQueEnviar() = runBlocking {
        val found = server.add(bread, "sal", "agua, sal", withdrawal = Withdrawal(at, "x"))
        products.adopt(found, ::fetch) { it.keepServer() }
        val saved = checkNotNull(products.find(bread))
        assertEquals(found.product, saved.withoutFiles())
        assertEquals(emptyList(), waiting())
        saved.versions.flatMap { it.photos }.forEach { assertEquals(server.stored[it.sha256]?.toList(), photos.file(it.file).readBytes().toList()) }
        assertEquals(2, files().size)
    }

    @Test
    fun siUnaFotoFaltaOLlegaMalNoSeGuardaNada() = runBlocking {
        val found = server.add(bread, "sal", "agua, sal")
        val last = found.product.versions.last().photos.single().sha256
        listOf<(String) -> ByteArray>(
            { if (it == last) throw IOException("sin red") else fetch(it) },
            { if (it == last) byteArrayOf(1) else fetch(it) },
        ).forEach { broken ->
            assertFailsWith<IOException> { products.adopt(found, broken) { it.keepServer() } }
            assertNull(products.find(bread))
            assertEquals(emptySet(), files())
        }
    }

    @Test
    fun enviarLaMiaLaPoneDetrasConSuMotivoYSuFoto() = runBlocking {
        approve(soup, "Otro")
        approve(bread, "Mía")
        val mine = products.versions(bread).single()
        val id = outgoing.changes.first().last().id
        outgoing.finish(id, SendResult.NewerVersion(2), at)
        val found = server.add(bread, "sal", "agua, sal")
        products.adopt(found, ::fetch) { it.sendAsNew(Reason.ERROR_FIXED) }
        val versions = products.versions(bread)
        assertEquals(listOf("Sopa", "Sopa", "Mía"), versions.map { it.name })
        assertEquals(Reason.ERROR_FIXED, versions.last().reason)
        assertEquals(mine.photos, versions.last().photos)
        assertEquals(listOf<Change>(Change.VersionAdded(soup, 1), Change.VersionAdded(bread, 3)), waiting())
        val item = outgoing.changes.first().last()
        assertEquals(null, item.problem)
        assertEquals(false, item.id == id)
        assertEquals(4, files().size)
    }

    @Test
    fun loDadoPorBuenoYLasRevisionesSiguenASuVersion() = runBlocking {
        synonyms.save(Synonym("Raro", "en:soya", at), table)
        approve(bread, "Mía", "sal, raro")
        val check = AllergenCheck(bread, 1, Allergen.EGG, "raro", "Ana", at.plusMillis(5))
        synonyms.confirm(listOf(check))
        val theirs = AllergenCheck(bread, 1, Allergen.SOY, "raro", "Bea", at)
        val unknown = theirs.copy(synonym = "no está aquí")
        val found = server.add(bread, "sal, raro").copy(checks = listOf(theirs, unknown))
        products.adopt(found, ::fetch) { it.sendAsNew(Reason.LABEL_CHANGED) }
        assertEquals(listOf(AllergenCheck(bread, 2, Allergen.SOY, "raro", "Ana", at)), outgoing.version(bread, 2)?.accepted)
        assertEquals(setOf(theirs, check.copy(version = 2), check.copy(version = 2, allergen = Allergen.SOY, at = at)), synonyms.checks.first().toSet())
        assertEquals(Change.Checked(check.copy(version = 2)), waiting().last())
    }

    @Test
    fun noEnviarlaBorraLaMiaConSusFotosYSuCola() = runBlocking {
        approve(bread, "Mía")
        products.withdraw(bread, "x", at)
        outgoing.finish(outgoing.changes.first().first().id, SendResult.NewerVersion(1), at)
        val old = files()
        val found = server.add(bread, "sal")
        products.adopt(found, ::fetch) { it.keepServer() }
        assertEquals(found.product, products.find(bread)?.withoutFiles())
        assertEquals(emptyList(), waiting())
        assertEquals(1, files().size)
        assertEquals(emptySet(), files() intersect old)
    }

    @Test
    fun siFallaAlTraerloElConflictoSigueIgual() = runBlocking {
        approve(bread, "Mía")
        outgoing.finish(outgoing.changes.first().single().id, SendResult.ServerWithdrawn, at)
        val before = Triple(products.find(bread), outgoing.changes.first(), files())
        val found: ServerProduct = server.add(bread, "sal")
        assertFailsWith<IOException> { products.adopt(found, { throw IOException("sin red") }, resolve = Conflict::keepServer) }
        assertEquals(before, Triple(products.find(bread), outgoing.changes.first(), files()))
    }

    @Test
    fun unBorradorSigueConElMotivoElegidoYSusDatos() = runBlocking {
        val mine = draft(bread, "Mía")
        val found = server.add(bread, "sal", "agua, sal")
        products.adopt(found, ::fetch, Reason.ERROR_FIXED) { it.keepServer() }
        assertEquals(mine.continuing(2, Reason.ERROR_FIXED), drafts.find(bread))
        // Sin motivo elegido, y aunque llegue otra versión después, nunca se queda como primera.
        drafts.save(mine)
        products.adopt(server.add(bread, "sal", "agua, sal", "agua"), ::fetch) { it.keepServer() }
        assertEquals(mine.continuing(3, Reason.LABEL_CHANGED), drafts.find(bread))
    }

    @Test
    fun unSinonimoQueYaEraOtroSeResuelveDeLasDosFormas() = runBlocking {
        suspend fun conflict() {
            synonyms.save(Synonym("Raro", "en:soya", at), table)
            outgoing.finish(outgoing.changes.first().last().id, SendResult.SynonymTaken("en:salt"), at)
        }
        conflict()
        synonyms.sendMine("raro")
        assertEquals(listOf(Change.SynonymUndone("raro"), Change.SynonymSaved(Synonym("Raro", "en:soya", at))), waiting())
        assertEquals(listOf(null, null), outgoing.changes.first().map { it.problem })
        outgoing.changes.first().forEach { outgoing.finish(it.id, SendResult.Applied, at) }
        synonyms.undo("raro", table)
        outgoing.finish(outgoing.changes.first().single().id, SendResult.Applied, at)

        conflict()
        synonyms.keepServer("raro", "en:salt", table)
        assertEquals(emptyList(), waiting())
        assertEquals("en:salt", synonyms.synonyms.first().single().ingredientId)
    }

    @Test
    fun unFalloAnteriorNoCuentaComoConflicto() = runBlocking {
        synonyms.save(Synonym("Raro", "en:soya", at), table)
        outgoing.finish(outgoing.changes.first().single().id, SendResult.Failed(ProblemKind.NETWORK), at)
        val before = outgoing.changes.first()
        synonyms.sendMine("raro")
        synonyms.keepServer("raro", "en:salt", table)
        assertEquals(before, outgoing.changes.first())
    }
}
