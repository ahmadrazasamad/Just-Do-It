package com.justdoit.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Brand color schemes. Material You dynamic color is deliberately not used: the app always
 * shows the JUST DO IT palette. Surfaces are flat: surfaceTint is transparent, so elevated
 * surfaces don't get Material's blue-ish tint.
 */

private val LightColors = lightColorScheme(
    primary = BlueOnLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6FF),
    onPrimaryContainer = Color(0xFF002A66),
    inversePrimary = Color(0xFF8AB8FF),
    secondary = BrandSlate,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E9F1),
    onSecondaryContainer = Color(0xFF1E2A3B),
    tertiary = BrandCyan,
    onTertiary = BrandNavy,
    tertiaryContainer = Color(0xFFCCFAFF),
    onTertiaryContainer = Color(0xFF00363D),
    background = BrandOffWhite,
    onBackground = BrandNavy,
    surface = BrandOffWhite,
    onSurface = BrandNavy,
    surfaceVariant = Color(0xFFE9EEF5),
    onSurfaceVariant = BrandSlate,
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF1B2436),
    inverseOnSurface = BrandOffWhite,
    error = CoralOnLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFE3E6),
    onErrorContainer = Color(0xFF5C0A14),
    outline = Color(0xFF7F8CA0),
    outlineVariant = Color(0xFFE1E7EF),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4E9F0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1F4F9),
    surfaceContainerHighest = Color(0xFFE9EEF5),
)

private val DarkColors = darkColorScheme(
    primary = BlueOnDark,
    onPrimary = BrandNavy,
    primaryContainer = Color(0xFF0F3A80),
    onPrimaryContainer = Color(0xFFD6E6FF),
    inversePrimary = BlueOnLight,
    secondary = SlateOnDark,
    onSecondary = BrandNavy,
    secondaryContainer = Color(0xFF25304A),
    onSecondaryContainer = Color(0xFFDCE3EE),
    tertiary = BrandCyan,
    onTertiary = BrandNavy,
    tertiaryContainer = Color(0xFF004F57),
    onTertiaryContainer = Color(0xFFCCFAFF),
    background = BrandNavy,
    onBackground = TextOnDark,
    surface = BrandNavy,
    onSurface = TextOnDark,
    surfaceVariant = Color(0xFF1C2638),
    onSurfaceVariant = SlateOnDark,
    surfaceTint = Color.Transparent,
    inverseSurface = TextOnDark,
    inverseOnSurface = NavySurface,
    error = BrandCoral,
    onError = BrandNavy,
    errorContainer = Color(0xFF5C1620),
    onErrorContainer = Color(0xFFFFD9DC),
    outline = Color(0xFF64718A),
    outlineVariant = Color(0xFF222C40),
    scrim = Color.Black,
    surfaceBright = Color(0xFF222C40),
    surfaceDim = BrandNavy,
    surfaceContainerLowest = Color(0xFF080E1A),
    surfaceContainerLow = NavySurface,
    surfaceContainer = NavySurface,
    surfaceContainerHigh = Color(0xFF1A2336),
    surfaceContainerHighest = Color(0xFF222C40),
)

/** Brand colors that Material's color scheme has no slot for. */
@Immutable
data class BrandColors(
    /** The logo's ring: always cyan. */
    val logoRing: Color,
    /** The logo's check mark and text: blue in light theme, white in dark theme. */
    val logoMark: Color,
    /** Cyan accent: completed-checkbox fill, ring motifs, highlights. Not for text on light. */
    val accent: Color,
    /** Overdue dates and delete actions (text). */
    val overdue: Color,
    /** Warnings (text and icons). Never coral: that's for overdue and delete only. */
    val warning: Color,
    /** Behind a warning banner, and the text on it. */
    val warningContainer: Color,
    val onWarningContainer: Color,
)

private val LightBrandColors = BrandColors(
    logoRing = BrandCyan,
    logoMark = BrandBlue,
    accent = BrandCyan,
    overdue = CoralOnLight,
    warning = AmberOnLight,
    warningContainer = AmberContainerLight,
    onWarningContainer = OnAmberContainerLight,
)

private val DarkBrandColors = BrandColors(
    logoRing = BrandCyan,
    logoMark = Color.White,
    accent = BrandCyan,
    overdue = BrandCoral,
    warning = AmberOnDark,
    warningContainer = AmberContainerDark,
    onWarningContainer = OnAmberContainerDark,
)

private val LocalBrandColors = staticCompositionLocalOf { LightBrandColors }

/** Access to the brand-only colors, next to MaterialTheme: `JustDoItTheme.brandColors.logoRing`. */
object JustDoItTheme {
    val brandColors: BrandColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBrandColors.current
}

/**
 * The app theme. `darkTheme` follows the configuration the activity is shown in: the phone's
 * setting, or the app-wide Light/Dark override once Settings exist (Phase 7).
 */
@Composable
fun JustDoItTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBrandColors provides if (darkTheme) DarkBrandColors else LightBrandColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = Typography,
            shapes = Shapes,
            content = content,
        )
    }
}
