package com.litera.app.ui.theme

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.ThemeMode

data class LiteraExtraColors(
    val starColor: Color,
    val chartPalette: List<Color>,
    val isDark: Boolean,
    val readingStatusBg: Color = StatusReadingBgDark,
    val readingStatusFg: Color = StatusReadingFgDark,
    val readStatusBg: Color = StatusReadBgDark,
    val readStatusFg: Color = StatusReadFgDark,
    val toReadStatusBg: Color = StatusToReadBgDark,
    val toReadStatusFg: Color = StatusToReadFgDark,
    val formatBadgeBg: Color = FormatBadgeBgDark,
    val formatBadgeFg: Color = FormatBadgeFgDark
)

val LocalLiteraDisplayFont = staticCompositionLocalOf<FontFamily> { PlusJakartaSansFamily }

val LocalLiteraExtraColors = staticCompositionLocalOf {
    LiteraExtraColors(
        starColor = ChampagneGoldLight,
        chartPalette = CategoricalChartPalette,
        isDark = false,
        readingStatusBg = StatusReadingBgLight,
        readingStatusFg = StatusReadingFgLight,
        readStatusBg = StatusReadBgLight,
        readStatusFg = StatusReadFgLight,
        toReadStatusBg = StatusToReadBgLight,
        toReadStatusFg = StatusToReadFgLight,
        formatBadgeBg = FormatBadgeBgLight,
        formatBadgeFg = FormatBadgeFgLight
    )
}

private val DefaultLightColors = lightColorScheme(
    primary = LiteraLightPrimary,
    onPrimary = LiteraLightOnPrimary,
    primaryContainer = LiteraLightPrimaryContainer,
    onPrimaryContainer = LiteraLightOnPrimaryContainer,
    secondary = LiteraLightSecondary,
    onSecondary = LiteraLightOnSecondary,
    secondaryContainer = LiteraLightSecondaryContainer,
    onSecondaryContainer = LiteraLightOnSecondaryContainer,
    tertiary = LiteraLightTertiary,
    tertiaryContainer = LiteraLightTertiaryContainer,
    onTertiaryContainer = LiteraLightOnTertiaryContainer,
    background = LiteraLightBackground,
    onBackground = LiteraLightOnBackground,
    surface = LiteraLightBackground,
    surfaceContainerLow = Color(0xFFF6F1EE),
    surfaceContainer = LiteraLightSurface,
    surfaceContainerHigh = LiteraLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFECE3DF),
    onSurface = LiteraLightOnSurface,
    surfaceVariant = LiteraLightSurfaceVariant,
    onSurfaceVariant = LiteraLightOnSurfaceVariant,
    outline = LiteraLightOutline,
    outlineVariant = LiteraLightOutline
)

private val DefaultDarkColors = darkColorScheme(
    primary = LiteraDarkPrimary,
    onPrimary = LiteraDarkOnPrimary,
    primaryContainer = LiteraDarkPrimaryContainer,
    onPrimaryContainer = LiteraDarkOnPrimaryContainer,
    secondary = LiteraDarkSecondary,
    onSecondary = LiteraDarkOnSecondary,
    secondaryContainer = LiteraDarkSecondaryContainer,
    onSecondaryContainer = LiteraDarkOnSecondaryContainer,
    tertiary = LiteraDarkTertiary,
    tertiaryContainer = LiteraDarkTertiaryContainer,
    onTertiaryContainer = LiteraDarkOnTertiaryContainer,
    background = LiteraDarkBackground,
    onBackground = LiteraDarkOnBackground,
    surface = LiteraDarkBackground,
    surfaceContainerLow = Color(0xFF201A1D),
    surfaceContainer = LiteraDarkSurface,
    surfaceContainerHigh = LiteraDarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF352B30),
    onSurface = LiteraDarkOnSurface,
    surfaceVariant = LiteraDarkSurfaceVariant,
    onSurfaceVariant = LiteraDarkOnSurfaceVariant,
    outline = LiteraDarkOutline,
    outlineVariant = LiteraDarkOutline
)

