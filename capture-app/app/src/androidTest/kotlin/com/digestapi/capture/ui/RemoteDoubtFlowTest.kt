package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.SyncServices
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.sync.FakeServer
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.sync.ServerKey
import com.digestapi.capture.sync.TableDownload
import com.digestapi.capture.sync.add
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Historia 5, criterios 3, 4 y 6. */
@OptIn(ExperimentalTestApi::class)
class RemoteDoubtFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-dudas")
    private val barcode = Barcode.restore("8412345678905")
    private val server = FakeServer()
    private lateinit var database: CaptureDatabase
    private lateinit var products: ProductStore
    private lateinit var photos: PhotoStore
    private lateinit var sync: SyncServices
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("dudas.db")
        database = CaptureDatabase.open(context, "dudas.db")
        photos = PhotoStore(folder)
        products = ProductStore(database, photos)
        sync = fakeSync(database, photos, server)
        runBlocking { sync.keys.save(checkNotNull(ServerKey.parse("dgc_inventada-para-la-prueba-4f2a")), Instant.now()) }
        server.add(barcode, "sal, raro", name = "Batido")
        server.synonyms = listOf(Synonym("Raro", "en:soya-lecithin", Instant.EPOCH))
        server.doubts = listOf(RemoteDoubt(barcode, "Batido", setOf(Allergen.SOY)))
    }

    @AfterTest
    fun close() {
        model?.stop()
        runBlocking { sync.keys.clear() }
        database.close()
        context.deleteDatabase("dudas.db")
    }

    private fun start() {
        val services = CaptureServices(
            DraftStore(database), products, BackupStore(database, photos), SynonymStore(database), photos, null, FakeCameras(), FakeOff(), sync,
        ) { smallTable() }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent { WithoutKeyboard { CaptureTheme { CaptureApp(started, services) } } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun waiting() = runBlocking { sync.outgoing.changes.first() }.map { it.change }

    @Test
    fun saleEnElInicioSeAbreConSuFotoYSeConfirma() {
        start()
        waitFor("Tienes 1 producto por revisar")
        waitFor("Por revisar: soja")
        assertNull(runBlocking { products.find(barcode) })
        press("Batido")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Ampliar la foto"), 5_000)
        press("Está bien así")
        press("Confirmar así")
        waitFor("¿Quién lo revisa?")
    }

    @Test
    fun seCorrigeConUnaVersionNueva() {
        start()
        press("Batido")
        press("Corrijo un error")
        waitFor("Texto, tal como está en la etiqueta")
        assertEquals(1, runBlocking { DraftStore(database).find(barcode) }?.baseVersion)
    }

    @Test
    fun confirmadoDejaDeSalirYSeEnvia() {
        runBlocking { products.rename("Ana") }
        start()
        press("Batido")
        press("Está bien así")
        press("Confirmar así")
        waitFor("No tienes productos por revisar")
        assertEquals(Allergen.SOY, (waiting().single() as Change.Checked).check.allergen)
    }

    @Test
    fun sinConexionSeDiceYSePuedeRepetir() {
        start()
        waitFor("Batido")
        server.lookupReply = Reply.Failed(ProblemKind.NETWORK)
        press("Batido")
        waitFor("No se ha podido traer de la base")
        assertNull(runBlocking { products.find(barcode) })
        server.lookupReply = null
        press("Probar otra vez")
        waitFor("Está bien así")
    }

    @Test
    fun elQueEstaEnElMovilSaleUnaSolaVez() {
        runBlocking { products.adopt(assertNotNull(server.products[barcode]), { server.stored.getValue(it) }) { it.keepServer() } }
        start()
        waitFor("Por revisar: soja")
        waitFor("Tienes 1 producto por revisar")
    }

    @Test
    fun laTablaNuevaSeUsaYSuFechaSaleEnAjustes() {
        server.tableReply = Reply.Ok(TableDownload("#version\t2\nen:salt\t1\tSal\t\nen:soya-lecithin\t1\tLecitina de soja\tSOY", "\"2\""))
        start()
        press("Ajustes")
        waitFor("Actualizada hoy")
        waitFor("2 ingredientes")
    }
}
