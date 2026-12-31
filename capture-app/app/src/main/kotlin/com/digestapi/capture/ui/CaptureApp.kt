package com.digestapi.capture.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.R
import com.digestapi.capture.ui.capture.CropScreen
import com.digestapi.capture.ui.capture.PhotosScreen
import com.digestapi.capture.ui.capture.ScanScreen
import com.digestapi.capture.ui.capture.TakePhotoScreen
import com.digestapi.capture.ui.capture.TypeCodeScreen
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.home.HomeScreen
import com.digestapi.capture.ui.theme.LocalPalette

@Composable
fun CaptureApp(model: CaptureViewModel, services: CaptureServices) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val drafts by model.pending.collectAsStateWithLifecycle()
    val saveFailed by model.saveFailed.collectAsStateWithLifecycle()
    BackHandler(enabled = screen != Screen.Home, onBack = model::back)
    Box(Modifier.fillMaxSize().background(LocalPalette.current.background).safeDrawingPadding()) {
        when (val shown = screen) {
            Screen.Home -> HomeScreen(drafts, services.photos, model::openScan, model::openPhotos)
            is Screen.Scan -> ScanScreen(shown.problem, services.cameras, model::scanned, model::openTyping, model::back)
            is Screen.TypeCode -> TypeCodeScreen(shown.problem, model::typed, model::back)
            is Screen.TakePhoto -> TakePhotoScreen(shown.target, services.cameras, model::shoot, model::taken, model::back)
            is Screen.Crop -> CropScreen(
                shown, services.photos, model::moveCrop, model::measure, model::repeatPhoto, model::saveCrop, model::back,
            )
            is Screen.Photos -> drafts?.find { it.barcode == shown.barcode }?.let { draft ->
                PhotosScreen(
                    draft,
                    services.photos,
                    onAdd = { model.addPhoto(draft.barcode) },
                    onRecrop = { model.recrop(draft.barcode, it) },
                    onRemove = { model.removePhoto(draft.barcode, it.file) },
                    onClose = model::back,
                )
            }
        }
    }
    if (saveFailed) {
        Question(
            stringResource(R.string.save_failed),
            stringResource(R.string.save_failed_detail),
            stringResource(R.string.close),
            onYes = model::dismissFailure,
            onNo = null,
            onDismiss = model::dismissFailure,
        )
    }
}
