package com.oriole.app.ui.screens.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.oriole.app.data.Album
import com.oriole.app.data.AppDestination
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.ArtistSummary
import com.oriole.app.data.LibrarySubView
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourcePlaylistItem
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.AlbumCard
import com.oriole.app.ui.components.ArtistPickerSheet
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SongRow
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.motion.nonLinearScreenEnter
import com.oriole.app.ui.motion.nonLinearScreenExit
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow
import kotlinx.coroutines.delay

private data class FavouriteTileSpec(
    val subView: LibrarySubView,
    val icon: ImageVector,
    val title: String,
    val count: Int
)

/**
 * Two-level Library screen backed exclusively by real user liked songs, derived tracks/albums/artists,
 * and synced NetEase playlists (`uiState.sourcePlaylistGroups`).
 */
@Composable
fun LibraryScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

    AnimatedContent(
        targetState = uiState.librarySubView,
        transitionSpec = {
            val forward = targetState != null
            nonLinearScreenEnter(forward = forward, motion = motion) togetherWith
                nonLinearScreenExit(forward = forward, motion = motion)
        },
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas),
        label = "libraryDrillDown"
    ) { subView ->
        if (subView != null) {
            LibrarySubViewScreen(
                subView = subView,
                uiState = uiState,
                stateHolder = stateHolder,
                contentPadding = contentPadding
            )
        } else {
            LibraryRootScreen(
                uiState = uiState,
                stateHolder = stateHolder,
                contentPadding = contentPadding
            )
        }
    }
}

