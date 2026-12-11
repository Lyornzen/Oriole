package com.oriole.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.ChineseStrings
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.LyricsEnterStyle
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlaybackAlertKind
import com.oriole.app.data.PlaybackOperationMode
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.ArtistPickerSheet
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.QualityTag
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SyncLikePlatformSheet
import com.oriole.app.ui.components.rememberRemoteCover
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticScale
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
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Full-screen Now Playing experience adapted from SPlayer-Next onto Oriole's
 * restrained minimalist white canvas with cover-sampled top radial wash, elastic physics,
 * 1:1 finger-tracking swipe gestures into Lyrics, remote cover loading, and clean empty state
 * when no track is playing.
 */
@Composable
fun NowPlayingScreen(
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

    if (song == null) {
        NowPlayingEmptyState(
            baseBackground = baseBackground,
            onBack = { stateHolder.navigateBack() },
            modifier = modifier
        )
        return
    }

    val coverColors = coverPaletteFor(song.coverIndex)
    val coverBitmap = rememberRemoteCover(song.coverUrl, maxSizePx = 1024)
    val extracted = remember(coverBitmap, song.coverUrl, song.coverIndex, palette.isDark) {
        CoverColorExtractor.extract(
            bitmap = coverBitmap,
            cacheKey = song.coverUrl,
            fallbackIndex = song.coverIndex,
            isDark = palette.isDark
        )
    }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val washPrimary by animateColorAsState(
        targetValue = extracted.primary,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "npWashPrimary"
    )
    val washSecondary by animateColorAsState(
        targetValue = extracted.secondary,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "npWashSecondary"
    )
    val washAccent by animateColorAsState(
        targetValue = extracted.accent,
        animationSpec = motion.tweenSpec(480, MotionSpecs.EmphasizedEasing),
        label = "npWashAccent"
    )

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSyncLikeSheet by remember { mutableStateOf(false) }
    var showSwitchSourceSheet by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }
    val resolvedArtists = remember(song.id, song.artist, song.artists) { song.resolvedArtists() }

    fun openArtistOrPicker() {
        if (resolvedArtists.size > 1) {
            showArtistPicker = true
        } else {
            val single = resolvedArtists.first()
            stateHolder.openArtist(
                artistId = single.id.ifBlank { song.artistId.orEmpty() },
                artistName = single.name,
                coverUrl = null,
                source = song.source
            )
        }
    }

    // Screen-level 1:1 vertical swipe: swipe up -> Lyrics (VERTICAL), swipe down -> collapse Now Playing
    var activeScreenDragY by remember { mutableFloatStateOf(0f) }
    var isScreenDragging by remember { mutableStateOf(false) }
    val screenSettleY = remember { Animatable(0f) }
    val swipeUpThresholdPx = with(density) { 72.dp.toPx() }
    val swipeDownThresholdPx = with(density) { 96.dp.toPx() }
    val minFlickDistPx = with(density) { 16.dp.toPx() }
    val maxUpDragPx = with(density) { 260.dp.toPx() }
    val maxDownDragPx = with(density) { 320.dp.toPx() }

    // Cover-level 1:1 push-away horizontal carousel -> Next/Previous track
    var displayedSong by remember { mutableStateOf(song) }
    var outgoingSong by remember { mutableStateOf<Song?>(null) }
    var outgoingDirection by remember { mutableIntStateOf(1) }
    var activeCoverDragX by remember { mutableFloatStateOf(0f) }
    var isCoverDragging by remember { mutableStateOf(false) }
    var isAwaitingTrackSwitch by remember { mutableStateOf(false) }
    var pendingSwipeDir by remember { mutableIntStateOf(1) }
    var pendingReleaseVelX by remember { mutableFloatStateOf(0f) }
    val coverAnimX = remember { Animatable(0f) }
    var lastCoverNavDirection by remember { mutableIntStateOf(1) }
    val coverSwipeThresholdPx = with(density) { 72.dp.toPx() }
    if (song.id == displayedSong.id) {
        displayedSong = song
    }

    val prevPreviewSong = remember(uiState.songs, uiState.currentSongIndex, uiState.shuffleEnabled) {
        val list = uiState.songs
        val cur = uiState.currentSongIndex
        if (list.size > 1 && cur in list.indices) {
            list[(cur - 1 + list.size) % list.size]
        } else {
            null
        }
    }
    val nextPreviewSong = remember(uiState.songs, uiState.currentSongIndex, uiState.shuffleEnabled) {
        val list = uiState.songs
        val cur = uiState.currentSongIndex
        if (list.size > 1 && cur in list.indices && !uiState.shuffleEnabled) {
            list[(cur + 1) % list.size]
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
            .pointerInput(Unit) {
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        activeScreenDragY = screenSettleY.value
                        isScreenDragging = true
                        scope.launch { screenSettleY.stop() }
                    },
                    onDragEnd = {
                        val finalDrag = activeScreenDragY
                        val velocityY = velocityTracker.calculateVelocity().y
                        isScreenDragging = false
                        when {
                            finalDrag < -swipeUpThresholdPx ||
                                (velocityY < -750f && finalDrag < -minFlickDistPx) -> {
                                scope.launch { screenSettleY.snapTo(0f) }
                                stateHolder.openLyrics(LyricsEnterStyle.VERTICAL)
                            }
                            finalDrag > swipeDownThresholdPx ||
                                (velocityY > 750f && finalDrag > minFlickDistPx) -> {
                                scope.launch { screenSettleY.snapTo(0f) }
                                stateHolder.navigateBack()
                            }
                            else -> {
                                scope.launch {
                                    screenSettleY.snapTo(finalDrag)
                                    screenSettleY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = motion.elasticSpring,
                                        initialVelocity = velocityY
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        val finalDrag = activeScreenDragY
                        isScreenDragging = false
                        scope.launch {
                            screenSettleY.snapTo(finalDrag)
                            screenSettleY.animateTo(0f, motion.elasticSpring)
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        activeScreenDragY = (activeScreenDragY + dragAmount)
                            .coerceIn(-maxUpDragPx, maxDownDragPx)
                    }
                )
            }
    ) {
        if (uiState.settings.dynamicCoverWash || uiState.settings.lyricsDynamicCoverFill) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val radius = max(size.width, size.height) * 0.84f
                        if (uiState.settings.lyricsDynamicCoverFill) {
                            val topAlpha = if (palette.isDark) 0.56f else 0.72f
                            val midAlpha = if (palette.isDark) 0.34f else 0.42f
                            val accentAlpha = if (palette.isDark) 0.16f else 0.14f
                            val topBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to washPrimary.copy(alpha = topAlpha),
                                    0.48f to washSecondary.copy(alpha = midAlpha),
                                    1.0f to baseBackground
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.16f),
                                radius = radius
                            )
                            val accentGlow = Brush.radialGradient(
                                colors = listOf(washAccent.copy(alpha = accentAlpha), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.52f),
                                radius = size.width * 0.8f
                            )
                            onDrawBehind {
                                drawRect(brush = topBrush)
                                drawRect(brush = accentGlow)
                            }
                        } else {
                            val topAlpha = if (palette.isDark) 0.24f else 0.26f
                            val midAlpha = if (palette.isDark) 0.12f else 0.16f
                            val brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to washSecondary.copy(alpha = topAlpha),
                                    0.42f to washPrimary.copy(alpha = midAlpha),
                                    1.0f to baseBackground
                                ),
                                center = Offset(size.width * 0.5f, 0f),
                                radius = radius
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
                    val dragY = if (isScreenDragging) activeScreenDragY else screenSettleY.value
                    translationY = dragY
                    val scaleDrop = (abs(dragY) / (maxDownDragPx * 4.5f)).coerceIn(0f, 0.04f)
                    scaleX = 1f - scaleDrop
                    scaleY = 1f - scaleDrop
                }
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
                        contentDescription = if (isZh) "收起播放页" else "Collapse player",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    val localizedOverline = when (uiState.selectedPlaylistOverline) {
                        "ARTIST" -> strings.artistOverline
                        "ALBUM" -> strings.albumOverline
                        "CLOUD PLAYLIST", "" -> strings.cloudPlaylistOverline
                        else -> uiState.selectedPlaylistOverline
                    }
                    Text(
                        text = if (uiState.selectedPlaylistTitle.isNotBlank()) {
                            localizedOverline
                        } else {
                            strings.nowPlaying
                        },
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = uiState.selectedPlaylistTitle.ifBlank { strings.nowPlaying },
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
                            contentDescription = if (isZh) "更多选项" else "More options",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        shape = CrShapes.md,
                        containerColor = palette.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isZh) "查看歌词" else "View lyrics", color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.openLyrics(LyricsEnterStyle.HORIZONTAL)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.upNext, color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.openQueueSheet()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.addToQueue, color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.appendToQueue(song)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.goToArtist, color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                openArtistOrPicker()
                            }
                        )
                        if (song.album.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(strings.goToAlbum, color = palette.inkPrimary) },
                                onClick = {
                                    showOverflowMenu = false
                                    stateHolder.openAlbum(
                                        albumId = song.albumId.orEmpty(),
                                        albumTitle = song.album,
                                        coverUrl = null,
                                        source = song.source
                                    )
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(strings.switchSourceTitle, color = palette.inkPrimary) },
                            onClick = {
                                showOverflowMenu = false
                                stateHolder.loadAlternativeSourcesForCurrent()
                                showSwitchSourceSheet = true
                            }
                        )
                    }
                }
            }

            // Cover art: shrinks softly to ~0.93 when paused; tap -> Lyrics; 1:1 push-away swipe left/right -> Next/Prev
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(vertical = 14.dp)
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                val coverSizeDp = (maxWidth - 64.dp).coerceIn(180.dp, 312.dp)
                val containerWidthPx = constraints.maxWidth.toFloat()
                val coverSizePx = with(density) { coverSizeDp.toPx() }
                val slotStridePx = (containerWidthPx + coverSizePx) * 0.5f + with(density) { 24.dp.toPx() }
                val latestStridePx by rememberUpdatedState(slotStridePx)
                val latestQueueSize by rememberUpdatedState(uiState.songs.size)
                val operationMode = uiState.settings.playbackOperationMode
                val latestOperationMode by rememberUpdatedState(operationMode)

                LaunchedEffect(song.id) {
                    if (song.id != displayedSong.id) {
                        val prev = displayedSong
                        val fromDrag = isAwaitingTrackSwitch
                        val dir = if (fromDrag) pendingSwipeDir else lastCoverNavDirection
                        val startDrag = if (fromDrag) activeCoverDragX else 0f
                        val initVel = if (fromDrag) pendingReleaseVelX else 0f
                        val startOffset = startDrag + latestStridePx * dir

                        coverAnimX.snapTo(startOffset)
                        outgoingSong = prev
                        outgoingDirection = dir
                        displayedSong = song
                        isAwaitingTrackSwitch = false
                        activeCoverDragX = 0f

                        if (motion.isEnabled) {
                            coverAnimX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = (360f * motion.stiffnessMultiplier).coerceAtLeast(120f)
                                ),
                                initialVelocity = initVel
                            )
                        } else {
                            coverAnimX.snapTo(0f)
                        }
                        outgoingSong = null
                    }
                }

                val coverShape = CrShapes.lg
                val shadowColor = coverColors.primary.copy(alpha = if (uiState.isPlaying) 0.42f else 0.24f)

                @Composable
                fun CoverCardItem(
                    cardSong: Song,
                    offsetXProvider: () -> Float,
                    isInteractive: Boolean
                ) {
                    val cardColors = remember(cardSong.coverIndex) { coverPaletteFor(cardSong.coverIndex) }
                    val cardShadow = if (isInteractive) {
                        shadowColor
                    } else {
                        cardColors.primary.copy(alpha = if (uiState.isPlaying) 0.42f else 0.24f)
                    }
                    CoverArt(
                        coverIndex = cardSong.coverIndex,
                        size = coverSizeDp,
                        shape = coverShape,
                        elevation = CrElevationLevel.E0,
                        coverUrl = cardSong.coverUrl,
                        maxSizePx = 1024,
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = offsetXProvider()
                            }
                            .then(
                                if (isInteractive) {
                                    Modifier.elasticScale(
                                        active = uiState.isPlaying,
                                        activeScale = 1f,
                                        inactiveScale = 0.93f,
                                        spec = motion.elasticSpring
                                    )
                                } else {
                                    Modifier.graphicsLayer {
                                        val s = if (uiState.isPlaying) 1f else 0.93f
                                        scaleX = s
                                        scaleY = s
                                    }
                                }
                            )
                            .shadow(
                                elevation = if (uiState.isPlaying) 22.dp else 10.dp,
                                shape = coverShape,
                                clip = false,
                                ambientColor = cardShadow,
                                spotColor = cardShadow
                            )
                            .then(
                                if (isInteractive) {
                                    Modifier.elasticClickable(pressScale = 0.96f) {
                                        stateHolder.openLyrics(LyricsEnterStyle.VERTICAL)
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            val velocityTracker = VelocityTracker()
                            var rawCoverDragX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    velocityTracker.resetTracking()
                                    outgoingSong = null
                                    isAwaitingTrackSwitch = false
                                    rawCoverDragX = coverAnimX.value
                                    activeCoverDragX = rawCoverDragX
                                    isCoverDragging = true
                                    scope.launch { coverAnimX.stop() }
                                },
                                onDragEnd = {
                                    val finalDrag = activeCoverDragX
                                    val velocityX = velocityTracker.calculateVelocity().x
                                    val canSwitch = latestQueueSize > 1
                                    isCoverDragging = false
                                    if (latestOperationMode == PlaybackOperationMode.QQ_MUSIC_STYLE) {
                                        if (finalDrag < -coverSwipeThresholdPx ||
                                            (velocityX < -650f && finalDrag < -minFlickDistPx)
                                        ) {
                                            activeCoverDragX = 0f
                                            scope.launch { coverAnimX.snapTo(0f) }
                                            stateHolder.openLyrics(LyricsEnterStyle.HORIZONTAL)
                                        } else {
                                            scope.launch {
                                                coverAnimX.snapTo(finalDrag)
                                                coverAnimX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = motion.snappySpring,
                                                    initialVelocity = velocityX
                                                )
                                            }
                                        }
                                    } else {
                                        when {
                                            canSwitch && (
                                                finalDrag < -coverSwipeThresholdPx ||
                                                    (velocityX < -650f && finalDrag < -minFlickDistPx)
                                                ) -> {
                                                isAwaitingTrackSwitch = true
                                                pendingSwipeDir = 1
                                                pendingReleaseVelX = velocityX
                                                lastCoverNavDirection = 1
                                                stateHolder.nextTrack()
                                            }
                                            canSwitch && (
                                                finalDrag > coverSwipeThresholdPx ||
                                                    (velocityX > 650f && finalDrag > minFlickDistPx)
                                                ) -> {
                                                isAwaitingTrackSwitch = true
                                                pendingSwipeDir = -1
                                                pendingReleaseVelX = velocityX
                                                lastCoverNavDirection = -1
                                                stateHolder.previousTrack()
                                            }
                                            else -> {
                                                scope.launch {
                                                    coverAnimX.snapTo(finalDrag)
                                                    coverAnimX.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = motion.snappySpring,
                                                        initialVelocity = velocityX
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val finalDrag = activeCoverDragX
                                    isCoverDragging = false
                                    scope.launch {
                                        coverAnimX.snapTo(finalDrag)
                                        coverAnimX.animateTo(0f, motion.snappySpring)
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    if (latestOperationMode == PlaybackOperationMode.QQ_MUSIC_STYLE) {
                                        rawCoverDragX = (rawCoverDragX + dragAmount).coerceAtMost(0f)
                                        activeCoverDragX = (rawCoverDragX * 0.55f)
                                            .coerceIn(-latestStridePx * 0.45f, 0f)
                                    } else {
                                        rawCoverDragX += dragAmount
                                        val maxPull = if (latestQueueSize > 1) {
                                            latestStridePx * 0.95f
                                        } else {
                                            latestStridePx * 0.28f
                                        }
                                        val scaled = if (latestQueueSize > 1) rawCoverDragX else rawCoverDragX * 0.35f
                                        activeCoverDragX = scaled.coerceIn(-maxPull, maxPull)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCoverDragging || isAwaitingTrackSwitch) {
                        key(displayedSong.id) {
                            CoverCardItem(
                                cardSong = displayedSong,
                                offsetXProvider = { activeCoverDragX },
                                isInteractive = true
                            )
                        }
                        if (operationMode == PlaybackOperationMode.SWIPE_TRACK_SWITCH) {
                            if (activeCoverDragX < -1f && nextPreviewSong != null) {
                                key(nextPreviewSong.id) {
                                    CoverCardItem(
                                        cardSong = nextPreviewSong,
                                        offsetXProvider = { activeCoverDragX + slotStridePx },
                                        isInteractive = false
                                    )
                                }
                            }
                            if (activeCoverDragX > 1f && prevPreviewSong != null) {
                                key(prevPreviewSong.id) {
                                    CoverCardItem(
                                        cardSong = prevPreviewSong,
                                        offsetXProvider = { activeCoverDragX - slotStridePx },
                                        isInteractive = false
                                    )
                                }
                            }
                        }
                    } else {
                        val leaving = outgoingSong
                        if (leaving != null && leaving.id != displayedSong.id) {
                            key(leaving.id) {
                                CoverCardItem(
                                    cardSong = leaving,
                                    offsetXProvider = { coverAnimX.value - slotStridePx * outgoingDirection },
                                    isInteractive = false
                                )
                            }
                        }
                        key(displayedSong.id) {
                            CoverCardItem(
                                cardSong = displayedSong,
                                offsetXProvider = { coverAnimX.value },
                                isInteractive = true
                            )
                        }
                    }
                }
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
                            if (!motion.isEnabled) {
                                fadeIn(motion.tweenSpec(0)).togetherWith(fadeOut(motion.tweenSpec(0)))
                            } else {
                                (fadeIn(motion.tweenSpec(220)) + slideInVertically(motion.tweenSpec(220)) { it / 4 })
                                    .togetherWith(
                                        fadeOut(motion.tweenSpec(160)) + slideOutVertically(motion.tweenSpec(160)) { -it / 4 }
                                    )
                            }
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
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = song.artist,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clip(CrShapes.xs)
                                        .elasticClickable(pressScale = 0.96f, role = Role.Button) {
                                            openArtistOrPicker()
                                        }
                                        .padding(vertical = 1.dp)
                                )
                                if (song.album.isNotBlank()) {
                                    Text(
                                        text = "·",
                                        fontSize = 14.sp,
                                        color = palette.inkSubtle
                                    )
                                    Text(
                                        text = song.album,
                                        fontSize = 14.sp,
                                        color = palette.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clip(CrShapes.xs)
                                            .elasticClickable(pressScale = 0.96f, role = Role.Button) {
                                                stateHolder.openAlbum(
                                                    albumId = song.albumId.orEmpty(),
                                                    albumTitle = song.album,
                                                    coverUrl = null,
                                                    source = song.source
                                                )
                                            }
                                            .padding(vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                val likePopScale by animateFloatAsState(
                    targetValue = if (uiState.isCurrentLiked) 1.08f else 1f,
                    animationSpec = motion.elasticSpring,
                    label = "likeHeartPop"
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CrShapes.sm)
                        .pointerInput(song.id) {
                            detectTapGestures(
                                onTap = { stateHolder.toggleLikeCurrent() },
                                onLongPress = { showSyncLikeSheet = true }
                            )
                        }
                        .graphicsLayer {
                            scaleX = likePopScale
                            scaleY = likePopScale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (uiState.isCurrentLiked) strings.unlikeSong else strings.likeSong,
                        tint = if (uiState.isCurrentLiked) palette.accent else palette.inkSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Source switcher pill + actual bitrate & quality spec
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
                            stateHolder.loadAlternativeSourcesForCurrent()
                            showSwitchSourceSheet = true
                        }
                        .padding(start = 8.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SourceBadge(source = song.source)
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = strings.switchSourceTitle,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }

                QualityTag(quality = song.quality, bitrateKbps = song.bitrateKbps)

                Text(
                    text = song.qualitySpecDisplay,
                    fontSize = 11.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val playbackAlert = uiState.playbackAlert?.takeIf { it.songId == song.id }
            AnimatedVisibility(visible = playbackAlert != null) {
                if (playbackAlert != null) {
                    val alertMessage = when (playbackAlert.kind) {
                        PlaybackAlertKind.SWITCHED_TO_ALTERNATIVE -> String.format(
                            strings.playbackAlertSwitchedTemplate,
                            playbackAlert.originalSource.displayName,
                            (playbackAlert.fallbackSource ?: song.source).displayName
                        )
                        PlaybackAlertKind.PREVIEW_ONLY_NO_ALTERNATIVE -> String.format(
                            strings.playbackAlertPreviewTemplate,
                            playbackAlert.originalSource.displayName
                        )
                        PlaybackAlertKind.UNAVAILABLE_NO_ALTERNATIVE -> String.format(
                            strings.playbackAlertUnavailableTemplate,
                            playbackAlert.originalSource.displayName
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 2.dp)
                            .clip(CrShapes.sm)
                            .background(palette.accent.copy(alpha = 0.09f))
                            .border(0.8.dp, palette.accent.copy(alpha = 0.28f), CrShapes.sm)
                            .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = alertMessage,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .background(palette.surface.copy(alpha = 0.88f))
                                .elasticClickable(pressScale = 0.94f, role = Role.Button) {
                                    stateHolder.loadAlternativeSourcesForCurrent()
                                    showSwitchSourceSheet = true
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = strings.switchSourceAction,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CrShapes.xs)
                                .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                                    stateHolder.dismissPlaybackAlert()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = palette.inkMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Isolated live seekbar + timestamps + 1-line lyric preview
            NowPlayingLivePlaybackSection(
                song = song,
                showTranslation = uiState.settings.lyricsMotion.inlineTranslation,
                hasPlainLyrics = uiState.currentLyrics.lines.isNotEmpty() && !uiState.currentLyrics.isSynced,
                stateHolder = stateHolder,
                transportControls = {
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
                                contentDescription = if (isZh) "随机播放" else "Shuffle",
                                tint = if (uiState.shuffleEnabled) palette.accent else palette.inkMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CrShapes.sm)
                                .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                                    lastCoverNavDirection = -1
                                    stateHolder.previousTrack()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = if (isZh) "上一曲" else "Previous track",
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
                            if (uiState.isStreamBuffering) {
                                CircularProgressIndicator(
                                    color = palette.surface,
                                    strokeWidth = 2.2.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else {
                                AnimatedContent(
                                    targetState = uiState.isPlaying,
                                    transitionSpec = {
                                        if (!motion.isEnabled) {
                                            fadeIn(motion.tweenSpec(0)).togetherWith(fadeOut(motion.tweenSpec(0)))
                                        } else {
                                            (fadeIn(motion.tweenSpec(180)) + scaleIn(motion.elasticSpring, initialScale = 0.72f))
                                                .togetherWith(
                                                    fadeOut(motion.tweenSpec(130)) + scaleOut(motion.tweenSpec(130), targetScale = 0.72f)
                                                )
                                        }
                                    },
                                    label = "npPlayPauseIcon"
                                ) { playing ->
                                    Icon(
                                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playing) strings.pause else if (isZh) "播放" else "Play",
                                        tint = palette.surface,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CrShapes.sm)
                                .elasticClickable(pressScale = 0.90f, role = Role.Button) {
                                    lastCoverNavDirection = 1
                                    stateHolder.nextTrack()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = if (isZh) "下一曲" else "Next track",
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
                                contentDescription = if (isZh) "循环播放" else "Repeat",
                                tint = if (uiState.repeatEnabled) palette.accent else palette.inkMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )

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
                            stateHolder.openLyrics(LyricsEnterStyle.VERTICAL)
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
                        contentDescription = if (isZh) "音频输出设备" else "Audio output device",
                        tint = palette.inkMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isZh) "本机扬声器" else "This phone",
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
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = strings.upNext,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        // Transient status feedback pill (e.g. cross-platform favourite sync)
        AnimatedVisibility(
            visible = !uiState.transientStatusMessage.isNullOrBlank(),
            enter = fadeIn(motion.tweenSpec(180)) + slideInVertically(motion.tweenSpec(200)) { it / 2 },
            exit = fadeOut(motion.tweenSpec(160)) + slideOutVertically(motion.tweenSpec(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp)
        ) {
            Box(
                modifier = Modifier
                    .crShadow(CrElevationLevel.E3, CrShapes.sm)
                    .clip(CrShapes.sm)
                    .background(palette.inkPrimary)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = uiState.transientStatusMessage.orEmpty(),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.surface
                )
            }
        }

        SyncLikePlatformSheet(
            visible = showSyncLikeSheet,
            song = song,
            isAppLiked = uiState.isCurrentLiked,
            netEaseConnected = uiState.netEaseSession.isConnected,
            biliConnected = uiState.biliSession.isConnected,
            onConfirm = { appLiked, syncNe, syncBili ->
                stateHolder.syncLikeToPlatforms(song, appLiked, syncNe, syncBili)
            },
            onDismiss = { showSyncLikeSheet = false }
        )

        ArtistPickerSheet(
            visible = showArtistPicker,
            artists = resolvedArtists,
            source = song.source,
            avatarResolver = { src, list -> stateHolder.resolveArtistAvatars(src, list) },
            onSelectArtist = { picked ->
                stateHolder.openArtist(
                    artistId = picked.id.ifBlank { picked.name },
                    artistName = picked.name,
                    coverUrl = picked.avatarUrl,
                    source = song.source
                )
            },
            onDismiss = { showArtistPicker = false }
        )

        SwitchPlaybackSourceSheet(
            visible = showSwitchSourceSheet,
            currentSong = song,
            alternatives = uiState.alternativeSources,
            isLoading = uiState.isLoadingAlternatives,
            onSelectSong = { replacement ->
                showSwitchSourceSheet = false
                if (replacement.id != song.id) {
                    stateHolder.switchCurrentSongSource(replacement)
                }
            },
            onDismiss = { showSwitchSourceSheet = false }
        )
    }
}

@Composable
private fun SwitchPlaybackSourceSheet(
    visible: Boolean,
    currentSong: Song,
    alternatives: List<Song>,
    isLoading: Boolean,
    onSelectSong: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.tweenSpec(200)),
        exit = fadeOut(motion.tweenSpec(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CrColors.ScrimDark)
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = elasticSheetEnter(motion),
        exit = elasticSheetExit(motion),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f)
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 8.dp, bottom = 4.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CrShapes.xs)
                        .background(palette.inkPlaceholder)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.switchSourceTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(pressScale = 0.90f, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                if (isLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = palette.inkPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = strings.switchSourceSearching,
                            fontSize = 12.5.sp,
                            color = palette.inkMuted
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    items(
                        items = alternatives,
                        key = { "${it.source.name}_${it.id}" },
                        contentType = { "alt_source_row" }
                    ) { alt ->
                        val isCurrent = alt.id == currentSong.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.985f,
                                    onClick = { onSelectSong(alt) }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoverArt(
                                coverIndex = alt.coverIndex,
                                size = 42.dp,
                                shape = CrShapes.xs,
                                coverUrl = alt.coverUrl
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alt.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isCurrent) palette.accent else palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SourceBadge(source = alt.source)
                                    QualityTag(quality = alt.quality, bitrateKbps = alt.bitrateKbps)
                                    Text(
                                        text = "${alt.artist} · ${MockCloudRepository.formatDuration(alt.durationSec)}",
                                        fontSize = 11.5.sp,
                                        color = palette.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .clip(CrShapes.xs)
                                        .background(palette.accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = strings.switchSourceCurrent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingEmptyState(
    baseBackground: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CrShapes.sm)
                .elasticClickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isZh) "返回" else "Back",
                tint = palette.inkSecondary,
                modifier = Modifier.size(26.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .crShadow(CrElevationLevel.E2, CrShapes.lg)
                    .clip(CrShapes.lg)
                    .background(palette.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.inkSubtle,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = strings.noTrackPlaying,
                style = CrTextStyles.Title,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isZh) "从首页、搜索或歌单选择一首歌曲" else "Pick a song from Home, Search, or a playlist",
                fontSize = 13.sp,
                color = palette.inkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Isolated playback-position subscriber for [NowPlayingScreen].
 * Keeps 4 Hz position ticks confined to the seekbar, timestamps, and 1-line lyric preview.
 */
@Composable
private fun NowPlayingLivePlaybackSection(
    song: Song,
    showTranslation: Boolean,
    hasPlainLyrics: Boolean,
    stateHolder: PlayerStateHolder,
    transportControls: @Composable () -> Unit
) {
    val palette = CrTheme.palette
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome
    val motion = LocalMotionConfig.current
    val positionSec by stateHolder.playbackPositionSec.collectAsState()
    var dragFraction by remember(song.id) { mutableStateOf<Float?>(null) }

    val activeFraction = dragFraction ?: stateHolder.progressFractionFor(positionSec, song)
    val displayPosSec = activeFraction * song.durationSec.toFloat()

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

    transportControls()

    val activeLine = stateHolder.activeLyricLine(displayPosSec)
    val previewText = when {
        activeLine == null && hasPlainLyrics -> strings.lyricsNotSyncedPreview
        activeLine == null -> strings.tapOrSwipeUpForLyrics
        showTranslation && activeLine.translation.isNotBlank() ->
            "${activeLine.original}  ·  ${activeLine.translation}"
        else -> activeLine.original
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 10.dp)
            .clip(CrShapes.xs)
            .elasticClickable(pressScale = 0.97f, role = Role.Button) {
                stateHolder.openLyrics(LyricsEnterStyle.VERTICAL)
            }
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = previewText,
            transitionSpec = {
                if (!motion.isEnabled) {
                    fadeIn(motion.tweenSpec(0)).togetherWith(fadeOut(motion.tweenSpec(0)))
                } else {
                    (fadeIn(motion.tweenSpec(260, MotionSpecs.EmphasizedDecelerate)) +
                        slideInVertically(motion.tweenSpec(260)) { it / 3 })
                        .togetherWith(
                            fadeOut(motion.tweenSpec(180)) + slideOutVertically(motion.tweenSpec(180)) { -it / 3 }
                        )
                }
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
    val motion = LocalMotionConfig.current
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.45f else 1f,
        animationSpec = motion.elasticSpring,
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
