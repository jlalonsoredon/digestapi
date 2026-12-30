package com.digestapi.readingtest

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.dnn.Dnn

/** Viabilidad: los tres motores cargan y funcionan en Android sin permiso de Internet. */
@RunWith(AndroidJUnit4::class)
class EnginesSmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun laAppNoTienePermisoDeInternet() = assertEquals(
        PackageManager.PERMISSION_DENIED,
        context.checkSelfPermission(Manifest.permission.INTERNET),
    )

    @Test
    fun openCvEjecutaLosModelosDePaddle() {
        assertTrue(OpenCVLoader.initLocal())
        assertEquals(listOf(1, 1, 96, 320), outputShape("det.onnx", intArrayOf(1, 3, 96, 320)))
        assertEquals(838, outputShape("rec.onnx", intArrayOf(1, 3, 48, 320)).last())
    }

    @Test
    fun tesseractLeeEnCastellano() {
        val data = File(context.filesDir, "tesseract")
        val target = File(data, "tessdata/spa.traineddata").apply { parentFile!!.mkdirs() }
        copyAsset("models/tessdata/spa.traineddata", target)
        val api = TessBaseAPI()
        assertTrue(api.init(data.path, "spa"))
        api.setImage(textImage())
        val text = api.utF8Text
        api.recycle()
        assertContains(text, "azúcar")
    }

    @Test
    fun mlKitLeeSinInternet() {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = Tasks.await(
            reader.process(InputImage.fromBitmap(textImage(), 0)), 30, TimeUnit.SECONDS,
        )
        reader.close()
        assertContains(result.text, "azúcar")
    }

    private fun outputShape(model: String, input: IntArray): List<Int> {
        val file = File(context.filesDir, model)
        copyAsset("models/paddle/$model", file)
        val net = Dnn.readNetFromONNX(file.path)
        net.setInput(Mat(input, CvType.CV_32F, Scalar(0.0)))
        val output = net.forward()
        return List(output.dims()) { output.size(it) }
    }

    private fun copyAsset(name: String, target: File) {
        context.assets.open(name).use { source -> target.outputStream().use(source::copyTo) }
    }

    private fun textImage(): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 160, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 48f
        }
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            drawText("harina de maíz 6,4%, azúcar, sal", 30f, 95f, paint)
        }
        return bitmap
    }
}
