package com.oriole.app.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.ChineseStrings
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.QueueTab
import com.oriole.app.data.Song
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.CrSwitch
import com.oriole.app.ui.components.QualityTag
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.motion.reflowContentTransform
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow
import kotlin.math.roundToInt

/**
 * Elevated `e4` modal Queue / History bottom sheet over a dim scrim with non-linear elastic
 * enter/exit transitions, spring-segmented switcher, lifted Now Playing row, animated list
 * reflow (`animateItem`), remote cover loading, clean empty states, and `Autoplay similar` toggle.
 */
@Composable
fun QueueSheet(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val isZh = strings.navHome == ChineseStrings.navHome
    var dragOffsetPx by remember(uiState.isQueueSheetVisible) { mutableFloatStateOf(0f) }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = uiState.isQueueSheetVisible,
            enter = fadeIn(motion.tweenSpec(240, MotionSpecs.EmphasizedDecelerate)),
            exit = fadeOut(motion.tweenSpec(200, MotionSpecs.EmphasizedAccelerate)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CrColors.ScrimDark)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { stateHolder.closeQueueSheet() }
                    )
            )
        }

        AnimatedVisibility(
            visible = uiState.isQueueSheetVisible,
            enter = elasticSheetEnter(motion),
            exit = elasticSheetExit(motion),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val density = LocalDensity.current
            val dismissThresholdPx = with(density) { 120.dp.toPx() }
            val currentSong = uiState.currentSong

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.74f)
                    .offset { IntOffset(0, dragOffsetPx.roundToInt().coerceAtLeast(0)) }
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                // Drag handle + header (supports vertical swipe down to dismiss)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetPx > dismissThresholdPx) {
                                        stateHolder.closeQueueSheet()
                                    }
                                    dragOffsetPx = 0f
                                },
                                onDragCancel = { dragOffsetPx = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                }
                            )
                        }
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
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.inkPlaceholder)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.upNext,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (uiState.selectedPlaylistTitle.isNotBlank()) {
                                    if (isZh) {
                                        "${uiState.selectedPlaylistTitle} · 共 ${uiState.songs.size} 首"
                                    } else {
                                        "${uiState.selectedPlaylistTitle} · ${uiState.songs.size} tracks"
                                    }
                                } else {
                                    if (isZh) {
                                        "队列共 ${uiState.songs.size} 首"
                                    } else {
                                        "${uiState.songs.size} tracks in queue"
                                    }
                                },
                                fontSize = 12.sp,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CrShapes.sm)
                                    .elasticClickable(role = Role.Button) { stateHolder.toggleShuffle() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = if (isZh) "随机播放" else "Shuffle",
                                    tint = if (uiState.shuffleEnabled) palette.accent else palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CrShapes.sm)
                                    .elasticClickable(role = Role.Button) { stateHolder.toggleRepeat() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = if (isZh) "循环播放" else "Repeat",
                                    tint = if (uiState.repeatEnabled) palette.accent else palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(CrShapes.xs)
                                    .elasticClickable(role = Role.Button) {
                                        stateHolder.closeQueueSheet()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.doneAction,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkSecondary
                                )
                            }
                        }
                    }
                }

                // Spring segmented Queue / History switcher
                QueueSegmentedSwitcher(
                    selectedTab = uiState.queueTab,
                    queueLabel = strings.queueTab,
                    historyLabel = strings.historyTab,
                    onSelectTab = { stateHolder.setQueueTab(it) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                if (currentSong != null) {
                    Text(
                        text = strings.nowPlaying.uppercase(),
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                    )

                    // Lifted Now playing row
                    QueueSongRow(
                        song = currentSong,
                        isCurrentPlaying = true,
                        isAudioPlaying = uiState.isPlaying,
                        lifted = true,
                        showGrip = false,
                        isLiked = currentSong.id in uiState.likedSongIds,
                        onToggleLike = { stateHolder.toggleLikeSong(currentSong.id) },
                        onPlayNext = { stateHolder.addToQueueNext(currentSong) },
                        onGoToArtist = {
                            stateHolder.closeQueueSheet()
                            stateHolder.openArtist(
                                artistId = currentSong.artistId.orEmpty(),
                                artistName = currentSong.artist,
                                coverUrl = null,
                                source = currentSong.source
                            )
                        },
                        onGoToAlbum = {
                            stateHolder.closeQueueSheet()
                            stateHolder.openAlbum(
                                albumId = currentSong.albumId.orEmpty(),
                                albumTitle = currentSong.album,
                                coverUrl = null,
                                source = currentSong.source
                            )
                        },
                        onClick = { stateHolder.togglePlayPause() }
                    )
                }

                val isQueueTab = uiState.queueTab == QueueTab.QUEUE
                val indices = remember(isQueueTab, uiState.currentSongIndex, uiState.songs.size) {
                    if (isQueueTab) {
                        if (uiState.songs.isEmpty() || uiState.currentSongIndex !in uiState.songs.indices) {
                            emptyList()
                        } else {
                            val count = minOf(50, (uiState.songs.size - 1).coerceAtLeast(0))
                            List(count) { offset -> (uiState.currentSongIndex + 1 + offset) % uiState.songs.size }
                        }
                    } else {
                        uiState.historySongIndices
                    }
                }

                AnimatedContent(
                    targetState = isQueueTab to indices.size,
                    transitionSpec = { reflowContentTransform(motion) },
                    label = "queueSectionHeader"
                ) { (queueActive, count) ->
                    Text(
                        text = if (queueActive) {
                            if (isZh) "即将播放 · $count 首" else "NEXT · $count SONGS"
                        } else {
                            if (isZh) "最近播放" else "RECENTLY PLAYED"
                        },
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
                    )
                }

                // Animated queue / history list with clean empty fallback
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (indices.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isQueueTab) {
                                    strings.queueEmpty
                                } else {
                                    strings.noRecentTracks
                                },
                                fontSize = 13.sp,
                                color = palette.inkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = indices,
                                key = { _, songIdx ->
                                    val s = uiState.songs[songIdx]
                                    "${uiState.queueTab.name}_${s.id}"
                                },
                                contentType = { _, _ -> "queue_song" }
                            ) { listIndex, songIdx ->
                                val itemSong = uiState.songs[songIdx]
                                val interactionSource = remember { MutableInteractionSource() }
                                val isPressed by interactionSource.collectIsPressedAsState()
                                val activePressIdx = if (isPressed) listIndex else null

                                QueueSongRow(
                                    song = itemSong,
                                    isCurrentPlaying = false,
                                    isAudioPlaying = uiState.isPlaying,
                                    lifted = false,
                                    showGrip = isQueueTab,
                                    isLiked = itemSong.id in uiState.likedSongIds,
                                    onToggleLike = { stateHolder.toggleLikeSong(itemSong.id) },
                                    onPlayNext = { stateHolder.addToQueueNext(itemSong) },
                                    onGoToArtist = {
                                        stateHolder.closeQueueSheet()
                                        stateHolder.openArtist(
                                            artistId = itemSong.artistId.orEmpty(),
                                            artistName = itemSong.artist,
                                            coverUrl = null,
                                            source = itemSong.source
                                        )
                                    },
                                    onGoToAlbum = {
                                        stateHolder.closeQueueSheet()
                                        stateHolder.openAlbum(
                                            albumId = itemSong.albumId.orEmpty(),
                                            albumTitle = itemSong.album,
                                            coverUrl = null,
                                            source = itemSong.source
                                        )
                                    },
                                    interactionSource = interactionSource,
                                    onClick = { stateHolder.playSong(songIdx) },
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = motion.tweenSpec(220, MotionSpecs.EmphasizedDecelerate),
                                            placementSpec = motion.placementSpring,
                                            fadeOutSpec = motion.tweenSpec(180, MotionSpecs.EmphasizedAccelerate)
                                        )
                                        .activeAvoidance(
                                            index = listIndex,
                                            activeIndex = activePressIdx,
                                            axis = AvoidanceAxis.Vertical,
                                            maxShiftDp = 4.dp,
                                            falloff = 0.55f
                                        )
                                )
                            }
                        }
                    }
                }

                // Autoplay similar toggle footer
                HorizontalDivider(color = palette.line, thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .elasticClickable(pressScale = 0.98f, role = Role.Switch) {
                            stateHolder.updateSettings { copy(autoplaySimilar = !autoplaySimilar) }
                        }
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.autoplaySimilar,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.autoplaySimilarSub,
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }

                    CrSwitch(
                        checked = uiState.settings.autoplaySimilar,
                        onCheckedChange = {
                            stateHolder.updateSettings { copy(autoplaySimilar = !autoplaySimilar) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueSegmentedSwitcher(
    selectedTab: QueueTab,
    queueLabel: String,
    historyLabel: String,
    onSelectTab: (QueueTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val tabs = QueueTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(CrShapes.sm)
            .background(palette.canvas)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / tabs.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = motion.elasticDpSpring,
            label = "queueSegIndicator"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .height(30.dp)
                .crShadow(CrElevationLevel.E1, CrShapes.xs)
                .clip(CrShapes.xs)
                .background(palette.surface)
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val label = if (tab == QueueTab.QUEUE) queueLabel else historyLabel
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(CrShapes.xs)
                        .elasticClickable(pressScale = 0.96f, role = Role.Tab) {
                            onSelectTab(tab)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) palette.inkPrimary else palette.inkMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueSongRow(
    song: Song,
    isCurrentPlaying: Boolean,
    isAudioPlaying: Boolean,
    lifted: Boolean,
    showGrip: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLiked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onGoToAlbum: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() }
) {
    val palette = CrTheme.palette
    val strings = LocalAppStrings.current
    var showMenu by remember { mutableStateOf(false) }

    val rowContainerModifier = if (lifted) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .crShadow(CrElevationLevel.E2, CrShapes.md)
            .clip(CrShapes.md)
            .background(palette.surface)
            .elasticClickable(
                interactionSource = interactionSource,
                pressScale = 0.98f,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)
    } else {
        modifier
            .fillMaxWidth()
            .elasticClickable(
                interactionSource = interactionSource,
                pressScale = 0.985f,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    }

    Row(
        modifier = rowContainerModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CoverArt(
            coverIndex = song.coverIndex,
            size = 44.dp,
            shape = CrShapes.xs,
            isPlayingOverlay = isCurrentPlaying,
            isPlaying = isAudioPlaying,
            coverUrl = song.coverUrl
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = CrTextStyles.Body,
                color = if (isCurrentPlaying) palette.accent else palette.inkPrimary,
                maxLines = 1,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QualityTag(quality = song.quality)
                SourceBadge(source = song.source)
                Text(
                    text = "${song.artist} · ${song.album}",
                    fontSize = 12.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showGrip) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center
            ) {
                DragGripIcon(
                    color = palette.inkPlaceholder,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Box {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CrShapes.xs)
                        .elasticClickable(role = Role.Button) { showMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = strings.upNext,
                        tint = palette.inkSubtle,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = palette.surface
                ) {
                    if (onPlayNext != null && !isCurrentPlaying) {
                        DropdownMenuItem(
                            text = { Text(strings.playNext, color = palette.inkPrimary) },
                            onClick = {
                                showMenu = false
                                onPlayNext()
                            }
                        )
                    }
                    if (onToggleLike != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isLiked) strings.unlikeSong else strings.likeSong,
                                    color = palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMenu = false
                                onToggleLike()
                            }
                        )
                    }
                    if (onGoToArtist != null) {
                        DropdownMenuItem(
                            text = { Text(strings.goToArtist, color = palette.inkPrimary) },
                            onClick = {
                                showMenu = false
                                onGoToArtist()
                            }
                        )
                    }
                    if (onGoToAlbum != null && song.album.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text(strings.goToAlbum, color = palette.inkPrimary) },
                            onClick = {
                                showMenu = false
                                onGoToAlbum()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Six-dot drag handle visual matching `P.grip` in `prototype/index.html`.
 */
@Composable
private fun DragGripIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val r = 1.4.dp.toPx()
        val xLeft = size.width * 0.375f
        val xRight = size.width * 0.625f
        val ys = listOf(0.25f, 0.50f, 0.75f)
        ys.forEach { yf ->
            val y = size.height * yf
            drawCircle(color = color, radius = r, center = Offset(xLeft, y))
            drawCircle(color = color, radius = r, center = Offset(xRight, y))
        }
    }
}
