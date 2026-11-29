package com.oriole.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
 * Returns `0.dp` immediately when [activeIndex] is null, equals [index], or animations are off.
 */
@Composable
fun activeAvoidanceOffset(
    index: Int,
    activeIndex: Int?,
    maxShiftDp: Dp = 6.dp,
    falloff: Float = 0.55f
): Dp {
    val targetShift = computeTargetShiftDp(index, activeIndex, maxShiftDp.value, falloff).dp
    val motion = LocalMotionConfig.current
    if (!motion.isEnabled) return targetShift

    val animatedShift by animateDpAsState(
        targetValue = targetShift,
        animationSpec = motion.elasticDpSpring,
        label = "activeAvoidanceOffset"
    )
    return animatedShift
}

/**
 * Applies GPU-accelerated translation along [axis] so sibling cards, list rows, chips, or chart
 * bars smoothly part away from the currently pressed, lifted, or active item at [activeIndex].
 *
 * Implemented as a zero-`composed` [Modifier.Node] with a no-layer fast path when inactive.
 */
fun Modifier.activeAvoidance(
    index: Int,
    activeIndex: Int?,
    axis: AvoidanceAxis = AvoidanceAxis.Vertical,
    maxShiftDp: Dp = 6.dp,
    falloff: Float = 0.55f
): Modifier = this.then(
    ActiveAvoidanceElement(
        index = index,
        activeIndex = activeIndex,
        axis = axis,
        maxShiftDp = maxShiftDp,
        falloff = falloff
    )
)

private fun computeTargetShiftDp(
    index: Int,
    activeIndex: Int?,
    maxShiftDp: Float,
    falloff: Float
): Float {
    if (activeIndex == null || index == activeIndex) return 0f
    val delta = index - activeIndex
    val distance = abs(delta)
    if (distance > 3) return 0f
    val magnitude = maxShiftDp * falloff.pow(distance - 1)
    val direction = if (delta > 0) 1f else -1f
    return magnitude * direction
}

private data class ActiveAvoidanceElement(
    val index: Int,
    val activeIndex: Int?,
    val axis: AvoidanceAxis,
    val maxShiftDp: Dp,
    val falloff: Float
) : ModifierNodeElement<ActiveAvoidanceNode>() {
    override fun create() = ActiveAvoidanceNode(index, activeIndex, axis, maxShiftDp, falloff)
    override fun update(node: ActiveAvoidanceNode) {
        node.updateParams(index, activeIndex, axis, maxShiftDp, falloff)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "activeAvoidance"
        properties["index"] = index
        properties["activeIndex"] = activeIndex
        properties["axis"] = axis
        properties["maxShiftDp"] = maxShiftDp
    }
}

private class ActiveAvoidanceNode(
    index: Int,
    activeIndex: Int?,
    private var axis: AvoidanceAxis,
    maxShiftDp: Dp,
    falloff: Float
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val shiftAnim = Animatable(
        computeTargetShiftDp(index, activeIndex, maxShiftDp.value, falloff)
    )
    private var animJob: Job? = null

    fun updateParams(
        index: Int,
        activeIndex: Int?,
        axis: AvoidanceAxis,
        maxShiftDp: Dp,
        falloff: Float
    ) {
        this.axis = axis
        val target = computeTargetShiftDp(index, activeIndex, maxShiftDp.value, falloff)
        if (shiftAnim.targetValue == target || !isAttached) return

        val motion = currentValueOf(LocalMotionConfig)
        animJob?.cancel()
        if (!motion.isEnabled) {
            animJob = coroutineScope.launch {
                shiftAnim.snapTo(target)
                invalidatePlacement()
            }
        } else {
            animJob = coroutineScope.launch {
                invalidatePlacement()
                shiftAnim.animateTo(target, motion.elasticSpring)
                if (shiftAnim.value == 0f) {
                    invalidatePlacement()
                }
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (shiftAnim.value == 0f && !shiftAnim.isRunning) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val px = shiftAnim.value.dp.toPx()
                    when (axis) {
                        AvoidanceAxis.Vertical -> translationY = px
                        AvoidanceAxis.Horizontal -> translationX = px
                    }
                }
            }
        }
    }
}
