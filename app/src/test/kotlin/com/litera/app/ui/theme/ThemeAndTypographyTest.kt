package com.litera.app.ui.theme

import androidx.compose.ui.text.font.FontFamily
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAndTypographyTest {

    @Test
    fun `color themes expose Défaut first plus Neutre, Bleu Nuit and Anthracite with distinct palettes`() {
        assertEquals("Défaut", AppColorTheme.DEFAULT.label)
        assertEquals(
            listOf(
                AppColorTheme.DEFAULT,
                AppColorTheme.NEUTRAL,
                AppColorTheme.MASCULINE,
                AppColorTheme.ANTHRACITE_AMBER
            ),
            AppColorTheme.entries
        )

        val lightSchemes = AppColorTheme.entries.map { colorSchemeFor(it, darkTheme = false) }
        val darkSchemes = AppColorTheme.entries.map { colorSchemeFor(it, darkTheme = true) }

        assertEquals(4, lightSchemes.map { it.primary }.distinct().size)
        assertEquals(4, darkSchemes.map { it.primary }.distinct().size)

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
            assertEquals(3, previewSwatchesFor(theme).size)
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
