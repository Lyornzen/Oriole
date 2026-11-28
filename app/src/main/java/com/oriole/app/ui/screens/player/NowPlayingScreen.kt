package com.oriole.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SourceType
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticScale
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow
import kotlin.math.max

/**
 * Full-screen Now Playing experience adapted from SPlayer-Next onto Oriole's
 * restrained minimalist white canvas with cover-sampled top radial wash and elastic physics.
 */
@Composable
fun NowPlayingScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val song = uiState.currentSong
    val coverColors = coverPaletteFor(song.coverIndex)

    val washSecondary by animateColorAsState(
        targetValue = coverColors.secondary,
        animationSpec = tween(durationMillis = 480, easing = MotionSpecs.EmphasizedEasing),
        label = "npWashSecondary"
    )
    val washHighlight by animateColorAsState(
        targetValue = coverColors.highlight,
        animationSpec = tween(durationMillis = 480, easing = MotionSpecs.EmphasizedEasing),
        label = "npWashHighlight"
    )
    val baseBackground = if (palette.isDark) palette.canvas else palette.surface

    var dragFraction by remember(song.id) { mutableStateOf<Float?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val activeFraction = dragFraction ?: uiState.progressFraction
    val displayPosSec = activeFraction * song.durationSec.toFloat()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
    ) {
        if (uiState.settings.dynamicCoverWash) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = max(size.width, size.height) * 0.78f
                val topAlpha = if (palette.isDark) 0.24f else 0.26f
                val midAlpha = if (palette.isDark) 0.12f else 0.16f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to washSecondary.copy(alpha = topAlpha),
                            0.42f to washHighlight.copy(alpha = midAlpha),
                            1.0f to baseBackground
                        ),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = radius
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(role = Role.Button) { stateHolder.navigateBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Collapse player",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "PLAYING FROM PLAYLIST",
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = uiState.selectedPlaylistTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(role = Role.Button) { showOverflowMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = palette.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text("View lyrics", color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.navigateTo(AppDestination.LYRICS)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Up next queue", color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.openQueueSheet()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Switch audio source", color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.navigateTo(AppDestination.SEARCH)
                            }
                        )
                    }
                }
            }

            // Cover art (shrinks softly to ~0.93 when paused with ElasticSpring)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 32.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val coverShape = CrShapes.lg
                val shadowColor = coverColors.primary.copy(alpha = if (uiState.isPlaying) 0.42f else 0.24f)
                ProceduralCoverArt(
                    coverIndex = song.coverIndex,
                    shape = coverShape,
                    modifier = Modifier
                        .widthIn(max = 312.dp)
                        .aspectRatio(1f)
                        .elasticScale(
                            active = uiState.isPlaying,
                            activeScale = 1f,
                            inactiveScale = 0.93f,
                            spec = MotionSpecs.ElasticSpring
                        )
                        .shadow(
                            elevation = if (uiState.isPlaying) 22.dp else 10.dp,
                            shape = coverShape,
                            clip = false,
                            ambientColor = shadowColor,
                            spotColor = shadowColor
                        )
                        .elasticClickable(pressScale = 0.96f) {
                            stateHolder.togglePlayPause()
                        }
                )
            }

            // Song title, artist, and elastic like heart button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 32.dp, end = 22.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = song.id,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically { it / 4 })
                                .togetherWith(fadeOut(tween(160)) + slideOutVertically { -it / 4 })
                        },
                        label = "npSongTitle"
                    ) {
                        Column {
                            Text(
                                text = song.title,
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.015).em,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${song.artist} — ${song.album}",
                                fontSize = 14.sp,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                val likePopScale by animateFloatAsState(
                    targetValue = if (uiState.isCurrentLiked) 1.08f else 1f,
                    animationSpec = MotionSpecs.ElasticSpring,
                    label = "likeHeartPop"
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(pressScale = 0.86f, role = Role.Button) {
                            stateHolder.toggleLikeCurrent()
                        }
                        .graphicsLayer {
                            scaleX = likePopScale
                            scaleY = likePopScale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (uiState.isCurrentLiked) "Unlike song" else "Like song",
                        tint = if (uiState.isCurrentLiked) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Source switcher pill + quality spec
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.xs)
                        .clip(CrShapes.xs)
                        .background(palette.surface.copy(alpha = 0.90f))
                        .elasticClickable(pressScale = 0.95f, role = Role.Button) {
                            stateHolder.navigateTo(AppDestination.SEARCH)
                        }
                        .padding(start = 8.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SourceBadge(source = song.source)
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Switch source",
                        tint = palette.inkMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }

                QualityTag(quality = song.quality)

                Text(
                    text = song.quality.specText,
                    fontSize = 11.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Interactive seekbar with elastic thumb scaling on drag
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 10.dp)
            ) {
                ElasticSeekBar(
                    fraction = activeFraction,
                    isDragging = dragFraction != null,
                    trackColor = palette.inkBorder,
                    fillColor = palette.inkPrimary,
                    thumbRingColor = palette.surface,
                    onDragStartOrMove = { newFraction ->
                        dragFraction = newFraction
                        stateHolder.seekToFraction(newFraction)
                    },
                    onDragEnd = { dragFraction = null }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = MockCloudRepository.formatDuration(displayPosSec.toInt()),
                        fontSize = 11.sp,
                        color = palette.inkSubtle,
                        style = CrTextStyles.Caption.copy(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = MockCloudRepository.formatRemaining(song.durationSec, displayPosSec),
                        fontSize = 11.sp,
                        color = palette.inkSubtle,
                        style = CrTextStyles.Caption.copy(fontFeatureSettings = "tnum")
                    )
                }
            }

            // Transport controls with 64.dp rounded-square Play/Pause button (lg radius)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(role = Role.Button) { stateHolder.toggleShuffle() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (uiState.shuffleEnabled) palette.accent else palette.inkMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                            stateHolder.previousTrack()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .crShadow(CrElevationLevel.E3, CrShapes.lg)
                        .clip(CrShapes.lg)
                        .background(palette.inkPrimary)
                        .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                            stateHolder.togglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = uiState.isPlaying,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(MotionSpecs.ElasticSpring, initialScale = 0.72f))
                                .togetherWith(
                                    fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.72f)
                                )
                        },
                        label = "npPlayPauseIcon"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = palette.surface,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                            stateHolder.nextTrack()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(role = Role.Button) { stateHolder.toggleRepeat() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = if (uiState.repeatEnabled) palette.accent else palette.inkMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Tappable single-line lyric preview
            val activeLine = uiState.activeLyricLine
            val previewText = if (uiState.settings.inlineTranslation && activeLine.translation.isNotBlank()) {
                "${activeLine.original}  ·  ${activeLine.translation}"
            } else {
                activeLine.original
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 10.dp)
                    .clip(CrShapes.xs)
                    .elasticClickable(pressScale = 0.97f, role = Role.Button) {
                        stateHolder.navigateTo(AppDestination.LYRICS)
                    }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = previewText,
                    transitionSpec = {
                        (fadeIn(tween(260, easing = MotionSpecs.EmphasizedDecelerate)) +
                            slideInVertically(tween(260)) { it / 3 })
                            .togetherWith(
                                fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 3 }
                            )
                    },
                    label = "npLyricPreview"
                ) { text ->
                    Text(
                        text = text,
                        fontSize = 13.sp,
                        color = palette.inkMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.25f, fill = false))

            // Bottom bar: Lyrics trigger, Output device pill, Queue sheet trigger
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(role = Role.Button) {
                            stateHolder.navigateTo(AppDestination.LYRICS)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    LyricBubbleIcon(
                        color = palette.inkMuted,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .crShadow(CrElevationLevel.E1, CrShapes.sm)
                        .clip(CrShapes.sm)
                        .background(palette.surface.copy(alpha = 0.85f))
                        .elasticClickable(pressScale = 0.96f) {
                            stateHolder.navigateTo(AppDestination.SETTINGS)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cast,
                        contentDescription = "Audio output device",
                        tint = palette.inkMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "This phone · Pixel 9",
                        fontSize = 12.sp,
                        color = palette.inkMuted,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(role = Role.Button) {
                            stateHolder.openQueueSheet()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "Open queue",
                        tint = palette.inkMuted,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

/**
 * Interactive seekbar with hit target padding and an elastic thumb that scales on drag.
 */
@Composable
internal fun ElasticSeekBar(
    fraction: Float,
    isDragging: Boolean,
    trackColor: Color,
    fillColor: Color,
    thumbRingColor: Color,
    onDragStartOrMove: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 4.dp,
    showThumb: Boolean = true
) {
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.45f else 1f,
        animationSpec = MotionSpecs.ElasticSpring,
        label = "seekThumbScale"
    )
    val clamped = fraction.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onDragStartOrMove(f)
                    onDragEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onDragStartOrMove(f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onDragStartOrMove(f)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd
                )
            }
    ) {
        val barH = trackHeight.toPx()
        val cy = size.height / 2f
        val barTop = cy - barH / 2f
        val radius = CornerRadius(barH / 2f, barH / 2f)

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, barTop),
            size = Size(size.width, barH),
            cornerRadius = radius
        )

        val fillW = size.width * clamped
        if (fillW > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(0f, barTop),
                size = Size(fillW, barH),
                cornerRadius = radius
            )
        }

        if (showThumb) {
            val thumbCenter = Offset(fillW, cy)
            val baseThumbRadius = 6.dp.toPx() * thumbScale
            val ringRadius = baseThumbRadius + 2.5.dp.toPx() * thumbScale
            drawCircle(
                color = Color(0x28000000),
                radius = ringRadius + 1.5.dp.toPx(),
                center = thumbCenter.copy(y = thumbCenter.y + 1.dp.toPx())
            )
            drawCircle(
                color = thumbRingColor,
                radius = ringRadius,
                center = thumbCenter
            )
            drawCircle(
                color = fillColor,
                radius = baseThumbRadius,
                center = thumbCenter
            )
        }
    }
}

