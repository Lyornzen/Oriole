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
 * Non-linear directional horizontal screen enter transition for drill-downs, tab switches,
 * and cover swipe-left entry into Lyrics.
 */
fun nonLinearScreenEnter(
    forward: Boolean = true,
    motion: MotionConfig = MotionConfig()
): EnterTransition {
    if (!motion.isEnabled) return EnterTransition.None
    val dir = if (forward) 1 else -1
    return fadeIn(
        animationSpec = tween(motion.tweenDuration(280), easing = MotionSpecs.EmphasizedDecelerate)
    ) + slideInHorizontally(
        animationSpec = tween(motion.tweenDuration(360), easing = MotionSpecs.EmphasizedEasing),
        initialOffsetX = { fullWidth -> (fullWidth * 0.16f * dir).toInt() }
    ) + scaleIn(
        animationSpec = tween(motion.tweenDuration(360), easing = MotionSpecs.EmphasizedDecelerate),
        initialScale = 0.97f
    )
}

/**
 * Non-linear directional horizontal screen exit transition pairing with [nonLinearScreenEnter].
 */
fun nonLinearScreenExit(
    forward: Boolean = true,
    motion: MotionConfig = MotionConfig()
): ExitTransition {
    if (!motion.isEnabled) return ExitTransition.None
    val dir = if (forward) -1 else 1
    return fadeOut(
        animationSpec = tween(motion.tweenDuration(210), easing = MotionSpecs.EmphasizedAccelerate)
    ) + slideOutHorizontally(
        animationSpec = tween(motion.tweenDuration(300), easing = MotionSpecs.EmphasizedEasing),
        targetOffsetX = { fullWidth -> (fullWidth * 0.12f * dir).toInt() }
    ) + scaleOut(
        animationSpec = tween(motion.tweenDuration(300), easing = MotionSpecs.EmphasizedAccelerate),
        targetScale = 0.98f
    )
}

/**
 * Non-linear vertical screen enter transition for Now Playing -> Lyrics swipe-up gestures.
 */
fun nonLinearVerticalEnter(
    forward: Boolean = true,
    motion: MotionConfig = MotionConfig()
): EnterTransition {
    if (!motion.isEnabled) return EnterTransition.None
    val dir = if (forward) 1 else -1
    return fadeIn(
        animationSpec = tween(motion.tweenDuration(280), easing = MotionSpecs.EmphasizedDecelerate)
    ) + slideInVertically(
        animationSpec = tween(motion.tweenDuration(380), easing = MotionSpecs.EmphasizedEasing),
        initialOffsetY = { fullHeight -> (fullHeight * 0.18f * dir).toInt() }
    ) + scaleIn(
        animationSpec = tween(motion.tweenDuration(380), easing = MotionSpecs.EmphasizedDecelerate),
        initialScale = 0.97f
    )
}

/**
 * Non-linear vertical screen exit transition pairing with [nonLinearVerticalEnter].
 */
fun nonLinearVerticalExit(
    forward: Boolean = true,
    motion: MotionConfig = MotionConfig()
): ExitTransition {
    if (!motion.isEnabled) return ExitTransition.None
    val dir = if (forward) -1 else 1
    return fadeOut(
        animationSpec = tween(motion.tweenDuration(210), easing = MotionSpecs.EmphasizedAccelerate)
    ) + slideOutVertically(
        animationSpec = tween(motion.tweenDuration(300), easing = MotionSpecs.EmphasizedEasing),
        targetOffsetY = { fullHeight -> (fullHeight * 0.12f * dir).toInt() }
    ) + scaleOut(
        animationSpec = tween(motion.tweenDuration(300), easing = MotionSpecs.EmphasizedAccelerate),
        targetScale = 0.98f
    )
}

/**
 * Elastic bottom-up enter transition for Now Playing and Queue modal sheets.
 */
fun elasticSheetEnter(motion: MotionConfig = MotionConfig()): EnterTransition {
    if (!motion.isEnabled) return EnterTransition.None
    return slideInVertically(
        animationSpec = tween(motion.tweenDuration(420), easing = MotionSpecs.EmphasizedDecelerate),
        initialOffsetY = { fullHeight -> fullHeight }
    ) + fadeIn(
        animationSpec = tween(motion.tweenDuration(240), easing = MotionSpecs.EmphasizedDecelerate)
    )
}

/**
 * Crisp downward exit transition for Now Playing and Queue modal sheets.
 */
fun elasticSheetExit(motion: MotionConfig = MotionConfig()): ExitTransition {
    if (!motion.isEnabled) return ExitTransition.None
    return slideOutVertically(
        animationSpec = tween(motion.tweenDuration(320), easing = MotionSpecs.EmphasizedAccelerate),
        targetOffsetY = { fullHeight -> fullHeight }
    ) + fadeOut(
        animationSpec = tween(motion.tweenDuration(200), easing = MotionSpecs.EmphasizedAccelerate)
    )
}

/**
 * Smooth non-linear [ContentTransform] for source filtering, cloud refresh, 7D/30D switches,
 * and inline lyric translation toggling.
 */
fun reflowContentTransform(motion: MotionConfig = MotionConfig()): ContentTransform {
    if (!motion.isEnabled) {
        return ContentTransform(
            targetContentEnter = EnterTransition.None,
            initialContentExit = ExitTransition.None,
            sizeTransform = null
        )
    }
    return ContentTransform(
        targetContentEnter = fadeIn(
            animationSpec = tween(motion.tweenDuration(260), easing = MotionSpecs.EmphasizedDecelerate)
        ) + scaleIn(
            animationSpec = tween(motion.tweenDuration(280), easing = MotionSpecs.EmphasizedEasing),
            initialScale = 0.96f
        ),
        initialContentExit = fadeOut(
            animationSpec = tween(motion.tweenDuration(180), easing = MotionSpecs.EmphasizedAccelerate)
        ) + scaleOut(
            animationSpec = tween(motion.tweenDuration(200), easing = MotionSpecs.EmphasizedAccelerate),
            targetScale = 0.96f
        ),
        sizeTransform = SizeTransform(clip = false) { _, _ -> motion.reflowSpring }
    )
}

/**
 * Animates layout size changes with [MotionSpecs.ReflowSpring] when content expands or filters.
 */
fun Modifier.springReflow(
    spec: FiniteAnimationSpec<IntSize> = MotionSpecs.ReflowSpring
): Modifier = animateContentSize(animationSpec = spec)

/**
 * Animates layout size changes scaled by [MotionConfig], or disables animation when preset is OFF.
 */
fun Modifier.springReflow(motion: MotionConfig): Modifier =
    if (!motion.isEnabled) this else animateContentSize(animationSpec = motion.reflowSpring)
