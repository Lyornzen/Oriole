package com.oriole.app.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize

/**
 * Non-linear directional screen enter transition for drill-downs and tab switches.
 */
fun nonLinearScreenEnter(forward: Boolean = true): EnterTransition {
    val dir = if (forward) 1 else -1
    return fadeIn(
        animationSpec = tween(durationMillis = 280, easing = MotionSpecs.EmphasizedDecelerate)
    ) + slideInHorizontally(
        animationSpec = tween(durationMillis = 360, easing = MotionSpecs.EmphasizedEasing),
        initialOffsetX = { fullWidth -> (fullWidth * 0.14f * dir).toInt() }
    ) + scaleIn(
        animationSpec = tween(durationMillis = 360, easing = MotionSpecs.EmphasizedDecelerate),
        initialScale = 0.97f
    )
}

/**
 * Non-linear directional screen exit transition pairing with [nonLinearScreenEnter].
 */
fun nonLinearScreenExit(forward: Boolean = true): ExitTransition {
    val dir = if (forward) -1 else 1
    return fadeOut(
        animationSpec = tween(durationMillis = 210, easing = MotionSpecs.EmphasizedAccelerate)
    ) + slideOutHorizontally(
        animationSpec = tween(durationMillis = 300, easing = MotionSpecs.EmphasizedEasing),
        targetOffsetX = { fullWidth -> (fullWidth * 0.10f * dir).toInt() }
    ) + scaleOut(
        animationSpec = tween(durationMillis = 300, easing = MotionSpecs.EmphasizedAccelerate),
        targetScale = 0.98f
    )
}

/**
 * Elastic bottom-up enter transition for Now Playing and Queue modal sheets.
 */
fun elasticSheetEnter(): EnterTransition =
    slideInVertically(
        animationSpec = tween(durationMillis = 420, easing = MotionSpecs.EmphasizedDecelerate),
        initialOffsetY = { fullHeight -> fullHeight }
    ) + fadeIn(
        animationSpec = tween(durationMillis = 240, easing = MotionSpecs.EmphasizedDecelerate)
    )

/**
 * Crisp downward exit transition for Now Playing and Queue modal sheets.
 */
fun elasticSheetExit(): ExitTransition =
    slideOutVertically(
        animationSpec = tween(durationMillis = 320, easing = MotionSpecs.EmphasizedAccelerate),
        targetOffsetY = { fullHeight -> fullHeight }
    ) + fadeOut(
        animationSpec = tween(durationMillis = 200, easing = MotionSpecs.EmphasizedAccelerate)
    )

/**
 * Smooth non-linear [ContentTransform] for source filtering, cloud refresh, 7D/30D switches,
 * and inline lyric translation toggling.
 */
fun reflowContentTransform(): ContentTransform =
    ContentTransform(
        targetContentEnter = fadeIn(
            animationSpec = tween(durationMillis = 260, easing = MotionSpecs.EmphasizedDecelerate)
        ) + scaleIn(
            animationSpec = tween(durationMillis = 280, easing = MotionSpecs.EmphasizedEasing),
            initialScale = 0.96f
        ),
        initialContentExit = fadeOut(
            animationSpec = tween(durationMillis = 180, easing = MotionSpecs.EmphasizedAccelerate)
        ) + scaleOut(
            animationSpec = tween(durationMillis = 200, easing = MotionSpecs.EmphasizedAccelerate),
            targetScale = 0.96f
        ),
        sizeTransform = SizeTransform(clip = false) { _, _ -> MotionSpecs.ReflowSpring }
    )

/**
 * Animates layout size changes with [MotionSpecs.ReflowSpring] when content expands or filters.
 */
fun Modifier.springReflow(
    spec: FiniteAnimationSpec<IntSize> = MotionSpecs.ReflowSpring
): Modifier = animateContentSize(animationSpec = spec)
