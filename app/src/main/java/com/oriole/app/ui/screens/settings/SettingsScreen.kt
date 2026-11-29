package com.oriole.app.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.AppDestination
import com.oriole.app.data.LyricAlignment
import com.oriole.app.data.LyricBlurLevel
import com.oriole.app.data.LyricMotionStyle
import com.oriole.app.data.LyricScrollAnchor
import com.oriole.app.data.LyricTextScale
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.ThemePreference
import com.oriole.app.ui.components.CrSegmentedControl
import com.oriole.app.ui.components.CrSwitch
import com.oriole.app.ui.components.SectionHeader
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.reflowContentTransform
import com.oriole.app.ui.motion.springReflow
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.crShadow
import java.util.Locale

/**
 * Grouped e1 white settings cards on the canvas background covering Playback & Audio,
 * BetterLyrics visual & motion controls, Appearance (with Animation Speed presets),
 * Cloud & Storage, and About.
 */
@Composable
fun SettingsScreen(
    uiState: PlayerUiState,
    stateHolder: PlayerStateHolder,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val settings = uiState.settings
    val lyricsMotion = settings.lyricsMotion

    val cacheFraction = (settings.cacheMB.toFloat() / settings.maxCacheMB.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)
    val animatedCacheFraction by animateFloatAsState(
        targetValue = cacheFraction,
        animationSpec = motion.gentleSpring,
        label = "audioCacheFill"
    )
    val cacheLabel = if (settings.cacheMB >= 1024) {
        String.format(Locale.US, "%.1f GB", settings.cacheMB / 1024f)
    } else {
        "${settings.cacheMB} MB"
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
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CrShapes.sm)
                    .elasticClickable(
                        pressScale = 0.90f,
                        onClick = { stateHolder.navigateBack() }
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
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .crShadow(CrElevationLevel.E1, CrShapes.xs)
                    .clip(CrShapes.xs)
                    .background(palette.surface)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "v1.0.0",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkMuted
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = contentPadding.calculateBottomPadding() + 36.dp
            )
        ) {
            item(key = "set_header", contentType = "header") {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = "ME · PREFERENCES",
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Settings",
                        style = CrTextStyles.Display,
                        color = palette.inkPrimary
                    )
                }
            }

            item(key = "set_audio_header", contentType = "section_header") {
                SectionHeader(
                    title = "Playback & audio",
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            item(key = "set_audio_group", contentType = "settings_group") {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preferred quality",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Default stream ceiling",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                        CrSegmentedControl(
                            options = QualityPreference.entries.map { it.label },
                            selectedIndex = QualityPreference.entries.indexOf(settings.preferredQuality),
                            onSelect = { idx -> stateHolder.setQualityPreference(QualityPreference.entries[idx]) },
                            compact = true,
                            modifier = Modifier.width(152.dp)
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Hi-Res direct output",
                        subtitle = "AAudio / USB DAC bypasses Android resampler",
                        checked = settings.hiResDirectOutput,
                        onToggle = {
                            stateHolder.updateSettings { copy(hiResDirectOutput = !hiResDirectOutput) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Gapless playback",
                        subtitle = "Seamless transitions between album tracks",
                        checked = settings.gaplessPlayback,
                        onToggle = {
                            stateHolder.updateSettings { copy(gaplessPlayback = !gaplessPlayback) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "ReplayGain loudness",
                        subtitle = "Normalize volume across different sources",
                        checked = settings.replayGain,
                        onToggle = {
                            stateHolder.updateSettings { copy(replayGain = !replayGain) }
                        }
                    )
                }
            }

            item(key = "set_lyrics_header", contentType = "section_header") {
                SectionHeader(
                    title = "Lyrics",
                    actionLabel = "Preview",
                    onActionClick = { stateHolder.navigateTo(AppDestination.LYRICS) }
                )
            }

            item(key = "set_lyrics_group", contentType = "settings_group") {
                SettingsGroupCard {
                    SettingsSegmentedRow(
                        title = "Alignment",
                        subtitle = "Horizontal anchor & transform origin",
                        options = LyricAlignment.entries.map { it.label },
                        selectedIndex = LyricAlignment.entries.indexOf(lyricsMotion.alignment),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(alignment = LyricAlignment.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSegmentedRow(
                        title = "Focus anchor",
                        subtitle = "Vertical position of active lyric line",
                        options = LyricScrollAnchor.entries.map { it.label },
                        selectedIndex = LyricScrollAnchor.entries.indexOf(lyricsMotion.scrollAnchor),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(scrollAnchor = LyricScrollAnchor.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = "Motion feel",
                        subtitle = "Spring damping for lyric scroll & syllable lift",
                        options = LyricMotionStyle.entries.map { it.label },
                        selectedIndex = LyricMotionStyle.entries.indexOf(lyricsMotion.motionStyle),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(motionStyle = LyricMotionStyle.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = "Depth blur",
                        subtitle = "120 Hz-safe discrete blur tiers on distant lines",
                        options = LyricBlurLevel.entries.map { it.label },
                        selectedIndex = LyricBlurLevel.entries.indexOf(lyricsMotion.blurLevel),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(blurLevel = LyricBlurLevel.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = "Text scale",
                        subtitle = "Lyric typography size multiplier",
                        options = LyricTextScale.entries.map { it.label },
                        selectedIndex = LyricTextScale.entries.indexOf(lyricsMotion.textScale),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(textScale = LyricTextScale.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Word-by-word fill",
                        subtitle = "True YRC / syllable progress on active line",
                        checked = lyricsMotion.wordByWordFill,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(wordByWordFill = !wordByWordFill) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Active word glow",
                        subtitle = "Soft luminous highlight on the sung syllable",
                        checked = lyricsMotion.activeWordGlow,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(activeWordGlow = !activeWordGlow) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Syllable lift & bounce",
                        subtitle = "Gentle spring Y-lift & micro-scale on active word",
                        checked = lyricsMotion.syllableLiftBounce,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(syllableLiftBounce = !syllableLiftBounce) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Inline translation (译)",
                        subtitle = "Show secondary lyric line when available",
                        checked = lyricsMotion.inlineTranslation,
                        onToggle = { stateHolder.toggleInlineTranslation() }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Phonetic / Romaji (音)",
                        subtitle = "Show pronunciation line when available",
                        checked = lyricsMotion.showPhoneticRomaji,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(showPhoneticRomaji = !showPhoneticRomaji) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Adaptive cover tint",
                        subtitle = "Sample subtle album wash behind lyrics",
                        checked = lyricsMotion.adaptiveCoverTint,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(adaptiveCoverTint = !adaptiveCoverTint) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Status bar lyrics",
                        subtitle = "Display live lyric ticker in notification bar",
                        checked = settings.statusBarLyrics,
                        onToggle = {
                            stateHolder.updateSettings { copy(statusBarLyrics = !statusBarLyrics) }
                        }
                    )
                }
            }

            item(key = "set_appearance_header", contentType = "section_header") {
                SectionHeader(title = "Appearance")
            }

            item(key = "set_appearance_group", contentType = "settings_group") {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Theme",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Minimalist white default",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                        CrSegmentedControl(
                            options = ThemePreference.entries.map { it.label },
                            selectedIndex = ThemePreference.entries.indexOf(settings.themePreference),
                            onSelect = { idx -> stateHolder.setThemePreference(ThemePreference.entries[idx]) },
                            compact = true,
                            modifier = Modifier.width(148.dp)
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    AnimationSpeedPresetRow(
                        selectedPreset = settings.animationSpeedPreset,
                        onSelectPreset = { preset -> stateHolder.setAnimationSpeedPreset(preset) }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Dynamic cover wash",
                        subtitle = "Sample faint top tint in Now Playing",
                        checked = settings.dynamicCoverWash,
                        onToggle = {
                            stateHolder.updateSettings { copy(dynamicCoverWash = !dynamicCoverWash) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = "Compact list density",
                        subtitle = "64 dp rows with quality & source badges",
                        checked = settings.compactListDensity,
                        onToggle = {
                            stateHolder.updateSettings { copy(compactListDensity = !compactListDensity) }
                        }
                    )
                }
            }

            item(key = "set_cloud_header", contentType = "section_header") {
                SectionHeader(title = "Cloud & storage")
            }

            item(key = "set_cloud_group", contentType = "settings_group") {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .elasticClickable(
                                pressScale = 0.98f,
                                onClick = { stateHolder.navigateTo(AppDestination.ME) }
                            )
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CrShapes.xs)
                                .background(palette.canvas),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cloud,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sources & priority rules",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "4 connected · NetEase, Navidrome, Jellyfin, Local",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.inkPlaceholder,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = palette.line)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Audio cache",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                                AnimatedContent(
                                    targetState = cacheLabel,
                                    transitionSpec = { reflowContentTransform(motion) },
                                    label = "cacheSizeText"
                                ) { label ->
                                    Text(
                                        text = "$label / 4.0 GB",
                                        fontSize = 12.sp,
                                        color = palette.inkSubtle
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(7.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CrShapes.xs)
                                    .background(palette.inkBorder)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedCacheFraction)
                                        .fillMaxHeight()
                                        .clip(CrShapes.xs)
                                        .background(palette.inkPrimary)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .background(palette.canvas)
                                .elasticClickable(
                                    enabled = settings.cacheMB > 0,
                                    pressScale = 0.93f,
                                    onClick = { stateHolder.clearAudioCache() }
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (settings.cacheMB > 0) "Clear" else "Empty",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (settings.cacheMB > 0) palette.inkSecondary else palette.inkSubtle
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = palette.line)

                    SettingsSwitchRow(
                        title = "Wi-Fi only for Hi-Res",
                        subtitle = "Fall back to 320 kbps on cellular data",
                        checked = settings.wifiOnlyHiRes,
                        onToggle = {
                            stateHolder.updateSettings { copy(wifiOnlyHiRes = !wifiOnlyHiRes) }
                        }
                    )
                }
            }

            item(key = "set_about_header", contentType = "section_header") {
                SectionHeader(title = "About")
            }

            item(key = "set_about_group", contentType = "settings_group") {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CrShapes.xs)
                                .background(palette.canvas),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Oriole",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Android · Kotlin · Jetpack Compose",
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CrShapes.xs)
                                .background(palette.canvas)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Up to date",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSegmentedRow(
    title: String,
    subtitle: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = CrTextStyles.Caption,
                color = palette.inkMuted
            )
        }
        CrSegmentedControl(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            compact = true,
            modifier = Modifier.width(124.dp)
        )
    }
}

@Composable
private fun SettingsStackedSegmentedRow(
    title: String,
    subtitle: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = CrTextStyles.Caption,
                color = palette.inkMuted
            )
        }
        CrSegmentedControl(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            compact = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AnimationSpeedPresetRow(
    selectedPreset: AnimationSpeedPreset,
    onSelectPreset: (AnimationSpeedPreset) -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    var previewAtEnd by remember { mutableStateOf(false) }

    val hintText = when (selectedPreset) {
        AnimationSpeedPreset.OFF -> "Off · Instant transitions without springs"
        AnimationSpeedPreset.FAST -> "Fast · 0.65× crisp, snappy springs"
        AnimationSpeedPreset.NORMAL -> "Normal · Balanced non-linear physics"
        AnimationSpeedPreset.SMOOTH -> "Smooth · 1.4× lyrical, cushioned settle"
    }

    val previewDotOffset by animateDpAsState(
        targetValue = if (previewAtEnd) 26.dp else 2.dp,
        animationSpec = motion.elasticDpSpring,
        label = "animSpeedPreviewDot"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .springReflow(motion)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Animation speed",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                AnimatedContent(
                    targetState = hintText,
                    transitionSpec = { reflowContentTransform(motion) },
                    label = "animSpeedHint"
                ) { hint ->
                    Text(
                        text = hint,
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted
                    )
                }
            }

            // Live micro-preview pill: glides using the active LocalMotionConfig spring
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 18.dp)
                    .clip(CircleShape)
                    .background(palette.canvas)
                    .elasticClickable(
                        pressScale = 0.92f,
                        onClick = { previewAtEnd = !previewAtEnd }
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = previewDotOffset)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                )
            }
        }

        CrSegmentedControl(
            options = AnimationSpeedPreset.entries.map { it.label },
            selectedIndex = AnimationSpeedPreset.entries.indexOf(selectedPreset),
            onSelect = { idx ->
                onSelectPreset(AnimationSpeedPreset.entries[idx])
                previewAtEnd = !previewAtEnd
            },
            compact = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    val palette = CrTheme.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .crShadow(CrElevationLevel.E1, CrShapes.md)
            .clip(CrShapes.md)
            .background(palette.surface)
    ) {
        content()
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = CrTextStyles.Caption,
                color = palette.inkMuted
            )
        }
        CrSwitch(
            checked = checked,
            onCheckedChange = onToggle
        )
    }
}
