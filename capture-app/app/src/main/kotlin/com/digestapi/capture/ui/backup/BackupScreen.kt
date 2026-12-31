package com.digestapi.capture.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.BackupProblem
import com.digestapi.capture.storage.UriBackupFile
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.repeated.ProductPage
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.review.joined
import com.digestapi.capture.ui.theme.LocalPalette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BackupScreen(model: BackupModel, onClose: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val approvals by model.approvals.collectAsStateWithLifecycle()
    val last by model.lastBackup.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) model.save(UriBackupFile(resolver, uri))
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.restore(UriBackupFile(resolver, uri))
    }
    val ready = state != BackupState.Working
    ProductPage(
        stringResource(R.string.backup_title),
        onClose,
        actions = {
            MainButton(
                stringResource(R.string.backup_save), { save.launch("digestapi-${LocalDate.now()}.zip") }, Modifier.fillMaxWidth(),
                ready && approvals.isNotEmpty(), R.drawable.ic_download,
            )
            // Hay sitios que no reconocen un ZIP: se deja elegir cualquiera y se comprueba al leerlo.
            SoftButton(stringResource(R.string.backup_restore), { restore.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), ready)
        },
    ) {
        Outcome(state)
        Text(stringResource(R.string.backup_intro), style = MaterialTheme.typography.bodyLarge)
        Notice(R.drawable.ic_lock, stringResource(R.string.backup_private), stringResource(R.string.backup_private_detail))
        Secondary(last?.let { stringResource(R.string.backup_last, DATE.format(it.atZone(ZoneId.systemDefault()))) } ?: stringResource(R.string.backup_none))
        Secondary(stringResource(R.string.backup_restore_hint))
    }
}

@Composable
private fun Outcome(state: BackupState) {
    val spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (state) {
        BackupState.Ready -> Unit
        BackupState.Working -> Text(stringResource(R.string.backup_working), spoken, style = MaterialTheme.typography.titleMedium)
        is BackupState.Saved -> Done(R.drawable.ic_check, listOf(pluralStringResource(R.plurals.backup_saved, state.products, state.products)), spoken)
        is BackupState.Recovered -> {
            val (added, kept, synonyms, conflicts) = state.result
            val lines = listOfNotNull(
                if (added == 0) stringResource(R.string.backup_added_none) else pluralStringResource(R.plurals.backup_added, added, added),
                if (kept == 0) null else pluralStringResource(R.plurals.backup_kept, kept, kept),
                if (synonyms == 0) null else pluralStringResource(R.plurals.backup_synonyms, synonyms, synonyms),
            )
            Done(R.drawable.ic_check, lines, spoken)
            if (conflicts.isNotEmpty()) {
                val names = joined(conflicts.map { stringResource(R.string.found_quote, it) })
                Notice(R.drawable.ic_warning, stringResource(R.string.backup_conflicts, names), stringResource(R.string.backup_conflicts_detail))
            }
        }
        BackupState.SaveFailed ->
            Notice(R.drawable.ic_warning, stringResource(R.string.backup_save_failed), stringResource(R.string.backup_save_failed_detail), spoken)
        is BackupState.RestoreFailed -> when (state.problem) {
            BackupProblem.DAMAGED ->
                Notice(R.drawable.ic_warning, stringResource(R.string.backup_damaged), stringResource(R.string.backup_unchanged), spoken)
            BackupProblem.TOO_NEW ->
                Notice(R.drawable.ic_warning, stringResource(R.string.backup_too_new), stringResource(R.string.backup_too_new_detail), spoken)
            null -> Notice(R.drawable.ic_warning, stringResource(R.string.backup_restore_failed), stringResource(R.string.backup_unchanged), spoken)
        }
    }
}

@Composable
private fun Done(@DrawableRes icon: Int, lines: List<String>, modifier: Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.soft).padding(16.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), palette.primary)
        Column { lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
}

private val DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu, H:mm", Locale.forLanguageTag("es"))
