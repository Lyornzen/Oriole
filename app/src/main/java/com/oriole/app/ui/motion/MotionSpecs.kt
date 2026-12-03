package com.oriole.app.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.oriole.app.data.AnimationSpeedPreset
import kotlin.math.roundToInt

/**
 * Calm, restrained non-linear physics springs and emphasized easing curves for Oriole.
 */
object MotionSpecs {
    val SnappySpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMedium
    )

    val ElasticSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    val GentleSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = Spring.StiffnessLow
    )

    val ReflowSpring: SpringSpec<IntSize> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMediumLow
    )

    val ElasticDpSpring: SpringSpec<Dp> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )

    val PlacementSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    val EmphasizedEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
}

/**
 * Dynamic motion configuration derived from [AnimationSpeedPreset] and optional [customSpeed].
 * Provided app-wide via [LocalMotionConfig] inside `OrioleTheme`.
 */
@Immutable
data class MotionConfig(
    val preset: AnimationSpeedPreset = AnimationSpeedPreset.NORMAL,
    val customSpeed: Float = 1.0f
) {
    val effectiveSpeed: Float = if (preset == AnimationSpeedPreset.CUSTOM) {
        customSpeed.coerceIn(0.3f, 2.5f)
    } else {
        preset.speedMultiplier
    }

    val durationScale: Float = (1f / effectiveSpeed).coerceIn(0.35f, 3.3f)
    val stiffnessMultiplier: Float = (effectiveSpeed * effectiveSpeed).coerceIn(0.18f, 4.5f)
    val dampingOffset: Float = when {
        effectiveSpeed > 1.3f -> 0.04f
        effectiveSpeed < 0.8f -> -0.02f
        else -> 0f
    }

    val isEnabled: Boolean = true

    val snappySpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.88f,
        baseStiffness = Spring.StiffnessMedium
    )

    val elasticSpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.78f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    val gentleSpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.92f,
        baseStiffness = Spring.StiffnessLow
    )

    val reflowSpring: FiniteAnimationSpec<IntSize> = scaledSpring(
        baseDamping = 0.88f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    val elasticDpSpring: FiniteAnimationSpec<Dp> = scaledSpring(
        baseDamping = 0.80f,
        baseStiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = 0.25.dp
    )

    val placementSpring: FiniteAnimationSpec<IntOffset> = scaledSpring(
        baseDamping = 0.86f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    fun tweenDuration(baseMs: Int): Int =
        (baseMs * durationScale).roundToInt().coerceAtLeast(16)

    fun <T> tweenSpec(
        baseMs: Int,
        easing: Easing = MotionSpecs.EmphasizedEasing
    ): FiniteAnimationSpec<T> =
        tween(durationMillis = tweenDuration(baseMs), easing = easing)

    private fun <T> scaledSpring(
        baseDamping: Float,
        baseStiffness: Float,
        visibilityThreshold: T? = null
    ): FiniteAnimationSpec<T> {
        val damping = (baseDamping + dampingOffset).coerceIn(0.72f, 0.96f)
        val stiffness = (baseStiffness * stiffnessMultiplier).coerceAtLeast(50f)
        return spring(
            dampingRatio = damping,
            stiffness = stiffness,
            visibilityThreshold = visibilityThreshold
        )
    }
}

/** Current [MotionConfig] controlled by Settings -> Animation speed. */
val LocalMotionConfig = staticCompositionLocalOf { MotionConfig(AnimationSpeedPreset.NORMAL) }
