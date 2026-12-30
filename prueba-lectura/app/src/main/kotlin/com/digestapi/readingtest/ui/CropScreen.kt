package com.digestapi.readingtest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private val REACH = 40.dp

@Composable
fun ColumnScope.CropScreen(model: AppModel, screen: Screen.Crop) {
    BackHandler(!model.busy) { model.backToLabels() }
    Text("Etiqueta ${screen.id}: marca los ingredientes y las trazas en castellano")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(model::backToLabels, enabled = !model.busy) { Text("Cancelar") }
        OutlinedButton(model::rotate, enabled = !model.busy) { Text("Girar") }
        Button(model::saveCrop, enabled = !model.busy) { Text("Guardar") }
    }
    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Alignment.Center) {
        val ratio = screen.photo.width.toFloat() / screen.photo.height
        Box(Modifier.aspectRatio(ratio)) {
            val image = remember(screen.photo) { screen.photo.asImageBitmap() }
            Image(image, "Foto de la etiqueta ${screen.id}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(
                Modifier.fillMaxSize().testTag("recorte").pointerInput(screen.photo) {
                    var grip = Grip.ALL
                    detectDragGestures(
                        onDragStart = { start ->
                            val rect = (model.screen as? Screen.Crop)?.rect ?: CropRect.START
                            grip = rect.gripAt(
                                start.x / size.width,
                                start.y / size.height,
                                REACH.toPx() / size.width,
                                REACH.toPx() / size.height,
                            )
                        },
                    ) { change, amount ->
                        change.consume()
                        model.drag(grip, amount.x / size.width, amount.y / size.height)
                    }
                },
            ) { drawCrop(screen.rect) }
        }
    }
}

private fun DrawScope.drawCrop(rect: CropRect) {
    val left = rect.left * size.width
    val top = rect.top * size.height
    val right = rect.right * size.width
    val bottom = rect.bottom * size.height
    val shade = Color.Black.copy(alpha = 0.5f)
    drawRect(shade, Offset.Zero, Size(size.width, top))
    drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
    drawRect(shade, Offset(0f, top), Size(left, bottom - top))
    drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
    drawRect(Color.Yellow, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
    listOf(left, right).forEach { x ->
        listOf(top, bottom).forEach { y -> drawCircle(Color.Yellow, 9.dp.toPx(), Offset(x, y), style = Stroke(3.dp.toPx())) }
    }
}
