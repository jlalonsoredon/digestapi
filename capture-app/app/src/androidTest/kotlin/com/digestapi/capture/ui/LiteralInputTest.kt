package com.digestapi.capture.ui

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.digestapi.capture.ui.components.LiteralInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule

/** El teclado no puede cambiar las palabras de la etiqueta. */
@OptIn(ExperimentalComposeUiApi::class)
class LiteralInputTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun elTecladoNoSugiereNiCorrige() {
        var type: Int? = null
        compose.setContent {
            InterceptPlatformTextInput({ request, _ ->
                type = EditorInfo().also { request.createInputConnection(it) }.inputType
                awaitCancellation()
            }) {
                LiteralInput { BasicTextField("", {}, Modifier.testTag("field")) }
            }
        }
        compose.onNodeWithTag("field").performClick()
        compose.waitUntil(5_000) { type != null }
        val found = checkNotNull(type)
        assertNotEquals(0, found and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertEquals(InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, found and InputType.TYPE_MASK_VARIATION)
    }
}