private val NeutralLightColors = lightColorScheme(
    primary = NeutralLightPrimary,
    onPrimary = NeutralLightOnPrimary,
    primaryContainer = NeutralLightPrimaryContainer,
    onPrimaryContainer = NeutralLightOnPrimaryContainer,
    secondary = NeutralLightSecondary,
    onSecondary = NeutralLightOnSecondary,
    secondaryContainer = NeutralLightSecondaryContainer,
    onSecondaryContainer = NeutralLightOnSecondaryContainer,
    tertiary = NeutralLightTertiary,
    tertiaryContainer = NeutralLightTertiaryContainer,
    onTertiaryContainer = NeutralLightOnTertiaryContainer,
    background = NeutralLightBackground,
    onBackground = NeutralLightOnBackground,
    surface = NeutralLightBackground,
    surfaceContainerLow = Color(0xFFEEF1F4),
    surfaceContainer = NeutralLightSurface,
    surfaceContainerHigh = NeutralLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFE0E5EA),
    onSurface = NeutralLightOnSurface,
    surfaceVariant = NeutralLightSurfaceVariant,
    onSurfaceVariant = NeutralLightOnSurfaceVariant,
    outline = NeutralLightOutline,
    outlineVariant = NeutralLightOutline
)

private val NeutralDarkColors = darkColorScheme(
    primary = NeutralDarkPrimary,
    onPrimary = NeutralDarkOnPrimary,
    primaryContainer = NeutralDarkPrimaryContainer,
    onPrimaryContainer = NeutralDarkOnPrimaryContainer,
    secondary = NeutralDarkSecondary,
    onSecondary = NeutralDarkOnSecondary,
    secondaryContainer = NeutralDarkSecondaryContainer,
    onSecondaryContainer = NeutralDarkOnSecondaryContainer,
    tertiary = NeutralDarkTertiary,
    tertiaryContainer = NeutralDarkTertiaryContainer,
    onTertiaryContainer = NeutralDarkOnTertiaryContainer,
    background = NeutralDarkBackground,
    onBackground = NeutralDarkOnBackground,
    surface = NeutralDarkBackground,
    surfaceContainerLow = Color(0xFF191D21),
    surfaceContainer = NeutralDarkSurface,
    surfaceContainerHigh = NeutralDarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF2E343D),
    onSurface = NeutralDarkOnSurface,
    surfaceVariant = NeutralDarkSurfaceVariant,
    onSurfaceVariant = NeutralDarkOnSurfaceVariant,
    outline = NeutralDarkOutline,
    outlineVariant = NeutralDarkOutline
)

private val MasculineLightColors = lightColorScheme(
    primary = MasculineLightPrimary,
    onPrimary = MasculineLightOnPrimary,
    primaryContainer = MasculineLightPrimaryContainer,
    onPrimaryContainer = MasculineLightOnPrimaryContainer,
    secondary = MasculineLightSecondary,
    onSecondary = MasculineLightOnSecondary,
    secondaryContainer = MasculineLightSecondaryContainer,
    onSecondaryContainer = MasculineLightOnSecondaryContainer,
    tertiary = MasculineLightTertiary,
    tertiaryContainer = MasculineLightTertiaryContainer,
    onTertiaryContainer = MasculineLightOnTertiaryContainer,
    background = MasculineLightBackground,
    onBackground = MasculineLightOnBackground,
    surface = MasculineLightBackground,
    surfaceContainerLow = Color(0xFFEBF0F6),
    surfaceContainer = MasculineLightSurface,
    surfaceContainerHigh = MasculineLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDCE4EE),
    onSurface = MasculineLightOnSurface,
    surfaceVariant = MasculineLightSurfaceVariant,
    onSurfaceVariant = MasculineLightOnSurfaceVariant,
    outline = MasculineLightOutline,
    outlineVariant = MasculineLightOutline
)

