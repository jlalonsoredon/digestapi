package com.digestapi.capture.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Criterios 1 a 7 de la historia 4. */
@OptIn(ExperimentalTestApi::class)
class SynonymFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-sinonimo")
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var synonyms: SynonymStore
    private lateinit var photos: PhotoStore
    private var model: CaptureViewModel? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("sinonimo.db")
        database = CaptureDatabase.open(context, "sinonimo.db")
        drafts = DraftStore(database)
        photos = PhotoStore(folder)
        products = ProductStore(database, photos)
        synonyms = SynonymStore(database)
    }

    @AfterTest
    fun close() {
        model?.stop()
        database.close()
        context.deleteDatabase("sinonimo.db")
    }

    private fun start() {
        val services =
            CaptureServices(drafts, products, BackupStore(database, photos), synonyms, photos, null, FakeCameras(), FakeOff(), fakeSync(database, photos)) { smallTable() }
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
        compose.onNodeWithText(text, substring = true).performClick()
    }

    private fun search(text: String) {
        waitFor("Buscar en la tabla")
        compose.onNodeWithText("Buscar en la tabla").performTextReplacement(text)
    }

    private fun draft(barcode: Barcode, text: String) = runBlocking {
        val file = photos.newFile().also { drawLabel(it) }
        Draft.start(barcode, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText(text).confirm(Step.TEXT)
            .also { drafts.save(it) }
    }

    private fun Draft.reviewed(): Draft = confirm(Step.LIST).answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK))).confirm(Step.CONTAINS)
        .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { runBlocking { drafts.save(it) } }

    private fun approve(barcode: Barcode, text: String): Version =
        runBlocking { products.approve(draft(barcode, text).reviewed(), "Ana", Instant.ofEpochMilli(System.currentTimeMillis()), "t") }

    private fun link(name: String, id: String) = runBlocking { synonyms.save(Synonym(name, id, Instant.EPOCH), smallTable()) }
    private fun saved() = runBlocking { synonyms.synonyms.first() }
    private fun checks() = runBlocking { synonyms.checks.first() }

    @Test
    fun sePuedeDejarSinReconocerYNoSeProponeNada() {
        draft(bread, "azúcar, lecitina")
        start()
        press("Revisar")
        pressPart("Sin reconocer")
        waitFor("«lecitina»")
        compose.onNodeWithText("Lecitina de soja").assertDoesNotExist()
        press("Dejarlo sin reconocer")
        waitFor("La lista es correcta")
        waitFor("Sin reconocer")
        assertEquals(emptyList(), saved())
    }

    @Test
    fun seGuardaDespuesDeVerLosAlergenosQueHereda() {
        draft(bread, "azúcar, extracto raro")
        start()
        press("Revisar")
        pressPart("Sin reconocer")
        search("zzz")
        waitFor("Ningún nombre de la tabla")
        search("soja")
        pressPart("Lecitina de soja")
        waitFor("¿«extracto raro» es «Lecitina de soja»?")
        waitFor("Heredará sus alérgenos: soja.")
        press("Cancelar")
        assertEquals(emptyList(), saved())
        pressPart("Lecitina de soja")
        press("Guardar sinónimo")
        waitFor("La lista es correcta")
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Sin reconocer").assertDoesNotExist() }.isSuccess }
        assertEquals(listOf("extracto raro" to "en:soya-lecithin"), saved().map { it.name to it.ingredientId })
        press("La lista es correcta")
        waitFor("¿Qué contiene?")
        compose.onNodeWithText("Soja · extracto raro").assertIsOn()
    }

    @Test
    fun avisaSiUnAlergenoDejariaDeProponerse() {
        draft(bread, "leche rara")
        start()
        press("Revisar")
        pressPart("Sin reconocer")
        search("azúcar")
        press("Azúcar")
        waitFor("no heredará ninguno")
        waitFor("dejará de proponerse: leche")
    }

    @Test
    fun unBorradorRevisadoVuelveALaLista() {
        draft(bread, "extracto raro").reviewed()
        start()
        press("Revisar")
        press("Lista")
        pressPart("Sin reconocer")
        search("azúcar")
        press("Azúcar")
        press("Guardar sinónimo")
        waitFor("La lista es correcta")
        compose.waitUntil(5_000) { runBlocking { drafts.find(bread) }?.confirmed == setOf(Step.TEXT) }
        compose.onNodeWithTag("step-CONTAINS").assertExists()
    }

    @Test
    fun unAprobadoPasaAPorRevisarYSeConfirmaDosVeces() {
        val version = approve(bread, "extracto raro")
        link("extracto raro", "en:soya-lecithin")
        start()
        waitFor("Tienes 1 producto por revisar")
        compose.onNodeWithText("pendiente de enviar", substring = true).assertDoesNotExist()
        pressPart("Por revisar: soja")
        waitFor("«extracto raro» es otro nombre de «Lecitina de soja»")
        press("Está bien así")
        press("Cancelar")
        assertEquals(emptyList(), checks())
        press("Está bien así")
        press("Confirmar así")
        waitFor("¿Quién lo revisa?")
        compose.onNodeWithText("Alias").performTextReplacement("Eva")
        press("Guardar")
        waitFor("No tienes productos por revisar")
        waitFor("1 aprobado, pendiente de enviar")
        val check = checks().single()
        assertEquals(listOf(bread, 1, Allergen.SOY, "extracto raro", "Eva"), with(check) { listOf(barcode, this.version, allergen, synonym, reviewer) })
        assertEquals(listOf(version), runBlocking { products.versions(bread) })
    }

    @Test
    fun oSeCorrigeConUnaVersionNueva() {
        val version = approve(bread, "extracto raro")
        link("extracto raro", "en:soya-lecithin")
        start()
        pressPart("Por revisar: soja")
        press("Corrijo un error")
        waitFor("Coincide con la foto")
        val fixing = checkNotNull(runBlocking { drafts.find(bread) })
        assertEquals(Reason.ERROR_FIXED to 1, fixing.reason to fixing.baseVersion)
        press("Coincide con la foto")
        press("La lista es correcta")
        waitFor("¿Qué contiene?")
        compose.onNodeWithText("Soja · extracto raro", substring = true).assertIsOff()
        assertEquals(listOf(version), runBlocking { products.versions(bread) })
    }

    @Test
    fun siYaHayBorradorLaCorreccionLoAbre() {
        approve(bread, "extracto raro")
        link("extracto raro", "en:soya-lecithin")
        val open = draft(bread, "texto a medias").also { runBlocking { drafts.update(bread) { it.continuing(1) } } }
        start()
        pressPart("Por revisar: soja")
        press("Corrijo un error")
        waitFor("La lista es correcta")
        assertEquals(open.text, runBlocking { drafts.find(bread) }?.text)
    }

    @Test
    fun loQueSeApruebaSinMarcarNoVuelveASalir() {
        link("extracto raro", "en:soya-lecithin")
        runBlocking { products.rename("Ana") }
        draft(bread, "extracto raro").reviewed()
        start()
        press("Revisar")
        waitFor("Primera versión")
        compose.onNodeWithTag("approve").performClick()
        waitFor("1 aprobado, pendiente de enviar")
        waitFor("No tienes productos por revisar")
        assertEquals(1, checks().size)
    }

    @Test
    fun losIngredientesNuevosSalenConSusProductos() {
        approve(bread, "sal, extracto raro")
        approve(soup, "extracto raro (5 %)")
        start()
        press("Ingredientes")
        waitFor("Pan, Pan")
        pressPart("Extracto raro")
        search("azúcar")
        press("Azúcar")
        press("Guardar sinónimo")
        waitFor("Todos los ingredientes de lo aprobado se reconocen")
        waitFor("Es «Azúcar»")
    }

    @Test
    fun deshacerloPideConfirmacionYNoCambiaLoAprobado() {
        val version = approve(bread, "extracto raro")
        link("Extracto raro", "en:soya-lecithin")
        start()
        press("Ingredientes")
        waitFor("Es «Lecitina de soja»")
        compose.onNodeWithContentDescription("Deshacer: Extracto raro").performClick()
        press("Cancelar")
        assertEquals(1, saved().size)
        compose.onNodeWithContentDescription("Deshacer: Extracto raro").performClick()
        press("Deshacer")
        waitFor("No has guardado ninguno")
        waitFor("Extracto raro")
        assertEquals(emptyList(), saved())
        assertEquals(listOf(version), runBlocking { products.versions(bread) })
        compose.onNodeWithContentDescription("Cerrar").performClick()
        waitFor("1 aprobado, pendiente de enviar")
    }
}
