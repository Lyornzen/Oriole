package com.oriole.app.ui.screens.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.LikedRecommendation
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow

private val HomeChipItems = listOf(
    SourceFilterChipItem(null, "All"),
    SourceFilterChipItem(SourceType.NETEASE, "NetEase"),
    SourceFilterChipItem(SourceType.NAVIDROME, "Navidrome"),
    SourceFilterChipItem(SourceType.JELLYFIN, "Jellyfin"),
    SourceFilterChipItem(SourceType.LOCAL, "Local")
)

/**
 * Aggregated cloud feed home screen with top recommendation cards, 3-row snapping
 * "Picked for you" pager, Radar & Recommended shelves, and connected cloud status.
 */
@Composable
fun HomeScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

    val filter = uiState.homeSourceFilter
    val topCards = remember(filter, uiState.homeCloudTopCards) {
        uiState.homeCloudTopCards.filter { filter == null || it.source == filter }
            .ifEmpty { uiState.homeCloudTopCards }
    }
    val pickList = remember(uiState.cloudPage, filter, uiState.songs) {
        uiState.filteredPickedRecommendations
    }
    val pickColumns = remember(pickList) { pickList.chunked(3) }
    val radars = remember(filter, uiState.homeRadarPlaylists) {
        uiState.homeRadarPlaylists.filter { filter == null || it.source == filter }
            .ifEmpty { uiState.homeRadarPlaylists }
    }
    val recommended = remember(filter, uiState.homeRecommendedPlaylists) {
        uiState.homeRecommendedPlaylists.filter { filter == null || it.source == filter }
            .ifEmpty { uiState.homeRecommendedPlaylists }
    }
    val cloudRows = remember {
        MockCloudRepository.connectedSources.filter { it.source != SourceType.LOCAL }
    }
    val cloudFeedAlpha = if (uiState.isCloudRefreshing) 0.45f else 1f
    val placementSpec = if (motion.isEnabled) motion.placementSpring else null

    val topCardsListState = rememberLazyListState()
    val pickedListState = rememberLazyListState()
    val pickedFlingBehavior = rememberSnapFlingBehavior(lazyListState = pickedListState)
    val radarListState = rememberLazyListState()
    val recommendedListState = rememberLazyListState()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 18.dp
        )
    ) {
        item(key = "home_header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "CLOUD SYNCED · NOV 28",
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Good evening",
                        style = CrTextStyles.Display,
                        color = palette.inkPrimary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .crShadow(CrElevationLevel.E1, CrShapes.sm)
                            .clip(CrShapes.sm)
                            .background(palette.surface)
                            .elasticClickable(
                                pressScale = 0.90f,
                                onClick = { stateHolder.refreshCloudFeed() }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        RefreshSpinIcon(
                            isRefreshing = uiState.isCloudRefreshing,
                            tint = palette.inkSecondary,
                            size = 17.dp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .crShadow(CrElevationLevel.E1, CrShapes.sm)
                            .clip(CrShapes.sm)
                            .background(palette.surface)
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
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .crShadow(CrElevationLevel.E1, CircleShape)
                            .clip(CircleShape)
                            .drawWithCache {
                                val avBrush = Brush.linearGradient(
                                    colors = listOf(Color(0xFFCDD0D6), Color(0xFF8F949D)),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                )
                                onDrawBehind { drawRect(brush = avBrush) }
                            }
                            .elasticClickable(
                                pressScale = 0.92f,
                                onClick = { stateHolder.navigateTo(AppDestination.ME) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "L",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item(key = "home_chips", contentType = "chips") {
            SourceFilterChips(
                items = HomeChipItems,
                selectedSource = uiState.homeSourceFilter,
                onSelect = { stateHolder.setHomeSourceFilter(it) }
            )
        }

        item(key = "home_top_cards", contentType = "top_cards") {
            LazyRow(
                state = topCardsListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = cloudFeedAlpha },
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = topCards,
                    key = { it.id },
                    contentType = { "top_card" }
                ) { card ->
                    CloudTopRecommendationCard(
                        card = card,
                        onPlayClick = { stateHolder.playSong(card.songIndex) },
                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                    )
                }
            }
        }

        item(key = "home_picked_header", contentType = "section_header") {
            SectionHeader(
                title = "Picked for you",
                modifier = Modifier
                    .graphicsLayer { alpha = cloudFeedAlpha }
                    .padding(top = 0.dp),
                leadingExtra = {
                    val firstSongIndex = pickList.firstOrNull()?.songIndex ?: 0
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .crShadow(CrElevationLevel.E1, CrShapes.xs)
                            .clip(CrShapes.xs)
                            .background(palette.inkPrimary)
                            .elasticClickable(
                                pressScale = 0.88f,
                                onClick = { stateHolder.playSong(firstSongIndex) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play picked",
                            tint = palette.surface,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                },
                trailingContent = {
                    Row(
                        modifier = Modifier
                            .clip(CrShapes.xs)
                            .elasticClickable(
                                pressScale = 0.92f,
                                onClick = { stateHolder.refreshCloudFeed() }
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        RefreshSpinIcon(
                            isRefreshing = uiState.isCloudRefreshing,
                            tint = palette.inkMuted,
                            size = 14.dp
                        )
                        Text(
                            text = "Refresh",
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            )
        }

        item(key = "home_picked_pager", contentType = "picked_pager") {
            LazyRow(
                state = pickedListState,
                flingBehavior = pickedFlingBehavior,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = cloudFeedAlpha },
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = pickColumns,
                    key = { col -> col.joinToString("-") { it.songIndex.toString() } },
                    contentType = { "pick_column" }
                ) { col ->
                    Column(
                        modifier = Modifier
                            .width(288.dp)
                            .animateItem(placementSpec = placementSpec),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        col.forEach { rec ->
                            val song = uiState.songs.getOrElse(rec.songIndex) { uiState.songs.first() }
                            val isCurrent = rec.songIndex == uiState.currentSongIndex
                            PickedSongRow(
                                song = song,
                                recommendation = rec,
                                isCurrent = isCurrent,
                                isPlaying = uiState.isPlaying,
                                onClick = { stateHolder.playSong(rec.songIndex) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "home_radar_header", contentType = "section_header") {
            SectionHeader(
                title = "Lyorn's Radar",
                actionLabel = "Cloud",
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) }
            )
        }

        item(key = "home_radar_shelf", contentType = "radar_shelf") {
            LazyRow(
                state = radarListState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = radars,
                    key = { it.id },
                    contentType = { "radar_card" }
                ) { radar ->
                    RadarPlaylistCard(
                        radar = radar,
                        onClick = {
                            stateHolder.openPlaylist(
                                title = radar.label.replace("\n", " "),
                                playlistId = radar.id,
                                source = radar.source
                            )
                        },
                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                    )
                }
            }
        }

        item(key = "home_recommended_header", contentType = "section_header") {
            SectionHeader(
                title = "Recommended playlists",
                actionLabel = "See all",
                onActionClick = { stateHolder.navigateTo(AppDestination.LIBRARY) }
            )
        }

        item(key = "home_recommended_shelf", contentType = "recommended_shelf") {
            LazyRow(
                state = recommendedListState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = recommended,
                    key = { it.id },
                    contentType = { "recommended_card" }
                ) { rec ->
                    RecommendedPlaylistCard(
                        playlist = rec,
                        onClick = {
                            stateHolder.openPlaylist(
                                title = rec.caption.substringBefore(" ·"),
                                playlistId = rec.id,
                                source = rec.source
                            )
                        },
                        modifier = Modifier.animateItem(placementSpec = placementSpec)
                    )
                }
            }
        }

        item(key = "home_cloud_sources_header", contentType = "section_header") {
            SectionHeader(
                title = "Cloud sources",
                actionLabel = "Manage",
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) }
            )
        }

        item(key = "home_cloud_sources_card", contentType = "cloud_sources_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .crShadow(CrElevationLevel.E1, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.surface)
                    .padding(vertical = 4.dp)
            ) {
                cloudRows.forEachIndexed { index, src ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .elasticClickable(
                                pressScale = 0.98f,
                                onClick = { stateHolder.navigateTo(AppDestination.ME) }
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.source.displayName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (src.isSynced) CrColors.StatusGreen else CrColors.StatusAmber)
                                )
                                val statusLabel = when {
                                    src.source == SourceType.NETEASE && uiState.netEaseSession.isConnected ->
                                        "Signed in · ${uiState.netEaseSession.account?.nickname ?: "NetEase"}"
                                    src.isSynced -> src.statusText
                                    else -> "${src.statusText} · ${(src.syncProgress * 100).toInt()}%"
                                }
                                Text(
                                    text = statusLabel,
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted
                                )
                            }
                        }
                        Text(
                            text = "${formatCommaNumber(src.trackCount)} tracks",
                            fontSize = 12.sp,
                            color = palette.inkSubtle
                        )
                    }
                    if (index < cloudRows.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = palette.line,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Only creates an infinite spin transition while [isRefreshing] is true and motion is enabled.
 */
@Composable
private fun RefreshSpinIcon(
    isRefreshing: Boolean,
    tint: Color,
    size: androidx.compose.ui.unit.Dp
) {
    val motion = LocalMotionConfig.current
    val spinDegrees = if (isRefreshing && motion.isEnabled) {
        val transition = rememberInfiniteTransition(label = "refreshSpin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = motion.tweenDuration(550), easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refreshSpinDeg"
        )
        deg
    } else {
        0f
    }
    Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = "Refresh",
        tint = tint,
        modifier = Modifier
            .size(size)
            .rotate(spinDegrees)
    )
}

@Composable
private fun CloudTopRecommendationCard(
    card: CloudTopCard,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val coverPalette = remember(card.coverIndex) { coverPaletteFor(card.coverIndex) }
    val secAlpha = if (palette.isDark) 0.22f else 0.17f
    val hiAlpha = if (palette.isDark) 0.08f else 0.12f

    Column(
        modifier = modifier
            .size(width = 152.dp, height = 150.dp)
            .crShadow(CrElevationLevel.E2, CrShapes.md)
            .clip(CrShapes.md)
            .drawWithCache {
                val cardBg = Brush.radialGradient(
                    colors = listOf(
                        coverPalette.secondary.copy(alpha = secAlpha),
                        coverPalette.highlight.copy(alpha = hiAlpha),
                        palette.surface
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.12f),
                    radius = size.maxDimension * 1.1f
                )
                onDrawBehind { drawRect(brush = cardBg) }
            }
            .elasticClickable(pressScale = 0.96f, onClick = onPlayClick)
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 17.sp,
                    letterSpacing = (-0.4).sp,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                SourceBadge(source = card.source)
            }
            Spacer(modifier = Modifier.width(6.dp))
            CoverArt(
                coverIndex = card.coverIndex,
                size = 66.dp,
                shape = CrShapes.sm,
                elevation = CrElevationLevel.E2,
                coverUrl = card.coverUrl
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = card.subtitle,
                    fontSize = 10.5.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .crShadow(CrElevationLevel.E1, CrShapes.xs)
                    .clip(CrShapes.xs)
                    .background(palette.inkPrimary)
                    .elasticClickable(pressScale = 0.88f, onClick = onPlayClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play ${card.label}",
                    tint = palette.surface,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun PickedSongRow(
    song: Song,
    recommendation: LikedRecommendation,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val palette = CrTheme.palette
    val tagShape = remember { RoundedCornerShape(4.dp) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CrShapes.sm)
            .elasticClickable(pressScale = 0.97f, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CoverArt(
            coverIndex = song.coverIndex,
            size = 44.dp,
            shape = CrShapes.xs,
            elevation = CrElevationLevel.E1,
            isPlayingOverlay = isCurrent,
            isPlaying = isPlaying,
            coverUrl = song.coverUrl
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) palette.accent else palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val tagBg = if (recommendation.isAccentTag) {
                    palette.accent.copy(alpha = 0.10f)
                } else {
                    palette.surface
                }
                val tagText = if (recommendation.isAccentTag) palette.accent else palette.inkMuted
                Box(
                    modifier = Modifier
                        .clip(tagShape)
                        .background(tagBg)
                        .then(
                            if (!recommendation.isAccentTag) {
                                Modifier.border(1.dp, palette.inkBorder, tagShape)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = recommendation.tag,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tagText,
                        lineHeight = 13.sp,
                        maxLines = 1
                    )
                }
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SourceBadge(source = song.source)
            }
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CrShapes.xs)
                .elasticClickable(pressScale = 0.88f, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isCurrent && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = palette.inkSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun RadarPlaylistCard(
    radar: RadarPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    Column(
        modifier = modifier
            .width(122.dp)
            .elasticClickable(pressScale = 0.95f, onClick = onClick)
    ) {
        CoverArt(
            coverIndex = radar.coverIndex,
            size = 122.dp,
            shape = CrShapes.md,
            elevation = CrElevationLevel.E2,
            coverUrl = radar.coverUrl
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .clip(CrShapes.xs)
                    .background(CrColors.Ink900.copy(alpha = 0.44f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = radar.playCountLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(66.dp)
                    .drawWithCache {
                        val scrim = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CrColors.Ink900.copy(alpha = 0.68f))
                        )
                        onDrawBehind { drawRect(brush = scrim) }
                    }
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = radar.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 15.sp,
                    letterSpacing = (-0.2).sp,
                    color = Color.White
                )
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = radar.caption,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp,
            color = palette.inkPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        SourceBadge(source = radar.source)
    }
}

@Composable
private fun RecommendedPlaylistCard(
    playlist: RecommendedPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val badgeShape = remember { RoundedCornerShape(4.dp) }
    Column(
        modifier = modifier
            .width(122.dp)
            .elasticClickable(pressScale = 0.95f, onClick = onClick)
    ) {
        CoverArt(
            coverIndex = playlist.coverIndex,
            size = 122.dp,
            shape = CrShapes.md,
            elevation = CrElevationLevel.E2,
            coverUrl = playlist.coverUrl
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .drawWithCache {
                        val scrim = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CrColors.Ink900.copy(alpha = 0.62f))
                        )
                        onDrawBehind { drawRect(brush = scrim) }
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(15.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .crShadow(CrElevationLevel.E1, badgeShape)
                    .clip(badgeShape)
                    .background(Color.White.copy(alpha = 0.94f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = playlist.tag,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CrColors.Ink900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = playlist.caption,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp,
            color = palette.inkPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        SourceBadge(source = playlist.source)
    }
}

private fun formatCommaNumber(value: Int): String =
    value.toString().reversed().chunked(3).joinToString(",").reversed()
