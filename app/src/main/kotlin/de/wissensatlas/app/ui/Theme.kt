package de.wissensatlas.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import de.wissensatlas.app.R
import de.wissensatlas.app.data.Settings
import de.wissensatlas.app.data.ThemeMode

val Serif = FontFamily(
    Font(R.font.newsreader_medium, FontWeight.Medium),
    Font(R.font.newsreader_semibold, FontWeight.SemiBold),
)
val Sans = FontFamily(
    Font(R.font.source_sans_regular, FontWeight.Normal),
    Font(R.font.source_sans_semibold, FontWeight.SemiBold),
)

private val Paper = Color(0xFFFAF9F6)
private val Ink = Color(0xFF172125)
private val Petrol = Color(0xFF075F60)

private val LightColors = lightColorScheme(
    primary = Petrol,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E6E4),
    onPrimaryContainer = Color(0xFF063F40),
    secondary = Color(0xFF45565B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EAE8),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF8A4B1F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E4D6),
    onTertiaryContainer = Color(0xFF4A2508),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEDEAE2),
    onSurfaceVariant = Color(0xFF4C585C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F3EE),
    surfaceContainer = Color(0xFFF1EFE8),
    surfaceContainerHigh = Color(0xFFEBE8E0),
    surfaceContainerHighest = Color(0xFFE5E2D9),
    outline = Color(0xFF75807F),
    outlineVariant = Color(0xFFD9D5CB),
    error = Color(0xFF9B2C1F),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF86C5C2),
    onPrimary = Color(0xFF05302F),
    primaryContainer = Color(0xFF1E4545),
    onPrimaryContainer = Color(0xFFCBE6E3),
    secondary = Color(0xFFB4C1C3),
    onSecondary = Color(0xFF1F2A2D),
    secondaryContainer = Color(0xFF2E3A3D),
    onSecondaryContainer = Color(0xFFDCE5E6),
    tertiary = Color(0xFFDDAF87),
    onTertiary = Color(0xFF44250C),
    tertiaryContainer = Color(0xFF4B3421),
    onTertiaryContainer = Color(0xFFF2DCC7),
    background = Color(0xFF14181A),
    onBackground = Color(0xFFE6E3DC),
    surface = Color(0xFF14181A),
    onSurface = Color(0xFFE6E3DC),
    surfaceVariant = Color(0xFF2A3134),
    onSurfaceVariant = Color(0xFFB3BBBC),
    surfaceContainerLowest = Color(0xFF101315),
    surfaceContainerLow = Color(0xFF191E20),
    surfaceContainer = Color(0xFF1D2325),
    surfaceContainerHigh = Color(0xFF252B2E),
    surfaceContainerHighest = Color(0xFF2E3538),
    outline = Color(0xFF8A9596),
    outlineVariant = Color(0xFF353D40),
    error = Color(0xFFF0A79A),
)

private fun serif(size: Int, line: Int, weight: FontWeight = FontWeight.Medium) = TextStyle(
    fontFamily = Serif, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
    lineBreak = LineBreak.Heading,
)

private fun sans(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Sans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
)

private val AppTypography = Typography(
    displayLarge = serif(40, 44),
    displayMedium = serif(34, 39),
    displaySmall = serif(30, 35),
    headlineLarge = serif(28, 33),
    headlineMedium = serif(24, 30),
    headlineSmall = serif(21, 27, FontWeight.SemiBold),
    titleLarge = serif(20, 25, FontWeight.SemiBold),
    titleMedium = sans(17, 23, FontWeight.SemiBold),
    titleSmall = sans(15, 20, FontWeight.SemiBold),
    bodyLarge = sans(18, 27),
    bodyMedium = sans(16, 23),
    bodySmall = sans(14, 20),
    labelLarge = sans(15, 20, FontWeight.SemiBold),
    labelMedium = sans(14, 18, FontWeight.SemiBold),
    labelSmall = sans(13, 17),
)

private val LargeTypography = with(AppTypography) {
    fun TextStyle.hyphenated() = copy(hyphens = Hyphens.Auto)
    copy(
        displayLarge = displayLarge.hyphenated(), displayMedium = displayMedium.hyphenated(), displaySmall = displaySmall.hyphenated(),
        headlineLarge = headlineLarge.hyphenated(), headlineMedium = headlineMedium.hyphenated(), headlineSmall = headlineSmall.hyphenated(),
        titleLarge = titleLarge.hyphenated(), titleMedium = titleMedium.hyphenated(),
    )
}

/** Persönliche Leseeinstellungen, zusätzlich zur Schriftgröße des Systems. */
@Immutable
data class ReadingStyle(val scale: Float = 1f, val lineSpacing: Float = 1.5f) {
    fun body(base: Int = 18) = TextStyle(
        fontFamily = Sans,
        fontSize = (base * scale).sp,
        lineHeight = (base * scale * lineSpacing).sp,
        hyphens = Hyphens.Auto,
        lineBreak = LineBreak.Paragraph,
    )
}

val LocalReadingStyle = staticCompositionLocalOf { ReadingStyle() }

@Composable
fun Settings.isDark(): Boolean = when (theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun WissensatlasTheme(settings: Settings, content: @Composable () -> Unit) {
    // Überschriften werden nur bei stark vergrößerter Schrift getrennt, wo lange Wörter sonst überlaufen.
    val typography = if (LocalDensity.current.fontScale > 1.3f) LargeTypography else AppTypography
    MaterialTheme(colorScheme = if (settings.isDark()) DarkColors else LightColors, typography = typography) {
        CompositionLocalProvider(
            LocalReadingStyle provides ReadingStyle(settings.textScale, settings.lineSpacing),
            content = content,
        )
    }
}
