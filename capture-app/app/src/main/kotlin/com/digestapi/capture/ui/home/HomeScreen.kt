package com.digestapi.capture.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.components.Badge
import com.digestapi.capture.ui.components.Hint
import com.digestapi.capture.ui.components.LabelImage
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.synonyms.DoubtfulProduct
import com.digestapi.capture.ui.synonyms.namesOf
import com.digestapi.capture.ui.theme.LocalPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HomeActions(
    val scan: () -> Unit,
    val open: (Barcode) -> Unit,
    val doubt: (Barcode) -> Unit,
    val backups: () -> Unit,
    val ingredients: () -> Unit,
)

@Composable
fun HomeScreen(
    drafts: List<Draft>?,
    doubtful: List<DoubtfulProduct>?,
    approved: Int,
    daysWaiting: Long?,
    photos: PhotoStore,
    actions: HomeActions,
) {
    Box(Modifier.fillMaxSize()) {
        // Nulo solo mientras se leen: no se dice que no hay nada antes de saberlo.
        if (drafts != null && doubtful != null) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Heading(drafts.size + doubtful.size) }
                items(doubtful, { "doubt-${it.version.barcode.value}" }) { Doubtful(it, photos) { actions.doubt(it.version.barcode) } }
                drafts.firstOrNull()?.let { item(it.barcode.value) { FirstDraft(it, photos) { actions.open(it.barcode) } } }
                items(drafts.drop(1), { it.barcode.value }) { draft -> OtherDraft(draft, photos) { actions.open(draft.barcode) } }
                val ready = approved - doubtful.size
                if (ready > 0) {
                    item { Hint(R.drawable.ic_check, pluralStringResource(R.plurals.home_approved, ready, ready), Modifier.padding(4.dp)) }
                }
                if (daysWaiting != null) {
                    item {
                        Notice(
                            R.drawable.ic_download,
                            pluralStringResource(R.plurals.backup_reminder, daysWaiting.toInt(), daysWaiting),
                            stringResource(R.string.backup_reminder_detail),
                            Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = actions.backups),
                        )
                    }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton(stringResource(R.string.backups), actions.backups, icon = R.drawable.ic_download)
                        SoftButton(stringResource(R.string.ingredients), actions.ingredients)
                    }
                }
            }
        }
        MainButton(
            stringResource(R.string.scan), actions.scan, Modifier.align(Alignment.BottomCenter).padding(24.dp), icon = R.drawable.ic_scan,
        )
    }
}

@Composable
private fun Heading(count: Int) {
    val title = if (count == 0) stringResource(R.string.home_empty) else pluralStringResource(R.plurals.home_pending, count, count)
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        if (count == 0) {
            Text(
                stringResource(R.string.home_empty_detail), color = LocalPalette.current.secondary, style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

/** Aprobado, pero un sinónimo le trae un alérgeno sin marcar. */
@Composable
private fun Doubtful(product: DoubtfulProduct, photos: PhotoStore, onOpen: () -> Unit) {
    val version = product.version
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.warning).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 64.dp).padding(12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        LabelImage(photos, version.photos.first().file, CropArea.FULL, null, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f)) {
            Text(version.name, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(18.dp), palette.text)
                Text(
                    stringResource(R.string.doubt_badge, namesOf(product.doubts.map { it.allergen }.toSet())),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), palette.text)
    }
}

@Composable
private fun FirstDraft(draft: Draft, photos: PhotoStore, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.card).padding(12.dp)) {
        val photo = draft.photos.first()
        LabelImage(photos, photo.file, photo.crop, null, Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(16.dp)))
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            NameAndDate(draft, Modifier.weight(1f))
            MainButton(stringResource(R.string.review), onOpen)
        }
    }
}

@Composable
private fun OtherDraft(draft: Draft, photos: PhotoStore, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 64.dp).padding(4.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        val photo = draft.photos.first()
        LabelImage(photos, photo.file, photo.crop, null, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
        NameAndDate(draft, Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), LocalPalette.current.text)
    }
}

@Composable
private fun NameAndDate(draft: Draft, modifier: Modifier) {
    FlowRow(modifier, Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Column {
            Text(draft.name.ifBlank { stringResource(R.string.unnamed) }, style = MaterialTheme.typography.titleMedium)
            Text(dateOf(draft.createdAt), color = LocalPalette.current.secondary, style = MaterialTheme.typography.bodyMedium)
        }
        if (draft.photos.any { it.blurry }) Badge(R.drawable.ic_warning, stringResource(R.string.blurry), warning = true)
        if (draft.offStatus == OffStatus.PRESENT) Badge(R.drawable.ic_warning, stringResource(R.string.off_present_badge), warning = true)
    }
}

@Composable
private fun dateOf(instant: Instant): String {
    val moment = instant.atZone(ZoneId.systemDefault())
    val time = TIME.format(moment)
    return when (moment.toLocalDate()) {
        LocalDate.now() -> stringResource(R.string.today_at, time)
        LocalDate.now().minusDays(1) -> stringResource(R.string.yesterday_at, time)
        else -> DATE.format(moment)
    }
}

private val SPANISH = Locale.forLanguageTag("es")
private val TIME = DateTimeFormatter.ofPattern("H:mm", SPANISH)
private val DATE = DateTimeFormatter.ofPattern("d 'de' MMMM, H:mm", SPANISH)
