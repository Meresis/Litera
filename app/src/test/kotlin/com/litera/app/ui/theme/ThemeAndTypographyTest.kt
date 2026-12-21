package com.litera.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAndTypographyTest {

    @Test
    fun `existing theme identifiers stay in order and all eight palettes are distinct`() {
        assertEquals("Défaut", AppColorTheme.DEFAULT.label)
        assertEquals(
            listOf(
                AppColorTheme.DEFAULT,
                AppColorTheme.NEUTRAL,
                AppColorTheme.MASCULINE,
                AppColorTheme.ANTHRACITE_AMBER,
                AppColorTheme.PAPER,
                AppColorTheme.FOREST,
                AppColorTheme.OCEAN,
                AppColorTheme.IRIS
            ),
            AppColorTheme.entries
        )

        val lightSchemes = AppColorTheme.entries.map { colorSchemeFor(it, darkTheme = false) }
        val darkSchemes = AppColorTheme.entries.map { colorSchemeFor(it, darkTheme = true) }

        assertEquals(8, lightSchemes.map { it.primary }.distinct().size)
        assertEquals(8, darkSchemes.map { it.primary }.distinct().size)

        val defaultLight = colorSchemeFor(AppColorTheme.DEFAULT, darkTheme = false)
        assertEquals(LiteraLightPrimary, defaultLight.primary)
        assertEquals(LiteraLightBackground, defaultLight.background)

        val anthraciteDark = colorSchemeFor(AppColorTheme.ANTHRACITE_AMBER, darkTheme = true)
        assertEquals(AnthraciteDarkBackground, anthraciteDark.background)
        assertEquals(AnthraciteDarkPrimary, anthraciteDark.primary)
        assertEquals(AnthraciteDarkSecondary, anthraciteDark.secondary)

        val masculineLight = colorSchemeFor(AppColorTheme.MASCULINE, darkTheme = false)
        assertEquals(MasculineLightPrimary, masculineLight.primary)
        assertNotEquals(LiteraLightPrimary, masculineLight.primary)

        AppColorTheme.entries.forEach { theme ->
            for (dark in listOf(false, true)) {
                val scheme = colorSchemeFor(theme, dark)
                assertEquals(listOf(scheme.primary, scheme.secondary, scheme.tertiary), previewSwatchesFor(theme, dark))
            }
        }
    }

    @Test
    fun `explicit mode wins and system mode keeps the Anthracite exception`() {
        for (theme in AppColorTheme.entries) {
            for (systemDark in listOf(false, true)) {
                assertEquals(false, theme.usesDarkColors(ThemeMode.LIGHT, systemDark))
                assertEquals(true, theme.usesDarkColors(ThemeMode.DARK, systemDark))
                assertEquals(systemDark || theme == AppColorTheme.ANTHRACITE_AMBER,
                    theme.usesDarkColors(ThemeMode.SYSTEM, systemDark))
            }
        }
    }

    @Test
    fun `reading palettes preserve text contrast in both modes`() {
        val palettes = listOf(AppColorTheme.PAPER, AppColorTheme.FOREST, AppColorTheme.OCEAN, AppColorTheme.IRIS)
        for (theme in palettes) for (dark in listOf(false, true)) {
            fun checkContrast(foreground: Color, background: Color) {
                val a = foreground.luminance()
                val b = background.luminance()
                val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
                assertTrue("$theme dark=$dark $foreground on $background contrast $ratio", ratio >= 4.5f)
            }
            with(colorSchemeFor(theme, dark)) {
                checkContrast(onPrimary, primary)
                checkContrast(onSecondary, secondary)
                checkContrast(onTertiary, tertiary)
                checkContrast(onPrimaryContainer, primaryContainer)
                checkContrast(onSecondaryContainer, secondaryContainer)
                checkContrast(onTertiaryContainer, tertiaryContainer)
                checkContrast(onSurfaceVariant, primaryContainer)
                checkContrast(inverseOnSurface, inverseSurface)
                checkContrast(inversePrimary, inverseSurface)
                for (bg in listOf(surface, surfaceVariant, surfaceContainerLowest, surfaceContainerLow,
                    surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)) {
                    for (fg in listOf(onSurface, onSurfaceVariant, primary, secondary, tertiary)) {
                        checkContrast(fg, bg)
                    }
                }
            }
        }
    }

    @Test
    fun `font styles expose Défaut plus distinct typography pairs`() {
        assertEquals("Défaut", AppFontStyle.DEFAULT.label)
        assertTrue(AppFontStyle.entries.size == 4)

        val defaultFonts = fontPairFor(AppFontStyle.DEFAULT)
        assertEquals(PlayfairDisplayFamily, defaultFonts.first)
        assertEquals(PlusJakartaSansFamily, defaultFonts.second)

        val modernFonts = fontPairFor(AppFontStyle.MODERN)
        assertEquals(PlusJakartaSansFamily, modernFonts.first)
        assertEquals(PlusJakartaSansFamily, modernFonts.second)

        val classicFonts = fontPairFor(AppFontStyle.CLASSIC)
        assertEquals(PlayfairDisplayFamily, classicFonts.first)
        assertEquals(FontFamily.Serif, classicFonts.second)

        val studioFonts = fontPairFor(AppFontStyle.STUDIO)
        assertEquals(FontFamily.Monospace, studioFonts.first)
        assertEquals(PlusJakartaSansFamily, studioFonts.second)

        val studioTypography = buildLiteraTypography(AppFontStyle.STUDIO)
        assertEquals(FontFamily.Monospace, studioTypography.headlineMedium.fontFamily)
        assertEquals(PlusJakartaSansFamily, studioTypography.bodyLarge.fontFamily)
    }
}
