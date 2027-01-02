package com.digestapi.capture.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.ui.components.Hint
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.InfoCard
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.momentOf
import com.digestapi.capture.ui.components.numberOf
import com.digestapi.capture.ui.repeated.ProductPage
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.review.AliasFor
import com.digestapi.capture.ui.review.AliasQuestion
import com.digestapi.capture.ui.theme.LocalPalette
import java.time.Instant
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    model: SyncModel,
    reviewer: String?,
    table: IngredientTable?,
    tableDate: Instant?,
    onRename: (String) -> Unit,
    onOutgoing: () -> Unit,
    onClose: () -> Unit,
) {
    val key by model.key.collectAsStateWithLifecycle()
    val check by model.check.collectAsStateWithLifecycle()
    val queue by model.queue.collectAsStateWithLifecycle()
    val wifiOnly by model.wifiOnly.collectAsStateWithLifecycle()
    var changing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    LaunchedEffect(check) { if (check == KeyCheck.Saved) changing = false }
    ProductPage(stringResource(R.string.settings), onClose, actions = {}) {
        Text(stringResource(R.string.key_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        val saved = key as? KeyState.Saved
        if (saved?.refused == true) RefusedNotice()
        when {
            key == KeyState.Unknown -> Unit
            saved == null || saved.refused || changing -> KeyForm(
                check, model::saveKey,
                onCancel = {
                    changing = false
                    model.resetCheck()
                }.takeIf { changing && saved?.refused == false },
            )
            else -> {
                InfoCard(
                    R.drawable.ic_key, stringResource(R.string.key_works), stringResource(R.string.key_ending, saved.ending, momentOf(saved.checkedAt)),
                ) {
                    TextButton(
                        {
                            model.resetCheck()
                            changing = true
                        },
                        Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.key_change), style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
        queue?.takeIf { saved != null }?.let { QueueCard(it, model, onOutgoing) }
        HorizontalDivider(color = LocalPalette.current.line)
        Row(
            Modifier.fillMaxWidth().toggleable(wifiOnly, role = Role.Switch, onValueChange = { model.setWifiOnly(it) }).padding(vertical = 4.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.wifi_only), style = MaterialTheme.typography.labelLarge)
                Secondary(stringResource(R.string.wifi_only_detail))
            }
            val palette = LocalPalette.current
            Switch(
                wifiOnly, null,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = palette.primary, checkedThumbColor = palette.onPrimary, uncheckedTrackColor = palette.background,
                    uncheckedThumbColor = palette.control, uncheckedBorderColor = palette.control,
                ),
            )
        }
        HorizontalDivider(color = LocalPalette.current.line)
        val name = stringResource(R.string.approve_reviewer)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Secondary(name)
                Text(reviewer ?: stringResource(R.string.alias_none), style = MaterialTheme.typography.labelLarge)
            }
            IconAction(R.drawable.ic_edit, stringResource(R.string.approve_change, name), { renaming = true })
        }
        if (table != null) {
            HorizontalDivider(color = LocalPalette.current.line)
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Secondary(stringResource(R.string.table))
                Text(pluralStringResource(R.plurals.table_count, table.size, numberOf(table.size)), style = MaterialTheme.typography.labelLarge)
                Secondary(if (tableDate == null) stringResource(R.string.table_included) else stringResource(R.string.table_updated, momentOf(tableDate)))
            }
        }
    }
    if (renaming) {
        AliasQuestion(reviewer.orEmpty(), AliasFor.CHANGE, { renaming = false }) {
            renaming = false
            onRename(it)
        }
    }
}

@Composable
internal fun RefusedNotice() = Notice(R.drawable.ic_key, stringResource(R.string.key_refused), stringResource(R.string.key_refused_detail))

@Composable
private fun KeyForm(check: KeyCheck, onSave: (String) -> Unit, onCancel: (() -> Unit)?) {
    // No se guarda al girar la pantalla ni al cerrar: la clave solo está escrita mientras se ve esto.
    var text by remember { mutableStateOf("") }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.key_intro), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        text,
        { text = it },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.key_field)) },
        trailingIcon = {
            TextButton(
                {
                    scope.launch {
                        val pasted = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
                        if (!pasted.isNullOrBlank()) text = pasted.toString().trim()
                    }
                },
                Modifier.padding(end = 8.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.key_paste), style = MaterialTheme.typography.labelLarge) }
        },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        singleLine = true,
    )
    Hint(R.drawable.ic_lock, stringResource(R.string.key_private))
    problemOf(check)?.let { (title, detail) ->
        Notice(R.drawable.ic_warning, stringResource(title), stringResource(detail), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    val checking = check == KeyCheck.Checking
    MainButton(
        stringResource(if (checking) R.string.key_checking else R.string.key_save), { onSave(text) }, Modifier.fillMaxWidth(),
        text.isNotBlank() && !checking,
    )
    if (onCancel != null) {
        TextButton(onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp), !checking) {
            Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun problemOf(check: KeyCheck): Pair<Int, Int>? = when (check) {
    KeyCheck.Idle, KeyCheck.Checking, KeyCheck.Saved -> null
    KeyCheck.NotAKey -> R.string.key_not_a_key to R.string.key_not_a_key_detail
    KeyCheck.Refused -> R.string.key_unknown to R.string.key_unknown_detail
    KeyCheck.WrongType -> R.string.key_wrong_type to R.string.key_wrong_type_detail
    is KeyCheck.Failed -> when (check.kind) {
        ProblemKind.NO_ADDRESS -> R.string.key_no_address to R.string.key_no_address_detail
        ProblemKind.NETWORK -> R.string.key_no_network to R.string.key_no_network_detail
        else -> R.string.key_server_failed to R.string.key_server_failed_detail
    }
}
