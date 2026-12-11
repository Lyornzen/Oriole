package com.oriole.app.data

import androidx.compose.runtime.Immutable
import com.oriole.app.backend.audio.AudioEngine
import com.oriole.app.backend.audio.NoOpAudioEngine
import com.oriole.app.backend.bilibili.BiliApiClient
import com.oriole.app.backend.core.AggregatedMusicRepository
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.netease.NetEaseApiClient
import com.oriole.app.backend.qqmusic.QqMusicApiClient
import com.oriole.app.backend.storage.AppLogger
import com.oriole.app.backend.storage.DiskCacheHolder
import com.oriole.app.backend.storage.DiskCacheManager
import com.oriole.app.backend.storage.ListeningStatsSnapshot
import com.oriole.app.backend.storage.NoOpDiskCacheManager
import com.oriole.app.backend.storage.NoOpPreferencesStore
import com.oriole.app.backend.storage.PreferencesStore
import com.oriole.app.backend.storage.StoredSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor

val DefaultManagedSourceOrder: List<SourceType> =
    listOf(SourceType.NETEASE, SourceType.BILIBILI, SourceType.QQMUSIC)

/**
 * Snapshot entry in [PlayerUiState.navBackStack] enabling full step-by-step back navigation
 * across tabs, Library sub-views, Playlist/Artist/Album pages, NowPlaying, and Lyrics.
 */
@Immutable
data class NavEntry(
    val destination: AppDestination,
    val librarySubView: LibrarySubView? = null,
    val selectedPlaylistId: String? = null,
    val selectedPlaylistTitle: String = "",
    val selectedPlaylistCoverUrl: String? = null,
    val selectedPlaylistOverline: String = "",
    val activePlaylistSongs: List<Song> = emptyList()
)

/**
 * Immutable UI state snapshot driving structural UI across Oriole.
 * Starts cleanly with zero placeholder songs/accounts and upgrades seamlessly from live
 * NetEase PC EAPI / custom server responses.
 */
@Immutable
data class PlayerUiState(
    val songs: List<Song> = emptyList(),
    val currentSongIndex: Int = -1,
    val isPlaying: Boolean = false,
    val likedSongIds: List<String> = emptyList(),
    val likedPlaylistIds: List<String> = emptyList(),
    val homeSourceFilter: SourceType? = null,
    val searchSourceFilter: SourceType? = null,
    val librarySourceFilter: SourceType? = null,
    val searchQuery: String = "",
    val searchResults: List<Song> = emptyList(),
    val searchArtists: List<SearchArtist> = emptyList(),
    val searchAlbums: List<Album> = emptyList(),
    val searchPlaylists: List<RecommendedPlaylist> = emptyList(),
    val isSearching: Boolean = false,
    val selectedDuplicateSource: SourceType = SourceType.NETEASE,
    val cloudPage: Int = 0,
    val isCloudRefreshing: Boolean = false,
    val isLoadingHome: Boolean = false,
    val homeError: String? = null,
    val homeScrollToTopTrigger: Int = 0,
    val searchScrollToTopTrigger: Int = 0,
    val libraryScrollToTopTrigger: Int = 0,
    val meScrollToTopTrigger: Int = 0,
    val homeCloudTopCards: List<CloudTopCard> = emptyList(),
    val homeRecommendedSongs: List<Song> = emptyList(),
    val homeDailySongs: List<Song> = emptyList(),
    val homeFmSongs: List<Song> = emptyList(),
    val homeRadarPlaylists: List<RadarPlaylist> = emptyList(),
    val homeRecommendedPlaylists: List<RecommendedPlaylist> = emptyList(),
    val sourcePlaylistGroups: List<SourcePlaylistGroup> = emptyList(),
    val sourceOrder: List<SourceType> = DefaultManagedSourceOrder,
    val librarySubView: LibrarySubView? = null,
    val queueTab: QueueTab = QueueTab.QUEUE,
    val isQueueSheetVisible: Boolean = false,
    val statsRange: StatsRange = StatsRange.SEVEN_DAYS,
    val selectedStatBarIndex: Int = 6,
    val totalListeningSeconds: Int = 0,
    val dailyListeningSeconds: List<Int> = List(7) { 0 },
    val dailyPlayCounts: List<Int> = List(7) { 0 },
    val losslessPlaysCount: Int = 0,
    val totalPlaysCount: Int = 0,
    val currentDestination: AppDestination = AppDestination.HOME,
    val previousDestination: AppDestination = AppDestination.HOME,
    val navBackStack: List<NavEntry> = emptyList(),
    val lyricsEnterStyle: LyricsEnterStyle = LyricsEnterStyle.HORIZONTAL,
    val lyricsOffsetMs: Int = 0,
    val alternativeSources: List<Song> = emptyList(),
    val isLoadingAlternatives: Boolean = false,
    val playbackAlert: PlaybackAlert? = null,
    val transientStatusMessage: String? = null,
    val selectedPlaylistId: String? = null,
    val selectedPlaylistTitle: String = "",
    val selectedPlaylistCoverUrl: String? = null,
    val selectedPlaylistOverline: String = "",
    val selectedPlaylistSource: SourceType? = null,
    val activePlaylistSongs: List<Song> = emptyList(),
    val activePlaylistTotalCount: Int? = null,
    val hasMorePlaylistTracks: Boolean = false,
    val isLoadingMorePlaylist: Boolean = false,
    val activeArtistAlbums: List<Album> = emptyList(),
    val isLoadingPlaylist: Boolean = false,
    val isDownloadingPlaylist: Boolean = false,
    val downloadedPlaylistIds: Set<String> = emptySet(),
    val cacheBytes: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = true,
    val currentLyrics: ParsedLyrics = ParsedLyrics(emptyList(), isWordByWord = false),
    val isStreamBuffering: Boolean = false,
    val netEaseSession: NetEaseSessionState = NetEaseSessionState(),
    val biliSession: BiliSessionState = BiliSessionState(),
    val qqSession: QqMusicSessionState = QqMusicSessionState(),
    val settings: AppSettings = AppSettings()
) {
    val currentSong: Song?
        get() = if (currentSongIndex in songs.indices) songs[currentSongIndex] else null

    val isCurrentLiked: Boolean
        get() = currentSong?.id?.let { it in likedSongIds } == true

    val isCurrentPlaylistLiked: Boolean
        get() = selectedPlaylistId?.let { it in likedPlaylistIds } == true

    val isCurrentPlaylistDownloaded: Boolean
        get() {
            val key = selectedPlaylistId ?: selectedPlaylistTitle
            return key.isNotBlank() && key in downloadedPlaylistIds
        }

    /** Ordered list of app-level Liked Songs matching user drag-sort order. */
    val likedSongs: List<Song>
        get() {
            val allKnown = (
                songs + homeRecommendedSongs + homeDailySongs + homeFmSongs +
                    searchResults + activePlaylistSongs
                ).associateBy { it.id }
            return likedSongIds.mapNotNull { allKnown[it] }
        }

    val filteredHomeRecommendedSongs: List<Song>
        get() {
            val list = homeRecommendedSongs
            val offset = if (list.isEmpty()) 0 else (cloudPage * 3) % list.size
            val rotated = if (offset == 0) list else list.drop(offset) + list.take(offset)
            val filter = homeSourceFilter ?: return rotated
            return rotated.filter { it.source == filter }
        }

    val currentListeningStats: ListeningStats
        get() {
            val losslessPct = if (totalPlaysCount == 0) {
                "0%"
            } else {
                "${(losslessPlaysCount * 100 / totalPlaysCount)}%"
            }
            val peakLabel = if (totalPlaysCount == 0) "—" else "Active session"
            val delta = if (totalPlaysCount == 0) {
                "No plays recorded yet"
            } else {
                "$totalPlaysCount plays recorded"
            }

            return if (statsRange == StatsRange.SEVEN_DAYS) {
                val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                val maxSec = (dailyListeningSeconds.maxOrNull() ?: 0).coerceAtLeast(60)
                val bars = days.mapIndexed { idx, label ->
                    val sec = dailyListeningSeconds.getOrElse(idx) { 0 }
                    val plays = dailyPlayCounts.getOrElse(idx) { 0 }
                    val heightPct = if (sec == 0) 6 else ((sec * 100f) / maxSec).toInt().coerceIn(8, 100)
                    ListeningBar(label, heightPct, formatListeningDuration(sec), plays)
                }
                ListeningStats(
                    range = StatsRange.SEVEN_DAYS,
                    totalDuration = formatListeningDuration(totalListeningSeconds),
                    deltaLabel = delta,
                    peakTime = peakLabel,
                    losslessRatio = losslessPct,
                    bars = bars
                )
            } else {
                val maxSec = totalListeningSeconds.coerceAtLeast(60)
                val w4Height = if (totalListeningSeconds == 0) 6 else 100
                val bars = listOf(
                    ListeningBar("W1", 6, "0m", 0),
                    ListeningBar("W2", 6, "0m", 0),
                    ListeningBar("W3", 6, "0m", 0),
                    ListeningBar(
                        "W4",
                        w4Height,
                        formatListeningDuration(maxSec.takeIf { totalListeningSeconds > 0 } ?: 0),
                        totalPlaysCount
                    )
                )
                ListeningStats(
                    range = StatsRange.THIRTY_DAYS,
                    totalDuration = formatListeningDuration(totalListeningSeconds),
                    deltaLabel = delta,
                    peakTime = peakLabel,
                    losslessRatio = losslessPct,
                    bars = bars
                )
            }
        }

    val selectedStatBar: ListeningBar
        get() {
            val bars = currentListeningStats.bars
            return bars[selectedStatBarIndex.coerceIn(0, bars.lastIndex)]
        }

    /** Up-next queue indices wrapping around the track list. */
    val upcomingSongIndices: List<Int>
        get() {
            if (songs.isEmpty() || currentSongIndex !in songs.indices) return emptyList()
            val count = minOf(7, (songs.size - 1).coerceAtLeast(0))
            return List(count) { offset -> (currentSongIndex + 1 + offset) % songs.size }
        }

    /** Recently played indices preceding [currentSongIndex]. */
    val historySongIndices: List<Int>
        get() {
            if (songs.isEmpty() || currentSongIndex !in songs.indices) return emptyList()
            val n = songs.size
            val count = minOf(5, (n - 1).coerceAtLeast(0))
            return List(count) { offset -> (currentSongIndex - 1 - offset + n * 2) % n }
        }
}

private fun formatListeningDuration(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val mins = safe / 60
    val hours = mins / 60
    val remMins = mins % 60
    return if (hours > 0) "${hours}h ${remMins}m" else "${mins}m"
}

/**
 * Pure Kotlin reactive state holder backed by [StateFlow].
 * Coordinates NetEase PC EAPI / custom server providers, strict QR verification,
 * real disk cache management, BetterLyrics settings, real listening stats, and decoupled
 * [playbackPositionSec] ticks.
 */