private val MasculineDarkColors = darkColorScheme(
    primary = MasculineDarkPrimary,
    onPrimary = MasculineDarkOnPrimary,
    primaryContainer = MasculineDarkPrimaryContainer,
    onPrimaryContainer = MasculineDarkOnPrimaryContainer,
    secondary = MasculineDarkSecondary,
    onSecondary = MasculineDarkOnSecondary,
    secondaryContainer = MasculineDarkSecondaryContainer,
    onSecondaryContainer = MasculineDarkOnSecondaryContainer,
    tertiary = MasculineDarkTertiary,
    tertiaryContainer = MasculineDarkTertiaryContainer,
    onTertiaryContainer = MasculineDarkOnTertiaryContainer,
    background = MasculineDarkBackground,
    onBackground = MasculineDarkOnBackground,
    surface = MasculineDarkBackground,
    surfaceContainerLow = Color(0xFF121923),
    surfaceContainer = MasculineDarkSurface,
    surfaceContainerHigh = MasculineDarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF263344),
    onSurface = MasculineDarkOnSurface,
    surfaceVariant = MasculineDarkSurfaceVariant,
    onSurfaceVariant = MasculineDarkOnSurfaceVariant,
    outline = MasculineDarkOutline,
    outlineVariant = MasculineDarkOutline
)

private val AnthraciteLightColors = lightColorScheme(
    primary = AnthraciteLightPrimary,
    onPrimary = AnthraciteLightOnPrimary,
    primaryContainer = AnthraciteLightPrimaryContainer,
    onPrimaryContainer = AnthraciteLightOnPrimaryContainer,
    secondary = AnthraciteLightSecondary,
    onSecondary = AnthraciteLightOnSecondary,
    secondaryContainer = AnthraciteLightSecondaryContainer,
    onSecondaryContainer = AnthraciteLightOnSecondaryContainer,
    tertiary = AnthraciteLightTertiary,
    tertiaryContainer = AnthraciteLightTertiaryContainer,
    onTertiaryContainer = AnthraciteLightOnTertiaryContainer,
    background = AnthraciteLightBackground,
    onBackground = AnthraciteLightOnBackground,
    surface = AnthraciteLightBackground,
    surfaceContainerLow = Color(0xFFEBEDF0),
    surfaceContainer = AnthraciteLightSurface,
    surfaceContainerHigh = AnthraciteLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDCE0E6),
    onSurface = AnthraciteLightOnSurface,
    surfaceVariant = AnthraciteLightSurfaceVariant,
    onSurfaceVariant = AnthraciteLightOnSurfaceVariant,
    outline = AnthraciteLightOutline,
    outlineVariant = AnthraciteLightOutline
)

private val AnthraciteDarkColors = darkColorScheme(
    primary = AnthraciteDarkPrimary,
    onPrimary = AnthraciteDarkOnPrimary,
    primaryContainer = AnthraciteDarkPrimaryContainer,
    onPrimaryContainer = AnthraciteDarkOnPrimaryContainer,
    secondary = AnthraciteDarkSecondary,
    onSecondary = AnthraciteDarkOnSecondary,
    secondaryContainer = AnthraciteDarkSecondaryContainer,
    onSecondaryContainer = AnthraciteDarkOnSecondaryContainer,
    tertiary = AnthraciteDarkTertiary,
    tertiaryContainer = AnthraciteDarkTertiaryContainer,
    onTertiaryContainer = AnthraciteDarkOnTertiaryContainer,
    background = AnthraciteDarkBackground,
    onBackground = AnthraciteDarkOnBackground,
    surface = AnthraciteDarkSurface,
    surfaceContainerLow = AnthraciteDarkSurfaceContainerLow,
    surfaceContainer = AnthraciteDarkSurfaceContainer,
    surfaceContainerHigh = AnthraciteDarkSurfaceContainerHigh,
    surfaceContainerHighest = AnthraciteDarkSurfaceContainerHighest,
    onSurface = AnthraciteDarkOnSurface,
    surfaceVariant = AnthraciteDarkSurfaceVariant,
    onSurfaceVariant = AnthraciteDarkOnSurfaceVariant,
    outline = AnthraciteDarkOutline,
    outlineVariant = AnthraciteDarkOutlineVariant
)

