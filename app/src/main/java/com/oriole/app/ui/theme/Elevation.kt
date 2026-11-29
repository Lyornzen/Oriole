package com.oriole.app.ui.theme

import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Five elevation tiers matching prototype/index.html:
 * - [E0]: page background
 * - [E1]: chips, tiles, icon buttons, grouped cards (rendered via hairline border for 0-shadow GPU cost)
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
 * Applies Oriole elevation styling for [level] and [shape].
 * [CrElevationLevel.E1] uses a fast 0.75.dp hairline border to avoid 3D shadow RenderNode
 * overhead on dense chips and buttons, while E2/E3/E4 render real soft shadows.
 */
fun Modifier.crShadow(
    level: CrElevationLevel,
    shape: Shape = CrShapes.md
): Modifier = when (level) {
    CrElevationLevel.E0 -> this
    CrElevationLevel.E1 -> border(
        width = 0.75.dp,
        color = CrColors.Ink200.copy(alpha = 0.65f),
        shape = shape
    )
    else -> shadow(
        elevation = level.elevation,
        shape = shape,
        clip = false,
        ambientColor = CrColors.ShadowInk.copy(alpha = level.ambientAlpha),
        spotColor = CrColors.ShadowInk.copy(alpha = level.spotAlpha)
    )
}
