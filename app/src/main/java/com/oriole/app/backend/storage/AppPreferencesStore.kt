package com.oriole.app.backend.storage

import android.content.Context
import android.content.SharedPreferences
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.AppSettings
import com.oriole.app.data.LyricAlignment
import com.oriole.app.data.LyricBlurLevel
import com.oriole.app.data.LyricMotionStyle
import com.oriole.app.data.LyricScrollAnchor
import com.oriole.app.data.LyricTextScale
import com.oriole.app.data.LyricsMotionSettings
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.QqMusicConnectionMode
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SourceType
import com.oriole.app.data.ThemePreference

/**
 * Persisted NetEase session configuration and user identity.
 */
data class StoredSession(
    val connectionMode: NetEaseConnectionMode = NetEaseConnectionMode.DIRECT,
    val netEaseBaseUrl: String = DEFAULT_NETEASE_URL,
    val netEaseCookie: String = "",
    val userId: Long? = null,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val vipType: Int = 0,
    val biliCookie: String = "",
    val biliMid: Long? = null,
    val biliUname: String? = null,
    val biliAvatarUrl: String? = null,
    val biliVipType: Int = 0,
    val qqConnectionMode: QqMusicConnectionMode = QqMusicConnectionMode.DIRECT,
    val qqBaseUrl: String = DEFAULT_QQ_URL,
    val qqCookie: String = "",
    val qqDeviceJson: String = "",
    val qqUserId: String? = null,
    val qqNickname: String? = null,
    val qqAvatarUrl: String? = null,
    val qqIsVip: Boolean = false,
    val qqVipLevel: String = ""
) {
    companion object {
        const val DEFAULT_NETEASE_URL = "http://192.168.1.100:3000"
        const val DEFAULT_QQ_URL = "http://192.168.1.100:3200"
    }
}

/**
 * Persisted real listening activity metrics.
 */
data class ListeningStatsSnapshot(
    val totalListeningSeconds: Int = 0,
    val dailyListeningSeconds: List<Int> = List(7) { 0 },
    val dailyPlayCounts: List<Int> = List(7) { 0 },
    val losslessPlaysCount: Int = 0,
    val totalPlaysCount: Int = 0
)

/**
 * Persistence abstraction for user preferences, NetEase session, liked items, and real stats.
 */
interface PreferencesStore {
    fun loadSession(): StoredSession
    fun saveSession(session: StoredSession)
    fun clearAuthCookie()
    fun clearBiliCookie() {}
    fun clearQqCookie() {}
    fun loadLikedSongIds(): List<String>?
    fun saveLikedSongIds(ids: List<String>)
    fun loadLikedPlaylistIds(): List<String>? = null
    fun saveLikedPlaylistIds(ids: List<String>) {}
    fun loadSourceOrder(): List<SourceType>? = null
    fun saveSourceOrder(order: List<SourceType>) {}
    fun loadSettings(): AppSettings?
    fun saveSettings(settings: AppSettings)
    fun loadListeningStats(): ListeningStatsSnapshot = ListeningStatsSnapshot()
    fun saveListeningStats(stats: ListeningStatsSnapshot) {}
}

/**
 * In-memory no-op [PreferencesStore] used in pure JVM unit tests.
 */
class NoOpPreferencesStore : PreferencesStore {
    private var session = StoredSession()
    private var likedIds: List<String>? = null
    private var likedPlaylistIds: List<String>? = null
    private var sourceOrder: List<SourceType>? = null
    private var settings: AppSettings? = null
    private var listeningStats = ListeningStatsSnapshot()

    override fun loadSession(): StoredSession = session
    override fun saveSession(session: StoredSession) {
        this.session = session
    }

    override fun clearAuthCookie() {
        session = session.copy(netEaseCookie = "", userId = null, nickname = null, avatarUrl = null, vipType = 0)
    }

    override fun clearBiliCookie() {
        session = session.copy(biliCookie = "", biliMid = null, biliUname = null, biliAvatarUrl = null, biliVipType = 0)
    }

