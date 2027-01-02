package com.digestapi.capture.ui.repeated

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.domain.wordsOnlyIn
import com.digestapi.capture.ui.Screen
import com.digestapi.capture.ui.components.Choice
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.components.dateOf
import com.digestapi.capture.ui.components.dayOf
import com.digestapi.capture.ui.theme.LocalPalette

/** El producto no está en el móvil, pero sí en nuestra base. Mirarlo no guarda nada. */
@Composable
fun InBaseScreen(shown: Screen.InBase, model: BaseModel, onScan: () -> Unit, onClose: () -> Unit) {
    val product = shown.found.product
    val last = product.versions.last()
    val withdrawal = product.withdrawal
    val enabled = !shown.working
    ProductPage(
        last.barcode.value,
        onClose,
        actions = {
            if (withdrawal == null) {
                MainButton(stringResource(R.string.scan_another), onScan, Modifier.fillMaxWidth(), enabled, R.drawable.ic_scan)
            } else {
                MainButton(stringResource(R.string.withdraw_recover), model::recover, Modifier.fillMaxWidth(), enabled, R.drawable.ic_retry)
                SoftButton(stringResource(R.string.scan_another), onScan, Modifier.fillMaxWidth(), enabled, R.drawable.ic_scan)
            }
        },
    ) {
        Title(if (withdrawal == null) stringResource(R.string.base_found) else last.name)
        if (shown.failed) BringFailed()
        if (withdrawal != null) {
            WithdrawnNotice(withdrawal)
            Text(stringResource(R.string.base_withdrawn_effect), style = MaterialTheme.typography.bodyLarge)
            Secondary(stringResource(R.string.base_recover_detail, last.number, dayOf(last.approvedAt)))
        } else {
            Card {
                Text(last.name, style = MaterialTheme.typography.headlineSmall)
                Text(last.text, style = MaterialTheme.typography.bodyLarge)
                Secondary(stringResource(R.string.base_version, last.number, dayOf(last.approvedAt)))
            }
            Subtitle(stringResource(R.string.base_only_if))
            ReasonCards(enabled, model::labelChanged, model::fixError)
        }
    }
}

/** Borrador capturado sin conexión de un producto que ya estaba. */
@Composable
fun DraftInBaseScreen(draft: Draft, shown: Screen.DraftInBase, model: BaseModel, onDelete: () -> Unit, onClose: () -> Unit) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val last = shown.found?.product?.versions?.last()
    val enabled = !shown.working
    ProductPage(
        draft.name.ifBlank { draft.barcode.value },
        onClose,
        actions = {
            if (shown.found == null && shown.failed) RetryButton(model::retry)
            SoftButton(stringResource(R.string.base_later), onClose, Modifier.fillMaxWidth(), enabled)
        },
    ) {
        Title(stringResource(R.string.base_draft))
        when {
            last != null -> Text(stringResource(R.string.base_draft_detail, last.number, dayOf(last.approvedAt)), style = MaterialTheme.typography.bodyLarge)
            shown.failed -> NoConnection()
            else -> Waiting()
        }
        if (last != null && shown.failed) BringFailed()
        shown.found?.product?.withdrawal?.let { WithdrawnNotice(it) }
        Subtitle(stringResource(R.string.base_same))
        ReasonCard(R.drawable.ic_delete, stringResource(R.string.base_delete), stringResource(R.string.base_delete_detail), enabled) { deleting = true }
        if (last != null) {
            Subtitle(stringResource(R.string.base_continue, last.number + 1))
            ReasonCards(enabled, { model.keepDraft(Reason.LABEL_CHANGED) }, { model.keepDraft(Reason.ERROR_FIXED) })
        }
    }
    if (deleting) {
        Question(
            stringResource(R.string.draft_delete_title), stringResource(R.string.draft_delete_detail), stringResource(R.string.draft_delete_yes),
            onYes = {
                deleting = false
                onDelete()
            },
            onNo = { deleting = false },
            onDismiss = { deleting = false },
        )
    }
}

