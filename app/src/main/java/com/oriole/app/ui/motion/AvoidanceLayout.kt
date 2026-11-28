package com.oriole.app.ui.motion

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.pow

/** Axis along which sibling items yield away from an active/pressed neighbor. */
enum class AvoidanceAxis {
    Vertical,
    Horizontal
}

/**
 * Computes a spring-animated [Dp] displacement that pushes items at [index] subtly away from
 * [activeIndex], decaying non-linearly with index distance.
 *
 * Returns `0.dp` when [activeIndex] is null or equals [index].
 */
@Composable
fun activeAvoidanceOffset(
    index: Int,
    activeIndex: Int?,
    maxShiftDp: Dp = 6.dp,
    falloff: Float = 0.55f
): Dp {
    val targetShift = if (activeIndex == null || index == activeIndex) {
        0.dp
    } else {
        val delta = index - activeIndex
        val distance = abs(delta)
        if (distance > 3) {
            0.dp
        } else {
            val magnitude = maxShiftDp.value * falloff.pow(distance - 1)
            val direction = if (delta > 0) 1f else -1f
            (magnitude * direction).dp
        }
    }
    val animatedShift by animateDpAsState(
        targetValue = targetShift,
        animationSpec = MotionSpecs.ElasticDpSpring,
        label = "activeAvoidanceOffset"
    )
    return animatedShift
}

/**
 * Applies GPU-accelerated translation along [axis] so sibling cards, list rows, chips, or chart
 * bars smoothly part away from the currently pressed, lifted, or active item at [activeIndex].
 */
fun Modifier.activeAvoidance(
    index: Int,
    activeIndex: Int?,
    axis: AvoidanceAxis = AvoidanceAxis.Vertical,
    maxShiftDp: Dp = 6.dp,
    falloff: Float = 0.55f
): Modifier = composed {
    val shift = activeAvoidanceOffset(
        index = index,
        activeIndex = activeIndex,
        maxShiftDp = maxShiftDp,
        falloff = falloff
    )
    this.graphicsLayer {
        val px = shift.toPx()
        when (axis) {
            AvoidanceAxis.Vertical -> translationY = px
            AvoidanceAxis.Horizontal -> translationX = px
        }
    }
}