class PlayerStateHolder(
    initialState: PlayerUiState = PlayerUiState(),
    initialPositionSec: Float = 0f,
    private val repository: AggregatedMusicRepository = AggregatedMusicRepository(),
    private val netEaseClient: NetEaseApiClient? = null,
    private val biliClient: BiliApiClient? = null,
    private val qqClient: QqMusicApiClient? = null,
    private val audioEngine: AudioEngine = NoOpAudioEngine(),
    private val preferencesStore: PreferencesStore = NoOpPreferencesStore(),
    private val diskCacheManager: DiskCacheManager = NoOpDiskCacheManager(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val initialMax = initialState.currentSong?.durationSec?.toFloat() ?: 0f
    private val _playbackPositionSec = MutableStateFlow(
        initialPositionSec.coerceIn(0f, initialMax)
    )
    val playbackPositionSec: StateFlow<Float> = _playbackPositionSec.asStateFlow()

    @Volatile
    var coverPreloader: (suspend (String, Int) -> Unit)? = null

    @Volatile
    private var isStreamingRealAudio: Boolean = false
    @Volatile
    private var currentTrackGeneration: Long = 0L
    private val attemptedLevelsForCurrentSong = mutableSetOf<String>()
    @Volatile
    private var currentAttemptedLevel: String = ""
    @Volatile
    private var currentStreamUrl: String = ""
    @Volatile
    private var currentStreamHeaders: Map<String, String> = emptyMap()
    @Volatile
    private var eofRetryCountForCurrentSong: Int = 0
    @Volatile
    private var attemptedAlternativeFallbackForCurrentSong: Boolean = false
    @Volatile
    private var pendingResumePositionSec: Float = 0f
    @Volatile
    private var isPrivateFmMode: Boolean = false
    private var pendingListeningSec: Float = 0f
    private var silentTicks: Int = 0
    private var bufferingTicks: Int = 0
    private var qrPollingJob: Job? = null
    private var biliQrPollingJob: Job? = null
    private var qqQrPollingJob: Job? = null
    private var streamResolveJob: Job? = null
    private var lyricsFetchJob: Job? = null
    private var preloadJob: Job? = null
    private var fmExtendJob: Job? = null
    private var alternativeSourcesJob: Job? = null
    private var transientMessageJob: Job? = null
    private var searchJob: Job? = null
    private var playlistLoadJob: Job? = null
    private var playlistLoadMoreJob: Job? = null
    private var playlistNextOffset: Int = 0
    private var downloadJob: Job? = null

    init {
        DiskCacheHolder.instance = diskCacheManager
        DiskCacheHolder.onCacheUpdated = { bytes ->
            updateCacheBytes(bytes)
        }
        audioEngine.onPrepared = {
            silentTicks = 0
            bufferingTicks = 0
            val state = _uiState.value
            val song = state.currentSong
            val streamUrl = currentStreamUrl
            val streamHeaders = currentStreamHeaders
            val resumePos = pendingResumePositionSec
            pendingResumePositionSec = 0f
            if (resumePos > 1f) {
                val maxSec = song?.durationSec?.toFloat()?.takeIf { it > 0f } ?: resumePos
                val target = resumePos.coerceIn(0f, maxSec)
                _playbackPositionSec.value = target
                audioEngine.seekToSec(target)
            }
            _uiState.update { it.copy(isStreamBuffering = false) }
            syncAudioEffectsToEngine(state.settings)
            AppLogger.i("Playback", "Stream prepared: ${song?.title.orEmpty()} (level=$currentAttemptedLevel)")
            if (song != null && streamUrl.startsWith("http", ignoreCase = true)) {
                val maxBytes = state.settings.maxCacheMB * 1024L * 1024L
                if (maxBytes > 0L) {
                    val gen = currentTrackGeneration
                    scope.launch {
                        if (currentTrackGeneration == gen && _uiState.value.currentSong?.id == song.id) {
                            diskCacheManager.cacheAudioStream(song.id, streamUrl, maxBytes, streamHeaders)
                            refreshDiskCacheUsage()
                        }
                    }
                }
            }
            preloadAdjacentTracks()
        }
        audioEngine.onCompletion = { nextTrack() }
        audioEngine.onError = { msg ->
            handleStreamErrorOrFallback(msg)
        }
        audioEngine.onPrematureEof = { resumePosSec ->
            handlePrematureEof(resumePosSec)
        }
        audioEngine.onPauseRequestedBySystem = { reason ->
            pauseFromSystem(reason)
        }
        restorePersistedState()
    }

    private fun handlePrematureEof(resumePosSec: Float) {
        val activeSong = _uiState.value.currentSong ?: return
        silentTicks = 0
        bufferingTicks = 0
        val failedLevel = currentAttemptedLevel
        AppLogger.w(
            "Playback",
            "Premature mid-stream EOF for ${activeSong.title} at ${resumePosSec}s (retry=$eofRetryCountForCurrentSong, level=$failedLevel)"
        )
        repository.invalidateStreamCache(activeSong)

        if (failedLevel == "cached") {
            diskCacheManager.deleteCachedAudio(activeSong.id)
            eofRetryCountForCurrentSong++
            loadTrackPlaybackAndLyrics(
                song = activeSong,
                isFallbackRetry = false,
                resumePositionSec = resumePosSec,
                preserveEofRetryCount = true
            )
            return
        }

        if (eofRetryCountForCurrentSong < 2 && (activeSong.remoteId != null || activeSong.streamUrl != null)) {
            if (eofRetryCountForCurrentSong >= 1 && failedLevel.isNotBlank()) {
                attemptedLevelsForCurrentSong.add(failedLevel)
            }
            eofRetryCountForCurrentSong++
            loadTrackPlaybackAndLyrics(
                song = activeSong,
                isFallbackRetry = true,
                resumePositionSec = resumePosSec,
                preserveEofRetryCount = true
            )
            return
        }

        pendingResumePositionSec = resumePosSec
        handleStreamErrorOrFallback("Premature mid-stream EOF after retries")
    }

    private fun handleStreamErrorOrFallback(msg: String) {
        val activeSong = _uiState.value.currentSong
        val failedLevel = currentAttemptedLevel
        silentTicks = 0
        bufferingTicks = 0
        AppLogger.e("Playback", "Audio error for ${activeSong?.title ?: "unknown"} (level=$failedLevel): $msg")
        activeSong?.let { repository.invalidateStreamCache(it) }

        if (failedLevel == "cached" && activeSong != null) {
            diskCacheManager.deleteCachedAudio(activeSong.id)
            loadTrackPlaybackAndLyrics(activeSong, isFallbackRetry = false)
            return
        }

        if (activeSong != null && activeSong.remoteId != null && failedLevel.isNotBlank()) {
            attemptedLevelsForCurrentSong.add(failedLevel)
            val availableTiers = tiersForQuality(_uiState.value.settings.preferredQuality, activeSong.source)
            if (availableTiers.any { it !in attemptedLevelsForCurrentSong }) {
                AppLogger.i(
                    "Playback",
                    "Retrying fallback quality for ${activeSong.title} (excluded=$attemptedLevelsForCurrentSong)"
                )
                loadTrackPlaybackAndLyrics(activeSong, isFallbackRetry = true)
                return
            }
        }

        if (activeSong != null && !attemptedAlternativeFallbackForCurrentSong) {
            val gen = currentTrackGeneration
            val qualityPref = _uiState.value.settings.preferredQuality
            streamResolveJob?.cancel()
            streamResolveJob = scope.launch {
                val switched = tryAlternativeSourceFallback(
                    song = activeSong,
                    myGeneration = gen,
                    qualityPref = qualityPref,
                    previewFallbackStream = null
                )
                if (!switched && _uiState.value.currentSong?.id == activeSong.id && currentTrackGeneration == gen) {
                    isStreamingRealAudio = false
                    currentStreamHeaders = emptyMap()
                    audioEngine.stop()
                    _uiState.update { state ->
                        if (state.currentSong?.id != activeSong.id) return@update state
                        state.copy(
                            isPlaying = false,
                            isStreamBuffering = false,
                            netEaseSession = state.netEaseSession.copy(lastError = msg)
                        )
                    }
                }
            }
            return
        }

        isStreamingRealAudio = false
        audioEngine.stop()
        _uiState.update { state ->
            state.copy(
                isPlaying = false,
                isStreamBuffering = false,
                netEaseSession = state.netEaseSession.copy(lastError = msg)
            )
        }
    }

    private fun restorePersistedState() {
        val savedSettings = preferencesStore.loadSettings()
        val savedLiked = preferencesStore.loadLikedSongIds()
        val savedLikedPlaylists = preferencesStore.loadLikedPlaylistIds()
        val savedSourceOrder = normalizeSourceOrder(preferencesStore.loadSourceOrder())
        val savedStats = preferencesStore.loadListeningStats()
        val savedSession = preferencesStore.loadSession()
        val measuredBytes = diskCacheManager.measureCacheBytes()
        val measuredMb = (measuredBytes / (1024L * 1024L)).toInt()

        netEaseClient?.let { client ->
            client.connectionMode = savedSession.connectionMode
            client.baseUrl = savedSession.netEaseBaseUrl
            client.cookie = savedSession.netEaseCookie
        }
        biliClient?.cookie = savedSession.biliCookie
        qqClient?.let { client ->
            client.connectionMode = savedSession.qqConnectionMode
            client.baseUrl = savedSession.qqBaseUrl
            client.cookie = savedSession.qqCookie
            client.updateDeviceFromJson(savedSession.qqDeviceJson)
        }

        val hasMusicU = !NetEaseApiClient.extractMusicU(savedSession.netEaseCookie).isNullOrBlank()
        val restoredAccount = if (hasMusicU && savedSession.userId != null && savedSession.userId > 0L) {
            NetEaseAccount(
                userId = savedSession.userId,
                nickname = savedSession.nickname ?: "NetEase User",
                avatarUrl = savedSession.avatarUrl,
                vipType = savedSession.vipType
            )
        } else {
            null
        }

        val hasSessData = !BiliApiClient.extractSessData(savedSession.biliCookie).isNullOrBlank()
        val restoredBiliAccount = if (hasSessData && savedSession.biliMid != null && savedSession.biliMid > 0L) {
            BiliAccount(
                mid = savedSession.biliMid,
                uname = savedSession.biliUname ?: "Bilibili User",
                faceUrl = savedSession.biliAvatarUrl,
                vipType = savedSession.biliVipType
            )
        } else {
            null
        }

        val hasQqAuth = QqMusicApiClient.hasValidAuth(savedSession.qqCookie, savedSession.qqConnectionMode)
        val restoredQqAccount = if (hasQqAuth && !savedSession.qqUserId.isNullOrBlank()) {
            QqMusicAccount(
                userId = savedSession.qqUserId,
                nickname = savedSession.qqNickname ?: "QQ Music User",
                avatarUrl = savedSession.qqAvatarUrl,
                isVip = savedSession.qqIsVip,
                vipLevel = savedSession.qqVipLevel
            )
        } else {
            null
        }

        _uiState.update { state ->
            val effectiveSettings = (savedSettings ?: state.settings).copy(cacheMB = measuredMb)
            state.copy(
                settings = effectiveSettings,
                cacheBytes = measuredBytes,
                likedSongIds = savedLiked ?: state.likedSongIds,
                likedPlaylistIds = savedLikedPlaylists ?: state.likedPlaylistIds,
                sourceOrder = savedSourceOrder,
                sourcePlaylistGroups = sortPlaylistGroups(state.sourcePlaylistGroups, savedSourceOrder),
                totalListeningSeconds = savedStats.totalListeningSeconds,
                dailyListeningSeconds = savedStats.dailyListeningSeconds,
                dailyPlayCounts = savedStats.dailyPlayCounts,
                losslessPlaysCount = savedStats.losslessPlaysCount,
                totalPlaysCount = savedStats.totalPlaysCount,
                netEaseSession = state.netEaseSession.copy(
                    connectionMode = savedSession.connectionMode,
                    serverUrl = savedSession.netEaseBaseUrl,
                    isConnected = restoredAccount != null,
                    account = restoredAccount,
                    statusMessage = restoredAccount?.let { "Signed in as ${it.nickname}" }
                ),
                biliSession = state.biliSession.copy(
                    isConnected = restoredBiliAccount != null,
                    account = restoredBiliAccount,
                    statusMessage = restoredBiliAccount?.let { "Signed in as ${it.uname}" }
                ),
                qqSession = state.qqSession.copy(
                    connectionMode = savedSession.qqConnectionMode,
                    serverUrl = savedSession.qqBaseUrl,
                    isConnected = restoredQqAccount != null,
                    account = restoredQqAccount,
                    statusMessage = restoredQqAccount?.let { "Signed in as ${it.nickname}" }
                )
            )
        }

        syncAudioEffectsToEngine(_uiState.value.settings)

        if (netEaseClient != null || biliClient != null || qqClient != null) {
            if (restoredAccount != null && netEaseClient != null) {
                verifyAndSyncRestoredSession()
            } else {
                refreshCloudFeed()
            }
            if (restoredBiliAccount != null && biliClient != null) {
                verifyAndSyncRestoredBiliSession()
            }
            if (restoredQqAccount != null && qqClient != null) {
                verifyAndSyncRestoredQqSession()
            }
        }
    }

    private fun verifyAndSyncRestoredQqSession() {
        val client = qqClient ?: return
        scope.launch {
            if (client.connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
                val refreshed = client.refreshSessionIfNeeded()
                if (!refreshed.isNullOrBlank()) {
                    val existing = preferencesStore.loadSession()
                    preferencesStore.saveSession(existing.copy(qqCookie = refreshed))
                }
            }
            val verified = client.fetchLoginAccount()
            if (verified != null && verified.userId.isNotBlank()) {
                val existing = preferencesStore.loadSession()
                preferencesStore.saveSession(
                    existing.copy(
                        qqDeviceJson = client.currentDeviceJson,
                        qqUserId = verified.userId,
                        qqNickname = verified.nickname,
                        qqAvatarUrl = verified.avatarUrl,
                        qqIsVip = verified.isVip,
                        qqVipLevel = verified.vipLevel
                    )
                )
                _uiState.update { state ->
                    state.copy(
                        qqSession = state.qqSession.copy(
                            isConnected = true,
                            account = verified,
                            statusMessage = "Signed in as ${verified.nickname}"
                        )
                    )
                }
                syncQqData()
            }
        }
    }

    private fun verifyAndSyncRestoredBiliSession() {
        val client = biliClient ?: return
        scope.launch {
            val verified = client.fetchLoginAccount()
            if (verified != null && verified.mid > 0L) {
                _uiState.update { state ->
                    state.copy(
                        biliSession = state.biliSession.copy(
                            isConnected = true,
                            account = verified,
                            statusMessage = "Signed in as ${verified.uname}"
                        )
                    )
                }
                syncBiliData()
            }
        }
    }

    private fun verifyAndSyncRestoredSession() {
        val client = netEaseClient ?: return
        scope.launch {
            val verified = client.fetchLoginStatus()
            if (verified != null && verified.userId > 0L) {
                _uiState.update { state ->
                    state.copy(
                        netEaseSession = state.netEaseSession.copy(
                            isConnected = true,
                            account = verified,
                            statusMessage = "Signed in as ${verified.nickname}"
                        )
                    )
                }
                syncNetEaseData()
            } else {
                refreshCloudFeed()
            }
        }
    }

    fun progressFractionFor(positionSec: Float, song: Song? = _uiState.value.currentSong): Float {
        if (song == null) return 0f
        return MockCloudRepository.progressFractionFor(positionSec, song)
    }

    fun activeLyricIndex(positionSec: Float): Int =
        MockCloudRepository.activeLyricIndex(
            positionSec = positionSec,
            lines = _uiState.value.currentLyrics.lines
        )

    fun activeLyricLine(positionSec: Float): LyricLine? {
        val lyrics = _uiState.value.currentLyrics
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return null
        val idx = MockCloudRepository.activeLyricIndex(positionSec, lyrics.lines)
        return lyrics.lines.getOrNull(idx)
    }

    fun togglePlayPause() {
        if (_uiState.value.currentSong == null) return
        var nowPlaying = false
        _uiState.update { state ->
            nowPlaying = !state.isPlaying
            state.copy(isPlaying = nowPlaying)
        }
        if (!nowPlaying) {
            flushListeningSeconds()
        }
        if (isStreamingRealAudio) {
            if (nowPlaying) audioEngine.resume() else audioEngine.pause()
        }
    }

    /** Pauses active playback when the OS switches audio output devices (e.g. headset/Bluetooth). */
    fun pauseFromSystem(reason: String = "output_device_changed") {
        val state = _uiState.value
        if (state.currentSong == null || !state.isPlaying) return
        _uiState.update { cur ->
            if (!cur.isPlaying) cur else cur.copy(isPlaying = false)
        }
        flushListeningSeconds()
        if (isStreamingRealAudio) {
            audioEngine.pause()
        }
        val isZh = state.settings.appLanguage == AppLanguage.CHINESE
        showTransientStatus(
            if (isZh) ChineseStrings.audioOutputPausedToast else EnglishStrings.audioOutputPausedToast
        )
        AppLogger.i("Playback", "Paused from system audio switch ($reason)")
    }

    fun playSong(index: Int) {
        val list = _uiState.value.songs
        if (list.isEmpty()) return
        var resetPosition = false
        var selectedSong: Song? = null
        var nowPlaying = true
        _uiState.update { state ->
            val safeIndex = index.coerceIn(0, state.songs.lastIndex)
            if (safeIndex == state.currentSongIndex) {
                nowPlaying = !state.isPlaying
                state.copy(isPlaying = nowPlaying)
            } else {
                resetPosition = true
                selectedSong = state.songs[safeIndex]
                state.copy(
                    currentSongIndex = safeIndex,
                    isPlaying = true
                )
            }
        }
        if (resetPosition && selectedSong != null) {
            _playbackPositionSec.value = 0f
            recordTrackStarted(selectedSong!!)
            loadTrackPlaybackAndLyrics(selectedSong!!)
            if (isPrivateFmMode) {
                extendPrivateFmQueueIfNeeded()
            }
        } else {
            if (!nowPlaying) flushListeningSeconds()
            if (isStreamingRealAudio) {
                if (nowPlaying) audioEngine.resume() else audioEngine.pause()
            }
        }
    }

    /** Plays any [Song] (including live search, home recommendation, or playlist tracks). */
    fun playSong(song: Song) {
        val existingIdx = _uiState.value.songs.indexOfFirst { it.id == song.id }
        if (existingIdx >= 0) {
            playSong(existingIdx)
            return
        }
        isPrivateFmMode = false
        _uiState.update { state ->
            val updatedSongs = state.songs + song
            state.copy(
                songs = updatedSongs,
                currentSongIndex = updatedSongs.lastIndex,
                isPlaying = true
            )
        }
        _playbackPositionSec.value = 0f
        recordTrackStarted(song)
        loadTrackPlaybackAndLyrics(song)
    }

    /** Replaces the active queue with [songs] and begins playback at [startIndex]. */
    fun playFromList(songs: List<Song>, startIndex: Int = 0, isPrivateFm: Boolean = false) {
        if (songs.isEmpty()) return
        val snapshot = _uiState.value
        val activePlaylistMatchesFm = snapshot.selectedPlaylistId == FM_PLAYLIST_ID &&
            songs.size == snapshot.activePlaylistSongs.size &&
            songs.firstOrNull()?.id == snapshot.activePlaylistSongs.firstOrNull()?.id
        isPrivateFmMode = isPrivateFm || activePlaylistMatchesFm
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val targetSong = songs[safeIndex]
        _uiState.update { state ->
            state.copy(
                songs = songs,
                currentSongIndex = safeIndex,
                isPlaying = true
            )
        }
        _playbackPositionSec.value = 0f
        recordTrackStarted(targetSong)
        loadTrackPlaybackAndLyrics(targetSong)
        if (isPrivateFmMode) {
            extendPrivateFmQueueIfNeeded()
        }
    }

    /** Plays the currently loaded Playlist / Artist / Album detail tracks from index 0. */
    fun playPlaylistAll() {
        val tracks = _uiState.value.activePlaylistSongs
        if (tracks.isEmpty()) return
        playFromList(tracks, 0, isPrivateFm = _uiState.value.selectedPlaylistId == FM_PLAYLIST_ID)
    }

    /** Enables shuffle and starts playback with a shuffled copy of the active playlist tracks. */
    fun playPlaylistShuffled() {
        val tracks = _uiState.value.activePlaylistSongs
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        _uiState.update { it.copy(shuffleEnabled = true) }
        playFromList(shuffled, 0, isPrivateFm = _uiState.value.selectedPlaylistId == FM_PLAYLIST_ID)
    }

    /** Inserts [song] immediately after the currently playing track (or plays it if queue empty). */
    fun addToQueueNext(song: Song) {
        val state = _uiState.value
        if (state.songs.isEmpty() || state.currentSongIndex !in state.songs.indices) {
            playSong(song)
            return
        }
        _uiState.update { current ->
            val currentTrack = current.currentSong ?: return@update current
            if (currentTrack.id == song.id) return@update current
            val mutable = current.songs.toMutableList()
            val existingIdx = mutable.indexOfFirst { it.id == song.id }
            if (existingIdx >= 0) {
                mutable.removeAt(existingIdx)
            }
            val newCurrentIdx = mutable.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
            mutable.add((newCurrentIdx + 1).coerceAtMost(mutable.size), song)
            current.copy(songs = mutable, currentSongIndex = newCurrentIdx)
        }
    }

    /** Appends [song] to the end of the queue (or plays it if queue empty). */
    fun appendToQueue(song: Song) {
        val state = _uiState.value
        if (state.songs.isEmpty()) {
            playSong(song)
            return
        }
        _uiState.update { current ->
            if (current.songs.any { it.id == song.id }) return@update current
            current.copy(songs = current.songs + song)
        }
    }

    fun nextTrack() {
        val list = _uiState.value.songs
        if (list.isEmpty()) return
        var nextSong: Song? = null
        _uiState.update { state ->
            val baseIdx = if (state.currentSongIndex in state.songs.indices) state.currentSongIndex else -1
            val nextIdx = if (state.shuffleEnabled && state.songs.size > 1) {
                val candidates = state.songs.indices.filter { it != baseIdx }
                candidates.random()
            } else {
                (baseIdx + 1) % state.songs.size
            }
            nextSong = state.songs[nextIdx]
            state.copy(currentSongIndex = nextIdx, isPlaying = true)
        }
        _playbackPositionSec.value = 0f
        nextSong?.let {
            recordTrackStarted(it)
            loadTrackPlaybackAndLyrics(it)
        }
        if (isPrivateFmMode) {
            extendPrivateFmQueueIfNeeded()
        }
    }

    fun previousTrack() {
        val list = _uiState.value.songs
        if (list.isEmpty()) return
        var prevSong: Song? = null
        _uiState.update { state ->
            val n = state.songs.size
            val baseIdx = if (state.currentSongIndex in state.songs.indices) state.currentSongIndex else 0
            val prevIdx = (baseIdx - 1 + n) % n
            prevSong = state.songs[prevIdx]
            state.copy(currentSongIndex = prevIdx, isPlaying = true)
        }
        _playbackPositionSec.value = 0f
        prevSong?.let {
            recordTrackStarted(it)
            loadTrackPlaybackAndLyrics(it)
        }
    }

    private fun recordTrackStarted(song: Song) {
        flushListeningSeconds()
        val isLossless = song.quality == AudioQuality.HI_RES ||
            song.quality == AudioQuality.FLAC ||
            song.quality == AudioQuality.SQ
        var snapshot: ListeningStatsSnapshot? = null
        _uiState.update { state ->
            val updatedDailyPlays = state.dailyPlayCounts.toMutableList().apply {
                val idx = 6.coerceIn(0, lastIndex)
                this[idx] = this[idx] + 1
            }
            val nextTotalPlays = state.totalPlaysCount + 1
            val nextLossless = state.losslessPlaysCount + if (isLossless) 1 else 0
            snapshot = ListeningStatsSnapshot(
                totalListeningSeconds = state.totalListeningSeconds,
                dailyListeningSeconds = state.dailyListeningSeconds,
                dailyPlayCounts = updatedDailyPlays,
                losslessPlaysCount = nextLossless,
                totalPlaysCount = nextTotalPlays
            )
            state.copy(
                dailyPlayCounts = updatedDailyPlays,
                losslessPlaysCount = nextLossless,
                totalPlaysCount = nextTotalPlays
            )
        }
        snapshot?.let { preferencesStore.saveListeningStats(it) }
    }

    private fun flushListeningSeconds() {
        val wholeSec = floor(pendingListeningSec.toDouble()).toInt()
        if (wholeSec <= 0) return
        pendingListeningSec -= wholeSec
        recordListeningSeconds(wholeSec)
    }

    fun recordListeningSeconds(seconds: Int) {
        if (seconds <= 0) return
        var snapshot: ListeningStatsSnapshot? = null
        _uiState.update { state ->
            val updatedDailySec = state.dailyListeningSeconds.toMutableList().apply {
                val idx = 6.coerceIn(0, lastIndex)
                this[idx] = this[idx] + seconds
            }
            val nextTotal = state.totalListeningSeconds + seconds
            snapshot = ListeningStatsSnapshot(
                totalListeningSeconds = nextTotal,
                dailyListeningSeconds = updatedDailySec,
                dailyPlayCounts = state.dailyPlayCounts,
                losslessPlaysCount = state.losslessPlaysCount,
                totalPlaysCount = state.totalPlaysCount
            )
            state.copy(
                totalListeningSeconds = nextTotal,
                dailyListeningSeconds = updatedDailySec
            )
        }
        snapshot?.let { preferencesStore.saveListeningStats(it) }
    }

    private fun loadTrackPlaybackAndLyrics(
        song: Song,
        isFallbackRetry: Boolean = false,
        resumePositionSec: Float = 0f,
        preserveEofRetryCount: Boolean = false
    ) {
        streamResolveJob?.cancel()
        if (!isFallbackRetry) {
            lyricsFetchJob?.cancel()
            currentTrackGeneration++
            attemptedLevelsForCurrentSong.clear()
            attemptedAlternativeFallbackForCurrentSong = false
            if (!preserveEofRetryCount) {
                eofRetryCountForCurrentSong = 0
            }
            pendingResumePositionSec = resumePositionSec
            currentAttemptedLevel = ""
            currentStreamUrl = ""
            silentTicks = 0
            bufferingTicks = 0
        } else if (resumePositionSec > 0f) {
            pendingResumePositionSec = resumePositionSec
        }
        val myGeneration = currentTrackGeneration

        val hasRemoteAudio = song.remoteId != null || song.streamUrl != null
        if (!hasRemoteAudio) {
            isStreamingRealAudio = false
            audioEngine.stop()
            _uiState.update {
                it.copy(
                    isStreamBuffering = false,
                    playbackAlert = if (isFallbackRetry) it.playbackAlert else null,
                    lyricsOffsetMs = if (isFallbackRetry) it.lyricsOffsetMs else 0,
                    currentLyrics = ParsedLyrics(emptyList(), isWordByWord = false)
                )
            }
            preloadAdjacentTracks()
            return
        }

        _uiState.update {
            it.copy(
                isStreamBuffering = true,
                playbackAlert = if (isFallbackRetry) it.playbackAlert else null,
                lyricsOffsetMs = if (isFallbackRetry) it.lyricsOffsetMs else 0,
                currentLyrics = if (isFallbackRetry) it.currentLyrics else ParsedLyrics(emptyList(), isWordByWord = false)
            )
        }
        val qualityPref = _uiState.value.settings.preferredQuality
        val excludedLevels = attemptedLevelsForCurrentSong.toSet()

        if (!isFallbackRetry) {
            lyricsFetchJob = scope.launch {
                val lyrics = runCatching { repository.fetchLyrics(song) }
                    .getOrDefault(ParsedLyrics(emptyList(), isWordByWord = false))
                if (_uiState.value.currentSong?.id == song.id && currentTrackGeneration == myGeneration) {
                    _uiState.update { state ->
                        if (state.currentSong?.id != song.id) return@update state
                        state.copy(currentLyrics = lyrics)
                    }
                }
            }
        }

        streamResolveJob = scope.launch {
            val cachedFile = if (!isFallbackRetry) {
                diskCacheManager.getCachedAudioFile(song.id)
            } else {
                null
            }

            if (cachedFile != null) {
                _uiState.update { state ->
                    if (state.currentSong?.id != song.id) return@update state
                    state.copy(isStreamBuffering = false)
                }
                if (_uiState.value.currentSong?.id == song.id && currentTrackGeneration == myGeneration) {
                    currentAttemptedLevel = "cached"
                    currentStreamUrl = cachedFile.absolutePath
                    isStreamingRealAudio = true
                    audioEngine.playUrl(cachedFile.absolutePath)
                }
                return@launch
            }

            val stream = runCatching {
                repository.resolveStreamUrl(song, qualityPref, excludedLevels)
            }.getOrNull()

            if (_uiState.value.currentSong?.id == song.id && currentTrackGeneration == myGeneration) {
                if (stream != null && stream.url.isNotBlank() && !stream.isPreviewOnly) {
                    _uiState.update { state ->
                        if (state.currentSong?.id != song.id) return@update state
                        val upgradedQuality = if (
                            qualityRank(stream.quality) > qualityRank(song.quality) ||
                            song.source == SourceType.BILIBILI ||
                            song.source == SourceType.QQMUSIC
                        ) {
                            stream.quality
                        } else {
                            song.quality
                        }
                        val resolvedKbps = (stream.bitrate / 1000).coerceAtLeast(1)
                        val resolvedFormat = stream.format.takeIf { it.isNotBlank() }
                        updateSongInUiState(
                            state = state,
                            songId = song.id,
                            transform = { item ->
                                item.copy(
                                    quality = upgradedQuality,
                                    bitrateKbps = resolvedKbps,
                                    formatLabel = resolvedFormat ?: item.formatLabel
                                )
                            }
                        ).copy(isStreamBuffering = true)
                    }
                    currentAttemptedLevel = stream.level
                    currentStreamUrl = stream.url
                    currentStreamHeaders = stream.headers
                    isStreamingRealAudio = true
                    audioEngine.playUrl(stream.url, stream.headers)
                } else {
                    val failureReason = stream?.failureReason ?: StreamFailureReason.NONE
                    val previewFallback = stream?.takeIf { it.url.isNotBlank() && it.isPreviewOnly }
                    val switchedOrPreview = tryAlternativeSourceFallback(
                        song = song,
                        myGeneration = myGeneration,
                        qualityPref = qualityPref,
                        previewFallbackStream = previewFallback,
                        failureReason = failureReason
                    )
                    if (!switchedOrPreview &&
                        _uiState.value.currentSong?.id == song.id &&
                        currentTrackGeneration == myGeneration
                    ) {
                        AppLogger.w(
                            "Playback",
                            "No playable stream resolved for ${song.title} (reason=$failureReason, excluded=$excludedLevels)"
                        )
                        isStreamingRealAudio = false
                        currentStreamHeaders = emptyMap()
                        audioEngine.stop()
                        val errorMessage = when (failureReason) {
                            StreamFailureReason.REQUIRES_VIP -> "${song.source.displayName} VIP required"
                            StreamFailureReason.NO_COPYRIGHT -> "${song.source.displayName} no copyright"
                            StreamFailureReason.REGION_RESTRICTED -> "${song.source.displayName} region restricted"
                            else -> "Unable to resolve playable audio stream"
                        }
                        _uiState.update { state ->
                            if (state.currentSong?.id != song.id) return@update state
                            val stopped = state.copy(
                                isPlaying = false,
                                isStreamBuffering = false
                            )
                            when (song.source) {
                                SourceType.QQMUSIC -> stopped.copy(
                                    qqSession = stopped.qqSession.copy(lastError = errorMessage)
                                )
                                SourceType.BILIBILI -> stopped.copy(
                                    biliSession = stopped.biliSession.copy(lastError = errorMessage)
                                )
                                SourceType.NETEASE -> stopped.copy(
                                    netEaseSession = stopped.netEaseSession.copy(lastError = errorMessage)
                                )
                                else -> stopped
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun tryAlternativeSourceFallback(
        song: Song,
        myGeneration: Long,
        qualityPref: QualityPreference,
        previewFallbackStream: StreamSource? = null,
        failureReason: StreamFailureReason = StreamFailureReason.NONE
    ): Boolean {
        if (attemptedAlternativeFallbackForCurrentSong) return false
        attemptedAlternativeFallbackForCurrentSong = true

        val candidates = runCatching { repository.findAlternativeSources(song) }
            .getOrDefault(listOf(song))
            .drop(1)
            .sortedByDescending { scoreAlternativeCandidate(song, it) }

        var chosenSong: Song? = null
        var chosenStream: StreamSource? = null
        for (candidate in candidates.take(4)) {
            if (_uiState.value.currentSong?.id != song.id || currentTrackGeneration != myGeneration) {
                return false
            }
            val altStream = runCatching {
                repository.resolveStreamUrl(candidate, qualityPref)
            }.getOrNull()
            if (altStream != null && altStream.url.isNotBlank() && !altStream.isPreviewOnly) {
                chosenSong = candidate
                chosenStream = altStream
                break
            }
        }

        if (_uiState.value.currentSong?.id != song.id || currentTrackGeneration != myGeneration) {
            return false
        }

        if (chosenSong != null && chosenStream != null) {
            val upgradedQuality = if (
                qualityRank(chosenStream.quality) > qualityRank(chosenSong.quality) ||
                chosenSong.source == SourceType.BILIBILI ||
                chosenSong.source == SourceType.QQMUSIC
            ) {
                chosenStream.quality
            } else {
                chosenSong.quality
            }
            val resolvedKbps = (chosenStream.bitrate / 1000).coerceAtLeast(1)
            val resolvedFormat = chosenStream.format.takeIf { it.isNotBlank() } ?: chosenSong.formatLabel
            val mergedSong = chosenSong.copy(
                title = song.title,
                artist = song.artist,
                album = song.album,
                coverUrl = song.coverUrl?.takeIf { it.isNotBlank() } ?: chosenSong.coverUrl,
                quality = upgradedQuality,
                bitrateKbps = resolvedKbps,
                formatLabel = resolvedFormat
            )
            val alert = PlaybackAlert(
                songId = mergedSong.id,
                kind = PlaybackAlertKind.SWITCHED_TO_ALTERNATIVE,
                originalSource = song.source,
                fallbackSource = mergedSong.source,
                failureReason = failureReason
            )
            var shouldFetchAltLyrics = false
            _uiState.update { state ->
                val curIdx = state.currentSongIndex
                if (state.currentSong?.id != song.id || curIdx !in state.songs.indices) {
                    return@update state
                }
                shouldFetchAltLyrics = state.currentLyrics.lines.isEmpty()
                val updatedQueue = state.songs.toMutableList().apply { this[curIdx] = mergedSong }
                state.copy(
                    songs = updatedQueue,
                    isPlaying = true,
                    isStreamBuffering = true,
                    playbackAlert = alert
                )
            }
            if (shouldFetchAltLyrics) {
                lyricsFetchJob?.cancel()
                lyricsFetchJob = scope.launch {
                    val altLyrics = runCatching { repository.fetchLyrics(mergedSong) }
                        .getOrDefault(ParsedLyrics(emptyList(), isWordByWord = false))
                    if (_uiState.value.currentSong?.id == mergedSong.id && currentTrackGeneration == myGeneration) {
                        _uiState.update { state ->
                            if (state.currentSong?.id != mergedSong.id || state.currentLyrics.lines.isNotEmpty()) {
                                return@update state
                            }
                            state.copy(currentLyrics = altLyrics)
                        }
                    }
                }
            }
            currentAttemptedLevel = chosenStream.level
            currentStreamUrl = chosenStream.url
            currentStreamHeaders = chosenStream.headers
            isStreamingRealAudio = true
            audioEngine.playUrl(chosenStream.url, chosenStream.headers)
            val isZh = _uiState.value.settings.appLanguage == AppLanguage.CHINESE
            val statusMsg = when (failureReason) {
                StreamFailureReason.REQUIRES_VIP -> if (isZh) {
                    "${song.source.displayName} 需要 VIP · 已切换至 ${mergedSong.source.displayName}"
                } else {
                    "VIP required on ${song.source.displayName} · Playing from ${mergedSong.source.displayName}"
                }
                StreamFailureReason.REGION_RESTRICTED -> if (isZh) {
                    "${song.source.displayName} 地区受限 · 已切换至 ${mergedSong.source.displayName}"
                } else {
                    "Region restricted on ${song.source.displayName} · Playing from ${mergedSong.source.displayName}"
                }
                StreamFailureReason.NO_COPYRIGHT -> if (isZh) {
                    "${song.source.displayName} 无版权 · 已切换至 ${mergedSong.source.displayName}"
                } else {
                    "No copyright on ${song.source.displayName} · Playing from ${mergedSong.source.displayName}"
                }
                else -> if (isZh) {
                    "${song.source.displayName} 暂不可播 · 已切换至 ${mergedSong.source.displayName}"
                } else {
                    "Unavailable on ${song.source.displayName} · Playing from ${mergedSong.source.displayName}"
                }
            }
            showTransientStatus(statusMsg)
            AppLogger.i(
                "Playback",
                "Copyright fallback switched ${song.title} from ${song.source.displayName} to ${mergedSong.source.displayName}"
            )
            return true
        }

        if (previewFallbackStream != null && previewFallbackStream.url.isNotBlank()) {
            _uiState.update { state ->
                if (state.currentSong?.id != song.id) return@update state
                val resolvedKbps = (previewFallbackStream.bitrate / 1000).coerceAtLeast(1)
                updateSongInUiState(
                    state = state,
                    songId = song.id,
                    transform = { item ->
                        item.copy(
                            quality = previewFallbackStream.quality,
                            bitrateKbps = resolvedKbps,
                            formatLabel = previewFallbackStream.format.takeIf { it.isNotBlank() } ?: item.formatLabel
                        )
                    }
                ).copy(
                    isStreamBuffering = true,
                    playbackAlert = PlaybackAlert(
                        songId = song.id,
                        kind = PlaybackAlertKind.PREVIEW_ONLY_NO_ALTERNATIVE,
                        originalSource = song.source,
                        failureReason = previewFallbackStream.failureReason
                            .takeIf { it != StreamFailureReason.NONE } ?: failureReason
                    )
                )
            }
            currentAttemptedLevel = previewFallbackStream.level
            currentStreamUrl = previewFallbackStream.url
            currentStreamHeaders = previewFallbackStream.headers
            isStreamingRealAudio = true
            audioEngine.playUrl(previewFallbackStream.url, previewFallbackStream.headers)
            return true
        }

        _uiState.update { state ->
            if (state.currentSong?.id != song.id) return@update state
            state.copy(
                playbackAlert = PlaybackAlert(
                    songId = song.id,
                    kind = PlaybackAlertKind.UNAVAILABLE_NO_ALTERNATIVE,
                    originalSource = song.source,
                    failureReason = failureReason
                )
            )
        }
        return false
    }

    private fun scoreAlternativeCandidate(target: Song, candidate: Song): Int {
        var score = 0
        val cleanTargetTitle = repository.extractAlternativeSearchQuery(target).lowercase()
        val candTitle = candidate.title.lowercase()
        if (cleanTargetTitle.isNotBlank()) {
            if (candTitle == cleanTargetTitle) score += 100
            else if (candTitle.contains(cleanTargetTitle)) score += 60
        }
        val targetArtist = target.artist.lowercase().trim()
        if (targetArtist.isNotBlank() && candidate.artist.lowercase().contains(targetArtist)) {
            score += 30
        }
        val durDiff = kotlin.math.abs(target.durationSec - candidate.durationSec)
        score += when {
            durDiff <= 5 -> 30
            durDiff <= 15 -> 15
            durDiff <= 30 -> 5
            else -> 0
        }
        return score
    }

    fun dismissPlaybackAlert() {
        _uiState.update { it.copy(playbackAlert = null) }
    }

    /** Pre-resolves streams, lyrics, cover art, and pre-caches audio for the next track. */
    fun preloadAdjacentTracks() {
        val state = _uiState.value
        val list = state.songs
        val curIdx = state.currentSongIndex
        if (list.size <= 1 || curIdx !in list.indices) return
        val nextSong = list[(curIdx + 1) % list.size]
        val prevSong = list[(curIdx - 1 + list.size) % list.size]
        val activeId = state.currentSong?.id
        val targets = listOf(nextSong, prevSong).distinctBy { it.id }.filter { it.id != activeId }
        if (targets.isEmpty()) return

        val qualityPref = state.settings.preferredQuality
        val maxCacheBytes = state.settings.maxCacheMB * 1024L * 1024L
        preloadJob?.cancel()
        preloadJob = scope.launch {
            for (adj in targets) {
                if (!isActive) break
                adj.coverUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    runCatching { coverPreloader?.invoke(url, 1024) }
                }
                if (adj.remoteId != null || adj.streamUrl != null) {
                    if (adj.remoteId != null) {
                        runCatching { repository.fetchLyrics(adj) }
                    }
                    if (diskCacheManager.getCachedAudioFile(adj.id) == null) {
                        val stream = runCatching { repository.resolveStreamUrl(adj, qualityPref) }.getOrNull()
                        if (adj.id == nextSong.id &&
                            maxCacheBytes > 0L &&
                            stream != null &&
                            stream.url.startsWith("http", ignoreCase = true)
                        ) {
                            runCatching {
                                diskCacheManager.cacheAudioStream(adj.id, stream.url, maxCacheBytes, stream.headers)
                            }
                            refreshDiskCacheUsage()
                        }
                    }
                }
            }
        }
    }

    private fun extendPrivateFmQueueIfNeeded() {
        if (!isPrivateFmMode) return
        val client = netEaseClient ?: return
        val state = _uiState.value
        val remaining = state.songs.lastIndex - state.currentSongIndex
        if (state.songs.isEmpty() || remaining > 3) return
        if (fmExtendJob?.isActive == true) return

        fmExtendJob = scope.launch {
            val fresh = runCatching { client.fetchPersonalFm(targetCount = 15) }.getOrDefault(emptyList())
            if (fresh.isEmpty()) return@launch
            _uiState.update { cur ->
                val existingKeys = cur.songs.map { "${it.source.name}:${it.remoteId ?: it.id}" }.toHashSet()
                val additions = fresh.filter { existingKeys.add("${it.source.name}:${it.remoteId ?: it.id}") }
                if (additions.isEmpty()) return@update cur
                val updatedFm = (cur.homeFmSongs + additions).distinctBy { "${it.source.name}:${it.remoteId ?: it.id}" }
                val updatedPlaylist = if (cur.selectedPlaylistId == FM_PLAYLIST_ID) {
                    cur.activePlaylistSongs + additions
                } else {
                    cur.activePlaylistSongs
                }
                cur.copy(
                    songs = cur.songs + additions,
                    homeFmSongs = updatedFm,
                    activePlaylistSongs = updatedPlaylist
                )
            }
        }
    }

    private fun updateSongInUiState(
        state: PlayerUiState,
        songId: String,
        transform: (Song) -> Song
    ): PlayerUiState {
        fun List<Song>.patch(): List<Song> =
            map { item -> if (item.id == songId) transform(item) else item }
        return state.copy(
            songs = state.songs.patch(),
            homeRecommendedSongs = state.homeRecommendedSongs.patch(),
            homeDailySongs = state.homeDailySongs.patch(),
            homeFmSongs = state.homeFmSongs.patch(),
            activePlaylistSongs = state.activePlaylistSongs.patch(),
            searchResults = state.searchResults.patch()
        )
    }

    private fun tiersForQuality(quality: QualityPreference, source: SourceType): List<String> = when (source) {
        SourceType.BILIBILI -> when (quality) {
            QualityPreference.HI_RES, QualityPreference.AUTO ->
                listOf("hires", "dolby", "high", "medium", "low", "mp4")
            QualityPreference.FLAC ->
                listOf("hires", "high", "dolby", "medium", "low", "mp4")
        }
        SourceType.QQMUSIC -> when (quality) {
            QualityPreference.HI_RES, QualityPreference.FLAC ->
                listOf("flac", "320", "128", "m4a")
            QualityPreference.AUTO ->
                listOf("320", "128", "m4a")
        }
        else -> when (quality) {
            QualityPreference.HI_RES -> listOf("hires", "lossless", "exhigh", "standard")
            QualityPreference.FLAC -> listOf("lossless", "exhigh", "standard")
            QualityPreference.AUTO -> listOf("hires", "lossless", "exhigh", "standard")
        }
    }

    fun seekTo(positionSec: Float) {
        val song = _uiState.value.currentSong ?: return
        val maxSec = song.durationSec.toFloat()
        val clamped = positionSec.coerceIn(0f, maxSec)
        _playbackPositionSec.value = clamped
        if (isStreamingRealAudio) {
            audioEngine.seekToSec(clamped)
        }
    }

    fun seekToFraction(fraction: Float) {
        val song = _uiState.value.currentSong ?: return
        seekTo(fraction.coerceIn(0f, 1f) * song.durationSec.toFloat())
    }

    fun seekToLyricLine(lineIndex: Int) {
        val lyrics = _uiState.value.currentLyrics
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return
        val targetLine = lyrics.lines[lineIndex.coerceIn(0, lyrics.lines.lastIndex)]
        seekTo(targetLine.startSec + 0.05f)
    }

    fun tickPlayback(deltaSec: Float = 0.25f) {
        val state = _uiState.value
        val activeSong = state.currentSong
        if (!state.isPlaying || activeSong == null) {
            silentTicks = 0
            bufferingTicks = 0
            return
        }

        pendingListeningSec += deltaSec
        if (pendingListeningSec >= 5f) {
            flushListeningSeconds()
        }

        val isRemote = activeSong.remoteId != null || activeSong.streamUrl != null
        if (isRemote) {
            if (isStreamingRealAudio && !state.isStreamBuffering) {
                if (audioEngine.isPlaying()) {
                    silentTicks = 0
                    bufferingTicks = 0
                    val enginePos = audioEngine.currentPositionSec()
                    if (enginePos > 0f) {
                        _playbackPositionSec.value = enginePos.coerceIn(0f, activeSong.durationSec.toFloat())
                    }
                } else {
                    silentTicks++
                    if (silentTicks == 12) {
                        AppLogger.w("Playback", "Watchdog: 3s silent while playing, resuming ${activeSong.title}")
                        audioEngine.resume()
                    } else if (silentTicks >= 20) {
                        silentTicks = 0
                        handleStreamErrorOrFallback("Silent playback watchdog timeout")
                    }
                }
            } else if (state.isStreamBuffering) {
                bufferingTicks++
                if (bufferingTicks >= 60) {
                    bufferingTicks = 0
                    handleStreamErrorOrFallback("Stream buffering watchdog timeout")
                }
            }
            return
        }

        val nextPos = _playbackPositionSec.value + deltaSec
        if (nextPos >= activeSong.durationSec.toFloat()) {
            nextTrack()
        } else {
            _playbackPositionSec.value = nextPos
        }
    }

    /**
     * Returns the exact current playback position in seconds, preferring hardware [AudioEngine]
     * position directly while streaming so word-by-word lyrics never drift ahead.
     */
    fun currentExactPlaybackSec(): Float {
        val activeSong = _uiState.value.currentSong ?: return _playbackPositionSec.value
        return if (isStreamingRealAudio && audioEngine.isPlaying()) {
            val enginePos = audioEngine.currentPositionSec()
            if (enginePos > 0f) {
                enginePos.coerceIn(0f, activeSong.durationSec.toFloat())
            } else {
                _playbackPositionSec.value
            }
        } else {
            _playbackPositionSec.value
        }
    }

    fun toggleLikeCurrent() {
        val id = _uiState.value.currentSong?.id ?: return
        toggleLikeSong(id)
    }

    fun toggleLikeSong(songId: String) {
        var updatedIds: List<String> = emptyList()
        _uiState.update { state ->
            val updated = if (songId in state.likedSongIds) {
                state.likedSongIds.filterNot { it == songId }
            } else {
                state.likedSongIds + songId
            }
            updatedIds = updated
            state.copy(likedSongIds = updated)
        }
        preferencesStore.saveLikedSongIds(updatedIds)
    }

    /**
     * Synchronizes a track's favourite status to App Liked Songs and optionally to signed-in
     * NetEase Cloud Music, Bilibili, or QQ Music accounts.
     */
    fun syncLikeToPlatforms(
        song: Song,
        appLiked: Boolean,
        syncNetEase: Boolean,
        syncBilibili: Boolean,
        syncQqMusic: Boolean = false
    ) {
        var updatedIds: List<String> = emptyList()
        _uiState.update { state ->
            val updated = if (appLiked) {
                if (song.id in state.likedSongIds) state.likedSongIds else state.likedSongIds + song.id
            } else {
                state.likedSongIds.filterNot { it == song.id }
            }
            updatedIds = updated
            state.copy(likedSongIds = updated)
        }
        preferencesStore.saveLikedSongIds(updatedIds)

        val shouldSyncNe = syncNetEase && song.source == SourceType.NETEASE &&
            netEaseClient != null && _uiState.value.netEaseSession.isConnected
        val shouldSyncBili = syncBilibili && song.source == SourceType.BILIBILI &&
            biliClient != null && _uiState.value.biliSession.isConnected
        val shouldSyncQq = syncQqMusic && song.source == SourceType.QQMUSIC &&
            qqClient != null && _uiState.value.qqSession.isConnected

        if (!shouldSyncNe && !shouldSyncBili && !shouldSyncQq) {
            showTransientStatus(if (appLiked) "Saved to Liked Songs" else "Removed from Liked Songs")
            return
        }

        scope.launch {
            var ok = true
            if (shouldSyncNe) {
                val targetId = song.remoteId ?: song.id
                ok = ok && (netEaseClient?.likeTrack(targetId, appLiked) == true)
            }
            if (shouldSyncBili) {
                val targetBvid = song.remoteId ?: song.id
                ok = ok && (biliClient?.likeVideo(targetBvid, appLiked) == true)
            }
            if (shouldSyncQq) {
                val targetMid = song.remoteId ?: song.id
                ok = ok && (qqClient?.setSongLiked(targetMid, appLiked) == true)
            }
            showTransientStatus(
                if (ok) "Synced favourite status" else "Saved locally · platform sync partial"
            )
        }
    }

    /** Searches other configured music providers for alternative playback sources of [currentSong]. */
    fun loadAlternativeSourcesForCurrent() {
        val current = _uiState.value.currentSong ?: return
        alternativeSourcesJob?.cancel()
        _uiState.update {
            it.copy(
                alternativeSources = listOf(current),
                isLoadingAlternatives = true
            )
        }
        alternativeSourcesJob = scope.launch {
            val found = runCatching { repository.findAlternativeSources(current) }
                .getOrDefault(listOf(current))
            _uiState.update { state ->
                if (state.currentSong?.id != current.id) return@update state
                state.copy(
                    alternativeSources = found,
                    isLoadingAlternatives = false
                )
            }
        }
    }

    /** Replaces the currently playing track with [replacement] from an alternative source and plays it. */
    fun switchCurrentSongSource(replacement: Song) {
        _playbackPositionSec.value = 0f
        _uiState.update { state ->
            val curIdx = state.currentSongIndex
            if (curIdx in state.songs.indices) {
                val updated = state.songs.toMutableList().apply { this[curIdx] = replacement }
                state.copy(
                    songs = updated,
                    isPlaying = true,
                    alternativeSources = emptyList(),
                    isLoadingAlternatives = false,
                    playbackAlert = null
                )
            } else {
                val updated = state.songs + replacement
                state.copy(
                    songs = updated,
                    currentSongIndex = updated.lastIndex,
                    isPlaying = true,
                    alternativeSources = emptyList(),
                    isLoadingAlternatives = false,
                    playbackAlert = null
                )
            }
        }
        recordTrackStarted(replacement)
        loadTrackPlaybackAndLyrics(replacement)
    }

    fun adjustLyricsOffsetMs(deltaMs: Int) {
        _uiState.update { state ->
            val next = (state.lyricsOffsetMs + deltaMs).coerceIn(-5000, 5000)
            state.copy(lyricsOffsetMs = next)
        }
    }

    fun resetLyricsOffsetMs() {
        _uiState.update { it.copy(lyricsOffsetMs = 0) }
    }

    private fun showTransientStatus(message: String) {
        transientMessageJob?.cancel()
        _uiState.update { it.copy(transientStatusMessage = message) }
        transientMessageJob = scope.launch {
            delay(2_500L)
            _uiState.update { current ->
                if (current.transientStatusMessage == message) {
                    current.copy(transientStatusMessage = null)
                } else {
                    current
                }
            }
        }
    }

    fun toggleLikePlaylist(playlistId: String) {
        if (playlistId.isBlank()) return
        var updatedIds: List<String> = emptyList()
        _uiState.update { state ->
            val updated = if (playlistId in state.likedPlaylistIds) {
                state.likedPlaylistIds.filterNot { it == playlistId }
            } else {
                state.likedPlaylistIds + playlistId
            }
            updatedIds = updated
            state.copy(likedPlaylistIds = updated)
        }
        preferencesStore.saveLikedPlaylistIds(updatedIds)
    }

    /** Downloads all tracks in the currently open playlist/album/artist into [DiskCacheManager]. */
    fun downloadPlaylist() {
        val state = _uiState.value
        val songsToDownload = state.activePlaylistSongs
        val key = state.selectedPlaylistId ?: state.selectedPlaylistTitle
        if (songsToDownload.isEmpty() || key.isBlank() || state.isDownloadingPlaylist) return

        downloadJob?.cancel()
        _uiState.update { it.copy(isDownloadingPlaylist = true) }
        val qualityPref = state.settings.preferredQuality
        val maxBytes = state.settings.maxCacheMB * 1024L * 1024L

        downloadJob = scope.launch {
            for (song in songsToDownload) {
                if (!isActive) break
                val stream = runCatching { repository.resolveStreamUrl(song, qualityPref) }.getOrNull()
                if (stream != null && stream.url.isNotBlank()) {
                    diskCacheManager.cacheAudioStream(song.id, stream.url, maxBytes, stream.headers)
                }
            }
            val bytes = diskCacheManager.measureCacheBytes()
            val mb = (bytes / (1024L * 1024L)).toInt()
            _uiState.update { current ->
                current.copy(
                    isDownloadingPlaylist = false,
                    downloadedPlaylistIds = current.downloadedPlaylistIds + key,
                    cacheBytes = bytes,
                    settings = current.settings.copy(cacheMB = mb)
                )
            }
        }
    }

    /**
     * Appends non-duplicate songs from an external [SourcePlaylistItem] into app-level
     * [PlayerUiState.likedSongIds]. Fetches remote playlist tracks when [songIds] is empty.
     */
    fun importPlaylistToLiked(playlistItem: SourcePlaylistItem): Int {
        if (playlistItem.songIds.isEmpty() &&
            (playlistItem.id.startsWith("netease_") ||
                playlistItem.id.startsWith("bili_") ||
                playlistItem.id.startsWith("qq_"))
        ) {
            val source = when {
                playlistItem.id.startsWith("bili_") -> SourceType.BILIBILI
                playlistItem.id.startsWith("qq_") -> SourceType.QQMUSIC
                else -> SourceType.NETEASE
            }
            scope.launch {
                val remoteTracks = runCatching {
                    repository.fetchPlaylistTracks(source, playlistItem.id)
                }.getOrDefault(emptyList())
                if (remoteTracks.isNotEmpty()) {
                    var updatedIds: List<String> = emptyList()
                    _uiState.update { state ->
                        val knownIds = state.songs.map { it.id }.toSet()
                        val newSongs = remoteTracks.filter { it.id !in knownIds }
                        val existingLiked = state.likedSongIds.toHashSet()
                        val addedLikedIds = remoteTracks.map { it.id }.filter { existingLiked.add(it) }
                        updatedIds = state.likedSongIds + addedLikedIds
                        state.copy(
                            songs = state.songs + newSongs,
                            likedSongIds = updatedIds
                        )
                    }
                    preferencesStore.saveLikedSongIds(updatedIds)
                }
            }
            return 0
        }

        var addedCount = 0
        var updatedIds: List<String> = emptyList()
        _uiState.update { state ->
            val validSongIds = (
                state.songs + state.homeRecommendedSongs + state.homeDailySongs +
                    state.homeFmSongs + state.searchResults + state.activePlaylistSongs
                ).map { it.id }.toSet()
            val existing = state.likedSongIds.toHashSet()
            val additions = playlistItem.songIds.filter { id ->
                id in validSongIds && existing.add(id)
            }
            addedCount = additions.size
            if (additions.isEmpty()) {
                updatedIds = state.likedSongIds
                state
            } else {
                updatedIds = state.likedSongIds + additions
                state.copy(likedSongIds = updatedIds)
            }
        }
        if (addedCount > 0) {
            preferencesStore.saveLikedSongIds(updatedIds)
        }
        return addedCount
    }

    fun reorderLikedSong(fromIndex: Int, toIndex: Int) {
        var updatedIds: List<String>? = null
        _uiState.update { state ->
            val list = state.likedSongIds
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            updatedIds = mutable
            state.copy(likedSongIds = mutable)
        }
        updatedIds?.let { preferencesStore.saveLikedSongIds(it) }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun toggleRepeat() {
        _uiState.update { it.copy(repeatEnabled = !it.repeatEnabled) }
    }

    fun setHomeSourceFilter(source: SourceType?) {
        _uiState.update { it.copy(homeSourceFilter = source) }
    }

    fun setSearchSourceFilter(source: SourceType?) {
        _uiState.update { it.copy(searchSourceFilter = source) }
        val query = _uiState.value.searchQuery
        if (query.isNotBlank()) {
            performSearch(query)
        }
    }

    fun setLibrarySourceFilter(source: SourceType?) {
        _uiState.update { it.copy(librarySourceFilter = source) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun performSearch(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update {
                it.copy(
                    searchQuery = query,
                    searchResults = emptyList(),
                    searchArtists = emptyList(),
                    searchAlbums = emptyList(),
                    searchPlaylists = emptyList(),
                    isSearching = false
                )
            }
            return
        }
        _uiState.update { it.copy(searchQuery = query, isSearching = true) }
        val filter = _uiState.value.searchSourceFilter
        searchJob = scope.launch {
            val bundle = runCatching { repository.searchAll(query, filter) }
                .getOrDefault(SearchAggregateResult())
            _uiState.update { state ->
                if (state.searchQuery != query) return@update state
                state.copy(
                    searchResults = bundle.songs,
                    searchArtists = bundle.artists,
                    searchAlbums = bundle.albums,
                    searchPlaylists = bundle.playlists,
                    isSearching = false
                )
            }
        }
    }

    fun selectDuplicateSource(source: SourceType) {
        _uiState.update { it.copy(selectedDuplicateSource = source) }
    }

    fun rotateCloudFeed() {
        _uiState.update { it.copy(cloudPage = (it.cloudPage + 1) % 3, isCloudRefreshing = false) }
    }

    fun triggerHomeScrollTopAndRefresh() {
        _uiState.update { it.copy(homeScrollToTopTrigger = it.homeScrollToTopTrigger + 1) }
        refreshCloudFeed()
    }

    /** Triggers scroll-to-top (and cloud refresh on Home) when double-tapping a bottom nav tab. */
    fun triggerTabScrollToTop(destination: AppDestination) {
        when (destination) {
            AppDestination.HOME -> triggerHomeScrollTopAndRefresh()
            AppDestination.SEARCH -> _uiState.update {
                it.copy(searchScrollToTopTrigger = it.searchScrollToTopTrigger + 1)
            }
            AppDestination.LIBRARY -> _uiState.update {
                it.copy(libraryScrollToTopTrigger = it.libraryScrollToTopTrigger + 1)
            }
            AppDestination.ME -> _uiState.update {
                it.copy(meScrollToTopTrigger = it.meScrollToTopTrigger + 1)
            }
            else -> Unit
        }
    }

    fun refreshCloudFeed() {
        if (netEaseClient == null && biliClient == null) {
            rotateCloudFeed()
            return
        }
        _uiState.update { it.copy(isCloudRefreshing = true, isLoadingHome = true, homeError = null) }
        scope.launch {
            val feed = runCatching { repository.fetchHomeFeed() }.getOrNull()
            val errorMsg = netEaseClient?.lastError ?: biliClient?.lastError
            _uiState.update { state ->
                val hasContent = feed != null && (
                    feed.topCards.isNotEmpty() ||
                        feed.recommendedSongs.isNotEmpty() ||
                        feed.dailySongs.isNotEmpty() ||
                        feed.fmSongs.isNotEmpty() ||
                        feed.radarPlaylists.isNotEmpty() ||
                        feed.recommendedPlaylists.isNotEmpty()
                    )
                state.copy(
                    homeCloudTopCards = feed?.topCards?.ifEmpty { state.homeCloudTopCards }
                        ?: state.homeCloudTopCards,
                    homeRecommendedSongs = feed?.recommendedSongs?.ifEmpty { state.homeRecommendedSongs }
                        ?: state.homeRecommendedSongs,
                    homeDailySongs = feed?.dailySongs?.ifEmpty { state.homeDailySongs }
                        ?: state.homeDailySongs,
                    homeFmSongs = feed?.fmSongs?.ifEmpty { state.homeFmSongs }
                        ?: state.homeFmSongs,
                    homeRadarPlaylists = feed?.radarPlaylists?.ifEmpty { state.homeRadarPlaylists }
                        ?: state.homeRadarPlaylists,
                    homeRecommendedPlaylists = feed?.recommendedPlaylists?.ifEmpty { state.homeRecommendedPlaylists }
                        ?: state.homeRecommendedPlaylists,
                    cloudPage = (state.cloudPage + 1) % 3,
                    isCloudRefreshing = false,
                    isLoadingHome = false,
                    homeError = if (!hasContent) errorMsg ?: "Unable to load NetEase feed" else null
                )
            }
        }
    }

    fun setCloudRefreshing(refreshing: Boolean) {
        _uiState.update { it.copy(isCloudRefreshing = refreshing) }
    }

    fun openLibrarySubView(subView: LibrarySubView?) {
        _uiState.update { it.copy(librarySubView = subView) }
    }

    fun setQueueTab(tab: QueueTab) {
        _uiState.update { it.copy(queueTab = tab) }
    }

    fun openQueueSheet() {
        _uiState.update { it.copy(isQueueSheetVisible = true) }
    }

    fun closeQueueSheet() {
        _uiState.update { it.copy(isQueueSheetVisible = false) }
    }

    fun setStatsRange(range: StatsRange) {
        _uiState.update { state ->
            val defaultBar = if (range == StatsRange.SEVEN_DAYS) 6 else 3
            state.copy(statsRange = range, selectedStatBarIndex = defaultBar)
        }
    }

    fun selectStatBar(index: Int) {
        _uiState.update { state ->
            val maxIndex = state.currentListeningStats.bars.lastIndex
            state.copy(selectedStatBarIndex = index.coerceIn(0, maxIndex))
        }
    }

    fun openLyrics(enterStyle: LyricsEnterStyle = LyricsEnterStyle.HORIZONTAL) {
        _uiState.update { state ->
            if (state.currentDestination == AppDestination.LYRICS) {
                state.copy(lyricsEnterStyle = enterStyle, isQueueSheetVisible = false)
            } else {
                state.copy(
                    previousDestination = state.currentDestination,
                    navBackStack = pushBackEntry(state),
                    currentDestination = AppDestination.LYRICS,
                    lyricsEnterStyle = enterStyle,
                    isQueueSheetVisible = false
                )
            }
        }
    }

    fun navigateTo(destination: AppDestination) {
        val isRootTab = destination == AppDestination.HOME ||
            destination == AppDestination.SEARCH ||
            destination == AppDestination.LIBRARY ||
            destination == AppDestination.ME

        _uiState.update { state ->
            if (state.currentDestination == destination) {
                state.copy(isQueueSheetVisible = false)
            } else if (isRootTab) {
                // Switching between root tabs never pushes sibling tabs onto the hierarchical back-stack.
                state.copy(
                    previousDestination = state.currentDestination,
                    navBackStack = emptyList(),
                    currentDestination = destination,
                    isQueueSheetVisible = false
                )
            } else {
                state.copy(
                    previousDestination = state.currentDestination,
                    navBackStack = pushBackEntry(state),
                    currentDestination = destination,
                    lyricsEnterStyle = if (destination == AppDestination.LYRICS) {
                        LyricsEnterStyle.HORIZONTAL
                    } else {
                        state.lyricsEnterStyle
                    },
                    isQueueSheetVisible = false
                )
            }
        }
    }

    fun openPlaylist(
        title: String,
        playlistId: String? = null,
        source: SourceType? = null,
        coverUrl: String? = null,
        overline: String = ""
    ) {
        playlistLoadJob?.cancel()
        playlistLoadMoreJob?.cancel()
        playlistNextOffset = 0
        val isRemote = !playlistId.isNullOrBlank()
        val resolvedSource = source ?: when {
            playlistId?.startsWith("bili_") == true -> SourceType.BILIBILI
            playlistId?.startsWith("qq_") == true -> SourceType.QQMUSIC
            playlistId?.startsWith("netease_") == true -> SourceType.NETEASE
            else -> null
        }
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                navBackStack = pushBackEntry(state),
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistId = playlistId,
                selectedPlaylistTitle = title,
                selectedPlaylistCoverUrl = coverUrl,
                selectedPlaylistOverline = overline,
                selectedPlaylistSource = resolvedSource,
                isLoadingPlaylist = isRemote,
                activePlaylistSongs = emptyList(),
                activePlaylistTotalCount = null,
                hasMorePlaylistTracks = false,
                isLoadingMorePlaylist = false,
                activeArtistAlbums = emptyList(),
                isQueueSheetVisible = false
            )
        }
        if (isRemote && playlistId != null) {
            val fetchSource = resolvedSource ?: when {
                playlistId.startsWith("bili_") -> SourceType.BILIBILI
                playlistId.startsWith("qq_") -> SourceType.QQMUSIC
                else -> SourceType.NETEASE
            }
            playlistLoadJob = scope.launch {
                val page = runCatching {
                    repository.fetchPlaylistTracksPage(fetchSource, playlistId, offset = 0, limit = 50)
                }.getOrDefault(com.oriole.app.backend.core.PlaylistTrackPage())
                val tracks = page.songs
                val resolvedCover = coverUrl?.takeIf { it.isNotBlank() }
                    ?: tracks.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
                if (!resolvedCover.isNullOrBlank()) {
                    withTimeoutOrNull(1200L) {
                        runCatching { coverPreloader?.invoke(resolvedCover, 1024) }
                    }
                }
                _uiState.update { state ->
                    if (state.selectedPlaylistId != playlistId) return@update state
                    playlistNextOffset = page.nextOffset
                    val updatedGroups = if (!resolvedCover.isNullOrBlank()) {
                        state.sourcePlaylistGroups.map { grp ->
                            grp.copy(
                                items = grp.items.map { item ->
                                    if (item.id == playlistId && item.coverUrl.isNullOrBlank()) {
                                        item.copy(coverUrl = resolvedCover)
                                    } else {
                                        item
                                    }
                                }
                            )
                        }
                    } else {
                        state.sourcePlaylistGroups
                    }
                    state.copy(
                        activePlaylistSongs = tracks,
                        activePlaylistTotalCount = page.totalCount,
                        hasMorePlaylistTracks = page.hasMore,
                        isLoadingMorePlaylist = false,
                        selectedPlaylistCoverUrl = resolvedCover ?: state.selectedPlaylistCoverUrl,
                        sourcePlaylistGroups = updatedGroups,
                        isLoadingPlaylist = false
                    )
                }
            }
        }
    }

    /** Continuously loads the next page of tracks when scrolling near the bottom of a remote playlist. */
    fun loadMorePlaylistTracks() {
        val snapshot = _uiState.value
        val playlistId = snapshot.selectedPlaylistId ?: return
        if (playlistId.startsWith("artist:") ||
            playlistId.startsWith("album:") ||
            playlistId.startsWith("local:") ||
            playlistId == FM_PLAYLIST_ID
        ) {
            return
        }
        if (snapshot.isLoadingPlaylist || snapshot.isLoadingMorePlaylist || !snapshot.hasMorePlaylistTracks) {
            return
        }
        if (playlistLoadMoreJob?.isActive == true) return

        val fetchSource = snapshot.selectedPlaylistSource ?: when {
            playlistId.startsWith("bili_") -> SourceType.BILIBILI
            playlistId.startsWith("qq_") -> SourceType.QQMUSIC
            else -> SourceType.NETEASE
        }
        val requestedOffset = playlistNextOffset
        _uiState.update { it.copy(isLoadingMorePlaylist = true) }

        playlistLoadMoreJob = scope.launch {
            val page = runCatching {
                repository.fetchPlaylistTracksPage(
                    source = fetchSource,
                    playlistId = playlistId,
                    offset = requestedOffset,
                    limit = 50
                )
            }.getOrDefault(com.oriole.app.backend.core.PlaylistTrackPage(nextOffset = requestedOffset))

            _uiState.update { state ->
                if (state.selectedPlaylistId != playlistId) return@update state
                val existingIds = state.activePlaylistSongs.map { it.id }.toHashSet()
                val additions = page.songs.filter { existingIds.add(it.id) }
                playlistNextOffset = maxOf(requestedOffset, page.nextOffset)
                val advanced = page.nextOffset > requestedOffset
                state.copy(
                    activePlaylistSongs = state.activePlaylistSongs + additions,
                    activePlaylistTotalCount = page.totalCount ?: state.activePlaylistTotalCount,
                    hasMorePlaylistTracks = page.hasMore && advanced,
                    isLoadingMorePlaylist = false
                )
            }
        }
    }

    /** Opens an in-memory curated song list (e.g., Daily 30, Private FM) in the Playlist detail view. */
    fun openLocalSongList(
        title: String,
        overline: String,
        songs: List<Song>,
        coverUrl: String? = null,
        isPrivateFm: Boolean = false
    ) {
        playlistLoadJob?.cancel()
        playlistLoadMoreJob?.cancel()
        playlistNextOffset = 0
        val localKey = if (isPrivateFm) FM_PLAYLIST_ID else "local:$title"
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                navBackStack = pushBackEntry(state),
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistId = localKey,
                selectedPlaylistTitle = title,
                selectedPlaylistOverline = overline,
                selectedPlaylistSource = null,
                selectedPlaylistCoverUrl = coverUrl
                    ?: songs.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl,
                activePlaylistSongs = songs,
                activePlaylistTotalCount = null,
                hasMorePlaylistTracks = false,
                isLoadingMorePlaylist = false,
                activeArtistAlbums = emptyList(),
                isLoadingPlaylist = false,
                isQueueSheetVisible = false
            )
        }
    }

    /** Resolves real avatar URLs for multi-artist picker sheets. */
    suspend fun resolveArtistAvatars(source: SourceType, artists: List<ArtistRef>): Map<String, String> =
        repository.resolveArtistAvatars(source, artists)

    /** Opens an artist's popular tracks and albums, awaiting real avatar preload before displaying cover. */
    fun openArtist(
        artistId: String,
        artistName: String,
        coverUrl: String? = null,
        source: SourceType? = null
    ) {
        playlistLoadJob?.cancel()
        playlistLoadMoreJob?.cancel()
        playlistNextOffset = 0
        val requestKey = "artist:$artistId"
        val resolvedSource = source ?: when {
            artistId.startsWith("bili_") -> SourceType.BILIBILI
            artistId.startsWith("qq_") -> SourceType.QQMUSIC
            else -> SourceType.NETEASE
        }
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                navBackStack = pushBackEntry(state),
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistId = requestKey,
                selectedPlaylistTitle = artistName,
                selectedPlaylistOverline = "ARTIST",
                selectedPlaylistSource = resolvedSource,
                selectedPlaylistCoverUrl = coverUrl,
                activePlaylistSongs = emptyList(),
                activePlaylistTotalCount = null,
                hasMorePlaylistTracks = false,
                isLoadingMorePlaylist = false,
                activeArtistAlbums = emptyList(),
                isLoadingPlaylist = true,
                isQueueSheetVisible = false
            )
        }
        playlistLoadJob = scope.launch {
            val detail = runCatching {
                repository.fetchArtistDetail(resolvedSource, artistId, artistName)
            }.getOrDefault(ArtistDetailResult())
            val resolvedCover = detail.avatarUrl?.takeIf { it.isNotBlank() }
                ?: coverUrl?.takeIf { it.isNotBlank() }
                ?: detail.songs.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
            if (!resolvedCover.isNullOrBlank()) {
                withTimeoutOrNull(1200L) {
                    runCatching { coverPreloader?.invoke(resolvedCover, 1024) }
                }
            }
            _uiState.update { state ->
                if (state.selectedPlaylistId != requestKey) return@update state
                state.copy(
                    activePlaylistSongs = detail.songs,
                    activeArtistAlbums = detail.albums,
                    selectedPlaylistCoverUrl = resolvedCover ?: state.selectedPlaylistCoverUrl,
                    isLoadingPlaylist = false
                )
            }
        }
    }

    /** Opens an album's tracklist and awaits real cover preload before displaying cover. */
    fun openAlbum(
        albumId: String,
        albumTitle: String,
        coverUrl: String? = null,
        source: SourceType? = null
    ) {
        playlistLoadJob?.cancel()
        playlistLoadMoreJob?.cancel()
        playlistNextOffset = 0
        val requestKey = "album:$albumId"
        val resolvedSource = source ?: when {
            albumId.startsWith("bili_") || albumId.startsWith("BV", ignoreCase = true) -> SourceType.BILIBILI
            albumId.startsWith("qq_") -> SourceType.QQMUSIC
            else -> SourceType.NETEASE
        }
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                navBackStack = pushBackEntry(state),
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistId = requestKey,
                selectedPlaylistTitle = albumTitle,
                selectedPlaylistOverline = "ALBUM",
                selectedPlaylistSource = resolvedSource,
                selectedPlaylistCoverUrl = coverUrl,
                activePlaylistSongs = emptyList(),
                activePlaylistTotalCount = null,
                hasMorePlaylistTracks = false,
                isLoadingMorePlaylist = false,
                activeArtistAlbums = emptyList(),
                isLoadingPlaylist = true,
                isQueueSheetVisible = false
            )
        }
        playlistLoadJob = scope.launch {
            val detail = runCatching {
                repository.fetchAlbumDetail(resolvedSource, albumId, albumTitle)
            }.getOrDefault(AlbumDetailResult())
            val resolvedCover = detail.coverUrl?.takeIf { it.isNotBlank() }
                ?: coverUrl?.takeIf { it.isNotBlank() }
                ?: detail.songs.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
            if (!resolvedCover.isNullOrBlank()) {
                withTimeoutOrNull(1200L) {
                    runCatching { coverPreloader?.invoke(resolvedCover, 1024) }
                }
            }
            _uiState.update { state ->
                if (state.selectedPlaylistId != requestKey) return@update state
                state.copy(
                    activePlaylistSongs = detail.songs,
                    selectedPlaylistCoverUrl = resolvedCover ?: state.selectedPlaylistCoverUrl,
                    isLoadingPlaylist = false
                )
            }
        }
    }

    fun navigateBack() {
        _uiState.update { state ->
            if (state.isQueueSheetVisible) {
                return@update state.copy(isQueueSheetVisible = false)
            }
            when (state.currentDestination) {
                AppDestination.LYRICS -> {
                    val remaining = if (state.navBackStack.lastOrNull()?.destination == AppDestination.NOW_PLAYING) {
                        state.navBackStack.dropLast(1)
                    } else {
                        state.navBackStack
                    }
                    state.copy(
                        currentDestination = AppDestination.NOW_PLAYING,
                        previousDestination = remaining.lastOrNull()?.destination ?: AppDestination.HOME,
                        navBackStack = remaining
                    )
                }
                AppDestination.NOW_PLAYING -> {
                    val entry = state.navBackStack.lastOrNull()
                    if (entry != null) {
                        val remaining = state.navBackStack.dropLast(1)
                        state.copy(
                            currentDestination = entry.destination,
                            previousDestination = remaining.lastOrNull()?.destination ?: AppDestination.HOME,
                            navBackStack = remaining,
                            librarySubView = entry.librarySubView,
                            selectedPlaylistId = entry.selectedPlaylistId,
                            selectedPlaylistTitle = entry.selectedPlaylistTitle,
                            selectedPlaylistCoverUrl = entry.selectedPlaylistCoverUrl,
                            selectedPlaylistOverline = entry.selectedPlaylistOverline,
                            activePlaylistSongs = entry.activePlaylistSongs,
                            activePlaylistTotalCount = null,
                            hasMorePlaylistTracks = false,
                            isLoadingMorePlaylist = false,
                            isLoadingPlaylist = false
                        )
                    } else {
                        val prev = state.previousDestination
                        val target = if (prev == AppDestination.NOW_PLAYING || prev == AppDestination.LYRICS) {
                            AppDestination.HOME
                        } else {
                            prev
                        }
                        state.copy(
                            currentDestination = target,
                            previousDestination = AppDestination.HOME,
                            navBackStack = emptyList()
                        )
                    }
                }
                AppDestination.SETTINGS -> {
                    val remaining = if (state.navBackStack.lastOrNull()?.destination == AppDestination.ME) {
                        state.navBackStack.dropLast(1)
                    } else {
                        emptyList()
                    }
                    state.copy(
                        currentDestination = AppDestination.ME,
                        previousDestination = AppDestination.HOME,
                        navBackStack = remaining
                    )
                }
                AppDestination.PLAYLIST -> {
                    playlistLoadMoreJob?.cancel()
                    val entry = state.navBackStack.lastOrNull()
                    if (entry != null) {
                        val remaining = state.navBackStack.dropLast(1)
                        state.copy(
                            currentDestination = entry.destination,
                            previousDestination = remaining.lastOrNull()?.destination ?: AppDestination.HOME,
                            navBackStack = remaining,
                            librarySubView = entry.librarySubView,
                            selectedPlaylistId = entry.selectedPlaylistId,
                            selectedPlaylistTitle = entry.selectedPlaylistTitle,
                            selectedPlaylistCoverUrl = entry.selectedPlaylistCoverUrl,
                            selectedPlaylistOverline = entry.selectedPlaylistOverline,
                            activePlaylistSongs = entry.activePlaylistSongs,
                            activePlaylistTotalCount = null,
                            hasMorePlaylistTracks = false,
                            isLoadingMorePlaylist = false,
                            isLoadingPlaylist = false
                        )
                    } else {
                        val prev = state.previousDestination
                        val target = if (prev in setOf(
                                AppDestination.HOME,
                                AppDestination.SEARCH,
                                AppDestination.LIBRARY,
                                AppDestination.ME
                            )
                        ) {
                            prev
                        } else {
                            AppDestination.HOME
                        }
                        state.copy(
                            currentDestination = target,
                            previousDestination = AppDestination.HOME,
                            navBackStack = emptyList()
                        )
                    }
                }
                AppDestination.LIBRARY -> {
                    if (state.librarySubView != null) {
                        state.copy(librarySubView = null)
                    } else {
                        state.copy(
                            currentDestination = AppDestination.HOME,
                            previousDestination = AppDestination.HOME,
                            navBackStack = emptyList()
                        )
                    }
                }
                AppDestination.SEARCH,
                AppDestination.ME -> {
                    state.copy(
                        currentDestination = AppDestination.HOME,
                        previousDestination = AppDestination.HOME,
                        navBackStack = emptyList()
                    )
                }
                AppDestination.HOME -> state
            }
        }
    }

    private fun pushBackEntry(state: PlayerUiState): List<NavEntry> {
        val entry = NavEntry(
            destination = state.currentDestination,
            librarySubView = state.librarySubView,
            selectedPlaylistId = state.selectedPlaylistId,
            selectedPlaylistTitle = state.selectedPlaylistTitle,
            selectedPlaylistCoverUrl = state.selectedPlaylistCoverUrl,
            selectedPlaylistOverline = state.selectedPlaylistOverline,
            activePlaylistSongs = state.activePlaylistSongs
        )
        val last = state.navBackStack.lastOrNull()
        val next = if (last != null &&
            last.destination == entry.destination &&
            last.librarySubView == entry.librarySubView &&
            last.selectedPlaylistId == entry.selectedPlaylistId &&
            last.selectedPlaylistTitle == entry.selectedPlaylistTitle
        ) {
            state.navBackStack
        } else {
            state.navBackStack + entry
        }
        return if (next.size > 24) next.takeLast(24) else next
    }

    // ---------- NetEase Cloud Music Server & Session Management ----------

    fun setNetEaseConnectionMode(mode: NetEaseConnectionMode) {
        qrPollingJob?.cancel()
        netEaseClient?.connectionMode = mode
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    connectionMode = mode,
                    qrState = null,
                    lastError = null,
                    statusMessage = if (mode == NetEaseConnectionMode.DIRECT) {
                        "Direct PC · interfacepc.music.163.com"
                    } else {
                        "Server · ${state.netEaseSession.serverUrl}"
                    }
                )
            )
        }
        val current = preferencesStore.loadSession()
        preferencesStore.saveSession(current.copy(connectionMode = mode))
    }

    fun updateNetEaseServerUrl(url: String) {
        val normalized = NetEaseApiClient.normalizeBaseUrl(url)
        netEaseClient?.baseUrl = normalized
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    serverUrl = normalized,
                    lastError = null
                )
            )
        }
        val current = preferencesStore.loadSession()
        preferencesStore.saveSession(current.copy(netEaseBaseUrl = normalized))
    }

    fun startNetEaseQrLogin() {
        val client = netEaseClient ?: return
        qrPollingJob?.cancel()
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Generating PC QR code…"
                )
            )
        }

        qrPollingJob = scope.launch {
            val key = client.fetchQrKey()
            val qr = if (key != null) client.createQr(key) else null
            if (key == null || qr == null) {
                val targetDesc = if (client.connectionMode == NetEaseConnectionMode.DIRECT) {
                    "music.163.com"
                } else {
                    client.baseUrl
                }
                val errorText = client.lastError ?: "Unable to reach NetEase server at $targetDesc"
                _uiState.update { state ->
                    state.copy(
                        netEaseSession = state.netEaseSession.copy(
                            isLoading = false,
                            lastError = errorText
                        )
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    netEaseSession = state.netEaseSession.copy(
                        isLoading = false,
                        qrState = NetEaseQrState(
                            key = key,
                            qrUrl = qr.qrUrl,
                            qrImageBase64 = qr.qrImageBase64,
                            status = QrLoginStatus.WAITING,
                            statusText = "Waiting for scan"
                        ),
                        statusMessage = "Scan with NetEase Cloud Music"
                    )
                )
            }

            while (isActive) {
                delay(2_000L)
                val check = client.checkQrStatus(key)
                when (check.status) {
                    QrLoginStatus.WAITING -> {
                        updateQrStatus(QrLoginStatus.WAITING, "Waiting for scan")
                    }
                    QrLoginStatus.CONFIRMING -> {
                        updateQrStatus(QrLoginStatus.CONFIRMING, "Scanned, confirm on phone")
                    }
                    QrLoginStatus.EXPIRED -> {
                        updateQrStatus(QrLoginStatus.EXPIRED, "Expired — Tap to refresh")
                        break
                    }
                    QrLoginStatus.AUTHORIZED -> {
                        val mergedCookie = NetEaseApiClient.mergeCookies(
                            existingCookie = client.cookie,
                            setCookies = emptyList(),
                            bodyCookie = check.cookie
                        )
                        val musicU = NetEaseApiClient.extractMusicU(mergedCookie)
                        if (musicU.isNullOrBlank()) {
                            val keys = NetEaseApiClient.parseCookieMap(mergedCookie).keys.joinToString(", ")
                            _uiState.update { state ->
                                state.copy(
                                    netEaseSession = state.netEaseSession.copy(
                                        isConnected = false,
                                        isLoading = false,
                                        lastError = "QR authorized, but NetEase returned no MUSIC_U (keys: ${keys.ifEmpty { "none" }})"
                                    )
                                )
                            }
                            break
                        }
                        client.cookie = mergedCookie
                        updateQrStatus(QrLoginStatus.CONFIRMING, "Verifying PC session…")
                        var account = client.fetchLoginStatus()
                        if (account == null || account.userId <= 0L) {
                            delay(400L)
                            account = client.fetchLoginStatus()
                        }
                        if (account != null && account.userId > 0L) {
                            completeNetEaseSignIn(client.baseUrl, mergedCookie, account)
                        } else {
                            client.cookie = ""
                            _uiState.update { state ->
                                state.copy(
                                    netEaseSession = state.netEaseSession.copy(
                                        isConnected = false,
                                        isLoading = false,
                                        lastError = "QR authorized, but account verification failed (${client.lastError ?: "empty account response"})"
                                    )
                                )
                            }
                        }
                        break
                    }
                    QrLoginStatus.UNKNOWN -> Unit
                }
            }
        }
    }

    fun cancelNetEaseQrPolling() {
        qrPollingJob?.cancel()
        qrPollingJob = null
    }

    fun connectNetEaseCookie(cookie: String) {
        val client = netEaseClient ?: return
        val normalizedCookie = NetEaseApiClient.normalizeCookieString(cookie)
        if (NetEaseApiClient.extractMusicU(normalizedCookie).isNullOrBlank()) {
            _uiState.update { state ->
                state.copy(
                    netEaseSession = state.netEaseSession.copy(
                        isConnected = false,
                        lastError = "Please paste a valid MUSIC_U cookie"
                    )
                )
            }
            return
        }
        qrPollingJob?.cancel()
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Verifying PC session…"
                )
            )
        }
        scope.launch {
            client.cookie = normalizedCookie
            val account = client.fetchLoginStatus()
            if (account != null && account.userId > 0L) {
                completeNetEaseSignIn(client.baseUrl, normalizedCookie, account)
            } else {
                client.cookie = ""
                val targetDesc = if (client.connectionMode == NetEaseConnectionMode.DIRECT) {
                    "interfacepc.music.163.com"
                } else {
                    client.baseUrl
                }
                val errorText = client.lastError ?: "Invalid cookie or unreachable server at $targetDesc"
                _uiState.update { state ->
                    state.copy(
                        netEaseSession = state.netEaseSession.copy(
                            isConnected = false,
                            isLoading = false,
                            lastError = errorText
                        )
                    )
                }
            }
        }
    }

    fun syncNetEaseData() {
        val client = netEaseClient ?: return
        if (client.connectionMode == NetEaseConnectionMode.CUSTOM_SERVER && client.baseUrl.isBlank()) return
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    isLoading = true,
                    lastError = null
                )
            )
        }
        scope.launch {
            val uid = _uiState.value.netEaseSession.account?.userId ?: 0L
            val feed = runCatching { repository.fetchHomeFeed() }.getOrNull()
            val groups = if (uid > 0L) {
                runCatching { repository.fetchUserPlaylistsForSource(SourceType.NETEASE, uid) }.getOrNull()
            } else {
                null
            }
            _uiState.update { state ->
                val mergedGroups = if (groups != null) {
                    sortPlaylistGroups(
                        state.sourcePlaylistGroups.filterNot { it.source == SourceType.NETEASE } + groups,
                        state.sourceOrder
                    )
                } else {
                    state.sourcePlaylistGroups
                }
                state.copy(
                    homeCloudTopCards = feed?.topCards?.ifEmpty { state.homeCloudTopCards }
                        ?: state.homeCloudTopCards,
                    homeRecommendedSongs = feed?.recommendedSongs?.ifEmpty { state.homeRecommendedSongs }
                        ?: state.homeRecommendedSongs,
                    homeDailySongs = feed?.dailySongs?.ifEmpty { state.homeDailySongs }
                        ?: state.homeDailySongs,
                    homeFmSongs = feed?.fmSongs?.ifEmpty { state.homeFmSongs }
                        ?: state.homeFmSongs,
                    homeRadarPlaylists = feed?.radarPlaylists?.ifEmpty { state.homeRadarPlaylists }
                        ?: state.homeRadarPlaylists,
                    homeRecommendedPlaylists = feed?.recommendedPlaylists?.ifEmpty { state.homeRecommendedPlaylists }
                        ?: state.homeRecommendedPlaylists,
                    sourcePlaylistGroups = mergedGroups,
                    netEaseSession = state.netEaseSession.copy(
                        isLoading = false,
                        statusMessage = if (state.netEaseSession.isConnected) {
                            "Synced with NetEase Cloud"
                        } else {
                            state.netEaseSession.statusMessage
                        }
                    )
                )
            }
        }
    }

    fun signOutNetEase() {
        qrPollingJob?.cancel()
        netEaseClient?.cookie = ""
        repository.clearCaches()
        preferencesStore.clearAuthCookie()
        _uiState.update { state ->
            state.copy(
                sourcePlaylistGroups = state.sourcePlaylistGroups.filterNot { it.source == SourceType.NETEASE },
                netEaseSession = NetEaseSessionState(
                    connectionMode = state.netEaseSession.connectionMode,
                    serverUrl = state.netEaseSession.serverUrl,
                    isConnected = false,
                    account = null,
                    qrState = null,
                    statusMessage = "Signed out"
                )
            )
        }
        refreshCloudFeed()
    }

    private fun updateQrStatus(status: QrLoginStatus, text: String) {
        _uiState.update { state ->
            val currentQr = state.netEaseSession.qrState ?: return@update state
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    qrState = currentQr.copy(status = status, statusText = text),
                    statusMessage = text
                )
            )
        }
    }

    private fun completeNetEaseSignIn(
        baseUrl: String,
        cookie: String,
        account: NetEaseAccount
    ) {
        val mode = netEaseClient?.connectionMode ?: _uiState.value.netEaseSession.connectionMode
        val existingSession = preferencesStore.loadSession()
        preferencesStore.saveSession(
            existingSession.copy(
                connectionMode = mode,
                netEaseBaseUrl = baseUrl,
                netEaseCookie = cookie,
                userId = account.userId,
                nickname = account.nickname,
                avatarUrl = account.avatarUrl,
                vipType = account.vipType
            )
        )
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    connectionMode = mode,
                    serverUrl = baseUrl,
                    isConnected = true,
                    isLoading = false,
                    account = account,
                    qrState = state.netEaseSession.qrState?.copy(
                        status = QrLoginStatus.AUTHORIZED,
                        statusText = "Signed in as ${account.nickname}"
                    ),
                    statusMessage = "Signed in as ${account.nickname}",
                    lastError = null
                )
            )
        }
        syncNetEaseData()
    }

    // ---------- Bilibili Session & Favorites Management ----------

    fun startBiliQrLogin() {
        val client = biliClient ?: return
        biliQrPollingJob?.cancel()
        _uiState.update { state ->
            state.copy(
                biliSession = state.biliSession.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Generating Bilibili QR…"
                )
            )
        }

        biliQrPollingJob = scope.launch {
            val qr = client.generateQr()
            if (qr == null) {
                val errorText = client.lastError ?: "Unable to reach passport.bilibili.com"
                _uiState.update { state ->
                    state.copy(
                        biliSession = state.biliSession.copy(
                            isLoading = false,
                            lastError = errorText
                        )
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    biliSession = state.biliSession.copy(
                        isLoading = false,
                        qrState = BiliQrState(
                            key = qr.key,
                            qrUrl = qr.qrUrl,
                            status = QrLoginStatus.WAITING,
                            statusText = "Waiting for scan"
                        ),
                        statusMessage = "Scan with Bilibili"
                    )
                )
            }

            while (isActive) {
                delay(2_000L)
                val check = client.pollQr(qr.key)
                when (check.status) {
                    QrLoginStatus.WAITING -> updateBiliQrStatus(QrLoginStatus.WAITING, "Waiting for scan")
                    QrLoginStatus.CONFIRMING -> updateBiliQrStatus(QrLoginStatus.CONFIRMING, "Scanned, confirm on phone")
                    QrLoginStatus.EXPIRED -> {
                        updateBiliQrStatus(QrLoginStatus.EXPIRED, "Expired — Tap to refresh")
                        break
                    }
                    QrLoginStatus.AUTHORIZED -> {
                        val mergedCookie = NetEaseApiClient.mergeCookies(
                            existingCookie = client.cookie,
                            setCookies = emptyList(),
                            bodyCookie = check.cookie
                        )
                        val sessData = BiliApiClient.extractSessData(mergedCookie)
                        if (sessData.isNullOrBlank()) {
                            _uiState.update { state ->
                                state.copy(
                                    biliSession = state.biliSession.copy(
                                        isConnected = false,
                                        isLoading = false,
                                        lastError = "QR authorized, but Bilibili returned no SESSDATA"
                                    )
                                )
                            }
                            break
                        }
                        client.cookie = mergedCookie
                        updateBiliQrStatus(QrLoginStatus.CONFIRMING, "Verifying Bilibili session…")
                        var account = client.fetchLoginAccount()
                        if (account == null || account.mid <= 0L) {
                            delay(400L)
                            account = client.fetchLoginAccount()
                        }
                        if (account != null && account.mid > 0L) {
                            completeBiliSignIn(mergedCookie, account)
                        } else {
                            client.cookie = ""
                            _uiState.update { state ->
                                state.copy(
                                    biliSession = state.biliSession.copy(
                                        isConnected = false,
                                        isLoading = false,
                                        lastError = "QR authorized, but account verification failed (${client.lastError ?: "empty response"})"
                                    )
                                )
                            }
                        }
                        break
                    }
                    QrLoginStatus.UNKNOWN -> Unit
                }
            }
        }
    }

    fun cancelBiliQrPolling() {
        biliQrPollingJob?.cancel()
        biliQrPollingJob = null
    }

    fun connectBiliCookie(cookie: String) {
        val client = biliClient ?: return
        val normalizedCookie = NetEaseApiClient.normalizeCookieString(cookie)
        if (BiliApiClient.extractSessData(normalizedCookie).isNullOrBlank()) {
            _uiState.update { state ->
                state.copy(
                    biliSession = state.biliSession.copy(
                        isConnected = false,
                        lastError = "Please paste a valid SESSDATA cookie"
                    )
                )
            }
            return
        }
        biliQrPollingJob?.cancel()
        _uiState.update { state ->
            state.copy(
                biliSession = state.biliSession.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Verifying Bilibili session…"
                )
            )
        }
        scope.launch {
            client.cookie = normalizedCookie
            val account = client.fetchLoginAccount()
            if (account != null && account.mid > 0L) {
                completeBiliSignIn(normalizedCookie, account)
            } else {
                client.cookie = ""
                val errorText = client.lastError ?: "Invalid SESSDATA cookie or unreachable Bilibili API"
                _uiState.update { state ->
                    state.copy(
                        biliSession = state.biliSession.copy(
                            isConnected = false,
                            isLoading = false,
                            lastError = errorText
                        )
                    )
                }
            }
        }
    }

    fun syncBiliData() {
        val client = biliClient ?: return
        _uiState.update { state ->
            state.copy(
                biliSession = state.biliSession.copy(
                    isLoading = true,
                    lastError = null
                )
            )
        }
        scope.launch {
            val mid = _uiState.value.biliSession.account?.mid ?: 0L
            val groups = if (mid > 0L) {
                runCatching { repository.fetchUserPlaylistsForSource(SourceType.BILIBILI, mid) }.getOrNull()
            } else {
                null
            }
            _uiState.update { state ->
                val mergedGroups = if (groups != null) {
                    sortPlaylistGroups(
                        state.sourcePlaylistGroups.filterNot { it.source == SourceType.BILIBILI } + groups,
                        state.sourceOrder
                    )
                } else {
                    state.sourcePlaylistGroups
                }
                state.copy(
                    sourcePlaylistGroups = mergedGroups,
                    biliSession = state.biliSession.copy(
                        isLoading = false,
                        statusMessage = if (state.biliSession.isConnected) {
                            "Synced Bilibili favorites"
                        } else {
                            state.biliSession.statusMessage
                        }
                    )
                )
            }
        }
    }

    fun disconnectBili() {
        biliQrPollingJob?.cancel()
        biliClient?.cookie = ""
        repository.clearCaches()
        preferencesStore.clearBiliCookie()
        _uiState.update { state ->
            state.copy(
                sourcePlaylistGroups = state.sourcePlaylistGroups.filterNot { it.source == SourceType.BILIBILI },
                biliSession = BiliSessionState(
                    isConnected = false,
                    account = null,
                    qrState = null,
                    statusMessage = "Signed out"
                )
            )
        }
        refreshCloudFeed()
    }

    private fun updateBiliQrStatus(status: QrLoginStatus, text: String) {
        _uiState.update { state ->
            val currentQr = state.biliSession.qrState ?: return@update state
            state.copy(
                biliSession = state.biliSession.copy(
                    qrState = currentQr.copy(status = status, statusText = text),
                    statusMessage = text
                )
            )
        }
    }

    private fun completeBiliSignIn(
        cookie: String,
        account: BiliAccount
    ) {
        val existingSession = preferencesStore.loadSession()
        preferencesStore.saveSession(
            existingSession.copy(
                biliCookie = cookie,
                biliMid = account.mid,
                biliUname = account.uname,
                biliAvatarUrl = account.faceUrl,
                biliVipType = account.vipType
            )
        )
        _uiState.update { state ->
            state.copy(
                biliSession = state.biliSession.copy(
                    isConnected = true,
                    isLoading = false,
                    account = account,
                    qrState = state.biliSession.qrState?.copy(
                        status = QrLoginStatus.AUTHORIZED,
                        statusText = "Signed in as ${account.uname}"
                    ),
                    statusMessage = "Signed in as ${account.uname}",
                    lastError = null
                )
            )
        }
        syncBiliData()
    }

    // ---------- QQ Music Connection & QR Auth ----------

    fun setQqConnectionMode(mode: QqMusicConnectionMode) {
        qqClient?.connectionMode = mode
        val existing = preferencesStore.loadSession()
        preferencesStore.saveSession(existing.copy(qqConnectionMode = mode))
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    connectionMode = mode,
                    qrChannel = if (mode == QqMusicConnectionMode.DIRECT &&
                        state.qqSession.qrChannel == QqMusicQrChannel.QQMUSIC
                    ) {
                        QqMusicQrChannel.QQ
                    } else {
                        state.qqSession.qrChannel
                    },
                    lastError = null
                )
            )
        }
    }

    fun updateQqServerUrl(url: String) {
        val normalized = QqMusicApiClient.normalizeBaseUrl(url)
        qqClient?.baseUrl = normalized
        val existing = preferencesStore.loadSession()
        preferencesStore.saveSession(existing.copy(qqBaseUrl = normalized))
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    serverUrl = normalized,
                    lastError = null
                )
            )
        }
    }

    fun setQqQrChannel(channel: QqMusicQrChannel) {
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    qrChannel = channel,
                    lastError = null
                )
            )
        }
    }

    fun startQqQrLogin(channel: QqMusicQrChannel = _uiState.value.qqSession.qrChannel) {
        val client = qqClient ?: return
        qqQrPollingJob?.cancel()
        val effectiveChannel = if (client.connectionMode == QqMusicConnectionMode.DIRECT &&
            channel == QqMusicQrChannel.QQMUSIC
        ) {
            QqMusicQrChannel.QQ
        } else {
            channel
        }
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    qrChannel = effectiveChannel,
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Generating QQ Music QR code…"
                )
            )
        }

        qqQrPollingJob = scope.launch {
            val qrState = client.createQrSession(effectiveChannel)
            if (qrState == null) {
                _uiState.update { state ->
                    state.copy(
                        qqSession = state.qqSession.copy(
                            isLoading = false,
                            lastError = client.lastError ?: "Failed to create QQ Music QR code"
                        )
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    qqSession = state.qqSession.copy(
                        isLoading = false,
                        qrState = qrState,
                        statusMessage = qrState.statusText,
                        lastError = null
                    )
                )
            }

            repeat(90) {
                delay(2_000L)
                val check = client.pollQrStatus(qrState.key, effectiveChannel)
                when (check.status) {
                    QrLoginStatus.WAITING -> updateQqQrStatus(QrLoginStatus.WAITING, check.message)
                    QrLoginStatus.CONFIRMING -> updateQqQrStatus(QrLoginStatus.CONFIRMING, check.message)
                    QrLoginStatus.EXPIRED -> {
                        updateQqQrStatus(QrLoginStatus.EXPIRED, check.message)
                        return@launch
                    }
                    QrLoginStatus.AUTHORIZED -> {
                        val savedCookie = check.cookie ?: client.cookie
                        if (!QqMusicApiClient.hasValidAuth(savedCookie, client.connectionMode)) {
                            updateQqQrStatus(QrLoginStatus.EXPIRED, "Missing QQ Music credentials")
                            return@launch
                        }
                        client.cookie = savedCookie
                        val account = client.fetchLoginAccount()
                        if (account == null || account.userId.isBlank()) {
                            updateQqQrStatus(QrLoginStatus.EXPIRED, "Failed to verify QQ Music account")
                            return@launch
                        }
                        completeQqSignIn(savedCookie, account)
                        return@launch
                    }
                    QrLoginStatus.UNKNOWN -> Unit
                }
            }
            updateQqQrStatus(QrLoginStatus.EXPIRED, "QR code timed out · Tap Refresh")
        }
    }

    fun cancelQqQrPolling() {
        val currentKey = _uiState.value.qqSession.qrState?.key.orEmpty()
        qqQrPollingJob?.cancel()
        qqQrPollingJob = null
        if (currentKey.isNotBlank() && qqClient != null) {
            scope.launch { qqClient.cancelQrSession(currentKey) }
        }
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    isLoading = false,
                    qrState = null
                )
            )
        }
    }

    fun connectQqWithCookie(rawCookie: String) {
        val client = qqClient ?: return
        val trimmed = rawCookie.trim()
        if (!QqMusicApiClient.hasValidAuth(trimmed, client.connectionMode)) {
            _uiState.update { state ->
                state.copy(
                    qqSession = state.qqSession.copy(
                        lastError = if (client.connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
                            "Cookie must contain a valid qqmusic_session token"
                        } else {
                            "Cookie must contain uin and qm_keyst / qqmusic_key"
                        }
                    )
                )
            }
            return
        }
        qqQrPollingJob?.cancel()
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Verifying QQ Music session…"
                )
            )
        }
        scope.launch {
            val normalizedCookie = if (client.connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
                val token = QqMusicApiClient.extractSessionToken(trimmed).orEmpty()
                "qqmusic_session=$token"
            } else {
                val cred = QqMusicApiClient.extractAuthCredential(trimmed)
                if (cred != null) QqMusicApiClient.buildCredentialCookie(cred) else trimmed
            }
            client.cookie = normalizedCookie
            val account = client.fetchLoginAccount()
            if (account != null && account.userId.isNotBlank()) {
                completeQqSignIn(normalizedCookie, account)
            } else {
                client.cookie = ""
                _uiState.update { state ->
                    state.copy(
                        qqSession = state.qqSession.copy(
                            isConnected = false,
                            isLoading = false,
                            lastError = client.lastError ?: "Invalid or expired QQ Music cookie"
                        )
                    )
                }
            }
        }
    }

    fun syncQqData() {
        val client = qqClient ?: return
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    isLoading = true,
                    lastError = null
                )
            )
        }
        scope.launch {
            val uid = _uiState.value.qqSession.account?.numericUserId ?: 0L
            val groups = if (uid > 0L) {
                runCatching { repository.fetchUserPlaylistsForSource(SourceType.QQMUSIC, uid) }.getOrNull()
            } else {
                null
            }
            _uiState.update { state ->
                val mergedGroups = if (groups != null) {
                    sortPlaylistGroups(
                        state.sourcePlaylistGroups.filterNot { it.source == SourceType.QQMUSIC } + groups,
                        state.sourceOrder
                    )
                } else {
                    state.sourcePlaylistGroups
                }
                state.copy(
                    sourcePlaylistGroups = mergedGroups,
                    qqSession = state.qqSession.copy(
                        isLoading = false,
                        statusMessage = if (state.qqSession.isConnected) {
                            "Synced QQ Music playlists"
                        } else {
                            state.qqSession.statusMessage
                        }
                    )
                )
            }
        }
    }

    fun refreshQqData() {
        syncQqData()
        refreshCloudFeed()
    }

    fun disconnectQq() {
        qqQrPollingJob?.cancel()
        val client = qqClient
        if (client != null) {
            scope.launch { client.logout() }
        }
        repository.clearCaches()
        preferencesStore.clearQqCookie()
        _uiState.update { state ->
            state.copy(
                sourcePlaylistGroups = state.sourcePlaylistGroups.filterNot { it.source == SourceType.QQMUSIC },
                qqSession = QqMusicSessionState(
                    connectionMode = state.qqSession.connectionMode,
                    serverUrl = state.qqSession.serverUrl,
                    qrChannel = state.qqSession.qrChannel,
                    isConnected = false,
                    account = null,
                    qrState = null,
                    statusMessage = "Signed out"
                )
            )
        }
        refreshCloudFeed()
    }

    private fun updateQqQrStatus(status: QrLoginStatus, text: String) {
        _uiState.update { state ->
            val currentQr = state.qqSession.qrState ?: return@update state
            state.copy(
                qqSession = state.qqSession.copy(
                    qrState = currentQr.copy(status = status, statusText = text),
                    statusMessage = text
                )
            )
        }
    }

    private fun completeQqSignIn(
        cookie: String,
        account: QqMusicAccount
    ) {
        val client = qqClient
        val existingSession = preferencesStore.loadSession()
        preferencesStore.saveSession(
            existingSession.copy(
                qqConnectionMode = client?.connectionMode ?: existingSession.qqConnectionMode,
                qqBaseUrl = client?.baseUrl ?: existingSession.qqBaseUrl,
                qqCookie = cookie,
                qqDeviceJson = client?.currentDeviceJson ?: existingSession.qqDeviceJson,
                qqUserId = account.userId,
                qqNickname = account.nickname,
                qqAvatarUrl = account.avatarUrl,
                qqIsVip = account.isVip,
                qqVipLevel = account.vipLevel
            )
        )
        _uiState.update { state ->
            state.copy(
                qqSession = state.qqSession.copy(
                    isConnected = true,
                    isLoading = false,
                    account = account,
                    qrState = state.qqSession.qrState?.copy(
                        status = QrLoginStatus.AUTHORIZED,
                        statusText = "Signed in as ${account.nickname}"
                    ),
                    statusMessage = "Signed in as ${account.nickname}",
                    lastError = null
                )
            )
        }
        syncQqData()
        refreshCloudFeed()
    }

    // ---------- Settings, Localization, Cache & BetterLyrics Controls ----------

    fun setQualityPreference(preference: QualityPreference) {
        updateSettings { copy(preferredQuality = preference) }
    }

    fun setThemePreference(preference: ThemePreference) {
        updateSettings { copy(themePreference = preference) }
    }

    fun setAnimationSpeedPreset(preset: AnimationSpeedPreset) {
        updateSettings { copy(animationSpeedPreset = preset) }
    }

    fun setCustomAnimationSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.3f, 2.5f)
        updateSettings {
            copy(
                animationSpeedPreset = AnimationSpeedPreset.CUSTOM,
                customAnimationSpeed = clamped
            )
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        updateSettings { copy(appLanguage = language) }
    }

    fun setAppFont(name: String, path: String) {
        updateSettings { copy(selectedFontName = name, selectedFontPath = path) }
    }

    fun setEqEnabled(enabled: Boolean) {
        updateSettings { copy(eqEnabled = enabled) }
    }

    fun setEqBand(bandIndex: Int, db: Float) {
        if (bandIndex !in 0 until 10) return
        val clamped = db.coerceIn(-12f, 12f)
        updateSettings {
            val mutable = List(10) { idx -> eqBandsDb.getOrElse(idx) { 0f } }.toMutableList()
            mutable[bandIndex] = clamped
            copy(eqBandsDb = mutable, eqPresetName = "Custom")
        }
    }

    fun applyEqPreset(name: String, bands: List<Float>) {
        val normalized = List(10) { idx -> bands.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        updateSettings {
            copy(
                eqPresetName = name,
                eqBandsDb = normalized
            )
        }
    }

    fun setReplayGainTargetLufs(lufs: Float) {
        updateSettings { copy(replayGainTargetLufs = lufs.coerceIn(-24f, -10f)) }
    }

    fun setReplayGainToleranceLufs(tolerance: Float) {
        updateSettings { copy(replayGainToleranceLufs = tolerance.coerceIn(0.5f, 6f)) }
    }

    private fun syncAudioEffectsToEngine(settings: AppSettings) {
        audioEngine.applyAudioEffects(
            eqEnabled = settings.eqEnabled,
            eqBandsDb = settings.eqBandsDb,
            replayGainEnabled = settings.replayGain,
            targetLufs = settings.replayGainTargetLufs,
            toleranceLufs = settings.replayGainToleranceLufs
        )
    }

    fun setMaxCacheMB(limitMb: Int) {
        val clamped = limitMb.coerceIn(128, 8192)
        val remainingBytes = diskCacheManager.enforceLimit(clamped * 1024L * 1024L)
        val remainingMb = (remainingBytes / (1024L * 1024L)).toInt()
        _uiState.update { it.copy(cacheBytes = remainingBytes) }
        updateSettings { copy(maxCacheMB = clamped, cacheMB = remainingMb) }
    }

    fun refreshDiskCacheUsage() {
        updateCacheBytes(diskCacheManager.measureCacheBytes())
    }

    private fun updateCacheBytes(bytes: Long) {
        val mb = (bytes / (1024L * 1024L)).toInt()
        _uiState.update { state ->
            state.copy(
                cacheBytes = bytes,
                settings = state.settings.copy(cacheMB = mb)
            )
        }
    }

    fun toggleInlineTranslation() {
        updateSettings {
            val next = !inlineTranslation
            copy(
                inlineTranslation = next,
                lyricsMotion = lyricsMotion.copy(inlineTranslation = next)
            )
        }
    }

    fun updateLyricsMotion(transform: LyricsMotionSettings.() -> LyricsMotionSettings) {
        updateSettings {
            val nextMotion = lyricsMotion.transform()
            copy(
                lyricsMotion = nextMotion,
                inlineTranslation = nextMotion.inlineTranslation,
                wordByWordLyrics = nextMotion.wordByWordFill,
                lyricDepthBlur = nextMotion.blurLevel != LyricBlurLevel.OFF
            )
        }
    }

    fun clearAudioCache() {
        repository.clearCaches()
        val remaining = diskCacheManager.clearAll()
        AppLogger.i("Cache", "Cleared audio & cover cache (remaining=$remaining bytes)")
        _uiState.update {
            it.copy(
                cacheBytes = remaining,
                downloadedPlaylistIds = emptySet()
            )
        }
        updateSettings { copy(cacheMB = 0) }
    }

    fun updateSettings(transform: AppSettings.() -> AppSettings) {
        var latest: AppSettings? = null
        _uiState.update { state ->
            val prev = state.settings
            val updated = prev.transform()
            val motionChanged = updated.lyricsMotion != prev.lyricsMotion
            val legacyFlagsChanged = updated.inlineTranslation != prev.inlineTranslation ||
                updated.wordByWordLyrics != prev.wordByWordLyrics ||
                updated.lyricDepthBlur != prev.lyricDepthBlur

            val reconciled = if (motionChanged && !legacyFlagsChanged) {
                val m = updated.lyricsMotion
                updated.copy(
                    inlineTranslation = m.inlineTranslation,
                    wordByWordLyrics = m.wordByWordFill,
                    lyricDepthBlur = m.blurLevel != LyricBlurLevel.OFF
                )
            } else {
                val syncedMotion = updated.lyricsMotion.copy(
                    inlineTranslation = updated.inlineTranslation,
                    wordByWordFill = updated.wordByWordLyrics,
                    blurLevel = if (!updated.lyricDepthBlur) {
                        LyricBlurLevel.OFF
                    } else if (updated.lyricsMotion.blurLevel == LyricBlurLevel.OFF) {
                        LyricBlurLevel.MEDIUM
                    } else {
                        updated.lyricsMotion.blurLevel
                    }
                )
                updated.copy(lyricsMotion = syncedMotion)
            }
            latest = reconciled
            state.copy(settings = reconciled)
        }
        latest?.let {
            preferencesStore.saveSettings(it)
            syncAudioEffectsToEngine(it)
        }
    }

    fun release() {
        flushListeningSeconds()
        qrPollingJob?.cancel()
        biliQrPollingJob?.cancel()
        qqQrPollingJob?.cancel()
        streamResolveJob?.cancel()
        lyricsFetchJob?.cancel()
        preloadJob?.cancel()
        fmExtendJob?.cancel()
        alternativeSourcesJob?.cancel()
        transientMessageJob?.cancel()
        searchJob?.cancel()
        playlistLoadJob?.cancel()
        downloadJob?.cancel()
        audioEngine.release()
        scope.cancel()
    }

    fun reorderSource(fromIndex: Int, toIndex: Int) {
        var updatedOrder: List<SourceType>? = null
        _uiState.update { state ->
            val list = state.sourceOrder
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            updatedOrder = mutable
            state.copy(
                sourceOrder = mutable,
                sourcePlaylistGroups = sortPlaylistGroups(state.sourcePlaylistGroups, mutable)
            )
        }
        updatedOrder?.let { preferencesStore.saveSourceOrder(it) }
    }

    private fun normalizeSourceOrder(raw: List<SourceType>?): List<SourceType> {
        if (raw.isNullOrEmpty()) return DefaultManagedSourceOrder
        val filtered = raw.filter { it in DefaultManagedSourceOrder }
        val missing = DefaultManagedSourceOrder.filterNot { it in filtered }
        return (filtered + missing).distinct()
    }

    private fun sortPlaylistGroups(
        groups: List<SourcePlaylistGroup>,
        order: List<SourceType>
    ): List<SourcePlaylistGroup> = groups.sortedBy { group ->
        order.indexOf(group.source).let { if (it < 0) Int.MAX_VALUE else it }
    }

    private fun qualityRank(quality: AudioQuality): Int = when (quality) {
        AudioQuality.HI_RES -> 4
        AudioQuality.FLAC -> 3
        AudioQuality.SQ -> 2
        AudioQuality.HQ -> 1
    }

    private companion object {
        const val FM_PLAYLIST_ID = "local:private_fm"
    }
}
