package com.digestapi.capture.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.camera.CameraPermission
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.reading.LabelPhoto
import com.digestapi.capture.reading.LabelReader
import com.digestapi.capture.reading.LabelReading
import com.digestapi.capture.reading.ReadLine
import com.digestapi.capture.reading.ReadWord
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.theme.CaptureTheme
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule

private const val CODE = "8412345678905"

@OptIn(ExperimentalTestApi::class)
class CaptureFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "fotos-flujo")
    private lateinit var database: CaptureDatabase
    private lateinit var drafts: DraftStore
    private lateinit var cameras: FakeCameras
    private var reader: LabelReader? = null

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("flujo.db")
        database = CaptureDatabase.open(context, "flujo.db")
        drafts = DraftStore(database)
        cameras = FakeCameras()
    }

    @AfterTest
    fun close() {
        database.close()
        context.deleteDatabase("flujo.db")
    }

    private fun start() {
        val services = CaptureServices(drafts, PhotoStore(folder), reader, cameras)
        val model = CaptureViewModel(services)
        compose.setContent { CaptureTheme { CaptureApp(model, services) } }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 5_000)

    private fun press(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun write(code: String) {
        waitFor("Código de barras")
        compose.onNodeWithText("Código de barras").performTextInput(code)
    }

    private fun scan(code: String, upcE: Boolean = false) {
        press("Escanear")
        waitFor("Escanea el código")
        compose.runOnIdle { cameras.scanned(code, upcE) }
    }

    private fun shoot() {
        waitFor("Fotografía los ingredientes")
        compose.onNodeWithContentDescription("Hacer la foto").performClick()
        waitFor("Ajusta el recorte")
    }

    private fun saved(): Draft = runBlocking { drafts.drafts.first().single() }

    private fun existing(photos: Int = 1, change: (Draft) -> Draft = { it }) = runBlocking {
        val store = PhotoStore(folder)
        val files = List(photos) { store.newFile().also(::drawLabel).name }
        val first = Draft.start(Barcode.restore(CODE), DraftPhoto(files[0], CropArea.FULL), Instant.now())
        drafts.save(change(files.drop(1).fold(first) { draft, file -> draft.addPhoto(DraftPhoto(file, CropArea.FULL)) }))
    }

    @Test
    fun escanearFotografiarYGuardarDejaUnBorrador() {
        start()
        waitFor("No tienes productos por revisar")
        scan(CODE)
        shoot()
        press("Guardar borrador")
        waitFor("Tienes 1 producto por revisar")
        val draft = saved()
        assertEquals(CODE, draft.barcode.value)
        assertEquals(OffStatus.UNCHECKED, draft.offStatus)
        assertTrue(File(folder, draft.photos.single().file).exists())
    }

    @Test
    fun laLecturaEmpiezaSola() {
        reader = object : LabelReader {
            override suspend fun read(photo: LabelPhoto): LabelReading {
                assertTrue(photo.bitmap().width > 0)
                return LabelReading(listOf(ReadLine(listOf(ReadWord("sal")))))
            }
        }
        start()
        scan(CODE)
        shoot()
        press("Guardar borrador")
        compose.waitUntil(5_000) { runBlocking { drafts.drafts.first().singleOrNull()?.text == "sal" } }
    }

    @Test
    fun sinLectorQuedaAnotadoQueNoSePudoLeer() {
        start()
        scan(CODE)
        shoot()
        press("Guardar borrador")
        compose.waitUntil(5_000) { runBlocking { drafts.drafts.first().singleOrNull()?.photos?.single()?.reading == ReadState.FAILED } }
    }

    @Test
    fun unCodigoMalEscritoNoPasaDeAhi() {
        start()
        press("Escanear")
        press("Escribirlo")
        write("8412345678906")
        press("Continuar")
        waitFor("La última cifra no cuadra")
        compose.onNodeWithText("Fotografía los ingredientes").assertDoesNotExist()
    }

    @Test
    fun unCodigoEscritoBienPasaALaFoto() {
        start()
        press("Escanear")
        press("Escribirlo")
        write(CODE)
        press("Continuar")
        waitFor("Fotografía los ingredientes")
    }

    @Test
    fun unCodigoInternoDeTiendaSeExplica() {
        start()
        scan("2000000000015")
        waitFor("Es un código interno de la tienda")
        compose.onNodeWithText("Fotografía los ingredientes").assertDoesNotExist()
        compose.runOnIdle { cameras.scanned(CODE, false) }
        waitFor("Fotografía los ingredientes")
    }

    @Test
    fun elRecorteSePuedeAjustar() {
        start()
        scan(CODE)
        shoot()
        val corner = compose.onNodeWithContentDescription("Esquina de arriba a la izquierda")
        corner.performTouchInput { swipe(center, center + Offset(150f, 150f)) }
        press("Guardar borrador")
        waitFor("Tienes 1 producto")
        val crop = saved().photos.single().crop
        assertNotEquals(CropArea.FULL, crop)
        assertTrue(crop.left > 0.1f && crop.top > 0.1f, "$crop")
    }

    @Test
    fun unaFotoBorrosaAvisaYSePuedeRepetirOGuardar() {
        cameras.blurry = true
        start()
        scan(CODE)
        shoot()
        waitFor("Parte del texto puede salir borrosa")
        press("Repetir")
        waitFor("Fotografía los ingredientes")
        shoot()
        waitFor("Parte del texto puede salir borrosa")
        press("Guardar borrador")
        waitFor("Borrosa")
        assertTrue(saved().photos.single().blurry)
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun variasFotosSeguidas() {
        start()
        scan(CODE)
        shoot()
        press("Guardar y hacer otra foto")
        shoot()
        press("Guardar borrador")
        waitFor("Tienes 1 producto")
        assertEquals(2, saved().photos.size)
    }

    @Test
    fun conCuatroFotosNoSeOfreceOtra() {
        existing(photos = 3)
        start()
        press("Revisar")
        waitFor("3 de 4 fotos")
        press("Añadir foto")
        shoot()
        compose.onNodeWithText("Guardar y hacer otra foto").assertDoesNotExist()
        press("Guardar borrador")
        waitFor("4 de 4 fotos")
        compose.onNodeWithText("Añadir foto").assertDoesNotExist()
    }

    @Test
    fun unCodigoConBorradorLoAbre() {
        existing()
        start()
        waitFor("Tienes 1 producto")
        scan(CODE)
        waitFor("1 de 4 fotos")
        waitFor("Sin comprobar en Open Food Facts")
        assertEquals(1, runBlocking { drafts.drafts.first().size })
    }

    @Test
    fun quitarUnaFotoLaBorra() {
        existing(photos = 2)
        start()
        press("Revisar")
        waitFor("2 de 4 fotos")
        compose.onNodeWithContentDescription("Quitar la foto 1").performScrollTo().performClick()
        press("Quitar")
        waitFor("1 de 4 fotos")
        compose.waitUntil(5_000) { folder.list()?.size == 1 }
        compose.onNodeWithContentDescription("Quitar la foto 1").assertDoesNotExist()
    }

    @Test
    fun avisaAntesDeCambiarLasFotosSiElTextoSeCorrigio() {
        existing { it.editText("sal corregida") }
        start()
        press("Revisar")
        press("Añadir foto")
        waitFor("Has corregido el texto a mano")
        press("Cancelar")
        waitFor("1 de 4 fotos")
        press("Añadir foto")
        press("Seguir")
        waitFor("Fotografía los ingredientes")
    }

    @Test
    fun sinPermisoDeCamaraSeExplicaYSePuedeEscribirElCodigo() {
        cameras.granted = false
        start()
        press("Escanear")
        waitFor("La cámara hace falta")
        press("Escribirlo")
        write(CODE)
        press("Continuar")
        waitFor("Sin foto no se puede capturar")
        compose.onNodeWithText("Dar permiso").assertIsDisplayed().performClick()
        assertEquals(1, cameras.asked)
    }

    @Test
    fun siNoSePuedeHacerLaFotoLoDice() {
        cameras.failure = IOException("Sin espacio")
        start()
        scan(CODE)
        waitFor("Fotografía los ingredientes")
        compose.onNodeWithContentDescription("Hacer la foto").performClick()
        waitFor("No se ha podido guardar")
        assertTrue(folder.list().orEmpty().isEmpty())
        assertTrue(compose.onAllNodesWithText("Ajusta el recorte").fetchSemanticsNodes().isEmpty())
    }

    private class FakeCameras : Cameras {
        var scanned: (String, Boolean) -> Unit = { _, _ -> }
        var blurry = false
        var granted = true
        var asked = 0
        var failure: Exception? = null

        @Composable
        override fun permission() = CameraPermission(granted) { asked++ }

        @Composable
        override fun Scanner(light: Boolean, onCode: (String, Boolean) -> Unit, modifier: Modifier) {
            SideEffect { scanned = onCode }
            Box(modifier)
        }

        @Composable
        override fun PhotoTaker(
            light: Boolean,
            target: File?,
            onSharpness: (Sharpness) -> Unit,
            onTaken: (Result<File>) -> Unit,
            modifier: Modifier,
        ) {
            LaunchedEffect(target) {
                if (target == null) return@LaunchedEffect
                val problem = failure
                if (problem == null) drawLabel(target, blurry) else target.writeText("a medias")
                onTaken(if (problem == null) Result.success(target) else Result.failure(problem))
            }
            Box(modifier)
        }
    }
}

/** Etiqueta inventada, nítida o borrosa. */
private fun drawLabel(file: File, blurry: Boolean = false) {
    val scale = if (blurry) 10 else 1
    val image = Bitmap.createBitmap(1200 / scale, 1600 / scale, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image).apply {
        drawColor(Color.rgb(230, 217, 192))
        scale(1f / scale, 1f / scale)
    }
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 30, 30)
        textSize = 46f
    }
    repeat(24) { canvas.drawText("INGREDIENTES: harina de TRIGO (62 %), azúcar, sal", 40f, 90f + it * 62, ink) }
    val full = if (blurry) Bitmap.createScaledBitmap(image, 1200, 1600, true) else image
    file.outputStream().use { full.compress(Bitmap.CompressFormat.JPEG, 95, it) }
}
