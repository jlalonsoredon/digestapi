package com.digestapi.capture.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.digestapi.capture.domain.Sharpness
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.awaitCancellation

/** La cámara trasera del móvil. */
class DeviceCameras : Cameras {
    @Composable
    override fun permission(): CameraPermission {
        val context = LocalContext.current
        val activity = LocalActivity.current
        fun check() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        var granted by remember { mutableStateOf(check()) }
        // Se puede conceder desde los ajustes y volver a la app.
        LifecycleResumeEffect(Unit) {
            granted = check()
            onPauseOrDispose { }
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
            granted = result
            // Si Android ya no pregunta, solo se puede dar desde los ajustes.
            if (!result && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false) {
                val settings = Uri.fromParts("package", context.packageName, null)
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settings))
            }
        }
        return CameraPermission(granted) { launcher.launch(Manifest.permission.CAMERA) }
    }

    @Composable
    override fun Scanner(light: Boolean, onCode: (String, Boolean) -> Unit, modifier: Modifier) {
        val current by rememberUpdatedState(onCode)
        val analyzer = remember { BarcodeAnalyzer { code, upcE -> current(code, upcE) } }
        DisposableEffect(analyzer) { onDispose { analyzer.close() } }
        CameraView(light, remember(analyzer) { listOf(analysis(analyzer)) }, modifier)
    }

    @Composable
    override fun PhotoTaker(
        light: Boolean,
        target: File?,
        onSharpness: (Sharpness) -> Unit,
        onTaken: (Result<File>) -> Unit,
        modifier: Modifier,
    ) {
        val context = LocalContext.current
        val currentSharpness by rememberUpdatedState(onSharpness)
        val currentTaken by rememberUpdatedState(onTaken)
        val executor = remember { ContextCompat.getMainExecutor(context) }
        val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
        val useCases = remember {
            val sharpness = ImageAnalysis.Analyzer { image ->
                val result = image.use(::sharpnessOf)
                executor.execute { currentSharpness(result) }
            }
            listOf(capture, analysis(sharpness))
        }
        LaunchedEffect(target) {
            if (target == null) return@LaunchedEffect
            capture.takePicture(
                ImageCapture.OutputFileOptions.Builder(target).build(),
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) = currentTaken(Result.success(target))
                    override fun onError(exception: ImageCaptureException) = currentTaken(Result.failure(exception))
                },
            )
        }
        CameraView(light, useCases, modifier)
    }

    @Composable
    private fun CameraView(light: Boolean, useCases: List<UseCase>, modifier: Modifier) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        var request by remember { mutableStateOf<SurfaceRequest?>(null) }
        var camera by remember { mutableStateOf<Camera?>(null) }
        LaunchedEffect(owner, useCases) {
            val provider = ProcessCameraProvider.awaitInstance(context)
            val preview = Preview.Builder().build().apply { setSurfaceProvider { request = it } }
            val all = (useCases + preview).toTypedArray()
            try {
                camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, *all)
                awaitCancellation()
            } finally {
                provider.unbind(*all)
            }
        }
        LaunchedEffect(camera, light) { camera?.cameraControl?.enableTorch(light) }
        Box(modifier) { request?.let { CameraXViewfinder(it, Modifier.fillMaxSize()) } }
    }

    private fun analysis(analyzer: ImageAnalysis.Analyzer): ImageAnalysis =
        ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            .apply { setAnalyzer(analysisExecutor, analyzer) }

    private companion object {
        val analysisExecutor = Executors.newSingleThreadExecutor()
    }
}

/** El primer plano de la imagen de la cámara es la luminosidad. */
private fun sharpnessOf(image: ImageProxy): Sharpness {
    val plane = image.planes[0]
    val buffer = plane.buffer
    return Sharpness.measure(image.width, image.height) { x, y -> buffer.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF }
}
