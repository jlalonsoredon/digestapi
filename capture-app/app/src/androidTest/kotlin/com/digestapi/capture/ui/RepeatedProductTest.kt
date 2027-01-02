package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.network.OffResult
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Rule

@OptIn(ExperimentalTestApi::class)
class RepeatedProductTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-repetidos")
    private val barcode = Barcode.restore("8412345678905")
    private val cameras = FakeCameras()
    private val off = FakeOff()
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("repetidos.db")
        database = CaptureDatabase.open(context, "repetidos.db")
        drafts = DraftStore(database)
        products = ProductStore(database, PhotoStore(folder))
    }

    @AfterTest
    fun close() {
        model?.stop()
        database.close()
        context.deleteDatabase("repetidos.db")
    }

    private fun start() {
        val services =
            CaptureServices(drafts, products, BackupStore(database, PhotoStore(folder)), SynonymStore(database), PhotoStore(folder), null, cameras, off, fakeSync(database, PhotoStore(folder))) {
                smallTable()
            }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent { WithoutKeyboard { CaptureTheme { CaptureApp(started, services) } } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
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

    private fun saved(): Draft? = runBlocking { drafts.find(barcode) }
    private fun versions(): List<Version> = runBlocking { products.versions(barcode) }
    private fun waitUntil(condition: (Draft) -> Boolean) = compose.waitUntil(5_000) { saved()?.let(condition) == true }

    private fun ready(): Draft {
        val file = PhotoStore(folder).newFile().also { drawLabel(it) }
        return Draft.start(barcode, DraftPhoto(file.name, CropArea.FULL), Instant.parse("2026-10-03T09:00:00Z")).named("Sopa", "Marca")
            .withReading(file.name, CropArea.FULL, "harina de trigo, sal").confirm(Step.TEXT).confirmList(smallTable())
            .answerContains(AllergenAnswer.Listed(setOf(Allergen.GLUTEN, Allergen.CELERY))).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)
    }

    private fun approved(): Version = runBlocking {
        products.rename("Ana")
        val draft = ready().also { drafts.save(it) }
        products.approve(draft, "Ana", Instant.parse("2026-10-03T10:00:00Z"), "t")
    }

    @Test
    fun siOpenFoodFactsLosTieneSeEnsenanYSePuedeEscanearOtro() {
        off.result = OffResult.Present("Crema de calabaza", "Calabaza, agua, sal.")
        start()
        scan()
        waitFor("No hace falta que lo captures")
        waitFor("Crema de calabaza")
        waitFor("Calabaza, agua, sal.")
        waitFor("Fuente: Open Food Facts")
        assertEquals(listOf(barcode.value), off.asked)
        press("Escanear otro")
        waitFor("Escanea el código")
        assertNull(saved())
    }

    @Test
    fun aunqueLosTengaSePuedeCapturarYNoSeCopiaNada() {
        off.result = OffResult.Present("Crema de calabaza", "Calabaza, agua, sal.")
        start()
        scan()
        press("Capturarlo igualmente")
        shoot()
        waitFor("Tienes 1 producto")
        waitFor("Ya en Open Food Facts")
        assertEquals(Triple(OffStatus.PRESENT, "", ""), saved()?.let { Triple(it.offStatus, it.name, it.text) })
    }

    @Test
    fun siNoLosTieneSePasaALaFoto() {
        off.result = OffResult.Absent
        start()
        scan()
        shoot()
        waitFor("Tienes 1 producto")
        assertEquals(OffStatus.ABSENT, saved()?.offStatus)
    }

    @Test
    fun siNoSePuedeComprobarSeSigueComoSinConexion() {
        start()
        scan()
        shoot()
        waitFor("Tienes 1 producto")
        assertEquals(OffStatus.UNCHECKED, saved()?.offStatus)
    }

    @Test
    fun noHaceFaltaEsperarLaRespuesta() {
        off.hold = CompletableDeferred()
        off.result = OffResult.Present("Crema", "sal")
        start()
        scan()
        waitFor("Mirando en Open Food Facts")
        press("Seguir sin esperar")
        waitFor("Fotografía los ingredientes")
        off.hold?.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("Fotografía los ingredientes").assertExists()
    }

    @Test
    fun alAbrirSeCompruebaLoPendienteYNoSeBorraSolo() {
        runBlocking { drafts.save(ready()) }
        off.result = OffResult.Present("Crema", "Calabaza")
        start()
        waitFor("Ya en Open Food Facts")
        assertEquals(OffStatus.PRESENT, saved()?.offStatus)
        assertEquals("harina de trigo, sal", saved()?.text)
        press("Revisar")
        waitFor("Open Food Facts ya tiene sus ingredientes")
    }

    @Test
    fun alAprobarSinComprobarSeRecuerdaYSePuede() {
        runBlocking {
            products.rename("Ana")
            drafts.save(ready())
        }
        start()
        press("Revisar")
        waitFor("Sin comprobar en Open Food Facts")
        compose.onNodeWithTag("approve").performClick()
        waitFor("1 aprobado, pendiente de enviar")
        assertEquals(1, versions().size)
    }

    @Test
    fun unProductoAprobadoEnsenaSusVersiones() {
        approved()
        start()
        scan()
        waitFor("Este producto ya está aprobado en este móvil")
        waitFor("Versión 1, la que vale")
        waitFor("3 de octubre de 2026 · primera captura")
        waitFor("Se creará la versión 2. Las anteriores se conservan.")
        compose.onNodeWithText("Fotografía los ingredientes").assertDoesNotExist()
        assertEquals(emptyList(), off.asked)
        press("Escanear otro")
        waitFor("Escanea el código")
        assertNull(saved())
    }

    @Test
    fun corregirUnErrorParteDeLoQueHaySinPedirFoto() {
        val first = approved()
        start()
        scan()
        press("Corrijo un error")
        waitFor("Texto, tal como está en la etiqueta")
        waitFor("harina de trigo, sal")
        val draft = saved()
        assertEquals(Reason.ERROR_FIXED to 1, draft?.reason to draft?.baseVersion)
        // En el título y en el campo del nombre.
        compose.onAllNodesWithText("Sopa").assertCountEquals(2)
        press("Coincide con la foto")
        press("La lista es correcta")
        waitFor("¿Qué contiene?")
        compose.onNodeWithText("Apio").assertIsOn()
        compose.onNodeWithText("Huevo").assertIsOff()
        press("Confirmar lo que contiene")
        press("Confirmar las trazas")
        waitFor("Versión nueva: corrige un error.")
        assertEquals(listOf(first), versions())
        compose.onNodeWithTag("approve").performClick()
        compose.waitUntil(5_000) { versions().size == 2 }
        assertEquals(first, versions().first())
        assertEquals(Reason.ERROR_FIXED, versions().last().reason)
    }

    @Test
    fun siHaCambiadoLaEtiquetaPideFotoNueva() {
        val first = approved()
        start()
        scan()
        press("Ha cambiado la etiqueta")
        shoot()
        waitFor("Tienes 1 producto")
        waitUntil { it.reason == Reason.LABEL_CHANGED && it.baseVersion == 1 && it.text.isEmpty() }
        assertEquals(1, saved()?.photos?.size)
        assertEquals(listOf(first), versions())
        waitFor("1 aprobado, pendiente de enviar")
    }

    @Test
    fun unaVersionEmpezadaSeAbreAlEscanearla() {
        approved()
        start()
        scan()
        press("Corrijo un error")
        waitFor("harina de trigo, sal")
        compose.onNodeWithTag("label-text").performTextReplacement("sal")
        waitUntil { it.text == "sal" }
        compose.onNodeWithContentDescription("Cerrar").performClick()
        scan()
        waitFor("Texto, tal como está en la etiqueta")
        assertEquals("sal", saved()?.text)
    }

    @Test
    fun siSeDejaLaFotoNuevaNoQuedaNada() {
        approved()
        start()
        scan()
        press("Ha cambiado la etiqueta")
        waitFor("Fotografía los ingredientes")
        compose.onNodeWithContentDescription("Cerrar").performClick()
        waitFor("No tienes productos por revisar")
        assertNull(saved())
        assertEquals(1, versions().size)
    }
}
