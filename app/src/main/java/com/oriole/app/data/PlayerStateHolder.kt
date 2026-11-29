package com.oriole.app.data

import androidx.compose.runtime.Immutable
import com.oriole.app.backend.audio.AudioEngine
import com.oriole.app.backend.audio.NoOpAudioEngine
import com.oriole.app.backend.core.AggregatedMusicRepository
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.netease.NetEaseApiClient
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
import kotlin.math.floor

/**
 * Immutable UI state snapshot driving structural UI across Oriole.
 * High-frequency playback position ticks live in [PlayerStateHolder.playbackPositionSec]
 * so scrolling screens never recompose 4x/sec.
 */
@Immutable
data class PlayerUiState(
    val songs: List<Song> = MockCloudRepository.songs,
    val currentSongIndex: Int = 0,
    val isPlaying: Boolean = true,
    val likedSongIds: List<String> = listOf("song_0", "song_2", "song_5"),
    val homeSourceFilter: SourceType? = null,
    val searchSourceFilter: SourceType? = null,
    val librarySourceFilter: SourceType? = null,
    val searchQuery: String = "midnight",
    val searchResults: List<Song> = MockCloudRepository.searchSongs,
    val isSearching: Boolean = false,
    val selectedDuplicateSource: SourceType = SourceType.LOCAL,
    val cloudPage: Int = 0,
    val isCloudRefreshing: Boolean = false,
    val homeCloudTopCards: List<CloudTopCard> = MockCloudRepository.cloudTopCards,
    val homeRadarPlaylists: List<RadarPlaylist> = MockCloudRepository.radarPlaylists,
    val homeRecommendedPlaylists: List<RecommendedPlaylist> = MockCloudRepository.recommendedPlaylists,
    val sourcePlaylistGroups: List<SourcePlaylistGroup> = MockCloudRepository.sourcePlaylistGroups,
    val librarySubView: LibrarySubView? = null,
    val queueTab: QueueTab = QueueTab.QUEUE,
    val isQueueSheetVisible: Boolean = false,
    val statsRange: StatsRange = StatsRange.SEVEN_DAYS,
    val selectedStatBarIndex: Int = 5,
    val currentDestination: AppDestination = AppDestination.HOME,
    val previousDestination: AppDestination = AppDestination.HOME,
    val lyricsEnterStyle: LyricsEnterStyle = LyricsEnterStyle.HORIZONTAL,
    val selectedPlaylistTitle: String = "Late Night Focus",
    val activePlaylistSongs: List<Song> = MockCloudRepository.songs,
    val isLoadingPlaylist: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = true,
    val currentLyrics: ParsedLyrics = MockCloudRepository.defaultParsedLyrics,
    val isStreamBuffering: Boolean = false,
    val netEaseSession: NetEaseSessionState = NetEaseSessionState(),
    val settings: AppSettings = AppSettings()
) {
    val currentSong: Song
        get() = songs.getOrElse(currentSongIndex) { songs.first() }

    val isCurrentLiked: Boolean
        get() = currentSong.id in likedSongIds

    /** Ordered list of app-level Liked Songs matching user drag-sort order. */
    val likedSongs: List<Song>
        get() {
            val allKnown = (songs + searchResults + activePlaylistSongs).associateBy { it.id }
            return likedSongIds.mapNotNull { allKnown[it] }
        }

    val currentListeningStats: ListeningStats
        get() = MockCloudRepository.listeningStats(statsRange)

    val selectedStatBar: ListeningBar
        get() {
            val bars = currentListeningStats.bars
            return bars[selectedStatBarIndex.coerceIn(0, bars.lastIndex)]
        }

    /** Up-next queue indices wrapping around the track list. */
    val upcomingSongIndices: List<Int>
        get() = List(7.coerceAtMost(songs.size)) { offset -> (currentSongIndex + 1 + offset) % songs.size }

    /** Recently played indices preceding [currentSongIndex]. */
    val historySongIndices: List<Int>
        get() = List(5.coerceAtMost(songs.size)) { offset ->
            val n = songs.size
            (currentSongIndex - 1 - offset + n * 2) % n
        }

    /** Rotated "Picked for you" items for the current [cloudPage] and [homeSourceFilter]. */
    val filteredPickedRecommendations: List<LikedRecommendation>
        get() {
            val all = MockCloudRepository.likedRecommendations
            val offset = (cloudPage * 3) % all.size
            val rotated = all.drop(offset) + all.take(offset)
            val filter = homeSourceFilter ?: return rotated
            val matched = rotated.filter { songs.getOrNull(it.songIndex)?.source == filter }
            return matched.ifEmpty { rotated }
        }
}

