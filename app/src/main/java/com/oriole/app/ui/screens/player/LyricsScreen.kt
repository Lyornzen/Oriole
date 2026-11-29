package com.oriole.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LyricLine
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * SPlayer-Next / AMLL-inspired lyrics screen tuned for 120 Hz:
 * - Viewport tracks only `distinctUntilChanged` active line index (~every 6 s), never 4 Hz ticks.
 * - Only the active line collects `playbackPositionSec` for word-by-word fill.
 * - Lightweight top/bottom gradient fade overlays replace full-screen offscreen DstIn compositing.
 * - Discrete static blur tiers (`0.dp` / `1.dp` / `1.8.dp`) avoid per-frame RenderEffect rebuilds.
 */
@Composable
fun LyricsScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val song = uiState.currentSong
    val coverColors = coverPaletteFor(song.coverIndex)
    val baseBackground = if (palette.isDark) palette.canvas else palette.surface
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val washHighlight by animateColorAsState(
        targetValue = coverColors.highlight,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "lyWashHighlight"
    )

    val topFadeTint = if (uiState.settings.dynamicCoverWash) {
        lerp(baseBackground, washHighlight, if (palette.isDark) 0.16f else 0.28f)
    } else {
        baseBackground
    }

    val lines = MockCloudRepository.lyrics
    var lyricScale by remember { mutableFloatStateOf(1.0f) }

    // Swipe right anywhere on the lyrics view to return cleanly to Now Playing
    val swipeRightX = remember { Animatable(0f) }
    val returnThresholdPx = with(density) { 84.dp.toPx() }
    val maxReturnDragPx = with(density) { 220.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (swipeRightX.value > returnThresholdPx) {
                            stateHolder.navigateBack()
                            scope.launch { swipeRightX.snapTo(0f) }
                        } else {
                            scope.launch { swipeRightX.animateTo(0f, motion.elasticSpring) }
                        }
                    },
                    onDragCancel = {
                        scope.launch { swipeRightX.animateTo(0f, motion.elasticSpring) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        val candidate = (swipeRightX.value + dragAmount).coerceIn(0f, maxReturnDragPx)
                        if (swipeRightX.value > 0f || dragAmount > 0f) {
                            change.consume()
                            scope.launch { swipeRightX.snapTo(candidate) }
                        }
                    }
                )
            }
    ) {
        if (uiState.settings.dynamicCoverWash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val topAlpha = if (palette.isDark) 0.22f else 0.40f
                        val midAlpha = if (palette.isDark) 0.08f else 0.13f
                        val brush = Brush.verticalGradient(
                            0.0f to washHighlight.copy(alpha = topAlpha),
                            0.30f to washHighlight.copy(alpha = midAlpha),
                            0.62f to baseBackground,
                            1.0f to baseBackground
                        )
                        onDrawBehind { drawRect(brush = brush) }
                    }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val dx = swipeRightX.value
                    translationX = dx * 0.65f
                    val dragFrac = (dx / (returnThresholdPx * 2.4f)).coerceIn(0f, 1f)
                    alpha = 1f - dragFrac * 0.18f
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Compact cover header (never recomposes on 4 Hz playback ticks)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProceduralCoverArt(
                    coverIndex = song.coverIndex,
                    shape = CrShapes.sm,
                    modifier = Modifier
                        .size(44.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.sm)
                        .elasticClickable(pressScale = 0.92f, role = Role.Button) {
                            stateHolder.navigateTo(AppDestination.NOW_PLAYING)
                        }
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = song.artist,
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(text = "·", fontSize = 12.sp, color = palette.inkSubtle)
                        SourceBadge(source = song.source)
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(pressScale = 0.88f, role = Role.Button) {
                            stateHolder.toggleLikeCurrent()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (uiState.isCurrentLiked) "Unlike" else "Like",
                        tint = if (uiState.isCurrentLiked) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(22.dp)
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
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Queue options",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // AMLL-inspired lyric viewport: recomposes only when active line index changes
            LyricsViewport(
                lines = lines,
                wordByWordEnabled = uiState.settings.wordByWordLyrics,
                depthBlurEnabled = uiState.settings.lyricDepthBlur,
                showTranslation = uiState.settings.inlineTranslation,
                lyricScale = lyricScale,
                topFadeColor = topFadeTint,
                bottomFadeColor = baseBackground,
                stateHolder = stateHolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            // Footer: isolated live seekbar + 译 / transport / Aa controls
            LyricsFooterSection(
                song = song,
                isPlaying = uiState.isPlaying,
                inlineTranslation = uiState.settings.inlineTranslation,
                lyricScale = lyricScale,
                onCycleLyricScale = {
                    lyricScale = when {
                        lyricScale < 0.95f -> 1.0f
                        lyricScale < 1.05f -> 1.12f
                        else -> 0.90f
                    }
                },
                stateHolder = stateHolder
            )
        }
    }
}

@Composable
private fun LyricsViewport(
    lines: List<LyricLine>,
    wordByWordEnabled: Boolean,
    depthBlurEnabled: Boolean,
    showTranslation: Boolean,
    lyricScale: Float,
    topFadeColor: Color,
    bottomFadeColor: Color,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val motion = LocalMotionConfig.current
    val activeIdxFlow = remember(stateHolder) {
        stateHolder.playbackPositionSec
            .map { stateHolder.activeLyricIndex(it) }
            .distinctUntilChanged()
    }
    val activeIdx by activeIdxFlow.collectAsState(
        initial = stateHolder.activeLyricIndex(stateHolder.playbackPositionSec.value)
    )
    var tappedLineIndex by remember { mutableStateOf<Int?>(null) }

    BoxWithConstraints(modifier = modifier) {
        val viewportHeight = maxHeight
        val upperThirdPadding = (viewportHeight * 0.20f).coerceAtLeast(36.dp)
        val bottomPadding = (viewportHeight * 0.62f).coerceAtLeast(200.dp)
        val listState = rememberLazyListState()

        LaunchedEffect(activeIdx, showTranslation, lyricScale) {
            val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
            if (visibleItem != null) {
                val deltaPx = visibleItem.offset.toFloat()
                if (abs(deltaPx) > 1f) {
                    if (motion.isEnabled) {
                        listState.animateScrollBy(
                            value = deltaPx,
                            animationSpec = motion.gentleSpring
                        )
                    } else {
                        listState.scrollToItem(index = activeIdx, scrollOffset = 0)
                    }
                }
            } else {
                if (motion.isEnabled) {
                    listState.animateScrollToItem(index = activeIdx, scrollOffset = 0)
                } else {
                    listState.scrollToItem(index = activeIdx, scrollOffset = 0)
                }
            }
        }

        LaunchedEffect(tappedLineIndex) {
            if (tappedLineIndex != null) {
                kotlinx.coroutines.delay(340)
                tappedLineIndex = null
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 28.dp,
                end = 28.dp,
                top = upperThirdPadding,
                bottom = bottomPadding
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(
                items = lines,
                key = { _, line -> line.index },
                contentType = { _, _ -> "lyric_line" }
            ) { index, line ->
                val isActive = index == activeIdx

                LyricLineItem(
                    line = line,
                    lines = lines,
                    index = index,
                    activeIndex = activeIdx,
                    focusAvoidanceIndex = tappedLineIndex ?: activeIdx,
                    isActive = isActive,
                    playbackPositionFlow = stateHolder.playbackPositionSec,
                    wordByWordEnabled = wordByWordEnabled,
                    depthBlurEnabled = depthBlurEnabled,
                    showTranslation = showTranslation,
                    fontScale = lyricScale,
                    onTapLine = {
                        tappedLineIndex = index
                        stateHolder.seekToLyricLine(index)
                    }
                )
            }
        }

        // Lightweight top gradient fade overlay (no full-screen offscreen FBO pass)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(34.dp)
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        0.0f to topFadeColor,
                        1.0f to Color.Transparent
                    )
                    onDrawBehind { drawRect(brush = brush) }
                }
        )

        // Lightweight bottom gradient fade overlay
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(64.dp)
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to bottomFadeColor
                    )
                    onDrawBehind { drawRect(brush = brush) }
                }
        )
    }
}

