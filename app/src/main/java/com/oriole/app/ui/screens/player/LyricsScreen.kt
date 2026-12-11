package com.oriole.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.ArtistRef
import com.oriole.app.data.ChineseStrings
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.LyricAlignment
import com.oriole.app.data.LyricBlurLevel
import com.oriole.app.data.LyricLine
import com.oriole.app.data.LyricMotionStyle
import com.oriole.app.data.LyricScrollAnchor
import com.oriole.app.data.LyricTextScale
import com.oriole.app.data.LyricsMotionSettings
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.ArtistPickerSheet
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.CrSegmentedControl
import com.oriole.app.ui.components.CrSwitch
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SyncLikePlatformSheet
import com.oriole.app.ui.components.rememberRemoteCover
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.theme.CoverColorExtractor
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * BetterLyrics-inspired, 120 Hz-tuned lyrics screen supporting:
 * - Real NetEase YRC per-word karaoke timing & fallback LRC word pacing (zero hardcoded demo lyrics)
 * - 1:1 finger-following swipe-right return to Now Playing
 * - Alignment (`LEFT`/`CENTER`), scroll anchor (`UPPER_THIRD`/`CENTER`), motion feel
 *   (`CRISP`/`BALANCED`/`FLUID`), active word glow, syllable lift/bounce, discrete blur tiers,
 *   inline translation (`译`), phonetic/romaji (`音`), and an `Aa` Quick-Tune bottom sheet
 * - Viewport updates ONLY on `distinctUntilChanged` active line index; 4 Hz ticks stay inside the
 *   single active lyric line and seekbar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LyricsScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome
    val song = uiState.currentSong
    val baseBackground = if (palette.isDark) palette.canvas else palette.surface
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lyricsMotion = uiState.settings.lyricsMotion

    // Single-line expand-to-fill transition on enter / reverse shrink on exit
    val enterProgress = remember { Animatable(if (motion.isEnabled) 0f else 1f) }
    var isExiting by remember { mutableStateOf(false) }
    LaunchedEffect(motion.isEnabled) {
        isExiting = false
        if (motion.isEnabled) {
            enterProgress.snapTo(0f)
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = motion.tweenSpec(340, MotionSpecs.EmphasizedDecelerate)
            )
        } else {
            enterProgress.snapTo(1f)
        }
    }
    val requestExit: () -> Unit = {
        if (!isExiting) {
            isExiting = true
            scope.launch {
                if (motion.isEnabled) {
                    enterProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = motion.tweenSpec(240, MotionSpecs.EmphasizedAccelerate)
                    )
                }
                stateHolder.navigateBack()
            }
        }
    }
    val expandStage = (enterProgress.value / 0.65f).coerceIn(0f, 1f)
    val chromeFadeStage = ((enterProgress.value - 0.35f) / 0.65f).coerceIn(0f, 1f)

    // 1:1 finger-following swipe right anywhere on the lyrics view OR swipe down on header -> return to Now Playing
    var activeSwipeRightX by remember { mutableFloatStateOf(0f) }
    var isSwipingRight by remember { mutableStateOf(false) }
    val swipeSettleX = remember { Animatable(0f) }
    val returnThresholdPx = with(density) { 84.dp.toPx() }
    val minFlickDistPx = with(density) { 16.dp.toPx() }
    val maxReturnDragPx = with(density) { 300.dp.toPx() }

    var activeHeaderDragY by remember { mutableFloatStateOf(0f) }
    var isHeaderDragging by remember { mutableStateOf(false) }
    val headerSettleY = remember { Animatable(0f) }
    val swipeDownReturnPx = with(density) { 64.dp.toPx() }
    val maxHeaderDragDownPx = with(density) { 260.dp.toPx() }

    if (song == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(baseBackground)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CrShapes.sm)
                    .elasticClickable(role = Role.Button) { requestExit() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (isZh) "返回" else "Back",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = strings.noTrackPlaying,
                    style = CrTextStyles.Title,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isZh) "打开一首歌曲以查看同步歌词" else "Open a track to view synced lyrics",
                    fontSize = 13.sp,
                    color = palette.inkMuted
                )
            }
        }
        return
    }

    val coverBitmap = rememberRemoteCover(song.coverUrl, maxSizePx = 1024)
    val extractedColors = remember(song.id, coverBitmap, palette.isDark) {
        CoverColorExtractor.extract(
            bitmap = coverBitmap,
            cacheKey = song.coverUrl ?: song.id,
            fallbackIndex = song.coverIndex,
            isDark = palette.isDark
        )
    }
    val washPrimary by animateColorAsState(
        targetValue = extractedColors.primary,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "lyWashPrimary"
    )
    val washSecondary by animateColorAsState(
        targetValue = extractedColors.secondary,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "lyWashSecondary"
    )
    val washAccent by animateColorAsState(
        targetValue = extractedColors.accent,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "lyWashAccent"
    )

    val useDynamicFill = uiState.settings.lyricsDynamicCoverFill
    val useCoverTint = uiState.settings.dynamicCoverWash && lyricsMotion.adaptiveCoverTint
    val hasCoverFill = useDynamicFill || useCoverTint

    val lines = uiState.currentLyrics.lines
    var showQuickTuneSheet by remember { mutableStateOf(false) }
    var showSyncLikeSheet by remember { mutableStateOf(false) }
    var artistPickerArtists by remember { mutableStateOf<List<ArtistRef>?>(null) }

    // 5-second inactivity immersive mode hiding chrome & bottom controls
    var isImmersive by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    val registerInteraction: () -> Unit = {
        isImmersive = false
        interactionTick++
    }
    LaunchedEffect(interactionTick, showQuickTuneSheet, showSyncLikeSheet, artistPickerArtists) {
        if (showQuickTuneSheet || showSyncLikeSheet || artistPickerArtists != null) {
            isImmersive = false
        } else {
            delay(5000L)
            isImmersive = true
        }
    }
    val controlsAlpha by animateFloatAsState(
        targetValue = if (isImmersive) 0f else 1f,
        animationSpec = motion.tweenSpec(320),
        label = "lyImmersiveChrome"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any {
                                it.changedToDownIgnoreConsumed() || it.changedToUpIgnoreConsumed()
                            }
                        ) {
                            isImmersive = false
                            interactionTick++
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                val velocityTracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        activeSwipeRightX = swipeSettleX.value
                        isSwipingRight = true
                        scope.launch { swipeSettleX.stop() }
                    },
                    onDragEnd = {
                        val finalDrag = activeSwipeRightX
                        val velocityX = velocityTracker.calculateVelocity().x
                        isSwipingRight = false
                        if (finalDrag > returnThresholdPx ||
                            (velocityX > 750f && finalDrag > minFlickDistPx)
                        ) {
                            scope.launch { swipeSettleX.snapTo(0f) }
                            stateHolder.navigateBack()
                        } else {
                            scope.launch {
                                swipeSettleX.snapTo(finalDrag)
                                swipeSettleX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = motion.elasticSpring,
                                    initialVelocity = velocityX
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        val finalDrag = activeSwipeRightX
                        isSwipingRight = false
                        scope.launch {
                            swipeSettleX.snapTo(finalDrag)
                            swipeSettleX.animateTo(0f, motion.elasticSpring)
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        val candidate = (activeSwipeRightX + dragAmount).coerceIn(0f, maxReturnDragPx)
                        if (activeSwipeRightX > 0f || dragAmount > 0f) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            activeSwipeRightX = candidate
                        }
                    }
                )
            }
    ) {
        if (hasCoverFill) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = enterProgress.value }
                    .drawWithCache {
                        if (useDynamicFill) {
                            val topColor = lerp(baseBackground, washPrimary, if (palette.isDark) 0.64f else 0.52f)
                            val midColor = lerp(baseBackground, washSecondary, if (palette.isDark) 0.50f else 0.36f)
                            val bottomColor = lerp(baseBackground, washPrimary, if (palette.isDark) 0.58f else 0.44f)
                            val baseWash = Brush.verticalGradient(
                                0.0f to topColor,
                                0.50f to midColor,
                                1.0f to bottomColor
                            )
                            val primaryGlow = Brush.radialGradient(
                                colors = listOf(
                                    washPrimary.copy(alpha = if (palette.isDark) 0.44f else 0.42f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.28f, size.height * 0.22f),
                                radius = max(size.width, size.height) * 0.72f
                            )
                            val accentGlow = Brush.radialGradient(
                                colors = listOf(
                                    washAccent.copy(alpha = if (palette.isDark) 0.22f else 0.18f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.84f, size.height * 0.55f),
                                radius = size.width * 0.85f
                            )
                            val bottomGlow = Brush.radialGradient(
                                colors = listOf(
                                    washSecondary.copy(alpha = if (palette.isDark) 0.34f else 0.32f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.20f, size.height * 0.88f),
                                radius = max(size.width, size.height) * 0.65f
                            )
                            onDrawBehind {
                                drawRect(brush = baseWash)
                                drawRect(brush = primaryGlow)
                                drawRect(brush = accentGlow)
                                drawRect(brush = bottomGlow)
                            }
                        } else {
                            val topColor = lerp(baseBackground, washPrimary, if (palette.isDark) 0.30f else 0.28f)
                            val midColor = lerp(baseBackground, washSecondary, if (palette.isDark) 0.20f else 0.18f)
                            val bottomColor = lerp(baseBackground, washPrimary, if (palette.isDark) 0.26f else 0.24f)
                            val brush = Brush.verticalGradient(
                                0.0f to topColor,
                                0.50f to midColor,
                                1.0f to bottomColor
                            )
                            onDrawBehind { drawRect(brush = brush) }
                        }
                    }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val dx = if (isSwipingRight) activeSwipeRightX else swipeSettleX.value
                    val dy = if (isHeaderDragging) activeHeaderDragY else headerSettleY.value
                    translationX = dx
                    translationY = dy
                    val dragFracX = (dx / (returnThresholdPx * 2.6f)).coerceIn(0f, 1f)
                    val dragFracY = (dy / (swipeDownReturnPx * 3.0f)).coerceIn(0f, 1f)
                    alpha = (1f - maxOf(dragFracX, dragFracY) * 0.16f) * (0.25f + 0.75f * expandStage)
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Compact cover header with swipe-down return handle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                activeHeaderDragY = headerSettleY.value
                                isHeaderDragging = true
                                scope.launch { headerSettleY.stop() }
                            },
                            onDragEnd = {
                                val finalDrag = activeHeaderDragY
                                val velocityY = velocityTracker.calculateVelocity().y
                                isHeaderDragging = false
                                if (finalDrag > swipeDownReturnPx ||
                                    (velocityY > 650f && finalDrag > minFlickDistPx)
                                ) {
                                    scope.launch { headerSettleY.snapTo(0f) }
                                    stateHolder.navigateBack()
                                } else {
                                    scope.launch {
                                        headerSettleY.snapTo(finalDrag)
                                        headerSettleY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = motion.elasticSpring,
                                            initialVelocity = velocityY
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                val finalDrag = activeHeaderDragY
                                isHeaderDragging = false
                                scope.launch {
                                    headerSettleY.snapTo(finalDrag)
                                    headerSettleY.animateTo(0f, motion.elasticSpring)
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                val candidate = (activeHeaderDragY + dragAmount).coerceIn(0f, maxHeaderDragDownPx)
                                if (activeHeaderDragY > 0f || dragAmount > 0f) {
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    activeHeaderDragY = candidate
                                }
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp)
                        .graphicsLayer { alpha = controlsAlpha * chromeFadeStage },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CrShapes.xs)
                            .background(palette.inkPlaceholder.copy(alpha = 0.7f))
                    )
                }

                val resolvedArtists = remember(song.id, song.artists, song.artist) { song.resolvedArtists() }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                        .graphicsLayer { alpha = chromeFadeStage },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CoverArt(
                        coverIndex = song.coverIndex,
                        size = 44.dp,
                        shape = CrShapes.sm,
                        elevation = CrElevationLevel.E2,
                        coverUrl = song.coverUrl,
                        modifier = Modifier.elasticClickable(pressScale = 0.92f, role = Role.Button) {
                            requestExit()
                        }
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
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
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(CrShapes.xs)
                                    .elasticClickable(pressScale = 0.96f, role = Role.Button) {
                                        registerInteraction()
                                        if (resolvedArtists.size > 1) {
                                            artistPickerArtists = resolvedArtists
                                        } else {
                                            val target = resolvedArtists.firstOrNull()
                                            stateHolder.openArtist(
                                                artistId = target?.id ?: song.artistId.orEmpty(),
                                                artistName = target?.name ?: song.artist,
                                                coverUrl = null,
                                                source = song.source
                                            )
                                        }
                                    }
                                    .padding(horizontal = 2.dp, vertical = 1.dp)
                            )
                            Text(text = "·", fontSize = 12.sp, color = palette.inkSubtle)
                            SourceBadge(source = song.source)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer { alpha = controlsAlpha }
                            .clip(CrShapes.sm)
                            .combinedClickable(
                                enabled = !isImmersive,
                                role = Role.Button,
                                onClick = {
                                    registerInteraction()
                                    stateHolder.toggleLikeCurrent()
                                },
                                onLongClick = {
                                    registerInteraction()
                                    showSyncLikeSheet = true
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (uiState.isCurrentLiked) strings.unlikeSong else strings.likeSong,
                            tint = if (uiState.isCurrentLiked) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer { alpha = controlsAlpha }
                            .clip(CrShapes.sm)
                            .elasticClickable(
                                enabled = !isImmersive,
                                role = Role.Button
                            ) {
                                registerInteraction()
                                stateHolder.openQueueSheet()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = strings.upNext,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // AMLL / BetterLyrics viewport or calm empty state with compact +/- offset inside lyrics area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (lines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (uiState.isStreamBuffering) {
                                CircularProgressIndicator(
                                    color = palette.inkPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                            }
                            Text(
                                text = if (uiState.isStreamBuffering) {
                                    strings.loadingLyrics
                                } else {
                                    strings.noLyricsAvailable
                                },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isZh) "右滑返回播放页" else "Swipe right to return to player",
                                fontSize = 12.5.sp,
                                color = palette.inkSubtle,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LyricsViewport(
                        lines = lines,
                        isPlaying = uiState.isPlaying,
                        isSynced = uiState.currentLyrics.isSynced,
                        offsetMs = uiState.lyricsOffsetMs,
                        expandStage = expandStage,
                        chromeFadeStage = chromeFadeStage,
                        lyricsMotion = lyricsMotion,
                        stateHolder = stateHolder,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Compact +/- sync offset inside lyrics area
                if (lines.isNotEmpty() && uiState.currentLyrics.isSynced) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 16.dp)
                            .graphicsLayer { alpha = controlsAlpha * chromeFadeStage }
                            .height(22.dp)
                            .clip(CrShapes.xs)
                            .background(palette.surface.copy(alpha = if (hasCoverFill) 0.42f else 0.82f))
                            .border(0.8.dp, palette.inkBorder.copy(alpha = 0.55f), CrShapes.xs)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "−",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkSecondary,
                            modifier = Modifier
                                .clip(CrShapes.tag)
                                .clickable(enabled = !isImmersive) {
                                    registerInteraction()
                                    stateHolder.adjustLyricsOffsetMs(-30)
                                }
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                        Text(
                            text = "${if (uiState.lyricsOffsetMs > 0) "+" else ""}${uiState.lyricsOffsetMs}ms",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (uiState.lyricsOffsetMs == 0) palette.inkSubtle else palette.inkPrimary,
                            style = CrTextStyles.Caption.copy(fontSize = 9.5.sp, fontFeatureSettings = "tnum"),
                            modifier = Modifier
                                .clip(CrShapes.tag)
                                .clickable(enabled = !isImmersive) {
                                    registerInteraction()
                                    stateHolder.resetLyricsOffsetMs()
                                }
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                        Text(
                            text = "+",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkSecondary,
                            modifier = Modifier
                                .clip(CrShapes.tag)
                                .clickable(enabled = !isImmersive) {
                                    registerInteraction()
                                    stateHolder.adjustLyricsOffsetMs(30)
                                }
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            // Footer: isolated live seekbar + bottom-left 译/音 + centered transport + Aa Quick-Tune trigger (auto-hides after 5s inactivity)
            LyricsFooterSection(
                song = song,
                isPlaying = uiState.isPlaying,
                isBuffering = uiState.isStreamBuffering,
                inlineTranslation = lyricsMotion.inlineTranslation,
                showPhoneticRomaji = lyricsMotion.showPhoneticRomaji,
                hasCoverFill = hasCoverFill,
                quickTuneOpen = showQuickTuneSheet,
                controlsAlpha = controlsAlpha * chromeFadeStage,
                controlsEnabled = !isImmersive,
                onInteract = registerInteraction,
                onToggleTranslation = {
                    registerInteraction()
                    stateHolder.toggleInlineTranslation()
                },
                onToggleRomaji = {
                    registerInteraction()
                    stateHolder.updateLyricsMotion {
                        copy(showPhoneticRomaji = !showPhoneticRomaji)
                    }
                },
                onToggleQuickTune = {
                    registerInteraction()
                    showQuickTuneSheet = !showQuickTuneSheet
                },
                stateHolder = stateHolder
            )
        }

        // Transient status pill
        AnimatedVisibility(
            visible = !uiState.transientStatusMessage.isNullOrBlank(),
            enter = fadeIn(motion.tweenSpec(200)) + slideInVertically { -it / 2 },
            exit = fadeOut(motion.tweenSpec(180)) + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Box(
                modifier = Modifier
                    .crShadow(CrElevationLevel.E2, CrShapes.sm)
                    .clip(CrShapes.sm)
                    .background(palette.inkPrimary)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = uiState.transientStatusMessage.orEmpty(),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.surface
                )
            }
        }

        // Compact BetterLyrics Quick-Tune Sheet overlay
        LyricsQuickTuneSheet(
            visible = showQuickTuneSheet,
            lyricsMotion = lyricsMotion,
            onDismiss = { showQuickTuneSheet = false },
            onUpdate = { transform -> stateHolder.updateLyricsMotion(transform) }
        )

        SyncLikePlatformSheet(
            visible = showSyncLikeSheet,
            song = song,
            isAppLiked = uiState.isCurrentLiked,
            netEaseConnected = uiState.netEaseSession.isConnected,
            biliConnected = uiState.biliSession.isConnected,
            qqConnected = uiState.qqSession.isConnected,
            onConfirm = { appLiked, syncNetEase, syncBilibili, syncQq ->
                showSyncLikeSheet = false
                stateHolder.syncLikeToPlatforms(song, appLiked, syncNetEase, syncBilibili, syncQq)
            },
            onDismiss = { showSyncLikeSheet = false }
        )

        ArtistPickerSheet(
            visible = artistPickerArtists != null,
            artists = artistPickerArtists.orEmpty(),
            source = song.source,
            avatarResolver = { src, list -> stateHolder.resolveArtistAvatars(src, list) },
            onSelectArtist = { artist ->
                artistPickerArtists = null
                stateHolder.openArtist(
                    artistId = artist.id.ifBlank { artist.name },
                    artistName = artist.name,
                    coverUrl = artist.avatarUrl,
                    source = song.source
                )
            },
            onDismiss = { artistPickerArtists = null }
        )
    }
}

@Composable
private fun LyricsViewport(
    lines: List<LyricLine>,
    isPlaying: Boolean,
    isSynced: Boolean,
    offsetMs: Int,
    expandStage: Float,
    chromeFadeStage: Float,
    lyricsMotion: LyricsMotionSettings,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val strings = LocalAppStrings.current
    val motion = LocalMotionConfig.current
    val offsetSec = offsetMs / 1000f
    val activeIdxFlow = remember(stateHolder, lines, offsetSec, isSynced) {
        if (!isSynced) {
            kotlinx.coroutines.flow.flowOf(0)
        } else {
            stateHolder.playbackPositionSec
                .map { MockCloudRepository.activeLyricIndex((it + offsetSec).coerceAtLeast(0f), lines) }
                .distinctUntilChanged()
        }
    }
    val activeIdx by activeIdxFlow.collectAsState(
        initial = if (!isSynced) 0 else MockCloudRepository.activeLyricIndex(
            (stateHolder.playbackPositionSec.value + offsetSec).coerceAtLeast(0f),
            lines
        )
    )
    var tappedLineIndex by remember { mutableStateOf<Int?>(null) }
    val scrollSpring = remember(motion, lyricsMotion.motionStyle) {
        lyricScrollSpring(motion, lyricsMotion.motionStyle)
    }

    BoxWithConstraints(modifier = modifier) {
        val viewportHeight = maxHeight
        val anchorFraction = if (lyricsMotion.scrollAnchor == LyricScrollAnchor.CENTER) 0.42f else 0.22f
        val anchorTopPadding = if (isSynced) {
            (viewportHeight * anchorFraction).coerceAtLeast(36.dp)
        } else {
            20.dp
        }
        val bottomPadding = if (isSynced) {
            (viewportHeight * 0.62f).coerceAtLeast(200.dp)
        } else {
            64.dp
        }
        val listState = rememberLazyListState()

        LaunchedEffect(isSynced, activeIdx, lyricsMotion.inlineTranslation, lyricsMotion.showPhoneticRomaji, lyricsMotion.textScale, lyricsMotion.scrollAnchor) {
            if (!isSynced) return@LaunchedEffect
            val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
            if (visibleItem != null) {
                val deltaPx = visibleItem.offset.toFloat()
                if (abs(deltaPx) > 1f) {
                    if (motion.isEnabled) {
                        listState.animateScrollBy(
                            value = deltaPx,
                            animationSpec = scrollSpring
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
                top = anchorTopPadding,
                bottom = bottomPadding
            ),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val topFrac = (44.dp.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0.01f, 0.25f)
                    val bottomFrac = (60.dp.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0.01f, 0.30f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            topFrac to Color.Black,
                            (1f - bottomFrac).coerceAtLeast(topFrac) to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            if (!isSynced) {
                item(key = "plain_lyrics_hint", contentType = "plain_hint") {
                    val isCentered = lyricsMotion.alignment == LyricAlignment.CENTER
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        contentAlignment = if (isCentered) Alignment.Center else Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .background(palette.surface.copy(alpha = 0.65f))
                                .border(0.8.dp, palette.inkBorder.copy(alpha = 0.5f), CrShapes.xs)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = strings.lyricsNotSyncedHint,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkMuted
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = lines,
                key = { _, line -> "${line.index}_${line.startSec}" },
                contentType = { _, _ -> "lyric_line" }
            ) { index, line ->
                val isActive = isSynced && index == activeIdx

                LyricLineItem(
                    line = line,
                    index = index,
                    activeIndex = activeIdx,
                    focusAvoidanceIndex = tappedLineIndex ?: activeIdx,
                    isActive = isActive,
                    isSynced = isSynced,
                    isPlaying = isPlaying,
                    offsetMs = offsetMs,
                    expandStage = expandStage,
                    chromeFadeStage = chromeFadeStage,
                    stateHolder = stateHolder,
                    lyricsMotion = lyricsMotion,
                    onTapLine = {
                        if (isSynced) {
                            tappedLineIndex = index
                            stateHolder.seekToLyricLine(index)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LyricsFooterSection(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean,
    inlineTranslation: Boolean,
    showPhoneticRomaji: Boolean,
    hasCoverFill: Boolean,
    quickTuneOpen: Boolean,
    controlsAlpha: Float,
    controlsEnabled: Boolean,
    onInteract: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleRomaji: () -> Unit,
    onToggleQuickTune: () -> Unit,
    stateHolder: PlayerStateHolder
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha }
            .padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        LyricsLiveSeekBar(song = song, stateHolder = stateHolder)

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Bottom-left: 译 / 音 toggles
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FooterTextPill(
                    label = strings.lyricsTranslationPill,
                    selected = inlineTranslation,
                    enabled = controlsEnabled,
                    hasCoverFill = hasCoverFill,
                    pillWidth = 30.dp,
                    onClick = onToggleTranslation
                )
                FooterTextPill(
                    label = strings.lyricsRomajiPill,
                    selected = showPhoneticRomaji,
                    enabled = controlsEnabled,
                    hasCoverFill = hasCoverFill,
                    pillWidth = 30.dp,
                    onClick = onToggleRomaji
                )
            }

            // Centered cluster: Prev / PlayPause / Next
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(
                            enabled = controlsEnabled,
                            pressScale = 0.90f,
                            role = Role.Button
                        ) {
                            onInteract()
                            stateHolder.previousTrack()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = if (isZh) "上一曲" else "Previous track",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(25.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.inkPrimary)
                        .elasticClickable(
                            enabled = controlsEnabled,
                            pressScale = 0.90f,
                            role = Role.Button
                        ) {
                            onInteract()
                            stateHolder.togglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            color = palette.surface,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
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
                                contentDescription = if (playing) strings.pause else if (isZh) "播放" else "Play",
                                tint = palette.surface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(
                            enabled = controlsEnabled,
                            pressScale = 0.90f,
                            role = Role.Button
                        ) {
                            onInteract()
                            stateHolder.nextTrack()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = if (isZh) "下一曲" else "Next track",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }

            // Right: BetterLyrics Quick-Tune sheet trigger
            FooterTextPill(
                label = "Aa",
                selected = quickTuneOpen,
                enabled = controlsEnabled,
                hasCoverFill = hasCoverFill,
                onClick = onToggleQuickTune,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun FooterTextPill(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    hasCoverFill: Boolean = false,
    pillWidth: Dp = 34.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val unselectedSurface = palette.surface.copy(alpha = if (hasCoverFill) 0.40f else 1f)
    val unselectedBorder = palette.inkBorder.copy(alpha = if (hasCoverFill) 0.45f else 1f)
    val bg by animateColorAsState(
        targetValue = if (selected) palette.inkPrimary else unselectedSurface,
        animationSpec = motion.tweenSpec(180),
        label = "pillBg_$label"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.surface else palette.inkMuted,
        animationSpec = motion.tweenSpec(180),
        label = "pillFg_$label"
    )

    Box(
        modifier = modifier
            .size(width = pillWidth, height = 28.dp)
            .clip(CrShapes.xs)
            .background(bg)
            .border(
                width = 1.dp,
                color = if (selected) palette.inkPrimary else unselectedBorder,
                shape = CrShapes.xs
            )
            .elasticClickable(
                enabled = enabled,
                pressScale = 0.90f,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
        )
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
    index: Int,
    activeIndex: Int,
    focusAvoidanceIndex: Int,
    isActive: Boolean,
    isSynced: Boolean,
    isPlaying: Boolean,
    offsetMs: Int,
    expandStage: Float,
    chromeFadeStage: Float,
    stateHolder: PlayerStateHolder,
    lyricsMotion: LyricsMotionSettings,
    onTapLine: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val distance = abs(index - activeIndex)
    val isCentered = lyricsMotion.alignment == LyricAlignment.CENTER
    val fontScale = lyricsMotion.textScale.scale
    val lineSpring = remember(motion, lyricsMotion.motionStyle) {
        lyricScrollSpring(motion, lyricsMotion.motionStyle)
    }

    val targetOpacity = if (!isSynced) 1f else if (distance == 0) 1f else (1f - distance * 0.20f).coerceAtLeast(0.30f)
    val animatedOpacity by animateFloatAsState(
        targetValue = targetOpacity,
        animationSpec = lineSpring,
        label = "lyOpacity"
    )

    val targetScale = if (!isSynced) 1f else if (distance == 0) 1f else (0.965f - (distance - 1).coerceAtLeast(0) * 0.015f).coerceAtLeast(0.91f)
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = lineSpring,
        label = "lyScale"
    )

    // Discrete static blur tiers avoid rebuilding RenderEffect shaders every frame during spring motion
    val blurRadius = if (!isSynced || lyricsMotion.blurLevel == LyricBlurLevel.OFF || distance == 0) {
        0.dp
    } else if (distance == 1) {
        lyricsMotion.blurLevel.stepDp.dp
    } else {
        (lyricsMotion.blurLevel.stepDp * 1.45f).dp
    }

    val lyricStyle = remember(fontScale, isSynced) {
        CrTextStyles.Lyric.copy(
            fontSize = ((if (isSynced) 24f else 18.5f) * fontScale).sp,
            lineHeight = ((if (isSynced) 31f else 26f) * fontScale).sp
        )
    }

    Column(
        horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSynced) {
                    Modifier.activeAvoidance(
                        index = index,
                        activeIndex = focusAvoidanceIndex,
                        axis = AvoidanceAxis.Vertical,
                        maxShiftDp = 6.dp,
                        falloff = 0.55f
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                val stageOpacity = if (!isSynced || isActive) 1f else chromeFadeStage
                val activeExpandScale = if (isSynced && isActive) 0.78f + 0.22f * expandStage else 1f
                val activeTranslateY = if (isSynced && isActive) (1f - expandStage) * 28f else 0f
                alpha = animatedOpacity * stageOpacity
                scaleX = animatedScale * activeExpandScale
                scaleY = animatedScale * activeExpandScale
                translationY = activeTranslateY
                transformOrigin = TransformOrigin(if (isCentered) 0.5f else 0f, 0.5f)
            }
            .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
            .clip(CrShapes.sm)
            .then(
                if (isSynced) {
                    Modifier.elasticClickable(pressScale = 0.97f, role = Role.Button, onClick = onTapLine)
                } else {
                    Modifier
                }
            )
            .padding(vertical = if (isSynced) 11.dp else 7.dp)
    ) {
        if (isActive && lyricsMotion.wordByWordFill && line.words.isNotEmpty()) {
            ActiveWordByWordLine(
                line = line,
                isPlaying = isPlaying,
                offsetMs = offsetMs,
                stateHolder = stateHolder,
                lyricStyle = lyricStyle,
                isCentered = isCentered,
                syllableLiftBounce = lyricsMotion.syllableLiftBounce
            )
        } else {
            Text(
                text = line.original,
                style = lyricStyle,
                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start,
                color = if (!isSynced || isActive) palette.inkPrimary else palette.inkPlaceholder
            )
        }

        AnimatedVisibility(
            visible = lyricsMotion.showPhoneticRomaji && !line.romaji.isNullOrBlank(),
            enter = if (!motion.isEnabled) {
                fadeIn(motion.tweenSpec(0))
            } else {
                fadeIn(motion.tweenSpec(220, MotionSpecs.EmphasizedDecelerate)) +
                    expandVertically(motion.reflowSpring)
            },
            exit = if (!motion.isEnabled) {
                fadeOut(motion.tweenSpec(0))
            } else {
                fadeOut(motion.tweenSpec(160, MotionSpecs.EmphasizedAccelerate)) +
                    shrinkVertically(motion.reflowSpring)
            }
        ) {
            Text(
                text = line.romaji.orEmpty(),
                style = TextStyle(
                    fontSize = (12.5f * fontScale).sp,
                    lineHeight = (17f * fontScale).sp,
                    fontWeight = FontWeight.Medium
                ),
                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start,
                color = if (isActive) palette.accent.copy(alpha = 0.85f) else palette.inkSubtle,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        AnimatedVisibility(
            visible = lyricsMotion.inlineTranslation && line.translation.isNotBlank(),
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
                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start,
                color = if (isActive) palette.inkMuted else palette.inkSubtle,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}

/**
 * 120 Hz hardware-clock-locked word-by-word active YRC lyric line.
 * Never collects playback position via `collectAsState()` so word composition stays 100% static;
 * anchors on `stateHolder.currentExactPlaybackSec()` + `offsetMs` and caps inter-sample extrapolation to +0.06s.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveWordByWordLine(
    line: LyricLine,
    isPlaying: Boolean,
    offsetMs: Int,
    stateHolder: PlayerStateHolder,
    lyricStyle: TextStyle,
    isCentered: Boolean,
    syllableLiftBounce: Boolean
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val offsetSec = offsetMs / 1000f
    val smoothPosSec = remember(line.index, offsetMs) {
        mutableFloatStateOf((stateHolder.currentExactPlaybackSec() + offsetSec).coerceAtLeast(0f))
    }
    LaunchedEffect(line.index, isPlaying, stateHolder, offsetMs) {
        var lastHwPos = (stateHolder.currentExactPlaybackSec() + offsetSec).coerceAtLeast(0f)
        smoothPosSec.floatValue = lastHwPos
        if (isPlaying) {
            var lastNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    val exact = (stateHolder.currentExactPlaybackSec() + offsetSec).coerceAtLeast(0f)
                    if (abs(exact - lastHwPos) > 0.005f) {
                        lastHwPos = exact
                        smoothPosSec.floatValue = exact
                        lastNanos = frameNanos
                    } else if (lastNanos != 0L) {
                        val deltaSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        smoothPosSec.floatValue = (smoothPosSec.floatValue + deltaSec)
                            .coerceAtMost(lastHwPos + 0.06f)
                        lastNanos = frameNanos
                    } else {
                        lastNanos = frameNanos
                    }
                }
            }
        } else {
            stateHolder.playbackPositionSec.collect { latest ->
                smoothPosSec.floatValue = (latest + offsetSec).coerceAtLeast(0f)
            }
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(
            space = 0.dp,
            alignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        line.words.forEachIndexed { wordIdx, word ->
            val wordDur = word.durationSec.coerceAtLeast(0.05f)
            val fillProvider = remember(line.index, wordIdx, word.startSec, wordDur, offsetMs) {
                { ((smoothPosSec.floatValue - word.startSec) / wordDur).coerceIn(0f, 1f) }
            }
            KaraokeWordText(
                text = word.text,
                fillProvider = fillProvider,
                lyricStyle = lyricStyle,
                activeColor = palette.inkPrimary,
                inactiveColor = palette.inkPlaceholder,
                syllableLiftBounce = syllableLiftBounce && motion.isEnabled
            )
        }
    }
}

@Composable
private fun KaraokeWordText(
    text: String,
    fillProvider: () -> Float,
    lyricStyle: TextStyle,
    activeColor: Color,
    inactiveColor: Color,
    syllableLiftBounce: Boolean
) {
    val inactiveStyle = remember(lyricStyle, inactiveColor) { lyricStyle.copy(color = inactiveColor) }
    val activeStyle = remember(lyricStyle, activeColor) { lyricStyle.copy(color = activeColor) }

    Box(
        modifier = Modifier.graphicsLayer {
            val fill = fillProvider()
            val isCurrentlySung = fill in 0.02f..0.98f
            val bounceWave = if (syllableLiftBounce && isCurrentlySung) {
                sin(fill * PI).toFloat()
            } else {
                0f
            }
            translationY = (-2.2f * bounceWave).dp.toPx()
            val popScale = 1f + 0.04f * bounceWave
            scaleX = popScale
            scaleY = popScale
        }
    ) {
        Text(
            text = text,
            style = inactiveStyle
        )
        Text(
            text = text,
            style = activeStyle,
            modifier = Modifier.drawWithContent {
                val fill = fillProvider()
                if (fill >= 0.995f) {
                    drawContent()
                } else if (fill > 0.005f) {
                    clipRect(right = size.width * fill) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        )
    }
}

/**
 * Compact BetterLyrics Quick-Tune Sheet overlay toggled by the `Aa` pill in the Lyrics footer.
 */
@Composable
private fun LyricsQuickTuneSheet(
    visible: Boolean,
    lyricsMotion: LyricsMotionSettings,
    onDismiss: () -> Unit,
    onUpdate: (LyricsMotionSettings.() -> LyricsMotionSettings) -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(motion.tweenSpec(200, MotionSpecs.EmphasizedDecelerate)),
            exit = fadeOut(motion.tweenSpec(160, MotionSpecs.EmphasizedAccelerate)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CrColors.ScrimDark)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = elasticSheetEnter(motion),
            exit = elasticSheetExit(motion),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CrShapes.xs)
                            .background(palette.inkPlaceholder)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = strings.lyricsQuickTuneTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = if (isZh) "逐字歌词与动效实时微调" else "BetterLyrics live tuning",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .elasticClickable(role = Role.Button) {
                                    onUpdate { LyricsMotionSettings() }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isZh) "重置" else "Reset",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .elasticClickable(role = Role.Button, onClick = onDismiss)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = strings.doneAction,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                        }
                    }
                }

                HorizontalDivider(color = palette.line, thickness = 1.dp)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTuneSegmentRow(
                        label = strings.alignment,
                        options = LyricAlignment.entries.map { align ->
                            if (isZh) {
                                if (align == LyricAlignment.LEFT) "左对齐" else "居中"
                            } else {
                                align.label
                            }
                        },
                        selectedIndex = LyricAlignment.entries.indexOf(lyricsMotion.alignment),
                        onSelect = { idx ->
                            onUpdate { copy(alignment = LyricAlignment.entries[idx]) }
                        }
                    )
                    QuickTuneSegmentRow(
                        label = strings.focusAnchor,
                        options = LyricScrollAnchor.entries.map { anchor ->
                            if (isZh) {
                                if (anchor == LyricScrollAnchor.UPPER_THIRD) "偏上" else "居中"
                            } else {
                                anchor.label
                            }
                        },
                        selectedIndex = LyricScrollAnchor.entries.indexOf(lyricsMotion.scrollAnchor),
                        onSelect = { idx ->
                            onUpdate { copy(scrollAnchor = LyricScrollAnchor.entries[idx]) }
                        }
                    )
                    QuickTuneSegmentRow(
                        label = strings.motionFeel,
                        options = LyricMotionStyle.entries.map { style ->
                            if (isZh) {
                                when (style) {
                                    LyricMotionStyle.CRISP -> "干脆"
                                    LyricMotionStyle.BALANCED -> "均衡"
                                    LyricMotionStyle.FLUID -> "流畅"
                                }
                            } else {
                                style.label
                            }
                        },
                        selectedIndex = LyricMotionStyle.entries.indexOf(lyricsMotion.motionStyle),
                        onSelect = { idx ->
                            onUpdate { copy(motionStyle = LyricMotionStyle.entries[idx]) }
                        }
                    )
                    QuickTuneSegmentRow(
                        label = strings.depthBlur,
                        options = LyricBlurLevel.entries.map { blur ->
                            if (isZh) {
                                when (blur) {
                                    LyricBlurLevel.OFF -> "关闭"
                                    LyricBlurLevel.SOFT -> "柔和"
                                    LyricBlurLevel.MEDIUM -> "适中"
                                    LyricBlurLevel.DEEP -> "深景深"
                                }
                            } else {
                                blur.label
                            }
                        },
                        selectedIndex = LyricBlurLevel.entries.indexOf(lyricsMotion.blurLevel),
                        onSelect = { idx ->
                            onUpdate { copy(blurLevel = LyricBlurLevel.entries[idx]) }
                        }
                    )
                    QuickTuneSegmentRow(
                        label = strings.textScale,
                        options = LyricTextScale.entries.map { scale ->
                            if (isZh) {
                                when (scale) {
                                    LyricTextScale.COMPACT -> "紧凑"
                                    LyricTextScale.DEFAULT -> "标准"
                                    LyricTextScale.LARGE -> "大号"
                                }
                            } else {
                                scale.label
                            }
                        },
                        selectedIndex = LyricTextScale.entries.indexOf(lyricsMotion.textScale),
                        onSelect = { idx ->
                            onUpdate { copy(textScale = LyricTextScale.entries[idx]) }
                        }
                    )

                    HorizontalDivider(
                        color = palette.line,
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    QuickTuneToggleRow(
                        title = strings.wordByWordFill,
                        checked = lyricsMotion.wordByWordFill,
                        onToggle = { onUpdate { copy(wordByWordFill = !wordByWordFill) } }
                    )
                    QuickTuneToggleRow(
                        title = strings.syllableLiftBounce,
                        checked = lyricsMotion.syllableLiftBounce,
                        onToggle = { onUpdate { copy(syllableLiftBounce = !syllableLiftBounce) } }
                    )
                    QuickTuneToggleRow(
                        title = strings.phoneticRomaji,
                        checked = lyricsMotion.showPhoneticRomaji,
                        onToggle = { onUpdate { copy(showPhoneticRomaji = !showPhoneticRomaji) } }
                    )
                    QuickTuneToggleRow(
                        title = strings.adaptiveCoverTint,
                        checked = lyricsMotion.adaptiveCoverTint,
                        onToggle = { onUpdate { copy(adaptiveCoverTint = !adaptiveCoverTint) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTuneSegmentRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary
        )
        Spacer(modifier = Modifier.width(12.dp))
        CrSegmentedControl(
            options = options,
            selectedIndex = selectedIndex.coerceIn(0, options.lastIndex),
            onSelect = onSelect,
            compact = true
        )
    }
}

@Composable
private fun QuickTuneToggleRow(
    title: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CrShapes.xs)
            .elasticClickable(pressScale = 0.99f, role = Role.Switch, onClick = onToggle)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary
        )
        CrSwitch(checked = checked, onCheckedChange = onToggle)
    }
}

private fun lyricScrollSpring(
    motion: MotionConfig,
    style: LyricMotionStyle
): FiniteAnimationSpec<Float> {
    if (!motion.isEnabled) return snap()
    val (baseDamping, baseStiffness) = when (style) {
        LyricMotionStyle.CRISP -> 0.88f to Spring.StiffnessMedium
        LyricMotionStyle.BALANCED -> 0.80f to Spring.StiffnessLow
        LyricMotionStyle.FLUID -> 0.68f to 140f
    }
    val damping = (baseDamping + motion.dampingOffset).coerceIn(0.35f, 1.0f)
    val stiffness = (baseStiffness * motion.stiffnessMultiplier).coerceAtLeast(50f)
    return spring(dampingRatio = damping, stiffness = stiffness)
}
