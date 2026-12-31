package com.digestapi.capture.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenProposal
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.FoundAllergen
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.PlaceProposal
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.toggleContains
import com.digestapi.capture.domain.toggleTraces
import com.digestapi.capture.ui.components.Choice
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.theme.LocalPalette

/** Pasos «Contiene» y «Trazas». */
@Composable
internal fun ColumnScope.AllergenStep(draft: Draft, step: Step, table: IngredientTable?, model: ReviewModel) {
    if (table == null) {
        StepBody({}) { Text(stringResource(R.string.loading), style = MaterialTheme.typography.bodyMedium) }
        return
    }
    val traces = step == Step.TRACES
    val proposal = remember(draft.text, draft.items, table) { AllergenProposal.of(draft.text, table, draft.items) }
    val place = if (traces) proposal.traces else proposal.contains
    val answer = if (traces) draft.traces else draft.contains
    val unmarked = place.unmarked(answer)
    var asking by remember { mutableStateOf(false) }

    fun choose(chosen: AllergenAnswer) = model.change(draft.barcode) { if (traces) it.answerTraces(chosen) else it.answerContains(chosen) }
    fun toggle(allergen: Allergen) = model.change(draft.barcode) { if (traces) it.toggleTraces(allergen) else it.toggleContains(allergen) }

    StepBody(
        actions = {
            MainButton(
                stringResource(if (traces) R.string.traces_confirm else R.string.contains_confirm),
                { if (unmarked.isEmpty()) model.confirm(draft, step) else asking = true },
                Modifier.fillMaxWidth(),
                enabled = answer != null,
            )
        },
    ) {
        if (!traces) UnrecognizedNotice(table.unrecognized(draft.items))
        Text(
            stringResource(if (traces) R.string.traces_title else R.string.contains_title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        if (place.found.isNotEmpty()) MarkedText(place)
        val marked = (answer as? AllergenAnswer.Listed)?.allergens.orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            place.found.forEach { found -> FoundRow(found, traces, found.allergen in marked) { toggle(found.allergen) } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val found = place.found.map { it.allergen }
            Allergen.entries.filter { it !in found }.forEach { Choice(it.shown, it in marked, { toggle(it) }) }
        }
        HorizontalDivider(color = LocalPalette.current.line)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.answer_none), answer == AllergenAnswer.NoneStated, { choose(AllergenAnswer.NoneStated) })
            Choice(stringResource(R.string.answer_unchecked), answer == AllergenAnswer.Unchecked, { choose(AllergenAnswer.Unchecked) })
        }
        Text(
            stringResource(if (place.found.isEmpty()) R.string.found_nothing else R.string.found_hint),
            color = LocalPalette.current.secondary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (asking) {
        val close = { asking = false }
        Question(
            pluralStringResource(R.plurals.unmarked_title, unmarked.size, joined(unmarked.map { it.label }).replaceFirstChar { it.uppercase() }),
            stringResource(R.string.unmarked_detail),
            stringResource(R.string.unmarked_yes),
            onYes = {
                close()
                model.confirm(draft, step)
            },
            onNo = close,
            onDismiss = close,
        )
    }
}

@Composable
private fun UnrecognizedNotice(items: List<ListItem>) {
    if (items.isEmpty()) return
    Notice(
        R.drawable.ic_help,
        pluralStringResource(R.plurals.unrecognized_notice, items.size, items.size),
        pluralStringResource(R.plurals.unrecognized_notice_detail, items.size, items.joinToString(", ") { it.name }),
    )
}

/** La parte de la etiqueta que se mira, con las palabras que motivan cada alérgeno subrayadas. */
@Composable
private fun MarkedText(place: PlaceProposal) {
    val palette = LocalPalette.current
    Text(
        buildAnnotatedString {
            append(place.text)
            val mark = SpanStyle(palette.onHighlight, fontWeight = FontWeight.SemiBold, background = palette.highlight)
            place.marks.forEach { addStyle(mark, it.first, it.last + 1) }
        },
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.label).padding(12.dp),
        color = palette.onLabel,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun FoundRow(found: FoundAllergen, quoted: Boolean, marked: Boolean, onToggle: () -> Unit) {
    val palette = LocalPalette.current
    val reasons = found.reasons.map { if (quoted) stringResource(R.string.found_quote, it) else it }.joinToString(", ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (marked) palette.soft else palette.warning)
            .toggleable(marked, role = Role.Checkbox) { onToggle() }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            buildAnnotatedString {
                append(stringResource(R.string.found_reason, found.allergen.shown, reasons))
                addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), 0, found.allergen.shown.length)
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (marked) {
            Icon(
                painterResource(R.drawable.ic_check), null,
                Modifier.size(26.dp).clip(CircleShape).background(palette.primary).padding(4.dp), palette.onPrimary,
            )
        } else {
            Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(20.dp), palette.text)
            Text(stringResource(R.string.found_unmarked), style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal val Allergen.shown get() = label.replaceFirstChar { it.uppercase() }

/** «a, b y c». */
@Composable
internal fun joined(parts: List<String>): String =
    if (parts.size < 2) parts.joinToString() else stringResource(R.string.list_and, parts.dropLast(1).joinToString(", "), parts.last())
