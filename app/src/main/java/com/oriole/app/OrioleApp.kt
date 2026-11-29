package com.oriole.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LyricsEnterStyle
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.ui.components.BottomNavBar
import com.oriole.app.ui.components.FloatingMiniPlayer
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.motion.nonLinearScreenEnter
import com.oriole.app.ui.motion.nonLinearScreenExit
import com.oriole.app.ui.motion.nonLinearVerticalEnter
import com.oriole.app.ui.motion.nonLinearVerticalExit
import com.oriole.app.ui.screens.home.HomeScreen
import com.oriole.app.ui.screens.library.LibraryScreen
import com.oriole.app.ui.screens.me.MeScreen
import com.oriole.app.ui.screens.player.LyricsScreen
import com.oriole.app.ui.screens.player.NowPlayingScreen
import com.oriole.app.ui.screens.player.QueueSheet
import com.oriole.app.ui.screens.playlist.PlaylistScreen
import com.oriole.app.ui.screens.search.SearchScreen
import com.oriole.app.ui.screens.settings.SettingsScreen
import com.oriole.app.ui.theme.CrTheme

private val RootTabDestinations = listOf(
    AppDestination.HOME,
    AppDestination.SEARCH,
    AppDestination.LIBRARY,
    AppDestination.ME
)

/**
 * Root navigation shell wiring all 9 Oriole screens.
 * Keeps visited root tabs (Home, Search, Library, Me) cached in memory with zero-teardown GPU
 * transitions so tab switching is instant and scroll positions stay preserved.
 */
