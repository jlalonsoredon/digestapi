package com.digestapi.capture.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.digestapi.capture.ui.components.Choice
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.theme.CaptureTheme
import com.digestapi.capture.R
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule

class ComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun todoLoQueSePulsaMideAlMenos48() {
        val pressed = mutableListOf<String>()
        compose.setContent {
            CaptureTheme {
                Column {
                    MainButton("Aprobar", { pressed += "principal" })
                    SoftButton("Repetir", { pressed += "suave" })
                    Choice("Gluten", selected = true, onClick = { pressed += "opción" })
                    IconAction(R.drawable.ic_close, "Cerrar", { pressed += "icono" })
                }
            }
        }
        listOf("Aprobar", "Repetir", "Gluten").forEach {
            compose.onNodeWithText(it).assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.onNodeWithText("Gluten").assertIsSelected()
        compose.onNodeWithContentDescription("Cerrar").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf("principal", "suave", "opción", "icono"), pressed)
    }

    @Test
    fun conLaLetraAl200SeVeTodoYElBotonApagadoNoResponde() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                CaptureTheme {
                    Column {
                        Notice(R.drawable.ic_warning, "Parte del texto puede salir borrosa.", "Repite la foto o guárdala así.")
                        MainButton("Confirmar lo que contiene", {}, enabled = false)
                    }
                }
            }
        }
        compose.onNodeWithText("Parte del texto puede salir borrosa.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Confirmar lo que contiene").assertIsDisplayed().assertIsNotEnabled()
    }
}
