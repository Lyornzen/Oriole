package com.oriole.app.ui.screens.me

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.oriole.app.backend.net.QrCodeMatrix
import com.oriole.app.data.AppDestination
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.BiliSessionState
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.NetEaseSessionState
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QqMusicConnectionMode
import com.oriole.app.data.QqMusicQrChannel
import com.oriole.app.data.QqMusicSessionState
import com.oriole.app.data.SourceType
import com.oriole.app.data.StatsRange
import com.oriole.app.ui.components.CrSegmentedControl
import com.oriole.app.ui.components.RemoteCoverLoader
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.components.rememberRemoteCover
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.motion.reflowContentTransform
import com.oriole.app.ui.motion.springReflow
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrRadius
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow

private data class AddSourceSpec(
    val id: String,
    val labelEn: String,
    val labelZh: String,
    val icon: ImageVector,
    val isReady: Boolean = false
)

private val AddSourceOptions = listOf(
    AddSourceSpec("netease", "NetEase", "网易云音乐", Icons.Rounded.QrCode2, isReady = true),
    AddSourceSpec("bilibili", "Bilibili", "哔哩哔哩", Icons.Rounded.QrCode2, isReady = true),
    AddSourceSpec("qqmusic", "QQ Music", "QQ 音乐", Icons.Rounded.QrCode2, isReady = true),
    AddSourceSpec("navidrome", "Navidrome", "Navidrome", Icons.Rounded.Storage),
    AddSourceSpec("jellyfin", "Jellyfin", "Jellyfin", Icons.Rounded.Storage),
    AddSourceSpec("emby", "Emby", "Emby", Icons.Rounded.Storage),
    AddSourceSpec("webdav", "WebDAV", "WebDAV", Icons.Rounded.Cloud)
)

/**
 * Profile, real-time listening activity, NetEase PC & Bilibili QR/Cookie connection sheets,
 * and extensible source hub.
 */
