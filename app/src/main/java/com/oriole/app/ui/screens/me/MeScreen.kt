package com.oriole.app.ui.screens.me

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AppDestination
import com.oriole.app.data.ConnectedSource
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.SourceType
import com.oriole.app.data.StatsRange
import com.oriole.app.ui.components.CrSegmentedControl
import com.oriole.app.ui.components.CrSwitch
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.components.SourceBadge
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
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
 * Profile, visualized 7D/30D listening activity, connected sources, playback rules, and
 * add-source hub.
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
    val connected = MockCloudRepository.connectedSources
    val totalTracks = remember(connected) { connected.sumOf { it.trackCount } }
    val totalPlaylists = remember {
        MockCloudRepository.playlists.size + MockCloudRepository.sourcePlaylistGroups.sumOf { it.items.size }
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

    LazyColumn(
        modifier = modifier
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
                            .elasticClickable(pressScale = 0.90f, onClick = {}),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add source",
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .crShadow(CrElevationLevel.E2, CrShapes.md)
                    .clip(CrShapes.md)
                    .background(palette.surface)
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
                        Text(
                            text = "L",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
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
                                .background(CrColors.StatusGreen)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lyorn",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "4 sources · Synced",
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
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
                actionLabel = "Drag to set priority"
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
                    ConnectedSourceRow(source = src)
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
                                    .elasticClickable(pressScale = 0.94f, onClick = {}),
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
private fun ConnectedSourceRow(source: ConnectedSource) {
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
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = palette.inkPlaceholder,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatComma(value: Int): String =
    value.toString().reversed().chunked(3).joinToString(",").reversed()
