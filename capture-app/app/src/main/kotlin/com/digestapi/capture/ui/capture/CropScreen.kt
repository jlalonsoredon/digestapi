package com.digestapi.capture.ui.capture

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Corner
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.Screen
import com.digestapi.capture.ui.components.Hint
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.components.rememberCrop
import com.digestapi.capture.ui.theme.LocalPalette

@Composable
fun CropScreen(
    shown: Screen.Crop,
    photos: PhotoStore,
    onMove: (CropArea) -> Unit,
    onMoved: () -> Unit,
    onRepeat: () -> Unit,
    onSave: (another: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val photo by rememberCrop(photos, shown.file, CropArea.FULL)
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.crop_title), onClose)
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(ViewShape).background(CameraBackground).padding(24.dp),
            Alignment.Center,
        ) {
            photo?.let { CropEditor(it, shown.area, onMove, onMoved) }
        }
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            if (shown.sharpness == Sharpness.BLURRY) {
                Notice(R.drawable.ic_warning, stringResource(R.string.crop_blurry), stringResource(R.string.crop_blurry_detail))
            }
            Hint(R.drawable.ic_lock, stringResource(R.string.crop_private))
            val ready = !shown.saving
            if (!shown.existing && !shown.lastPhoto) {
                SoftButton(stringResource(R.string.crop_save_again), { onSave(true) }, Modifier.fillMaxWidth(), ready)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown.existing) {
                    SoftButton(stringResource(R.string.cancel), onClose, Modifier.weight(1f), ready)
                    MainButton(stringResource(R.string.crop_save_change), { onSave(false) }, Modifier.weight(1f), ready)
                } else {
                    SoftButton(stringResource(R.string.crop_repeat), onRepeat, Modifier.weight(1f), ready)
                    MainButton(stringResource(R.string.crop_save), { onSave(false) }, Modifier.weight(1f), ready)
                }
            }
        }
    }
}

@Composable
private fun CropEditor(photo: ImageBitmap, area: CropArea, onMove: (CropArea) -> Unit, onMoved: () -> Unit) {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val ratio = photo.width.toFloat() / photo.height
        val width = minOf(maxWidth, maxHeight * ratio)
        val height = width / ratio
        Box(Modifier.size(width, height)) {
            Image(
                photo,
                null,
                Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    val corner = Offset(area.left * size.width, area.top * size.height)
                    val crop = Size((area.right - area.left) * size.width, (area.bottom - area.top) * size.height)
                    clipRect(corner.x, corner.y, corner.x + crop.width, corner.y + crop.height, ClipOp.Difference) {
                        drawRect(Color.Black.copy(alpha = 0.6f))
                    }
                },
            )
            Corner.entries.forEach { corner ->
                val x = if (corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT) area.left else area.right
                val y = if (corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT) area.top else area.bottom
                val half = HANDLE / 2
                Handle(corner, area, onMove, onMoved, width.inPixels(), height.inPixels(), Modifier.offset(width * x - half, height * y - half))
            }
        }
    }
}

@Composable
private fun Handle(
    corner: Corner,
    area: CropArea,
    onMove: (CropArea) -> Unit,
    onMoved: () -> Unit,
    photoWidth: Float,
    photoHeight: Float,
    modifier: Modifier,
) {
    val palette = LocalPalette.current
    val current by rememberUpdatedState(area)
    val move by rememberUpdatedState(onMove)
    val moved by rememberUpdatedState(onMoved)
    val name = stringResource(
        when (corner) {
            Corner.TOP_LEFT -> R.string.corner_top_left
            Corner.TOP_RIGHT -> R.string.corner_top_right
            Corner.BOTTOM_LEFT -> R.string.corner_bottom_left
            Corner.BOTTOM_RIGHT -> R.string.corner_bottom_right
        },
    )
    // Con el lector de pantalla no se arrastra: cada esquina se mueve con acciones.
    val actions = listOf(
        Triple(stringResource(R.string.move_up), 0f, -STEP),
        Triple(stringResource(R.string.move_down), 0f, STEP),
        Triple(stringResource(R.string.move_left), -STEP, 0f),
        Triple(stringResource(R.string.move_right), STEP, 0f),
    ).map { (label, x, y) ->
        CustomAccessibilityAction(label) {
            move(current.moving(corner, x, y))
            moved()
            true
        }
    }
    Box(
        modifier.size(HANDLE).semantics {
            contentDescription = name
            customActions = actions
        }.pointerInput(corner, photoWidth, photoHeight) {
            detectDragGestures(onDragEnd = { moved() }, onDragCancel = { moved() }) { change, drag ->
                change.consume()
                move(current.moving(corner, drag.x / photoWidth, drag.y / photoHeight))
            }
        },
        Alignment.Center,
    ) {
        Box(Modifier.size(24.dp).background(palette.onLabel, CircleShape).border(5.dp, palette.highlight, CircleShape))
    }
}

@Composable
private fun androidx.compose.ui.unit.Dp.inPixels() = with(LocalDensity.current) { toPx() }

private val HANDLE = 48.dp
private const val STEP = 0.03f
