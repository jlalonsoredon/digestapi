package com.digestapi.readingtest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun ReadingTestApp(model: AppModel) {
    MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(8.dp)) {
                model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when (val screen = model.screen) {
                    Screen.Labels -> LabelsScreen(model)
                    is Screen.Crop -> CropScreen(model, screen)
                    is Screen.Report -> ReportScreen(model, screen.text)
                }
            }
        }
    }
}

@Composable
private fun LabelsScreen(model: AppModel) {
    val labels = model.labels
    val absent = model.labelCount - labels.ids.size
    if (absent > 0 && !model.busy) Text("Faltan $absent etiquetas en el móvil")
    Text("${labels.cropped.size} de ${model.labelCount} recortes")
    Button(model::readEverything, enabled = model.canRead) { Text("Leer todo") }
    model.progress?.let {
        LinearProgressIndicator({ it.done.toFloat() / it.total }, Modifier.fillMaxWidth().keepScreenOn())
        Text("${it.done} de ${it.total} lecturas")
    }
    if (labels.finished) OutlinedButton(model::openReport, enabled = !model.busy) { Text("Ver informe") }
    if (labels.started) Text("Los recortes ya no se pueden cambiar: la lectura ha empezado.")
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(labels.ids) { id ->
            OutlinedButton(
                { model.openCrop(id) },
                Modifier.fillMaxWidth().testTag("etiqueta-$id"),
                enabled = !model.busy && !labels.started,
            ) { Text(if (id in labels.cropped) "$id: recortada" else "$id: sin recorte") }
        }
    }
}

@Composable
private fun ReportScreen(model: AppModel, text: String) {
    BackHandler { model.backToLabels() }
    OutlinedButton(model::backToLabels) { Text("Volver") }
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize()) { items(text.lines()) { Text(it, style = MaterialTheme.typography.bodySmall) } }
    }
}