@Composable
private fun LyricsFooterSection(
    song: Song,
    isPlaying: Boolean,
    inlineTranslation: Boolean,
    lyricScale: Float,
    onCycleLyricScale: () -> Unit,
    stateHolder: PlayerStateHolder
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 26.dp, vertical = 4.dp)
    ) {
        LyricsLiveSeekBar(song = song, stateHolder = stateHolder)

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val transBg by animateColorAsState(
                targetValue = if (inlineTranslation) palette.inkPrimary else palette.surface,
                animationSpec = motion.tweenSpec(180),
                label = "transBtnBg"
            )
            val transFg by animateColorAsState(
                targetValue = if (inlineTranslation) palette.surface else palette.inkMuted,
                animationSpec = motion.tweenSpec(180),
                label = "transBtnFg"
            )

            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 30.dp)
                    .clip(CrShapes.xs)
                    .background(transBg)
                    .border(
                        width = 1.dp,
                        color = if (inlineTranslation) palette.inkPrimary else palette.inkBorder,
                        shape = CrShapes.xs
                    )
                    .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                        stateHolder.toggleInlineTranslation()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "译",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = transFg
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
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
                    modifier = Modifier.size(26.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .crShadow(CrElevationLevel.E2, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.inkPrimary)
                    .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                        stateHolder.togglePlayPause()
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        if (!motion.isEnabled) {
                            fadeIn(motion.tweenSpec(0)).togetherWith(fadeOut(motion.tweenSpec(0)))
                        } else {
                            (fadeIn(motion.tweenSpec(180)) + scaleIn(motion.elasticSpring, initialScale = 0.75f))
                                .togetherWith(
                                    fadeOut(motion.tweenSpec(130)) + scaleOut(motion.tweenSpec(130), targetScale = 0.75f)
                                )
                        }
                    },
                    label = "lyPlayPauseIcon"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = palette.surface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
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
                    modifier = Modifier.size(26.dp)
                )
            }

            val sizeToggled = lyricScale > 1.01f
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 30.dp)
                    .clip(CrShapes.xs)
                    .background(if (sizeToggled) palette.inkPrimary else palette.surface)
                    .border(
                        width = 1.dp,
                        color = if (sizeToggled) palette.inkPrimary else palette.inkBorder,
                        shape = CrShapes.xs
                    )
                    .elasticClickable(pressScale = 0.90f, role = Role.Button, onClick = onCycleLyricScale),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aa",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (sizeToggled) palette.surface else palette.inkMuted
                )
            }
        }
    }
}