    override fun clearQqCookie() {
        session = session.copy(
            qqCookie = "",
            qqUserId = null,
            qqNickname = null,
            qqAvatarUrl = null,
            qqIsVip = false,
            qqVipLevel = ""
        )
    }

    override fun loadLikedSongIds(): List<String>? = likedIds
    override fun saveLikedSongIds(ids: List<String>) {
        likedIds = ids
    }

    override fun loadLikedPlaylistIds(): List<String>? = likedPlaylistIds
    override fun saveLikedPlaylistIds(ids: List<String>) {
        likedPlaylistIds = ids
    }

    override fun loadSourceOrder(): List<SourceType>? = sourceOrder
    override fun saveSourceOrder(order: List<SourceType>) {
        sourceOrder = order
    }

    override fun loadSettings(): AppSettings? = settings
    override fun saveSettings(settings: AppSettings) {
        this.settings = settings
    }

    override fun loadListeningStats(): ListeningStatsSnapshot = listeningStats
    override fun saveListeningStats(stats: ListeningStatsSnapshot) {
        this.listeningStats = stats
    }
}

/**
 * Android [SharedPreferences]-backed persistence store with zero external dependencies.
 */
class SharedPreferencesStore(context: Context) : PreferencesStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadSession(): StoredSession {
        val mode = enumByName(prefs.getString(KEY_NETEASE_MODE, null), NetEaseConnectionMode.DIRECT)
        val baseUrl = prefs.getString(KEY_NETEASE_URL, StoredSession.DEFAULT_NETEASE_URL)
            ?: StoredSession.DEFAULT_NETEASE_URL
        val cookie = prefs.getString(KEY_NETEASE_COOKIE, "") ?: ""
        val hasUid = prefs.contains(KEY_NETEASE_UID)
        val uid = if (hasUid) prefs.getLong(KEY_NETEASE_UID, 0L) else null
        val biliCookie = prefs.getString(KEY_BILI_COOKIE, "") ?: ""
        val hasBiliMid = prefs.contains(KEY_BILI_MID)
        val biliMid = if (hasBiliMid) prefs.getLong(KEY_BILI_MID, 0L) else null
        val qqMode = enumByName(prefs.getString(KEY_QQ_MODE, null), QqMusicConnectionMode.DIRECT)
        val qqBaseUrl = prefs.getString(KEY_QQ_URL, StoredSession.DEFAULT_QQ_URL)
            ?: StoredSession.DEFAULT_QQ_URL
        val qqCookie = prefs.getString(KEY_QQ_COOKIE, "") ?: ""
        val qqDeviceJson = prefs.getString(KEY_QQ_DEVICE_JSON, "") ?: ""
        return StoredSession(
            connectionMode = mode,
            netEaseBaseUrl = baseUrl,
            netEaseCookie = cookie,
            userId = uid,
            nickname = prefs.getString(KEY_NETEASE_NICKNAME, null),
            avatarUrl = prefs.getString(KEY_NETEASE_AVATAR, null),
            vipType = prefs.getInt(KEY_NETEASE_VIP, 0),
            biliCookie = biliCookie,
            biliMid = biliMid,
            biliUname = prefs.getString(KEY_BILI_UNAME, null),
            biliAvatarUrl = prefs.getString(KEY_BILI_AVATAR, null),
            biliVipType = prefs.getInt(KEY_BILI_VIP, 0),
            qqConnectionMode = qqMode,
            qqBaseUrl = qqBaseUrl,
            qqCookie = qqCookie,
            qqDeviceJson = qqDeviceJson,
            qqUserId = prefs.getString(KEY_QQ_UID, null),
            qqNickname = prefs.getString(KEY_QQ_NICKNAME, null),
            qqAvatarUrl = prefs.getString(KEY_QQ_AVATAR, null),
            qqIsVip = prefs.getBoolean(KEY_QQ_VIP, false),
            qqVipLevel = prefs.getString(KEY_QQ_VIP_LEVEL, "") ?: ""
        )
    }

    override fun saveSession(session: StoredSession) {
        prefs.edit().apply {
            putString(KEY_NETEASE_MODE, session.connectionMode.name)
            putString(KEY_NETEASE_URL, session.netEaseBaseUrl)
            putString(KEY_NETEASE_COOKIE, session.netEaseCookie)
            if (session.userId != null) {
                putLong(KEY_NETEASE_UID, session.userId)
            } else {
                remove(KEY_NETEASE_UID)
            }
            putString(KEY_NETEASE_NICKNAME, session.nickname)
            putString(KEY_NETEASE_AVATAR, session.avatarUrl)
            putInt(KEY_NETEASE_VIP, session.vipType)
            putString(KEY_BILI_COOKIE, session.biliCookie)
            if (session.biliMid != null) {
                putLong(KEY_BILI_MID, session.biliMid)
            } else {
                remove(KEY_BILI_MID)
            }
            putString(KEY_BILI_UNAME, session.biliUname)
            putString(KEY_BILI_AVATAR, session.biliAvatarUrl)
            putInt(KEY_BILI_VIP, session.biliVipType)
            putString(KEY_QQ_MODE, session.qqConnectionMode.name)
            putString(KEY_QQ_URL, session.qqBaseUrl)
            putString(KEY_QQ_COOKIE, session.qqCookie)
            putString(KEY_QQ_DEVICE_JSON, session.qqDeviceJson)
            if (session.qqUserId != null) {
                putString(KEY_QQ_UID, session.qqUserId)
            } else {
                remove(KEY_QQ_UID)
            }
            putString(KEY_QQ_NICKNAME, session.qqNickname)
            putString(KEY_QQ_AVATAR, session.qqAvatarUrl)
            putBoolean(KEY_QQ_VIP, session.qqIsVip)
            putString(KEY_QQ_VIP_LEVEL, session.qqVipLevel)
            apply()
        }
    }

    override fun clearAuthCookie() {
        prefs.edit()
            .remove(KEY_NETEASE_COOKIE)
            .remove(KEY_NETEASE_UID)
            .remove(KEY_NETEASE_NICKNAME)
            .remove(KEY_NETEASE_AVATAR)
            .remove(KEY_NETEASE_VIP)
            .apply()
    }

    override fun clearBiliCookie() {
        prefs.edit()
            .remove(KEY_BILI_COOKIE)
            .remove(KEY_BILI_MID)
            .remove(KEY_BILI_UNAME)
            .remove(KEY_BILI_AVATAR)
            .remove(KEY_BILI_VIP)
            .apply()
    }

    override fun clearQqCookie() {
        prefs.edit()
            .remove(KEY_QQ_COOKIE)
            .remove(KEY_QQ_UID)
            .remove(KEY_QQ_NICKNAME)
            .remove(KEY_QQ_AVATAR)
            .remove(KEY_QQ_VIP)
            .remove(KEY_QQ_VIP_LEVEL)
            .apply()
    }

    override fun loadLikedSongIds(): List<String>? {
        if (!prefs.contains(KEY_LIKED_IDS)) return null
        val raw = prefs.getString(KEY_LIKED_IDS, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    override fun saveLikedSongIds(ids: List<String>) {
        prefs.edit()
            .putString(KEY_LIKED_IDS, ids.joinToString(","))
            .apply()
    }

    override fun loadLikedPlaylistIds(): List<String>? {
        if (!prefs.contains(KEY_LIKED_PLAYLIST_IDS)) return null
        val raw = prefs.getString(KEY_LIKED_PLAYLIST_IDS, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    override fun saveLikedPlaylistIds(ids: List<String>) {
        prefs.edit()
            .putString(KEY_LIKED_PLAYLIST_IDS, ids.joinToString(","))
            .apply()
    }

    override fun loadSourceOrder(): List<SourceType>? {
        if (!prefs.contains(KEY_SOURCE_ORDER)) return null
        val raw = prefs.getString(KEY_SOURCE_ORDER, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { token ->
            val trimmed = token.trim()
            SourceType.entries.firstOrNull { it.name == trimmed }
        }
    }

    override fun saveSourceOrder(order: List<SourceType>) {
        prefs.edit()
            .putString(KEY_SOURCE_ORDER, order.joinToString(",") { it.name })
            .apply()
    }

    override fun loadListeningStats(): ListeningStatsSnapshot {
        val total = prefs.getInt(KEY_STATS_TOTAL_SEC, 0)
        val dailySec = parseIntList(prefs.getString(KEY_STATS_DAILY_SEC, null), 7)
        val dailyPlays = parseIntList(prefs.getString(KEY_STATS_DAILY_PLAYS, null), 7)
        val lossless = prefs.getInt(KEY_STATS_LOSSLESS_PLAYS, 0)
        val totalPlays = prefs.getInt(KEY_STATS_TOTAL_PLAYS, 0)
        return ListeningStatsSnapshot(
            totalListeningSeconds = total,
            dailyListeningSeconds = dailySec,
            dailyPlayCounts = dailyPlays,
            losslessPlaysCount = lossless,
            totalPlaysCount = totalPlays
        )
    }

    override fun saveListeningStats(stats: ListeningStatsSnapshot) {
        prefs.edit().apply {
            putInt(KEY_STATS_TOTAL_SEC, stats.totalListeningSeconds)
            putString(KEY_STATS_DAILY_SEC, stats.dailyListeningSeconds.joinToString(","))
            putString(KEY_STATS_DAILY_PLAYS, stats.dailyPlayCounts.joinToString(","))
            putInt(KEY_STATS_LOSSLESS_PLAYS, stats.losslessPlaysCount)
            putInt(KEY_STATS_TOTAL_PLAYS, stats.totalPlaysCount)
            apply()
        }
    }

    override fun loadSettings(): AppSettings? {
        if (!prefs.getBoolean(KEY_HAS_SETTINGS, false)) return null
        val def = AppSettings()
        val defLyrics = def.lyricsMotion
        val lyricsMotion = LyricsMotionSettings(
            alignment = enumByName(prefs.getString(KEY_LY_ALIGN, null), defLyrics.alignment),
            scrollAnchor = enumByName(prefs.getString(KEY_LY_ANCHOR, null), defLyrics.scrollAnchor),
            motionStyle = enumByName(prefs.getString(KEY_LY_MOTION, null), defLyrics.motionStyle),
            blurLevel = enumByName(prefs.getString(KEY_LY_BLUR_LEVEL, null), defLyrics.blurLevel),
            textScale = enumByName(prefs.getString(KEY_LY_SCALE, null), defLyrics.textScale),
            wordByWordFill = prefs.getBoolean(KEY_WORD_LYRICS, defLyrics.wordByWordFill),
            activeWordGlow = prefs.getBoolean(KEY_LY_GLOW, defLyrics.activeWordGlow),
            syllableLiftBounce = prefs.getBoolean(KEY_LY_BOUNCE, defLyrics.syllableLiftBounce),
            inlineTranslation = prefs.getBoolean(KEY_INLINE_TRANS, defLyrics.inlineTranslation),
            showPhoneticRomaji = prefs.getBoolean(KEY_LY_ROMAJI, defLyrics.showPhoneticRomaji),
            adaptiveCoverTint = prefs.getBoolean(KEY_LY_TINT, defLyrics.adaptiveCoverTint)
        )
        return AppSettings(
            preferredQuality = enumByName(prefs.getString(KEY_QUALITY, null), def.preferredQuality),
            themePreference = enumByName(prefs.getString(KEY_THEME, null), def.themePreference),
            animationSpeedPreset = enumByName(prefs.getString(KEY_ANIM_SPEED, null), def.animationSpeedPreset),
            customAnimationSpeed = prefs.getFloat(KEY_CUSTOM_ANIM_SPEED, def.customAnimationSpeed).coerceIn(0.3f, 2.5f),
            appLanguage = enumByName(prefs.getString(KEY_LANGUAGE, null), def.appLanguage),
            selectedFontName = prefs.getString(KEY_FONT_NAME, def.selectedFontName) ?: "",
            selectedFontPath = prefs.getString(KEY_FONT_PATH, def.selectedFontPath) ?: "",
            inlineTranslation = lyricsMotion.inlineTranslation,
            cacheMB = prefs.getInt(KEY_CACHE_MB, 0),
            maxCacheMB = prefs.getInt(KEY_MAX_CACHE_MB, def.maxCacheMB).coerceIn(128, 4096),
            autoClearCacheOnExit = prefs.getBoolean(KEY_AUTO_CLEAR_CACHE, def.autoClearCacheOnExit),
            preferHighQuality = prefs.getBoolean(KEY_PREF_HQ, def.preferHighQuality),
            preferLocalFiles = prefs.getBoolean(KEY_PREF_LOCAL, def.preferLocalFiles),
            autoFallback = prefs.getBoolean(KEY_AUTO_FALLBACK, def.autoFallback),
            mergeDuplicates = prefs.getBoolean(KEY_MERGE_DUPES, def.mergeDuplicates),
            autoplaySimilar = prefs.getBoolean(KEY_AUTOPLAY, def.autoplaySimilar),
            hiResDirectOutput = prefs.getBoolean(KEY_HIRES_DIRECT, def.hiResDirectOutput),
            gaplessPlayback = prefs.getBoolean(KEY_GAPLESS, def.gaplessPlayback),
            replayGain = prefs.getBoolean(KEY_REPLAY_GAIN, def.replayGain),
            replayGainTargetLufs = prefs.getFloat(KEY_RG_TARGET_LUFS, def.replayGainTargetLufs).coerceIn(-24f, -10f),
            replayGainToleranceLufs = prefs.getFloat(KEY_RG_TOLERANCE_LUFS, def.replayGainToleranceLufs).coerceIn(0.5f, 6f),
            eqEnabled = prefs.getBoolean(KEY_EQ_ENABLED, def.eqEnabled),
            eqBandsDb = parseFloatList(prefs.getString(KEY_EQ_BANDS, null), 10, -12f, 12f),
            eqPresetName = prefs.getString(KEY_EQ_PRESET, def.eqPresetName) ?: def.eqPresetName,
            lyricsDynamicCoverFill = prefs.getBoolean(KEY_LY_COVER_FILL, def.lyricsDynamicCoverFill),
            wordByWordLyrics = lyricsMotion.wordByWordFill,
            lyricDepthBlur = lyricsMotion.blurLevel != LyricBlurLevel.OFF,
            statusBarLyrics = prefs.getBoolean(KEY_STATUS_LYRICS, def.statusBarLyrics),
            dynamicCoverWash = prefs.getBoolean(KEY_COVER_WASH, def.dynamicCoverWash),
            compactListDensity = prefs.getBoolean(KEY_COMPACT_DENSITY, def.compactListDensity),
            wifiOnlyHiRes = prefs.getBoolean(KEY_WIFI_HIRES, def.wifiOnlyHiRes),
            lyricsMotion = lyricsMotion
        )
    }

    override fun saveSettings(settings: AppSettings) {
        val ly = settings.lyricsMotion
        prefs.edit().apply {
            putBoolean(KEY_HAS_SETTINGS, true)
            putString(KEY_QUALITY, settings.preferredQuality.name)
            putString(KEY_THEME, settings.themePreference.name)
            putString(KEY_ANIM_SPEED, settings.animationSpeedPreset.name)
            putFloat(KEY_CUSTOM_ANIM_SPEED, settings.customAnimationSpeed)
            putString(KEY_LANGUAGE, settings.appLanguage.name)
            putString(KEY_FONT_NAME, settings.selectedFontName)
            putString(KEY_FONT_PATH, settings.selectedFontPath)
            putBoolean(KEY_INLINE_TRANS, ly.inlineTranslation)
            putInt(KEY_CACHE_MB, settings.cacheMB)
            putInt(KEY_MAX_CACHE_MB, settings.maxCacheMB)
            putBoolean(KEY_AUTO_CLEAR_CACHE, settings.autoClearCacheOnExit)
            putBoolean(KEY_PREF_HQ, settings.preferHighQuality)
            putBoolean(KEY_PREF_LOCAL, settings.preferLocalFiles)
            putBoolean(KEY_AUTO_FALLBACK, settings.autoFallback)
            putBoolean(KEY_MERGE_DUPES, settings.mergeDuplicates)
            putBoolean(KEY_AUTOPLAY, settings.autoplaySimilar)
            putBoolean(KEY_HIRES_DIRECT, settings.hiResDirectOutput)
            putBoolean(KEY_GAPLESS, settings.gaplessPlayback)
            putBoolean(KEY_REPLAY_GAIN, settings.replayGain)
            putFloat(KEY_RG_TARGET_LUFS, settings.replayGainTargetLufs)
            putFloat(KEY_RG_TOLERANCE_LUFS, settings.replayGainToleranceLufs)
            putBoolean(KEY_EQ_ENABLED, settings.eqEnabled)
            putString(KEY_EQ_BANDS, settings.eqBandsDb.joinToString(","))
            putString(KEY_EQ_PRESET, settings.eqPresetName)
            putBoolean(KEY_LY_COVER_FILL, settings.lyricsDynamicCoverFill)
            putBoolean(KEY_WORD_LYRICS, ly.wordByWordFill)
            putBoolean(KEY_STATUS_LYRICS, settings.statusBarLyrics)
            putBoolean(KEY_COVER_WASH, settings.dynamicCoverWash)
            putBoolean(KEY_COMPACT_DENSITY, settings.compactListDensity)
            putBoolean(KEY_WIFI_HIRES, settings.wifiOnlyHiRes)

            putString(KEY_LY_ALIGN, ly.alignment.name)
            putString(KEY_LY_ANCHOR, ly.scrollAnchor.name)
            putString(KEY_LY_MOTION, ly.motionStyle.name)
            putString(KEY_LY_BLUR_LEVEL, ly.blurLevel.name)
            putString(KEY_LY_SCALE, ly.textScale.name)
            putBoolean(KEY_LY_GLOW, ly.activeWordGlow)
            putBoolean(KEY_LY_BOUNCE, ly.syllableLiftBounce)
            putBoolean(KEY_LY_ROMAJI, ly.showPhoneticRomaji)
            putBoolean(KEY_LY_TINT, ly.adaptiveCoverTint)
            apply()
        }
    }

    private fun parseIntList(raw: String?, size: Int): List<Int> {
        if (raw.isNullOrBlank()) return List(size) { 0 }
        val parsed = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
        return List(size) { idx -> parsed.getOrElse(idx) { 0 } }
    }

    private fun parseFloatList(raw: String?, size: Int, minVal: Float, maxVal: Float): List<Float> {
        if (raw.isNullOrBlank()) return List(size) { 0f }
        val parsed = raw.split(",").mapNotNull { it.trim().toFloatOrNull()?.coerceIn(minVal, maxVal) }
        return List(size) { idx -> parsed.getOrElse(idx) { 0f } }
    }

    private inline fun <reified T : Enum<T>> enumByName(name: String?, fallback: T): T {
        if (name == null) return fallback
        return enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }

    private companion object {
        const val PREFS_NAME = "oriole_prefs"
        const val KEY_NETEASE_MODE = "netease_mode"
        const val KEY_NETEASE_URL = "netease_url"
        const val KEY_NETEASE_COOKIE = "netease_cookie"
        const val KEY_NETEASE_UID = "netease_uid"
        const val KEY_NETEASE_NICKNAME = "netease_nickname"
        const val KEY_NETEASE_AVATAR = "netease_avatar"
        const val KEY_NETEASE_VIP = "netease_vip"
        const val KEY_BILI_COOKIE = "bili_cookie"
        const val KEY_BILI_MID = "bili_mid"
        const val KEY_BILI_UNAME = "bili_uname"
        const val KEY_BILI_AVATAR = "bili_avatar"
        const val KEY_BILI_VIP = "bili_vip"
        const val KEY_QQ_MODE = "qq_mode"
        const val KEY_QQ_URL = "qq_url"
        const val KEY_QQ_COOKIE = "qq_cookie"
        const val KEY_QQ_DEVICE_JSON = "qq_device_json"
        const val KEY_QQ_UID = "qq_uid"
        const val KEY_QQ_NICKNAME = "qq_nickname"
        const val KEY_QQ_AVATAR = "qq_avatar"
        const val KEY_QQ_VIP = "qq_vip"
        const val KEY_QQ_VIP_LEVEL = "qq_vip_level"
        const val KEY_LIKED_IDS = "liked_song_ids"
        const val KEY_LIKED_PLAYLIST_IDS = "liked_playlist_ids"
        const val KEY_SOURCE_ORDER = "source_order"

        const val KEY_STATS_TOTAL_SEC = "stats_total_sec"
        const val KEY_STATS_DAILY_SEC = "stats_daily_sec"
        const val KEY_STATS_DAILY_PLAYS = "stats_daily_plays"
        const val KEY_STATS_LOSSLESS_PLAYS = "stats_lossless_plays"
        const val KEY_STATS_TOTAL_PLAYS = "stats_total_plays"

        const val KEY_HAS_SETTINGS = "has_settings"
        const val KEY_QUALITY = "pref_quality"
        const val KEY_THEME = "pref_theme"
        const val KEY_ANIM_SPEED = "pref_anim_speed"
        const val KEY_CUSTOM_ANIM_SPEED = "pref_custom_anim_speed"
        const val KEY_LANGUAGE = "pref_language"
        const val KEY_FONT_NAME = "pref_font_name"
        const val KEY_FONT_PATH = "pref_font_path"
        const val KEY_INLINE_TRANS = "pref_inline_trans"
        const val KEY_CACHE_MB = "pref_cache_mb"
        const val KEY_MAX_CACHE_MB = "pref_max_cache_mb"
        const val KEY_AUTO_CLEAR_CACHE = "pref_auto_clear_cache"
        const val KEY_PREF_HQ = "pref_hq"
        const val KEY_PREF_LOCAL = "pref_local"
        const val KEY_AUTO_FALLBACK = "pref_auto_fallback"
        const val KEY_MERGE_DUPES = "pref_merge_dupes"
        const val KEY_AUTOPLAY = "pref_autoplay"
        const val KEY_HIRES_DIRECT = "pref_hires_direct"
        const val KEY_GAPLESS = "pref_gapless"
        const val KEY_REPLAY_GAIN = "pref_replay_gain"
        const val KEY_RG_TARGET_LUFS = "pref_rg_target_lufs"
        const val KEY_RG_TOLERANCE_LUFS = "pref_rg_tolerance_lufs"
        const val KEY_EQ_ENABLED = "pref_eq_enabled"
        const val KEY_EQ_BANDS = "pref_eq_bands"
        const val KEY_EQ_PRESET = "pref_eq_preset"
        const val KEY_LY_COVER_FILL = "pref_ly_cover_fill"
        const val KEY_WORD_LYRICS = "pref_word_lyrics"
        const val KEY_STATUS_LYRICS = "pref_status_lyrics"
        const val KEY_COVER_WASH = "pref_cover_wash"
        const val KEY_COMPACT_DENSITY = "pref_compact_density"
        const val KEY_WIFI_HIRES = "pref_wifi_hires"

        const val KEY_LY_ALIGN = "ly_align"
        const val KEY_LY_ANCHOR = "ly_anchor"
        const val KEY_LY_MOTION = "ly_motion"
        const val KEY_LY_BLUR_LEVEL = "ly_blur_level"
        const val KEY_LY_SCALE = "ly_scale"
        const val KEY_LY_GLOW = "ly_glow"
        const val KEY_LY_BOUNCE = "ly_bounce"
        const val KEY_LY_ROMAJI = "ly_romaji"
        const val KEY_LY_TINT = "ly_tint"
    }
}
