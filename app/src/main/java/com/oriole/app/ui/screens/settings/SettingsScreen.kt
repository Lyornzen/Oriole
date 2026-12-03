package com.oriole.app.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.backend.storage.AppLogger
import com.oriole.app.backend.storage.DeviceFontInfo
import com.oriole.app.backend.storage.DeviceFontScanner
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Grouped e1 white settings cards covering Playback & Audio (with Wi-Fi only Hi-Res),
 * Playback Rules, BetterLyrics controls, Appearance (Theme, Language EN/ZH, Device Font Picker,
 * Animation Speed presets + Custom Slider), Cloud & Storage (Real Disk Cache + Limit Slider +
 * Auto-clear Cache on Exit), and About (Version + Diagnostic Log Export).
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings = uiState.settings
    val lyricsMotion = settings.lyricsMotion
    val isZh = settings.appLanguage == AppLanguage.CHINESE

    var isFontSheetOpen by remember { mutableStateOf(false) }
    var isExportingLogs by remember { mutableStateOf(false) }
    var exportStatusMessage by remember { mutableStateOf<String?>(null) }
    var exportSucceeded by remember { mutableStateOf(true) }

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
        uiState.biliSession.isConnected,
        uiState.biliSession.account,
        strings.notSignedIn,
        strings.sourceBilibili,
        isZh
    ) {
        val neAcc = uiState.netEaseSession.account
        val biliAcc = uiState.biliSession.account
        val neOk = uiState.netEaseSession.isConnected && neAcc != null
        val biliOk = uiState.biliSession.isConnected && biliAcc != null
        val netEaseLabel = if (isZh) "网易云" else SourceType.NETEASE.displayName
        val biliLabel = strings.sourceBilibili
        when {
            neOk && biliOk -> "2 · $netEaseLabel (${neAcc!!.nickname}) · $biliLabel (${biliAcc!!.uname})"
            neOk -> "1 · $netEaseLabel (${neAcc!!.nickname}) · $biliLabel"
            biliOk -> "1 · $biliLabel (${biliAcc!!.uname}) · $netEaseLabel"
            else -> "${strings.notSignedIn} · $netEaseLabel & $biliLabel"
        }
    }

    val qualityOptions = remember(isZh) {
        QualityPreference.entries.map { pref ->
            if (isZh && pref == QualityPreference.AUTO) "自动" else pref.label
        }
    }
    val themeOptions = remember(isZh) {
        ThemePreference.entries.map { pref ->
            if (!isZh) {
                pref.label
            } else {
                when (pref) {
                    ThemePreference.LIGHT -> "浅色"
                    ThemePreference.AUTO -> "跟随系统"
                    ThemePreference.DARK -> "深色"
                }
            }
        }
    }
    val alignmentOptions = remember(isZh) {
        LyricAlignment.entries.map { align ->
            if (!isZh) align.label else when (align) {
                LyricAlignment.LEFT -> "左对齐"
                LyricAlignment.CENTER -> "居中"
            }
        }
    }
    val anchorOptions = remember(isZh) {
        LyricScrollAnchor.entries.map { anchor ->
            if (!isZh) anchor.label else when (anchor) {
                LyricScrollAnchor.UPPER_THIRD -> "偏上"
                LyricScrollAnchor.CENTER -> "居中"
            }
        }
    }
    val motionFeelOptions = remember(isZh) {
        LyricMotionStyle.entries.map { style ->
            if (!isZh) style.label else when (style) {
                LyricMotionStyle.CRISP -> "利落"
                LyricMotionStyle.BALANCED -> "均衡"
                LyricMotionStyle.FLUID -> "丝滑"
            }
        }
    }
    val blurOptions = remember(isZh) {
        LyricBlurLevel.entries.map { blur ->
            if (!isZh) blur.label else when (blur) {
                LyricBlurLevel.OFF -> "关"
                LyricBlurLevel.SOFT -> "轻柔"
                LyricBlurLevel.MEDIUM -> "适中"
                LyricBlurLevel.DEEP -> "深邃"
            }
        }
    }
    val scaleOptions = remember(isZh) {
        LyricTextScale.entries.map { scale ->
            if (!isZh) scale.label else when (scale) {
                LyricTextScale.COMPACT -> "紧凑"
                LyricTextScale.DEFAULT -> "标准"
                LyricTextScale.LARGE -> "大号"
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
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
                                options = qualityOptions,
                                selectedIndex = QualityPreference.entries.indexOf(settings.preferredQuality),
                                onSelect = { idx -> stateHolder.setQualityPreference(QualityPreference.entries[idx]) },
                                compact = true,
                                modifier = Modifier.width(152.dp)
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
                        AnimatedVisibility(
                            visible = settings.replayGain,
                            enter = expandVertically(motion.reflowSpring) + fadeIn(motion.tweenSpec(180)),
                            exit = shrinkVertically(motion.reflowSpring) + fadeOut(motion.tweenSpec(150))
                        ) {
                            ReplayGainLevelingControls(
                                targetLufs = settings.replayGainTargetLufs,
                                toleranceLufs = settings.replayGainToleranceLufs,
                                targetLabel = strings.replayGainTargetLabel,
                                boundsLabel = strings.replayGainBoundsLabel,
                                graphCaption = strings.replayGainGraphCaption,
                                onTargetChange = { stateHolder.setReplayGainTargetLufs(it) },
                                onToleranceChange = { stateHolder.setReplayGainToleranceLufs(it) }
                            )
                        }
                    }
                }

                item(key = "set_eq_group", contentType = "settings_group") {
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = strings.eqTitle,
                            subtitle = strings.eqSub,
                            checked = settings.eqEnabled,
                            onToggle = { stateHolder.setEqEnabled(!settings.eqEnabled) }
                        )
                        AnimatedVisibility(
                            visible = settings.eqEnabled,
                            enter = expandVertically(motion.reflowSpring) + fadeIn(motion.tweenSpec(180)),
                            exit = shrinkVertically(motion.reflowSpring) + fadeOut(motion.tweenSpec(150))
                        ) {
                            EqualizerPanel(
                                presetName = settings.eqPresetName,
                                bandsDb = settings.eqBandsDb,
                                resetLabel = strings.eqReset,
                                customLabel = strings.eqCustom,
                                onSelectPreset = { name, bands -> stateHolder.applyEqPreset(name, bands) },
                                onBandChange = { idx, db -> stateHolder.setEqBand(idx, db) }
                            )
                        }
                    }
                }

                item(key = "set_rules_header", contentType = "section_header") {
                    SectionHeader(title = strings.playbackRules)
                }

                item(key = "set_rules_group", contentType = "settings_group") {
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = strings.preferHighQuality,
                            subtitle = strings.preferHighQualitySub,
                            checked = settings.preferHighQuality,
                            onToggle = {
                                stateHolder.updateSettings { copy(preferHighQuality = !preferHighQuality) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsSwitchRow(
                            title = strings.preferLocalFiles,
                            subtitle = strings.preferLocalFilesSub,
                            checked = settings.preferLocalFiles,
                            onToggle = {
                                stateHolder.updateSettings { copy(preferLocalFiles = !preferLocalFiles) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsSwitchRow(
                            title = strings.fallbackAutomatically,
                            subtitle = strings.fallbackAutomaticallySub,
                            checked = settings.autoFallback,
                            onToggle = {
                                stateHolder.updateSettings { copy(autoFallback = !autoFallback) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsSwitchRow(
                            title = strings.mergeDuplicates,
                            subtitle = strings.mergeDuplicatesSub,
                            checked = settings.mergeDuplicates,
                            onToggle = {
                                stateHolder.updateSettings { copy(mergeDuplicates = !mergeDuplicates) }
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
                            options = alignmentOptions,
                            selectedIndex = LyricAlignment.entries.indexOf(lyricsMotion.alignment),
                            onSelect = { idx ->
                                stateHolder.updateLyricsMotion { copy(alignment = LyricAlignment.entries[idx]) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsSegmentedRow(
                            title = strings.focusAnchor,
                            subtitle = strings.lyricsQuickTuneTitle,
                            options = anchorOptions,
                            selectedIndex = LyricScrollAnchor.entries.indexOf(lyricsMotion.scrollAnchor),
                            onSelect = { idx ->
                                stateHolder.updateLyricsMotion { copy(scrollAnchor = LyricScrollAnchor.entries[idx]) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsStackedSegmentedRow(
                            title = strings.motionFeel,
                            subtitle = strings.lyricsQuickTuneTitle,
                            options = motionFeelOptions,
                            selectedIndex = LyricMotionStyle.entries.indexOf(lyricsMotion.motionStyle),
                            onSelect = { idx ->
                                stateHolder.updateLyricsMotion { copy(motionStyle = LyricMotionStyle.entries[idx]) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsStackedSegmentedRow(
                            title = strings.depthBlur,
                            subtitle = strings.lyricsQuickTuneTitle,
                            options = blurOptions,
                            selectedIndex = LyricBlurLevel.entries.indexOf(lyricsMotion.blurLevel),
                            onSelect = { idx ->
                                stateHolder.updateLyricsMotion { copy(blurLevel = LyricBlurLevel.entries[idx]) }
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SettingsStackedSegmentedRow(
                            title = strings.textScale,
                            subtitle = strings.lyricsQuickTuneTitle,
                            options = scaleOptions,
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
                            title = strings.lyricsDynamicCoverFill,
                            subtitle = strings.lyricsDynamicCoverFillSub,
                            checked = settings.lyricsDynamicCoverFill,
                            onToggle = {
                                stateHolder.updateSettings { copy(lyricsDynamicCoverFill = !lyricsDynamicCoverFill) }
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
                                options = themeOptions,
                                selectedIndex = ThemePreference.entries.indexOf(settings.themePreference),
                                onSelect = { idx -> stateHolder.setThemePreference(ThemePreference.entries[idx]) },
                                compact = true,
                                modifier = Modifier.width(156.dp)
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
                                modifier = Modifier.width(156.dp)
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.985f,
                                    onClick = { isFontSheetOpen = true }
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
                                    imageVector = Icons.Rounded.FontDownload,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.appFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = settings.selectedFontName.ifBlank { strings.systemDefaultFont },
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
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        AnimationSpeedPresetRow(
                            title = strings.animationSpeed,
                            customLabel = strings.customSpeedLabel,
                            isZh = isZh,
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
                            title = strings.autoClearCacheOnExit,
                            subtitle = strings.autoClearCacheOnExitSub,
                            checked = settings.autoClearCacheOnExit,
                            onToggle = {
                                stateHolder.updateSettings { copy(autoClearCacheOnExit = !autoClearCacheOnExit) }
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
                                    text = "${strings.versionLabel} · ${AppVersion.NAME}",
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

                        HorizontalDivider(thickness = 1.dp, color = palette.line)

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .elasticClickable(
                                        enabled = !isExportingLogs,
                                        pressScale = 0.985f,
                                        onClick = {
                                            isExportingLogs = true
                                            scope.launch {
                                                val summary = buildString {
                                                    append("quality=${settings.preferredQuality}")
                                                    append(", wifiOnlyHiRes=${settings.wifiOnlyHiRes}")
                                                    append(", speed=${settings.animationSpeedPreset}")
                                                    append(", customSpeed=${settings.customAnimationSpeed}")
                                                    append(", lang=${settings.appLanguage}")
                                                    append(", font=${settings.selectedFontName.ifBlank { "default" }}")
                                                    append(", cacheMB=${usedBytes / (1024L * 1024L)}/${sliderLimitMb}")
                                                }
                                                val result = withContext(Dispatchers.IO) {
                                                    AppLogger.exportLogs(context, summary)
                                                }
                                                isExportingLogs = false
                                                result
                                                    .onSuccess { path ->
                                                        exportSucceeded = true
                                                        exportStatusMessage = "${strings.logsExportedPrefix}: $path"
                                                    }
                                                    .onFailure { err ->
                                                        exportSucceeded = false
                                                        exportStatusMessage = "${strings.logsExportFailed}: ${err.message.orEmpty()}"
                                                    }
                                            }
                                        }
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
                                    if (isExportingLogs) {
                                        CircularProgressIndicator(
                                            strokeWidth = 1.8.dp,
                                            color = palette.inkPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.exportLogs,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = strings.exportLogsSub,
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

                            AnimatedVisibility(visible = exportStatusMessage != null) {
                                Text(
                                    text = exportStatusMessage.orEmpty(),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (exportSucceeded) CrColors.StatusGreen else palette.accent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 57.dp, end = 13.dp, bottom = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        FontPickerSheet(
            visible = isFontSheetOpen,
            selectedFontPath = settings.selectedFontPath,
            onSelectFont = { font ->
                val storedName = if (font.path.isBlank()) "" else font.name
                stateHolder.setAppFont(storedName, font.path)
                isFontSheetOpen = false
            },
            onDismiss = { isFontSheetOpen = false }
        )
    }
}

@Composable
private fun FontPickerSheet(
    visible: Boolean,
    selectedFontPath: String,
    onSelectFont: (DeviceFontInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    var fonts by remember { mutableStateOf<List<DeviceFontInfo>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible && fonts.isEmpty()) {
            isScanning = true
            fonts = withContext(Dispatchers.IO) {
                DeviceFontScanner.scanInstalledFonts(context)
            }
            isScanning = false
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
                    .fillMaxHeight(0.76f)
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.selectFontTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.appFontSub,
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
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                if (isScanning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = palette.inkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.scanningFonts,
                            style = CrTextStyles.Body,
                            color = palette.inkMuted
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(
                            items = fonts,
                            key = { it.path.ifBlank { "__default__" } },
                            contentType = { "font_row" }
                        ) { font ->
                            val isSelected = font.path == selectedFontPath
                            val previewFamily = remember(font.path) {
                                if (font.path.isBlank()) FontFamily.Default
                                else DeviceFontScanner.loadFontFamily(font.path)
                            }
                            val displayName = if (font.path.isBlank()) strings.systemDefaultFont else font.name

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .elasticClickable(
                                        pressScale = 0.985f,
                                        onClick = { onSelectFont(font) }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayName,
                                        fontFamily = previewFamily,
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isSelected) palette.accent else palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (font.path.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = font.path.substringAfterLast('/'),
                                            fontSize = 11.sp,
                                            color = palette.inkSubtle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.accent.copy(alpha = 0.12f))
                                            .border(1.dp, palette.accent.copy(alpha = 0.3f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = palette.line)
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
    isZh: Boolean,
    selectedPreset: AnimationSpeedPreset,
    customSpeed: Float,
    onSelectPreset: (AnimationSpeedPreset) -> Unit,
    onChangeCustomSpeed: (Float) -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    var previewAtEnd by remember { mutableStateOf(false) }

    val presetOptions = remember(isZh) {
        AnimationSpeedPreset.entries.map { preset ->
            if (!isZh) preset.label else when (preset) {
                AnimationSpeedPreset.FAST -> "极速"
                AnimationSpeedPreset.NORMAL -> "标准"
                AnimationSpeedPreset.SMOOTH -> "柔和"
                AnimationSpeedPreset.CUSTOM -> "自定义"
            }
        }
    }

    val hintText = when (selectedPreset) {
        AnimationSpeedPreset.FAST -> "${presetOptions[0]} · 1.65×"
        AnimationSpeedPreset.NORMAL -> "${presetOptions[1]} · 1.00×"
        AnimationSpeedPreset.SMOOTH -> "${presetOptions[2]} · 0.60×"
        AnimationSpeedPreset.CUSTOM -> "$customLabel · ${String.format(Locale.US, "%.2fx", customSpeed)}"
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
            options = presetOptions,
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

private data class EqPresetSpec(
    val name: String,
    val bands: List<Float>
)

private val EqPresets = listOf(
    EqPresetSpec("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    EqPresetSpec("Pop", listOf(-1f, 2f, 4f, 4f, 2f, 0f, -1f, 1f, 3f, 4f)),
    EqPresetSpec("Rock", listOf(4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4f, 3f)),
    EqPresetSpec("Vocal", listOf(-3f, -2f, -1f, 2f, 4f, 4f, 3f, 1f, 0f, -1f)),
    EqPresetSpec("Bass", listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)),
    EqPresetSpec("Classical", listOf(3f, 2f, 1f, 0f, 0f, 0f, 1f, 2f, 3f, 4f))
)

private val EqBandLabels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

private val SimulatedRawLufsProfile = List(48) { idx ->
    val waveA = kotlin.math.sin(idx * 0.42).toFloat() * 5.2f
    val waveB = kotlin.math.cos(idx * 0.85).toFloat() * 3.1f
    val spike = when {
        idx in 9..11 -> 5.0f
        idx in 21..23 -> -5.5f
        idx in 34..37 -> 4.6f
        else -> 0f
    }
    (-18.2f + waveA + waveB + spike).coerceIn(-29.5f, -6.5f)
}

@Composable
private fun ReplayGainLevelingControls(
    targetLufs: Float,
    toleranceLufs: Float,
    targetLabel: String,
    boundsLabel: String,
    graphCaption: String,
    onTargetChange: (Float) -> Unit,
    onToleranceChange: (Float) -> Unit
) {
    val palette = CrTheme.palette
    val lowerBound = (targetLufs - toleranceLufs).coerceIn(-30f, -6f)
    val upperBound = (targetLufs + toleranceLufs).coerceIn(-30f, -6f)
    val windowText = remember(targetLufs, lowerBound, upperBound) {
        String.format(Locale.US, "%.1f LUFS · %.1f ~ %.1f LUFS", targetLufs, lowerBound, upperBound)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 13.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.line)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = targetLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkSecondary
            )
            Text(
                text = String.format(Locale.US, "%.1f LUFS", targetLufs),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accent
            )
        }
        Slider(
            value = targetLufs.coerceIn(-24f, -10f),
            onValueChange = { raw ->
                val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(-24f, -10f)
                onTargetChange(snapped)
            },
            valueRange = -24f..-10f,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.inkBorder
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = boundsLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkSecondary
            )
            Text(
                text = windowText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
        }
        Slider(
            value = toleranceLufs.coerceIn(0.5f, 6f),
            onValueChange = { raw ->
                val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(0.5f, 6f)
                onToleranceChange(snapped)
            },
            valueRange = 0.5f..6f,
            colors = SliderDefaults.colors(
                thumbColor = palette.inkPrimary,
                activeTrackColor = palette.inkPrimary,
                inactiveTrackColor = palette.inkBorder
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(CrShapes.sm)
                .background(palette.canvas)
                .border(1.dp, palette.line, CrShapes.sm)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            val corridorColor = palette.accent.copy(alpha = 0.11f)
            val boundLineColor = palette.inkMuted.copy(alpha = 0.65f)
            val targetLineColor = palette.accent
            val rawGhostColor = palette.inkPlaceholder.copy(alpha = 0.42f)
            val leveledBarColor = palette.inkPrimary
            val clampedBarColor = palette.accent

            Canvas(modifier = Modifier.fillMaxSize()) {
                val minLufs = -30f
                val maxLufs = -6f
                fun lufsToY(lufs: Float): Float {
                    val norm = ((lufs - minLufs) / (maxLufs - minLufs)).coerceIn(0f, 1f)
                    return size.height * (1f - norm)
                }

                val yUpper = lufsToY(upperBound)
                val yLower = lufsToY(lowerBound)
                val yTarget = lufsToY(targetLufs)

                drawRect(
                    color = corridorColor,
                    topLeft = Offset(0f, yUpper),
                    size = Size(size.width, (yLower - yUpper).coerceAtLeast(1f))
                )

                val count = SimulatedRawLufsProfile.size
                val slotW = size.width / count.toFloat()
                val barW = (slotW * 0.56f).coerceAtLeast(2f)

                SimulatedRawLufsProfile.forEachIndexed { i, rawLufs ->
                    val leveledLufs = rawLufs.coerceIn(lowerBound, upperBound)
                    val isClamped = kotlin.math.abs(leveledLufs - rawLufs) > 0.1f
                    val x = i * slotW + (slotW - barW) / 2f

                    val yRaw = lufsToY(rawLufs)
                    drawRoundRect(
                        color = rawGhostColor,
                        topLeft = Offset(x, yRaw),
                        size = Size(barW, (size.height - yRaw).coerceAtLeast(2f)),
                        cornerRadius = CornerRadius(2f, 2f)
                    )

                    val yLvl = lufsToY(leveledLufs)
                    drawRoundRect(
                        color = if (isClamped) clampedBarColor else leveledBarColor,
                        topLeft = Offset(x, yLvl),
                        size = Size(barW, (size.height - yLvl).coerceAtLeast(2f)),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                drawLine(
                    color = boundLineColor,
                    start = Offset(0f, yUpper),
                    end = Offset(size.width, yUpper),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )
                drawLine(
                    color = boundLineColor,
                    start = Offset(0f, yLower),
                    end = Offset(size.width, yLower),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )
                drawLine(
                    color = targetLineColor,
                    start = Offset(0f, yTarget),
                    end = Offset(size.width, yTarget),
                    strokeWidth = 1.4.dp.toPx()
                )
            }
        }

        Text(
            text = graphCaption,
            style = CrTextStyles.Caption,
            color = palette.inkMuted
        )
    }
}

@Composable
private fun EqualizerPanel(
    presetName: String,
    bandsDb: List<Float>,
    resetLabel: String,
    customLabel: String,
    onSelectPreset: (String, List<Float>) -> Unit,
    onBandChange: (Int, Float) -> Unit
) {
    val palette = CrTheme.palette

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 13.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.line)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EqPresets.forEach { preset ->
                val isSelected = presetName.equals(preset.name, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .clip(CrShapes.xs)
                        .background(if (isSelected) palette.inkPrimary else palette.canvas)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) palette.inkPrimary else palette.line,
                            shape = CrShapes.xs
                        )
                        .elasticClickable(
                            pressScale = 0.94f,
                            onClick = { onSelectPreset(preset.name, preset.bands) }
                        )
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = preset.name,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) palette.surface else palette.inkSecondary
                    )
                }
            }
            if (presetName.equals("Custom", ignoreCase = true)) {
                Box(
                    modifier = Modifier
                        .clip(CrShapes.xs)
                        .background(palette.accent)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = customLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.surface
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(CrShapes.xs)
                    .background(palette.canvas)
                    .border(1.dp, palette.line, CrShapes.xs)
                    .elasticClickable(
                        pressScale = 0.94f,
                        onClick = { onSelectPreset("Flat", List(10) { 0f }) }
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = resetLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkMuted
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CrShapes.sm)
                .background(palette.canvas)
                .border(1.dp, palette.line, CrShapes.sm)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EqBandLabels.forEachIndexed { idx, freqLabel ->
                val db = bandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
                val dbText = when {
                    db > 0.25f -> "+${db.roundToInt()}"
                    db < -0.25f -> "${db.roundToInt()}"
                    else -> "0"
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = dbText,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (kotlin.math.abs(db) > 0.25f) palette.accent else palette.inkSubtle,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )

                    val trackColor = palette.inkBorder
                    val zeroLineColor = palette.inkPlaceholder
                    val activeFillColor = palette.accent
                    val thumbColor = palette.inkPrimary

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                            .pointerInput(idx) {
                                detectTapGestures { pos ->
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val norm = (1f - (pos.y / h)).coerceIn(0f, 1f)
                                    val newDb = ((norm * 24f - 12f) * 2f).roundToInt() / 2f
                                    onBandChange(idx, newDb.coerceIn(-12f, 12f))
                                }
                            }
                            .pointerInput(idx) {
                                detectVerticalDragGestures { change, _ ->
                                    change.consume()
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val norm = (1f - (change.position.y / h)).coerceIn(0f, 1f)
                                    val newDb = ((norm * 24f - 12f) * 2f).roundToInt() / 2f
                                    onBandChange(idx, newDb.coerceIn(-12f, 12f))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val padY = 6.dp.toPx()
                            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                            val zeroY = padY + usableH * 0.5f
                            val norm = ((db + 12f) / 24f).coerceIn(0f, 1f)
                            val thumbY = padY + usableH * (1f - norm)
                            val trackW = 3.dp.toPx()

                            drawRoundRect(
                                color = trackColor,
                                topLeft = Offset(cx - trackW / 2f, padY),
                                size = Size(trackW, usableH),
                                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                            )
                            drawLine(
                                color = zeroLineColor,
                                start = Offset(cx - 5.dp.toPx(), zeroY),
                                end = Offset(cx + 5.dp.toPx(), zeroY),
                                strokeWidth = 1.dp.toPx()
                            )
                            val fillTop = kotlin.math.min(zeroY, thumbY)
                            val fillBottom = kotlin.math.max(zeroY, thumbY)
                            if (fillBottom - fillTop > 1f) {
                                drawRoundRect(
                                    color = activeFillColor,
                                    topLeft = Offset(cx - trackW / 2f, fillTop),
                                    size = Size(trackW, fillBottom - fillTop),
                                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                                )
                            }
                            drawCircle(
                                color = thumbColor,
                                radius = 5.5.dp.toPx(),
                                center = Offset(cx, thumbY)
                            )
                        }
                    }

                    Text(
                        text = freqLabel,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
