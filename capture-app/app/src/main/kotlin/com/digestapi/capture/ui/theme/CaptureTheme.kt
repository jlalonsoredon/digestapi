package com.digestapi.capture.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.digestapi.capture.R

val LocalPalette = staticCompositionLocalOf { LightPalette }

@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.plus_jakarta_sans, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)

private fun style(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontFamily = Jakarta, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val CaptureTypography = Typography(
    headlineLarge = style(30, 36, FontWeight.Bold),
    headlineSmall = style(22, 28, FontWeight.Bold),
    titleMedium = style(17, 24, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    labelLarge = style(16, 22, FontWeight.SemiBold),
    labelMedium = style(14, 20, FontWeight.Medium),
)

@Composable
fun CaptureTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        background = palette.background,
        onBackground = palette.text,
        surface = palette.background,
        onSurface = palette.text,
        onSurfaceVariant = palette.secondary,
        surfaceContainerHigh = palette.card,
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        secondaryContainer = palette.soft,
        onSecondaryContainer = palette.text,
        outline = palette.control,
        outlineVariant = palette.line,
        // Material trae un rojo parecido al coral de Digestario para los errores.
        error = palette.text,
        errorContainer = palette.warning,
        onErrorContainer = palette.text,
    )
    MaterialTheme(colorScheme = scheme, typography = CaptureTypography) {
        CompositionLocalProvider(LocalPalette provides palette, LocalContentColor provides palette.text, content = content)
    }
}
