package com.oriole.app.data

import androidx.compose.runtime.Immutable

/**
 * Application version metadata shared across Settings and unit tests.
 */
object AppVersion {
    const val NAME: String = "0.5.1-alpha"
}

/**
 * Music sources aggregated inside Oriole.
 */
enum class SourceType(
    val displayName: String,
    val dotColorHex: Long
) {
    NETEASE("NetEase", 0xFFC8574D),
    BILIBILI("Bilibili", 0xFFFB7299),
    QQMUSIC("QQ Music", 0xFF31C27C),
    LOCAL("Local", 0xFF6A6E76),
    NAVIDROME("Navidrome", 0xFF4A78A8),
    JELLYFIN("Jellyfin", 0xFF8466A8),
    EMBY("Emby", 0xFF4E9A6A),
    WEBDAV("WebDAV", 0xFFB08A3E)
}

/**
 * Audio stream / file quality badges and spec descriptions.
 */
enum class AudioQuality(
    val label: String,
    val specText: String,
    val isHighlighted: Boolean
) {
    HI_RES("Hi-Res", "24-bit · 96 kHz · FLAC", true),
    FLAC("FLAC", "16-bit · 44.1 kHz · FLAC", false),
    SQ("SQ", "Lossless · 44.1 kHz", false),
    HQ("HQ", "320 kbps · MP3", false)
}

/**
 * Individual artist attribution attached to a [Song] for multi-artist disambiguation.
 */
@Immutable
data class ArtistRef(
    val id: String = "",
    val name: String,
    val avatarUrl: String? = null
) {
    fun avatarLookupKey(): String = id.takeIf { it.isNotBlank() } ?: name.trim().lowercase()
}