@Composable
private fun LyricsLiveSeekBar(
    song: Song,
    stateHolder: PlayerStateHolder
) {
    val palette = CrTheme.palette
    val positionSec by stateHolder.playbackPositionSec.collectAsState()
    var dragFraction by remember(song.id) { mutableStateOf<Float?>(null) }

    val activeFraction = dragFraction ?: stateHolder.progressFractionFor(positionSec, song)
    val displayPosSec = activeFraction * song.durationSec.toFloat()

    Column(modifier = Modifier.fillMaxWidth()) {
        ElasticSeekBar(
            fraction = activeFraction,
            isDragging = dragFraction != null,
            trackColor = palette.inkBorder,
            fillColor = palette.inkPrimary,
            thumbRingColor = palette.surface,
            trackHeight = 3.dp,
            showThumb = dragFraction != null,
            onDragStartOrMove = { newFraction ->
                dragFraction = newFraction
                stateHolder.seekToFraction(newFraction)
            },
            onDragEnd = { dragFraction = null }
        )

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
                text = MockCloudRepository.formatDuration(song.durationSec),
                fontSize = 11.sp,
                color = palette.inkSubtle,
                style = CrTextStyles.Caption.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun LyricLineItem(
    line: LyricLine,
    lines: List<LyricLine>,
    index: Int,
    activeIndex: Int,
    focusAvoidanceIndex: Int,
    isActive: Boolean,
    playbackPositionFlow: StateFlow<Float>,
    wordByWordEnabled: Boolean,
    depthBlurEnabled: Boolean,
    showTranslation: Boolean,
    fontScale: Float,
    onTapLine: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val distance = abs(index - activeIndex)

    val targetOpacity = if (distance == 0) 1f else (1f - distance * 0.20f).coerceAtLeast(0.30f)
    val animatedOpacity by animateFloatAsState(
        targetValue = targetOpacity,
        animationSpec = motion.gentleSpring,
        label = "lyOpacity"
    )

    val targetScale = if (distance == 0) 1f else (0.965f - (distance - 1).coerceAtLeast(0) * 0.015f).coerceAtLeast(0.91f)
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = motion.gentleSpring,
        label = "lyScale"
    )

    // Discrete static blur tiers avoid rebuilding RenderEffect shaders every frame during spring motion
    val blurRadius = if (!depthBlurEnabled || distance == 0) {
        0.dp
    } else if (distance == 1) {
        1.dp
    } else {
        1.8.dp
    }

    val lyricStyle = remember(fontScale) {
        CrTextStyles.Lyric.copy(
            fontSize = (24f * fontScale).sp,
            lineHeight = (31f * fontScale).sp
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .activeAvoidance(
                index = index,
                activeIndex = focusAvoidanceIndex,
                axis = AvoidanceAxis.Vertical,
                maxShiftDp = 6.dp,
                falloff = 0.55f
            )
            .graphicsLayer {
                alpha = animatedOpacity
                scaleX = animatedScale
                scaleY = animatedScale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
            .clip(CrShapes.sm)
            .elasticClickable(pressScale = 0.97f, role = Role.Button, onClick = onTapLine)
            .padding(vertical = 11.dp)
    ) {
        if (isActive && wordByWordEnabled) {
            ActiveWordByWordLine(
                line = line,
                lines = lines,
                playbackPositionFlow = playbackPositionFlow,
                lyricStyle = lyricStyle
            )
        } else {
            Text(
                text = line.original,
                style = lyricStyle,
                color = if (isActive) palette.inkPrimary else palette.inkPlaceholder
            )
        }

        AnimatedVisibility(
            visible = showTranslation && line.translation.isNotBlank(),
            enter = if (!motion.isEnabled) {
                fadeIn(motion.tweenSpec(0))
            } else {
                fadeIn(motion.tweenSpec(240, MotionSpecs.EmphasizedDecelerate)) +
                    expandVertically(motion.reflowSpring)
            },
            exit = if (!motion.isEnabled) {
                fadeOut(motion.tweenSpec(0))
            } else {
                fadeOut(motion.tweenSpec(180, MotionSpecs.EmphasizedAccelerate)) +
                    shrinkVertically(motion.reflowSpring)
            }
        ) {
            Text(
                text = line.translation,
                style = TextStyle(
                    fontSize = (13.5f * fontScale).sp,
                    lineHeight = (19f * fontScale).sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                ),
                color = if (isActive) palette.inkMuted else palette.inkSubtle,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}

/**
 * Isolated leaf composable collecting 4 Hz playback ticks ONLY for the single active lyric line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveWordByWordLine(
    line: LyricLine,
    lines: List<LyricLine>,
    playbackPositionFlow: StateFlow<Float>,
    lyricStyle: TextStyle
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val positionSec by playbackPositionFlow.collectAsState()
    val lineProgress = MockCloudRepository.lyricLineProgress(positionSec, line, lines)
    val words = remember(line.original) { line.original.split(" ") }
    val count = words.size.coerceAtLeast(1)

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        words.forEachIndexed { wordIdx, word ->
            val fill = (lineProgress * count - wordIdx).coerceIn(0f, 1f)
            val wordStyle = when {
                fill <= 0.005f -> lyricStyle.copy(color = palette.inkPlaceholder)
                fill >= 0.995f -> lyricStyle.copy(color = palette.inkPrimary)
                else -> {
                    val softStart = (fill - 0.06f).coerceIn(0f, 1f)
                    val softEnd = (fill + 0.06f).coerceIn(softStart, 1f)
                    lyricStyle.copy(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to palette.inkPrimary,
                                softStart to palette.inkPrimary,
                                softEnd to palette.inkPlaceholder,
                                1f to palette.inkPlaceholder
                            )
                        )
                    )
                }
            }
            val wordLiftY = if (motion.isEnabled && fill in 0.01f..0.99f) (-1.2f * fill) else 0f
            Text(
                text = word,
                style = wordStyle,
                modifier = Modifier.graphicsLayer {
                    translationY = wordLiftY.dp.toPx()
                }
            )
        }
    }
}
