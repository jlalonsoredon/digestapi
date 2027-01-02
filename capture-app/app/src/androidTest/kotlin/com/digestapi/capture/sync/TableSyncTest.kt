package com.digestapi.capture.sync

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.OutgoingStore
import com.digestapi.capture.storage.SynonymStore
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Historia 5, criterios 5 y 6, y RF-008. */
class TableSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "tabla-servidor")
    private val path = File(folder, "tabla")
    private val at = Instant.ofEpochMilli(7_000)
    private val bread = Barcode.restore("8412345678905")
    private val old = IngredientTable.parse("#version\t1\nen:salt\t1\tSal\t")
    private val download = TableDownload("#version\t2\nen:salt\t1\tSal\t\nen:milk\t1\tLeche\tMILK\nen:milk\t0\tLacto\tMILK", "\"2\"")
    private val server = FakeServer()
    private lateinit var keys: KeyVault
    private lateinit var database: CaptureDatabase
    private lateinit var synonyms: SynonymStore
    private lateinit var sync: TableSync

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        folder.mkdirs()
        context.deleteDatabase("tabla.db")
        database = CaptureDatabase.open(context, "tabla.db")
        synonyms = SynonymStore(database)
        keys = KeyVault(File(folder, "clave-${UUID.randomUUID()}"), "prueba-tabla")
        runBlocking { keys.save(checkNotNull(ServerKey.parse("dgc_inventada-para-la-prueba-4f2a")), at) }
        sync = TableSync(server, keys, TableFile(path), synonyms) { at }
    }

    @AfterTest
    fun close() {
        runBlocking { keys.clear() }
        database.close()
        context.deleteDatabase("tabla.db")
    }

    private suspend fun saved() = synonyms.synonyms.first().associate { it.name to it.ingredientId }

    private suspend fun follow(table: IngredientTable): Boolean {
        sync.follow(sync.synonyms() ?: return false, table)
        return true
    }

    private suspend fun drafted(text: String) = Draft.start(bread, DraftPhoto("a.jpg", CropArea.FULL), at).named("Pan", "").editText(text)
        .confirm(Step.TEXT).confirmList(old).answerContains(AllergenAnswer.NoneStated).confirm(Step.CONTAINS).also { DraftStore(database).save(it) }

    @Test
    fun laDescargadaSeUsaSinConexion() = runBlocking {
        assertNull(TableFile(path).read())
        server.tableReply = Reply.Ok(download)
        val found = assertNotNull(sync.download(LoadedTable(old)))
        assertNull(TableFile(path).read())
        val used = sync.use(old, found)
        val read = assertNotNull(TableFile(path).read())
        listOf(used, read).forEach {
            assertEquals(listOf("2", "\"2\"", at, 2, "en:milk"), listOf(it.table.version, it.etag, it.updatedAt, it.table.size, it.table.recognize("lacto")?.id))
        }
        server.tableReply = Reply.Ok(null)
        assertNull(sync.download(read))
        assertEquals(listOf(null, "\"2\""), server.etags)
    }

    @Test
    fun unaDanadaNoSustituyeALaBuena() = runBlocking {
        sync.use(old, download)
        server.tableReply = Reply.Failed(ProblemKind.SERVER)
        assertNull(sync.download(LoadedTable(old)))
        assertEquals("2", TableFile(path).read()?.table?.version)
        path.writeText(path.readText().dropLast(6))
        assertNull(TableFile(path).read())
        path.writeText("")
        assertNull(TableFile(path).read())
    }

    @Test
    fun unBorradorQueCambiaSeRevisaOtraVezYElRestoNo() = runBlocking {
        val drafts = DraftStore(database)
        val same = drafted("sal")
        sync.use(old, download)
        assertEquals(same, drafts.find(bread))
        drafted("sal, lacto")
        sync.use(old, download)
        assertEquals(setOf(Step.TEXT), drafts.find(bread)?.confirmed)
    }

    @Test
    fun losSinonimosQuedanComoEnElServidorMenosLoQueFaltaPorEnviar() = runBlocking {
        val table = IngredientTable.parse(download.tsv)
        listOf("Borrado allí", "Cambiado allí", "Sin enviar").forEach { synonyms.save(Synonym(it, "en:salt", at), table) }
        val outgoing = OutgoingStore(database)
        outgoing.changes.first().take(2).forEach { outgoing.finish(it.id, SendResult.Applied, at) }
        server.synonyms = listOf(Synonym("Cambiado allí", "en:milk", at), Synonym("Nuevo", "en:milk", at))
        assertEquals(true, follow(table))
        assertEquals(mapOf("cambiado alli" to "en:milk", "nuevo" to "en:milk", "sin enviar" to "en:salt"), saved())
        assertEquals(1, outgoing.changes.first().size)
        // Lo deshecho aquí, y todavía no allí, no vuelve.
        synonyms.undo("nuevo", table)
        follow(table)
        assertEquals(setOf("cambiado alli", "sin enviar"), saved().keys)
    }

    @Test
    fun loQueCambiaMientrasContestaNoSePisa() = runBlocking {
        val table = IngredientTable.parse(download.tsv)
        val outgoing = OutgoingStore(database)
        server.synonyms = emptyList()
        server.whileAsking = {
            synonyms.save(Synonym("Recién puesto", "en:milk", at), table)
            outgoing.finish(outgoing.changes.first().single().id, SendResult.Applied, at)
        }
        follow(table)
        assertEquals(setOf("recien puesto"), saved().keys)
    }

    @Test
    fun siNoContestaNoSeBorraNinguno() = runBlocking {
        synonyms.save(Synonym("Raro", "en:salt", at), old)
        OutgoingStore(database).let { it.finish(it.changes.first().single().id, SendResult.Applied, at) }
        server.synonyms = null
        assertEquals(false, follow(old))
        keys.clear()
        server.synonyms = emptyList()
        assertEquals(false, follow(old))
        assertEquals(setOf("raro"), saved().keys)
    }

    @Test
    fun unSinonimoDelServidorCambiaLosBorradores() = runBlocking {
        val table = IngredientTable.parse(download.tsv)
        drafted("sal, raro")
        server.synonyms = listOf(Synonym("Raro", "en:milk", at))
        follow(table)
        assertEquals(setOf(Step.TEXT), DraftStore(database).find(bread)?.confirmed)
        assertEquals(setOf(Allergen.MILK), table.withSynonyms(synonyms.synonyms.first()).recognize("raro")?.allergens)
    }
}