private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:/|,|、|&|feat\.|ft\.)\s*""", RegexOption.IGNORE_CASE)

/**
 * Core track model shared across Home, Search, Library, Playlist, and Player screens.
 */
@Immutable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val source: SourceType,
    val quality: AudioQuality,
    val coverIndex: Int,
    val remoteId: String? = null,
    val coverUrl: String? = null,
    val streamUrl: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val bitrateKbps: Int? = null,
    val formatLabel: String? = null,
    val artists: List<ArtistRef> = emptyList()
) {
    val qualitySpecDisplay: String
        get() = if (bitrateKbps != null && bitrateKbps > 0) {
            "$bitrateKbps kbps · ${formatLabel ?: quality.label}"
        } else {
            quality.specText
        }
}

/**
 * Resolves the list of distinct [ArtistRef] entries for [Song], falling back cleanly to
 * splitting composite artist strings when explicit artist metadata is absent.
 */
fun Song.resolvedArtists(): List<ArtistRef> {
    if (artists.isNotEmpty()) return artists
    val parts = artist.split(ARTIST_SPLIT_REGEX)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
    if (parts.isEmpty()) {
        return listOf(ArtistRef(id = artistId.orEmpty(), name = artist.ifBlank { "Unknown Artist" }))
    }
    return if (parts.size == 1) {
        listOf(ArtistRef(id = artistId.orEmpty(), name = parts[0]))
    } else {
        parts.map { ArtistRef(id = "", name = it) }
    }
}

/**
 * Saved or discovered album.
 */
@Immutable
data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val coverIndex: Int,
    val source: SourceType,
    val coverUrl: String? = null,
    val publishTimeMs: Long = 0L,
    val trackCount: Int = 0,
    val albumType: String = ""
)

enum class ArtistAlbumSort {
    NEWEST,
    OLDEST,
    TRACK_COUNT,
    TITLE
}

enum class ArtistSongSort {
    POPULAR,
    BY_ALBUM,
    TITLE
}

fun sortArtistAlbums(albums: List<Album>, sort: ArtistAlbumSort): List<Album> = when (sort) {
    ArtistAlbumSort.NEWEST ->
        albums.sortedWith(compareByDescending<Album> { it.publishTimeMs }.thenBy { it.title.lowercase() })
    ArtistAlbumSort.OLDEST ->
        albums.sortedWith(
            compareBy<Album> { if (it.publishTimeMs > 0L) it.publishTimeMs else Long.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
    ArtistAlbumSort.TRACK_COUNT ->
        albums.sortedWith(compareByDescending<Album> { it.trackCount }.thenByDescending { it.publishTimeMs })
    ArtistAlbumSort.TITLE ->
        albums.sortedBy { it.title.lowercase() }
}

fun sortArtistSongs(songs: List<Song>, sort: ArtistSongSort): List<Song> = when (sort) {
    ArtistSongSort.POPULAR -> songs
    ArtistSongSort.BY_ALBUM ->
        songs.sortedWith(compareBy<Song> { it.album.lowercase() }.thenBy { it.title.lowercase() })
    ArtistSongSort.TITLE ->
        songs.sortedBy { it.title.lowercase() }
}

/**
 * Artist search result returned by aggregated search providers.
 */
@Immutable
data class SearchArtist(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
    val albumCount: Int = 0,
    val musicCount: Int = 0,
    val source: SourceType = SourceType.NETEASE
)

/**
 * Multi-category search bundle across songs, artists, albums, and playlists.
 */
@Immutable
data class SearchAggregateResult(
    val songs: List<Song> = emptyList(),
    val artists: List<SearchArtist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<RecommendedPlaylist> = emptyList()
)

/**
 * Fetched artist detail bundle carrying tracks and the artist's real avatar URL.
 */
@Immutable
data class ArtistDetailResult(
    val songs: List<Song> = emptyList(),
    val avatarUrl: String? = null,
    val albums: List<Album> = emptyList()
)

/**
 * Fetched album detail bundle carrying tracks and the album's real cover URL.
 */
@Immutable
data class AlbumDetailResult(
    val songs: List<Song> = emptyList(),
    val coverUrl: String? = null
)

/**
 * In-app user playlist ("My Lists" in Library Level 1).
 */
@Immutable
data class Playlist(
    val id: String,
    val title: String,
    val songCount: Int,
    val coverIndex: Int,
    val subtitle: String = "in this app",
    val description: String = "",
    val coverUrl: String? = null
)

/**
 * Single playlist item belonging to a connected external source.
 */
@Immutable
data class SourcePlaylistItem(
    val id: String,
    val title: String,
    val songCount: Int,
    val coverIndex: Int,
    val detail: String,
    val songIds: List<String> = emptyList(),
    val coverUrl: String? = null
)

/**
 * Group of playlists synced from a single connected source (Library Level 2).
 */
@Immutable
data class SourcePlaylistGroup(
    val source: SourceType,
    val meta: String,
    val items: List<SourcePlaylistItem>
)

/**
 * Top cloud recommendation card on Home (Daily 30, Quick Listen, Liked Mix, Private FM).
 */
@Immutable
data class CloudTopCard(
    val id: String,
    val title: String,
    val label: String,
    val subtitle: String,
    val source: SourceType,
    val coverIndex: Int,
    val songIndex: Int,
    val coverUrl: String? = null
)

/**
 * Entry in the "Picked for you" horizontal 3-row pager on Home.
 */
@Immutable
data class LikedRecommendation(
    val songIndex: Int,
    val tag: String,
    val isAccentTag: Boolean
)

/**
 * Entry in the "Lyorn's Radar" / Top charts horizontal shelf on Home.
 */
@Immutable
data class RadarPlaylist(
    val id: String,
    val label: String,
    val playCountLabel: String,
    val caption: String,
    val source: SourceType,
    val coverIndex: Int,
    val coverUrl: String? = null
)

/**
 * Entry in the "Recommended playlists" horizontal shelf on Home and Search.
 */
@Immutable
data class RecommendedPlaylist(
    val id: String,
    val tag: String,
    val caption: String,
    val source: SourceType,
    val coverIndex: Int,
    val coverUrl: String? = null
)

/**
 * Single timed syllable/word inside a YRC word-by-word lyric line.
 */
@Immutable
data class LyricWord(
    val text: String,
    val startSec: Float,
    val durationSec: Float
)

/**
 * Single synced lyric line with optional translation, romaji/phonetic text, and word-level timing.
 */
@Immutable
data class LyricLine(
    val index: Int,
    val original: String,
    val translation: String,
    val startSec: Float,
    val durationSec: Float,
    val romaji: String? = null,
    val words: List<LyricWord> = emptyList()
)

/**
 * Single column in the Me screen listening-activity bar chart.
 */
@Immutable
data class ListeningBar(
    val label: String,
    val heightPercent: Int,
    val durationLabel: String,
    val plays: Int
)

/**
 * Aggregated listening stats for a 7D or 30D window.
 */
@Immutable
data class ListeningStats(
    val range: StatsRange,
    val totalDuration: String,
    val deltaLabel: String,
    val peakTime: String,
    val losslessRatio: String,
    val bars: List<ListeningBar>
)

/** Listening activity time-range selector. */
enum class StatsRange(val label: String) {
    SEVEN_DAYS("7D"),
    THIRTY_DAYS("30D")
}

/** Library Level-1 sub-views ("Favourites · This app"). */
enum class LibrarySubView(val title: String) {
    LIKED_SONGS("Liked Songs"),
    SAVED_ALBUMS("Saved Albums"),
    FOLLOWED_ARTISTS("Followed Artists"),
    MY_LISTS("My Lists")
}

/** Queue bottom-sheet segmented tabs. */
enum class QueueTab(val label: String) {
    QUEUE("Queue"),
    HISTORY("History")
}

/** Preferred streaming audio ceiling in Settings. */
enum class QualityPreference(val label: String) {
    AUTO("Auto"),
    FLAC("FLAC"),
    HI_RES("Hi-Res")
}

/** App theme selector in Settings. */
enum class ThemePreference(val label: String) {
    LIGHT("Light"),
    AUTO("Auto"),
    DARK("Dark")
}

/** UI localization options. */
enum class AppLanguage(val label: String, val tag: String) {
    ENGLISH("English", "en"),
    CHINESE("简体中文", "zh")
}

/**
 * Global animation speed and spring-physics preset configurable in Settings.
 */
enum class AnimationSpeedPreset(
    val label: String,
    val speedMultiplier: Float
) {
    FAST("Fast", speedMultiplier = 1.65f),
    NORMAL("Normal", speedMultiplier = 1.0f),
    SMOOTH("Smooth", speedMultiplier = 0.6f),
    CUSTOM("Custom", speedMultiplier = 1.0f)
}

/** BetterLyrics-inspired text alignment options. */
enum class LyricAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center")
}

/** BetterLyrics-inspired focus anchor in the lyrics viewport. */
enum class LyricScrollAnchor(val label: String) {
    UPPER_THIRD("Upper"),
    CENTER("Center")
}

/** BetterLyrics-inspired spring motion feel for lyric scroll & syllable lift. */
enum class LyricMotionStyle(val label: String) {
    CRISP("Crisp"),
    BALANCED("Balanced"),
    FLUID("Fluid")
}

/** 120 Hz-safe discrete depth blur levels for inactive lyric lines. */
enum class LyricBlurLevel(val label: String, val stepDp: Float) {
    OFF("Off", 0f),
    SOFT("Soft", 0.7f),
    MEDIUM("Medium", 1.2f),
    DEEP("Deep", 1.9f)
}

/** Lyric typography size multiplier. */
enum class LyricTextScale(val label: String, val scale: Float) {
    COMPACT("Compact", 0.88f),
    DEFAULT("Default", 1.0f),
    LARGE("Large", 1.18f)
}

/**
 * BetterLyrics-inspired visual and motion settings for LyricsScreen.
 */
@Immutable
data class LyricsMotionSettings(
    val alignment: LyricAlignment = LyricAlignment.LEFT,
    val scrollAnchor: LyricScrollAnchor = LyricScrollAnchor.UPPER_THIRD,
    val motionStyle: LyricMotionStyle = LyricMotionStyle.BALANCED,
    val blurLevel: LyricBlurLevel = LyricBlurLevel.MEDIUM,
    val textScale: LyricTextScale = LyricTextScale.DEFAULT,
    val wordByWordFill: Boolean = true,
    val activeWordGlow: Boolean = true,
    val syllableLiftBounce: Boolean = true,
    val inlineTranslation: Boolean = true,
    val showPhoneticRomaji: Boolean = false,
    val adaptiveCoverTint: Boolean = true
)

/** Direction used when transitioning between Now Playing and Lyrics. */
enum class LyricsEnterStyle {
    HORIZONTAL,
    VERTICAL
}

/** Top-level and detail navigation destinations inside Oriole. */
enum class AppDestination {
    HOME,
    SEARCH,
    LIBRARY,
    ME,
    PLAYLIST,
    NOW_PLAYING,
    LYRICS,
    SETTINGS
}

/** Merged duplicate source option shown in Search Top Result. */
@Immutable
data class SearchDuplicateOption(
    val source: SourceType,
    val quality: AudioQuality,
    val detail: String,
    val isBest: Boolean
)

/** Connected source summary shown on Me and Home Cloud sources cards. */
@Immutable
data class ConnectedSource(
    val source: SourceType,
    val name: String,
    val tag: String,
    val detail: String,
    val trackCount: Int,
    val isSynced: Boolean,
    val statusText: String,
    val syncProgress: Float = 1f
)

/** Followed artist summary shown inside Library -> Artists. */
@Immutable
data class ArtistSummary(
    val name: String,
    val coverIndex: Int,
    val songCount: Int,
    val sources: List<SourceType>
)

/** Authenticated NetEase Cloud Music account profile. */
@Immutable
data class NetEaseAccount(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String? = null,
    val vipType: Int = 0
)

/** NetEase QR code login polling state codes. */
enum class QrLoginStatus(val code: Int) {
    EXPIRED(800),
    WAITING(801),
    CONFIRMING(802),
    AUTHORIZED(803),
    UNKNOWN(-1);

    companion object {
        fun fromCode(code: Int): QrLoginStatus =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** Live QR login snapshot displayed inside the NetEase connection sheet. */
@Immutable
data class NetEaseQrState(
    val key: String = "",
    val qrUrl: String = "",
    val qrImageBase64: String = "",
    val status: QrLoginStatus = QrLoginStatus.WAITING,
    val statusText: String = "Scan with NetEase Cloud Music"
)

/** Classified reason why a source failed to resolve a full playable audio stream. */
enum class StreamFailureReason {
    NONE,
    NO_COPYRIGHT,
    REQUIRES_VIP,
    REGION_RESTRICTED,
    UNKNOWN
}

/** Reason for a playback fallback or availability banner on Now Playing. */
enum class PlaybackAlertKind {
    SWITCHED_TO_ALTERNATIVE,
    PREVIEW_ONLY_NO_ALTERNATIVE,
    UNAVAILABLE_NO_ALTERNATIVE
}

/** Actionable alert surfaced on the playback page when a track is copyright-blocked or falls back. */
@Immutable
data class PlaybackAlert(
    val songId: String,
    val kind: PlaybackAlertKind,
    val originalSource: SourceType,
    val fallbackSource: SourceType? = null,
    val failureReason: StreamFailureReason = StreamFailureReason.NONE
)

/** NetEase Cloud Music server connection mode. */
enum class NetEaseConnectionMode(val label: String) {
    DIRECT("Direct"),
    CUSTOM_SERVER("Server")
}

/** Reactive NetEase server connection & auth session state. */
@Immutable
data class NetEaseSessionState(
    val connectionMode: NetEaseConnectionMode = NetEaseConnectionMode.DIRECT,
    val serverUrl: String = "http://192.168.1.100:3000",
    val isConnected: Boolean = false,
    val isLoading: Boolean = false,
    val account: NetEaseAccount? = null,
    val qrState: NetEaseQrState? = null,
    val statusMessage: String? = null,
    val lastError: String? = null
)

/** Authenticated Bilibili user profile. */
@Immutable
data class BiliAccount(
    val mid: Long,
    val uname: String,
    val faceUrl: String? = null,
    val vipType: Int = 0
)

/** Live QR login snapshot displayed inside the Bilibili connection sheet. */
@Immutable
data class BiliQrState(
    val key: String = "",
    val qrUrl: String = "",
    val status: QrLoginStatus = QrLoginStatus.WAITING,
    val statusText: String = "Scan with Bilibili"
)

/** Reactive Bilibili connection & auth session state. */
@Immutable
data class BiliSessionState(
    val isConnected: Boolean = false,
    val isLoading: Boolean = false,
    val account: BiliAccount? = null,
    val qrState: BiliQrState? = null,
    val statusMessage: String? = null,
    val lastError: String? = null
)

/** QQ Music connection mode (direct upstream or self-hosted yakult-green-tea/qq-music-api server). */
enum class QqMusicConnectionMode(val label: String) {
    DIRECT("Direct"),
    CUSTOM_SERVER("Server")
}

/** QQ Music QR login channel selector. */
enum class QqMusicQrChannel(val apiValue: String, val label: String) {
    QQ("qq", "QQ"),
    WECHAT("wechat", "WeChat"),
    QQMUSIC("qqmusic", "QQ Music")
}

/** Authenticated QQ Music account profile. */
@Immutable
data class QqMusicAccount(
    val userId: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val isVip: Boolean = false,
    val vipLevel: String = "",
    val encryptUin: String = "",
    val loginType: Int = 2
) {
    val numericUserId: Long
        get() = userId.toLongOrNull() ?: userId.hashCode().toLong().and(0x7fffffffL).coerceAtLeast(1L)
}

/** Live QR login snapshot displayed inside the QQ Music connection sheet. */
@Immutable
data class QqMusicQrState(
    val key: String = "",
    val channel: QqMusicQrChannel = QqMusicQrChannel.QQ,
    val qrUrl: String = "",
    val qrImageBase64: String = "",
    val status: QrLoginStatus = QrLoginStatus.WAITING,
    val statusText: String = "Scan with QQ"
)

/** Reactive QQ Music connection & auth session state. */
@Immutable
data class QqMusicSessionState(
    val connectionMode: QqMusicConnectionMode = QqMusicConnectionMode.DIRECT,
    val serverUrl: String = "http://192.168.1.100:3200",
    val qrChannel: QqMusicQrChannel = QqMusicQrChannel.QQ,
    val isConnected: Boolean = false,
    val isLoading: Boolean = false,
    val account: QqMusicAccount? = null,
    val qrState: QqMusicQrState? = null,
    val statusMessage: String? = null,
    val lastError: String? = null
)

/**
 * Persistent-style user settings state mirrored from prototype/index.html + BetterLyrics controls.
 */
@Immutable
data class AppSettings(
    val preferredQuality: QualityPreference = QualityPreference.HI_RES,
    val themePreference: ThemePreference = ThemePreference.LIGHT,
    val animationSpeedPreset: AnimationSpeedPreset = AnimationSpeedPreset.NORMAL,
    val customAnimationSpeed: Float = 1.0f,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val selectedFontName: String = "",
    val selectedFontPath: String = "",
    val inlineTranslation: Boolean = true,
    val cacheMB: Int = 0,
    val maxCacheMB: Int = 1024,
    val autoClearCacheOnExit: Boolean = false,
    val preferHighQuality: Boolean = true,
    val preferLocalFiles: Boolean = true,
    val autoFallback: Boolean = true,
    val mergeDuplicates: Boolean = true,
    val autoplaySimilar: Boolean = true,
    val hiResDirectOutput: Boolean = true,
    val gaplessPlayback: Boolean = true,
    val replayGain: Boolean = false,
    val replayGainTargetLufs: Float = -18f,
    val replayGainToleranceLufs: Float = 2f,
    val eqEnabled: Boolean = false,
    val eqBandsDb: List<Float> = List(10) { 0f },
    val eqPresetName: String = "Flat",
    val lyricsDynamicCoverFill: Boolean = true,
    val wordByWordLyrics: Boolean = true,
    val lyricDepthBlur: Boolean = true,
    val statusBarLyrics: Boolean = false,
    val dynamicCoverWash: Boolean = true,
    val compactListDensity: Boolean = true,
    val wifiOnlyHiRes: Boolean = true,
    val lyricsMotion: LyricsMotionSettings = LyricsMotionSettings()
)