@Composable
private fun LibraryRootScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current

    val totalSourcePlaylists = remember(uiState.sourcePlaylistGroups) {
        uiState.sourcePlaylistGroups.sumOf { it.items.size }
    }
    val chipItems = remember(
        uiState.sourcePlaylistGroups,
        totalSourcePlaylists,
        strings.filterAll,
        strings.sourceBilibili,
        strings.sourceQqMusic
    ) {
        val base = mutableListOf(SourceFilterChipItem(null, strings.filterAll, totalSourcePlaylists))
        uiState.sourcePlaylistGroups.forEach { grp ->
            val label = when (grp.source) {
                SourceType.BILIBILI -> strings.sourceBilibili
                SourceType.QQMUSIC -> strings.sourceQqMusic
                else -> grp.source.displayName
            }
            base.add(SourceFilterChipItem(grp.source, label, grp.items.size))
        }
        base
    }
    val groups = remember(uiState.librarySourceFilter, uiState.sourcePlaylistGroups) {
        val filter = uiState.librarySourceFilter
        if (filter == null) {
            uiState.sourcePlaylistGroups
        } else {
            uiState.sourcePlaylistGroups.filter { it.source == filter }
        }
    }

    val likedSongs = uiState.likedSongs
    val knownTracks = remember(likedSongs, uiState.songs, uiState.activePlaylistSongs) {
        (likedSongs + uiState.songs + uiState.activePlaylistSongs).distinctBy { it.id }
    }
    val albumCount = remember(knownTracks) {
        knownTracks.filter { it.album.isNotBlank() }.distinctBy { Pair(it.album, it.artist) }.size
    }
    val artistCount = remember(knownTracks) {
        knownTracks.map { it.artist }.filter { it.isNotBlank() }.distinct().size
    }
    val favouriteTiles = remember(
        albumCount,
        artistCount,
        strings.savedAlbums,
        strings.followedArtists,
        strings.myLists
    ) {
        listOf(
            FavouriteTileSpec(LibrarySubView.SAVED_ALBUMS, Icons.Rounded.Album, strings.savedAlbums, albumCount),
            FavouriteTileSpec(LibrarySubView.FOLLOWED_ARTISTS, Icons.Rounded.Person, strings.followedArtists, artistCount),
            FavouriteTileSpec(LibrarySubView.MY_LISTS, Icons.Rounded.FormatListBulleted, strings.myLists, 0)
        )
    }

    val rootListState = rememberLazyListState()
    val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE

    LaunchedEffect(uiState.libraryScrollToTopTrigger) {
        if (uiState.libraryScrollToTopTrigger > 0) {
            rootListState.animateScrollToItem(0)
        }
    }

    LazyColumn(
        state = rootListState,
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp
        )
    ) {
        item(key = "lib_header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.library,
                    style = CrTextStyles.Display,
                    color = palette.inkPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(
                                pressScale = 0.90f,
                                onClick = { stateHolder.navigateTo(AppDestination.SEARCH) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = strings.search,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(
                                pressScale = 0.90f,
                                onClick = { stateHolder.navigateTo(AppDestination.ME) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = strings.sourcesAndRules,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        item(key = "lib_fav_header", contentType = "section_header") {
            SectionHeader(
                title = strings.favourites,
                modifier = Modifier.padding(top = 6.dp),
                trailingContent = { LevelBadge(text = strings.thisApp.uppercase()) }
            )
        }

        item(key = "lib_fav_hero", contentType = "fav_hero") {
            val likedSourceCount = remember(likedSongs) {
                likedSongs.map { it.source }.distinct().size
            }
            val heroSub = if (likedSongs.isEmpty()) {
                "0 ${strings.songs} · ${strings.importAction}"
            } else {
                "${likedSongs.size} ${strings.songs} · $likedSourceCount"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .crShadow(CrElevationLevel.E2, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.surface)
                    .elasticClickable(
                        pressScale = 0.98f,
                        onClick = { stateHolder.openLibrarySubView(LibrarySubView.LIKED_SONGS) }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CoverArt(
                    coverIndex = -1,
                    size = 48.dp,
                    shape = CrShapes.sm
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.likedSongs,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = heroSub,
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.sm)
                        .clip(CrShapes.sm)
                        .background(palette.inkPrimary)
                        .elasticClickable(
                            pressScale = 0.88f,
                            onClick = {
                                if (uiState.currentSong != null) {
                                    stateHolder.togglePlayPause()
                                } else if (likedSongs.isNotEmpty()) {
                                    stateHolder.playFromList(likedSongs, 0)
                                } else {
                                    stateHolder.openLibrarySubView(LibrarySubView.LIKED_SONGS)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (uiState.isPlaying) strings.pause else strings.playAll,
                        tint = palette.surface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        item(key = "lib_fav_tiles", contentType = "fav_tiles") {
            val interactionSources = remember { List(favouriteTiles.size) { MutableInteractionSource() } }
            val pressedIndex = interactionSources
                .indexOfFirst { it.collectIsPressedAsState().value }
                .takeIf { it >= 0 }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                favouriteTiles.forEachIndexed { index, tile ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .activeAvoidance(
                                index = index,
                                activeIndex = pressedIndex,
                                axis = AvoidanceAxis.Horizontal,
                                maxShiftDp = 5.dp,
                                falloff = 0.55f
                            )
                            .crShadow(CrElevationLevel.E1, CrShapes.sm)
                            .clip(CrShapes.sm)
                            .background(palette.surface)
                            .elasticClickable(
                                interactionSource = interactionSources[index],
                                pressScale = 0.95f,
                                onClick = { stateHolder.openLibrarySubView(tile.subView) }
                            )
                            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = tile.icon,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tile.count.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkSubtle
                            )
                        }
                        Text(
                            text = tile.title,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        item(key = "lib_sep", contentType = "divider") {
            HorizontalDivider(
                thickness = 1.dp,
                color = palette.inkBorder.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 2.dp)
            )
        }

        item(key = "lib_sources_header", contentType = "section_header") {
            SectionHeader(
                title = strings.fromSources,
                actionLabel = "$totalSourcePlaylists ${strings.playlists}",
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) },
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        if (groups.isNotEmpty()) {
            item(key = "lib_source_chips", contentType = "chips") {
                SourceFilterChips(
                    items = chipItems,
                    selectedSource = uiState.librarySourceFilter,
                    onSelect = { stateHolder.setLibrarySourceFilter(it) }
                )
            }

            items(
                items = groups,
                key = { it.source.name },
                contentType = { "source_group" }
            ) { group ->
                SourcePlaylistGroupCard(
                    group = group,
                    onPlaylistClick = { title, playlistId, coverUrl ->
                        stateHolder.openPlaylist(
                            title = title,
                            playlistId = playlistId,
                            source = group.source,
                            coverUrl = coverUrl,
                            overline = strings.cloudPlaylistOverline
                        )
                    },
                    modifier = Modifier.animateItem(
                        placementSpec = if (motion.isEnabled) motion.placementSpring else null
                    )
                )
            }
        } else {
            item(key = "lib_sources_empty", contentType = "empty_sources_card") {
                val signedIn = uiState.netEaseSession.isConnected ||
                    uiState.biliSession.isConnected ||
                    uiState.qqSession.isConnected
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (signedIn) {
                            strings.noTracksInList
                        } else {
                            strings.signInToViewPlaylists
                        },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = if (signedIn) {
                            strings.syncNow
                        } else {
                            strings.tapToSignInNetEase
                        },
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .height(34.dp)
                            .clip(CrShapes.sm)
                            .background(palette.inkPrimary)
                            .elasticClickable(
                                pressScale = 0.94f,
                                onClick = {
                                    if (signedIn) {
                                        stateHolder.syncNetEaseData()
                                    } else {
                                        stateHolder.navigateTo(AppDestination.ME)
                                    }
                                }
                            )
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (signedIn) strings.syncNow else strings.openMeToSignIn,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.surface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcePlaylistGroupCard(
    group: SourcePlaylistGroup,
    onPlaylistClick: (title: String, playlistId: String, coverUrl: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SourceBadge(source = group.source)
            Text(
                text = group.meta,
                fontSize = 11.sp,
                color = palette.inkSubtle
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .crShadow(CrElevationLevel.E1, CrShapes.md)
                .clip(CrShapes.md)
                .background(palette.surface)
        ) {
            group.items.forEachIndexed { index, item ->
                key(item.id) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .elasticClickable(
                                pressScale = 0.98f,
                                onClick = { onPlaylistClick(item.title, item.id, item.coverUrl) }
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CoverArt(
                            coverIndex = item.coverIndex,
                            size = 42.dp,
                            shape = CrShapes.sm,
                            coverUrl = item.coverUrl
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${item.songCount} ${LocalAppStrings.current.songs} · ${item.detail}",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.inkPlaceholder,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (index < group.items.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                }
            }
        }
    }
}

@Composable
private fun LibrarySubViewScreen(
    subView: LibrarySubView,
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val subViewTitle = when (subView) {
        LibrarySubView.LIKED_SONGS -> strings.likedSongs
        LibrarySubView.SAVED_ALBUMS -> strings.savedAlbums
        LibrarySubView.FOLLOWED_ARTISTS -> strings.followedArtists
        LibrarySubView.MY_LISTS -> strings.myLists
    }

    var isSortMode by remember(subView) { mutableStateOf(false) }
    var isImportSheetOpen by remember(subView) { mutableStateOf(false) }
    var importBannerText by remember(subView) { mutableStateOf<String?>(null) }
    var importBannerTick by remember(subView) { mutableIntStateOf(0) }
    var artistPickerSong by remember(subView) { mutableStateOf<Song?>(null) }

    var draggingSongId by remember(subView) { mutableStateOf<String?>(null) }
    var dragOffsetY by remember(subView) { mutableFloatStateOf(0f) }

    val likedSongs = uiState.likedSongs
    val latestLikedSongs by rememberUpdatedState(likedSongs)
    val likedSourceCount = remember(likedSongs) {
        likedSongs.map { it.source }.distinct().size
    }
    val draggingIndex = remember(draggingSongId, likedSongs) {
        draggingSongId?.let { id -> likedSongs.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
    }

    val knownTracks = remember(likedSongs, uiState.songs, uiState.activePlaylistSongs) {
        (likedSongs + uiState.songs + uiState.activePlaylistSongs).distinctBy { it.id }
    }
    val derivedAlbums = remember(knownTracks) {
        knownTracks
            .filter { it.album.isNotBlank() }
            .distinctBy { Pair(it.album, it.artist) }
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
    val derivedArtists = remember(knownTracks) {
        knownTracks
            .filter { it.artist.isNotBlank() }
            .groupBy { it.artist }
            .entries
            .map { (artistName, tracks) ->
                ArtistSummary(
                    name = artistName,
                    coverIndex = tracks.first().coverIndex,
                    songCount = tracks.size,
                    sources = tracks.map { it.source }.distinct()
                )
            }
    }

    LaunchedEffect(importBannerTick) {
        if (importBannerTick > 0) {
            delay(2600)
            importBannerText = null
        }
    }

    val listState = rememberLazyListState()
    val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE

    LaunchedEffect(uiState.libraryScrollToTopTrigger) {
        if (uiState.libraryScrollToTopTrigger > 0) {
            listState.animateScrollToItem(0)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                    .padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CrShapes.sm)
                        .elasticClickable(
                            pressScale = 0.90f,
                            onClick = { stateHolder.openLibrarySubView(null) }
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
                Text(
                    text = subViewTitle,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = palette.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                LevelBadge(text = strings.thisApp.uppercase())
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    bottom = contentPadding.calculateBottomPadding() + 24.dp
                )
            ) {
                when (subView) {
                    LibrarySubView.LIKED_SONGS -> {
                        item(key = "liked_stat_actions", contentType = "liked_action_bar") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val countSub = if (likedSongs.isEmpty()) {
                                    "0 ${strings.songs}"
                                } else {
                                    "${likedSongs.size} ${strings.songs} · $likedSourceCount"
                                }
                                Text(
                                    text = countSub,
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LibraryActionChip(
                                        label = strings.importAction,
                                        icon = Icons.Rounded.Download,
                                        highlighted = false,
                                        onClick = { isImportSheetOpen = true }
                                    )
                                    LibraryActionChip(
                                        label = if (isSortMode) strings.doneAction else strings.sortAction,
                                        icon = if (isSortMode) Icons.Rounded.Check else Icons.Rounded.Sort,
                                        highlighted = isSortMode,
                                        onClick = {
                                            isSortMode = !isSortMode
                                            draggingSongId = null
                                            dragOffsetY = 0f
                                        }
                                    )
                                    LibraryActionChip(
                                        label = strings.shuffleAction,
                                        icon = Icons.Rounded.Shuffle,
                                        highlighted = false,
                                        onClick = {
                                            if (likedSongs.isNotEmpty()) {
                                                stateHolder.playFromList(likedSongs.shuffled(), 0)
                                            }
                                        }
                                    )
                                }

                                AnimatedVisibility(
                                    visible = importBannerText != null,
                                    enter = fadeIn(motion.tweenSpec(220)) +
                                        slideInVertically(motion.tweenSpec(260, MotionSpecs.EmphasizedDecelerate)) { -it / 2 },
                                    exit = fadeOut(motion.tweenSpec(180)) +
                                        slideOutVertically(motion.tweenSpec(200, MotionSpecs.EmphasizedAccelerate)) { -it / 2 }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .crShadow(CrElevationLevel.E1, CrShapes.sm)
                                            .clip(CrShapes.sm)
                                            .background(palette.surface)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CrShapes.dot)
                                                .background(CrColors.StatusGreen)
                                        )
                                        Text(
                                            text = importBannerText.orEmpty(),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        if (likedSongs.isEmpty()) {
                            item(key = "liked_empty", contentType = "empty_state") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                                        .clip(CrShapes.md)
                                        .background(palette.surface)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = strings.noLikedSongsYet,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = likedSongs,
                                key = { _, song -> song.id },
                                contentType = { _, _ -> "liked_song_row" }
                            ) { index, song ->
                                val isDraggingThis = draggingSongId == song.id
                                val dragScale by animateFloatAsState(
                                    targetValue = if (isDraggingThis) 1.02f else 1f,
                                    animationSpec = motion.elasticSpring,
                                    label = "likedDragScale"
                                )
                                val isCurrent = song.id == uiState.currentSong?.id

                                val gripModifier = if (isSortMode) {
                                    Modifier.pointerInput(song.id, isSortMode) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                draggingSongId = song.id
                                                dragOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                draggingSongId = null
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggingSongId = null
                                                dragOffsetY = 0f
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount
                                                val currentList = latestLikedSongs
                                                val currentIdx = currentList.indexOfFirst { it.id == song.id }
                                                if (currentIdx < 0) return@detectVerticalDragGestures
                                                val visible = listState.layoutInfo.visibleItemsInfo
                                                val currentInfo = visible.firstOrNull { it.key == song.id }
                                                    ?: return@detectVerticalDragGestures
                                                val draggedCenterY =
                                                    currentInfo.offset + currentInfo.size / 2f + dragOffsetY

                                                if (currentIdx < currentList.lastIndex) {
                                                    val nextId = currentList[currentIdx + 1].id
                                                    val nextInfo = visible.firstOrNull { it.key == nextId }
                                                    if (nextInfo != null &&
                                                        draggedCenterY > nextInfo.offset + nextInfo.size / 2f
                                                    ) {
                                                        stateHolder.reorderLikedSong(currentIdx, currentIdx + 1)
                                                        dragOffsetY -= nextInfo.size.toFloat()
                                                        return@detectVerticalDragGestures
                                                    }
                                                }
                                                if (currentIdx > 0) {
                                                    val prevId = currentList[currentIdx - 1].id
                                                    val prevInfo = visible.firstOrNull { it.key == prevId }
                                                    if (prevInfo != null &&
                                                        draggedCenterY < prevInfo.offset + prevInfo.size / 2f
                                                    ) {
                                                        stateHolder.reorderLikedSong(currentIdx, currentIdx - 1)
                                                        dragOffsetY += prevInfo.size.toFloat()
                                                    }
                                                }
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }

                                val rowModifier = Modifier
                                    .zIndex(if (isDraggingThis) 1f else 0f)
                                    .then(
                                        if (!isDraggingThis && motion.isEnabled) {
                                            Modifier.animateItem(placementSpec = motion.placementSpring)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .then(
                                        if (isDraggingThis) {
                                            Modifier
                                                .padding(horizontal = 8.dp)
                                                .crShadow(CrElevationLevel.E3, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(palette.surface)
                                                .graphicsLayer {
                                                    translationY = dragOffsetY
                                                    scaleX = dragScale
                                                    scaleY = dragScale
                                                }
                                        } else {
                                            Modifier
                                        }
                                    )

                                SongRow(
                                    song = song,
                                    isCurrent = isCurrent,
                                    isPlaying = uiState.isPlaying,
                                    showDragGrip = isSortMode,
                                    gripModifier = gripModifier,
                                    avoidanceIndex = if (isSortMode && !isDraggingThis) index else null,
                                    activeAvoidanceIndex = if (isSortMode) draggingIndex else null,
                                    isLiked = true,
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
                                    modifier = rowModifier,
                                    onClick = {
                                        if (!isSortMode) {
                                            stateHolder.playFromList(likedSongs, index)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    LibrarySubView.SAVED_ALBUMS -> {
                        if (derivedAlbums.isEmpty()) {
                            item(key = "albums_empty", contentType = "empty_state") {
                                SubViewEmptyCard(
                                    title = if (isZh) "暂无收藏专辑" else "No saved albums yet",
                                    subtitle = if (isZh) "你播放或喜欢的歌曲所属专辑将自动显示在这里。" else "Albums from songs you play or like will appear here automatically."
                                )
                            }
                        } else {
                            val rows = derivedAlbums.chunked(2)
                            items(
                                count = rows.size,
                                key = { "album_row_$it" },
                                contentType = { "album_grid_row" }
                            ) { rowIndex ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rows[rowIndex].forEach { album ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            AlbumCard(
                                                album = album,
                                                coverSize = Dp.Unspecified,
                                                onClick = {
                                                    stateHolder.openAlbum(
                                                        albumId = album.id,
                                                        albumTitle = album.title,
                                                        coverUrl = album.coverUrl,
                                                        source = album.source
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    if (rows[rowIndex].size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    LibrarySubView.FOLLOWED_ARTISTS -> {
                        if (derivedArtists.isEmpty()) {
                            item(key = "artists_empty", contentType = "empty_state") {
                                SubViewEmptyCard(
                                    title = if (isZh) "暂无关注歌手" else "No artists yet",
                                    subtitle = if (isZh) "你播放或喜欢的网易云歌手将自动显示在这里。" else "Artists from your liked and played NetEase tracks will appear here."
                                )
                            }
                        } else {
                            items(
                                items = derivedArtists,
                                key = { it.name },
                                contentType = { "artist_row" }
                            ) { artist ->
                                val firstArtistTrack = knownTracks.firstOrNull { it.artist == artist.name }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .elasticClickable(
                                            pressScale = 0.98f,
                                            onClick = {
                                                stateHolder.openArtist(
                                                    artistId = firstArtistTrack?.artistId ?: artist.name,
                                                    artistName = artist.name,
                                                    coverUrl = null,
                                                    source = artist.sources.firstOrNull()
                                                )
                                            }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CoverArt(
                                        coverIndex = artist.coverIndex,
                                        size = 48.dp,
                                        shape = CircleShape,
                                        coverUrl = firstArtistTrack?.coverUrl
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = artist.name,
                                            style = CrTextStyles.Body,
                                            color = palette.inkPrimary
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "${artist.songCount} ${strings.songs} ·",
                                                style = CrTextStyles.Caption,
                                                color = palette.inkMuted
                                            )
                                            artist.sources.forEach { src ->
                                                SourceBadge(source = src)
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = palette.inkSubtle,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    LibrarySubView.MY_LISTS -> {
                        item(key = "mylists_empty", contentType = "empty_state") {
                            SubViewEmptyCard(
                                title = if (isZh) "暂无自建歌单" else "No custom in-app lists yet",
                                subtitle = if (isZh) "可在“我喜欢的音乐”中自定义排序，或在曲库浏览网易云同步歌单。" else "Use Liked Songs for curated ordering, or browse your synced NetEase playlists in Library."
                            )
                        }
                    }
                }
            }
        }

        ImportSourcePlaylistSheet(
            visible = isImportSheetOpen && subView == LibrarySubView.LIKED_SONGS,
            groups = uiState.sourcePlaylistGroups,
            isSignedIn = uiState.netEaseSession.isConnected,
            hasPlayingSong = uiState.currentSong != null,
            existingLikedIds = uiState.likedSongIds.toSet(),
            onImportPlaylist = { item ->
                val isRemoteAsync = item.songIds.isEmpty() &&
                    (item.id.startsWith("netease_") || item.id.startsWith("bili_"))
                val added = stateHolder.importPlaylistToLiked(item)
                isImportSheetOpen = false
                importBannerText = when {
                    isRemoteAsync -> if (isZh) "正在导入 ${item.title}…" else "Syncing tracks from ${item.title}…"
                    added > 0 -> if (isZh) "已从 ${item.title} 导入 $added 首" else "Imported $added ${if (added == 1) "song" else "songs"} from ${item.title}"
                    else -> if (isZh) "${item.title} 中的歌曲已在喜欢列表中" else "All tracks from ${item.title} already in Liked Songs"
                }
                importBannerTick++
            },
            onOpenSignIn = {
                isImportSheetOpen = false
                stateHolder.navigateTo(AppDestination.ME)
            },
            onDismiss = { isImportSheetOpen = false }
        )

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
private fun SubViewEmptyCard(
    title: String,
    subtitle: String
) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .crShadow(CrElevationLevel.E1, CrShapes.md)
            .clip(CrShapes.md)
            .background(palette.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkPrimary
        )
        Text(
            text = subtitle,
            style = CrTextStyles.Caption,
            color = palette.inkMuted
        )
    }
}

@Composable
private fun LibraryActionChip(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val bg by animateColorAsState(
        targetValue = if (highlighted) palette.inkPrimary else palette.surface,
        animationSpec = motion.tweenSpec(180),
        label = "libActionBg"
    )
    val fg by animateColorAsState(
        targetValue = if (highlighted) palette.surface else palette.inkPrimary,
        animationSpec = motion.tweenSpec(180),
        label = "libActionFg"
    )
    Row(
        modifier = Modifier
            .height(30.dp)
            .crShadow(CrElevationLevel.E1, CrShapes.sm)
            .clip(CrShapes.sm)
            .background(bg)
            .elasticClickable(pressScale = 0.94f, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun ImportSourcePlaylistSheet(
    visible: Boolean,
    groups: List<SourcePlaylistGroup>,
    isSignedIn: Boolean,
    hasPlayingSong: Boolean,
    existingLikedIds: Set<String>,
    onImportPlaylist: (SourcePlaylistItem) -> Unit,
    onOpenSignIn: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val bottomLift by animateDpAsState(
        targetValue = if (hasPlayingSong) 136.dp else 72.dp,
        label = "importSheetBottomLift"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.tweenSpec(200)),
        exit = fadeOut(motion.tweenSpec(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CrColors.ScrimDark)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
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
                    .fillMaxHeight(0.74f)
                    .navigationBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, bottom = bottomLift)
                    .crShadow(CrElevationLevel.E4, CrShapes.lg)
                    .clip(CrShapes.lg)
                    .background(palette.surface)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    }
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
                    Column {
                        Text(
                            text = strings.importFromSourcePlaylists,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.fromSources,
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(pressScale = 0.90f, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                if (groups.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isSignedIn) {
                                strings.noTracksInList
                            } else {
                                strings.signInToViewPlaylists
                            },
                            style = CrTextStyles.Body,
                            color = palette.inkMuted
                        )
                        if (!isSignedIn) {
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(CrShapes.sm)
                                    .background(palette.inkPrimary)
                                    .elasticClickable(pressScale = 0.94f, onClick = onOpenSignIn)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.openMeToSignIn,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.surface
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = groups,
                            key = { it.source.name },
                            contentType = { "import_source_group" }
                        ) { group ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SourceBadge(source = group.source)
                                    Text(
                                        text = group.meta,
                                        fontSize = 11.sp,
                                        color = palette.inkSubtle
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, palette.line, CrShapes.md)
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.45f))
                                ) {
                                    group.items.forEachIndexed { idx, item ->
                                        val isRemoteAsync = item.songIds.isEmpty() &&
                    (item.id.startsWith("netease_") || item.id.startsWith("bili_"))
                                        val newCount = remember(item.songIds, existingLikedIds) {
                                            item.songIds.count { it !in existingLikedIds }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .elasticClickable(
                                                    pressScale = 0.98f,
                                                    onClick = { onImportPlaylist(item) }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            CoverArt(
                                                coverIndex = item.coverIndex,
                                                size = 40.dp,
                                                shape = CrShapes.sm,
                                                coverUrl = item.coverUrl
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = palette.inkPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                val countLabel = if (isRemoteAsync) {
                                                    "${item.songCount} ${strings.songs}"
                                                } else {
                                                    "${item.songIds.size} ${strings.songs}"
                                                }
                                                Text(
                                                    text = "$countLabel · ${item.detail}",
                                                    style = CrTextStyles.Caption,
                                                    color = palette.inkMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val actionActive = isRemoteAsync || newCount > 0
                                            Box(
                                                modifier = Modifier
                                                    .clip(CrShapes.xs)
                                                    .background(
                                                        if (actionActive) palette.inkPrimary else palette.surface
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = when {
                                                        isRemoteAsync -> strings.importAction
                                                        newCount > 0 -> "+$newCount"
                                                        else -> strings.downloaded
                                                    },
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (actionActive) palette.surface else palette.inkSubtle
                                                )
                                            }
                                        }
                                        if (idx < group.items.lastIndex) {
                                            HorizontalDivider(thickness = 1.dp, color = palette.line)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelBadge(text: String) {
    val palette = CrTheme.palette
    Box(
        modifier = Modifier
            .crShadow(CrElevationLevel.E1, CrShapes.xs)
            .clip(CrShapes.xs)
            .background(palette.surface)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            color = palette.inkMuted
        )
    }
}
