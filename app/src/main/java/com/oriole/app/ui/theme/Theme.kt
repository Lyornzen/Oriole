package com.oriole.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.oriole.app.backend.storage.DeviceFontScanner
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.ChineseStrings
import com.oriole.app.data.EnglishStrings
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.ThemePreference
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionConfig

/**
 * Semantic theme palette exposed via [CrTheme.palette] so screens adapt cleanly between
 * the default minimalist white aesthetic and optional dark mode.
 */
@Immutable
data class CrSemanticColors(
    val canvas: Color,
    val surface: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val inkPlaceholder: Color,
    val inkBorder: Color,
    val line: Color,
    val accent: Color,
    val navIndicator: Color,
    val navBackground: Color,
    val isDark: Boolean
)

private val LightCrPalette = CrSemanticColors(
    canvas = CrColors.CanvasBg,
    surface = CrColors.SurfaceWhite,
    inkPrimary = CrColors.Ink900,
    inkSecondary = CrColors.Ink700,
    inkMuted = CrColors.Ink500,
    inkSubtle = CrColors.Ink400,
    inkPlaceholder = CrColors.Ink300,
    inkBorder = CrColors.Ink200,
    line = CrColors.Line,
    accent = CrColors.Accent,
    navIndicator = CrColors.NavIndicatorBg,
    navBackground = CrColors.NavBarBg,
    isDark = false
)

private val DarkCrPalette = CrSemanticColors(
    canvas = CrColors.DarkCanvasBg,
    surface = CrColors.DarkSurface,
    inkPrimary = CrColors.DarkTextPrimary,
    inkSecondary = Color(0xFFD1D5DB),
    inkMuted = CrColors.DarkTextSecondary,
    inkSubtle = Color(0xFF7B818E),
    inkPlaceholder = Color(0xFF4B505C),
    inkBorder = Color(0xFF2F333D),
    line = CrColors.DarkLine,
    accent = CrColors.Accent,
    navIndicator = Color(0xFF262932),
    navBackground = Color(0xF0191B20),
    isDark = true
)

val LocalCrColors = staticCompositionLocalOf { LightCrPalette }
val LocalAppFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

private val LightMaterialColorScheme = lightColorScheme(
    primary = CrColors.Ink900,
    onPrimary = CrColors.SurfaceWhite,
    secondary = CrColors.Ink700,
    onSecondary = CrColors.SurfaceWhite,
    tertiary = CrColors.Accent,
    onTertiary = CrColors.SurfaceWhite,
    background = CrColors.CanvasBg,
    onBackground = CrColors.Ink900,
    surface = CrColors.SurfaceWhite,
    onSurface = CrColors.Ink900,
    surfaceVariant = CrColors.CanvasBg,
    onSurfaceVariant = CrColors.Ink500,
    outline = CrColors.Ink200,
    outlineVariant = CrColors.Line
)

private val DarkMaterialColorScheme = darkColorScheme(
    primary = CrColors.DarkTextPrimary,
    onPrimary = CrColors.Ink900,
    secondary = Color(0xFFD1D5DB),
    onSecondary = CrColors.Ink900,
    tertiary = CrColors.Accent,
    onTertiary = CrColors.SurfaceWhite,
    background = CrColors.DarkCanvasBg,
    onBackground = CrColors.DarkTextPrimary,
    surface = CrColors.DarkSurface,
    onSurface = CrColors.DarkTextPrimary,
    surfaceVariant = Color(0xFF22252C),
    onSurfaceVariant = CrColors.DarkTextSecondary,
    outline = Color(0xFF2F333D),
    outlineVariant = CrColors.DarkLine
)

/** Convenient accessor for Oriole semantic tokens inside Compose. */
object CrTheme {
    val palette: CrSemanticColors
        @Composable
        get() = LocalCrColors.current
}

/**
 * Root theme composable for Oriole, providing [LocalCrColors], [LocalMotionConfig],
 * and [LocalAppStrings].
 */
@Composable
fun OrioleTheme(
    themePreference: ThemePreference = ThemePreference.LIGHT,
    animationSpeedPreset: AnimationSpeedPreset = AnimationSpeedPreset.NORMAL,
    customAnimationSpeed: Float = 1.0f,
    appLanguage: AppLanguage = AppLanguage.ENGLISH,
    fontPath: String = "",
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
        ThemePreference.AUTO -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkCrPalette else LightCrPalette
    val colorScheme = if (useDark) DarkMaterialColorScheme else LightMaterialColorScheme
    val motionConfig = remember(animationSpeedPreset, customAnimationSpeed) {
        MotionConfig(animationSpeedPreset, customAnimationSpeed)
    }
    val activeFontFamily = remember(fontPath) {
        DeviceFontScanner.loadFontFamily(fontPath)
    }
    val typography = remember(activeFontFamily) {
        orioleTypography(activeFontFamily)
    }
    val strings = when (appLanguage) {
        AppLanguage.ENGLISH -> EnglishStrings
        AppLanguage.CHINESE -> ChineseStrings
    }

    CompositionLocalProvider(
        LocalCrColors provides palette,
        LocalMotionConfig provides motionConfig,
        LocalAppStrings provides strings,
        LocalAppFontFamily provides activeFontFamily
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = OrioleShapes
        ) {
            ProvideTextStyle(value = TextStyle(fontFamily = activeFontFamily)) {
                content()
            }
        }
    }
}