/**
 * Pure Kotlin reactive state holder backed by [StateFlow].
 * Coordinates backend source providers, NetEase QR/cookie auth, BetterLyrics settings,
 * audio engine playback, and decoupled [playbackPositionSec] ticks.
 */
class PlayerStateHolder(
    initialState: PlayerUiState = PlayerUiState(),
    initialPositionSec: Float = 58f,
    private val repository: AggregatedMusicRepository = AggregatedMusicRepository(),
    private val netEaseClient: NetEaseApiClient? = null,
    private val audioEngine: AudioEngine = NoOpAudioEngine(),
    private val preferencesStore: PreferencesStore = NoOpPreferencesStore(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackPositionSec = MutableStateFlow(
        initialPositionSec.coerceIn(0f, initialState.currentSong.durationSec.toFloat())
    )
    val playbackPositionSec: StateFlow<Float> = _playbackPositionSec.asStateFlow()

    @Volatile
    private var isStreamingRealAudio: Boolean = false
    private var qrPollingJob: Job? = null
    private var streamResolveJob: Job? = null
    private var searchJob: Job? = null
    private var playlistLoadJob: Job? = null

    init {
        audioEngine.onCompletion = { nextTrack() }
        audioEngine.onError = { msg ->
            isStreamingRealAudio = false
            _uiState.update { state ->
                state.copy(
                    isStreamBuffering = false,
                    netEaseSession = state.netEaseSession.copy(lastError = msg)
                )
            }
        }
        restorePersistedState()
    }

    private fun restorePersistedState() {
        val savedSettings = preferencesStore.loadSettings()
        val savedLiked = preferencesStore.loadLikedSongIds()
        val savedSession = preferencesStore.loadSession()

        netEaseClient?.let { client ->
            client.connectionMode = savedSession.connectionMode
            client.baseUrl = savedSession.netEaseBaseUrl
            client.cookie = savedSession.netEaseCookie
        }

        val restoredAccount = if (savedSession.userId != null && savedSession.netEaseCookie.isNotBlank()) {
            NetEaseAccount(
                userId = savedSession.userId,
                nickname = savedSession.nickname ?: "NetEase User",
                avatarUrl = savedSession.avatarUrl,
                vipType = savedSession.vipType
            )
        } else {
            null
        }

        _uiState.update { state ->
            state.copy(
                settings = savedSettings ?: state.settings,
                likedSongIds = savedLiked ?: state.likedSongIds,
                netEaseSession = state.netEaseSession.copy(
                    connectionMode = savedSession.connectionMode,
                    serverUrl = savedSession.netEaseBaseUrl,
                    isConnected = restoredAccount != null,
                    account = restoredAccount,
                    statusMessage = restoredAccount?.let { "Signed in as ${it.nickname}" }
                )
            )
        }

        if (restoredAccount != null && netEaseClient != null) {
            syncNetEaseData()
        }
    }

    fun progressFractionFor(positionSec: Float, song: Song = _uiState.value.currentSong): Float =
        MockCloudRepository.progressFractionFor(positionSec, song)

    fun activeLyricIndex(positionSec: Float): Int =
        MockCloudRepository.activeLyricIndex(
            positionSec = positionSec,
            lines = _uiState.value.currentLyrics.lines
        )

    fun activeLyricLine(positionSec: Float): LyricLine {
        val lines = _uiState.value.currentLyrics.lines.ifEmpty { MockCloudRepository.lyrics }
        val idx = MockCloudRepository.activeLyricIndex(positionSec, lines)
        return lines[idx]
    }

    fun togglePlayPause() {
        var nowPlaying = false
        _uiState.update { state ->
            nowPlaying = !state.isPlaying
            state.copy(isPlaying = nowPlaying)
        }
        if (isStreamingRealAudio) {
            if (nowPlaying) audioEngine.resume() else audioEngine.pause()
        }
    }

    fun playSong(index: Int) {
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
            loadTrackPlaybackAndLyrics(selectedSong!!)
        } else if (isStreamingRealAudio) {
            if (nowPlaying) audioEngine.resume() else audioEngine.pause()
        }
    }

    /** Plays any [Song] (including live cloud search or playlist tracks), inserting it if needed. */
    fun playSong(song: Song) {
        val existingIdx = _uiState.value.songs.indexOfFirst { it.id == song.id }
        if (existingIdx >= 0) {
            playSong(existingIdx)
            return
        }
        _uiState.update { state ->
            val updatedSongs = state.songs + song
            state.copy(
                songs = updatedSongs,
                currentSongIndex = updatedSongs.lastIndex,
                isPlaying = true
            )
        }
        _playbackPositionSec.value = 0f
        loadTrackPlaybackAndLyrics(song)
    }

    fun nextTrack() {
        var nextSong: Song? = null
        _uiState.update { state ->
            val nextIdx = (state.currentSongIndex + 1) % state.songs.size
            nextSong = state.songs[nextIdx]
            state.copy(currentSongIndex = nextIdx, isPlaying = true)
        }
        _playbackPositionSec.value = 0f
        nextSong?.let { loadTrackPlaybackAndLyrics(it) }
    }

    fun previousTrack() {
        if (_playbackPositionSec.value > 3f) {
            seekTo(0f)
        } else {
            var prevSong: Song? = null
            _uiState.update { state ->
                val n = state.songs.size
                val prevIdx = (state.currentSongIndex - 1 + n) % n
                prevSong = state.songs[prevIdx]
                state.copy(currentSongIndex = prevIdx, isPlaying = true)
            }
            _playbackPositionSec.value = 0f
            prevSong?.let { loadTrackPlaybackAndLyrics(it) }
        }
    }

    private fun loadTrackPlaybackAndLyrics(song: Song) {
        streamResolveJob?.cancel()
        val hasRemoteAudio = song.remoteId != null || song.streamUrl != null
        if (!hasRemoteAudio) {
            isStreamingRealAudio = false
            audioEngine.stop()
            _uiState.update {
                it.copy(
                    isStreamBuffering = false,
                    currentLyrics = MockCloudRepository.defaultParsedLyrics
                )
            }
            return
        }

        _uiState.update { it.copy(isStreamBuffering = true) }
        val qualityPref = _uiState.value.settings.preferredQuality
        streamResolveJob = scope.launch {
            val lyrics = runCatching { repository.fetchLyrics(song) }
                .getOrDefault(MockCloudRepository.defaultParsedLyrics)
            val stream = runCatching { repository.resolveStreamUrl(song, qualityPref) }.getOrNull()

            _uiState.update { state ->
                if (state.currentSong.id != song.id) return@update state
                state.copy(
                    currentLyrics = lyrics,
                    isStreamBuffering = false
                )
            }

            if (_uiState.value.currentSong.id == song.id) {
                if (stream != null && stream.url.isNotBlank()) {
                    isStreamingRealAudio = true
                    audioEngine.playUrl(stream.url)
                } else {
                    isStreamingRealAudio = false
                    audioEngine.stop()
                }
            }
        }
    }

    fun seekTo(positionSec: Float) {
        val maxSec = _uiState.value.currentSong.durationSec.toFloat()
        val clamped = positionSec.coerceIn(0f, maxSec)
        _playbackPositionSec.value = clamped
        if (isStreamingRealAudio) {
            audioEngine.seekToSec(clamped)
        }
    }

    fun seekToFraction(fraction: Float) {
        val currentDur = _uiState.value.currentSong.durationSec.toFloat()
        seekTo(fraction.coerceIn(0f, 1f) * currentDur)
    }

    fun seekToLyricLine(lineIndex: Int) {
        val lines = _uiState.value.currentLyrics.lines.ifEmpty { MockCloudRepository.lyrics }
        val targetLine = lines[lineIndex.coerceIn(0, lines.lastIndex)]
        val targetPos = if (lines === MockCloudRepository.lyrics) {
            val cycle = MockCloudRepository.lyricCycleDurationSec(lines)
            val currentPos = _playbackPositionSec.value
            val currentCycleStart = floor((currentPos / cycle).toDouble()).toFloat() * cycle
            currentCycleStart + targetLine.startSec + 0.05f
        } else {
            targetLine.startSec + 0.05f
        }
        seekTo(targetPos)
    }

    fun tickPlayback(deltaSec: Float = 0.25f) {
        val state = _uiState.value
        if (!state.isPlaying) return
        if (isStreamingRealAudio && audioEngine.isPlaying()) {
            val enginePos = audioEngine.currentPositionSec()
            if (enginePos > 0f) {
                _playbackPositionSec.value = enginePos.coerceIn(0f, state.currentSong.durationSec.toFloat())
            }
            return
        }
        val nextPos = _playbackPositionSec.value + deltaSec
        if (nextPos >= state.currentSong.durationSec.toFloat()) {
            nextTrack()
        } else {
            _playbackPositionSec.value = nextPos
        }
    }

    fun toggleLikeCurrent() {
        val id = _uiState.value.currentSong.id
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
     * Appends non-duplicate songs from an external [SourcePlaylistItem] into app-level
     * [PlayerUiState.likedSongIds]. For remote NetEase playlists without pre-populated [songIds],
     * triggers async track fetching and appends them when loaded.
     */
    fun importPlaylistToLiked(playlistItem: SourcePlaylistItem): Int {
        if (playlistItem.songIds.isEmpty() && playlistItem.id.startsWith("netease_")) {
            scope.launch {
                val remoteTracks = runCatching {
                    repository.fetchPlaylistTracks(SourceType.NETEASE, playlistItem.id)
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
            val validSongIds = (state.songs + state.searchResults + state.activePlaylistSongs)
                .map { it.id }
                .toSet()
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

    /**
     * Reorders an app-level Liked Song from [fromIndex] to [toIndex] inside [PlayerUiState.likedSongIds].
     */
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
        _uiState.update { it.copy(searchQuery = query, isSearching = true) }
        searchJob?.cancel()
        val filter = _uiState.value.searchSourceFilter
        searchJob = scope.launch {
            val results = runCatching { repository.search(query, filter) }
                .getOrDefault(MockCloudRepository.searchSongs)
            _uiState.update { state ->
                if (state.searchQuery != query) return@update state
                state.copy(searchResults = results, isSearching = false)
            }
        }
    }

    fun selectDuplicateSource(source: SourceType) {
        _uiState.update { it.copy(selectedDuplicateSource = source) }
    }

    fun rotateCloudFeed() {
        _uiState.update { it.copy(cloudPage = (it.cloudPage + 1) % 3, isCloudRefreshing = false) }
    }

    fun refreshCloudFeed() {
        if (_uiState.value.netEaseSession.isConnected) {
            _uiState.update { it.copy(isCloudRefreshing = true) }
            scope.launch {
                val feed = runCatching { repository.fetchHomeFeed() }.getOrNull()
                _uiState.update { state ->
                    val mergedSongs = if (feed != null && feed.recommendedSongs.isNotEmpty()) {
                        (state.songs + feed.recommendedSongs).distinctBy { it.id }
                    } else {
                        state.songs
                    }
                    state.copy(
                        songs = mergedSongs,
                        homeCloudTopCards = feed?.topCards?.ifEmpty { state.homeCloudTopCards }
                            ?: state.homeCloudTopCards,
                        homeRadarPlaylists = feed?.radarPlaylists?.ifEmpty { state.homeRadarPlaylists }
                            ?: state.homeRadarPlaylists,
                        homeRecommendedPlaylists = feed?.recommendedPlaylists?.ifEmpty { state.homeRecommendedPlaylists }
                            ?: state.homeRecommendedPlaylists,
                        cloudPage = (state.cloudPage + 1) % 3,
                        isCloudRefreshing = false
                    )
                }
            }
        } else {
            rotateCloudFeed()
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
            val defaultBar = if (range == StatsRange.SEVEN_DAYS) 5 else 3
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
                    currentDestination = AppDestination.LYRICS,
                    lyricsEnterStyle = enterStyle,
                    isQueueSheetVisible = false
                )
            }
        }
    }

    fun navigateTo(destination: AppDestination) {
        _uiState.update { state ->
            if (state.currentDestination == destination) {
                state.copy(isQueueSheetVisible = false)
            } else {
                state.copy(
                    previousDestination = state.currentDestination,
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
        source: SourceType? = null
    ) {
        playlistLoadJob?.cancel()
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistTitle = title,
                isLoadingPlaylist = playlistId != null && playlistId.startsWith("netease_"),
                activePlaylistSongs = if (playlistId != null && playlistId.startsWith("netease_")) {
                    emptyList()
                } else {
                    MockCloudRepository.songs
                },
                isQueueSheetVisible = false
            )
        }
        if (playlistId != null && playlistId.startsWith("netease_")) {
            playlistLoadJob = scope.launch {
                val tracks = runCatching {
                    repository.fetchPlaylistTracks(source ?: SourceType.NETEASE, playlistId)
                }.getOrDefault(MockCloudRepository.songs)
                _uiState.update { state ->
                    state.copy(
                        activePlaylistSongs = tracks.ifEmpty { MockCloudRepository.songs },
                        isLoadingPlaylist = false
                    )
                }
            }
        }
    }

    fun navigateBack() {
        _uiState.update { state ->
            if (state.isQueueSheetVisible) {
                return@update state.copy(isQueueSheetVisible = false)
            }
            if (state.currentDestination == AppDestination.LIBRARY && state.librarySubView != null) {
                return@update state.copy(librarySubView = null)
            }
            val fallback = when (state.currentDestination) {
                AppDestination.LYRICS -> AppDestination.NOW_PLAYING
                AppDestination.SETTINGS -> AppDestination.ME
                AppDestination.NOW_PLAYING,
                AppDestination.PLAYLIST,
                AppDestination.SEARCH -> {
                    val prev = state.previousDestination
                    if (prev == AppDestination.NOW_PLAYING || prev == AppDestination.LYRICS) {
                        AppDestination.HOME
                    } else {
                        prev
                    }
                }
                else -> AppDestination.HOME
            }
            state.copy(
                currentDestination = fallback,
                previousDestination = AppDestination.HOME
            )
        }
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
                        "Direct · music.163.com"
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
                    statusMessage = "Generating QR code…"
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
                        updateQrStatus(QrLoginStatus.CONFIRMING, "Confirm on phone")
                    }
                    QrLoginStatus.EXPIRED -> {
                        updateQrStatus(QrLoginStatus.EXPIRED, "Expired — Tap to refresh")
                        break
                    }
                    QrLoginStatus.AUTHORIZED -> {
                        val cookie = check.cookie.orEmpty()
                        if (cookie.isNotBlank()) {
                            client.cookie = cookie
                        }
                        val account = client.fetchLoginStatus()
                        completeNetEaseSignIn(client.baseUrl, client.cookie, account)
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
        val trimmed = cookie.trim()
        if (trimmed.isBlank()) {
            _uiState.update { state ->
                state.copy(
                    netEaseSession = state.netEaseSession.copy(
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
                    statusMessage = "Verifying cookie…"
                )
            )
        }
        scope.launch {
            client.cookie = trimmed
            val account = client.fetchLoginStatus()
            if (account != null) {
                completeNetEaseSignIn(client.baseUrl, trimmed, account)
            } else {
                val targetDesc = if (client.connectionMode == NetEaseConnectionMode.DIRECT) {
                    "music.163.com"
                } else {
                    client.baseUrl
                }
                val errorText = client.lastError ?: "Invalid cookie or unreachable server at $targetDesc"
                _uiState.update { state ->
                    state.copy(
                        netEaseSession = state.netEaseSession.copy(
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
                runCatching { repository.fetchUserPlaylists(uid) }.getOrNull()
            } else {
                null
            }
            _uiState.update { state ->
                val mergedSongs = if (feed != null && feed.recommendedSongs.isNotEmpty()) {
                    (state.songs + feed.recommendedSongs).distinctBy { it.id }
                } else {
                    state.songs
                }
                state.copy(
                    songs = mergedSongs,
                    homeCloudTopCards = feed?.topCards?.ifEmpty { state.homeCloudTopCards }
                        ?: state.homeCloudTopCards,
                    homeRadarPlaylists = feed?.radarPlaylists?.ifEmpty { state.homeRadarPlaylists }
                        ?: state.homeRadarPlaylists,
                    homeRecommendedPlaylists = feed?.recommendedPlaylists?.ifEmpty { state.homeRecommendedPlaylists }
                        ?: state.homeRecommendedPlaylists,
                    sourcePlaylistGroups = groups?.ifEmpty { state.sourcePlaylistGroups }
                        ?: state.sourcePlaylistGroups,
                    netEaseSession = state.netEaseSession.copy(
                        isLoading = false,
                        statusMessage = "Synced with NetEase Cloud"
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
                homeCloudTopCards = MockCloudRepository.cloudTopCards,
                homeRadarPlaylists = MockCloudRepository.radarPlaylists,
                homeRecommendedPlaylists = MockCloudRepository.recommendedPlaylists,
                sourcePlaylistGroups = MockCloudRepository.sourcePlaylistGroups,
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
        account: NetEaseAccount?
    ) {
        val resolvedAccount = account ?: NetEaseAccount(userId = 0L, nickname = "NetEase User")
        val mode = netEaseClient?.connectionMode ?: _uiState.value.netEaseSession.connectionMode
        preferencesStore.saveSession(
            StoredSession(
                connectionMode = mode,
                netEaseBaseUrl = baseUrl,
                netEaseCookie = cookie,
                userId = resolvedAccount.userId,
                nickname = resolvedAccount.nickname,
                avatarUrl = resolvedAccount.avatarUrl,
                vipType = resolvedAccount.vipType
            )
        )
        _uiState.update { state ->
            state.copy(
                netEaseSession = state.netEaseSession.copy(
                    connectionMode = mode,
                    serverUrl = baseUrl,
                    isConnected = true,
                    isLoading = false,
                    account = resolvedAccount,
                    qrState = state.netEaseSession.qrState?.copy(
                        status = QrLoginStatus.AUTHORIZED,
                        statusText = "Signed in"
                    ),
                    statusMessage = "Signed in as ${resolvedAccount.nickname}",
                    lastError = null
                )
            )
        }
        syncNetEaseData()
    }

    // ---------- Settings & BetterLyrics Controls ----------

    fun setQualityPreference(preference: QualityPreference) {
        updateSettings { copy(preferredQuality = preference) }
    }

    fun setThemePreference(preference: ThemePreference) {
        updateSettings { copy(themePreference = preference) }
    }

    fun setAnimationSpeedPreset(preset: AnimationSpeedPreset) {
        updateSettings { copy(animationSpeedPreset = preset) }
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
        latest?.let { preferencesStore.saveSettings(it) }
    }

    fun release() {
        qrPollingJob?.cancel()
        streamResolveJob?.cancel()
        searchJob?.cancel()
        playlistLoadJob?.cancel()
        audioEngine.release()
        scope.cancel()
    }
}
