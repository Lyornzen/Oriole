package com.oriole.app.ui.screens.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.MoreVert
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
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LibrarySubView
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SourcePlaylistGroup
import com.oriole.app.data.SourcePlaylistItem
import com.oriole.app.data.SourceType
import com.oriole.app.ui.components.AlbumCard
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
 * - Level 1: Favourites (This app) with elevated Liked Songs hero card, 3-col drill-down tiles,
 *   plus Import from source playlists & drag-to-sort inside Liked Songs.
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
    val totalSourcePlaylists = remember(uiState.sourcePlaylistGroups) {
        uiState.sourcePlaylistGroups.sumOf { it.items.size }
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
    val likedSourceCount = remember(likedSongs) {
        likedSongs.map { it.source }.distinct().size.coerceAtLeast(1)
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
        item(key = "lib_header", contentType = "header") {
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

        item(key = "lib_fav_header", contentType = "section_header") {
            SectionHeader(
                title = "Favourites",
                modifier = Modifier.padding(top = 6.dp),
                trailingContent = { LevelBadge(text = "THIS APP") }
            )
        }

        item(key = "lib_fav_hero", contentType = "fav_hero") {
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
                        text = "${likedSongs.size} songs · $likedSourceCount sources",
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

        item(key = "lib_fav_tiles", contentType = "fav_tiles") {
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

        item(key = "lib_sep", contentType = "divider") {
            HorizontalDivider(
                thickness = 1.dp,
                color = palette.inkBorder.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 2.dp)
            )
        }

        item(key = "lib_sources_header", contentType = "section_header") {
            SectionHeader(
                title = "From sources",
                actionLabel = "$totalSourcePlaylists playlists",
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) },
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        item(key = "lib_source_chips", contentType = "chips") {
            SourceFilterChips(
                items = LibraryChipItems,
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
                onPlaylistClick = { title, playlistId ->
                    stateHolder.openPlaylist(title = title, playlistId = playlistId, source = group.source)
                },
                modifier = Modifier.animateItem(
                    placementSpec = if (motion.isEnabled) motion.placementSpring else null
                )
            )
        }
    }
}

@Composable
private fun SourcePlaylistGroupCard(
    group: SourcePlaylistGroup,
    onPlaylistClick: (title: String, playlistId: String) -> Unit,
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .elasticClickable(
                            pressScale = 0.98f,
                            onClick = { onPlaylistClick(item.title, item.id) }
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
    val motion = LocalMotionConfig.current

    var isSortMode by remember(subView) { mutableStateOf(false) }
    var isImportSheetOpen by remember(subView) { mutableStateOf(false) }
    var importBannerText by remember(subView) { mutableStateOf<String?>(null) }
    var importBannerTick by remember(subView) { mutableIntStateOf(0) }

    var draggingSongId by remember(subView) { mutableStateOf<String?>(null) }
    var dragOffsetY by remember(subView) { mutableFloatStateOf(0f) }

    val likedSongs = uiState.likedSongs
    val latestLikedSongs by rememberUpdatedState(likedSongs)
    val likedSourceCount = remember(likedSongs) {
        likedSongs.map { it.source }.distinct().size.coerceAtLeast(1)
    }
    val draggingIndex = remember(draggingSongId, likedSongs) {
        draggingSongId?.let { id -> likedSongs.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
    }

    LaunchedEffect(importBannerTick) {
        if (importBannerTick > 0) {
            delay(2600)
            importBannerText = null
        }
    }

    val listState = rememberLazyListState()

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
                                Text(
                                    text = "${likedSongs.size} songs · $likedSourceCount sources",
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
                                        label = "Import",
                                        icon = Icons.Rounded.Download,
                                        highlighted = false,
                                        onClick = { isImportSheetOpen = true }
                                    )
                                    LibraryActionChip(
                                        label = if (isSortMode) "Done" else "Sort",
                                        icon = if (isSortMode) Icons.Rounded.Check else Icons.Rounded.Sort,
                                        highlighted = isSortMode,
                                        onClick = {
                                            isSortMode = !isSortMode
                                            draggingSongId = null
                                            dragOffsetY = 0f
                                        }
                                    )
                                    LibraryActionChip(
                                        label = "Shuffle",
                                        icon = Icons.Rounded.Shuffle,
                                        highlighted = false,
                                        onClick = { stateHolder.togglePlayPause() }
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
                                                .clip(CircleShape)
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
                            val masterIndex = remember(song.id, uiState.songs) {
                                uiState.songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                            }
                            val isCurrent = song.id == uiState.currentSong.id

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
                                modifier = rowModifier,
                                onClick = {
                                    if (!isSortMode) {
                                        stateHolder.playSong(masterIndex)
                                    }
                                }
                            )
                        }
                    }

                    LibrarySubView.SAVED_ALBUMS -> {
                        val rows = MockCloudRepository.albums.chunked(2)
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
                            items = MockCloudRepository.artists,
                            key = { it.name },
                            contentType = { "artist_row" }
                        ) { artist ->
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
                        item(key = "new_playlist", contentType = "new_playlist") {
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
                            items = MockCloudRepository.playlists,
                            key = { it.id },
                            contentType = { "playlist_row" }
                        ) { playlist ->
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

        ImportSourcePlaylistSheet(
            visible = isImportSheetOpen && subView == LibrarySubView.LIKED_SONGS,
            groups = uiState.sourcePlaylistGroups,
            existingLikedIds = uiState.likedSongIds.toSet(),
            onImportPlaylist = { item ->
                val isRemoteAsync = item.songIds.isEmpty() && item.id.startsWith("netease_")
                val added = stateHolder.importPlaylistToLiked(item)
                isImportSheetOpen = false
                importBannerText = when {
                    isRemoteAsync -> "Syncing tracks from ${item.title}…"
                    added > 0 -> "Imported $added ${if (added == 1) "song" else "songs"} from ${item.title}"
                    else -> "All tracks from ${item.title} already in Liked Songs"
                }
                importBannerTick++
            },
            onDismiss = { isImportSheetOpen = false }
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
    existingLikedIds: Set<String>,
    onImportPlaylist: (SourcePlaylistItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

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
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    }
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
                    Column {
                        Text(
                            text = "Import to Liked Songs",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Choose an external source playlist",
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

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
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
                                    val isRemoteAsync = item.songIds.isEmpty() && item.id.startsWith("netease_")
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
                                                "${item.songCount} tracks"
                                            } else {
                                                "${item.songIds.size} importable"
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
                                                    isRemoteAsync -> "Import"
                                                    newCount > 0 -> "+$newCount"
                                                    else -> "Synced"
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