@Composable
fun OrioleApp(
    stateHolder: PlayerStateHolder
) {
    val uiState by stateHolder.uiState.collectAsState()
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

    val isPlayerOverlayVisible =
        uiState.currentDestination == AppDestination.NOW_PLAYING ||
            uiState.currentDestination == AppDestination.LYRICS

    var lastBaseDestination by remember { mutableStateOf(AppDestination.HOME) }
    val currentDest = uiState.currentDestination
    if (!isPlayerOverlayVisible) {
        lastBaseDestination = currentDest
    }
    val baseDestination = if (isPlayerOverlayVisible) lastBaseDestination else currentDest

    // Track last active root tab + visited tabs for lazy caching in memory
    var activeRootTab by remember { mutableStateOf(AppDestination.HOME) }
    var previousRootTab by remember { mutableStateOf(AppDestination.HOME) }
    var tabSlideDirection by remember { mutableIntStateOf(1) }
    val visitedTabs = remember { mutableStateListOf(AppDestination.HOME) }

    if (baseDestination in RootTabDestinations && baseDestination != activeRootTab) {
        previousRootTab = activeRootTab
        tabSlideDirection = if (destinationOrder(baseDestination) >= destinationOrder(activeRootTab)) 1 else -1
        activeRootTab = baseDestination
        if (baseDestination !in visitedTabs) {
            visitedTabs.add(baseDestination)
        }
    }

    val activeSong = uiState.currentSong
    val showBottomNav = baseDestination in RootTabDestinations
    val showMiniPlayer = activeSong != null && (
        baseDestination == AppDestination.HOME ||
            baseDestination == AppDestination.LIBRARY ||
            baseDestination == AppDestination.ME ||
            baseDestination == AppDestination.PLAYLIST
        )

    BackHandler(
        enabled = uiState.isQueueSheetVisible ||
            uiState.currentDestination != AppDestination.HOME ||
            uiState.librarySubView != null
    ) {
        stateHolder.navigateBack()
    }

    val navInsetsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val rootTabBottomPadding = PaddingValues(bottom = navInsetsBottom + 132.dp)
    val searchTabBottomPadding = PaddingValues(bottom = navInsetsBottom + 64.dp)
    val playlistBottomPadding = PaddingValues(bottom = navInsetsBottom + 76.dp)
    val settingsBottomPadding = PaddingValues(bottom = navInsetsBottom)

    val miniPlayerBottomOffset by animateDpAsState(
        targetValue = if (showBottomNav) 68.dp else 14.dp,
        animationSpec = motion.elasticDpSpring,
        label = "miniPlayerBottomOffset"
    )
    val miniPlayerAvoidanceShift by animateDpAsState(
        targetValue = if (isPlayerOverlayVisible || uiState.isQueueSheetVisible) 18.dp else 0.dp,
        animationSpec = motion.elasticDpSpring,
        label = "miniPlayerAvoidanceShift"
    )
    val miniPlayerAvoidanceScale by animateFloatAsState(
        targetValue = if (isPlayerOverlayVisible || uiState.isQueueSheetVisible) 0.94f else 1f,
        animationSpec = motion.elasticSpring,
        label = "miniPlayerAvoidanceScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
    ) {
        // 1. Cached root tabs (Home, Search, Library, Me) — lazily composed and kept alive
        Box(modifier = Modifier.fillMaxSize()) {
            RootTabDestinations.forEach { tab ->
                if (tab in visitedTabs) {
                    val isTabActive = tab == activeRootTab
                    val isTabCovered = baseDestination !in RootTabDestinations
                    val tabPadding = if (tab == AppDestination.SEARCH) searchTabBottomPadding else rootTabBottomPadding

                    CachedRootTabContainer(
                        isActive = isTabActive,
                        isBlocked = !isTabActive || isTabCovered || isPlayerOverlayVisible,
                        slideDirection = tabSlideDirection,
                        isIncoming = tab == activeRootTab,
                        wasOutgoing = tab == previousRootTab,
                        motion = motion
                    ) {
                        when (tab) {
                            AppDestination.HOME -> HomeScreen(
                                uiState = uiState,
                                stateHolder = stateHolder,
                                contentPadding = tabPadding
                            )
                            AppDestination.SEARCH -> SearchScreen(
                                uiState = uiState,
                                stateHolder = stateHolder,
                                contentPadding = tabPadding
                            )
                            AppDestination.LIBRARY -> LibraryScreen(
                                uiState = uiState,
                                stateHolder = stateHolder,
                                contentPadding = tabPadding
                            )
                            AppDestination.ME -> MeScreen(
                                uiState = uiState,
                                stateHolder = stateHolder,
                                contentPadding = tabPadding
                            )
                            else -> Unit
                        }
                    }
                }
            }
        }

        // 2. Detail screen overlays above cached root tabs (Playlist & Settings)
        AnimatedVisibility(
            visible = baseDestination == AppDestination.PLAYLIST,
            enter = nonLinearScreenEnter(forward = true, motion = motion),
            exit = nonLinearScreenExit(forward = false, motion = motion),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = null, indication = null, onClick = {})
            ) {
                PlaylistScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = playlistBottomPadding
                )
            }
        }

        AnimatedVisibility(
            visible = baseDestination == AppDestination.SETTINGS,
            enter = nonLinearScreenEnter(forward = true, motion = motion),
            exit = nonLinearScreenExit(forward = false, motion = motion),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = null, indication = null, onClick = {})
            ) {
                SettingsScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = settingsBottomPadding
                )
            }
        }

        // 3. Soft gradient fade behind floating mini-player so scrolled tracks melt cleanly
        AnimatedVisibility(
            visible = showMiniPlayer && !isPlayerOverlayVisible,
            enter = fadeIn(motion.tweenSpec(220, MotionSpecs.EmphasizedDecelerate)),
            exit = fadeOut(motion.tweenSpec(180, MotionSpecs.EmphasizedAccelerate)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val fadeColor = if (baseDestination == AppDestination.PLAYLIST) palette.surface else palette.canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(navInsetsBottom + if (showBottomNav) 136.dp else 88.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.42f to fadeColor.copy(alpha = 0.92f),
                            1.0f to fadeColor
                        )
                    )
            )
        }

        // 4. Floating e3 mini-player with elastic avoidance when nav hides or full player expands
        AnimatedVisibility(
            visible = showMiniPlayer && !isPlayerOverlayVisible && activeSong != null,
            enter = fadeIn(motion.tweenSpec(240, MotionSpecs.EmphasizedDecelerate)) +
                slideInVertically(
                    animationSpec = motion.tweenSpec(320, MotionSpecs.EmphasizedDecelerate),
                    initialOffsetY = { it / 2 }
                ),
            exit = fadeOut(motion.tweenSpec(180, MotionSpecs.EmphasizedAccelerate)) +
                slideOutVertically(
                    animationSpec = motion.tweenSpec(240, MotionSpecs.EmphasizedAccelerate),
                    targetOffsetY = { it / 2 }
                ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 10.dp)
                .padding(bottom = miniPlayerBottomOffset)
        ) {
            if (activeSong != null) {
                FloatingMiniPlayer(
                    song = activeSong,
                    isPlaying = uiState.isPlaying,
                    playbackPositionFlow = stateHolder.playbackPositionSec,
                    onOpenPlayer = { stateHolder.navigateTo(AppDestination.NOW_PLAYING) },
                    onTogglePlayPause = { stateHolder.togglePlayPause() },
                    onNext = { stateHolder.nextTrack() },
                    modifier = Modifier.graphicsLayer {
                        translationY = miniPlayerAvoidanceShift.toPx()
                        scaleX = miniPlayerAvoidanceScale
                        scaleY = miniPlayerAvoidanceScale
                    }
                )
            }
        }

        // 5. 4-tab bottom navigation bar
        AnimatedVisibility(
            visible = showBottomNav && !isPlayerOverlayVisible,
            enter = slideInVertically(
                animationSpec = motion.tweenSpec(300, MotionSpecs.EmphasizedDecelerate),
                initialOffsetY = { it }
            ) + fadeIn(motion.tweenSpec(200)),
            exit = slideOutVertically(
                animationSpec = motion.tweenSpec(220, MotionSpecs.EmphasizedAccelerate),
                targetOffsetY = { it }
            ) + fadeOut(motion.tweenSpec(150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            BottomNavBar(
                currentDestination = baseDestination,
                onSelectDestination = { destination -> stateHolder.navigateTo(destination) }
            )
        }

        // 6. Full-screen Now Playing / Lyrics sheet expansion
        AnimatedVisibility(
            visible = isPlayerOverlayVisible,
            enter = elasticSheetEnter(motion),
            exit = elasticSheetExit(motion),
            modifier = Modifier.fillMaxSize()
        ) {
            val playerDestination = if (uiState.currentDestination == AppDestination.LYRICS) {
                AppDestination.LYRICS
            } else {
                AppDestination.NOW_PLAYING
            }
            AnimatedContent(
                targetState = playerDestination,
                transitionSpec = {
                    val forward = targetState == AppDestination.LYRICS
                    if (uiState.lyricsEnterStyle == LyricsEnterStyle.VERTICAL) {
                        nonLinearVerticalEnter(forward = forward, motion = motion)
                            .togetherWith(nonLinearVerticalExit(forward = forward, motion = motion))
                    } else {
                        nonLinearScreenEnter(forward = forward, motion = motion)
                            .togetherWith(nonLinearScreenExit(forward = forward, motion = motion))
                    }
                },
                label = "playerOverlayTransition"
            ) { target ->
                when (target) {
                    AppDestination.LYRICS -> LyricsScreen(
                        uiState = uiState,
                        stateHolder = stateHolder
                    )
                    else -> NowPlayingScreen(
                        uiState = uiState,
                        stateHolder = stateHolder
                    )
                }
            }
        }

        // 7. Queue modal sheet (manages AnimatedVisibility(uiState.isQueueSheetVisible) internally)
        QueueSheet(
            uiState = uiState,
            stateHolder = stateHolder
        )
    }
}