fun colorSchemeFor(colorTheme: AppColorTheme, darkTheme: Boolean): ColorScheme = when (colorTheme) {
    AppColorTheme.DEFAULT -> if (darkTheme) DefaultDarkColors else DefaultLightColors
    AppColorTheme.NEUTRAL -> if (darkTheme) NeutralDarkColors else NeutralLightColors
    AppColorTheme.MASCULINE -> if (darkTheme) MasculineDarkColors else MasculineLightColors
    AppColorTheme.ANTHRACITE_AMBER -> if (darkTheme) AnthraciteDarkColors else AnthraciteLightColors
    AppColorTheme.PAPER -> PaperPalette.colors(darkTheme)
    AppColorTheme.FOREST -> ForestPalette.colors(darkTheme)
    AppColorTheme.OCEAN -> OceanPalette.colors(darkTheme)
    AppColorTheme.IRIS -> IrisPalette.colors(darkTheme)
}

internal fun AppColorTheme.usesDarkColors(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> this == AppColorTheme.ANTHRACITE_AMBER || systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

fun previewSwatchesFor(colorTheme: AppColorTheme, darkTheme: Boolean): List<Color> {
    val colors = colorSchemeFor(colorTheme, darkTheme)
    return listOf(colors.primary, colors.secondary, colors.tertiary)
}

private fun extraColorsFor(colorTheme: AppColorTheme, darkTheme: Boolean): LiteraExtraColors {
    val starColor = when (colorTheme) {
        AppColorTheme.DEFAULT -> if (darkTheme) ChampagneGoldDark else ChampagneGoldLight
        AppColorTheme.NEUTRAL -> Color(0xFFD4A74A)
        AppColorTheme.MASCULINE -> Color(0xFFD99B4E)
        AppColorTheme.ANTHRACITE_AMBER -> AnthraciteDarkPrimary
        AppColorTheme.PAPER, AppColorTheme.FOREST, AppColorTheme.OCEAN, AppColorTheme.IRIS ->
            if (darkTheme) Color(0xFFFFCF70) else Color(0xFF815300)
    }
    return LiteraExtraColors(
        starColor = starColor,
        chartPalette = CategoricalChartPalette,
        isDark = darkTheme,
        readingStatusBg = if (darkTheme) StatusReadingBgDark else StatusReadingBgLight,
        readingStatusFg = if (darkTheme) StatusReadingFgDark else StatusReadingFgLight,
        readStatusBg = if (darkTheme) StatusReadBgDark else StatusReadBgLight,
        readStatusFg = if (darkTheme) StatusReadFgDark else StatusReadFgLight,
        toReadStatusBg = if (darkTheme) StatusToReadBgDark else StatusToReadBgLight,
        toReadStatusFg = if (darkTheme) StatusToReadFgDark else StatusToReadFgLight,
        formatBadgeBg = if (darkTheme) FormatBadgeBgDark else FormatBadgeBgLight,
        formatBadgeFg = if (darkTheme) FormatBadgeFgDark else FormatBadgeFgLight
    )
}

val LiteraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LiteraTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    colorTheme: AppColorTheme = AppColorTheme.ANTHRACITE_AMBER,
    fontStyle: AppFontStyle = AppFontStyle.MODERN,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = colorTheme.usesDarkColors(themeMode, systemDark)

    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val activity = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<ComponentActivity>().firstOrNull() ?: return@SideEffect
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (darkTheme) SystemBarStyle.dark(transparent)
            else SystemBarStyle.light(transparent, transparent)
        // Some three-button navigation bars keep the OS icon tint even in a forced app mode.
        // Let Android supply its contrast scrim in that case, keeping gestures transparent.
        val navigation = if (systemDark == darkTheme) style else SystemBarStyle.auto(
            lightScrim = 0xE6FFFFFF.toInt(), darkScrim = 0xCC101014.toInt()
        )
        activity.enableEdgeToEdge(style, navigation)
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !systemDark
        }
    }

    val colorScheme = colorSchemeFor(colorTheme = colorTheme, darkTheme = darkTheme)
    val typography = buildLiteraTypography(fontStyle = fontStyle)
    val (displayFont, _) = fontPairFor(fontStyle)
    val extraColors = extraColorsFor(colorTheme = colorTheme, darkTheme = darkTheme)

    CompositionLocalProvider(
        LocalLiteraDisplayFont provides displayFont,
        LocalLiteraExtraColors provides extraColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = LiteraShapes,
            content = content
        )
    }
}