/** [mine] es la última versión del móvil que no ha llegado al servidor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConflictScreen(mine: Version, shown: Screen.InConflict, model: BaseModel, onClose: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf<Reason?>(null) }
    var refusing by rememberSaveable { mutableStateOf(false) }
    val server = shown.found?.product
    val theirs = server?.versions?.last()
    val withdrawal = server?.withdrawal
    val enabled = !shown.working
    ProductPage(
        mine.name,
        onClose,
        actions = {
            if (theirs == null) {
                if (shown.failed) RetryButton(model::retry)
            } else {
                MainButton(
                    stringResource(if (withdrawal == null) R.string.conflict_send else R.string.conflict_recover, theirs.number + 1),
                    { reason?.let(model::sendMine) }, Modifier.fillMaxWidth(), enabled && reason != null, R.drawable.ic_up,
                )
                SoftButton(stringResource(R.string.conflict_keep), { refusing = true }, Modifier.fillMaxWidth(), enabled)
            }
        },
    ) {
        Title(stringResource(if (withdrawal == null) R.string.conflict_title else R.string.conflict_withdrawn))
        if (theirs == null) {
            if (shown.failed) NoConnection() else Waiting()
            return@ProductPage
        }
        Text(stringResource(R.string.conflict_detail), style = MaterialTheme.typography.bodyLarge)
        if (shown.failed) BringFailed()
        if (withdrawal != null) WithdrawnNotice(withdrawal)
        Compared(stringResource(R.string.conflict_theirs, theirs.number), theirs, mine, dayOf(theirs.approvedAt))
        Compared(stringResource(R.string.conflict_mine), mine, theirs, dateOf(mine.approvedAt))
        Subtitle(stringResource(R.string.conflict_why))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.conflict_changed), reason == Reason.LABEL_CHANGED, { reason = Reason.LABEL_CHANGED })
            Choice(stringResource(R.string.known_fix), reason == Reason.ERROR_FIXED, { reason = Reason.ERROR_FIXED })
        }
    }
    if (refusing && theirs != null) {
        Question(
            stringResource(R.string.conflict_delete_title), stringResource(R.string.conflict_delete_detail, theirs.number),
            stringResource(R.string.conflict_delete_yes),
            onYes = {
                refusing = false
                model.keepServer()
            },
            onNo = { refusing = false },
            onDismiss = { refusing = false },
        )
    }
}

/** Mientras llega un producto por revisar que no está en el móvil. */
@Composable
fun BringingScreen(name: String, failed: Boolean, onRetry: () -> Unit, onClose: () -> Unit) =
    ProductPage(name, onClose, actions = { if (failed) RetryButton(onRetry) }) { if (failed) BringFailed() else Waiting() }

/** Una de las dos versiones, con lo que la otra no lleva resaltado. */
@Composable
private fun Compared(title: String, version: Version, other: Version, date: String) = Card {
    Secondary(title)
    if (version.name != other.name || version.brand != other.brand) {
        Text(listOf(version.name, version.brand).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
    }
    Text(marked(version.text, wordsOnlyIn(version.text, other.text)), style = MaterialTheme.typography.bodyLarge)
    Answer(stringResource(R.string.step_contains), version.contains, other.contains)
    Answer(stringResource(R.string.step_traces), version.traces, other.traces)
    Secondary(date)
}

@Composable
private fun Answer(title: String, answer: AllergenAnswer, other: AllergenAnswer) {
    val text = when (answer) {
        is AllergenAnswer.Listed -> null
        AllergenAnswer.NoneStated -> stringResource(R.string.answer_none)
        AllergenAnswer.Unchecked -> stringResource(R.string.answer_unchecked)
    }
    val names = (answer as? AllergenAnswer.Listed)?.allergens.orEmpty().sorted().map { it to it.label.lowercase() }
    val theirs: Set<Allergen> = (other as? AllergenAnswer.Listed)?.allergens.orEmpty()
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$title: ") }
            if (text != null) append(if (answer == other) AnnotatedString(text.lowercase()) else marked(text.lowercase(), listOf(text.indices)))
            names.forEachIndexed { index, (allergen, name) ->
                if (index > 0) append(", ")
                append(if (allergen in theirs) AnnotatedString(name) else marked(name, listOf(name.indices)))
            }
        },
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun marked(text: String, places: List<IntRange>): AnnotatedString {
    val palette = LocalPalette.current
    return buildAnnotatedString {
        append(text)
        places.forEach { addStyle(SpanStyle(palette.onHighlight, background = palette.highlight), it.first, it.last + 1) }
    }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)

@Composable
private fun Subtitle(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.card).padding(20.dp), Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
private fun ReasonCards(enabled: Boolean, onChanged: () -> Unit, onFix: () -> Unit) {
    ReasonCard(R.drawable.ic_camera, stringResource(R.string.known_changed), stringResource(R.string.known_changed_detail), enabled, onChanged)
    ReasonCard(R.drawable.ic_edit, stringResource(R.string.known_fix), stringResource(R.string.base_fix_detail), enabled, onFix)
}

@Composable
private fun WithdrawnNotice(withdrawal: Withdrawal) = Notice(
    R.drawable.ic_warning, stringResource(R.string.base_withdrawn), stringResource(R.string.withdrawn_detail, dayOf(withdrawal.at), withdrawal.reason),
)

@Composable
private fun BringFailed() = Notice(
    R.drawable.ic_warning, stringResource(R.string.base_bring_failed), stringResource(R.string.base_bring_failed_detail),
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun NoConnection() = Notice(
    R.drawable.ic_warning, stringResource(R.string.base_no_connection), stringResource(R.string.base_no_connection_detail),
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun Waiting() = Text(stringResource(R.string.base_checking), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun RetryButton(onRetry: () -> Unit) =
    MainButton(stringResource(R.string.base_retry), onRetry, Modifier.fillMaxWidth(), icon = R.drawable.ic_retry)
