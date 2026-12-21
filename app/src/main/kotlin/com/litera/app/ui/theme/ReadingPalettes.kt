package com.litera.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Each accent has a dark ink for light surfaces and a lighter tint for dark surfaces.
internal class ReadingPalette(
    lightSurface: Color,
    darkSurface: Color,
    lightPrimary: Color,
    darkPrimary: Color,
    lightSecondary: Color,
    darkSecondary: Color,
    lightTertiary: Color,
    darkTertiary: Color
) {
    private val light = scheme(false, lightSurface, darkSurface, lightPrimary, lightSecondary, lightTertiary, darkPrimary)
    private val dark = scheme(true, darkSurface, lightSurface, darkPrimary, darkSecondary, darkTertiary, lightPrimary)

    fun colors(darkTheme: Boolean): ColorScheme = if (darkTheme) dark else light

    private fun scheme(
        dark: Boolean,
        surface: Color,
        ink: Color,
        primary: Color,
        secondary: Color,
        tertiary: Color,
        inversePrimary: Color
    ): ColorScheme {
        // Derive tonal elevation from the paper and ink of this palette, including dialog surfaces.
        fun tone(amount: Float) = lerp(surface, ink, amount)
        fun container(accent: Color) = lerp(surface, accent, if (dark) 0.22f else 0.15f)
        val onAccent = if (dark) surface else Color.White
        val base = if (dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = primary, onPrimary = onAccent,
            primaryContainer = container(primary), onPrimaryContainer = ink,
            secondary = secondary, onSecondary = onAccent,
            secondaryContainer = container(secondary), onSecondaryContainer = ink,
            tertiary = tertiary, onTertiary = onAccent,
            tertiaryContainer = container(tertiary), onTertiaryContainer = ink,
            background = surface, onBackground = ink,
            surface = surface, onSurface = ink, surfaceTint = primary,
            surfaceBright = if (dark) tone(0.19f) else surface,
            surfaceDim = if (dark) surface else tone(0.14f),
            surfaceContainerLowest = if (dark) lerp(surface, Color.Black, 0.25f) else Color.White,
            surfaceContainerLow = tone(0.035f),
            surfaceContainer = tone(0.06f),
            surfaceContainerHigh = tone(0.085f),
            surfaceContainerHighest = tone(0.12f),
            surfaceVariant = tone(0.10f), onSurfaceVariant = tone(0.73f),
            outline = tone(0.56f), outlineVariant = tone(0.23f),
            inverseSurface = ink, inverseOnSurface = surface, inversePrimary = inversePrimary
        )
    }
}

internal val PaperPalette = ReadingPalette(
    lightSurface = Color(0xFFFFF8E9), darkSurface = Color(0xFF211A14),
    lightPrimary = Color(0xFF773E1F), darkPrimary = Color(0xFFFFBC83),
    lightSecondary = Color(0xFF64522F), darkSecondary = Color(0xFFE0C692),
    lightTertiary = Color(0xFF943B31), darkTertiary = Color(0xFFFFA99A)
)

internal val ForestPalette = ReadingPalette(
    lightSurface = Color(0xFFF3FAF2), darkSurface = Color(0xFF0C1C16),
    lightPrimary = Color(0xFF00563F), darkPrimary = Color(0xFF77DFB7),
    lightSecondary = Color(0xFF415D37), darkSecondary = Color(0xFFB6D8A1),
    lightTertiary = Color(0xFF77500A), darkTertiary = Color(0xFFF2C36C)
)

internal val OceanPalette = ReadingPalette(
    lightSurface = Color(0xFFF2F9FF), darkSurface = Color(0xFF081C2C),
    lightPrimary = Color(0xFF004D89), darkPrimary = Color(0xFF8FCAFF),
    lightSecondary = Color(0xFF005D62), darkSecondary = Color(0xFF6ED9D3),
    lightTertiary = Color(0xFF963F33), darkTertiary = Color(0xFFFFAE99)
)

internal val IrisPalette = ReadingPalette(
    lightSurface = Color(0xFFFAF6FF), darkSurface = Color(0xFF1B1529),
    lightPrimary = Color(0xFF58349C), darkPrimary = Color(0xFFCAB2FF),
    lightSecondary = Color(0xFF4D508A), darkSecondary = Color(0xFFAFBEFF),
    lightTertiary = Color(0xFF863665), darkTertiary = Color(0xFFFFAAD6)
)
