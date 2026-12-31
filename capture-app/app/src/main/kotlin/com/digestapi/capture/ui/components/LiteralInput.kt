package com.digestapi.capture.ui.components

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Campos en los que el teclado no sugiere ni corrige. El de Google cambia palabras aunque se le pida que no sugiera; solo lo respeta
 * en los campos de contraseña visible. El texto se ve y se lee en voz alta como en cualquier otro.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiteralInput(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    { request, next ->
        next.startInputMethod(
            object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo) = request.createInputConnection(outAttributes).also {
                    outAttributes.inputType = outAttributes.inputType or NO_CHANGES
                }
            },
        )
    },
    content,
)

private const val NO_CHANGES = InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
