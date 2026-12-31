package com.digestapi.capture.ui.theme

import androidx.compose.ui.graphics.Color

data class Palette(
    val background: Color,
    val card: Color,
    val soft: Color,
    val text: Color,
    val secondary: Color,
    val line: Color,
    val control: Color,
    val primary: Color,
    val onPrimary: Color,
    val warning: Color,
    /** El trozo de etiqueta y su subrayado son iguales en claro y oscuro: imitan el envase. */
    val label: Color = Color(0xFFE6D9C0),
    val onLabel: Color = Color(0xFF23302F),
    val highlight: Color = Color(0xFF74C4BC),
    val onHighlight: Color = Color(0xFF23302F),
) {
    val all get() = listOf(
        background, card, soft, text, secondary, line, control, primary, onPrimary, warning, label, onLabel, highlight, onHighlight,
    )
}

val LightPalette = Palette(
    background = Color(0xFFFAF6EF),
    card = Color(0xFFFFFFFF),
    soft = Color(0xFFDCEBE8),
    text = Color(0xFF23302F),
    secondary = Color(0xFF5B6766),
    line = Color(0xFFD9D6CC),
    control = Color(0xFF838B87),
    primary = Color(0xFF1F6F6B),
    onPrimary = Color(0xFFFFFFFF),
    warning = Color(0xFFF8E3A8),
)

val DarkPalette = Palette(
    background = Color(0xFF121A19),
    card = Color(0xFF1D2827),
    soft = Color(0xFF24423F),
    text = Color(0xFFE9EFED),
    secondary = Color(0xFFA9B6B3),
    line = Color(0xFF3A4846),
    control = Color(0xFF7F8D8A),
    primary = Color(0xFF74C4BC),
    onPrimary = Color(0xFF0B2A28),
    warning = Color(0xFF4D4019),
)
