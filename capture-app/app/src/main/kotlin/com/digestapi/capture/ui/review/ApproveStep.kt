package com.digestapi.capture.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Approval
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Missing
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.theme.LocalPalette

@Composable
internal fun ColumnScope.ApproveStep(draft: Draft, table: IngredientTable?, model: ReviewModel, onStep: (Step) -> Unit, onLeave: () -> Unit) {
    val missing = Approval.missing(draft)
    val reviewer by model.reviewer.collectAsStateWithLifecycle()
    val approving by model.approving.collectAsStateWithLifecycle()
    val withdrawn by model.withdrawn.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf<AliasFor?>(null) }
    StepBody(
        actions = {
            MainButton(
                stringResource(R.string.approve_yes),
                { if (reviewer == null) asking = AliasFor.APPROVE else model.approve(draft) },
                Modifier.fillMaxWidth().testTag("approve"),
                enabled = missing.isEmpty() && table != null && !approving,
                icon = R.drawable.ic_check,
            )
            SoftButton(stringResource(R.string.approve_later), onLeave, Modifier.fillMaxWidth())
        },
    ) {
        if (missing.isNotEmpty()) {
            Notice(R.drawable.ic_warning, stringResource(R.string.approve_missing), joined(missing.map { stringResource(it.title) }) + ".")
        }
        if (draft.barcode in withdrawn) {
            Notice(R.drawable.ic_warning, stringResource(R.string.withdrawn), stringResource(R.string.withdrawn_approve))
        }
        OffNotice(draft.offStatus)
        if (draft.offStatus == OffStatus.UNCHECKED) {
            Notice(R.drawable.ic_help, stringResource(R.string.off_unchecked_title), stringResource(R.string.off_unchecked_detail))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    draft.name.ifBlank { stringResource(R.string.unnamed) },
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    stringResource(
                        R.string.approve_code, draft.barcode.value, draft.brand.ifBlank { stringResource(R.string.approve_no_brand) },
                    ),
                    color = LocalPalette.current.secondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val name = stringResource(R.string.text_name)
            IconAction(R.drawable.ic_edit, stringResource(R.string.approve_change, name), { onStep(Step.TEXT) })
        }
        Summary(R.string.step_contains, answerText(draft.contains), { onStep(Step.CONTAINS) }.takeIf { Step.CONTAINS <= draft.step })
        Summary(R.string.step_traces, answerText(draft.traces), { onStep(Step.TRACES) }.takeIf { Step.TRACES <= draft.step })
        val unknown = table?.unrecognized(draft.items)?.size ?: 0
        Summary(
            R.string.approve_ingredients,
            if (unknown == 0) "${draft.items.size}" else pluralStringResource(R.plurals.approve_unrecognized, unknown, draft.items.size, unknown),
            { onStep(Step.LIST) }.takeIf { Step.LIST <= draft.step },
        )
        reviewer?.let { alias -> Summary(R.string.approve_reviewer, alias, { asking = AliasFor.CHANGE }) }
        Text(
            stringResource(
                when (draft.reason) {
                    Reason.FIRST -> R.string.approve_first
                    Reason.LABEL_CHANGED -> R.string.approve_label_changed
                    Reason.ERROR_FIXED -> R.string.approve_error_fixed
                },
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        if (missing.isEmpty()) Text(stringResource(R.string.approve_detail), style = MaterialTheme.typography.bodyMedium)
    }
    asking?.let { purpose ->
        AliasQuestion(reviewer.orEmpty(), purpose, { asking = null }) { alias ->
            asking = null
            model.rename(alias)
            if (purpose == AliasFor.APPROVE) model.approve(draft)
        }
    }
}

internal enum class AliasFor { APPROVE, CHANGE }

@Composable
private fun Summary(title: Int, value: String, onChange: (() -> Unit)?) {
    val name = stringResource(title)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(name, color = LocalPalette.current.secondary, style = MaterialTheme.typography.bodyMedium)
            Text(value, style = MaterialTheme.typography.labelLarge)
        }
        if (onChange != null) IconAction(R.drawable.ic_edit, stringResource(R.string.approve_change, name), onChange)
    }
    HorizontalDivider(color = LocalPalette.current.line)
}

@Composable
internal fun answerText(answer: AllergenAnswer?) = when (answer) {
    null -> stringResource(R.string.approve_unanswered)
    AllergenAnswer.NoneStated -> stringResource(R.string.answer_none)
    AllergenAnswer.Unchecked -> stringResource(R.string.answer_unchecked)
    is AllergenAnswer.Listed -> answer.allergens.sorted().joinToString(", ") { it.label }.replaceFirstChar { it.uppercase() }
}

private val Missing.title
    get() = when (this) {
        Missing.NAME -> R.string.missing_name
        Missing.TEXT -> R.string.missing_text
        Missing.LIST -> R.string.missing_list
        Missing.CONTAINS -> R.string.missing_contains
        Missing.TRACES -> R.string.missing_traces
    }

@Composable
internal fun AliasQuestion(current: String, purpose: AliasFor, onDismiss: () -> Unit, onAlias: (String) -> Unit) {
    var alias by remember { mutableStateOf(current) }
    AlertDialog(
        onDismiss,
        confirmButton = {
            TextButton({ onAlias(alias) }, Modifier.heightIn(min = 48.dp), enabled = alias.isNotBlank()) {
                val text = if (purpose == AliasFor.APPROVE) R.string.alias_approve else R.string.alias_save
                Text(stringResource(text), style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge)
            }
        },
        title = { Text(stringResource(R.string.alias_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.alias_detail), style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    alias, { alias = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.alias)) }, singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
    )
}
