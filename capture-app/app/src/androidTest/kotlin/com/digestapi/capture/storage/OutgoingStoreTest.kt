package com.digestapi.capture.storage

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Backup
import com.digestapi.capture.domain.BackupFormat
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.ChangeState
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.domain.doubts
import com.digestapi.capture.ui.drawLabel
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** RF-001 y RF-002: cada cosa aprobada apunta su envío en la misma operación. */
class OutgoingStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-cola")
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t\nen:soya\t1\tSoja\tSOY")
    private val at = Instant.ofEpochMilli(5_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val rare = Synonym("Raro (2 %)", "en:soya", at)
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
        context.deleteDatabase("cola.db")
        database = CaptureDatabase.open(context, "cola.db")
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
        synonyms = SynonymStore(database)
        outgoing = OutgoingStore(database)
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase("cola.db")
    }

    private suspend fun draft(barcode: Barcode, text: String = "sal, raro") =
        Draft.start(barcode, DraftPhoto(photos.newFile().also { drawLabel(it) }.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText(text)
            .reviewed()

    private suspend fun Draft.reviewed() = confirm(Step.TEXT).confirmList(table).answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK)))
        .confirm(Step.CONTAINS).answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { drafts.save(it) }

    private suspend fun approve(draft: Draft) = products.approve(draft, "Ana", at, "t", draft.doubts(table.withSynonyms(synonyms.synonyms.first())))

    private suspend fun queued() = outgoing.changes.first()
    private suspend fun changes() = queued().map { it.change }

    @Test
    fun aprobarApuntaLaVersionYLosBorradoresNunca() = runBlocking {
        val draft = draft(bread)
        assertEquals(emptyList(), queued())
        approve(draft)
        assertEquals(listOf<Change>(Change.VersionAdded(bread, 1)), changes())
        val item = queued().single()
        assertTrue(item.id.length >= 32)
        assertEquals(ChangeState.PENDING to null, item.state to item.problem)
    }

    @Test
    fun siLaAprobacionFallaNoSeApuntaNada() = runBlocking {
        val draft = draft(bread)
        drafts.update(bread) { it.named("Otro", "") }
        assertFailsWith<IllegalStateException> { approve(draft) }
        assertEquals(emptyList(), queued())
    }

    @Test
    fun retirarRecuperarYAprobarUnoRetiradoVanEnOrden() = runBlocking {
        approve(draft(bread))
        products.withdraw(bread, " Ya no se vende ", at)
        products.recover(bread)
        products.withdraw(bread, "Otra vez", at)
        approve(products.correct(products.versions(bread).last(), at).reviewed())
        assertEquals(
            listOf(
                Change.VersionAdded(bread, 1), Change.Withdrawn(bread, Withdrawal(at, "Ya no se vende")), Change.Recovered(bread),
                Change.Withdrawn(bread, Withdrawal(at, "Otra vez")), Change.Recovered(bread), Change.VersionAdded(bread, 2),
            ),
            changes(),
        )
        assertEquals(6, queued().map { it.id }.toSet().size)
    }

    @Test
    fun retirarAlgoQueNoEstaNoApuntaNada() = runBlocking {
        products.withdraw(bread, "x", at)
        products.recover(bread)
        assertEquals(emptyList(), queued())
    }

    @Test
    fun losSinonimosYLasRevisionesTambien() = runBlocking {
        approve(draft(bread))
        synonyms.save(rare, table)
        // Ya se reconoce: no cambia nada, así que no hay nada que enviar.
        synonyms.save(Synonym("raro", "en:salt", at), table)
        val check = AllergenCheck(bread, 1, Allergen.SOY, "raro", "Ana", at.plusMillis(1))
        synonyms.confirm(listOf(check))
        synonyms.confirm(listOf(check))
        synonyms.undo("raro", table)
        synonyms.undo("raro", table)
        assertEquals(
            listOf(Change.VersionAdded(bread, 1), Change.SynonymSaved(rare), Change.Checked(check), Change.SynonymUndone("raro")), changes(),
        )
    }

    @Test
    fun sustituirUnSinonimoSinIngredienteLoDeshaceAntes() = runBlocking {
        synonyms.save(rare, table)
        val without = IngredientTable.parse("#version\tt2\nen:salt\t1\tSal\t")
        val other = Synonym("Raro", "en:salt", at)
        synonyms.save(other, without)
        assertEquals(listOf(Change.SynonymSaved(rare), Change.SynonymUndone("raro"), Change.SynonymSaved(other)), changes())
    }

    @Test
    fun loQueSeDioPorBuenoAlAprobarVaConLaVersion() = runBlocking {
        synonyms.save(rare, table)
        approve(draft(bread))
        assertEquals(listOf(Change.SynonymSaved(rare), Change.VersionAdded(bread, 1)), changes())
        val content = checkNotNull(outgoing.version(bread, 1))
        assertEquals(products.versions(bread).single(), content.version)
        assertEquals(listOf(AllergenCheck(bread, 1, Allergen.SOY, "raro", "Ana", at)), content.accepted)
        synonyms.confirm(listOf(AllergenCheck(bread, 1, Allergen.EGG, "raro", "Ana", at.plusMillis(1))))
        assertEquals(1, outgoing.version(bread, 1)?.accepted?.size)
    }

    @Test
    fun recuperarUnaCopiaApuntaSoloLoQueAnade() = runBlocking {
        approve(draft(bread))
        approve(draft(soup))
        products.withdraw(soup, "x", at)
        synonyms.save(rare, table)
        synonyms.confirm(listOf(AllergenCheck(soup, 1, Allergen.SOY, "raro", "Ana", at.plusMillis(1))))
        val all = products.approved.first()
        val bytes = ByteArrayOutputStream().also { out ->
            BackupFormat.write(out, Backup(at, all, listOf(rare), synonyms.checks.first()), table) { photos.file(it.file).inputStream() }
        }.toByteArray()

        database.close()
        context.deleteDatabase("cola.db")
        open()
        approve(draft(bread))
        queued().forEach { outgoing.finish(it.id, SendResult.Applied, at) }
        val restored = BackupStore(database, photos).restore(
            object : BackupFile {
                override fun output() = error("solo se lee")
                override fun input() = bytes.inputStream()
                override fun discard() = Unit
            },
            at, table,
        )
        assertEquals(1, restored.added)
        assertEquals(
            listOf(
                Change.SynonymSaved(rare), Change.VersionAdded(soup, 1), Change.Withdrawn(soup, Withdrawal(at, "x")),
                Change.Checked(AllergenCheck(soup, 1, Allergen.SOY, "raro", "Ana", at.plusMillis(1))),
            ),
            changes(),
        )
    }

    @Test
    fun elResultadoQuedaGuardadoYSePuedeReintentar() = runBlocking {
        approve(draft(bread))
        approve(draft(soup))
        val (first, second) = queued()
        outgoing.finish(first.id, SendResult.Rejected("Falta el nombre"), at)
        outgoing.finish(second.id, SendResult.Failed(ProblemKind.SERVER), at)
        assertEquals(listOf(ChangeState.REJECTED, ChangeState.PENDING), queued().map { it.state })
        assertEquals(listOf("Falta el nombre", ""), queued().map { it.problem?.detail })
        outgoing.retry()
        assertEquals(listOf(first, second), queued())

        outgoing.finish(first.id, SendResult.Applied, at)
        outgoing.finish(first.id, SendResult.Failed(ProblemKind.SERVER), at)
        assertEquals(listOf(second), queued())
        products.withdraw(bread, "x", at)
        assertTrue(queued().last().position > second.position)
    }

    @Test
    fun elAjusteDeWifiEmpiezaApagadoYSeGuarda() = runBlocking {
        assertEquals(false, outgoing.wifiOnly.first())
        outgoing.setWifiOnly(true)
        assertEquals(true, outgoing.wifiOnly.first())
        outgoing.setWifiOnly(false)
        assertEquals(false, outgoing.wifiOnly.first())
    }
}