/**
 * Procedural geometric album cover art mirroring the 4 `cover(i)` styles in `prototype/index.html`.
 */
@Composable
internal fun ProceduralCoverArt(
    coverIndex: Int,
    modifier: Modifier = Modifier,
    shape: Shape = CrShapes.md,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val palette = coverPaletteFor(coverIndex)
    val variant = if (coverIndex < 0) -1 else coverIndex % 4

    Box(
        modifier = modifier.clip(shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (variant) {
                -1 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF2A2C31), Color(0xFF55585F)),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    )
                }
                0 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(palette.primary, palette.secondary.copy(alpha = 0.65f)),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    )
                    drawCircle(
                        color = palette.secondary,
                        radius = size.minDimension * 0.38f,
                        center = Offset(size.width * 0.74f, size.height * 0.78f)
                    )
                    drawCircle(
                        color = palette.highlight,
                        radius = size.minDimension * 0.15f,
                        center = Offset(size.width * 0.28f, size.height * 0.30f)
                    )
                }
                1 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(palette.secondary, palette.primary),
                            start = Offset(size.width * 0.3f, 0f),
                            end = Offset(size.width * 0.7f, size.height)
                        )
                    )
                    val step = size.width / 5f
                    for (k in -2..6) {
                        val x = k * step
                        drawLine(
                            color = Color.White.copy(alpha = 0.08f),
                            start = Offset(x, 0f),
                            end = Offset(x + size.height * 0.55f, size.height),
                            strokeWidth = step * 0.45f
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.highlight.copy(alpha = 0.72f), Color.Transparent),
                            center = Offset(size.width * 0.70f, size.height * 0.30f),
                            radius = size.minDimension * 0.45f
                        ),
                        center = Offset(size.width * 0.70f, size.height * 0.30f),
                        radius = size.minDimension * 0.45f
                    )
                }
                2 -> {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to palette.primary,
                            0.60f to palette.primary,
                            0.601f to palette.secondary,
                            1.0f to palette.secondary
                        )
                    )
                    drawCircle(
                        color = palette.highlight,
                        radius = size.minDimension * 0.21f,
                        center = Offset(size.width * 0.50f, size.height * 0.60f)
                    )
                }
                else -> {
                    drawRect(color = palette.primary)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.highlight, Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.22f),
                            radius = size.minDimension * 0.58f
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.22f),
                        radius = size.minDimension * 0.58f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.secondary, Color.Transparent),
                            center = Offset(size.width * 0.82f, size.height * 0.80f),
                            radius = size.minDimension * 0.62f
                        ),
                        center = Offset(size.width * 0.82f, size.height * 0.80f),
                        radius = size.minDimension * 0.62f
                    )
                }
            }
        }
        content()
    }
}

