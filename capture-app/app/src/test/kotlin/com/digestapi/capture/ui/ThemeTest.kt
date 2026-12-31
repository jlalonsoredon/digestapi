package com.digestapi.capture.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.digestapi.capture.ui.theme.DarkPalette
import com.digestapi.capture.ui.theme.LightPalette
import com.digestapi.capture.ui.theme.Palette
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/** RF-024 y RF-025. */
class ThemeTest {
    private val palettes = mapOf("claro" to LightPalette, "oscuro" to DarkPalette)

    @Test
    fun `todo texto se distingue de su fondo`() = eachPalette { name, palette ->
        with(palette) {
            val texts = listOf(
                text to background, text to card, text to soft, text to warning, secondary to background, secondary to card,
                primary to background, primary to card, onPrimary to primary, onHighlight to highlight, onLabel to label,
            )
            texts.forEach { (front, back) -> assertContrast(name, front, back, 4.5f) }
        }
    }

    @Test
    fun `los bordes de los controles se distinguen`() = eachPalette { name, palette ->
        with(palette) { listOf(control to background, control to card).forEach { (front, back) -> assertContrast(name, front, back, 3f) } }
    }

    @Test
    fun `no usa el coral de Digestario`() = eachPalette { name, palette ->
        palette.all.forEach { assertTrue(!(it.red > 0.75f && it.green < 0.65f && it.blue < 0.6f), "$name: $it") }
    }

    private fun eachPalette(check: (String, Palette) -> Unit) = palettes.forEach { (name, palette) -> check(name, palette) }

    private fun assertContrast(name: String, front: Color, back: Color, least: Float) {
        val a = front.luminance() + 0.05f
        val b = back.luminance() + 0.05f
        val contrast = max(a, b) / min(a, b)
        assertTrue(contrast >= least, "$name: $front sobre $back da $contrast")
    }
}
