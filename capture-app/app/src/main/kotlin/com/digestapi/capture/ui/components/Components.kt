package com.digestapi.capture.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.ui.theme.LocalPalette

/** Acción principal de la pantalla. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null) =
    PillButton(text, onClick, modifier, enabled, icon, LocalPalette.current.primary, LocalPalette.current.onPrimary)

/** Acción secundaria. */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null) =
    PillButton(text, onClick, modifier, enabled, icon, LocalPalette.current.soft, LocalPalette.current.text)

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    @DrawableRes icon: Int?,
    container: Color,
    content: Color,
) {
    Button(
        onClick,
        modifier.heightIn(min = 52.dp),
        enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(container, content, LocalPalette.current.line, LocalPalette.current.text),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Opción que se marca y se desmarca. Marcada lleva una señal, no solo color. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Surface(
        modifier.semantics { this.selected = selected }.clip(CircleShape).toggleable(selected, role = Role.Checkbox) { onClick() },
        shape = CircleShape,
        color = if (selected) palette.soft else Color.Transparent,
        contentColor = palette.text,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.control),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) {
            if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), palette.primary)
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Aviso con icono y texto. */
@Composable
fun Notice(@DrawableRes icon: Int, title: String, detail: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.warning).padding(16.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), palette.text)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(title) }
                append(" $detail")
            },
            color = palette.text,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun IconAction(@DrawableRes icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.size(48.dp)) { Icon(painterResource(icon), description, Modifier.size(24.dp), LocalPalette.current.text) }
}

/** Dato con su explicación y, a la derecha, lo que se puede hacer. */
@Composable
fun InfoCard(@DrawableRes icon: Int, title: String, detail: String, onClick: (() -> Unit)? = null, action: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(palette.card)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)).heightIn(min = 64.dp).padding(16.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), palette.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(detail, color = palette.secondary, style = MaterialTheme.typography.bodyMedium)
        }
        action()
    }
}
