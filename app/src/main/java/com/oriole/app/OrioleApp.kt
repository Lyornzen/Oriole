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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LyricsEnterStyle
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.ui.components.BottomNavBar
import com.oriole.app.ui.components.FloatingMiniPlayer
import com.oriole.app.ui.motion.LocalMotionConfig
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

/**
 * Root navigation shell wiring all 9 Oriole screens with non-linear directional
 * transitions, floating mini-player active avoidance, and elastic NowPlaying/Queue expansion.
 *
 * Does NOT collect [PlayerStateHolder.playbackPositionSec] at the root, keeping 4 Hz playback
 * ticks isolated to tiny progress-bar / lyric leaf composables.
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

    // Remember the underlying base screen so opening NowPlaying/Lyrics preserves context behind the sheet.
    var lastBaseDestination by remember { mutableStateOf(AppDestination.HOME) }
    val currentDest = uiState.currentDestination
    if (!isPlayerOverlayVisible) {
        lastBaseDestination = currentDest
    }
    val baseDestination = if (isPlayerOverlayVisible) lastBaseDestination else currentDest

    val showBottomNav = baseDestination == AppDestination.HOME ||
        baseDestination == AppDestination.SEARCH ||
        baseDestination == AppDestination.LIBRARY ||
        baseDestination == AppDestination.ME

    val showMiniPlayer = baseDestination == AppDestination.HOME ||
        baseDestination == AppDestination.LIBRARY ||
        baseDestination == AppDestination.ME ||
        baseDestination == AppDestination.PLAYLIST

    // Intercept system back to unwind QueueSheet -> Lyrics -> NowPlaying -> Library sub-view -> Home.
    BackHandler(
        enabled = uiState.isQueueSheetVisible ||
            uiState.currentDestination != AppDestination.HOME ||
            uiState.librarySubView != null
    ) {
        stateHolder.navigateBack()
    }

    val navInsetsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val screenBottomPadding = when {
        showBottomNav && showMiniPlayer -> navInsetsBottom + 132.dp
        showBottomNav -> navInsetsBottom + 64.dp
        showMiniPlayer -> navInsetsBottom + 76.dp
        else -> navInsetsBottom
    }
    val screenContentPadding = PaddingValues(bottom = screenBottomPadding)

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
        // 1. Primary screen layer with non-linear directional transitions
        AnimatedContent(
            targetState = baseDestination,
            transitionSpec = {
                val forward = destinationOrder(targetState) >= destinationOrder(initialState)
                nonLinearScreenEnter(forward = forward, motion = motion)
                    .togetherWith(nonLinearScreenExit(forward = forward, motion = motion))
            },
            label = "baseScreenTransition"
        ) { destination ->
            when (destination) {
                AppDestination.HOME -> HomeScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.SEARCH -> SearchScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.LIBRARY -> LibraryScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.ME -> MeScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.PLAYLIST -> PlaylistScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.SETTINGS -> SettingsScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
                AppDestination.NOW_PLAYING,
                AppDestination.LYRICS -> HomeScreen(
                    uiState = uiState,
                    stateHolder = stateHolder,
                    contentPadding = screenContentPadding
                )
            }
        }

        // 2. Soft gradient fade behind floating mini-player so scrolled tracks melt cleanly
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

        // 3. Floating e3 mini-player with elastic avoidance when nav hides or full player expands
        AnimatedVisibility(
            visible = showMiniPlayer && !isPlayerOverlayVisible,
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
            FloatingMiniPlayer(
                song = uiState.currentSong,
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

        // 4. 4-tab bottom navigation bar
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

        // 5. Full-screen Now Playing / Lyrics sheet expansion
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

        // 6. Queue modal sheet (manages AnimatedVisibility(uiState.isQueueSheetVisible) internally)
        QueueSheet(
            uiState = uiState,
            stateHolder = stateHolder
        )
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
