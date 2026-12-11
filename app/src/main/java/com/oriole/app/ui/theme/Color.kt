package com.oriole.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Minimalist white design-system color tokens matching prototype/index.html.
 */
object CrColors {
    val Ink900 = Color(0xFF0E0F11)
    val Ink700 = Color(0xFF34373D)
    val Ink500 = Color(0xFF6A6E76)
    val Ink400 = Color(0xFF989CA4)
    val Ink300 = Color(0xFFC5C8CE)
    val Ink200 = Color(0xFFE6E8EB)
    val Line = Color(0xFFEEEFF2)

    val CanvasBg = Color(0xFFF5F6F8)
    val SurfaceWhite = Color(0xFFFFFFFF)
    val NavIndicatorBg = Color(0xFFEDEEF1)
    val NavBarBg = Color(0xF0FFFFFF)
    val ScrimDark = Color(0x570E0F11)
    val ShadowInk = Color(0xFF0F1218)

    /** Restrained single accent reserved for playing track, progress, likes, and active repeat. */
    val Accent = Color(0xFFE0533D)

    val StatusGreen = Color(0xFF3BA55C)
    val StatusAmber = Color(0xFFD99A2B)

    // Desaturated source dot colors (6 dp indicators)
    val SourceNetEase = Color(0xFFC8574D)
    val SourceQqMusic = Color(0xFF31C27C)
    val SourceLocal = Color(0xFF6A6E76)
    val SourceNavidrome = Color(0xFF4A78A8)
    val SourceJellyfin = Color(0xFF8466A8)
    val SourceEmby = Color(0xFF4E9A6A)
    val SourceWebDav = Color(0xFFB08A3E)

    // Dark theme overrides when user explicitly picks Dark mode in Settings
    val DarkCanvasBg = Color(0xFF101114)
    val DarkSurface = Color(0xFF191B20)
    val DarkLine = Color(0xFF282B33)
    val DarkTextPrimary = Color(0xFFF3F4F6)
    val DarkTextSecondary = Color(0xFFA0A5B0)
}

/**
 * Three-stop palette used to render procedural album covers and subtle cover-washed backgrounds.
 */
@Immutable
data class CoverPalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color
)

/**
 * Eight procedural cover palettes mirrored from `PAL` in prototype/index.html.
 */
val CoverPalettes: List<CoverPalette> = listOf(
    CoverPalette(Color(0xFF2B3A55), Color(0xFFCE7777), Color(0xFFE8C4C4)),
    CoverPalette(Color(0xFF3F4E4F), Color(0xFFA27B5C), Color(0xFFDCD7C9)),
    CoverPalette(Color(0xFF1F4E5F), Color(0xFF79A3B1), Color(0xFFE4F1F6)),
    CoverPalette(Color(0xFF5C3D2E), Color(0xFFB85C38), Color(0xFFE0C097)),
    CoverPalette(Color(0xFF2C3639), Color(0xFFA5C9CA), Color(0xFFF3EFE0)),
    CoverPalette(Color(0xFF3E3B5C), Color(0xFF8F84C9), Color(0xFFE6E1FA)),
    CoverPalette(Color(0xFF4A5D23), Color(0xFFA3B18A), Color(0xFFECEBDA)),
    CoverPalette(Color(0xFF22223B), Color(0xFF9A8C98), Color(0xFFF2E9E4))
)

/** Returns the deterministic [CoverPalette] for [coverIndex]. */
fun coverPaletteFor(coverIndex: Int): CoverPalette {
    if (coverIndex < 0) {
        return CoverPalette(Color(0xFF2A2C31), Color(0xFF55585F), Color(0xFF8F949D))
    }
    return CoverPalettes[coverIndex % CoverPalettes.size]
}
