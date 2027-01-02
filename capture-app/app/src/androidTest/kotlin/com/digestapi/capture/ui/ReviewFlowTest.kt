package com.digestapi.capture.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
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
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.confirmList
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

private const val LABEL = "Ingredientes: harina de trigo (62 %), azúcar, emulgente (lecitina de soja), sal. Puede contener trazas de huevo."

@OptIn(ExperimentalTestApi::class)
class ReviewFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-revision")
    private val barcode = Barcode.restore("8412345678905")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var services: CaptureServices
    private val running = mutableListOf<CaptureViewModel>()
    private var model by mutableStateOf<CaptureViewModel?>(null)

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("revision.db")
        database = CaptureDatabase.open(context, "revision.db")
        drafts = DraftStore(database)
        val photos = PhotoStore(folder)
        products = ProductStore(database, photos)
        services = CaptureServices(drafts, products, BackupStore(database, photos), SynonymStore(database), photos, null, FakeCameras(), FakeOff(), fakeSync(database, photos)) { smallTable() }
    }

    @AfterTest
    fun close() {
        running.forEach { it.stop() }
        database.close()
        context.deleteDatabase("revision.db")
    }

    private fun started() = CaptureViewModel(services).also { running += it }

    /** Guarda un borrador ya leído y abre su revisión. */
    private fun review(text: String? = LABEL, change: (Draft) -> Draft = { it }) {
        runBlocking {
            val file = PhotoStore(folder).newFile().also { drawLabel(it) }
            val draft = Draft.start(barcode, DraftPhoto(file.name, CropArea.FULL), Instant.now()).withReading(file.name, CropArea.FULL, text)
            drafts.save(change(draft))
        }
        model = started()
        compose.setContent { WithoutKeyboard { CaptureTheme { model?.let { CaptureApp(it, services) } } } }
        press("Revisar")
    }

    private fun Draft.toList() = confirm(Step.TEXT)
    private fun Draft.toContains() = toList().confirmList(smallTable())
    private fun Draft.toTraces() = toContains().confirm(Step.CONTAINS)
    private fun Draft.toApprove() = toTraces().confirm(Step.TRACES)

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun scrollAndPress(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun saved(): Draft? = runBlocking { drafts.find(barcode) }
    private fun versions(): List<Version> = runBlocking { products.versions(barcode) }
    private fun waitUntil(condition: (Draft) -> Boolean) = compose.waitUntil(5_000) { saved()?.let(condition) == true }
    private fun textField() = compose.onNodeWithTag("label-text")

    @Test
    fun elTextoSeVeJuntoALaFotoYSePuedeCorregir() {
        review()
        waitFor("Texto, tal como está en la etiqueta")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Foto 1"), 5_000)
        textField().performTextReplacement("sal corregida")
        waitUntil { it.text == "sal corregida" && it.textEdited }
        press("Coincide con la foto")
        waitFor("La lista es correcta")
        assertEquals(Step.LIST, saved()?.step)
    }

    @Test
    fun sinTextoLeidoLoDiceYSeEscribeAMano() {
        review(text = null)
        waitFor("No hay texto leído")
        compose.onNodeWithText("Coincide con la foto").assertIsNotEnabled()
        textField().performTextReplacement("azúcar, sal")
        waitUntil { it.text == "azúcar, sal" }
        press("Coincide con la foto")
        waitFor("2 ingredientes")
    }

    @Test
    fun elNombreYLaMarcaSeGuardanMientrasSeEscriben() {
        review()
        waitFor("Marca (opcional)")
        compose.onNodeWithText("Nombre").performTextReplacement("Galletas")
        compose.onNodeWithText("Marca (opcional)").performTextReplacement("Una marca")
        waitUntil { it.name == "Galletas" && it.brand == "Una marca" }
    }

    @Test
    fun laListaMuestraLosNivelesYLoQueNoReconoce() {
        review("emulgente (lecitina de soja), extracto raro") { it.toList() }
        waitFor("3 ingredientes")
        compose.onNodeWithText("Lecitina de soja").assertExists()
        compose.onNodeWithText("Extracto raro", substring = true).assertExists()
        waitFor("Sin reconocer")
        assertEquals(listOf(0, 1, 0), saved()?.items?.map { it.level })
    }

    @Test
    fun corregirLaListaNoTocaElTexto() {
        review("harina de trigo, sal gorda") { it.toList() }
        press("Corregir")
        press("Harina de trigo")
        press("Unir con el siguiente")
        waitFor("1 ingrediente")
        waitUntil { draft -> draft.items == listOf(ListItem("harina de trigo, sal gorda", 0)) }
        press("Separar")
        press("harina de trigo | sal gorda")
        waitFor("2 ingredientes")
        press("Sal gorda")
        press("Meter dentro del anterior")
        waitUntil { draft -> draft.items == listOf(ListItem("harina de trigo", 0), ListItem("sal gorda", 1)) }
        press("Sacar un nivel")
        waitUntil { draft -> draft.items == listOf(ListItem("harina de trigo", 0), ListItem("sal gorda", 0)) }
        assertEquals("harina de trigo, sal gorda", saved()?.text)
        press("Hecho")
        press("La lista es correcta")
        waitFor("¿Qué contiene?")
    }

    @Test
    fun avisaAntesDePerderUnaListaCorregida() {
        review("azúcar, sal") { draft -> draft.toList().editItems(listOf(ListItem("azúcar, sal", 0))).toContains() }
        press("Texto")
        waitFor("Coincide con la foto")
        textField().performTextReplacement("azúcar")
        waitFor("Has corregido la lista a mano")
        press("Cancelar")
        assertEquals("azúcar, sal", saved()?.text)
        textField().performTextReplacement("azúcar, agua")
        press("Seguir")
        waitUntil { it.text == "azúcar, agua" && !it.itemsEdited && it.items.size == 2 && Step.LIST !in it.confirmed }
        textField().performTextReplacement("azúcar")
        waitUntil { it.text == "azúcar" }
    }

    @Test
    fun loDetectadoSaleMarcadoConSuMotivo() {
        review { it.named("Galletas", "").toList() }
        press("La lista es correcta")
        waitFor("¿Qué contiene?")
        compose.onNodeWithText("Gluten · harina de trigo").assertIsOn()
        compose.onNodeWithText("Soja · lecitina de soja").assertIsOn()
        compose.onNodeWithText("Huevo").performScrollTo().assertIsOff()
        press("Confirmar lo que contiene")
        waitFor("¿Qué trazas indica?")
        compose.onNodeWithText("Huevo · «huevo»").assertIsOn()
        compose.onNodeWithText("Gluten").performScrollTo().assertIsOff()
        press("Confirmar las trazas")
        waitFor("Confirmado por ti")
        val draft = saved()
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.GLUTEN, Allergen.SOY)), draft?.contains)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.EGG)), draft?.traces)
    }

    @Test
    fun desmarcarLoDetectadoSePreguntaOtraVez() {
        review { it.toContains() }
        press("Gluten · harina de trigo")
        waitFor("Sin marcar")
        press("Confirmar lo que contiene")
        waitFor("Gluten está en la etiqueta y no lo has marcado")
        press("Cancelar")
        assertEquals(Step.CONTAINS, saved()?.step)
        press("Confirmar lo que contiene")
        press("Confirmar así")
        waitFor("¿Qué trazas indica?")
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.SOY)), saved()?.contains)
    }

    @Test
    fun siNoDetectaNadaHayQueElegir() {
        review("azúcar, sal") { it.toContains() }
        waitFor("La app no ha detectado ninguno")
        compose.onNodeWithText("No indica ninguno").performScrollTo().assertIsOff()
        compose.onNodeWithText("Sin comprobar").assertIsOff()
        compose.onNodeWithText("Confirmar lo que contiene").assertIsNotEnabled()
        scrollAndPress("Sin comprobar")
        waitUntil { it.contains == AllergenAnswer.Unchecked }
        scrollAndPress("No indica ninguno")
        waitUntil { it.contains == AllergenAnswer.NoneStated }
        compose.onNodeWithText("Sin comprobar").assertIsOff()
        scrollAndPress("Leche")
        waitUntil { it.contains == AllergenAnswer.Listed(setOf(Allergen.MILK)) }
        compose.onNodeWithText("No indica ninguno").assertIsOff()
        compose.onNodeWithText("Confirmar lo que contiene").assertIsEnabled()
    }

    @Test
    fun avisaDeLosIngredientesSinReconocer() {
        review("azúcar, extracto raro") { it.toContains() }
        waitFor("Hay 1 ingrediente sin reconocer. Mira si es un alérgeno")
    }

    @Test
    fun siFaltaAlgoNoSeApruebaYLoDice() {
        review { it.toContains() }
        press("Aprobar")
        waitFor("Falta para aprobar")
        waitFor("el nombre, lo que contiene y las trazas")
        compose.onNodeWithTag("approve").assertIsNotEnabled()
    }

    @Test
    fun aprobarPideElAliasYGuardaLoConfirmado() {
        review { it.named("Galletas", "").toApprove() }
        val whole = saved()?.photos?.single()?.file
        waitFor("Primera versión")
        compose.onNodeWithTag("approve").performClick()
        waitFor("¿Quién lo revisa?")
        compose.onNodeWithText("Alias").performTextReplacement("Ana")
        press("Guardar y aprobar")
        waitFor("1 aprobado, pendiente de enviar")
        waitFor("No tienes productos por revisar")
        assertNull(saved())
        val version = versions().single()
        assertEquals(LABEL, version.text)
        assertEquals("Galletas" to "Ana", version.name to version.reviewer)
        assertEquals(Reason.FIRST to "prueba-1", version.reason to version.tableVersion)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.GLUTEN, Allergen.SOY)), version.contains)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.EGG)), version.traces)
        assertEquals(setOf(version.photos.single().file), folder.list().orEmpty().toSet())
        assertEquals(false, File(folder, whole.orEmpty()).exists())
    }

    @Test
    fun sinComprobarNuncaSeMuestraComoQueNoContiene() {
        review("azúcar") { draft ->
            draft.named("Azúcar", "").toContains().answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
                .answerTraces(AllergenAnswer.NoneStated).confirm(Step.TRACES)
        }
        waitFor("Primera versión")
        compose.onNodeWithText("Sin comprobar").assertExists()
        compose.onNodeWithText("No indica ninguno").assertExists()
        compose.onNodeWithText("No contiene", substring = true).assertDoesNotExist()
    }

    @Test
    fun alVolverSigueEnElMismoPaso() {
        review { it.named("Galletas", "").toContains() }
        press("Gluten · harina de trigo")
        waitUntil { it.contains == AllergenAnswer.Listed(setOf(Allergen.SOY)) }
        compose.runOnIdle { model = started() }
        press("Revisar")
        waitFor("¿Qué contiene?")
        compose.onNodeWithTag("step-CONTAINS").assertIsSelected()
        compose.onNodeWithText("Gluten · harina de trigo", substring = true).assertIsOff()
        compose.onNodeWithText("Soja · lecitina de soja").assertIsOn()
    }

    @Test
    fun alAbrirLaAppNoSeBorranLosRecortesAprobados() {
        review { it.named("Galletas", "").toApprove() }
        runBlocking { products.approve(checkNotNull(saved()), "Ana", Instant.now(), "prueba-1") }
        val leftover = PhotoStore(folder).newFile().also { it.writeText("sobrante") }
        compose.runOnIdle { model = started() }
        compose.waitUntil(5_000) { !leftover.exists() }
        assertEquals(setOf(versions().single().photos.single().file), folder.list().orEmpty().toSet())
    }

    @Test
    fun unProductoAprobadoNoSeCapturaComoNuevo() {
        review { it.named("Galletas", "").toApprove() }
        runBlocking { products.approve(checkNotNull(saved()), "Ana", Instant.now(), "prueba-1") }
        compose.runOnIdle { model = started() }
        press("Escanear")
        press("Escribirlo")
        waitFor("Código de barras")
        compose.onNodeWithText("Código de barras").performTextReplacement(barcode.value)
        press("Continuar")
        waitFor("Este producto ya está aprobado en este móvil")
        compose.onNodeWithText("Fotografía los ingredientes").assertDoesNotExist()
    }

    @Test
    fun laFotoSePuedeAmpliar() {
        review()
        waitFor("Texto, tal como está")
        compose.onNodeWithContentDescription("Ampliar la foto").performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithContentDescription("Acercar").assertExists() }.isSuccess }
        compose.onNodeWithContentDescription("Acercar").performClick()
        compose.onNodeWithContentDescription("Alejar").assertExists()
    }
}
