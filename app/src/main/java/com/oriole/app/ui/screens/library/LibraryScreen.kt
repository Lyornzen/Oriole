package com.oriole.app.ui.screens.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LibrarySubView
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourceType
import com.oriole.app.ui.components.AlbumCard
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SongRow
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.nonLinearScreenEnter
import com.oriole.app.ui.motion.nonLinearScreenExit
import com.oriole.app.ui.motion.reflowContentTransform
import com.oriole.app.ui.motion.springReflow
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow

private val LibraryChipItems = listOf(
    SourceFilterChipItem(null, "All", 7),
    SourceFilterChipItem(SourceType.NETEASE, "NetEase", 2),
    SourceFilterChipItem(SourceType.NAVIDROME, "Navidrome", 2),
    SourceFilterChipItem(SourceType.JELLYFIN, "Jellyfin", 2),
    SourceFilterChipItem(SourceType.EMBY, "Emby", 1)
)

private data class FavouriteTileSpec(
    val subView: LibrarySubView,
    val icon: ImageVector,
    val title: String,
    val count: Int
)

private val FavouriteTiles = listOf(
    FavouriteTileSpec(LibrarySubView.SAVED_ALBUMS, Icons.Rounded.Album, "Albums", 28),
    FavouriteTileSpec(LibrarySubView.FOLLOWED_ARTISTS, Icons.Rounded.Person, "Artists", 19),
    FavouriteTileSpec(LibrarySubView.MY_LISTS, Icons.Rounded.FormatListBulleted, "My Lists", MockCloudRepository.playlists.size)
)

/**
 * Two-level Library screen:
 * - Level 1: Favourites (This app) with elevated Liked Songs hero card and 3-col drill-down tiles.
 * - Level 2: From sources with live source filter chips and grouped playlist cards.
 */
