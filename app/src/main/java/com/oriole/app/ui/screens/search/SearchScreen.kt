package com.oriole.app.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SearchDuplicateOption
import com.oriole.app.data.SourceType
import com.oriole.app.ui.components.AlbumCard
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.QualityTag
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SongRow
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.reflowContentTransform
import com.oriole.app.ui.motion.springReflow
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow

private val SearchChipItems = listOf(
    SourceFilterChipItem(null, "All", 46),
    SourceFilterChipItem(SourceType.NETEASE, "NetEase", 21),
    SourceFilterChipItem(SourceType.JELLYFIN, "Jellyfin", 12),
    SourceFilterChipItem(SourceType.NAVIDROME, "Navidrome", 9),
    SourceFilterChipItem(SourceType.LOCAL, "Local", 4)
)

/**
 * Cross-source unified search screen with elevated search bar, merged Top Result
 * duplicate source switcher, highlighted song matches, and album shelf.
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
    val query = uiState.searchQuery.trim()
    val sourceFilter = uiState.searchSourceFilter

    LaunchedEffect(uiState.searchQuery, uiState.netEaseSession.isConnected) {
        if (query.isBlank()) return@LaunchedEffect
        val isDefaultOffline = !uiState.netEaseSession.isConnected &&
            query.equals("midnight", ignoreCase = true) &&
            uiState.searchResults == MockCloudRepository.searchSongs
        if (isDefaultOffline) return@LaunchedEffect
        delay(280L)
        stateHolder.performSearch(query)
    }

    val selectedCopy = remember(uiState.selectedDuplicateSource) {
        MockCloudRepository.duplicateOptions.firstOrNull { it.source == uiState.selectedDuplicateSource }
            ?: MockCloudRepository.duplicateOptions.first()
    }

    val matchingSongs = remember(uiState.searchResults, query, sourceFilter, uiState.netEaseSession.isConnected) {
        val pool = if (uiState.netEaseSession.isConnected || query.equals("midnight", ignoreCase = true)) {
            uiState.searchResults
        } else if (query.isEmpty()) {
            MockCloudRepository.searchSongs
        } else {
            val localMatches = (MockCloudRepository.searchSongs + MockCloudRepository.songs).filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true)
            }
            (uiState.searchResults + localMatches).distinctBy { it.id }
        }
        val filtered = pool.filter { sourceFilter == null || it.source == sourceFilter }
        filtered.ifEmpty { pool }
    }

    val topSong = remember(matchingSongs, uiState.songs, query, uiState.netEaseSession.isConnected) {
        if (uiState.netEaseSession.isConnected && matchingSongs.isNotEmpty() && !query.equals("midnight", ignoreCase = true)) {
            matchingSongs.first()
        } else {
            uiState.songs.first()
        }
    }

    val matchingAlbums = remember(sourceFilter) {
        val defaults = listOf(
            MockCloudRepository.albums[0],
            MockCloudRepository.albums[5],
            MockCloudRepository.albums[1]
        )
        defaults.filter { sourceFilter == null || it.source == sourceFilter }.ifEmpty { defaults }
    }

    Column(
        modifier = modifier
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
                    .elasticClickable(pressScale = 0.90f, onClick = { stateHolder.navigateBack() }),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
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
                            text = "Search songs, albums, sources...",
                            fontSize = 15.sp,
                            color = palette.inkSubtle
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
                if (uiState.searchQuery.isNotEmpty()) {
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
                            contentDescription = "Clear search",
                            tint = palette.inkSubtle,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        SourceFilterChips(
            items = SearchChipItems,
            selectedSource = uiState.searchSourceFilter,
            onSelect = { stateHolder.setSearchSourceFilter(it) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = contentPadding.calculateBottomPadding() + 20.dp
            )
        ) {
            item(key = "top_result_header", contentType = "section_header") {
                SectionHeader(
                    title = "Top result",
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            item(key = "top_result_card", contentType = "top_result") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .springReflow(motion)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CoverArt(
                            coverIndex = topSong.coverIndex,
                            size = 64.dp,
                            shape = CrShapes.sm,
                            elevation = CrElevationLevel.E2,
                            coverUrl = topSong.coverUrl
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = topSong.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Song · ${topSong.artist} · ${MockCloudRepository.formatDuration(topSong.durationSec)}",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            AnimatedContent(
                                targetState = selectedCopy,
                                transitionSpec = { reflowContentTransform(motion) },
                                label = "topResultCopyBadge"
                            ) { copy ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SourceBadge(source = copy.source)
                                    QualityTag(quality = copy.quality)
                                }
                            }
                        }

                        val isTopPlaying = uiState.currentSong.id == topSong.id && uiState.isPlaying
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .crShadow(CrElevationLevel.E2, CrShapes.sm)
                                .clip(CrShapes.sm)
                                .background(palette.inkPrimary)
                                .elasticClickable(
                                    pressScale = 0.90f,
                                    onClick = { stateHolder.playSong(topSong) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isTopPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play top result",
                                tint = palette.surface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp, end = 2.dp, top = 14.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AVAILABLE IN 3 SOURCES · MERGED",
                            style = CrTextStyles.Overline,
                            color = palette.inkSubtle
                        )
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = palette.inkSubtle,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    MockCloudRepository.duplicateOptions.forEach { option ->
                        DuplicateSourceOptionRow(
                            option = option,
                            selected = uiState.selectedDuplicateSource == option.source,
                            onSelect = { stateHolder.selectDuplicateSource(option.source) }
                        )
                    }
                }
            }

            item(key = "songs_header", contentType = "section_header") {
                SectionHeader(
                    title = "Songs",
                    actionLabel = if (uiState.isSearching) "Searching…" else "See all ${matchingSongs.size}"
                )
            }

            itemsIndexed(
                items = matchingSongs,
                key = { _, song -> "search_song_${song.id}" },
                contentType = { _, _ -> "song_row" }
            ) { _, song ->
                val isCurrent = uiState.currentSong.id == song.id
                SongRow(
                    song = song,
                    isCurrent = isCurrent,
                    isPlaying = uiState.isPlaying,
                    highlightQuery = query.ifEmpty { null },
                    modifier = Modifier.animateItem(
                        placementSpec = if (motion.isEnabled) motion.placementSpring else null
                    ),
                    onClick = { stateHolder.playSong(song) }
                )
            }

            item(key = "albums_header", contentType = "section_header") {
                SectionHeader(
                    title = "Albums",
                    actionLabel = "See all"
                )
            }

            item(key = "albums_row", contentType = "albums_shelf") {
                val albumsListState = rememberLazyListState()
                val placementSpec = if (motion.isEnabled) motion.placementSpring else null
                LazyRow(
                    state = albumsListState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = matchingAlbums,
                        key = { it.id },
                        contentType = { "album_card" }
                    ) { album ->
                        AlbumCard(
                            album = album,
                            coverSize = 116.dp,
                            onClick = { stateHolder.openPlaylist(album.title) },
                            modifier = Modifier.animateItem(placementSpec = placementSpec)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateSourceOptionRow(
    option: SearchDuplicateOption,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val rowBg by animateColorAsState(
        targetValue = if (selected) palette.canvas else palette.surface,
        animationSpec = motion.tweenSpec(200, MotionSpecs.EmphasizedEasing),
        label = "dupOptBg"
    )
    val radioBorder by animateColorAsState(
        targetValue = if (selected) palette.inkPrimary else palette.inkPlaceholder,
        animationSpec = motion.tweenSpec(180),
        label = "dupRadioBorder"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CrShapes.sm)
            .background(rowBg)
            .elasticClickable(pressScale = 0.98f, onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(width = 1.5.dp, color = radioBorder, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette.inkPrimary)
                )
            }
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SourceBadge(source = option.source)
            QualityTag(quality = option.quality)
            Text(
                text = option.detail,
                fontSize = 11.5.sp,
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (option.isBest) {
            Box(
                modifier = Modifier
                    .clip(CrShapes.xs)
                    .background(palette.accent.copy(alpha = 0.10f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Best",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent
                )
            }
        }
    }
}
