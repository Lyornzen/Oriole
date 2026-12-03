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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.ArtistPickerSheet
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
 * Pure white surface playlist / artist / album detail screen with whole-playlist queue
 * operations, playlist-level download & favourite, and row-level options menu.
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
    val strings = LocalAppStrings.current
    val playlistTracks = uiState.activePlaylistSongs
    var menuExpanded by remember { mutableStateOf(false) }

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
    val isThisPlaylistLoaded = remember(playlistTracks, uiState.songs, activeTrackIndex) {
        playlistTracks.isNotEmpty() &&
            activeTrackIndex != null &&
            uiState.songs.size == playlistTracks.size &&
            uiState.songs.firstOrNull()?.id == playlistTracks.firstOrNull()?.id
    }
    val isPlaylistPlaying = isThisPlaylistLoaded && uiState.isPlaying

    val playlistLikeKey = (uiState.selectedPlaylistId ?: uiState.selectedPlaylistTitle).trim()
    val isPlaylistLiked = uiState.isCurrentPlaylistLiked
    val isPlaylistDownloaded = uiState.isCurrentPlaylistDownloaded

    val overlineText = when (uiState.selectedPlaylistOverline.uppercase()) {
        "ARTIST" -> strings.artistOverline
        "ALBUM" -> strings.albumOverline
        "" -> strings.cloudPlaylistOverline
        else -> uiState.selectedPlaylistOverline
    }

    val likeColor by animateColorAsState(
        targetValue = if (isPlaylistLiked) palette.accent else palette.inkSecondary,
        animationSpec = motion.tweenSpec(200),
        label = "playlistLikeColor"
    )
    var artistPickerSong by remember { mutableStateOf<Song?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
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
                    contentDescription = null,
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(
                            pressScale = 0.90f,
                            onClick = { menuExpanded = true }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.surface
                ) {
                    DropdownMenuItem(
                        text = { Text(strings.playAll, fontSize = 13.5.sp, color = palette.inkPrimary) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        enabled = playlistTracks.isNotEmpty(),
                        onClick = {
                            menuExpanded = false
                            stateHolder.playPlaylistAll()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.shuffleAll, fontSize = 13.5.sp, color = palette.inkPrimary) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        enabled = playlistTracks.isNotEmpty(),
                        onClick = {
                            menuExpanded = false
                            stateHolder.playPlaylistShuffled()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isPlaylistDownloaded) strings.downloaded else strings.downloadPlaylist,
                                fontSize = 13.5.sp,
                                color = palette.inkPrimary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isPlaylistDownloaded) Icons.Rounded.Check else Icons.Rounded.Download,
                                contentDescription = null,
                                tint = if (isPlaylistDownloaded) palette.accent else palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        enabled = playlistTracks.isNotEmpty() && !uiState.isDownloadingPlaylist,
                        onClick = {
                            menuExpanded = false
                            stateHolder.downloadPlaylist()
                        }
                    )
                    if (playlistLikeKey.isNotBlank()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isPlaylistLiked) strings.unlikePlaylist else strings.likePlaylist,
                                    fontSize = 13.5.sp,
                                    color = palette.inkPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isPlaylistLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (isPlaylistLiked) palette.accent else palette.inkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                stateHolder.toggleLikePlaylist(playlistLikeKey)
                            }
                        )
                    }
                }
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
                        coverUrl = heroCoverUrl,
                        maxSizePx = 1024
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = overlineText.uppercase(),
                            style = CrTextStyles.Overline,
                            color = palette.inkSubtle
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uiState.selectedPlaylistTitle.ifBlank { strings.playlists },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp,
                            letterSpacing = (-0.4).sp,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val metaLabel = when {
                            uiState.isLoadingPlaylist -> strings.loadingTracks
                            totalDurationLabel != null -> "${playlistTracks.size} ${strings.songs} · $totalDurationLabel"
                            else -> "${playlistTracks.size} ${strings.songs}"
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
                                    if (isThisPlaylistLoaded) {
                                        stateHolder.togglePlayPause()
                                    } else {
                                        stateHolder.playPlaylistAll()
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
                            text = if (isPlaylistPlaying) strings.pause else strings.playAll,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.surface
                        )
                    }

                    PlaylistSquareActionButton(
                        enabled = playlistTracks.isNotEmpty(),
                        onClick = { stateHolder.playPlaylistShuffled() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = strings.shuffleAll,
                            tint = if (uiState.shuffleEnabled) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    PlaylistSquareActionButton(
                        enabled = playlistTracks.isNotEmpty() && !uiState.isDownloadingPlaylist,
                        onClick = { stateHolder.downloadPlaylist() }
                    ) {
                        when {
                            uiState.isDownloadingPlaylist -> {
                                CircularProgressIndicator(
                                    strokeWidth = 1.8.dp,
                                    color = palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            isPlaylistDownloaded -> {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = strings.downloaded,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            else -> {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = strings.downloadPlaylist,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    PlaylistSquareActionButton(
                        enabled = playlistLikeKey.isNotBlank(),
                        onClick = { stateHolder.toggleLikePlaylist(playlistLikeKey) },
                        modifier = Modifier.elasticScale(
                            active = isPlaylistLiked,
                            activeScale = 1.04f,
                            inactiveScale = 1.0f
                        )
                    ) {
                        Icon(
                            imageVector = if (isPlaylistLiked) {
                                Icons.Rounded.Favorite
                            } else {
                                Icons.Rounded.FavoriteBorder
                            },
                            contentDescription = if (isPlaylistLiked) strings.unlikePlaylist else strings.likePlaylist,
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
                        text = if (uiState.isLoadingPlaylist) strings.loadingTracks else "${playlistTracks.size} ${strings.songs}",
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
                            text = strings.songs,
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
                                text = strings.loadingTracks,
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
                                text = strings.noTracksInList,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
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
                            isLiked = song.id in uiState.likedSongIds,
                            onPlayNext = { stateHolder.addToQueueNext(song) },
                            onAddToQueue = { stateHolder.appendToQueue(song) },
                            onToggleLike = { stateHolder.toggleLikeSong(song.id) },
                            onGoToArtist = {
                                val resolved = song.resolvedArtists()
                                if (resolved.size > 1) {
                                    artistPickerSong = song
                                } else {
                                    val target = resolved.first()
                                    stateHolder.openArtist(
                                        artistId = target.id.ifBlank { target.name },
                                        artistName = target.name,
                                        coverUrl = null,
                                        source = song.source
                                    )
                                }
                            },
                            onGoToAlbum = {
                                stateHolder.openAlbum(
                                    albumId = song.albumId ?: song.album,
                                    albumTitle = song.album,
                                    coverUrl = null,
                                    source = song.source
                                )
                            },
                            onClick = { stateHolder.playFromList(playlistTracks, index) }
                        )
                    }
                }
            }
        }
    }

        val pickerSong = artistPickerSong
        ArtistPickerSheet(
            visible = pickerSong != null,
            artists = pickerSong?.resolvedArtists().orEmpty(),
            source = pickerSong?.source ?: SourceType.NETEASE,
            onSelectArtist = { artist ->
                val targetSource = pickerSong?.source ?: SourceType.NETEASE
                stateHolder.openArtist(
                    artistId = artist.id.ifBlank { artist.name },
                    artistName = artist.name,
                    coverUrl = null,
                    source = targetSource
                )
            },
            onDismiss = { artistPickerSong = null }
        )
    }
}

@Composable
private fun PlaylistSquareActionButton(
    enabled: Boolean = true,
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
            .elasticClickable(enabled = enabled, pressScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