/**
 * Quiet source indicator with a 6.dp desaturated square dot and source name.
 */
@Composable
internal fun SourceBadge(
    source: SourceType,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(source.dotColorHex))
        )
        Text(
            text = source.displayName,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkMuted,
            maxLines = 1
        )
    }
}

/**
 * Compact monospace-style audio quality tag (`Hi-Res`, `FLAC`, `SQ`, `HQ`).
 */
@Composable
internal fun QualityTag(
    quality: AudioQuality,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val tagShape = RoundedCornerShape(3.dp)
    val bgColor = if (quality.isHighlighted) palette.inkPrimary else Color.Transparent
    val textColor = if (quality.isHighlighted) palette.surface else palette.inkMuted
    val borderColor = if (quality.isHighlighted) palette.inkPrimary else palette.inkPlaceholder

    Box(
        modifier = modifier
            .clip(tagShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = tagShape)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = quality.label,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1
        )
    }
}

/**
 * Three-bar live equalizer indicator matching `.eq` in `prototype/index.html`.
 */
@Composable
internal fun EqualizerBars(
    isPlaying: Boolean,
    color: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val bar1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(460, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar3"
    )

    val h1 = if (isPlaying) bar1 else 0.40f
    val h2 = if (isPlaying) bar2 else 0.65f
    val h3 = if (isPlaying) bar3 else 0.35f

    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(h1, h2, h3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp * frac)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Crisp speech-bubble lyrics icon matching `P.lyrics` in `prototype/index.html`.
 */
@Composable
internal fun LyricBubbleIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.17f)
            lineTo(w * 0.78f, h * 0.17f)
            quadraticTo(w * 0.84f, h * 0.17f, w * 0.84f, h * 0.24f)
            lineTo(w * 0.84f, h * 0.61f)
            quadraticTo(w * 0.84f, h * 0.68f, w * 0.78f, h * 0.68f)
            lineTo(w * 0.38f, h * 0.68f)
            lineTo(w * 0.17f, h * 0.84f)
            lineTo(w * 0.17f, h * 0.24f)
            quadraticTo(w * 0.17f, h * 0.17f, w * 0.22f, h * 0.17f)
            close()
        }
        drawPath(path = path, color = color, style = stroke)
        drawLine(
            color = color,
            start = Offset(w * 0.33f, h * 0.36f),
            end = Offset(w * 0.67f, h * 0.36f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.33f, h * 0.50f),
            end = Offset(w * 0.54f, h * 0.50f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}
