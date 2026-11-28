package com.oriole.app.ui.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

/**
 * Click modifier that compresses smoothly on press and rebounds with [MotionSpecs.ElasticSpring].
 */
fun Modifier.elasticClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.94f,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressScale else 1f,
        animationSpec = MotionSpecs.ElasticSpring,
        label = "elasticClickableScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/**
 * Click modifier overload that exposes an external [interactionSource] so callers can also
 * observe press state (for example to drive active avoidance on sibling items).
 */
fun Modifier.elasticClickable(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressScale: Float = 0.94f,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressScale else 1f,
        animationSpec = MotionSpecs.ElasticSpring,
        label = "elasticClickableSharedScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/**
 * Animates scale elastically between [activeScale] and [inactiveScale] based on [active] state
 * (e.g., cover art scaling down to 0.93 when paused, or play button pop).
 */
fun Modifier.elasticScale(
    active: Boolean,
    activeScale: Float = 1f,
    inactiveScale: Float = 0.93f,
    spec: AnimationSpec<Float> = MotionSpecs.ElasticSpring
): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (active) activeScale else inactiveScale,
        animationSpec = spec,
        label = "elasticStateScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
