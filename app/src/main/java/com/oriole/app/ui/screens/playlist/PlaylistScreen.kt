package com.oriole.app.ui.screens.playlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.Album
import com.oriole.app.data.ArtistAlbumSort
import com.oriole.app.data.ArtistSongSort
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import com.oriole.app.data.sortArtistAlbums
import com.oriole.app.data.sortArtistSongs
import com.oriole.app.ui.components.ArtistPickerSheet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

    val isNetEaseArtistPage = uiState.selectedPlaylistOverline.equals("ARTIST", ignoreCase = true) &&
        (uiState.selectedPlaylistSource == SourceType.NETEASE ||
            uiState.selectedPlaylistSource == SourceType.QQMUSIC ||
            uiState.activeArtistAlbums.isNotEmpty() ||
            uiState.selectedPlaylistId?.contains("netease_artist_") == true ||
            uiState.selectedPlaylistId?.contains("qq_artist_") == true)
    var selectedArtistTab by remember(uiState.selectedPlaylistId) { mutableIntStateOf(0) }
    var songSort by remember(uiState.selectedPlaylistId) { mutableStateOf(ArtistSongSort.POPULAR) }
    var albumSort by remember(uiState.selectedPlaylistId) { mutableStateOf(ArtistAlbumSort.NEWEST) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val displayedTracks = remember(playlistTracks, isNetEaseArtistPage, songSort) {
        if (isNetEaseArtistPage) sortArtistSongs(playlistTracks, songSort) else playlistTracks
    }
    val displayedAlbums = remember(uiState.activeArtistAlbums, albumSort) {
        sortArtistAlbums(uiState.activeArtistAlbums, albumSort)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(
        listState,
        uiState.selectedPlaylistId,
        uiState.hasMorePlaylistTracks,
        uiState.isLoadingMorePlaylist
    ) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layoutInfo.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (uiState.hasMorePlaylistTracks &&
                !uiState.isLoadingMorePlaylist &&
                totalItems > 0 &&
                lastVisible >= totalItems - 6
            ) {
                stateHolder.loadMorePlaylistTracks()
            }
        }
    }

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
                    shape = CrShapes.md,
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
            state = listState,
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

            if (isNetEaseArtistPage) {
                item(key = "pl_artist_tabs", contentType = "artist_tab_switcher") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val tabs = listOf(
                            0 to "${strings.hotSongs} (${playlistTracks.size})",
                            1 to "${strings.albums} (${uiState.activeArtistAlbums.size})"
                        )
                        tabs.forEach { (tabIndex, label) ->
                            val selected = selectedArtistTab == tabIndex
                            Box(
                                modifier = Modifier
                                    .clip(CrShapes.sm)
                                    .background(if (selected) palette.inkPrimary else palette.canvas)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) palette.inkPrimary else palette.line,
                                        shape = CrShapes.sm
                                    )
                                    .elasticClickable(
                                        pressScale = 0.95f,
                                        onClick = {
                                            selectedArtistTab = tabIndex
                                            sortMenuExpanded = false
                                        }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) palette.surface else palette.inkSecondary
                                )
                            }
                        }
                    }
                }
            }

            item(key = "pl_list_header", contentType = "section_header") {
                val countLabel = when {
                    uiState.isLoadingPlaylist -> strings.loadingTracks
                    isNetEaseArtistPage && selectedArtistTab == 1 -> "${displayedAlbums.size} ${strings.albums}"
                    !isNetEaseArtistPage && uiState.activePlaylistTotalCount != null ->
                        "${uiState.activePlaylistTotalCount} ${strings.songs}"
                    else -> "${displayedTracks.size} ${strings.songs}"
                }
                val sortLabel = when {
                    isNetEaseArtistPage && selectedArtistTab == 1 -> when (albumSort) {
                        ArtistAlbumSort.NEWEST -> strings.sortNewest
                        ArtistAlbumSort.OLDEST -> strings.sortOldest
                        ArtistAlbumSort.TRACK_COUNT -> strings.sortTrackCount
                        ArtistAlbumSort.TITLE -> strings.sortByTitle
                    }
                    isNetEaseArtistPage -> when (songSort) {
                        ArtistSongSort.POPULAR -> strings.sortByDefault
                        ArtistSongSort.BY_ALBUM -> strings.sortByAlbum
                        ArtistSongSort.TITLE -> strings.sortByTitle
                    }
                    else -> strings.songs
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = countLabel,
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
                    )
                    if (isNetEaseArtistPage) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(CrShapes.xs)
                                    .background(palette.canvas)
                                    .elasticClickable(
                                        pressScale = 0.95f,
                                        onClick = { sortMenuExpanded = true }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = sortLabel,
                                    fontSize = 12.sp,
                                    color = palette.inkPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                shape = CrShapes.md,
                                containerColor = palette.surface
                            ) {
                                if (selectedArtistTab == 1) {
                                    val albumOptions = listOf(
                                        ArtistAlbumSort.NEWEST to strings.sortNewest,
                                        ArtistAlbumSort.OLDEST to strings.sortOldest,
                                        ArtistAlbumSort.TRACK_COUNT to strings.sortTrackCount,
                                        ArtistAlbumSort.TITLE to strings.sortByTitle
                                    )
                                    albumOptions.forEach { (option, title) ->
                                        val isSelected = albumSort == option
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = title,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isSelected) palette.accent else palette.inkPrimary
                                                )
                                            },
                                            trailingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = palette.accent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            onClick = {
                                                albumSort = option
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                } else {
                                    val songOptions = listOf(
                                        ArtistSongSort.POPULAR to strings.sortByDefault,
                                        ArtistSongSort.BY_ALBUM to strings.sortByAlbum,
                                        ArtistSongSort.TITLE to strings.sortByTitle
                                    )
                                    songOptions.forEach { (option, title) ->
                                        val isSelected = songSort == option
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = title,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isSelected) palette.accent else palette.inkPrimary
                                                )
                                            },
                                            trailingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = palette.accent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            onClick = {
                                                songSort = option
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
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
                                text = sortLabel,
                                fontSize = 12.sp,
                                color = palette.inkMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            when {
                isNetEaseArtistPage && selectedArtistTab == 1 && uiState.isLoadingPlaylist && displayedAlbums.isEmpty() -> {
                    item(key = "pl_loading_albums", contentType = "loading_state") {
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

                isNetEaseArtistPage && selectedArtistTab == 1 && displayedAlbums.isEmpty() -> {
                    item(key = "pl_albums_empty", contentType = "empty_state") {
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
                                text = strings.noAlbumsFound,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                        }
                    }
                }

                isNetEaseArtistPage && selectedArtistTab == 1 -> {
                    items(
                        items = displayedAlbums,
                        key = { album -> album.id },
                        contentType = { _ -> "artist_album_row" }
                    ) { album ->
                        ArtistAlbumRow(
                            album = album,
                            tracksCountSuffix = strings.tracksCountSuffix,
                            onClick = {
                                stateHolder.openAlbum(
                                    albumId = album.id,
                                    albumTitle = album.title,
                                    coverUrl = album.coverUrl,
                                    source = album.source
                                )
                            }
                        )
                    }
                }

                uiState.isLoadingPlaylist && displayedTracks.isEmpty() -> {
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

                displayedTracks.isEmpty() -> {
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
                        items = displayedTracks,
                        key = { _, song -> song.id },
                        contentType = { _, _ -> "playlist_song_row" }
                    ) { index, song ->
                        val isCurrent = song.id == uiState.currentSong?.id
                        val activeDisplayedIndex = remember(displayedTracks, uiState.currentSong?.id) {
                            val curId = uiState.currentSong?.id ?: return@remember null
                            displayedTracks.indexOfFirst { it.id == curId }.takeIf { it >= 0 }
                        }
                        SongRow(
                            song = song,
                            isCurrent = isCurrent,
                            isPlaying = uiState.isPlaying,
                            trackNumber = index + 1,
                            showDuration = true,
                            showAlbumInSubtitle = isNetEaseArtistPage && songSort == ArtistSongSort.BY_ALBUM,
                            liftWhenCurrent = true,
                            avoidanceIndex = index,
                            activeAvoidanceIndex = activeDisplayedIndex,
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
                            onClick = { stateHolder.playFromList(displayedTracks, index) }
                        )
                    }

                    if (uiState.isLoadingMorePlaylist) {
                        item(key = "pl_loading_more", contentType = "loading_more_state") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = palette.inkPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = strings.loadingMoreTracks,
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted
                                )
                            }
                        }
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
            avatarResolver = { src, list -> stateHolder.resolveArtistAvatars(src, list) },
            onSelectArtist = { artist ->
                val targetSource = pickerSong?.source ?: SourceType.NETEASE
                stateHolder.openArtist(
                    artistId = artist.id.ifBlank { artist.name },
                    artistName = artist.name,
                    coverUrl = artist.avatarUrl,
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

@Composable
private fun ArtistAlbumRow(
    album: Album,
    tracksCountSuffix: String,
    onClick: () -> Unit
) {
    val palette = CrTheme.palette
    val releaseDate = remember(album.publishTimeMs) { formatAlbumReleaseDate(album.publishTimeMs) }
    val metaText = remember(releaseDate, album.trackCount, album.albumType, tracksCountSuffix) {
        buildList {
            if (!releaseDate.isNullOrBlank()) add(releaseDate)
            if (album.trackCount > 0) add("${album.trackCount} $tracksCountSuffix")
            if (album.albumType.isNotBlank()) add(album.albumType)
        }.joinToString(" · ")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .elasticClickable(pressScale = 0.985f, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CoverArt(
            coverIndex = album.coverIndex,
            size = 56.dp,
            shape = CrShapes.sm,
            elevation = CrElevationLevel.E1,
            coverUrl = album.coverUrl,
            maxSizePx = 400
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = album.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary,
                maxLines = 1,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
            )
            if (metaText.isNotBlank()) {
                Text(
                    text = metaText,
                    fontSize = 12.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.inkPlaceholder,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatAlbumReleaseDate(publishTimeMs: Long): String? {
    if (publishTimeMs <= 0L) return null
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(publishTimeMs))
}
