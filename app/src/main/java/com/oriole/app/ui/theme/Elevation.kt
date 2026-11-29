package com.oriole.app.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Five elevation tiers matching prototype/index.html:
 * - [E0]: page background
 * - [E1]: chips, tiles, icon buttons, grouped cards
 * - [E2]: cards, search field, lifted playing row
 * - [E3]: floating mini-player, prominent covers
 * - [E4]: modal bottom sheets
 */
enum class CrElevationLevel(
    val elevation: Dp,
    val ambientAlpha: Float,
    val spotAlpha: Float
) {
    E0(0.dp, 0f, 0f),
    E1(1.dp, 0.035f, 0.05f),
    E2(6.dp, 0.08f, 0.14f),
    E3(14.dp, 0.10f, 0.22f),
    E4(24.dp, 0.12f, 0.28f)
}

/**
 * Applies Oriole soft ink-tinted shadow for the given [level] and [shape].
 */
fun Modifier.crShadow(
    level: CrElevationLevel,
    shape: Shape = CrShapes.md
): Modifier {
    if (level == CrElevationLevel.E0) return this
    return shadow(
        elevation = level.elevation,
        shape = shape,
        clip = false,
        ambientColor = CrColors.ShadowInk.copy(alpha = level.ambientAlpha),
        spotColor = CrColors.ShadowInk.copy(alpha = level.spotAlpha)
    )
}
