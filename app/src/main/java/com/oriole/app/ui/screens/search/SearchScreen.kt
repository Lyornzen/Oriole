package com.oriole.app.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.Album
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.AlbumCard
import com.oriole.app.ui.components.ArtistPickerSheet
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.QualityTag
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SongOptionsMenuButton
import com.oriole.app.ui.components.SongRow
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow
import kotlinx.coroutines.delay

/**
 * Aggregated live NetEase search screen displaying Top Result, Artists, Songs, Albums, and
 * Playlists with automatic IME dismissal on navigation, tap, and list scroll.
 */
@Composable
fun SearchScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    val query = uiState.searchQuery.trim()
    val sourceFilter = uiState.searchSourceFilter
    val searchListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val albumsListState = rememberLazyListState()
    val playlistsListState = rememberLazyListState()

    LaunchedEffect(searchListState.isScrollInProgress) {
        if (searchListState.isScrollInProgress) {
            dismissKeyboard()
        }
    }

    LaunchedEffect(uiState.searchScrollToTopTrigger) {
        if (uiState.searchScrollToTopTrigger > 0) {
            searchListState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(uiState.searchQuery) {
        if (query.isBlank()) {
            if (uiState.searchResults.isNotEmpty() ||
                uiState.searchArtists.isNotEmpty() ||
                uiState.searchAlbums.isNotEmpty() ||
                uiState.searchPlaylists.isNotEmpty() ||
                uiState.isSearching
            ) {
                stateHolder.performSearch("")
            }
            return@LaunchedEffect
        }
        delay(280L)
        stateHolder.performSearch(query)
    }

    val chipItems = remember(
        uiState.searchResults,
        uiState.searchArtists,
        uiState.searchAlbums,
        uiState.searchPlaylists,
        strings.filterAll,
        strings.sourceBilibili,
        strings.sourceQqMusic
    ) {
        val total = uiState.searchResults.size
        val netEaseCount = uiState.searchResults.count { it.source == SourceType.NETEASE }
        val biliCount = uiState.searchResults.count { it.source == SourceType.BILIBILI }
        val qqCount = uiState.searchResults.count { it.source == SourceType.QQMUSIC }
        listOf(
            SourceFilterChipItem(null, strings.filterAll, if (total > 0) total else null),
            SourceFilterChipItem(SourceType.NETEASE, SourceType.NETEASE.displayName, if (netEaseCount > 0) netEaseCount else null),
            SourceFilterChipItem(SourceType.BILIBILI, strings.sourceBilibili, if (biliCount > 0) biliCount else null),
            SourceFilterChipItem(SourceType.QQMUSIC, strings.sourceQqMusic, if (qqCount > 0) qqCount else null)
        )
    }

    val matchingSongs = remember(uiState.searchResults, sourceFilter) {
        if (sourceFilter == null) uiState.searchResults else uiState.searchResults.filter { it.source == sourceFilter }
    }
    val matchingArtists = remember(uiState.searchArtists, sourceFilter) {
        if (sourceFilter == null) uiState.searchArtists else uiState.searchArtists.filter { it.source == sourceFilter }
    }
    val matchingAlbums = remember(uiState.searchAlbums, matchingSongs, sourceFilter) {
        if (uiState.searchAlbums.isNotEmpty()) {
            if (sourceFilter == null) uiState.searchAlbums else uiState.searchAlbums.filter { it.source == sourceFilter }
        } else {
            matchingSongs
                .filter { it.album.isNotBlank() }
                .distinctBy { Pair(it.album, it.artist) }
                .take(8)
                .map { song ->
                    Album(
                        id = song.albumId ?: song.album,
                        title = song.album,
                        artist = song.artist,
                        coverIndex = song.coverIndex,
                        source = song.source,
                        coverUrl = song.coverUrl
                    )
                }
        }
    }
    val matchingPlaylists = remember(uiState.searchPlaylists, sourceFilter) {
        if (sourceFilter == null) uiState.searchPlaylists else uiState.searchPlaylists.filter { it.source == sourceFilter }
    }
    val artistsResultKey = remember(matchingArtists) { matchingArtists.map { it.id } }
    val albumsResultKey = remember(matchingAlbums) { matchingAlbums.map { it.id } }
    val playlistsResultKey = remember(matchingPlaylists) { matchingPlaylists.map { it.id } }

    LaunchedEffect(query, sourceFilter) {
        searchListState.scrollToItem(0)
        artistsListState.scrollToItem(0)
        albumsListState.scrollToItem(0)
        playlistsListState.scrollToItem(0)
    }

    val hasAnyMatches = matchingSongs.isNotEmpty() ||
        matchingArtists.isNotEmpty() ||
        matchingAlbums.isNotEmpty() ||
        matchingPlaylists.isNotEmpty()
    val topResult = matchingSongs.firstOrNull()
    val placementSpec = if (motion.isEnabled) motion.placementSpring else null
    var artistPickerSong by remember { mutableStateOf<Song?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas)
                .statusBarsPadding()
                .padding(top = contentPadding.calculateTopPadding())
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CrShapes.sm)
                    .elasticClickable(
                        pressScale = 0.90f,
                        onClick = {
                            dismissKeyboard()
                            stateHolder.navigateBack()
                        }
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

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .crShadow(CrElevationLevel.E2, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.surface)
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.inkSubtle,
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (uiState.searchQuery.isEmpty()) {
                        Text(
                            text = strings.searchPlaceholder,
                            fontSize = 14.5.sp,
                            color = palette.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = uiState.searchQuery,
                        onValueChange = { stateHolder.updateSearchQuery(it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            color = palette.inkPrimary,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (uiState.isSearching) {
                    CircularProgressIndicator(
                        strokeWidth = 1.6.dp,
                        color = palette.inkSubtle,
                        modifier = Modifier.size(16.dp)
                    )
                } else if (uiState.searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CrShapes.xs)
                            .elasticClickable(
                                pressScale = 0.88f,
                                onClick = { stateHolder.updateSearchQuery("") }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.inkSubtle,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        SourceFilterChips(
            items = chipItems,
            selectedSource = uiState.searchSourceFilter,
            onSelect = { stateHolder.setSearchSourceFilter(it) }
        )

        LazyColumn(
            state = searchListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = contentPadding.calculateBottomPadding() + 20.dp
            )
        ) {
            when {
                query.isBlank() -> {
                    item(key = "search_empty_prompt", contentType = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.surface)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.searchEmptyPrompt,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = strings.searchPlaceholder,
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                    }
                }

                uiState.isSearching && !hasAnyMatches -> {
                    item(key = "search_loading", contentType = "loading_state") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.surface)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = palette.inkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${strings.search}: \"$query\"…",
                                style = CrTextStyles.Body,
                                color = palette.inkMuted
                            )
                        }
                    }
                }

                !hasAnyMatches -> {
                    item(key = "search_no_results", contentType = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.surface)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.searchNoResults,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                        }
                    }
                }

                else -> {
                    if (topResult != null) {
                        item(key = "top_result_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.topResult,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }

                        item(key = "top_result_card", contentType = "top_result") {
                            val isTopPlaying = uiState.currentSong?.id == topResult.id && uiState.isPlaying
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .crShadow(CrElevationLevel.E2, CrShapes.md)
                                    .clip(CrShapes.md)
                                    .background(palette.surface)
                                    .elasticClickable(
                                        pressScale = 0.985f,
                                        onClick = {
                                            dismissKeyboard()
                                            stateHolder.playFromList(matchingSongs, 0)
                                        }
                                    )
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CoverArt(
                                    coverIndex = topResult.coverIndex,
                                    size = 64.dp,
                                    shape = CrShapes.sm,
                                    elevation = CrElevationLevel.E2,
                                    coverUrl = topResult.coverUrl
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = topResult.title,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "${topResult.artist} · ${MockCloudRepository.formatDuration(topResult.durationSec)}",
                                        style = CrTextStyles.Caption,
                                        color = palette.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SourceBadge(source = topResult.source)
                                        QualityTag(quality = topResult.quality, bitrateKbps = topResult.bitrateKbps)
                                    }
                                }
                                SongOptionsMenuButton(
                                    song = topResult,
                                    isLiked = topResult.id in uiState.likedSongIds,
                                    onPlayNext = { stateHolder.addToQueueNext(topResult) },
                                    onAddToQueue = { stateHolder.appendToQueue(topResult) },
                                    onToggleLike = { stateHolder.toggleLikeSong(topResult.id) },
                                    onGoToArtist = {
                                        dismissKeyboard()
                                        val resolved = topResult.resolvedArtists()
                                        if (resolved.size > 1) {
                                            artistPickerSong = topResult
                                        } else {
                                            val target = resolved.first()
                                            stateHolder.openArtist(
                                                artistId = target.id.ifBlank { target.name },
                                                artistName = target.name,
                                                coverUrl = null,
                                                source = topResult.source
                                            )
                                        }
                                    },
                                    onGoToAlbum = {
                                        dismissKeyboard()
                                        stateHolder.openAlbum(
                                            albumId = topResult.albumId ?: topResult.album,
                                            albumTitle = topResult.album,
                                            coverUrl = null,
                                            source = topResult.source
                                        )
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .crShadow(CrElevationLevel.E2, CrShapes.sm)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(
                                            pressScale = 0.90f,
                                            onClick = {
                                                dismissKeyboard()
                                                if (uiState.currentSong?.id == topResult.id) {
                                                    stateHolder.togglePlayPause()
                                                } else {
                                                    stateHolder.playFromList(matchingSongs, 0)
                                                }
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isTopPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = palette.surface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (matchingArtists.isNotEmpty()) {
                        item(key = "artists_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.artists,
                                actionLabel = "${matchingArtists.size}",
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }

                        item(key = "artists_row", contentType = "artists_shelf") {
                            LaunchedEffect(query, sourceFilter, artistsResultKey) {
                                artistsListState.scrollToItem(0)
                            }
                            LazyRow(
                                state = artistsListState,
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(
                                    items = matchingArtists,
                                    key = { _, artist -> "artist_${artist.id}" },
                                    contentType = { _, _ -> "artist_card" }
                                ) { index, artist ->
                                    SearchArtistTile(
                                        artist = artist,
                                        fallbackCoverIndex = index,
                                        onClick = {
                                            dismissKeyboard()
                                            stateHolder.openArtist(
                                                artistId = artist.id,
                                                artistName = artist.name,
                                                coverUrl = artist.avatarUrl,
                                                source = artist.source
                                            )
                                        },
                                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                                    )
                                }
                            }
                        }
                    }

                    if (matchingSongs.isNotEmpty()) {
                        item(key = "songs_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.songs,
                                actionLabel = if (uiState.isSearching) "…" else "${matchingSongs.size}"
                            )
                        }

                        itemsIndexed(
                            items = matchingSongs,
                            key = { _, song -> "search_song_${song.id}" },
                            contentType = { _, _ -> "song_row" }
                        ) { index, song ->
                            val isCurrent = uiState.currentSong?.id == song.id
                            SongRow(
                                song = song,
                                isCurrent = isCurrent,
                                isPlaying = uiState.isPlaying,
                                highlightQuery = query,
                                isLiked = song.id in uiState.likedSongIds,
                                onPlayNext = { stateHolder.addToQueueNext(song) },
                                onAddToQueue = { stateHolder.appendToQueue(song) },
                                onToggleLike = { stateHolder.toggleLikeSong(song.id) },
                                onGoToArtist = {
                                    dismissKeyboard()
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
                                    dismissKeyboard()
                                    stateHolder.openAlbum(
                                        albumId = song.albumId ?: song.album,
                                        albumTitle = song.album,
                                        coverUrl = null,
                                        source = song.source
                                    )
                                },
                                modifier = Modifier.animateItem(placementSpec = placementSpec),
                                onClick = {
                                    dismissKeyboard()
                                    stateHolder.playFromList(matchingSongs, index)
                                }
                            )
                        }
                    }

                    if (matchingAlbums.isNotEmpty()) {
                        item(key = "albums_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.albums,
                                actionLabel = "${matchingAlbums.size}"
                            )
                        }

                        item(key = "albums_row", contentType = "albums_shelf") {
                            LaunchedEffect(query, sourceFilter, albumsResultKey) {
                                albumsListState.scrollToItem(0)
                            }
                            LazyRow(
                                state = albumsListState,
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(
                                    items = matchingAlbums,
                                    key = { "alb_${it.id}_${it.title}" },
                                    contentType = { "album_card" }
                                ) { album ->
                                    AlbumCard(
                                        album = album,
                                        coverSize = 116.dp,
                                        onClick = {
                                            dismissKeyboard()
                                            stateHolder.openAlbum(
                                                albumId = album.id,
                                                albumTitle = album.title,
                                                coverUrl = album.coverUrl,
                                                source = album.source
                                            )
                                        },
                                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                                    )
                                }
                            }
                        }
                    }

                    if (matchingPlaylists.isNotEmpty()) {
                        item(key = "playlists_header", contentType = "section_header") {
                            SectionHeader(
                                title = strings.playlists,
                                actionLabel = "${matchingPlaylists.size}"
                            )
                        }

                        item(key = "playlists_row", contentType = "playlists_shelf") {
                            LaunchedEffect(query, sourceFilter, playlistsResultKey) {
                                playlistsListState.scrollToItem(0)
                            }
                            LazyRow(
                                state = playlistsListState,
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(
                                    items = matchingPlaylists,
                                    key = { "pl_${it.id}" },
                                    contentType = { "playlist_card" }
                                ) { pl ->
                                    SearchPlaylistTile(
                                        playlist = pl,
                                        onClick = {
                                            dismissKeyboard()
                                            stateHolder.openPlaylist(
                                                title = pl.caption,
                                                playlistId = pl.id,
                                                source = pl.source,
                                                coverUrl = pl.coverUrl,
                                                overline = strings.cloudPlaylistOverline
                                            )
                                        },
                                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                                    )
                                }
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
private fun SearchArtistTile(
    artist: SearchArtist,
    fallbackCoverIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val countSub = when {
        artist.musicCount > 0 -> "${artist.musicCount}"
        artist.albumCount > 0 -> "${artist.albumCount}"
        else -> null
    }
    Column(
        modifier = modifier
            .width(82.dp)
            .elasticClickable(pressScale = 0.94f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CoverArt(
            coverIndex = fallbackCoverIndex,
            size = 72.dp,
            shape = CircleShape,
            elevation = CrElevationLevel.E2,
            coverUrl = artist.avatarUrl,
            maxSizePx = 400
        )
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = artist.name,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (countSub != null) {
            Text(
                text = countSub,
                fontSize = 10.5.sp,
                color = palette.inkSubtle,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SearchPlaylistTile(
    playlist: RecommendedPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    Column(
        modifier = modifier
            .width(118.dp)
            .elasticClickable(pressScale = 0.95f, onClick = onClick)
    ) {
        CoverArt(
            coverIndex = playlist.coverIndex,
            size = 118.dp,
            shape = CrShapes.md,
            elevation = CrElevationLevel.E2,
            coverUrl = playlist.coverUrl,
            maxSizePx = 1024
        )
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = playlist.caption,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 2,
            lineHeight = 16.sp,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        SourceBadge(source = playlist.source)
    }
}
