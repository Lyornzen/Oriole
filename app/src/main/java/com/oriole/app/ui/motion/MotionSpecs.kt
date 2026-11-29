package com.oriole.app.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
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
 * Non-linear physics springs and emphasized easing curves for Oriole.
 */
object MotionSpecs {
    /** Fast, crisp spring for toggles, tabs, and segmented controls. */
    val SnappySpring: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium
    )

    /** Bouncy spring for tactile press-down/release, cover scaling, and active avoidance. */
    val ElasticSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.54f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Calm, lyrical spring for scroll-to-line, fade washes, and ambient motion. */
    val GentleSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = Spring.StiffnessLow
    )

    /** Spring spec tuned for container/layout size reflows (`animateContentSize`). */
    val ReflowSpring: SpringSpec<IntSize> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Spring spec for [Dp]-based positional avoidance and offsets. */
    val ElasticDpSpring: SpringSpec<Dp> = spring(
        dampingRatio = 0.58f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Spring spec for [IntOffset]-based item placement animations. */
    val PlacementSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.76f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** SPlayer-Next inspired standard non-linear curve: quick launch, silky settle. */
    val EmphasizedEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    /** Deceleration curve for entering screens and expanding sheets. */
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** Acceleration curve for exiting screens and dismissing sheets. */
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
}

/**
 * Dynamic motion configuration derived from [AnimationSpeedPreset].
 * Provided app-wide via [LocalMotionConfig] inside `OrioleTheme`.
 */
@Immutable
data class MotionConfig(
    val preset: AnimationSpeedPreset = AnimationSpeedPreset.NORMAL
) {
    val isEnabled: Boolean
        get() = preset != AnimationSpeedPreset.OFF

    val snappySpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.72f,
        baseStiffness = Spring.StiffnessMedium
    )

    val elasticSpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.54f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    val gentleSpring: FiniteAnimationSpec<Float> = scaledSpring(
        baseDamping = 0.84f,
        baseStiffness = Spring.StiffnessLow
    )

    val reflowSpring: FiniteAnimationSpec<IntSize> = scaledSpring(
        baseDamping = 0.80f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    val elasticDpSpring: FiniteAnimationSpec<Dp> = scaledSpring(
        baseDamping = 0.58f,
        baseStiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = 0.25.dp
    )

    val placementSpring: FiniteAnimationSpec<IntOffset> = scaledSpring(
        baseDamping = 0.76f,
        baseStiffness = Spring.StiffnessMediumLow
    )

    fun tweenDuration(baseMs: Int): Int {
        if (!isEnabled) return 0
        return (baseMs * preset.durationScale).roundToInt().coerceAtLeast(16)
    }

    fun <T> tweenSpec(
        baseMs: Int,
        easing: Easing = MotionSpecs.EmphasizedEasing
    ): FiniteAnimationSpec<T> {
        if (!isEnabled) return snap()
        return tween(durationMillis = tweenDuration(baseMs), easing = easing)
    }

    private fun <T> scaledSpring(
        baseDamping: Float,
        baseStiffness: Float,
        visibilityThreshold: T? = null
    ): FiniteAnimationSpec<T> {
        if (!isEnabled) return snap()
        val damping = (baseDamping + preset.dampingOffset).coerceIn(0.35f, 1.0f)
        val stiffness = (baseStiffness * preset.stiffnessMultiplier).coerceAtLeast(50f)
        return spring(
            dampingRatio = damping,
            stiffness = stiffness,
            visibilityThreshold = visibilityThreshold
        )
    }
}

/** Current [MotionConfig] controlled by Settings -> Animation speed. */
val LocalMotionConfig = staticCompositionLocalOf { MotionConfig(AnimationSpeedPreset.NORMAL) }