@Composable
fun MeScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val isZh = uiState.settings.appLanguage == AppLanguage.CHINESE
    val session = uiState.netEaseSession
    val biliSession = uiState.biliSession
    val qqSession = uiState.qqSession
    var isNetEaseSheetOpen by rememberSaveable { mutableStateOf(false) }
    var isBiliSheetOpen by rememberSaveable { mutableStateOf(false) }
    var isQqSheetOpen by rememberSaveable { mutableStateOf(false) }
    var isSourcesExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.currentDestination) {
        if (uiState.currentDestination == AppDestination.ME) {
            isSourcesExpanded = false
            if (isNetEaseSheetOpen) {
                stateHolder.cancelNetEaseQrPolling()
                isNetEaseSheetOpen = false
            }
            if (isBiliSheetOpen) {
                stateHolder.cancelBiliQrPolling()
                isBiliSheetOpen = false
            }
            if (isQqSheetOpen) {
                stateHolder.cancelQqQrPolling()
                isQqSheetOpen = false
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.meScrollToTopTrigger) {
        if (uiState.meScrollToTopTrigger > 0) {
            listState.animateScrollToItem(0)
        }
    }

    val syncedTracksCount = remember(uiState.songs, uiState.homeRecommendedSongs, uiState.likedSongs) {
        (uiState.songs + uiState.homeRecommendedSongs + uiState.likedSongs).distinctBy { it.id }.size
    }
    val totalPlaylists = remember(uiState.sourcePlaylistGroups) {
        uiState.sourcePlaylistGroups.sumOf { it.items.size }
    }
    val stats = uiState.currentListeningStats
    val selectedBarIndex = uiState.selectedStatBarIndex.coerceIn(0, stats.bars.lastIndex)
    val selectedBar = uiState.selectedStatBar

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas)
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            )
        ) {
            item(key = "me_header", contentType = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.me,
                        style = CrTextStyles.Display,
                        color = palette.inkPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .crShadow(CrElevationLevel.E1, CrShapes.sm)
                                .clip(CrShapes.sm)
                                .background(palette.surface)
                                .elasticClickable(
                                    pressScale = 0.90f,
                                    onClick = { isSourcesExpanded = true }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = strings.addSource,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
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
                                    onClick = { stateHolder.navigateTo(AppDestination.SETTINGS) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = strings.settings,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            item(key = "me_user_card", contentType = "user_card") {
                val account = session.account
                val biliAccount = biliSession.account
                val qqAccount = qqSession.account
                val isNeSignedIn = session.isConnected && account != null
                val isBiliSignedIn = biliSession.isConnected && biliAccount != null
                val isQqSignedIn = qqSession.isConnected && qqAccount != null
                val isSignedIn = isNeSignedIn || isBiliSignedIn || isQqSignedIn
                val displayName = when {
                    isNeSignedIn -> account!!.nickname
                    isBiliSignedIn -> biliAccount!!.uname
                    isQqSignedIn -> qqAccount!!.nickname
                    else -> strings.notSignedIn
                }
                val subtitleText = buildList {
                    if (isNeSignedIn) add("NetEase (${account!!.nickname})")
                    if (isBiliSignedIn) add("${strings.sourceBilibili} (${biliAccount!!.uname})")
                    if (isQqSignedIn) add("${strings.sourceQqMusic} (${qqAccount!!.nickname})")
                }.let { parts ->
                    when {
                        parts.size > 1 -> parts.joinToString(" · ")
                        isNeSignedIn -> {
                            val vip = if (account!!.vipType > 0) " · VIP" else ""
                            "NetEase PC$vip · UID ${account.userId}"
                        }
                        isBiliSignedIn -> "${strings.sourceBilibili} · UID ${biliAccount!!.mid}"
                        isQqSignedIn -> "${strings.sourceQqMusic} · UID ${qqAccount!!.userId}"
                        else -> strings.tapToSignInNetEase
                    }
                }
                val avatarBitmap = rememberRemoteCover(
                    coverUrl = when {
                        isNeSignedIn -> account?.avatarUrl
                        isBiliSignedIn -> biliAccount?.faceUrl
                        isQqSignedIn -> qqAccount?.avatarUrl
                        else -> null
                    },
                    maxSizePx = 192
                )
                val initialChar = displayName.firstOrNull()?.uppercaseChar()?.toString()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .elasticClickable(
                            pressScale = 0.985f,
                            onClick = {
                                when {
                                    !isNeSignedIn && isBiliSignedIn -> isBiliSheetOpen = true
                                    !isNeSignedIn && !isBiliSignedIn && isQqSignedIn -> isQqSheetOpen = true
                                    else -> isNetEaseSheetOpen = true
                                }
                            }
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(50.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .crShadow(CrElevationLevel.E1, CircleShape)
                                .clip(CircleShape)
                                .drawWithCache {
                                    val uBrush = Brush.linearGradient(
                                        colors = listOf(Color(0xFF2A2C31), Color(0xFF686D76)),
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height)
                                    )
                                    onDrawBehind { drawRect(brush = uBrush) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (isSignedIn && initialChar != null) {
                                Text(
                                    text = initialChar,
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(palette.surface)
                                .padding(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(
                                        if (isSignedIn) CrColors.StatusGreen else palette.inkPlaceholder
                                    )
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitleText,
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(30.dp)
                                .background(palette.line)
                        )
                        UserStatCounter(
                            value = syncedTracksCount.toString(),
                            label = strings.songs,
                            onClick = { stateHolder.navigateTo(AppDestination.LIBRARY) }
                        )
                        UserStatCounter(
                            value = totalPlaylists.toString(),
                            label = strings.playlists,
                            onClick = { stateHolder.navigateTo(AppDestination.LIBRARY) }
                        )
                    }
                }
            }

            item(key = "me_listening_card", contentType = "listening_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .springReflow(motion)
                        .padding(horizontal = 15.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(
                                text = strings.listeningActivity.uppercase(),
                                style = CrTextStyles.Overline,
                                color = palette.inkSubtle
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            AnimatedContent(
                                targetState = stats.totalDuration,
                                transitionSpec = { reflowContentTransform(motion) },
                                label = "listeningTotalDuration"
                            ) { total ->
                                Text(
                                    text = total,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                    color = palette.inkPrimary
                                )
                            }
                        }

                        CrSegmentedControl(
                            options = StatsRange.entries.map {
                                if (isZh) {
                                    if (it == StatsRange.SEVEN_DAYS) "7天" else "30天"
                                } else {
                                    it.label
                                }
                            },
                            selectedIndex = StatsRange.entries.indexOf(uiState.statsRange),
                            onSelect = { idx -> stateHolder.setStatsRange(StatsRange.entries[idx]) },
                            compact = true,
                            modifier = Modifier.width(88.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    AnimatedContent(
                        targetState = Triple(selectedBar.label, selectedBar.durationLabel, selectedBar.plays),
                        transitionSpec = { reflowContentTransform(motion) },
                        label = "listeningSubReflow"
                    ) { (label, duration, plays) ->
                        val deltaDisplay = if (isZh) {
                            if (uiState.totalPlaysCount == 0) "暂无播放记录" else "已记录 ${uiState.totalPlaysCount} 次播放"
                        } else {
                            stats.deltaLabel
                        }
                        val playsUnit = if (isZh) "次" else "plays"
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)) {
                                    append("$label · $duration")
                                }
                                append(" ($plays $playsUnit) · $deltaDisplay")
                            },
                            fontSize = 11.5.sp,
                            color = palette.inkMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    AnimatedContent(
                        targetState = stats,
                        transitionSpec = { reflowContentTransform(motion) },
                        label = "listeningBarsReflow"
                    ) { activeStats ->
                        val barInteractions = remember(activeStats.bars.size) {
                            List(activeStats.bars.size) { MutableInteractionSource() }
                        }
                        val pressedBar = barInteractions
                            .indexOfFirst { it.collectIsPressedAsState().value }
                            .takeIf { it >= 0 }
                        val avoidanceCenter = pressedBar ?: selectedBarIndex
                        val barShape = remember {
                            RoundedCornerShape(
                                topStart = CrRadius.xs,
                                topEnd = CrRadius.xs,
                                bottomStart = CrRadius.tag,
                                bottomEnd = CrRadius.tag
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            activeStats.bars.forEachIndexed { index, bar ->
                                val isSelected = index == selectedBarIndex
                                val isHigh = bar.heightPercent >= 70
                                val targetFraction = (bar.heightPercent / 100f).coerceIn(0.06f, 1f)
                                val animatedFraction by animateFloatAsState(
                                    targetValue = targetFraction,
                                    animationSpec = motion.elasticSpring,
                                    label = "barHeight_$index"
                                )
                                val barColor by animateColorAsState(
                                    targetValue = when {
                                        isSelected -> palette.accent
                                        isHigh -> palette.inkPrimary
                                        else -> palette.inkBorder
                                    },
                                    animationSpec = motion.tweenSpec(200),
                                    label = "barColor_$index"
                                )

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .activeAvoidance(
                                            index = index,
                                            activeIndex = avoidanceCenter,
                                            axis = AvoidanceAxis.Horizontal,
                                            maxShiftDp = 3.dp,
                                            falloff = 0.5f
                                        )
                                        .clip(CrShapes.xs)
                                        .elasticClickable(
                                            interactionSource = barInteractions[index],
                                            pressScale = 0.94f,
                                            onClick = { stateHolder.selectStatBar(index) }
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(64.dp),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(24.dp)
                                                .fillMaxHeight(animatedFraction)
                                                .clip(barShape)
                                                .background(barColor)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = bar.label,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) palette.inkPrimary else palette.inkSubtle,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val peakDisplay = if (isZh && stats.peakTime == "Active session") "当前会话" else stats.peakTime
                        Text(
                            text = buildAnnotatedString {
                                append("${strings.peakTime} ")
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)) {
                                    append(peakDisplay)
                                }
                            },
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                        Text(
                            text = buildAnnotatedString {
                                append("${strings.lossless} ")
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)) {
                                    append(stats.losslessRatio)
                                }
                            },
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "me_sources_header", contentType = "section_header") {
                val activeCount = (if (session.isConnected) 1 else 0) +
                    (if (biliSession.isConnected) 1 else 0) +
                    (if (qqSession.isConnected) 1 else 0)
                val chevronRotation by animateFloatAsState(
                    targetValue = if (isSourcesExpanded) 180f else 0f,
                    animationSpec = motion.elasticSpring,
                    label = "meSourcesChevron"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .elasticClickable(
                            pressScale = 0.985f,
                            onClick = { isSourcesExpanded = !isSourcesExpanded }
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.sources,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            uiState.sourceOrder.forEach { src ->
                                val connected = when (src) {
                                    SourceType.NETEASE -> session.isConnected
                                    SourceType.BILIBILI -> biliSession.isConnected
                                    SourceType.QQMUSIC -> qqSession.isConnected
                                    else -> false
                                }
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CrShapes.dot)
                                        .background(
                                            Color(src.dotColorHex).copy(alpha = if (connected) 1f else 0.35f)
                                        )
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$activeCount ${strings.connected}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkMuted
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = chevronRotation }
                        )
                    }
                }
            }

            item(key = "me_sources_editor", contentType = "sources_editor") {
                AnimatedVisibility(
                    visible = isSourcesExpanded,
                    enter = expandVertically(motion.reflowSpring) + fadeIn(motion.tweenSpec(180)),
                    exit = shrinkVertically(motion.reflowSpring) + fadeOut(motion.tweenSpec(150))
                ) {
                    val account = session.account
                    val isSignedIn = session.isConnected && account != null
                    val modeTag = if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                        if (isZh) "PC 直连" else "Direct PC"
                    } else {
                        if (isZh) "自建服务" else "Server"
                    }
                    val detailText = when {
                        isSignedIn -> (if (isZh) "账号 · " else "Account · ") + account!!.nickname + if (account.vipType > 0) " · VIP" else ""
                        session.connectionMode == NetEaseConnectionMode.DIRECT -> "interfacepc.music.163.com"
                        else -> session.serverUrl
                    }
                    val statusColor = when {
                        session.isLoading -> CrColors.StatusAmber
                        isSignedIn -> CrColors.StatusGreen
                        else -> palette.inkSubtle
                    }
                    val netEasePlaylistCount = uiState.sourcePlaylistGroups
                        .firstOrNull { it.source == SourceType.NETEASE }?.items?.size ?: 0
                    val statusLabel = when {
                        session.isLoading -> "…"
                        isSignedIn -> "$netEasePlaylistCount ${strings.playlists} · $syncedTracksCount ${strings.songs}"
                        else -> strings.tapToSignInNetEase
                    }
                    val netEaseColor = Color(SourceType.NETEASE.dotColorHex)

                    val biliAccount = biliSession.account
                    val isBiliSignedIn = biliSession.isConnected && biliAccount != null
                    val biliColor = Color(SourceType.BILIBILI.dotColorHex)
                    val biliFolderCount = uiState.sourcePlaylistGroups
                        .firstOrNull { it.source == SourceType.BILIBILI }?.items?.size ?: 0
                    val biliDetailText = if (isBiliSignedIn) {
                        (if (isZh) "账号 · " else "Account · ") + biliAccount!!.uname + " · UID ${biliAccount.mid}"
                    } else {
                        "api.bilibili.com"
                    }
                    val biliStatusColor = when {
                        biliSession.isLoading -> CrColors.StatusAmber
                        isBiliSignedIn -> CrColors.StatusGreen
                        else -> palette.inkSubtle
                    }
                    val biliStatusText = when {
                        biliSession.isLoading -> "…"
                        isBiliSignedIn -> "${strings.biliSignedInStatus} · $biliFolderCount ${strings.playlists}"
                        else -> strings.biliAnonymousStatus
                    }

                    val qqAccount = qqSession.account
                    val isQqSignedIn = qqSession.isConnected && qqAccount != null
                    val qqColor = Color(SourceType.QQMUSIC.dotColorHex)
                    val qqPlaylistCount = uiState.sourcePlaylistGroups
                        .firstOrNull { it.source == SourceType.QQMUSIC }?.items?.size ?: 0
                    val qqModeTag = if (qqSession.connectionMode == QqMusicConnectionMode.DIRECT) {
                        if (isZh) "直连" else "Direct"
                    } else {
                        if (isZh) "自建服务" else "Server"
                    }
                    val qqDetailText = when {
                        isQqSignedIn -> (if (isZh) "账号 · " else "Account · ") + qqAccount!!.nickname +
                            if (qqAccount.isVip) " · VIP" else ""
                        qqSession.connectionMode == QqMusicConnectionMode.DIRECT -> "u.y.qq.com"
                        else -> qqSession.serverUrl
                    }
                    val qqStatusColor = when {
                        qqSession.isLoading -> CrColors.StatusAmber
                        isQqSignedIn -> CrColors.StatusGreen
                        else -> palette.inkSubtle
                    }
                    val qqStatusText = when {
                        qqSession.isLoading -> "…"
                        isQqSignedIn -> "${strings.qqSignedInStatus} · $qqPlaylistCount ${strings.playlists}"
                        else -> strings.qqAnonymousStatus
                    }

                    val density = LocalDensity.current
                    val defaultRowHeightPx = with(density) { 84.dp.toPx() }
                    var draggingSource by remember { mutableStateOf<SourceType?>(null) }
                    var dragOffsetY by remember { mutableFloatStateOf(0f) }
                    val rowHeights = remember { mutableStateMapOf<SourceType, Float>() }
                    val latestOrder by rememberUpdatedState(uiState.sourceOrder)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.sourceOrder.forEach { source ->
                                key(source) {
                                    val isDraggingThis = draggingSource == source
                                    val dragScale by animateFloatAsState(
                                        targetValue = if (isDraggingThis) 1.02f else 1f,
                                        animationSpec = motion.elasticSpring,
                                        label = "sourceDragScale_${source.name}"
                                    )
                                    val titleText = when (source) {
                                        SourceType.NETEASE -> strings.netEaseConnectTitle
                                        SourceType.BILIBILI -> strings.biliConnectTitle
                                        SourceType.QQMUSIC -> strings.qqConnectTitle
                                        else -> source.displayName
                                    }
                                    val badgeText = when (source) {
                                        SourceType.NETEASE -> modeTag
                                        SourceType.BILIBILI -> "WBI"
                                        SourceType.QQMUSIC -> qqModeTag
                                        else -> source.displayName
                                    }
                                    val sourceDetail = when (source) {
                                        SourceType.NETEASE -> detailText
                                        SourceType.BILIBILI -> biliDetailText
                                        SourceType.QQMUSIC -> qqDetailText
                                        else -> ""
                                    }
                                    val sourceStatusColor = when (source) {
                                        SourceType.NETEASE -> statusColor
                                        SourceType.BILIBILI -> biliStatusColor
                                        SourceType.QQMUSIC -> qqStatusColor
                                        else -> palette.inkSubtle
                                    }
                                    val sourceStatusLabel = when (source) {
                                        SourceType.NETEASE -> statusLabel
                                        SourceType.BILIBILI -> biliStatusText
                                        SourceType.QQMUSIC -> qqStatusText
                                        else -> ""
                                    }
                                    val sourceAccent = when (source) {
                                        SourceType.NETEASE -> netEaseColor
                                        SourceType.BILIBILI -> biliColor
                                        SourceType.QQMUSIC -> qqColor
                                        else -> Color(source.dotColorHex)
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .zIndex(if (isDraggingThis) 2f else 0f)
                                            .onGloballyPositioned { coords ->
                                                rowHeights[source] = coords.size.height.toFloat()
                                            }
                                            .graphicsLayer {
                                                translationY = if (isDraggingThis) dragOffsetY else 0f
                                                scaleX = dragScale
                                                scaleY = dragScale
                                            }
                                            .crShadow(
                                                if (isDraggingThis) CrElevationLevel.E3 else CrElevationLevel.E1,
                                                CrShapes.md
                                            )
                                            .clip(CrShapes.md)
                                            .background(palette.surface)
                                            .padding(end = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CrShapes.sm)
                                                .elasticClickable(
                                                    pressScale = 0.985f,
                                                    onClick = {
                                                        when (source) {
                                                            SourceType.NETEASE -> isNetEaseSheetOpen = true
                                                            SourceType.BILIBILI -> isBiliSheetOpen = true
                                                            SourceType.QQMUSIC -> isQqSheetOpen = true
                                                            else -> Unit
                                                        }
                                                    }
                                                )
                                                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CrShapes.sm)
                                                    .background(sourceAccent.copy(alpha = 0.10f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Cloud,
                                                    contentDescription = null,
                                                    tint = sourceAccent,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = titleText,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = palette.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CrShapes.tag)
                                                            .background(palette.canvas)
                                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = badgeText,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = palette.inkMuted
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = sourceDetail,
                                                    style = CrTextStyles.Caption,
                                                    color = palette.inkMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(5.dp))
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CrShapes.dot)
                                                            .background(sourceStatusColor)
                                                    )
                                                    Text(
                                                        text = sourceStatusLabel,
                                                        fontSize = 11.sp,
                                                        color = palette.inkMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CrShapes.xs)
                                                .background(
                                                    if (isDraggingThis) {
                                                        palette.inkPrimary.copy(alpha = 0.12f)
                                                    } else {
                                                        palette.canvas
                                                    }
                                                )
                                                .pointerInput(source) {
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            draggingSource = source
                                                            dragOffsetY = 0f
                                                        },
                                                        onDragEnd = {
                                                            draggingSource = null
                                                            dragOffsetY = 0f
                                                        },
                                                        onDragCancel = {
                                                            draggingSource = null
                                                            dragOffsetY = 0f
                                                        },
                                                        onVerticalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragOffsetY += dragAmount
                                                            val currentList = latestOrder
                                                            val currentIdx = currentList.indexOf(source)
                                                            if (currentIdx < 0) return@detectVerticalDragGestures

                                                            if (currentIdx < currentList.lastIndex) {
                                                                val nextSource = currentList[currentIdx + 1]
                                                                val nextH = rowHeights[nextSource] ?: defaultRowHeightPx
                                                                if (dragOffsetY > nextH * 0.5f) {
                                                                    stateHolder.reorderSource(currentIdx, currentIdx + 1)
                                                                    dragOffsetY -= nextH
                                                                    return@detectVerticalDragGestures
                                                                }
                                                            }
                                                            if (currentIdx > 0) {
                                                                val prevSource = currentList[currentIdx - 1]
                                                                val prevH = rowHeights[prevSource] ?: defaultRowHeightPx
                                                                if (dragOffsetY < -prevH * 0.5f) {
                                                                    stateHolder.reorderSource(currentIdx, currentIdx - 1)
                                                                    dragOffsetY += prevH
                                                                }
                                                            }
                                                        }
                                                    )
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DragIndicator,
                                                contentDescription = if (isZh) "拖动排序" else "Drag to reorder",
                                                tint = if (isDraggingThis) palette.inkPrimary else palette.inkMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SectionHeader(title = strings.addSource, actionLabel = strings.upcomingSourcesHint)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AddSourceOptions.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { opt ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(82.dp)
                                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(palette.surface)
                                                .elasticClickable(
                                                    pressScale = 0.94f,
                                                    onClick = {
                                                        when (opt.id) {
                                                            "netease" -> isNetEaseSheetOpen = true
                                                            "bilibili" -> isBiliSheetOpen = true
                                                            "qqmusic" -> isQqSheetOpen = true
                                                        }
                                                    }
                                                )
                                                .padding(horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = opt.icon,
                                                contentDescription = null,
                                                tint = if (opt.isReady) palette.inkPrimary else palette.inkMuted,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Text(
                                                text = if (isZh) opt.labelZh else opt.labelEn,
                                                fontSize = 12.sp,
                                                fontWeight = if (opt.isReady) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (opt.isReady) palette.inkPrimary else palette.inkSecondary,
                                                maxLines = 1
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = when {
                                                    opt.id == "netease" -> if (isZh) "PC 扫码" else "PC QR"
                                                    opt.id == "bilibili" -> strings.qrLoginTab
                                                    opt.id == "qqmusic" -> strings.qrLoginTab
                                                    else -> if (isZh) "敬请期待" else "Soon"
                                                },
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (opt.isReady) palette.accent else palette.inkSubtle,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        NetEaseConnectSheet(
            visible = isNetEaseSheetOpen,
            isZh = isZh,
            session = session,
            onSelectConnectionMode = { mode -> stateHolder.setNetEaseConnectionMode(mode) },
            onSaveServerUrl = { url ->
                stateHolder.updateNetEaseServerUrl(url)
                if (session.isConnected) {
                    stateHolder.syncNetEaseData()
                }
            },
            onGenerateQr = { stateHolder.startNetEaseQrLogin() },
            onConnectCookie = { cookie -> stateHolder.connectNetEaseCookie(cookie) },
            onSyncNow = { stateHolder.syncNetEaseData() },
            onSignOut = { stateHolder.signOutNetEase() },
            onDismiss = {
                stateHolder.cancelNetEaseQrPolling()
                isNetEaseSheetOpen = false
            }
        )

        BiliConnectSheet(
            visible = isBiliSheetOpen,
            isZh = isZh,
            session = biliSession,
            onGenerateQr = { stateHolder.startBiliQrLogin() },
            onConnectCookie = { cookie -> stateHolder.connectBiliCookie(cookie) },
            onSyncFavorites = { stateHolder.syncBiliData() },
            onSignOut = { stateHolder.disconnectBili() },
            onDismiss = {
                stateHolder.cancelBiliQrPolling()
                isBiliSheetOpen = false
            }
        )

        QqMusicConnectSheet(
            visible = isQqSheetOpen,
            isZh = isZh,
            session = qqSession,
            onSelectConnectionMode = { mode -> stateHolder.setQqConnectionMode(mode) },
            onSaveServerUrl = { url ->
                stateHolder.updateQqServerUrl(url)
                if (qqSession.isConnected) {
                    stateHolder.syncQqData()
                }
            },
            onSelectQrChannel = { channel -> stateHolder.setQqQrChannel(channel) },
            onGenerateQr = { stateHolder.startQqQrLogin() },
            onConnectCookie = { cookie -> stateHolder.connectQqWithCookie(cookie) },
            onSyncNow = { stateHolder.syncQqData() },
            onSignOut = { stateHolder.disconnectQq() },
            onDismiss = {
                stateHolder.cancelQqQrPolling()
                isQqSheetOpen = false
            }
        )
    }
}

@Composable
private fun NetEaseConnectSheet(
    visible: Boolean,
    isZh: Boolean,
    session: NetEaseSessionState,
    onSelectConnectionMode: (NetEaseConnectionMode) -> Unit,
    onSaveServerUrl: (String) -> Unit,
    onGenerateQr: () -> Unit,
    onConnectCookie: (String) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current

    var serverUrlInput by remember(session.serverUrl) { mutableStateOf(session.serverUrl) }
    var authTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var cookieInput by rememberSaveable { mutableStateOf("") }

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
                    .fillMaxHeight(0.84f)
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    }
                    .navigationBarsPadding()
                    .imePadding()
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.netEaseConnectTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                                strings.netEasePcSubtitle
                            } else {
                                if (isZh) "自建服务 · NeteaseCloudMusicApi" else "Custom server · api-enhanced"
                            },
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CrSegmentedControl(
                        options = NetEaseConnectionMode.entries.map { mode ->
                            if (isZh) {
                                if (mode == NetEaseConnectionMode.DIRECT) "直连" else "自建服务"
                            } else {
                                mode.label
                            }
                        },
                        selectedIndex = NetEaseConnectionMode.entries.indexOf(session.connectionMode),
                        onSelect = { idx -> onSelectConnectionMode(NetEaseConnectionMode.entries[idx]) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.canvas)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                text = if (isZh) {
                                    "PC 直连 · interfacepc.music.163.com（无需本地服务端）"
                                } else {
                                    "Direct PC · interfacepc.music.163.com — no local server needed"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.md)
                                .background(palette.canvas)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isZh) "API 服务端地址" else "API SERVER URL",
                                style = CrTextStyles.Overline,
                                color = palette.inkSubtle
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    if (serverUrlInput.isEmpty()) {
                                        Text(
                                            text = "http://192.168.1.100:3000",
                                            fontSize = 13.sp,
                                            color = palette.inkSubtle
                                        )
                                    }
                                    BasicTextField(
                                        value = serverUrlInput,
                                        onValueChange = { serverUrlInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = palette.inkPrimary,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        cursorBrush = SolidColor(palette.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(
                                            pressScale = 0.94f,
                                            onClick = { onSaveServerUrl(serverUrlInput) }
                                        )
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.saveAndSync,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }
                            }
                            Text(
                                text = if (isZh) {
                                    "真机使用 127.0.0.1 需运行 adb reverse tcp:3000 tcp:3000，或填写电脑局域网 IP。"
                                } else {
                                    "127.0.0.1 on a phone requires adb reverse tcp:3000 tcp:3000 (or use your PC's LAN IP)."
                                },
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    if (!session.lastError.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.accent.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = session.lastError,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.accent
                            )
                        }
                    } else if (!session.statusMessage.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.canvas)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CrShapes.dot)
                                    .background(if (session.isConnected) CrColors.StatusGreen else CrColors.StatusAmber)
                            )
                            Text(
                                text = session.statusMessage,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    }

                    val account = session.account
                    if (session.isConnected && account != null) {
                        val avatarBitmap = rememberRemoteCover(account.avatarUrl, maxSizePx = 192)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, palette.line, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.canvas.copy(alpha = 0.55f))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(palette.inkPrimary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (avatarBitmap != null) {
                                        Image(
                                            bitmap = avatarBitmap,
                                            contentDescription = account.nickname,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = account.nickname.firstOrNull()?.uppercaseChar()?.toString() ?: "N",
                                            color = palette.surface,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = account.nickname,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary
                                        )
                                        if (account.vipType > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CrShapes.xs)
                                                    .background(palette.accent.copy(alpha = 0.12f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "VIP",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = palette.accent
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isZh) "已验证 PC 会话 · UID ${account.userId}" else "Verified PC session · UID ${account.userId}",
                                        style = CrTextStyles.Caption,
                                        color = palette.inkMuted
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSyncNow),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = palette.surface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (session.isLoading) "…" else strings.syncNow,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onDismiss)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.doneAction,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSignOut)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.signOut,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    } else {
                        CrSegmentedControl(
                            options = listOf(strings.qrLoginTab, strings.cookieTab),
                            selectedIndex = authTabIndex,
                            onSelect = { authTabIndex = it },
                            modifier = Modifier.fillMaxWidth()
                        )

                        AnimatedContent(
                            targetState = authTabIndex,
                            transitionSpec = { reflowContentTransform(motion) },
                            label = "netEaseAuthTab"
                        ) { tab ->
                            if (tab == 0) {
                                val qr = session.qrState
                                val qrBitmap = remember(qr?.qrImageBase64) {
                                    RemoteCoverLoader.decodeBase64Image(qr?.qrImageBase64)
                                }
                                val qrMatrix = remember(qr?.qrUrl, qrBitmap) {
                                    if (qrBitmap == null && !qr?.qrUrl.isNullOrBlank()) {
                                        runCatching { QrCodeMatrix.encode(qr!!.qrUrl) }.getOrNull()
                                    } else {
                                        null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (qrBitmap != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(200.dp)
                                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(Color.White)
                                                .padding(10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = qrBitmap,
                                                contentDescription = "NetEase PC QR code",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    } else if (qrMatrix != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(200.dp)
                                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(Color.White)
                                                .padding(12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val n = qrMatrix.size
                                                val cell = size.width / n.toFloat()
                                                for (y in 0 until n) {
                                                    for (x in 0 until n) {
                                                        if (qrMatrix.get(x, y)) {
                                                            drawRect(
                                                                color = Color.Black,
                                                                topLeft = Offset(x * cell, y * cell),
                                                                size = Size(cell + 0.5f, cell + 0.5f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(144.dp)
                                                .clip(CrShapes.md)
                                                .background(palette.surface)
                                                .border(1.dp, palette.inkBorder, CrShapes.md),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.QrCode2,
                                                contentDescription = null,
                                                tint = palette.inkSubtle,
                                                modifier = Modifier.size(56.dp)
                                            )
                                        }
                                    }

                                    if (qr != null) {
                                        val chipColor = when (qr.status) {
                                            QrLoginStatus.AUTHORIZED -> CrColors.StatusGreen
                                            QrLoginStatus.CONFIRMING -> CrColors.StatusAmber
                                            QrLoginStatus.EXPIRED -> palette.accent
                                            else -> palette.inkSecondary
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(CrShapes.xs)
                                                .background(palette.surface)
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CrShapes.dot)
                                                    .background(chipColor)
                                            )
                                            Text(
                                                text = qr.statusText,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.inkPrimary
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = onGenerateQr
                                            ),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = null,
                                            tint = palette.surface,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (qr == null) strings.generateQr else strings.refreshQr,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (isZh) "粘贴 MUSIC_U COOKIE" else "PASTE MUSIC_U COOKIE",
                                        style = CrTextStyles.Overline,
                                        color = palette.inkSubtle
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.surface)
                                            .border(1.dp, palette.inkBorder, CrShapes.sm)
                                            .padding(10.dp)
                                    ) {
                                        if (cookieInput.isEmpty()) {
                                            Text(
                                                text = "MUSIC_U=...; __csrf=...",
                                                fontSize = 12.5.sp,
                                                color = palette.inkSubtle
                                            )
                                        }
                                        BasicTextField(
                                            value = cookieInput,
                                            onValueChange = { cookieInput = it },
                                            textStyle = TextStyle(
                                                fontSize = 12.5.sp,
                                                color = palette.inkPrimary,
                                                lineHeight = 18.sp
                                            ),
                                            cursorBrush = SolidColor(palette.accent),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = { onConnectCookie(cookieInput) }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (session.isLoading) "…" else strings.connectCookie,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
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
private fun BiliConnectSheet(
    visible: Boolean,
    isZh: Boolean,
    session: BiliSessionState,
    onGenerateQr: () -> Unit,
    onConnectCookie: (String) -> Unit,
    onSyncFavorites: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val biliColor = Color(SourceType.BILIBILI.dotColorHex)

    var authTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var cookieInput by rememberSaveable { mutableStateOf("") }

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
                    .fillMaxHeight(0.82f)
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    }
                    .navigationBarsPadding()
                    .imePadding()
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.biliConnectTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "WBI Direct · Hi-Res DASH & CC Lyrics",
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CrShapes.sm)
                            .background(palette.canvas)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CrShapes.dot)
                                .background(biliColor)
                        )
                        Text(
                            text = if (isZh) {
                                "直连 Bilibili WBI（支持无损音质、CC 字幕歌词与个人收藏夹）"
                            } else {
                                "Direct Bilibili WBI — supports Hi-Res DASH audio, CC lyrics & favorites"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary
                        )
                    }

                    if (!session.lastError.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.accent.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = session.lastError,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.accent
                            )
                        }
                    } else if (!session.statusMessage.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.canvas)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CrShapes.dot)
                                    .background(if (session.isConnected) CrColors.StatusGreen else CrColors.StatusAmber)
                            )
                            Text(
                                text = session.statusMessage,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    }

                    val account = session.account
                    if (session.isConnected && account != null) {
                        val avatarBitmap = rememberRemoteCover(account.faceUrl, maxSizePx = 192)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, palette.line, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.canvas.copy(alpha = 0.55f))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(biliColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (avatarBitmap != null) {
                                        Image(
                                            bitmap = avatarBitmap,
                                            contentDescription = account.uname,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = account.uname.firstOrNull()?.uppercaseChar()?.toString() ?: "B",
                                            color = Color.White,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = account.uname,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary
                                        )
                                        if (account.vipType > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CrShapes.xs)
                                                    .background(biliColor.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "VIP",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = biliColor
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${strings.biliSignedInStatus} · UID ${account.mid}",
                                        style = CrTextStyles.Caption,
                                        color = palette.inkMuted
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSyncFavorites),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = palette.surface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (session.isLoading) "…" else strings.biliFavorites,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onDismiss)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.doneAction,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSignOut)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.biliDisconnect,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    } else {
                        CrSegmentedControl(
                            options = listOf(strings.qrLoginTab, strings.cookieTab),
                            selectedIndex = authTabIndex,
                            onSelect = { authTabIndex = it },
                            modifier = Modifier.fillMaxWidth()
                        )

                        AnimatedContent(
                            targetState = authTabIndex,
                            transitionSpec = { reflowContentTransform(motion) },
                            label = "biliAuthTab"
                        ) { tab ->
                            if (tab == 0) {
                                val qr = session.qrState
                                val qrMatrix = remember(qr?.qrUrl) {
                                    if (!qr?.qrUrl.isNullOrBlank()) {
                                        runCatching { QrCodeMatrix.encode(qr!!.qrUrl) }.getOrNull()
                                    } else {
                                        null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (qrMatrix != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(200.dp)
                                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(Color.White)
                                                .padding(12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val n = qrMatrix.size
                                                val cell = size.width / n.toFloat()
                                                for (y in 0 until n) {
                                                    for (x in 0 until n) {
                                                        if (qrMatrix.get(x, y)) {
                                                            drawRect(
                                                                color = Color.Black,
                                                                topLeft = Offset(x * cell, y * cell),
                                                                size = Size(cell + 0.5f, cell + 0.5f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(144.dp)
                                                .clip(CrShapes.md)
                                                .background(palette.surface)
                                                .border(1.dp, palette.inkBorder, CrShapes.md),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.QrCode2,
                                                contentDescription = null,
                                                tint = biliColor.copy(alpha = 0.7f),
                                                modifier = Modifier.size(56.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = qr?.statusText ?: strings.biliScanHint,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = onGenerateQr
                                            ),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = null,
                                            tint = palette.surface,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (qr == null) strings.biliSignIn else strings.refreshQr,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = strings.biliCookieHint,
                                        style = CrTextStyles.Overline,
                                        color = palette.inkSubtle
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.surface)
                                            .border(1.dp, palette.inkBorder, CrShapes.sm)
                                            .padding(10.dp)
                                    ) {
                                        if (cookieInput.isEmpty()) {
                                            Text(
                                                text = "SESSDATA=...; bili_jct=...; DedeUserID=...",
                                                fontSize = 12.5.sp,
                                                color = palette.inkSubtle
                                            )
                                        }
                                        BasicTextField(
                                            value = cookieInput,
                                            onValueChange = { cookieInput = it },
                                            textStyle = TextStyle(
                                                fontSize = 12.5.sp,
                                                color = palette.inkPrimary,
                                                lineHeight = 18.sp
                                            ),
                                            cursorBrush = SolidColor(palette.accent),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = { onConnectCookie(cookieInput) }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (session.isLoading) "…" else strings.connectCookie,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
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
private fun QqMusicConnectSheet(
    visible: Boolean,
    isZh: Boolean,
    session: QqMusicSessionState,
    onSelectConnectionMode: (QqMusicConnectionMode) -> Unit,
    onSaveServerUrl: (String) -> Unit,
    onSelectQrChannel: (QqMusicQrChannel) -> Unit,
    onGenerateQr: () -> Unit,
    onConnectCookie: (String) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val qqColor = Color(SourceType.QQMUSIC.dotColorHex)

    var serverUrlInput by remember(session.serverUrl) { mutableStateOf(session.serverUrl) }
    var authTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var cookieInput by rememberSaveable { mutableStateOf("") }

    val availableChannels = remember(session.connectionMode) {
        if (session.connectionMode == QqMusicConnectionMode.DIRECT) {
            listOf(QqMusicQrChannel.QQ, QqMusicQrChannel.WECHAT)
        } else {
            listOf(QqMusicQrChannel.QQ, QqMusicQrChannel.WECHAT, QqMusicQrChannel.QQMUSIC)
        }
    }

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
                    .fillMaxHeight(0.84f)
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    }
                    .navigationBarsPadding()
                    .imePadding()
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.qqConnectTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (session.connectionMode == QqMusicConnectionMode.DIRECT) {
                                if (isZh) "直连协议 · u.y.qq.com" else "Direct protocol · u.y.qq.com"
                            } else {
                                if (isZh) "自建服务 · yakult-green-tea/qq-music-api" else "Custom server · yakult-green-tea/qq-music-api"
                            },
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CrSegmentedControl(
                        options = QqMusicConnectionMode.entries.map { mode ->
                            if (isZh) {
                                if (mode == QqMusicConnectionMode.DIRECT) "直连" else "自建服务"
                            } else {
                                mode.label
                            }
                        },
                        selectedIndex = QqMusicConnectionMode.entries.indexOf(session.connectionMode),
                        onSelect = { idx -> onSelectConnectionMode(QqMusicConnectionMode.entries[idx]) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (session.connectionMode == QqMusicConnectionMode.DIRECT) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.canvas)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CrShapes.dot)
                                    .background(qqColor)
                            )
                            Text(
                                text = strings.qqServerHint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.md)
                                .background(palette.canvas)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isZh) "QQ MUSIC API 服务端地址" else "QQ MUSIC API SERVER URL",
                                style = CrTextStyles.Overline,
                                color = palette.inkSubtle
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    if (serverUrlInput.isEmpty()) {
                                        Text(
                                            text = "http://192.168.1.100:3200",
                                            fontSize = 13.sp,
                                            color = palette.inkSubtle
                                        )
                                    }
                                    BasicTextField(
                                        value = serverUrlInput,
                                        onValueChange = { serverUrlInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = palette.inkPrimary,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        cursorBrush = SolidColor(palette.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(
                                            pressScale = 0.94f,
                                            onClick = { onSaveServerUrl(serverUrlInput) }
                                        )
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.saveAndSync,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }
                            }
                            Text(
                                text = if (isZh) {
                                    "默认端口 3200（yakult-green-tea/qq-music-api）。真机使用 127.0.0.1 需运行 adb reverse tcp:3200 tcp:3200。"
                                } else {
                                    "Default port 3200 (yakult-green-tea/qq-music-api). For 127.0.0.1 on device, run adb reverse tcp:3200 tcp:3200."
                                },
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    if (!session.lastError.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.accent.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = session.lastError,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.accent
                            )
                        }
                    } else if (!session.statusMessage.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.sm)
                                .background(palette.canvas)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CrShapes.dot)
                                    .background(if (session.isConnected) CrColors.StatusGreen else CrColors.StatusAmber)
                            )
                            Text(
                                text = session.statusMessage,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    }

                    val account = session.account
                    if (session.isConnected && account != null) {
                        val avatarBitmap = rememberRemoteCover(account.avatarUrl, maxSizePx = 192)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, palette.line, CrShapes.md)
                                .clip(CrShapes.md)
                                .background(palette.canvas.copy(alpha = 0.55f))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(qqColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (avatarBitmap != null) {
                                        Image(
                                            bitmap = avatarBitmap,
                                            contentDescription = account.nickname,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = account.nickname.firstOrNull()?.uppercaseChar()?.toString() ?: "Q",
                                            color = Color.White,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = account.nickname,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary
                                        )
                                        if (account.isVip) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CrShapes.xs)
                                                    .background(qqColor.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = if (account.vipLevel == "super") "SVIP" else "VIP",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = qqColor
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${strings.qqSignedInStatus} · UID ${account.userId}",
                                        style = CrTextStyles.Caption,
                                        color = palette.inkMuted
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.inkPrimary)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSyncNow),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = palette.surface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (session.isLoading) "…" else strings.qqPlaylists,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onDismiss)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.doneAction,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CrShapes.sm)
                                        .background(palette.surface)
                                        .border(1.dp, palette.inkBorder, CrShapes.sm)
                                        .elasticClickable(pressScale = 0.96f, onClick = onSignOut)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.qqDisconnect,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    } else {
                        CrSegmentedControl(
                            options = listOf(strings.qrLoginTab, strings.cookieTab),
                            selectedIndex = authTabIndex,
                            onSelect = { authTabIndex = it },
                            modifier = Modifier.fillMaxWidth()
                        )

                        AnimatedContent(
                            targetState = authTabIndex,
                            transitionSpec = { reflowContentTransform(motion) },
                            label = "qqAuthTab"
                        ) { tab ->
                            if (tab == 0) {
                                val qr = session.qrState
                                val qrBitmap = remember(qr?.qrImageBase64) {
                                    RemoteCoverLoader.decodeBase64Image(qr?.qrImageBase64)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CrSegmentedControl(
                                        options = availableChannels.map { ch ->
                                            when (ch) {
                                                QqMusicQrChannel.QQ -> strings.qqChannelQq
                                                QqMusicQrChannel.WECHAT -> strings.qqChannelWechat
                                                QqMusicQrChannel.QQMUSIC -> strings.qqChannelApp
                                            }
                                        },
                                        selectedIndex = availableChannels.indexOf(session.qrChannel).coerceAtLeast(0),
                                        onSelect = { idx -> onSelectQrChannel(availableChannels[idx]) },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (qrBitmap != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(200.dp)
                                                .crShadow(CrElevationLevel.E1, CrShapes.md)
                                                .clip(CrShapes.md)
                                                .background(Color.White)
                                                .padding(10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = qrBitmap,
                                                contentDescription = "QQ Music QR code",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(144.dp)
                                                .clip(CrShapes.md)
                                                .background(palette.surface)
                                                .border(1.dp, palette.inkBorder, CrShapes.md),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.QrCode2,
                                                contentDescription = null,
                                                tint = palette.inkSubtle,
                                                modifier = Modifier.size(56.dp)
                                            )
                                        }
                                    }

                                    if (qr != null) {
                                        val chipColor = when (qr.status) {
                                            QrLoginStatus.AUTHORIZED -> CrColors.StatusGreen
                                            QrLoginStatus.CONFIRMING -> CrColors.StatusAmber
                                            QrLoginStatus.EXPIRED -> palette.accent
                                            else -> palette.inkSecondary
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(CrShapes.xs)
                                                .background(palette.surface)
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CrShapes.dot)
                                                    .background(chipColor)
                                            )
                                            Text(
                                                text = qr.statusText,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.inkPrimary
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = strings.qqScanHint,
                                            style = CrTextStyles.Caption,
                                            color = palette.inkMuted
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = onGenerateQr
                                            ),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = null,
                                            tint = palette.surface,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (qr == null) strings.generateQr else strings.refreshQr,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CrShapes.md)
                                        .background(palette.canvas.copy(alpha = 0.55f))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (isZh) "粘贴 COOKIE 或 SESSION TOKEN" else "PASTE COOKIE OR SESSION TOKEN",
                                        style = CrTextStyles.Overline,
                                        color = palette.inkSubtle
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.surface)
                                            .border(1.dp, palette.inkBorder, CrShapes.sm)
                                            .padding(10.dp)
                                    ) {
                                        if (cookieInput.isEmpty()) {
                                            Text(
                                                text = strings.qqCookieHint,
                                                fontSize = 12.5.sp,
                                                color = palette.inkSubtle
                                            )
                                        }
                                        BasicTextField(
                                            value = cookieInput,
                                            onValueChange = { cookieInput = it },
                                            textStyle = TextStyle(
                                                fontSize = 12.5.sp,
                                                color = palette.inkPrimary,
                                                lineHeight = 18.sp
                                            ),
                                            cursorBrush = SolidColor(palette.accent),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(CrShapes.sm)
                                            .background(palette.inkPrimary)
                                            .elasticClickable(
                                                pressScale = 0.96f,
                                                onClick = { onConnectCookie(cookieInput) }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (session.isLoading) "…" else strings.connectCookie,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.surface
                                        )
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
private fun UserStatCounter(
    value: String,
    label: String,
    onClick: () -> Unit
) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .clip(CrShapes.xs)
            .elasticClickable(pressScale = 0.92f, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            color = palette.inkPrimary
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkSubtle
        )
    }
}
