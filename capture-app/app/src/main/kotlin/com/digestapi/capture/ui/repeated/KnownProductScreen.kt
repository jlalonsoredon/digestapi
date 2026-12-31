package com.digestapi.capture.ui.repeated

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Version
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.theme.LocalPalette
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Producto ya aprobado: sus versiones y por qué hacer otra. */
@Composable
fun KnownProductScreen(
    versions: List<Version>,
    enabled: Boolean,
    onChanged: () -> Unit,
    onFix: () -> Unit,
    onScan: () -> Unit,
    onClose: () -> Unit,
) {
    val last = versions.last()
    ProductPage(
        last.barcode.value,
        onClose,
        actions = { SoftButton(stringResource(R.string.scan_another), onScan, Modifier.fillMaxWidth(), enabled, R.drawable.ic_scan) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(last.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.known_here), style = MaterialTheme.typography.bodyLarge)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { versions.asReversed().forEach { VersionRow(it, it === last) } }
        Text(stringResource(R.string.known_why), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        ReasonCard(R.drawable.ic_camera, stringResource(R.string.known_changed), stringResource(R.string.known_changed_detail), enabled, onChanged)
        ReasonCard(R.drawable.ic_edit, stringResource(R.string.known_fix), stringResource(R.string.known_fix_detail), enabled, onFix)
        Secondary(stringResource(R.string.known_next, last.number + 1))
    }
}

@Composable
private fun VersionRow(version: Version, last: Boolean) {
    val palette = LocalPalette.current
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
        val dot = Modifier.padding(top = 6.dp).size(12.dp)
        Box(if (last) dot.background(palette.primary, CircleShape) else dot.border(2.dp, palette.primary, CircleShape))
        Column {
            Text(
                stringResource(if (last) R.string.known_last else R.string.known_version, version.number),
                style = MaterialTheme.typography.labelLarge,
            )
            Secondary(stringResource(R.string.known_date, DATE.format(version.approvedAt.atZone(ZoneId.systemDefault())), reasonText(version.reason)))
        }
    }
}

@Composable
private fun reasonText(reason: Reason) = stringResource(
    when (reason) {
        Reason.FIRST -> R.string.known_first
        Reason.LABEL_CHANGED -> R.string.known_label_changed
        Reason.ERROR_FIXED -> R.string.known_error_fixed
    },
)

@Composable
private fun ReasonCard(@DrawableRes icon: Int, title: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(palette.card).clickable(enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp).padding(16.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), palette.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Secondary(detail)
        }
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), palette.text)
    }
}

private val DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", Locale.forLanguageTag("es"))
