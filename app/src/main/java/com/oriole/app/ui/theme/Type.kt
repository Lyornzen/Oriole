package com.oriole.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Typography styles matching the design-system specification in prototype/index.html.
 * Leaves [TextStyle.fontFamily] unset (`null`) so [LocalTextStyle] / [MaterialTheme.typography]
 * propagates the user's selected device font globally.
 */
object CrTextStyles {
    val Display = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.02).em
    )

    val Lyric = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.015).em
    )

    val Title = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.01).em
    )

    val Body = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 20.sp
    )

    val Caption = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val Overline = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.08.em
    )
}

/**
 * Builds Material 3 [Typography] bound to [fontFamily] for global device font switching.
 */
fun orioleTypography(fontFamily: FontFamily = FontFamily.Default): Typography = Typography(
    displaySmall = CrTextStyles.Display.copy(fontFamily = fontFamily),
    headlineMedium = CrTextStyles.Lyric.copy(fontFamily = fontFamily),
    headlineSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.02).em
    ),
    titleLarge = CrTextStyles.Title.copy(fontFamily = fontFamily),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = CrTextStyles.Body.copy(fontFamily = fontFamily),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    ),
    bodySmall = CrTextStyles.Caption.copy(fontFamily = fontFamily),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp
    ),
    labelSmall = CrTextStyles.Overline.copy(fontFamily = fontFamily)
)

/** Default Material 3 typography scale. */
val OrioleTypography = orioleTypography(FontFamily.Default)
