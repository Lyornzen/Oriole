package com.oriole.app.ui.screens.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.CloudTopCard
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import com.oriole.app.ui.components.ArtistPickerSheet
import com.oriole.app.ui.components.CoverArt
import com.oriole.app.ui.components.QualityTag
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SongOptionsMenuButton
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.SourceFilterChipItem
import com.oriole.app.ui.components.SourceFilterChips
import com.oriole.app.ui.components.rememberRemoteCover
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow

/**
 * Aggregated cloud feed home screen backed exclusively by live NetEase PC EAPI / custom server
 * feeds with left-edge snap alignment, double-tap scroll-to-top, and localized UI.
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
    val strings = LocalAppStrings.current

    val chipItems = remember(strings.filterAll, strings.sourceBilibili, strings.sourceQqMusic) {
        listOf(
            SourceFilterChipItem(null, strings.filterAll),
            SourceFilterChipItem(SourceType.NETEASE, SourceType.NETEASE.displayName),
            SourceFilterChipItem(SourceType.BILIBILI, strings.sourceBilibili),
            SourceFilterChipItem(SourceType.QQMUSIC, strings.sourceQqMusic)
        )
    }

    val filter = uiState.homeSourceFilter
    val topCards = remember(filter, uiState.homeCloudTopCards) {
        uiState.homeCloudTopCards.filter { filter == null || it.source == filter }
    }
    val pickSongs = remember(uiState.cloudPage, filter, uiState.homeRecommendedSongs) {
        uiState.filteredHomeRecommendedSongs
    }
    val pickColumns = remember(pickSongs) { pickSongs.chunked(3) }
    val radars = remember(filter, uiState.homeRadarPlaylists) {
        uiState.homeRadarPlaylists.filter { filter == null || it.source == filter }
    }
    val recommended = remember(filter, uiState.homeRecommendedPlaylists) {
        uiState.homeRecommendedPlaylists.filter { filter == null || it.source == filter }
    }

    val hasAnyFeedContent = topCards.isNotEmpty() ||
        pickSongs.isNotEmpty() ||
        radars.isNotEmpty() ||
        recommended.isNotEmpty()

    val cloudFeedAlpha = if (uiState.isCloudRefreshing) 0.45f else 1f
    val placementSpec = if (motion.isEnabled) motion.placementSpring else null

    val mainListState = rememberLazyListState()
    val topCardsListState = rememberLazyListState()
    val pickedListState = rememberLazyListState()
    val pickedFlingBehavior = rememberSnapFlingBehavior(
        lazyListState = pickedListState,
        snapPosition = SnapPosition.Start
    )
    val radarListState = rememberLazyListState()
    val recommendedListState = rememberLazyListState()

    LaunchedEffect(uiState.homeScrollToTopTrigger) {
        if (uiState.homeScrollToTopTrigger > 0) {
            mainListState.animateScrollToItem(0)
        }
    }

    val session = uiState.netEaseSession
    val biliSession = uiState.biliSession
    val qqSession = uiState.qqSession
    val account = session.account
    val biliAccount = biliSession.account
    val qqAccount = qqSession.account
    val avatarBitmap = rememberRemoteCover(
        coverUrl = when {
            session.isConnected -> account?.avatarUrl
            biliSession.isConnected -> biliAccount?.faceUrl
            qqSession.isConnected -> qqAccount?.avatarUrl
            else -> null
        },
        maxSizePx = 128
    )

    var artistPickerSong by remember { mutableStateOf<Song?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = mainListState,
            modifier = Modifier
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
                Column(modifier = Modifier.weight(1f)) {
                    val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE
                    val overlineText = buildList {
                        if (session.isConnected && account != null) add(account.nickname)
                        if (biliSession.isConnected && biliAccount != null) add(biliAccount.uname)
                        if (qqSession.isConnected && qqAccount != null) add(qqAccount.nickname)
                    }.let { connectedNames ->
                        when {
                            connectedNames.size > 1 -> connectedNames.joinToString(" · ").uppercase()
                            session.isConnected && account != null ->
                                "${strings.homeOverlineConnected.uppercase()} · ${account.nickname.uppercase()}"
                            biliSession.isConnected && biliAccount != null ->
                                "${strings.sourceBilibili.uppercase()} · ${biliAccount.uname.uppercase()}"
                            qqSession.isConnected && qqAccount != null ->
                                "${strings.sourceQqMusic.uppercase()} · ${qqAccount.nickname.uppercase()}"
                            else ->
                                "${strings.homeOverlineGuest.uppercase()} · ${strings.sourceBilibili.uppercase()} · ${strings.sourceQqMusic.uppercase()}"
                        }
                    }
                    Text(
                        text = overlineText,
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.navHome,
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
                            contentDescription = strings.search,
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
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap,
                                contentDescription = account?.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (session.isConnected && account != null) {
                            Text(
                                text = account.nickname.firstOrNull()?.uppercaseChar()?.toString() ?: "N",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else if (biliSession.isConnected && biliAccount != null) {
                            Text(
                                text = biliAccount.uname.firstOrNull()?.uppercaseChar()?.toString() ?: "B",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = strings.me,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "home_chips", contentType = "chips") {
            SourceFilterChips(
                items = chipItems,
                selectedSource = uiState.homeSourceFilter,
                onSelect = { stateHolder.setHomeSourceFilter(it) }
            )
        }

        if (uiState.isLoadingHome && !hasAnyFeedContent) {
            item(key = "home_loading_skeleton", contentType = "loading_skeleton") {
                HomeLoadingSkeleton(loadingLabel = strings.loadingNetEaseFeed)
            }
        } else if (uiState.homeError != null && !hasAnyFeedContent) {
            item(key = "home_error_card", contentType = "error_card") {
                HomeErrorRetryCard(
                    title = strings.noTracksLoaded,
                    errorMessage = uiState.homeError,
                    retryLabel = strings.retry,
                    settingsLabel = strings.openMeToSignIn,
                    onRetry = { stateHolder.refreshCloudFeed() },
                    onOpenSignIn = { stateHolder.navigateTo(AppDestination.ME) }
                )
            }
        } else {
            if (topCards.isNotEmpty()) {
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
                            val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE
                            val dailyTracks = uiState.homeDailySongs.ifEmpty { uiState.homeRecommendedSongs }
                            val fmTracks = uiState.homeFmSongs.ifEmpty { uiState.homeRecommendedSongs }
                            val displayCard = when (card.id) {
                                "ne_top_daily" -> card.copy(
                                    title = if (isZh) "每日\n30首" else card.title,
                                    label = strings.daily30
                                )
                                "ne_top_fm" -> card.copy(
                                    title = if (isZh) "私人\n漫游" else card.title,
                                    label = strings.cloudFm
                                )
                                "bili_top_hot" -> card.copy(
                                    title = if (isZh) "B站\n热门" else card.title,
                                    label = strings.biliMusicHot
                                )
                                "qq_top_daily" -> card.copy(
                                    title = if (isZh) "QQ\n日推" else card.title,
                                    label = strings.qqDaily30
                                )
                                "qq_top_radar" -> card.copy(
                                    title = if (isZh) "QQ\n雷达" else card.title,
                                    label = strings.qqRadar
                                )
                                else -> card
                            }
                            val qqDailyTracks = remember(uiState.homeDailySongs) {
                                uiState.homeDailySongs.filter { it.source == SourceType.QQMUSIC }
                            }
                            val qqRadarTracks = remember(uiState.homeFmSongs) {
                                uiState.homeFmSongs.filter { it.source == SourceType.QQMUSIC }
                            }
                            val onCardClick: () -> Unit = {
                                when {
                                    card.id == "ne_top_daily" -> stateHolder.openLocalSongList(
                                        title = strings.daily30,
                                        overline = strings.cloudPlaylistOverline,
                                        songs = dailyTracks,
                                        coverUrl = card.coverUrl
                                    )
                                    card.id == "ne_top_fm" -> stateHolder.openLocalSongList(
                                        title = strings.cloudFm,
                                        overline = strings.cloudPlaylistOverline,
                                        songs = fmTracks,
                                        coverUrl = card.coverUrl,
                                        isPrivateFm = true
                                    )
                                    card.id == "qq_top_daily" -> stateHolder.openLocalSongList(
                                        title = displayCard.label,
                                        overline = strings.cloudPlaylistOverline,
                                        songs = qqDailyTracks.ifEmpty { dailyTracks },
                                        coverUrl = card.coverUrl
                                    )
                                    card.id == "qq_top_radar" -> stateHolder.openLocalSongList(
                                        title = displayCard.label,
                                        overline = strings.cloudPlaylistOverline,
                                        songs = qqRadarTracks.ifEmpty { fmTracks },
                                        coverUrl = card.coverUrl
                                    )
                                    card.id == "bili_top_hot" || card.source == SourceType.BILIBILI -> {
                                        val targetId = if (card.id.startsWith("bili_rank_")) card.id else "bili_rank_hot"
                                        stateHolder.openPlaylist(
                                            title = displayCard.label,
                                            playlistId = targetId,
                                            source = SourceType.BILIBILI,
                                            coverUrl = card.coverUrl,
                                            overline = strings.cloudPlaylistOverline
                                        )
                                    }
                                    card.id.startsWith("netease_") || card.id.startsWith("qq_") -> {
                                        stateHolder.openPlaylist(
                                            title = card.label,
                                            playlistId = card.id,
                                            source = card.source,
                                            coverUrl = card.coverUrl,
                                            overline = strings.cloudPlaylistOverline
                                        )
                                    }
                                    else -> {
                                        val targetSong = uiState.homeRecommendedSongs.getOrNull(card.songIndex)
                                            ?: uiState.songs.getOrNull(card.songIndex)
                                        if (targetSong != null) {
                                            stateHolder.playSong(targetSong)
                                        } else {
                                            stateHolder.refreshCloudFeed()
                                        }
                                    }
                                }
                            }
                            val onQuickPlay: () -> Unit = {
                                when (card.id) {
                                    "ne_top_daily" -> {
                                        if (dailyTracks.isNotEmpty()) {
                                            stateHolder.playFromList(dailyTracks, 0)
                                        } else {
                                            stateHolder.refreshCloudFeed()
                                        }
                                    }
                                    "ne_top_fm" -> {
                                        if (fmTracks.isNotEmpty()) {
                                            stateHolder.playFromList(fmTracks, 0, isPrivateFm = true)
                                        } else {
                                            stateHolder.refreshCloudFeed()
                                        }
                                    }
                                    "qq_top_daily" -> {
                                        val list = qqDailyTracks.ifEmpty { dailyTracks }
                                        if (list.isNotEmpty()) stateHolder.playFromList(list, 0)
                                        else stateHolder.refreshCloudFeed()
                                    }
                                    "qq_top_radar" -> {
                                        val list = qqRadarTracks.ifEmpty { fmTracks }
                                        if (list.isNotEmpty()) stateHolder.playFromList(list, 0)
                                        else stateHolder.refreshCloudFeed()
                                    }
                                    else -> onCardClick()
                                }
                            }
                            CloudTopRecommendationCard(
                                card = displayCard,
                                onCardClick = onCardClick,
                                onPlayClick = onQuickPlay,
                                modifier = Modifier.animateItem(placementSpec = placementSpec)
                            )
                        }
                    }
                }
            }

            if (pickColumns.isNotEmpty()) {
                item(key = "home_picked_header", contentType = "section_header") {
                    SectionHeader(
                        title = strings.pickedForYou,
                        modifier = Modifier
                            .graphicsLayer { alpha = cloudFeedAlpha }
                            .padding(top = 0.dp),
                        leadingExtra = {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .crShadow(CrElevationLevel.E1, CrShapes.xs)
                                    .clip(CrShapes.xs)
                                    .background(palette.inkPrimary)
                                    .elasticClickable(
                                        pressScale = 0.88f,
                                        onClick = {
                                            if (pickSongs.isNotEmpty()) {
                                                stateHolder.playFromList(pickSongs, 0)
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = strings.playAll,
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
                                    text = strings.refresh,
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
                            key = { col -> col.joinToString("-") { it.id } },
                            contentType = { "pick_column" }
                        ) { col ->
                            Column(
                                modifier = Modifier
                                    .width(296.dp)
                                    .animateItem(placementSpec = placementSpec),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                col.forEach { song ->
                                    val isCurrent = song.id == uiState.currentSong?.id
                                    val idx = pickSongs.indexOf(song).coerceAtLeast(0)
                                    PickedSongRow(
                                        song = song,
                                        isCurrent = isCurrent,
                                        isPlaying = uiState.isPlaying,
                                        isLiked = song.id in uiState.likedSongIds,
                                        onClick = { stateHolder.playFromList(pickSongs, idx) },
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
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (radars.isNotEmpty()) {
                item(key = "home_radar_header", contentType = "section_header") {
                    val radarTitle = if (session.isConnected && account != null) {
                        "${account.nickname} · ${strings.radarCharts}"
                    } else {
                        strings.radarCharts
                    }
                    SectionHeader(
                        title = radarTitle,
                        actionLabel = strings.manage,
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
                                        source = radar.source,
                                        coverUrl = radar.coverUrl,
                                        overline = strings.cloudPlaylistOverline
                                    )
                                },
                                modifier = Modifier.animateItem(placementSpec = placementSpec)
                            )
                        }
                    }
                }
            }

            if (recommended.isNotEmpty()) {
                item(key = "home_recommended_header", contentType = "section_header") {
                    SectionHeader(
                        title = strings.recommendedPlaylists,
                        actionLabel = strings.seeAll,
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
                                        source = rec.source,
                                        coverUrl = rec.coverUrl,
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

        item(key = "home_cloud_sources_header", contentType = "section_header") {
            val anyConnected = session.isConnected || biliSession.isConnected || qqSession.isConnected
            SectionHeader(
                title = strings.cloudSources,
                actionLabel = if (anyConnected) strings.manage else strings.openMeToSignIn,
                onActionClick = { stateHolder.navigateTo(AppDestination.ME) }
            )
        }

        item(key = "home_cloud_sources_card", contentType = "cloud_sources_card") {
            val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE
            val modeLabel = if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                if (isZh) "PC 直连" else "Direct PC"
            } else {
                (if (isZh) "自建服务 · " else "Server · ") + session.serverUrl
            }
            val anyLoading = session.isLoading || biliSession.isLoading || qqSession.isLoading || uiState.isCloudRefreshing
            val anyConnected = session.isConnected || biliSession.isConnected || qqSession.isConnected
            val statusColor = when {
                anyLoading -> CrColors.StatusAmber
                anyConnected -> CrColors.StatusGreen
                else -> palette.inkSubtle
            }
            val connectedNames = buildList {
                if (session.isConnected && account != null) add(account.nickname)
                if (biliSession.isConnected && biliAccount != null) add(biliAccount.uname)
                if (qqSession.isConnected && qqAccount != null) add(qqAccount.nickname)
            }
            val statusLabel = when {
                session.isLoading -> strings.loadingNetEaseFeed
                connectedNames.isNotEmpty() -> connectedNames.joinToString(" · ")
                else -> "$modeLabel · ${strings.notSignedIn}"
            }
            val playlistCount = uiState.sourcePlaylistGroups.sumOf { it.items.size }
            val rightText = if (anyConnected && playlistCount > 0) {
                "$playlistCount ${strings.playlists}"
            } else {
                "${uiState.homeRecommendedSongs.size} ${strings.songs}"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .crShadow(CrElevationLevel.E1, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.surface)
                    .elasticClickable(
                        pressScale = 0.98f,
                        onClick = { stateHolder.navigateTo(AppDestination.ME) }
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${strings.netEaseConnectTitle} · ${strings.sourceBilibili} · ${strings.sourceQqMusic}",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CrShapes.dot)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = rightText,
                    fontSize = 12.sp,
                    color = palette.inkSubtle
                )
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
private fun HomeLoadingSkeleton(loadingLabel: String) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = loadingLabel,
            style = CrTextStyles.Caption,
            color = palette.inkMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .size(width = 152.dp, height = 150.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .padding(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(62.dp)
                            .clip(CrShapes.sm)
                            .background(palette.canvas)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.75f)
                            .height(12.dp)
                            .clip(CrShapes.xs)
                            .background(palette.canvas)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .crShadow(CrElevationLevel.E1, CrShapes.md)
                .clip(CrShapes.md)
                .background(palette.surface)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(3) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CrShapes.xs)
                            .background(palette.canvas)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .height(12.dp)
                                .clip(CrShapes.xs)
                                .background(palette.canvas)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.38f)
                                .height(10.dp)
                                .clip(CrShapes.xs)
                                .background(palette.canvas)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeErrorRetryCard(
    title: String,
    errorMessage: String,
    retryLabel: String,
    settingsLabel: String,
    onRetry: () -> Unit,
    onOpenSignIn: () -> Unit
) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .crShadow(CrElevationLevel.E2, CrShapes.md)
            .clip(CrShapes.md)
            .background(palette.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkPrimary
        )
        Text(
            text = errorMessage,
            style = CrTextStyles.Caption,
            color = palette.inkMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CrShapes.sm)
                    .background(palette.inkPrimary)
                    .elasticClickable(pressScale = 0.94f, onClick = onRetry)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = retryLabel,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.surface
                )
            }
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CrShapes.sm)
                    .background(palette.canvas)
                    .elasticClickable(pressScale = 0.94f, onClick = onOpenSignIn)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = settingsLabel,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkSecondary
                )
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
    size: Dp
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
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(size)
            .rotate(spinDegrees)
    )
}

@Composable
private fun CloudTopRecommendationCard(
    card: CloudTopCard,
    onCardClick: () -> Unit,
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
            .elasticClickable(pressScale = 0.96f, onClick = onCardClick)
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
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onGoToArtist: () -> Unit,
    onGoToAlbum: () -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CrShapes.sm)
            .elasticClickable(pressScale = 0.97f, onClick = onClick)
            .padding(start = 4.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                QualityTag(quality = song.quality, bitrateKbps = song.bitrateKbps)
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
                .size(28.dp)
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

        SongOptionsMenuButton(
            song = song,
            isLiked = isLiked,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onToggleLike = onToggleLike,
            onGoToArtist = onGoToArtist,
            onGoToAlbum = onGoToAlbum
        )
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
            coverUrl = radar.coverUrl,
            maxSizePx = 1024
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
            coverUrl = playlist.coverUrl,
            maxSizePx = 1024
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
                    .crShadow(CrElevationLevel.E1, CrShapes.tag)
                    .clip(CrShapes.tag)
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
