package com.digestapi.capture.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.digestapi.capture.domain.Sharpness
import java.io.File

class CameraPermission(val granted: Boolean, val ask: () -> Unit)

/** Lo que las pantallas necesitan de la cámara. Separado para poder probarlas sin ella. */
interface Cameras {
    @Composable
    fun permission(): CameraPermission

    /** Avisa de cada código que entra en el recuadro, y de si es un UPC-E. */
    @Composable
    fun Scanner(light: Boolean, onCode: (code: String, upcE: Boolean) -> Unit, modifier: Modifier)

    /** Hace la foto cuando hay [target]. */
    @Composable
    fun PhotoTaker(
        light: Boolean,
        target: File?,
        onSharpness: (Sharpness) -> Unit,
        onTaken: (Result<File>) -> Unit,
        modifier: Modifier,
    )
}
