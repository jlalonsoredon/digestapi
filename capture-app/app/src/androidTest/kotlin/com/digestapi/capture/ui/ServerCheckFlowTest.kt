package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.SyncServices
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.BaseStatus
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.network.OffResult
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.sync.FakeServer
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.sync.ServerKey
import com.digestapi.capture.sync.add
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Historia 4, criterios 1 a 8. */
@OptIn(ExperimentalTestApi::class)
class ServerCheckFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-base")
    private val barcode = Barcode.restore("8412345678905")
    private val server = FakeServer()
    private val cameras = FakeCameras()
    private val off = FakeOff(OffResult.Absent)
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var photos: PhotoStore
    private lateinit var sync: SyncServices
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("base.db")
        database = CaptureDatabase.open(context, "base.db")
        photos = PhotoStore(folder)
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
        sync = fakeSync(database, photos, server)
        runBlocking { sync.keys.save(checkNotNull(ServerKey.parse("dgc_inventada-para-la-prueba-4f2a")), Instant.now()) }
    }

    @AfterTest
    fun close() {
        model?.stop()
        runBlocking { sync.keys.clear() }
        database.close()
        context.deleteDatabase("base.db")
    }

    private fun start() {
        val services =
            CaptureServices(drafts, products, BackupStore(database, photos), SynonymStore(database), photos, null, cameras, off, sync) { smallTable() }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent { WithoutKeyboard { CaptureTheme { CaptureApp(started, services) } } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun pressPart(text: String) {
        waitFor(text)
        compose.onNodeWithText(text, substring = true).performScrollTo().performClick()
    }

    private fun scan() {
        press("Escanear")
        waitFor("Escanea el código")
        compose.runOnIdle { cameras.scanned(barcode.value, false) }
    }

    private fun shoot() {
        waitFor("Fotografía los ingredientes")
        compose.onNodeWithContentDescription("Hacer la foto").performClick()
        press("Guardar borrador")
    }

    private fun saved() = runBlocking { drafts.find(barcode) }
    private fun local() = runBlocking { products.find(barcode) }
    private fun waiting() = runBlocking { sync.outgoing.changes.first() }.map { it.change }

    private fun draft() = runBlocking {
        Draft.start(barcode, DraftPhoto(photos.newFile().also { drawLabel(it) }.name, CropArea.FULL), Instant.EPOCH).named("Mía", "")
            .editText("agua, sal, huevo").also { drafts.save(it) }
    }

    private fun conflict(result: SendResult) = runBlocking {
        val ready = draft().confirm(Step.TEXT).confirm(Step.LIST).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { drafts.save(it) }
        products.approve(ready, "Ana", Instant.ofEpochMilli(System.currentTimeMillis()), "t")
        server.results += result
        sync.sender.run()
    }

    @Test
    fun openFoodFactsMandaSobreLaBase() {
        off.result = OffResult.Present("Crema", "sal")
        server.add(barcode, "sal")
        start()
        scan()
        waitFor("No hace falta que lo captures")
    }

    @Test
    fun siYaEstaNoHayQueHacerNadaYNoSeGuardaNada() {
        server.add(barcode, "caldo de pescado", "caldo de pescado, sal")
        start()
        scan()
        waitFor("Ya está en la base, no hay que hacer nada")
        waitFor("caldo de pescado, sal")
        waitFor("Versión 2 · revisada el 12 de noviembre de 2026")
        press("Escanear otro")
        waitFor("Escanea el código")
        assertNull(local())
        assertNull(saved())
        assertEquals(0, folder.list().orEmpty().size)
    }

    @Test
    fun siNoEstaEnNingunaSeCapturaYQuedaComprobado() {
        start()
        scan()
        shoot()
        waitFor("Tienes 1 producto")
        assertEquals(BaseStatus.ABSENT, saved()?.baseStatus)
        assertEquals(listOf(barcode.value), server.asked)
        compose.onNodeWithText("Sin comprobar en la base").assertDoesNotExist()
    }

    @Test
    fun corregirUnErrorParteDeLoQueTieneElServidor() {
        val found = server.add(barcode, "caldo de pescado", "caldo de pescado, sal")
        start()
        scan()
        pressPart("Corrijo un error")
        waitFor("Coincide con la foto")
        val draft = checkNotNull(saved())
        assertEquals(listOf("Sopa", "caldo de pescado, sal", "ERROR_FIXED", "2"), listOf(draft.name, draft.text, draft.reason.name, "${draft.baseVersion}"))
        val photo = photos.file(draft.photos.single().file).readBytes()
        assertEquals(server.stored[found.product.versions.last().photos.single().sha256]?.toList(), photo.toList())
        assertEquals(emptyList(), waiting())
    }

    @Test
    fun siHaCambiadoLaEtiquetaSeHaceOtraFoto() {
        server.add(barcode, "caldo de pescado")
        start()
        scan()
        pressPart("Ha cambiado la etiqueta")
        shoot()
        waitFor("Tienes 1 producto")
        assertEquals(Reason.LABEL_CHANGED to 1, saved()?.let { it.reason to it.baseVersion })
        assertEquals(1, local()?.versions?.size)
    }

    @Test
    fun siNoSePuedeTraerSeDiceYNoCambiaNada() {
        server.add(barcode, "caldo de pescado")
        server.stored.clear()
        start()
        scan()
        pressPart("Corrijo un error")
        waitFor("No se ha podido traer de la base")
        assertNull(local())
        assertNull(saved())
    }

    @Test
    fun sinConexionSeCapturaYSeCompruebaDespues() {
        server.lookupReply = Reply.Failed(ProblemKind.NETWORK)
        start()
        scan()
        shoot()
        waitFor("Sin comprobar en la base")
        assertEquals(BaseStatus.UNCHECKED, saved()?.baseStatus)
        server.lookupReply = null
        server.add(barcode, "caldo de pescado")
        compose.runOnIdle { model?.checkPending() }
        waitFor("Ya está en la base")
        assertEquals(BaseStatus.PRESENT, saved()?.baseStatus)
    }

    @Test
    fun noHaceFaltaEsperarAlServidor() {
        server.hold = CompletableDeferred()
        start()
        scan()
        press("Seguir sin esperar")
        waitFor("Fotografía los ingredientes")
    }

    @Test
    fun unBorradorQueYaEstabaSePuedeBorrar() {
        draft()
        server.add(barcode, "sal", "agua, sal")
        start()
        waitFor("Ya está en la base")
        press("Revisar")
        waitFor("Este borrador ya estaba en la base")
        waitFor("versión 2, revisada el 12 de noviembre de 2026")
        pressPart("Borrar el borrador")
        press("Borrar")
        waitFor("No tienes productos por revisar")
        assertNull(saved())
        assertNull(local())
    }

    @Test
    fun oSeguirComoVersionNuevaConSuMotivo() {
        draft()
        server.add(barcode, "sal", "agua, sal")
        start()
        waitFor("Ya está en la base")
        press("Revisar")
        pressPart("Corrijo un error")
        waitFor("Coincide con la foto")
        assertEquals(Triple(Reason.ERROR_FIXED, 2, "agua, sal, huevo"), saved()?.let { Triple(it.reason, it.baseVersion, it.text) })
        assertEquals(2, local()?.versions?.size)
    }

    @Test
    fun oDecidirloMasTarde() {
        draft()
        server.add(barcode, "sal")
        start()
        waitFor("Ya está en la base")
        press("Revisar")
        press("Decidirlo más tarde")
        waitFor("Tienes 1 producto")
        assertEquals(Reason.FIRST, saved()?.reason)
    }

    @Test
    fun enUnConflictoSeComparanYSeEnviaConSuMotivo() {
        server.add(barcode, "agua, sal", "agua, sal, leche")
        conflict(SendResult.NewerVersion(2))
        start()
        pressPart("1 cambio sin enviar")
        pressPart("El servidor ya tiene otra versión")
        waitFor("La base ya tiene otra versión")
        waitFor("En la base, versión 2")
        waitFor("agua, sal, leche")
        waitFor("agua, sal, huevo")
        compose.onNodeWithText("Enviarla como versión 3").assertIsNotEnabled()
        pressPart("Cambió la etiqueta")
        compose.onNodeWithText("Enviarla como versión 3").assertIsEnabled().performClick()
        waitFor("En espera")
        assertEquals(listOf<Change>(Change.VersionAdded(barcode, 3)), waiting())
        assertEquals(Reason.LABEL_CHANGED, local()?.versions?.last()?.reason)
    }

    @Test
    fun noEnviarlaPideConfirmarloYDejaLaDelServidor() {
        server.add(barcode, "agua, sal")
        conflict(SendResult.NewerVersion(1))
        start()
        pressPart("1 cambio sin enviar")
        pressPart("El servidor ya tiene otra versión")
        press("No enviarla")
        waitFor("¿Borrar tu versión?")
        press("Cancelar")
        assertEquals("Mía", local()?.versions?.last()?.name)
        press("No enviarla")
        press("Borrar la mía")
        waitFor("No queda nada por enviar")
        assertEquals(listOf("Sopa"), local()?.versions?.map { it.name })
    }

    @Test
    fun unConflictoSinConexionNoSePuedeDecidirTodavia() {
        conflict(SendResult.NewerVersion(1))
        server.lookupReply = Reply.Failed(ProblemKind.NETWORK)
        start()
        pressPart("1 cambio sin enviar")
        pressPart("El servidor ya tiene otra versión")
        waitFor("Hace falta conexión para comparar")
        compose.onNodeWithText("No enviarla").assertDoesNotExist()
        server.lookupReply = null
        server.add(barcode, "agua, sal")
        press("Probar otra vez")
        waitFor("En la base, versión 1")
    }

    @Test
    fun unRetiradoEnLaBaseSeDiceYSePuedeRecuperar() {
        server.add(barcode, "agua, sal", withdrawal = Withdrawal(Instant.parse("2026-12-20T10:00:00Z"), "ya no se vende"))
        start()
        scan()
        waitFor("Este producto está retirado en la base")
        waitFor("Desde el 20 de diciembre de 2026. Motivo: ya no se vende")
        press("Recuperar el producto")
        waitFor("Este producto ya está aprobado en este móvil")
        assertEquals(listOf<Change>(Change.Recovered(barcode)), waiting())
        assertNull(local()?.withdrawal)
    }

    @Test
    fun siEstabaRetiradoAlEnviarSeExplica() {
        server.add(barcode, "agua, sal", withdrawal = Withdrawal(Instant.parse("2026-12-20T10:00:00Z"), "ya no se vende"))
        conflict(SendResult.ServerWithdrawn)
        start()
        pressPart("1 cambio sin enviar")
        pressPart("Está retirado en el servidor")
        waitFor("En la base está retirado")
        pressPart("Corrijo un error")
        press("Recuperarlo y enviarla como versión 2")
        waitFor("En espera")
        assertEquals(listOf(Change.Recovered(barcode), Change.VersionAdded(barcode, 2)), waiting())
    }

    @Test
    fun unSinonimoQueYaEraOtroSeDecideViendoSusAlergenos() {
        val synonyms = SynonymStore(database)
        runBlocking {
            synonyms.save(Synonym("Raro", "en:wheat-flour", Instant.EPOCH), smallTable())
            server.results += SendResult.SynonymTaken("en:salt")
            sync.sender.run()
        }
        start()
        pressPart("1 cambio sin enviar")
        pressPart("En el servidor ya es")
        waitFor("ya es otro ingrediente en la base")
        waitFor("que no trae alérgenos")
        waitFor("que trae gluten")
        press("Dejar el de la base")
        waitFor("No queda nada por enviar")
        assertEquals("en:salt", runBlocking { synonyms.synonyms.first() }.single().ingredientId)
    }
}
