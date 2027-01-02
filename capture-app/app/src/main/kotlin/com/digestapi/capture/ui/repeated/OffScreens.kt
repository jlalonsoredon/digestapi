package com.digestapi.capture.ui.repeated

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.network.OffResult
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.theme.LocalPalette

/** Título, contenido que se desplaza y acciones fijas debajo. */
@Composable
internal fun ProductPage(
    title: String,
    onClose: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onClose)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp),
            content = content,
        )
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
internal fun Secondary(text: String) = Text(text, color = LocalPalette.current.secondary, style = MaterialTheme.typography.bodyMedium)

@Composable
fun CheckingScreen(barcode: Barcode, inBase: Boolean, onSkip: () -> Unit, onClose: () -> Unit) = ProductPage(
    barcode.value,
    onClose,
    actions = { SoftButton(stringResource(R.string.off_skip), onSkip, Modifier.fillMaxWidth()) },
) {
    Text(
        stringResource(if (inBase) R.string.base_checking else R.string.off_checking),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.headlineSmall,
    )
    Secondary(stringResource(R.string.off_checking_detail))
}

@Composable
fun InOffScreen(barcode: Barcode, found: OffResult.Present, onScan: () -> Unit, onCapture: () -> Unit, onClose: () -> Unit) = ProductPage(
    barcode.value,
    onClose,
    actions = {
        MainButton(stringResource(R.string.scan_another), onScan, Modifier.fillMaxWidth(), icon = R.drawable.ic_scan)
        SoftButton(stringResource(R.string.off_anyway), onCapture, Modifier.fillMaxWidth())
    },
) {
    Text(stringResource(R.string.off_found_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    Text(stringResource(R.string.off_found_detail), style = MaterialTheme.typography.bodyLarge)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.card).padding(20.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Text(found.name ?: stringResource(R.string.unnamed), style = MaterialTheme.typography.titleMedium)
        Text(found.ingredients, style = MaterialTheme.typography.bodyLarge)
        Secondary(stringResource(R.string.off_source))
    }
    Secondary(stringResource(R.string.off_anyway_detail))
}
