package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Version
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Criterios 1 a 4 de la historia 6. */
@OptIn(ExperimentalTestApi::class)
class WithdrawalFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-retirar")
    private val bread = Barcode.restore("8412345678905")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var photos: PhotoStore
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("retirar.db")
        database = CaptureDatabase.open(context, "retirar.db")
        drafts = DraftStore(database)
        photos = PhotoStore(folder)
        products = ProductStore(database, photos)
    }

    @AfterTest
    fun close() {
        model?.stop()
        database.close()
        context.deleteDatabase("retirar.db")
    }

    private fun start() {
        val services = CaptureServices(
            drafts, products, BackupStore(database, photos), SynonymStore(database), photos, null, FakeCameras(), FakeOff(), fakeSync(database, photos),
        ) { smallTable() }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent { WithoutKeyboard { CaptureTheme { CaptureApp(started, services) } } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun scrollAndPress(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun pressIcon(description: String) {
        compose.waitUntilAtLeastOneExists(hasContentDescription(description), 5_000)
        compose.onNodeWithContentDescription(description).performClick()
    }

    private fun typeCode() {
        press("Escanear")
        press("Escribirlo")
        waitFor("Código de barras")
        compose.onNodeWithText("Código de barras").performTextReplacement(bread.value)
        press("Continuar")
    }

    private fun draft() = runBlocking {
        val file = photos.newFile().also { drawLabel(it) }
        Draft.start(bread, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText("sal").also { drafts.save(it) }
    }

    private fun Draft.reviewed(): Draft = confirm(Step.TEXT).confirm(Step.LIST).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
        .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { runBlocking { drafts.save(it) } }

    private fun approve(): Version = runBlocking { products.approve(draft().reviewed(), "Ana", Instant.ofEpochMilli(9_000), "t") }

    private fun found(): Product? = runBlocking { products.find(bread) }
    private fun files() = folder.list().orEmpty().toSet()

    @Test
    fun borrarUnBorradorPideConfirmacionYQuitaSusFotos() {
        draft()
        start()
        press("Revisar")
        pressIcon("Borrar borrador")
        waitFor("¿Borrar este borrador?")
        compose.onNodeWithText("no cambia", substring = true).assertDoesNotExist()
        press("Cancelar")
        assertNotNull(runBlocking { drafts.find(bread) })
        pressIcon("Borrar borrador")
        press("Borrar")
        waitFor("No tienes productos por revisar")
        assertNull(runBlocking { drafts.find(bread) })
        compose.waitUntil(5_000) { files().isEmpty() }
    }

    @Test
    fun borrarUnaVersionNuevaDejaLaAnterior() {
        val version = approve()
        runBlocking { products.correct(version, Instant.EPOCH) }
        start()
        press("Revisar")
        pressIcon("Borrar borrador")
        waitFor("La versión aprobada no cambia")
        press("Borrar")
        waitFor("1 aprobado, pendiente de enviar")
        assertEquals(listOf(version), found()?.versions)
        compose.waitUntil(5_000) { files() == version.photos.map { it.file }.toSet() }
    }

    @Test
    fun retirarPideUnMotivoYSeConservaTodo() {
        val version = approve()
        start()
        typeCode()
        waitFor("Este producto ya está aprobado en este móvil")
        compose.onNodeWithText("Borrar", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Borrar", substring = true).assertDoesNotExist()
        scrollAndPress("Retirar el producto")
        waitFor("¿Por qué lo retiras?")
        compose.onNodeWithText("Retirar").assertIsNotEnabled()
        compose.onNodeWithText("Motivo").performTextReplacement("  ")
        compose.onNodeWithText("Retirar").assertIsNotEnabled()
        compose.onNodeWithText("Motivo").performTextReplacement("Ya no se vende")
        compose.onNodeWithText("Retirar").assertIsEnabled()
        press("Retirar")
        waitFor("Este producto está retirado")
        assertEquals("Ya no se vende", found()?.withdrawal?.reason)
        assertEquals(listOf(version), found()?.versions)
        assertEquals(version.photos.map { it.file }.toSet(), files())
        pressIcon("Cerrar")
        waitFor("No tienes productos por revisar")
        compose.onNodeWithText("pendiente de enviar", substring = true).assertDoesNotExist()
    }

    @Test
    fun cancelarNoRetiraNada() {
        approve()
        start()
        typeCode()
        scrollAndPress("Retirar el producto")
        press("Cancelar")
        waitFor("Este producto ya está aprobado en este móvil")
        assertNull(found()?.withdrawal)
    }

    @Test
    fun alEscanearUnRetiradoSeVeElMotivoYSePuedeRecuperar() {
        approve()
        val before = found()
        runBlocking { products.withdraw(bread, "Me equivoqué", Instant.ofEpochMilli(10_000)) }
        start()
        typeCode()
        waitFor("Este producto está retirado")
        waitFor("Me equivoqué")
        waitFor("Versión 1")
        compose.onNodeWithText("la que vale", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Corrijo un error").assertDoesNotExist()
        compose.onNodeWithText("Ha cambiado la etiqueta").assertDoesNotExist()
        press("Recuperar el producto")
        waitFor("Este producto ya está aprobado en este móvil")
        waitFor("Corrijo un error")
        assertEquals(before, found())
        pressIcon("Cerrar")
        waitFor("1 aprobado, pendiente de enviar")
    }

    @Test
    fun aprobarElBorradorDeUnRetiradoAvisaDeQueLoRecupera() {
        val version = approve()
        runBlocking {
            products.rename("Ana")
            products.correct(version, Instant.EPOCH).reviewed()
            products.withdraw(bread, "Me equivoqué", Instant.ofEpochMilli(10_000))
        }
        start()
        press("Revisar")
        waitFor("Este producto está retirado")
        waitFor("Al aprobar, volverá a estar aprobado")
        compose.onNodeWithTag("approve").performClick()
        waitFor("1 aprobado, pendiente de enviar")
        assertEquals(2, found()?.versions?.size)
        assertNull(found()?.withdrawal)
    }
}
