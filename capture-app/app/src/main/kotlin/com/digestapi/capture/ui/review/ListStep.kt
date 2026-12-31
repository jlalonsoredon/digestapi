package com.digestapi.capture.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ListEditing
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.canBeSynonym
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.theme.LocalPalette

private const val NONE = -1

@Composable
internal fun ColumnScope.ListStep(draft: Draft, table: IngredientTable?, model: ReviewModel, onFind: (name: String) -> Unit) {
    var fixing by remember { mutableStateOf(false) }
    var chosen by remember { mutableIntStateOf(NONE) }
    var splitting by remember { mutableStateOf(false) }
    val items = draft.items

    /** Si la lista guardada ya no es la que se ve, no se toca. */
    fun edit(change: (List<ListItem>) -> List<ListItem>) =
        model.change(draft.barcode) { if (it.items == items) it.editItems(change(items)) else it }

    StepBody(
        actions = {
            if (fixing) {
                MainButton(stringResource(R.string.list_fix_done), { fixing = false }, Modifier.fillMaxWidth())
            } else {
                MainButton(
                    stringResource(R.string.list_confirm), { model.confirm(draft, Step.LIST) }, Modifier.fillMaxWidth(), enabled = table != null,
                )
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.list_count, items.size, items.size),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            if (!fixing) {
                TextButton({ fixing = true; chosen = NONE }, Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_edit), null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text(stringResource(R.string.list_fix), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (fixing) Text(stringResource(R.string.list_fix_hint), style = MaterialTheme.typography.bodyMedium)
        if (table == null) Text(stringResource(R.string.loading), style = MaterialTheme.typography.bodyMedium)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEachIndexed { index, item ->
                val select = { chosen = if (chosen == index) NONE else index }
                val unknown = table != null && table.recognize(item.text) == null
                val find = { onFind(item.name) }.takeIf { !fixing && unknown && item.canBeSynonym }
                IngredientRow(item, unknown, fixing && chosen == index, select.takeIf { fixing }, find)
                if (fixing && chosen == index) {
                    Actions(
                        onJoin = { edit { ListEditing.join(it, index, draft.text) } }.takeIf { index < items.lastIndex },
                        onSplit = { splitting = true }.takeIf { ListEditing.splits(item).isNotEmpty() },
                        onIndent = { edit { ListEditing.indent(it, index) } }.takeIf { ListEditing.canIndent(items, index) },
                        onOutdent = { edit { ListEditing.outdent(it, index) } }.takeIf { ListEditing.canOutdent(items, index) },
                    )
                }
            }
        }
    }
    val item = items.getOrNull(chosen)
    if (splitting && item != null) {
        SplitQuestion(item, { splitting = false }) { cut ->
            splitting = false
            edit { ListEditing.split(it, chosen, cut) }
        }
    }
}

@Composable
private fun IngredientRow(item: ListItem, unrecognized: Boolean, selected: Boolean, onSelect: (() -> Unit)?, onFind: (() -> Unit)?) {
    val palette = LocalPalette.current
    val level = stringResource(R.string.list_level, item.level)
    val findText = stringResource(R.string.synonym_search)
    val color = if (selected) palette.soft else if (unrecognized) palette.warning else palette.background
    FlowRow(
        Modifier.padding(start = (item.level.coerceAtMost(4) * 20).dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color)
            .then(
                if (onSelect != null) Modifier.selectable(selected, role = Role.Button, onClick = onSelect)
                else if (onFind != null) Modifier.clickable(onClickLabel = findText, role = Role.Button, onClick = onFind)
                else Modifier,
            )
            .semantics(mergeDescendants = true) { if (item.level > 0) stateDescription = level }
            .heightIn(min = if (onSelect == null && onFind == null) 36.dp else 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        Arrangement.SpaceBetween,
        Arrangement.Center,
        Alignment.CenterVertically,
    ) {
        Text(
            item.name.replaceFirstChar { it.uppercase() },
            fontWeight = if (item.level == 0) FontWeight.SemiBold else FontWeight.Normal,
            style = MaterialTheme.typography.bodyLarge,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            item.quantity?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (unrecognized) {
                Icon(painterResource(R.drawable.ic_help), null, Modifier.size(18.dp))
                Text(stringResource(R.string.list_unrecognized), style = MaterialTheme.typography.bodyMedium)
                if (onFind != null) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(20.dp))
            }
        }
    }
}

/** Solo se ofrece lo que se puede hacer con ese ingrediente. */
@Composable
private fun Actions(onJoin: (() -> Unit)?, onSplit: (() -> Unit)?, onIndent: (() -> Unit)?, onOutdent: (() -> Unit)?) {
    FlowRow(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.list_join to onJoin, R.string.list_split to onSplit, R.string.list_indent to onIndent, R.string.list_outdent to onOutdent,
        ).forEach { (text, action) -> if (action != null) SoftButton(stringResource(text), action) }
    }
}

@Composable
private fun SplitQuestion(item: ListItem, onDismiss: () -> Unit, onSplit: (Int) -> Unit) {
    AlertDialog(
        onDismiss,
        confirmButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge)
            }
        },
        title = { Text(stringResource(R.string.list_split_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                ListEditing.splits(item).forEachIndexed { index, (left, right) ->
                    SoftButton(stringResource(R.string.list_split_option, left, right), { onSplit(index) }, Modifier.fillMaxWidth())
                }
            }
        },
    )
}
