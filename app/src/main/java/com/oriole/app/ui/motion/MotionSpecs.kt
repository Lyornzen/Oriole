package com.oriole.app.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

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
