package com.digestapi.capture.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.lifecycle.viewModelScope
import com.digestapi.capture.camera.CameraPermission
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.SyncServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.network.OffLookup
import com.digestapi.capture.network.OffResult
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.OutgoingStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.FakeServer
import com.digestapi.capture.sync.KeyVault
import com.digestapi.capture.sync.Sender
import com.digestapi.capture.sync.TableFile
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/** Cámaras inventadas: el código y la foto los pone la prueba. */
internal class FakeCameras : Cameras {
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

/** Etiqueta inventada, nítida o borrosa. */
internal fun drawLabel(file: File, blurry: Boolean = false) {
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

/** Tabla inventada, con lo justo para las pruebas. */
internal fun smallTable() = IngredientTable.parse(
    """
    #version	prueba-1
    en:wheat-flour	1	Harina de trigo	GLUTEN
    en:sugar	1	Azúcar	
    en:salt	1	Sal	
    en:emulsifier	1	Emulgente	
    en:soya-lecithin	1	Lecitina de soja	SOY
    """.trimIndent(),
)

/** Para el modelo y espera a que termine: la base no se puede cerrar con una consulta en marcha. */
internal fun CaptureViewModel.stop() = runBlocking { viewModelScope.coroutineContext.job.cancelAndJoin() }

/** El teclado del sistema mueve los botones mientras sube y la prueba pulsaría donde ya no están. Escribir sigue funcionando. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun WithoutKeyboard(content: @Composable () -> Unit) = InterceptPlatformTextInput({ _, _ -> awaitCancellation() }, content)

/** Open Food Facts inventado. Mientras [hold] tenga valor, no contesta. */
internal class FakeOff(var result: OffResult = OffResult.Unknown) : OffLookup {
    val asked = mutableListOf<String>()
    var hold: CompletableDeferred<Unit>? = null

    override suspend fun lookup(barcode: Barcode): OffResult {
        asked += barcode.value
        hold?.await()
        return result
    }
}

/** Sin clave y con una wifi. Nada se envía solo: las pruebas llaman a [SyncServices.sender] cuando quieren. */
internal fun fakeSync(
    database: CaptureDatabase,
    photos: PhotoStore,
    server: FakeServer = FakeServer(),
    connection: Flow<Connection> = flowOf(Connection.WIFI),
    schedule: (Boolean) -> Unit = {},
): SyncServices {
    val outgoing = OutgoingStore(database)
    val folder = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
    val keys = KeyVault(File(folder, "clave-${UUID.randomUUID()}"), "prueba-pantallas")
    return SyncServices(outgoing, keys, server, Sender(outgoing, keys, server, photos), connection, TableFile(File(folder, "tabla-${UUID.randomUUID()}")), schedule)
}
