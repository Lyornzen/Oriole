package com.oriole.app.ui.screens.playlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SourceType
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.SongRow
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticScale
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow

/**
 * Pure white surface playlist detail screen backed exclusively by `uiState.activePlaylistSongs`
 * where the playing track lifts with an e2 shadow and parts adjacent rows via active avoidance.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val playlistTracks = uiState.activePlaylistSongs
    val totalDurationLabel = remember(playlistTracks) {
        val totalSec = playlistTracks.sumOf { it.durationSec }
        if (totalSec <= 0) {
            null
        } else {
            val mins = totalSec / 60
            val hours = mins / 60
            val remMins = mins % 60
            if (hours > 0) "${hours}h ${remMins}m" else "${mins}m"
        }
    }
    val sources = remember(playlistTracks) {
        playlistTracks.map { it.source }.distinct().ifEmpty { listOf(SourceType.NETEASE) }
    }
    val heroCoverIndex = playlistTracks.firstOrNull()?.coverIndex ?: 0
    val heroCoverUrl = uiState.selectedPlaylistCoverUrl ?: playlistTracks.firstOrNull()?.coverUrl
    val activeTrackIndex = remember(playlistTracks, uiState.currentSong?.id) {
        val curId = uiState.currentSong?.id ?: return@remember null
        playlistTracks.indexOfFirst { it.id == curId }.takeIf { it >= 0 }
    }
    val isPlaylistPlaying = activeTrackIndex != null && uiState.isPlaying

    val likeColor by animateColorAsState(
        targetValue = if (uiState.isCurrentLiked) palette.accent else palette.inkSecondary,
        animationSpec = motion.tweenSpec(200),
        label = "playlistLikeColor"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.surface)
            .statusBarsPadding()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CrShapes.sm)
                    .elasticClickable(
                        pressScale = 0.90f,
                        onClick = { stateHolder.navigateBack() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CrShapes.sm)
                    .elasticClickable(pressScale = 0.90f, onClick = {}),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            )
        ) {
            item(key = "pl_hero", contentType = "playlist_hero") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    CoverArt(
                        coverIndex = heroCoverIndex,
                        size = 128.dp,
                        shape = CrShapes.md,
                        elevation = CrElevationLevel.E3,
                        coverUrl = heroCoverUrl
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CLOUD PLAYLIST",
                            style = CrTextStyles.Overline,
                            color = palette.inkSubtle
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uiState.selectedPlaylistTitle.ifBlank { "Playlist" },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp,
                            letterSpacing = (-0.4).sp,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val metaLabel = when {
                            uiState.isLoadingPlaylist -> "Loading tracks…"
                            totalDurationLabel != null -> "${playlistTracks.size} songs · $totalDurationLabel"
                            else -> "${playlistTracks.size} songs"
                        }
                        Text(
                            text = metaLabel,
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "pl_sources", contentType = "playlist_sources") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sources.forEach { src ->
                        SourceBadge(source = src)
                    }
                }
            }

            item(key = "pl_actions", contentType = "playlist_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .crShadow(CrElevationLevel.E2, CrShapes.sm)
                            .clip(CrShapes.sm)
                            .background(palette.inkPrimary)
                            .elasticClickable(
                                enabled = playlistTracks.isNotEmpty(),
                                pressScale = 0.96f,
                                onClick = {
                                    if (activeTrackIndex != null) {
                                        stateHolder.togglePlayPause()
                                    } else {
                                        playlistTracks.firstOrNull()?.let { stateHolder.playSong(it) }
                                    }
                                }
                            ),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.surface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (isPlaylistPlaying) "Pause" else "Play all",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.surface
                        )
                    }

                    PlaylistSquareActionButton(
                        onClick = { stateHolder.toggleShuffle() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (uiState.shuffleEnabled) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    PlaylistSquareActionButton(
                        onClick = {}
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    PlaylistSquareActionButton(
                        onClick = { stateHolder.toggleLikeCurrent() },
                        modifier = Modifier.elasticScale(
                            active = uiState.isCurrentLiked,
                            activeScale = 1.04f,
                            inactiveScale = 1.0f
                        )
                    ) {
                        Icon(
                            imageVector = if (uiState.isCurrentLiked) {
                                Icons.Rounded.Favorite
                            } else {
                                Icons.Rounded.FavoriteBorder
                            },
                            contentDescription = "Like track",
                            tint = likeColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            item(key = "pl_list_header", contentType = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uiState.isLoadingPlaylist) "Loading tracks…" else "${playlistTracks.size} songs",
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sort,
                            contentDescription = null,
                            tint = palette.inkMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Track order",
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            when {
                uiState.isLoadingPlaylist && playlistTracks.isEmpty() -> {
                    item(key = "pl_loading", contentType = "loading_state") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = palette.inkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Fetching playlist tracks from NetEase…",
                                style = CrTextStyles.Body,
                                color = palette.inkMuted
                            )
                        }
                    }
                }

                playlistTracks.isEmpty() -> {
                    item(key = "pl_empty", contentType = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp)
                                .clip(CrShapes.md)
                                .background(palette.canvas)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "No tracks loaded",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "Open a NetEase playlist or chart to stream its tracks.",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                    }
                }

                else -> {
                    itemsIndexed(
                        items = playlistTracks,
                        key = { _, song -> song.id },
                        contentType = { _, _ -> "playlist_song_row" }
                    ) { index, song ->
                        val isCurrent = song.id == uiState.currentSong?.id
                        SongRow(
                            song = song,
                            isCurrent = isCurrent,
                            isPlaying = uiState.isPlaying,
                            trackNumber = index + 1,
                            showDuration = true,
                            showAlbumInSubtitle = false,
                            liftWhenCurrent = true,
                            avoidanceIndex = index,
                            activeAvoidanceIndex = activeTrackIndex,
                            onClick = { stateHolder.playSong(song) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistSquareActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = CrTheme.palette
    Box(
        modifier = modifier
            .size(40.dp)
            .crShadow(CrElevationLevel.E1, CrShapes.sm)
            .clip(CrShapes.sm)
            .background(palette.surface)
            .elasticClickable(pressScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
