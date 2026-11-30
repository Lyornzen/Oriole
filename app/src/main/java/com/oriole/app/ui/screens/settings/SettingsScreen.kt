package com.oriole.app.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.AppVersion
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.LyricAlignment
import com.oriole.app.data.LyricBlurLevel
import com.oriole.app.data.LyricMotionStyle
import com.oriole.app.data.LyricScrollAnchor
import com.oriole.app.data.LyricTextScale
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.PlayerUiState
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SourceType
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
import kotlin.math.roundToInt

/**
 * Grouped e1 white settings cards covering Playback & Audio, BetterLyrics controls, Appearance
 * (Theme, Language EN/ZH, Animation Speed presets + Custom Slider), real Disk Cache + Limit Slider,
 * and About (`v0.1.2-alpha`).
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
    val strings = LocalAppStrings.current
    val settings = uiState.settings
    val lyricsMotion = settings.lyricsMotion

    LaunchedEffect(Unit) {
        stateHolder.refreshDiskCacheUsage()
    }

    val usedBytes = remember(uiState.cacheBytes, settings.cacheMB) {
        uiState.cacheBytes.coerceAtLeast(settings.cacheMB.toLong() * 1024L * 1024L)
    }
    var sliderLimitMb by remember(settings.maxCacheMB) {
        mutableIntStateOf(settings.maxCacheMB.coerceIn(128, 4096))
    }
    val maxBytes = sliderLimitMb.toFloat() * 1024f * 1024f
    val cacheFraction = if (maxBytes <= 0f) 0f else (usedBytes.toFloat() / maxBytes).coerceIn(0f, 1f)
    val animatedCacheFraction by animateFloatAsState(
        targetValue = cacheFraction,
        animationSpec = motion.gentleSpring,
        label = "audioCacheFill"
    )
    val cacheLabel = remember(usedBytes) { formatByteSize(usedBytes) }
    val maxCacheLabel = remember(sliderLimitMb) { formatMbSize(sliderLimitMb) }

    val connectedSourcesSubtitle = remember(
        uiState.netEaseSession.isConnected,
        uiState.netEaseSession.account,
        strings.notSignedIn
    ) {
        val acc = uiState.netEaseSession.account
        if (uiState.netEaseSession.isConnected && acc != null) {
            "1 · ${SourceType.NETEASE.displayName} · ${acc.nickname}"
        } else {
            "${strings.notSignedIn} · NetEase Direct PC"
        }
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
                    contentDescription = null,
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
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "v${AppVersion.NAME}",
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
                        text = strings.settingsOverline.uppercase(),
                        style = CrTextStyles.Overline,
                        color = palette.inkSubtle
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.settings,
                        style = CrTextStyles.Display,
                        color = palette.inkPrimary
                    )
                }
            }

            item(key = "set_audio_header", contentType = "section_header") {
                SectionHeader(
                    title = strings.playbackAndAudio,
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
                                text = strings.preferredQuality,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = strings.preferredQualitySub,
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
                        title = strings.hiResDirectOutput,
                        subtitle = strings.hiResDirectOutputSub,
                        checked = settings.hiResDirectOutput,
                        onToggle = {
                            stateHolder.updateSettings { copy(hiResDirectOutput = !hiResDirectOutput) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.gaplessPlayback,
                        subtitle = strings.gaplessPlaybackSub,
                        checked = settings.gaplessPlayback,
                        onToggle = {
                            stateHolder.updateSettings { copy(gaplessPlayback = !gaplessPlayback) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.replayGain,
                        subtitle = strings.replayGainSub,
                        checked = settings.replayGain,
                        onToggle = {
                            stateHolder.updateSettings { copy(replayGain = !replayGain) }
                        }
                    )
                }
            }

            item(key = "set_lyrics_header", contentType = "section_header") {
                SectionHeader(
                    title = strings.lyricsSection,
                    actionLabel = strings.preview,
                    onActionClick = { stateHolder.navigateTo(AppDestination.LYRICS) }
                )
            }

            item(key = "set_lyrics_group", contentType = "settings_group") {
                SettingsGroupCard {
                    SettingsSegmentedRow(
                        title = strings.alignment,
                        subtitle = strings.lyricsQuickTuneTitle,
                        options = LyricAlignment.entries.map { it.label },
                        selectedIndex = LyricAlignment.entries.indexOf(lyricsMotion.alignment),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(alignment = LyricAlignment.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSegmentedRow(
                        title = strings.focusAnchor,
                        subtitle = strings.lyricsQuickTuneTitle,
                        options = LyricScrollAnchor.entries.map { it.label },
                        selectedIndex = LyricScrollAnchor.entries.indexOf(lyricsMotion.scrollAnchor),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(scrollAnchor = LyricScrollAnchor.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = strings.motionFeel,
                        subtitle = strings.lyricsQuickTuneTitle,
                        options = LyricMotionStyle.entries.map { it.label },
                        selectedIndex = LyricMotionStyle.entries.indexOf(lyricsMotion.motionStyle),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(motionStyle = LyricMotionStyle.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = strings.depthBlur,
                        subtitle = strings.lyricsQuickTuneTitle,
                        options = LyricBlurLevel.entries.map { it.label },
                        selectedIndex = LyricBlurLevel.entries.indexOf(lyricsMotion.blurLevel),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(blurLevel = LyricBlurLevel.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsStackedSegmentedRow(
                        title = strings.textScale,
                        subtitle = strings.lyricsQuickTuneTitle,
                        options = LyricTextScale.entries.map { it.label },
                        selectedIndex = LyricTextScale.entries.indexOf(lyricsMotion.textScale),
                        onSelect = { idx ->
                            stateHolder.updateLyricsMotion { copy(textScale = LyricTextScale.entries[idx]) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.wordByWordFill,
                        subtitle = strings.wordByWordFillSub,
                        checked = lyricsMotion.wordByWordFill,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(wordByWordFill = !wordByWordFill) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.activeWordGlow,
                        subtitle = strings.activeWordGlowSub,
                        checked = lyricsMotion.activeWordGlow,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(activeWordGlow = !activeWordGlow) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.syllableLiftBounce,
                        subtitle = strings.syllableLiftBounceSub,
                        checked = lyricsMotion.syllableLiftBounce,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(syllableLiftBounce = !syllableLiftBounce) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.inlineTranslation,
                        subtitle = strings.inlineTranslationSub,
                        checked = lyricsMotion.inlineTranslation,
                        onToggle = { stateHolder.toggleInlineTranslation() }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.phoneticRomaji,
                        subtitle = strings.phoneticRomajiSub,
                        checked = lyricsMotion.showPhoneticRomaji,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(showPhoneticRomaji = !showPhoneticRomaji) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.adaptiveCoverTint,
                        subtitle = strings.adaptiveCoverTintSub,
                        checked = lyricsMotion.adaptiveCoverTint,
                        onToggle = {
                            stateHolder.updateLyricsMotion { copy(adaptiveCoverTint = !adaptiveCoverTint) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.statusBarLyrics,
                        subtitle = strings.statusBarLyricsSub,
                        checked = settings.statusBarLyrics,
                        onToggle = {
                            stateHolder.updateSettings { copy(statusBarLyrics = !statusBarLyrics) }
                        }
                    )
                }
            }

            item(key = "set_appearance_header", contentType = "section_header") {
                SectionHeader(title = strings.appearance)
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
                                text = strings.theme,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = strings.themeSub,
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.language,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = strings.languageSub,
                                style = CrTextStyles.Caption,
                                color = palette.inkMuted
                            )
                        }
                        CrSegmentedControl(
                            options = AppLanguage.entries.map { it.label },
                            selectedIndex = AppLanguage.entries.indexOf(settings.appLanguage),
                            onSelect = { idx -> stateHolder.setAppLanguage(AppLanguage.entries[idx]) },
                            compact = true,
                            modifier = Modifier.width(148.dp)
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    AnimationSpeedPresetRow(
                        title = strings.animationSpeed,
                        customLabel = strings.customSpeedLabel,
                        selectedPreset = settings.animationSpeedPreset,
                        customSpeed = settings.customAnimationSpeed,
                        onSelectPreset = { preset -> stateHolder.setAnimationSpeedPreset(preset) },
                        onChangeCustomSpeed = { speed -> stateHolder.setCustomAnimationSpeed(speed) }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.dynamicCoverWash,
                        subtitle = strings.dynamicCoverWashSub,
                        checked = settings.dynamicCoverWash,
                        onToggle = {
                            stateHolder.updateSettings { copy(dynamicCoverWash = !dynamicCoverWash) }
                        }
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.line)
                    SettingsSwitchRow(
                        title = strings.compactDensity,
                        subtitle = strings.compactDensitySub,
                        checked = settings.compactListDensity,
                        onToggle = {
                            stateHolder.updateSettings { copy(compactListDensity = !compactListDensity) }
                        }
                    )
                }
            }

            item(key = "set_cloud_header", contentType = "section_header") {
                SectionHeader(title = strings.cloudAndStorage)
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
                                text = strings.sourcesAndRules,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = connectedSourcesSubtitle,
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
                                    text = strings.audioCache,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                                AnimatedContent(
                                    targetState = "$cacheLabel / $maxCacheLabel",
                                    transitionSpec = { reflowContentTransform(motion) },
                                    label = "cacheSizeText"
                                ) { label ->
                                    Text(
                                        text = label,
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
                                    enabled = usedBytes > 0L,
                                    pressScale = 0.93f,
                                    onClick = { stateHolder.clearAudioCache() }
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (usedBytes > 0L) strings.clear else strings.empty,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (usedBytes > 0L) palette.inkSecondary else palette.inkSubtle
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = palette.line)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.cacheLimit,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = maxCacheLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.cacheLimitSub,
                            style = CrTextStyles.Caption,
                            color = palette.inkMuted
                        )
                        Slider(
                            value = sliderLimitMb.toFloat().coerceIn(128f, 4096f),
                            onValueChange = { raw ->
                                sliderLimitMb = ((raw / 128f).roundToInt() * 128).coerceIn(128, 4096)
                            },
                            onValueChangeFinished = {
                                stateHolder.setMaxCacheMB(sliderLimitMb)
                            },
                            valueRange = 128f..4096f,
                            steps = 30,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.inkPrimary,
                                activeTrackColor = palette.inkPrimary,
                                inactiveTrackColor = palette.inkBorder,
                                activeTickColor = palette.surface.copy(alpha = 0.5f),
                                inactiveTickColor = palette.inkPlaceholder.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = palette.line)

                    SettingsSwitchRow(
                        title = strings.wifiOnlyHiRes,
                        subtitle = strings.wifiOnlyHiResSub,
                        checked = settings.wifiOnlyHiRes,
                        onToggle = {
                            stateHolder.updateSettings { copy(wifiOnlyHiRes = !wifiOnlyHiRes) }
                        }
                    )
                }
            }

            item(key = "set_about_header", contentType = "section_header") {
                SectionHeader(title = strings.about)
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
                                text = "v${AppVersion.NAME}",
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

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun formatMbSize(mb: Int): String = if (mb >= 1024) {
    String.format(Locale.US, "%.1f GB", mb / 1024f)
} else {
    "$mb MB"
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
    title: String,
    customLabel: String,
    selectedPreset: AnimationSpeedPreset,
    customSpeed: Float,
    onSelectPreset: (AnimationSpeedPreset) -> Unit,
    onChangeCustomSpeed: (Float) -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    var previewAtEnd by remember { mutableStateOf(false) }

    val hintText = when (selectedPreset) {
        AnimationSpeedPreset.FAST -> "Fast · 1.65×"
        AnimationSpeedPreset.NORMAL -> "Normal · 1.00×"
        AnimationSpeedPreset.SMOOTH -> "Smooth · 0.60×"
        AnimationSpeedPreset.CUSTOM -> "${customLabel} · ${String.format(Locale.US, "%.2fx", customSpeed)}"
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
                    text = title,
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

        AnimatedVisibility(
            visible = selectedPreset == AnimationSpeedPreset.CUSTOM,
            enter = expandVertically(motion.reflowSpring) + fadeIn(motion.tweenSpec(180)),
            exit = shrinkVertically(motion.reflowSpring) + fadeOut(motion.tweenSpec(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = customLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", customSpeed),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent
                    )
                }
                Slider(
                    value = customSpeed.coerceIn(0.3f, 2.5f),
                    onValueChange = { onChangeCustomSpeed(it) },
                    valueRange = 0.3f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.inkBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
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
