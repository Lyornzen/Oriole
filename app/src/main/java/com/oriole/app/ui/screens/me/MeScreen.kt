package com.oriole.app.ui.screens.me

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.backend.net.QrCodeMatrix
import com.oriole.app.data.AppDestination
import com.oriole.app.data.ConnectedSource
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.NetEaseSessionState
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.SourceType
import com.oriole.app.data.StatsRange
import com.oriole.app.ui.components.CrSegmentedControl
import com.oriole.app.ui.components.CrSwitch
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
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow
import java.util.Locale

private data class PlaybackRuleSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val checked: Boolean,
    val onToggle: () -> Unit
)

private data class AddSourceSpec(
    val label: String,
    val icon: ImageVector
)

private val AddSourceOptions = listOf(
    AddSourceSpec("Emby", Icons.Rounded.Storage),
    AddSourceSpec("Subsonic", Icons.Rounded.Storage),
    AddSourceSpec("WebDAV", Icons.Rounded.Cloud),
    AddSourceSpec("SMB / NAS", Icons.Rounded.Folder),
    AddSourceSpec("Folder", Icons.Rounded.Smartphone),
    AddSourceSpec("More", Icons.Rounded.Add)
)

/**
 * Profile, visualized 7D/30D listening activity, connected sources (including NetEase QR/Cookie
 * connection sheet), playback rules, and add-source hub.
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
    val session = uiState.netEaseSession
    var isNetEaseSheetOpen by rememberSaveable { mutableStateOf(false) }

    val connected = remember(session.isConnected, session.account, session.connectionMode, session.serverUrl, uiState.songs.size) {
        MockCloudRepository.connectedSources.map { src ->
            if (src.source == SourceType.NETEASE) {
                val acc = session.account
                if (session.isConnected && acc != null) {
                    val vipSuffix = if (acc.vipType > 0) " · VIP" else ""
                    src.copy(
                        detail = "Account · ${acc.nickname}$vipSuffix",
                        isSynced = !session.isLoading,
                        statusText = if (session.isLoading) "Syncing" else "Synced with NetEase Cloud"
                    )
                } else {
                    val modeDetail = if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                        "Direct · music.163.com"
                    } else {
                        session.serverUrl
                    }
                    src.copy(
                        detail = modeDetail,
                        isSynced = true,
                        statusText = "Tap to connect NetEase"
                    )
                }
            } else {
                src
            }
        }
    }

    val totalTracks = remember(connected, uiState.songs.size, session.isConnected) {
        val base = connected.sumOf { it.trackCount }
        if (session.isConnected) base + uiState.songs.size else base
    }
    val totalPlaylists = remember(uiState.sourcePlaylistGroups) {
        MockCloudRepository.playlists.size + uiState.sourcePlaylistGroups.sumOf { it.items.size }
    }
    val stats = uiState.currentListeningStats
    val selectedBarIndex = uiState.selectedStatBarIndex.coerceIn(0, stats.bars.lastIndex)
    val selectedBar = uiState.selectedStatBar

    val rules = remember(
        uiState.settings.preferHighQuality,
        uiState.settings.preferLocalFiles,
        uiState.settings.autoFallback,
        uiState.settings.mergeDuplicates
    ) {
        listOf(
            PlaybackRuleSpec(
                key = "hq",
                title = "Prefer highest quality",
                subtitle = "Pick the best copy when a track exists in several sources",
                checked = uiState.settings.preferHighQuality,
                onToggle = { stateHolder.updateSettings { copy(preferHighQuality = !preferHighQuality) } }
            ),
            PlaybackRuleSpec(
                key = "local",
                title = "Prefer local files",
                subtitle = "Play offline copies first to save data",
                checked = uiState.settings.preferLocalFiles,
                onToggle = { stateHolder.updateSettings { copy(preferLocalFiles = !preferLocalFiles) } }
            ),
            PlaybackRuleSpec(
                key = "fallback",
                title = "Fallback automatically",
                subtitle = "Switch source if one is unavailable or region-locked",
                checked = uiState.settings.autoFallback,
                onToggle = { stateHolder.updateSettings { copy(autoFallback = !autoFallback) } }
            ),
            PlaybackRuleSpec(
                key = "merge",
                title = "Merge duplicate tracks",
                subtitle = "Show one entry per song across sources",
                checked = uiState.settings.mergeDuplicates,
                onToggle = { stateHolder.updateSettings { copy(mergeDuplicates = !mergeDuplicates) } }
            )
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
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
                        text = "Me",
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
                                    onClick = { isNetEaseSheetOpen = true }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Connect NetEase source",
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
                                contentDescription = "Settings",
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            item(key = "me_user_card", contentType = "user_card") {
                val account = session.account
                val displayName = if (session.isConnected && account != null) account.nickname else "Lyorn"
                val subtitleText = if (session.isConnected && account != null) {
                    val vip = if (account.vipType > 0) " · VIP" else ""
                    "NetEase connected$vip"
                } else {
                    "4 sources · Tap NetEase to sign in"
                }
                val avatarBitmap = rememberRemoteCover(
                    coverUrl = if (session.isConnected) account?.avatarUrl else null,
                    maxSizePx = 192
                )
                val initialChar = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "L"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .elasticClickable(
                            pressScale = 0.985f,
                            onClick = { isNetEaseSheetOpen = true }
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
                            } else {
                                Text(
                                    text = initialChar,
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold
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
                                        if (session.isConnected) CrColors.StatusGreen else CrColors.StatusAmber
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
                        modifier = Modifier
                            .border(0.dp, Color.Transparent)
                            .padding(start = 4.dp),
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
                            value = String.format(Locale.US, "%.1fK", totalTracks / 1000f),
                            label = "Songs",
                            onClick = { stateHolder.navigateTo(AppDestination.LIBRARY) }
                        )
                        UserStatCounter(
                            value = totalPlaylists.toString(),
                            label = "Playlists",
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
                                text = "LISTENING ACTIVITY",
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
                            options = StatsRange.entries.map { it.label },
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
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)) {
                                    append("$label · $duration")
                                }
                                append(" ($plays plays) · ${stats.deltaLabel}")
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
                                topStart = 6.4.dp,
                                topEnd = 6.4.dp,
                                bottomStart = 3.dp,
                                bottomEnd = 3.dp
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
                                val targetFraction = (bar.heightPercent / 100f).coerceIn(0.08f, 1f)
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
                        Text(
                            text = buildAnnotatedString {
                                append("Peak time ")
                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)) {
                                    append(stats.peakTime)
                                }
                            },
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                        Text(
                            text = buildAnnotatedString {
                                append("Lossless ")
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
                SectionHeader(
                    title = "Sources",
                    actionLabel = "${connected.size} connected",
                    modifier = Modifier.padding(top = 18.dp)
                )
            }

            item(key = "me_sources_stacked_card", contentType = "sources_stacked") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatComma(totalTracks),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "tracks across ${connected.size} sources",
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CrShapes.xs),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        connected.forEach { src ->
                            Box(
                                modifier = Modifier
                                    .weight(src.trackCount.toFloat())
                                    .fillMaxHeight()
                                    .background(Color(src.source.dotColorHex).copy(alpha = 0.85f))
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    connected.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { src ->
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SourceBadge(source = src.source)
                                    Text(
                                        text = formatComma(src.trackCount),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "me_connected_header", contentType = "section_header") {
                SectionHeader(
                    title = "Connected",
                    actionLabel = "Tap NetEase to configure"
                )
            }

            item(key = "me_connected_card", contentType = "connected_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                ) {
                    connected.forEachIndexed { index, src ->
                        ConnectedSourceRow(
                            source = src,
                            onClick = if (src.source == SourceType.NETEASE) {
                                { isNetEaseSheetOpen = true }
                            } else {
                                null
                            }
                        )
                        if (index < connected.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = palette.line)
                        }
                    }
                }
            }

            item(key = "me_rules_header", contentType = "section_header") {
                SectionHeader(title = "Playback rules")
            }

            item(key = "me_rules_card", contentType = "rules_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                ) {
                    rules.forEachIndexed { index, rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = rule.subtitle,
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted
                                )
                            }
                            CrSwitch(
                                checked = rule.checked,
                                onCheckedChange = rule.onToggle
                            )
                        }
                        if (index < rules.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = palette.line)
                        }
                    }
                }
            }

            item(key = "me_add_header", contentType = "section_header") {
                SectionHeader(title = "Add a source")
            }

            item(key = "me_add_grid", contentType = "add_grid") {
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
                                        .height(78.dp)
                                        .crShadow(CrElevationLevel.E1, CrShapes.md)
                                        .clip(CrShapes.md)
                                        .background(palette.surface)
                                        .elasticClickable(
                                            pressScale = 0.94f,
                                            onClick = {
                                                if (opt.label == "More") {
                                                    isNetEaseSheetOpen = true
                                                }
                                            }
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = opt.icon,
                                        contentDescription = null,
                                        tint = palette.inkMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.height(7.dp))
                                    Text(
                                        text = opt.label,
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        NetEaseConnectSheet(
            visible = isNetEaseSheetOpen,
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
    }
}

@Composable
private fun NetEaseConnectSheet(
    visible: Boolean,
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
                            text = "NetEase Cloud Music",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (session.connectionMode == NetEaseConnectionMode.DIRECT) {
                                "Direct NetEase weapi · No local server needed"
                            } else {
                                "NeteaseCloudMusicApiEnhanced / api-enhanced"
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
                            contentDescription = "Close",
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
                    // Connection Mode Selector (Direct | Server)
                    CrSegmentedControl(
                        options = NetEaseConnectionMode.entries.map { it.label },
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
                                    .clip(CircleShape)
                                    .background(CrColors.StatusGreen)
                            )
                            Text(
                                text = "Direct · music.163.com — no local server needed",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                    } else {
                        // Custom api-enhanced Server URL Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CrShapes.md)
                                .background(palette.canvas)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "API SERVER URL",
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
                                        text = "Save & Sync",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.surface
                                    )
                                }
                            }
                            Text(
                                text = "127.0.0.1 on a phone requires `adb reverse tcp:3000 tcp:3000` (or use your PC's LAN IP).",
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
                                    .clip(CircleShape)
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
                                        text = "UID ${account.userId}",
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
                                        text = if (session.isLoading) "Syncing…" else "Sync now",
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
                                        .elasticClickable(pressScale = 0.96f, onClick = onSignOut)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Sign out",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    } else {
                        CrSegmentedControl(
                            options = listOf("QR Login", "Cookie"),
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
                                                contentDescription = "NetEase QR code",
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
                                                    .clip(CircleShape)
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
                                            text = if (qr == null) "Generate QR" else "Refresh QR",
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
                                        text = "PASTE MUSIC_U COOKIE",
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
                                            text = if (session.isLoading) "Connecting…" else "Connect",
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

@Composable
private fun ConnectedSourceRow(
    source: ConnectedSource,
    onClick: (() -> Unit)? = null
) {
    val palette = CrTheme.palette
    val accentColor = Color(source.source.dotColorHex)
    val icon = when (source.source) {
        SourceType.NETEASE, SourceType.WEBDAV -> Icons.Rounded.Cloud
        SourceType.LOCAL -> Icons.Rounded.Smartphone
        else -> Icons.Rounded.Storage
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.elasticClickable(pressScale = 0.985f, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CrShapes.sm)
                .background(accentColor.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = source.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.canvas)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = source.tag,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = source.detail,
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
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (source.isSynced) CrColors.StatusGreen else CrColors.StatusAmber)
                )
                val statusLabel = if (source.isSynced) {
                    source.statusText
                } else {
                    "${source.statusText} · ${(source.syncProgress * 100).toInt()}%"
                }
                Text(
                    text = statusLabel,
                    fontSize = 11.sp,
                    color = palette.inkMuted
                )
                if (!source.isSynced) {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.inkBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(source.syncProgress.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(CrColors.StatusAmber)
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = if (onClick != null) Icons.Rounded.ChevronRight else Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = palette.inkPlaceholder,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatComma(value: Int): String =
    value.toString().reversed().chunked(3).joinToString(",").reversed()
