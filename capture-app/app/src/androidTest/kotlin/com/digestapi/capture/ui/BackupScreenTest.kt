package com.digestapi.capture.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.storage.UriBackupFile
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule

/** Criterios 1 a 6 de la historia 5. El selector de archivos de Android se sustituye por uno que contesta solo. */
@OptIn(ExperimentalTestApi::class)
class BackupScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-copia")
    private val chosen = File(context.cacheDir, "elegido.zip")
    private val bread = Barcode.restore("8412345678905")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var products: ProductStore
    private lateinit var photos: PhotoStore
    private var model: CaptureViewModel? = null
    private var answer: Uri? = null
    private val asked = mutableListOf<Intent>()

    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked += contract.createIntent(context, input)
                val uri = answer
                dispatchResult(requestCode, if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, uri?.let { Intent().setData(it) })
            }
        }
    }

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        chosen.delete()
        context.deleteDatabase("copia.db")
        database = CaptureDatabase.open(context, "copia.db")
        drafts = DraftStore(database)
        photos = PhotoStore(folder)
        products = ProductStore(database, photos)
        answer = Uri.fromFile(chosen)
    }

    @AfterTest
    fun close() {
        model?.stop()
        database.close()
        context.deleteDatabase("copia.db")
        chosen.delete()
    }

    private fun start() {
        val services = CaptureServices(drafts, products, BackupStore(database, photos), SynonymStore(database), photos, null, FakeCameras(), FakeOff(), fakeSync(database, photos)) { smallTable() }
        val started = CaptureViewModel(services).also { model = it }
        compose.setContent {
            WithoutKeyboard { CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) { CaptureTheme { CaptureApp(started, services) } } }
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun approve(daysAgo: Long) = runBlocking {
        val file = photos.newFile().also { drawLabel(it) }
        val draft = Draft.start(bread, DraftPhoto(file.name, CropArea.FULL), Instant.EPOCH).named("Pan", "").editText("sal")
            .confirm(Step.TEXT).confirm(Step.LIST).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES).also { drafts.save(it) }
        products.approve(draft, "Ana", Instant.now() - Duration.ofDays(daysAgo) - Duration.ofMinutes(1), "t")
    }

    private fun deleteAll() = runBlocking {
        model?.stop()
        database.close()
        context.deleteDatabase("copia.db")
        folder.deleteRecursively()
        database = CaptureDatabase.open(context, "copia.db")
        drafts = DraftStore(database)
        products = ProductStore(database, photos)
    }

    private fun saveOutside() = runBlocking {
        BackupStore(database, photos).save(UriBackupFile(context.contentResolver, Uri.fromFile(chosen)), smallTable(), Instant.now())
    }

    @Test
    fun avisaDeLoQueContieneYGuardaUnSoloArchivo() {
        approve(daysAgo = 8)
        start()
        waitFor("Llevas 8 días con productos sin copiar.")
        compose.onNodeWithText("sin copiar", substring = true).performClick()
        waitFor("no va cifrado")
        waitFor("Los borradores no entran")
        press("Guardar una copia")
        waitFor("Copia guardada, con 1 producto.")
        val intent = asked.single()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT to "digestapi-${LocalDate.now()}.zip", intent.action to intent.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue(chosen.length() > 0)
        compose.onNodeWithContentDescription("Cerrar").performClick()
        waitFor("1 aprobado, pendiente de enviar")
        compose.onNodeWithText("sin copiar", substring = true).assertDoesNotExist()
    }

    @Test
    fun conSieteDiasOMenosNoAvisa() {
        approve(daysAgo = 6)
        start()
        waitFor("Copias")
        compose.onNodeWithText("sin copiar", substring = true).assertDoesNotExist()
    }

    @Test
    fun recuperaEnUnaAppVacia() {
        approve(daysAgo = 9)
        saveOutside()
        deleteAll()
        start()
        press("Copias")
        waitFor("Guardar una copia")
        compose.onNodeWithText("Guardar una copia").assertIsNotEnabled()
        press("Recuperar una copia")
        waitFor("1 producto añadido.")
        assertEquals("Pan", runBlocking { products.versions(bread).single().name })
        compose.onNodeWithContentDescription("Cerrar").performClick()
        waitFor("1 aprobado, pendiente de enviar")
    }

    @Test
    fun diceCuantosDejaIgual() {
        approve(daysAgo = 1)
        saveOutside()
        start()
        press("Copias")
        press("Recuperar una copia")
        waitFor("Ningún producto añadido.")
        waitFor("1 ya estaba y no se ha tocado.")
    }

    @Test
    fun unArchivoDeOtroTipoNoCambiaNada() {
        approve(daysAgo = 1)
        chosen.writeText("hola")
        start()
        press("Copias")
        press("Recuperar una copia")
        waitFor("Ese archivo está dañado o no es una copia de Digestapi.")
        waitFor("No se ha cambiado nada")
        assertEquals(1, runBlocking { products.versions(bread).size })
    }

    @Test
    fun siLaCopiaFallaLoDiceYElAvisoSigue() {
        approve(daysAgo = 8)
        answer = Uri.fromFile(File(context.cacheDir, "no-existe/copia.zip"))
        start()
        press("Copias")
        press("Guardar una copia")
        waitFor("No se ha podido guardar la copia.")
        compose.onNodeWithContentDescription("Cerrar").performClick()
        waitFor("Llevas 8 días con productos sin copiar.")
    }

    @Test
    fun siNoSeEligeArchivoNoPasaNada() {
        approve(daysAgo = 8)
        answer = null
        start()
        press("Copias")
        press("Guardar una copia")
        compose.waitForIdle()
        compose.onNodeWithText("No se ha podido", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Copia guardada", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Guardar una copia").assertExists()
    }

    @Test
    fun avisaDeLosSinonimosQueNoCoinciden() {
        approve(daysAgo = 1)
        val at = Instant.EPOCH
        runBlocking { SynonymStore(database).run { save(Synonym("Raro", "en:sugar", at), smallTable()) && save(Synonym("Otro", "en:sugar", at), smallTable()) } }
        saveOutside()
        deleteAll()
        runBlocking { SynonymStore(database).save(Synonym("raro", "en:salt", at), smallTable()) }
        start()
        press("Copias")
        press("Recuperar una copia")
        waitFor("1 sinónimo añadido.")
        waitFor("Aquí ya son otro ingrediente: «Raro».")
    }
}
