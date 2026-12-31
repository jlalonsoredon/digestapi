package com.digestapi.capture.ui.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.camera.CameraPermission
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.domain.BarcodeResult
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.RoundAction
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.theme.LocalPalette

@Composable
fun ScanScreen(
    problem: BarcodeResult?,
    cameras: Cameras,
    onCode: (String, Boolean) -> Unit,
    onType: () -> Unit,
    onClose: () -> Unit,
) {
    var light by rememberSaveable { mutableStateOf(false) }
    val permission = cameras.permission()
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.scan_title), onClose)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (permission.granted) {
                cameras.Scanner(light, onCode, Modifier.fillMaxSize().clip(ViewShape).background(CameraBackground).scanFrame())
            } else {
                PermissionRequest(R.string.permission_title, R.string.permission_detail, permission)
            }
            CodeProblem(problem, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(56.dp, Alignment.CenterHorizontally)) {
            RoundAction(R.drawable.ic_keyboard, stringResource(R.string.type_it), onType)
            if (permission.granted) LightAction(light) { light = !light }
        }
    }
}

@Composable
fun TypeCodeScreen(problem: BarcodeResult?, onCode: (String) -> Unit, onClose: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.type_title), onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                code,
                { code = it },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.barcode)) },
                textStyle = MaterialTheme.typography.headlineSmall,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { onCode(code) },
            )
            CodeProblem(problem)
        }
        MainButton(stringResource(R.string.next), { onCode(code) }, Modifier.fillMaxWidth().padding(16.dp), enabled = code.isNotBlank())
    }
}

@Composable
private fun CodeProblem(problem: BarcodeResult?, modifier: Modifier = Modifier) {
    val (title, detail) = when (problem) {
        null, is BarcodeResult.Valid -> return
        BarcodeResult.WrongCheckDigit -> R.string.code_wrong to R.string.code_wrong_detail
        BarcodeResult.StoreInternal -> R.string.code_internal to R.string.code_internal_detail
        BarcodeResult.NotAProductCode -> R.string.code_unknown to R.string.code_unknown_detail
    }
    Notice(R.drawable.ic_warning, stringResource(title), stringResource(detail), modifier)
}

@Composable
internal fun PermissionRequest(title: Int, detail: Int, permission: CameraPermission) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(4.dp), Arrangement.spacedBy(16.dp)) {
        Notice(R.drawable.ic_lock, stringResource(title), stringResource(detail))
        MainButton(stringResource(R.string.permission_ask), permission.ask, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun LightAction(light: Boolean, onClick: () -> Unit) = RoundAction(
    R.drawable.ic_light,
    stringResource(R.string.light),
    onClick,
    stringResource(if (light) R.string.light_off else R.string.light_on),
)

/** Recuadro donde tiene que entrar el código. */
@Composable
private fun Modifier.scanFrame(): Modifier {
    val color = LocalPalette.current.highlight
    return drawWithContent {
        drawContent()
        val frame = Size(size.width * 0.84f, size.height * 0.32f)
        val corner = Offset((size.width - frame.width) / 2, (size.height - frame.height) / 2)
        drawRoundRect(color, corner, frame, CornerRadius(24.dp.toPx()), Stroke(3.dp.toPx()))
        drawLine(color, Offset(corner.x + 16.dp.toPx(), center.y), Offset(corner.x + frame.width - 16.dp.toPx(), center.y), 2.dp.toPx())
    }
}

internal val ViewShape = RoundedCornerShape(28.dp)
internal val CameraBackground = Color(0xFF1B2A3D)
