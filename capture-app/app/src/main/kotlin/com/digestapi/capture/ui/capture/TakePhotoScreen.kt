package com.digestapi.capture.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.ui.components.Badge
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.theme.LocalPalette
import java.io.File

@Composable
fun TakePhotoScreen(target: File?, cameras: Cameras, onShoot: () -> Unit, onTaken: (Result<File>) -> Unit, onClose: () -> Unit) {
    var light by rememberSaveable { mutableStateOf(false) }
    var sharpness by remember { mutableStateOf(Sharpness.NO_TEXT) }
    val permission = cameras.permission()
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.photo_title), onClose)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (permission.granted) {
                cameras.PhotoTaker(
                    light, target, { sharpness = it }, onTaken, Modifier.fillMaxSize().clip(ViewShape).background(CameraBackground),
                )
                SharpnessBadge(sharpness, Modifier.align(Alignment.TopCenter).padding(16.dp))
            } else {
                PermissionRequest(R.string.permission_photo_title, R.string.permission_photo_detail, permission)
            }
        }
        if (permission.granted) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.photo_hint),
                    Modifier.weight(1f),
                    LocalPalette.current.secondary,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Shutter(enabled = target == null, onShoot)
                Box(Modifier.weight(1f), Alignment.Center) { LightAction(light) { light = !light } }
            }
        }
    }
}

@Composable
private fun SharpnessBadge(sharpness: Sharpness, modifier: Modifier) = when (sharpness) {
    Sharpness.SHARP -> Badge(R.drawable.ic_check, stringResource(R.string.photo_sharp), warning = false, modifier)
    Sharpness.BLURRY -> Badge(R.drawable.ic_warning, stringResource(R.string.photo_blurry), warning = true, modifier)
    Sharpness.NO_TEXT -> Unit
}

@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val description = stringResource(R.string.photo_take)
    Box(
        Modifier.size(80.dp).clip(CircleShape).border(4.dp, palette.primary, CircleShape)
            .clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = description }
            .padding(9.dp).clip(CircleShape).background(if (enabled) palette.primary else palette.line),
    )
}
