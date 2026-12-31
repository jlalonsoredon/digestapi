package com.digestapi.capture.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.components.Badge
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.LabelImage
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.theme.LocalPalette

/** Fotos de un borrador. */
@Composable
fun PhotosScreen(
    draft: Draft,
    photos: PhotoStore,
    onAdd: () -> Unit,
    onRecrop: (DraftPhoto) -> Unit,
    onRemove: (DraftPhoto) -> Unit,
    onClose: () -> Unit,
) {
    var removing by remember { mutableStateOf<DraftPhoto?>(null) }
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }

    /** Si el texto está corregido a mano, antes se avisa de que se puede perder. */
    fun change(action: () -> Unit) = if (draft.textEdited) waiting = action else action()

    Column(Modifier.fillMaxSize()) {
        TopBar(draft.name.ifBlank { draft.barcode.value }, onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Text(
                pluralStringResource(R.plurals.photos_count, Draft.MAX_PHOTOS, draft.photos.size, Draft.MAX_PHOTOS),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            draft.photos.forEachIndexed { index, photo ->
                PhotoCard(
                    index + 1, photo, photos, { change { onRecrop(photo) } }, { removing = photo }.takeIf { draft.photos.size > 1 },
                )
            }
            Text(
                stringResource(
                    when (draft.offStatus) {
                        OffStatus.UNCHECKED -> R.string.off_unchecked
                        OffStatus.ABSENT -> R.string.off_absent
                        OffStatus.PRESENT -> R.string.off_present
                    },
                ),
                color = LocalPalette.current.secondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (draft.canAddPhoto) {
            MainButton(
                stringResource(R.string.photos_add), { change(onAdd) }, Modifier.fillMaxWidth().padding(16.dp), icon = R.drawable.ic_add,
            )
        }
    }
    removing?.let { photo ->
        val close = { removing = null }
        Question(
            stringResource(R.string.photos_remove_title),
            stringResource(R.string.photos_remove_detail),
            stringResource(R.string.photos_remove_yes),
            onYes = {
                close()
                change { onRemove(photo) }
            },
            onNo = close,
            onDismiss = close,
        )
    }
    waiting?.let { action ->
        val close = { waiting = null }
        Question(
            stringResource(R.string.text_change_title),
            stringResource(R.string.text_change_detail),
            stringResource(R.string.proceed),
            onYes = {
                close()
                action()
            },
            onNo = close,
            onDismiss = close,
        )
    }
}

@Composable
private fun PhotoCard(number: Int, photo: DraftPhoto, photos: PhotoStore, onRecrop: () -> Unit, onRemove: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.card).padding(12.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        LabelImage(
            photos, photo.file, photo.crop, stringResource(R.string.photo_number, number),
            Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)),
        )
        if (photo.blurry) Badge(R.drawable.ic_warning, stringResource(R.string.blurry), warning = true)
        Text(
            stringResource(
                when (photo.reading) {
                    ReadState.PENDING -> R.string.reading_pending
                    ReadState.READ -> R.string.reading_done
                    ReadState.FAILED -> R.string.reading_failed
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftButton(stringResource(R.string.photos_recrop), onRecrop, Modifier.weight(1f), icon = R.drawable.ic_crop)
            if (onRemove != null) IconAction(R.drawable.ic_delete, stringResource(R.string.photos_remove, number), onRemove)
        }
    }
}