/**
 * Keeps a visited root tab mounted in memory while skipping placement/draw/hit-testing once
 * its animated alpha settles to 0f, eliminating tab-switch recomposition spikes and scroll resets.
 */
@Composable
private fun CachedRootTabContainer(
    isActive: Boolean,
    isBlocked: Boolean,
    slideDirection: Int,
    isIncoming: Boolean,
    wasOutgoing: Boolean,
    motion: MotionConfig,
    content: @Composable () -> Unit
) {
    val tabAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = motion.tweenSpec(
            baseMs = if (isActive) 120 else 80,
            easing = if (isActive) MotionSpecs.EmphasizedDecelerate else MotionSpecs.EmphasizedAccelerate
        ),
        label = "cachedTabAlpha"
    )
    val tabScale by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.99f,
        animationSpec = motion.tweenSpec(130, MotionSpecs.EmphasizedEasing),
        label = "cachedTabScale"
    )
    val targetShiftDp = when {
        isIncoming && isActive -> 0.dp
        wasOutgoing && !isActive -> (-14 * slideDirection).dp
        else -> (14 * slideDirection).dp
    }
    val tabShiftDp by animateDpAsState(
        targetValue = targetShiftDp,
        animationSpec = motion.tweenSpec(130, MotionSpecs.EmphasizedEasing),
        label = "cachedTabShift"
    )

    val pointerGuard = if (isBlocked) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isActive) 1f else 0f)
            .then(pointerGuard)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (tabAlpha > 0.005f) {
                        placeable.placeRelativeWithLayer(0, 0) {
                            alpha = tabAlpha
                            scaleX = tabScale
                            scaleY = tabScale
                            translationX = tabShiftDp.toPx()
                        }
                    }
                }
            }
    ) {
        content()
    }
}

private fun destinationOrder(destination: AppDestination): Int = when (destination) {
    AppDestination.HOME -> 0
    AppDestination.SEARCH -> 1
    AppDestination.LIBRARY -> 2
    AppDestination.ME -> 3
    AppDestination.PLAYLIST -> 4
    AppDestination.SETTINGS -> 5
    AppDestination.NOW_PLAYING -> 6
    AppDestination.LYRICS -> 7
}
