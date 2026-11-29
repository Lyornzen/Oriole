package com.oriole.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Click modifier that compresses smoothly on press and rebounds with the active
 * [LocalMotionConfig] elastic spring, using a zero-`composed` [Modifier.Node] fast path.
 */
fun Modifier.elasticClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.94f,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = this
    .then(
        PressScaleElement(
            enabled = enabled,
            pressScale = pressScale
        )
    )
    .clickable(
        interactionSource = null,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick
    )

/**
 * Click modifier overload that observes an external [interactionSource] without `composed {}`.
 */
fun Modifier.elasticClickable(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressScale: Float = 0.94f,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = this
    .then(
        InteractionPressScaleElement(
            interactionSource = interactionSource,
            enabled = enabled,
            pressScale = pressScale
        )
    )
    .clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick
    )

/**
 * Animates scale elastically between [activeScale] and [inactiveScale] based on [active] state
 * without `composed {}` overhead. Uses [LocalMotionConfig] when [spec] is null.
 */
fun Modifier.elasticScale(
    active: Boolean,
    activeScale: Float = 1f,
    inactiveScale: Float = 0.93f,
    spec: AnimationSpec<Float>? = null
): Modifier = this.then(
    ElasticScaleElement(
        active = active,
        activeScale = activeScale,
        inactiveScale = inactiveScale,
        spec = spec
    )
)

private data class PressScaleElement(
    val enabled: Boolean,
    val pressScale: Float
) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(enabled, pressScale)
    override fun update(node: PressScaleNode) {
        node.updateParams(enabled, pressScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticClickable"
        properties["enabled"] = enabled
        properties["pressScale"] = pressScale
    }
}

