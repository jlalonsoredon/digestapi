package com.digestapi.capture.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.theme.LocalPalette
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Barra superior con el cierre a la izquierda, el título centrado y, si hace falta, un botón a la derecha. */
@Composable
fun TopBar(title: String, onClose: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_close, stringResource(R.string.close), onClose)
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (action == null) Spacer(Modifier.size(48.dp)) else action()
    }
}

/** Etiqueta corta con icono, encima de una foto o al lado de un producto. */
@Composable
fun Badge(@DrawableRes icon: Int, text: String, warning: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(
        modifier.clip(CircleShape).background(if (warning) palette.warning else palette.card).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), palette.text)
        Text(text, color = palette.text, style = MaterialTheme.typography.labelMedium)
    }
}

/** Icono y texto secundario en una línea. */
@Composable
fun Hint(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) {
    val secondary = LocalPalette.current.secondary
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), secondary)
        Text(text, color = secondary, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Botón redondo con su nombre debajo. Responden los dos. */
@Composable
fun RoundAction(@DrawableRes icon: Int, text: String, onClick: () -> Unit, description: String = text) {
    Column(
        Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = description, role = Role.Button, onClick = onClick).padding(6.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(LocalPalette.current.soft), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), LocalPalette.current.text)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Trozo de etiqueta guardado, reducido para la pantalla. */
@Composable
fun LabelImage(photos: PhotoStore, file: String, crop: CropArea, description: String?, modifier: Modifier = Modifier) {
    val image by rememberCrop(photos, file, crop)
    Box(modifier.background(LocalPalette.current.label)) {
        image?.let {
            Image(it, description, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun rememberCrop(photos: PhotoStore, file: String, crop: CropArea, side: Int = SCREEN_SIDE) = produceState<ImageBitmap?>(null, file, crop) {
    value = withContext(Dispatchers.IO) {
        try {
            photos.crop(file, crop, side).asImageBitmap()
        } catch (_: IOException) {
            null
        }
    }
}

private const val SCREEN_SIDE = 1200

/** Pregunta que hay que contestar para seguir. Sin [onNo], solo informa. */
@Composable
fun Question(title: String, detail: String, yes: String, onYes: () -> Unit, onNo: (() -> Unit)?, onDismiss: () -> Unit, no: String = stringResource(R.string.cancel)) {
    AlertDialog(
        onDismiss,
        confirmButton = { DialogButton(yes, onYes) },
        dismissButton = onNo?.let { { DialogButton(no, it) } },
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(detail, style = MaterialTheme.typography.bodyLarge) },
    )
}

@Composable
private fun DialogButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.heightIn(min = 48.dp)) { Text(text, style = MaterialTheme.typography.labelLarge) }
