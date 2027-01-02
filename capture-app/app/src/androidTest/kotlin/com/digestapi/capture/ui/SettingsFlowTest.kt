package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.SyncServices
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.FakeServer
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.sync.ServerKey
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Historia 6, criterios 1 a 3, e historia 1, criterios 1, 3, 4 y 7. */
@OptIn(ExperimentalTestApi::class)
class SettingsFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-ajustes")
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val text = "dgc_inventada-para-la-prueba-4f2a"
    private val server = FakeServer()
    private val connection = MutableStateFlow(Connection.WIFI)
    private val scheduled = mutableListOf<Boolean>()
    private lateinit var database: CaptureDatabase
    private lateinit var products: ProductStore
    private lateinit var synonyms: SynonymStore
    private lateinit var photos: PhotoStore
    private lateinit var sync: SyncServices
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("ajustes.db")
        database = CaptureDatabase.open(context, "ajustes.db")
        photos = PhotoStore(folder)
        products = ProductStore(database, photos)
        synonyms = SynonymStore(database)
        sync = fakeSync(database, photos, server, connection) { synchronized(scheduled) { scheduled += it } }
    }

    @AfterTest
    fun close() {
        model?.stop()
        runBlocking { sync.keys.clear() }
        database.close()
        context.deleteDatabase("ajustes.db")
    }

    private fun start() {
        val services = CaptureServices(
            DraftStore(database), products, BackupStore(database, photos), synonyms, photos, null, FakeCameras(), FakeOff(), sync,
        ) { smallTable() }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent { WithoutKeyboard { CaptureTheme { CaptureApp(started, services) } } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)
    private fun waitGone(text: String) = compose.waitUntilDoesNotExist(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun approve(barcode: Barcode, name: String) = runBlocking {
        val draft = Draft.start(barcode, DraftPhoto(photos.newFile().also { drawLabel(it) }.name, CropArea.FULL), Instant.EPOCH).named(name, "")
            .editText("sal").confirm(Step.TEXT).confirm(Step.LIST).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)
        DraftStore(database).save(draft)
        products.approve(draft, "Ana", Instant.ofEpochMilli(System.currentTimeMillis()), "t")
    }

    private fun saveKey() = runBlocking { sync.keys.save(checkNotNull(ServerKey.parse(text)), Instant.now()) }
    private fun send() = runBlocking { sync.sender.run() }

    private fun typeKey(value: String) {
        waitFor("Clave de escritura")
        compose.onNodeWithText("Clave de escritura").performTextReplacement(value)
        press("Comprobar y guardar")
    }

    @Test
    fun laClaveSeCompruebaSeGuardaYNoSeVuelveAEnsenar() {
        approve(bread, "Pan")
        start()
        waitFor("1 aprobado, pendiente de enviar")
        press("Ajustes")
        waitFor("Sin ella puedes capturar y aprobar")
        typeKey("$text\n")
        waitFor("La clave funciona")
        waitFor("Termina en 4f2a")
        compose.onNodeWithText(text, substring = true).assertDoesNotExist()
        compose.waitUntil(5_000) { scheduled.isNotEmpty() }
        assertEquals(text, runBlocking { sync.keys.read() }?.value)
        send()
        waitFor("Todo enviado")
        waitFor("1 producto en el servidor")
    }

    @Test
    fun unaClaveQueNoValeNoSeGuardaYDiceElMotivo() {
        start()
        press("Ajustes")
        typeKey("no es una clave")
        waitFor("Eso no es una clave")
        mapOf(
            Reply.KeyRefused to "El servidor no reconoce esa clave",
            Reply.WrongKeyType to "Esa es la clave de consulta",
            Reply.Failed(ProblemKind.NETWORK) to "No hay conexión con el servidor",
            Reply.Failed(ProblemKind.NO_ADDRESS) to "Esta instalación no tiene la dirección del servidor",
        ).forEach { (reply, message) ->
            server.keyReply = reply
            typeKey(text)
            waitFor(message)
        }
        assertEquals(KeyState.Missing, sync.keys.state.value)
    }

    @Test
    fun cambiarLaClaveConservaLaAnteriorSiLaNuevaNoVale() {
        saveKey()
        start()
        press("Ajustes")
        press("Cambiar")
        server.keyReply = Reply.KeyRefused
        typeKey("dgc_otra-inventada-para-probar-9999")
        waitFor("El servidor no reconoce esa clave")
        press("Cancelar")
        waitFor("Termina en 4f2a")
    }

    @Test
    fun losEnviosDicenQueFaltaPorQueYSePuedenReintentar() {
        saveKey()
        approve(bread, "Pan")
        approve(soup, "Sopa")
        runBlocking { synonyms.save(Synonym("Salecita", "en:salt", Instant.EPOCH), smallTable()) }
        server.results += listOf(SendResult.Rejected("Falta la marca"), SendResult.Failed(ProblemKind.NETWORK))
        send()
        start()
        waitFor("3 cambios sin enviar")
        press("3 cambios sin enviar")
        waitFor("No se ha podido enviar")
        waitFor("el servidor no lo acepta: Falta la marca")
        waitFor("sin conexión con el servidor. Se reintenta solo")
        waitFor("En espera")
        waitFor("«Salecita» es «Sal»")
        val before = scheduled.size
        compose.onNodeWithText("Reintentar ahora").performScrollTo().performClick()
        waitGone("No se ha podido enviar")
        compose.waitUntil(5_000) { scheduled.size > before }
        send()
        waitFor("2 productos enviados")
        waitFor("No queda nada por enviar")
    }

    @Test
    fun loQueNecesitaUnaDecisionSaleAparte() {
        saveKey()
        approve(bread, "Pan")
        server.results += SendResult.NewerVersion(3)
        send()
        start()
        waitFor("Uno necesita que decidas")
        press("1 cambio sin enviar")
        waitFor("Necesita que decidas")
        waitFor("El servidor ya tiene otra versión")
        compose.onNodeWithText("Reintentar ahora").assertDoesNotExist()
    }

    @Test
    fun soloConWifiDiceQueLaEspera() {
        saveKey()
        approve(bread, "Pan")
        connection.value = Connection.OTHER
        start()
        press("Ajustes")
        waitFor("Enviar solo con wifi")
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNode(isToggleable()).assertIsOn() }.isSuccess }
        assertEquals(true, runBlocking { sync.outgoing.wifiOnly.first() })
        compose.waitUntil(5_000) { scheduled.lastOrNull() == true }
        press("1 cambio sin enviar")
        waitFor("esperando wifi")
        connection.value = Connection.NONE
        waitFor("sin conexión")
        connection.value = Connection.WIFI
        waitGone("esperando wifi")
    }

    @Test
    fun conLaClaveAnuladaSeParaYPideOtra() {
        saveKey()
        approve(bread, "Pan")
        server.results += SendResult.KeyRefused
        send()
        start()
        waitFor("El servidor ya no acepta la clave")
        press("1 cambio sin enviar")
        waitFor("No se ha perdido nada")
        waitFor("Pan")
        press("Poner otra clave")
        typeKey("dgc_otra-inventada-para-probar-9999")
        waitFor("Termina en 9999")
        send()
        waitFor("Todo enviado")
    }

    @Test
    fun elAliasSeCambiaEnAjustes() {
        runBlocking { products.rename("Ana") }
        start()
        press("Ajustes")
        waitFor("Ana")
        compose.onNodeWithContentDescription("Cambiar: Revisa").performClick()
        waitFor("¿Quién lo revisa?")
        compose.onNodeWithText("Alias").performTextReplacement("Bea")
        press("Guardar")
        waitFor("Bea")
        assertEquals("Bea", runBlocking { products.reviewer.first() })
    }

    @Test
    fun losTextosDeLasFotosDicenAdondeVan() {
        val texts = listOf(com.digestapi.capture.R.string.permission_detail, com.digestapi.capture.R.string.permission_photo_detail).map(context::getString)
        texts.forEach {
            assertTrue("no salen del móvil" !in it && "No sale del móvil" !in it, it)
            assertTrue("servidor privado" in it && "Digestario no" in it, it)
        }
    }
}