private class PressScaleNode(
    private var enabled: Boolean,
    private var pressScale: Float
) : Modifier.Node(),
    PointerInputModifierNode,
    LayoutModifierNode,
    CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(1f)
    private var animJob: Job? = null
    private var pressDelayJob: Job? = null
    private var downPos: Offset = Offset.Zero

    fun updateParams(enabled: Boolean, pressScale: Float) {
        this.enabled = enabled
        this.pressScale = pressScale
        if (!enabled && scaleAnim.targetValue != 1f) {
            pressDelayJob?.cancel()
            animateToScale(1f)
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (!enabled) return
        if (pass == PointerEventPass.Main &&
            pointerEvent.type == PointerEventType.Press
        ) {
            val downChange = pointerEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
            if (downChange != null) {
                downPos = downChange.position
                pressDelayJob?.cancel()
                pressDelayJob = coroutineScope.launch {
                    // Delay compression by 45ms so scroll gestures cancel before allocating a layer.
                    delay(45L)
                    animateToScale(pressScale)
                }
            }
        } else if (pass == PointerEventPass.Final) {
            when (pointerEvent.type) {
                PointerEventType.Move -> {
                    val movedOrConsumed = pointerEvent.changes.any { change ->
                        change.isConsumed || (change.position - downPos).getDistanceSquared() > 576f
                    }
                    if (movedOrConsumed) {
                        pressDelayJob?.cancel()
                        pressDelayJob = null
                        if (scaleAnim.value != 1f || scaleAnim.isRunning) {
                            snapToOne()
                        }
                    }
                }
                PointerEventType.Release, PointerEventType.Exit -> {
                    pressDelayJob?.cancel()
                    pressDelayJob = null
                    if (scaleAnim.targetValue != 1f) {
                        animateToScale(1f)
                    }
                }
            }
        }
    }

    override fun onCancelPointerInput() {
        pressDelayJob?.cancel()
        pressDelayJob = null
        if (scaleAnim.value != 1f || scaleAnim.isRunning) {
            snapToOne()
        }
    }

    private fun snapToOne() {
        if (!isAttached) return
        animJob?.cancel()
        animJob = coroutineScope.launch {
            scaleAnim.snapTo(1f)
            invalidatePlacement()
        }
    }

    private fun animateToScale(target: Float) {
        if (!isAttached) return
        val motion = currentValueOf(LocalMotionConfig)
        animJob?.cancel()
        if (!motion.isEnabled) {
            if (scaleAnim.value != target) {
                animJob = coroutineScope.launch {
                    scaleAnim.snapTo(target)
                    invalidatePlacement()
                }
            }
            return
        }
        animJob = coroutineScope.launch {
            invalidatePlacement()
            scaleAnim.animateTo(target, motion.elasticSpring)
            if (scaleAnim.value == 1f) {
                invalidatePlacement()
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (scaleAnim.value == 1f && !scaleAnim.isRunning) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val s = scaleAnim.value
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}

private data class InteractionPressScaleElement(
    val interactionSource: MutableInteractionSource,
    val enabled: Boolean,
    val pressScale: Float
) : ModifierNodeElement<InteractionPressScaleNode>() {
    override fun create() = InteractionPressScaleNode(interactionSource, enabled, pressScale)
    override fun update(node: InteractionPressScaleNode) {
        node.updateParams(interactionSource, enabled, pressScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticClickableWithSource"
        properties["enabled"] = enabled
        properties["pressScale"] = pressScale
    }
}

private class InteractionPressScaleNode(
    private var interactionSource: MutableInteractionSource,
    private var enabled: Boolean,
    private var pressScale: Float
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    fun updateParams(
        interactionSource: MutableInteractionSource,
        enabled: Boolean,
        pressScale: Float
    ) {
        val sourceChanged = this.interactionSource !== interactionSource
        this.interactionSource = interactionSource
        this.enabled = enabled
        this.pressScale = pressScale
        if (sourceChanged && isAttached) {
            startCollecting()
        }
        if (!enabled && scaleAnim.targetValue != 1f) {
            animateToScale(1f)
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            var pressedCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressedCount++
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        pressedCount = (pressedCount - 1).coerceAtLeast(0)
                    }
                }
                val target = if (pressedCount > 0 && enabled) pressScale else 1f
                if (scaleAnim.targetValue != target) {
                    animateToScale(target)
                }
            }
        }
    }

    private fun animateToScale(target: Float) {
        if (!isAttached) return
        val motion = currentValueOf(LocalMotionConfig)
        animJob?.cancel()
        if (!motion.isEnabled) {
            if (scaleAnim.value != target) {
                animJob = coroutineScope.launch {
                    scaleAnim.snapTo(target)
                    invalidatePlacement()
                }
            }
            return
        }
        animJob = coroutineScope.launch {
            invalidatePlacement()
            scaleAnim.animateTo(target, motion.elasticSpring)
            if (scaleAnim.value == 1f) {
                invalidatePlacement()
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (scaleAnim.value == 1f && !scaleAnim.isRunning) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val s = scaleAnim.value
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}

private data class ElasticScaleElement(
    val active: Boolean,
    val activeScale: Float,
    val inactiveScale: Float,
    val spec: AnimationSpec<Float>?
) : ModifierNodeElement<ElasticScaleNode>() {
    override fun create() = ElasticScaleNode(active, activeScale, inactiveScale, spec)
    override fun update(node: ElasticScaleNode) {
        node.updateParams(active, activeScale, inactiveScale, spec)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "elasticScale"
        properties["active"] = active
        properties["activeScale"] = activeScale
        properties["inactiveScale"] = inactiveScale
    }
}

private class ElasticScaleNode(
    private var active: Boolean,
    private var activeScale: Float,
    private var inactiveScale: Float,
    private var spec: AnimationSpec<Float>?
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(if (active) activeScale else inactiveScale)
    private var animJob: Job? = null

    fun updateParams(
        active: Boolean,
        activeScale: Float,
        inactiveScale: Float,
        spec: AnimationSpec<Float>?
    ) {
        this.active = active
        this.activeScale = activeScale
        this.inactiveScale = inactiveScale
        this.spec = spec
        val target = if (active) activeScale else inactiveScale
        if (scaleAnim.targetValue == target || !isAttached) return

        val motion = currentValueOf(LocalMotionConfig)
        animJob?.cancel()
        if (!motion.isEnabled) {
            animJob = coroutineScope.launch {
                scaleAnim.snapTo(target)
                invalidatePlacement()
            }
        } else {
            val animSpec = spec ?: motion.elasticSpring
            animJob = coroutineScope.launch {
                invalidatePlacement()
                scaleAnim.animateTo(target, animSpec)
                if (scaleAnim.value == 1f) {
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
            if (scaleAnim.value == 1f && !scaleAnim.isRunning) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val s = scaleAnim.value
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}
