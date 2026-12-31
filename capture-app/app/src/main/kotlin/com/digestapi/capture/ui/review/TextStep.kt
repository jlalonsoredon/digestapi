package com.digestapi.capture.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.domain.Step
import com.digestapi.capture.ui.components.LiteralInput
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton

@Composable
internal fun ColumnScope.TextStep(draft: Draft, model: ReviewModel, onPhotos: () -> Unit) {
    // Lo que se escribe manda en la pantalla y se guarda detrás, en orden.
    var text by remember { mutableStateOf(draft.text) }
    var name by remember { mutableStateOf(draft.name) }
    var brand by remember { mutableStateOf(draft.brand) }
    var losesList by remember { mutableStateOf(draft.itemsEdited) }
    var waiting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(draft.photos.map { it.reading to it.text }) { if (!draft.textEdited) text = draft.text }

    fun write(changed: String) {
        text = changed
        model.change(draft.barcode) { it.editText(changed) }
    }

    fun rename() {
        val (newName, newBrand) = name to brand
        model.change(draft.barcode) { it.named(newName, newBrand) }
    }

    StepBody(
        actions = {
            MainButton(
                stringResource(R.string.text_confirm),
                // Se confirma lo que se ve, no lo último que haya llegado a guardarse.
                { model.confirm(draft.named(name, brand).editText(text), Step.TEXT) },
                Modifier.fillMaxWidth(),
                enabled = text.isNotBlank() && draft.photos.none { it.reading == ReadState.PENDING },
            )
        },
    ) {
        if (draft.photos.any { it.reading == ReadState.PENDING }) {
            Text(stringResource(R.string.reading_pending), style = MaterialTheme.typography.bodyMedium)
        } else if (draft.photos.none { it.reading == ReadState.READ } && text.isBlank()) {
            Notice(R.drawable.ic_warning, stringResource(R.string.text_missing), stringResource(R.string.text_missing_detail))
        }
        OffNotice(draft.offStatus)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(name, R.string.text_name, Modifier.weight(1f)) {
                name = it
                rename()
            }
            Field(brand, R.string.text_brand, Modifier.weight(1f)) {
                brand = it
                rename()
            }
        }
        LiteralInput {
            OutlinedTextField(
                text,
                { if (losesList && it != text) waiting = it else if (it != text) write(it) },
                Modifier.fillMaxWidth().testTag("label-text"),
                label = { Text(stringResource(R.string.text_label)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                minLines = 4,
                // El texto es literal: el teclado no puede cambiar palabras de la etiqueta.
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                shape = RoundedCornerShape(16.dp),
            )
        }
        SoftButton(stringResource(R.string.photos_open), onPhotos, icon = R.drawable.ic_photos)
    }
    waiting?.let { changed ->
        val close = { waiting = null }
        Question(
            stringResource(R.string.list_change_title),
            stringResource(R.string.list_change_detail),
            stringResource(R.string.proceed),
            onYes = {
                close()
                losesList = false
                write(changed)
            },
            onNo = close,
            onDismiss = close,
        )
    }
}

@Composable
private fun Field(value: String, label: Int, modifier: Modifier, onChange: (String) -> Unit) = LiteralInput {
    OutlinedTextField(
        value,
        onChange,
        modifier,
        label = { Text(stringResource(label)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
    )
}
