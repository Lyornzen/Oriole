package com.oriole.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Default x1.6 corner-radius tokens from prototype/index.html.
 */
object CrRadius {
    val dot = 2.dp
    val tag = 4.dp
    val xs = 6.4.dp
    val sm = 9.6.dp
    val md = 16.dp
    val lg = 22.4.dp
}

/**
 * Reusable [RoundedCornerShape] tokens for Oriole surfaces and controls.
 */
object CrShapes {
    val dot = RoundedCornerShape(CrRadius.dot)
    val tag = RoundedCornerShape(CrRadius.tag)
    val xs = RoundedCornerShape(CrRadius.xs)
    val sm = RoundedCornerShape(CrRadius.sm)
    val md = RoundedCornerShape(CrRadius.md)
    val lg = RoundedCornerShape(CrRadius.lg)
    val sheetTop = RoundedCornerShape(topStart = CrRadius.lg, topEnd = CrRadius.lg)
}

/**
 * Material 3 shape scheme wired to the Oriole x1.6 corner scale.
 */
val OrioleShapes = Shapes(
    extraSmall = CrShapes.xs,
    small = CrShapes.sm,
    medium = CrShapes.md,
    large = CrShapes.lg,
    extraLarge = RoundedCornerShape(28.dp)
)