@Composable
fun LibraryScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette

    AnimatedContent(
        targetState = uiState.librarySubView,
        transitionSpec = {
            val forward = targetState != null
            nonLinearScreenEnter(forward = forward) togetherWith nonLinearScreenExit(forward = forward)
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
    val totalSourcePlaylists = remember {
        MockCloudRepository.sourcePlaylistGroups.sumOf { it.items.size }
    }
    val groups = remember(uiState.librarySourceFilter) {
        val filter = uiState.librarySourceFilter
        if (filter == null) {
            MockCloudRepository.sourcePlaylistGroups
        } else {
            MockCloudRepository.sourcePlaylistGroups.filter { it.source == filter }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp
        )
    ) {
        item(key = "lib_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Library",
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
                            contentDescription = "Search",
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
                            contentDescription = "Sources & preferences",
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        item(key = "lib_fav_header") {
            SectionHeader(
                title = "Favourites",
                modifier = Modifier.padding(top = 6.dp),
                trailingContent = { LevelBadge(text = "THIS APP") }
            )
        }

        item(key = "lib_fav_hero") {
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
                        text = "Liked Songs",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "412 songs · 4 sources",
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
                            onClick = { stateHolder.togglePlayPause() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                        tint = palette.surface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        item(key = "lib_fav_tiles") {
            val interactionSources = remember { List(FavouriteTiles.size) { MutableInteractionSource() } }
            val pressedIndex = interactionSources
                .indexOfFirst { it.collectIsPressedAsState().value }
                .takeIf { it >= 0 }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FavouriteTiles.forEachIndexed { index, tile ->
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

        item(key = "lib_sep") {
            HorizontalDivider(
                thickness = 1.dp,
                color = palette.inkBorder.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 2.dp)
            )
        }

        item(key = "lib_sources_header") {
            SectionHeader(
                title = "From sources",
                actionLabel = "$totalSourcePlaylists playlists",
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) },
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        item(key = "lib_source_chips") {
            SourceFilterChips(
                items = LibraryChipItems,
                selectedSource = uiState.librarySourceFilter,
                onSelect = { stateHolder.setLibrarySourceFilter(it) }
            )
        }

        item(key = "lib_source_groups") {
            AnimatedContent(
                targetState = groups,
                transitionSpec = { reflowContentTransform() },
                modifier = Modifier.springReflow(),
                label = "librarySourceGroups"
            ) { visibleGroups ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    visibleGroups.forEach { group ->
                        SourcePlaylistGroupCard(
                            group = group,
                            onPlaylistClick = { title -> stateHolder.openPlaylist(title) }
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
    onPlaylistClick: (String) -> Unit
) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .elasticClickable(
                            pressScale = 0.98f,
                            onClick = { onPlaylistClick(item.title) }
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CoverArt(
                        coverIndex = item.coverIndex,
                        size = 42.dp,
                        shape = CrShapes.sm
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
                            text = "${item.songCount} songs · ${item.detail}",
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
                text = subView.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = palette.inkPrimary,
                modifier = Modifier.weight(1f)
            )
            LevelBadge(text = "THIS APP")
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = contentPadding.calculateBottomPadding() + 20.dp
            )
        ) {
            when (subView) {
                LibrarySubView.LIKED_SONGS -> {
                    item(key = "liked_stat") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "412 songs · 4 sources",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                            Row(
                                modifier = Modifier
                                    .height(30.dp)
                                    .crShadow(CrElevationLevel.E1, CrShapes.sm)
                                    .clip(CrShapes.sm)
                                    .background(palette.surface)
                                    .elasticClickable(
                                        pressScale = 0.94f,
                                        onClick = { stateHolder.togglePlayPause() }
                                    )
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = palette.inkPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Shuffle",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                            }
                        }
                    }
                    items(count = uiState.songs.size, key = { uiState.songs[it].id }) { index ->
                        val song = uiState.songs[index]
                        SongRow(
                            song = song,
                            isCurrent = index == uiState.currentSongIndex,
                            isPlaying = uiState.isPlaying,
                            onClick = { stateHolder.playSong(index) }
                        )
                    }
                }

                LibrarySubView.SAVED_ALBUMS -> {
                    val rows = MockCloudRepository.albums.chunked(2)
                    items(count = rows.size, key = { "album_row_$it" }) { rowIndex ->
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
                                        onClick = { stateHolder.openPlaylist(album.title) },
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

                LibrarySubView.FOLLOWED_ARTISTS -> {
                    items(
                        count = MockCloudRepository.artists.size,
                        key = { MockCloudRepository.artists[it].name }
                    ) { index ->
                        val artist = MockCloudRepository.artists[index]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.98f,
                                    onClick = { stateHolder.openPlaylist(artist.name) }
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoverArt(
                                coverIndex = artist.coverIndex,
                                size = 48.dp,
                                shape = CircleShape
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
                                        text = "${artist.songCount} songs ·",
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

                LibrarySubView.MY_LISTS -> {
                    item(key = "new_playlist") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.98f,
                                    onClick = { stateHolder.openPlaylist("Late Night Focus") }
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CrShapes.sm)
                                    .border(1.5.dp, palette.inkPlaceholder, CrShapes.sm),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "New playlist",
                                    style = CrTextStyles.Body,
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Mix tracks from any source",
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted
                                )
                            }
                        }
                    }

                    items(
                        count = MockCloudRepository.playlists.size,
                        key = { MockCloudRepository.playlists[it].id }
                    ) { index ->
                        val playlist = MockCloudRepository.playlists[index]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.98f,
                                    onClick = { stateHolder.openPlaylist(playlist.title) }
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoverArt(
                                coverIndex = playlist.coverIndex,
                                size = 48.dp,
                                shape = CrShapes.sm
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.title,
                                    style = CrTextStyles.Body,
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${playlist.songCount} songs · ${playlist.subtitle}",
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = null,
                                tint = palette.inkSubtle,
                                modifier = Modifier.size(18.dp)
                            )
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
