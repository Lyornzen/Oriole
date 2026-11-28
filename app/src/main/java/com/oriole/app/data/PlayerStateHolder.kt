package com.oriole.app.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.floor

/**
 * Immutable UI state snapshot driving every screen and sheet in Oriole.
 */
@Immutable
data class PlayerUiState(
    val songs: List<Song> = MockCloudRepository.songs,
    val currentSongIndex: Int = 0,
    val positionSec: Float = 58f,
    val isPlaying: Boolean = true,
    val likedSongIds: Set<String> = setOf("song_0", "song_2", "song_5"),
    val homeSourceFilter: SourceType? = null,
    val searchSourceFilter: SourceType? = null,
    val librarySourceFilter: SourceType? = null,
    val searchQuery: String = "midnight",
    val selectedDuplicateSource: SourceType = SourceType.LOCAL,
    val cloudPage: Int = 0,
    val isCloudRefreshing: Boolean = false,
    val librarySubView: LibrarySubView? = null,
    val queueTab: QueueTab = QueueTab.QUEUE,
    val isQueueSheetVisible: Boolean = false,
    val statsRange: StatsRange = StatsRange.SEVEN_DAYS,
    val selectedStatBarIndex: Int = 5,
    val currentDestination: AppDestination = AppDestination.HOME,
    val previousDestination: AppDestination = AppDestination.HOME,
    val selectedPlaylistTitle: String = "Late Night Focus",
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = true,
    val settings: AppSettings = AppSettings()
) {
    val currentSong: Song
        get() = songs.getOrElse(currentSongIndex) { songs.first() }

    val isCurrentLiked: Boolean
        get() = likedSongIds.contains(currentSong.id)

    val progressFraction: Float
        get() {
            val dur = currentSong.durationSec.coerceAtLeast(1).toFloat()
            return (positionSec / dur).coerceIn(0f, 1f)
        }

    val activeLyricIndex: Int
        get() = MockCloudRepository.activeLyricIndex(positionSec)

    val activeLyricLine: LyricLine
        get() = MockCloudRepository.lyrics[activeLyricIndex]

    val currentListeningStats: ListeningStats
        get() = MockCloudRepository.listeningStats(statsRange)

    val selectedStatBar: ListeningBar
        get() {
            val bars = currentListeningStats.bars
            return bars[selectedStatBarIndex.coerceIn(0, bars.lastIndex)]
        }

    /** Up-next queue indices wrapping around the track list. */
    val upcomingSongIndices: List<Int>
        get() = List(7) { offset -> (currentSongIndex + 1 + offset) % songs.size }

    /** Recently played indices preceding [currentSongIndex]. */
    val historySongIndices: List<Int>
        get() = List(5) { offset ->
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
            val matched = rotated.filter { songs[it.songIndex].source == filter }
            return matched.ifEmpty { rotated }
        }
}

/**
 * Pure Kotlin reactive state holder backed by [StateFlow].
 */
class PlayerStateHolder(
    initialState: PlayerUiState = PlayerUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    fun togglePlayPause() {
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun playSong(index: Int) {
        _uiState.update { state ->
            val safeIndex = index.coerceIn(0, state.songs.lastIndex)
            if (safeIndex == state.currentSongIndex) {
                state.copy(isPlaying = !state.isPlaying)
            } else {
                state.copy(
                    currentSongIndex = safeIndex,
                    positionSec = 0f,
                    isPlaying = true
                )
            }
        }
    }

    fun nextTrack() {
        _uiState.update { state ->
            val nextIdx = (state.currentSongIndex + 1) % state.songs.size
            state.copy(currentSongIndex = nextIdx, positionSec = 0f)
        }
    }

    fun previousTrack() {
        _uiState.update { state ->
            if (state.positionSec > 3f) {
                state.copy(positionSec = 0f)
            } else {
                val n = state.songs.size
                val prevIdx = (state.currentSongIndex - 1 + n) % n
                state.copy(currentSongIndex = prevIdx, positionSec = 0f)
            }
        }
    }

    fun seekTo(positionSec: Float) {
        _uiState.update { state ->
            val maxSec = state.currentSong.durationSec.toFloat()
            state.copy(positionSec = positionSec.coerceIn(0f, maxSec))
        }
    }

    fun seekToFraction(fraction: Float) {
        val currentDur = _uiState.value.currentSong.durationSec.toFloat()
        seekTo(fraction.coerceIn(0f, 1f) * currentDur)
    }

    fun seekToLyricLine(lineIndex: Int) {
        val lines = MockCloudRepository.lyrics
        val targetLine = lines[lineIndex.coerceIn(0, lines.lastIndex)]
        _uiState.update { state ->
            val cycle = MockCloudRepository.lyricCycleDurationSec(lines)
            val currentCycleStart = floor((state.positionSec / cycle).toDouble()).toFloat() * cycle
            val targetPos = (currentCycleStart + targetLine.startSec + 0.05f)
                .coerceIn(0f, state.currentSong.durationSec.toFloat())
            state.copy(positionSec = targetPos)
        }
    }

    fun tickPlayback(deltaSec: Float = 0.25f) {
        _uiState.update { state ->
            if (!state.isPlaying) return@update state
            val nextPos = state.positionSec + deltaSec
            if (nextPos >= state.currentSong.durationSec.toFloat()) {
                val nextIdx = (state.currentSongIndex + 1) % state.songs.size
                state.copy(currentSongIndex = nextIdx, positionSec = 0f)
            } else {
                state.copy(positionSec = nextPos)
            }
        }
    }

    fun toggleLikeCurrent() {
        val id = _uiState.value.currentSong.id
        toggleLikeSong(id)
    }

    fun toggleLikeSong(songId: String) {
        _uiState.update { state ->
            val updated = if (songId in state.likedSongIds) {
                state.likedSongIds - songId
            } else {
                state.likedSongIds + songId
            }
            state.copy(likedSongIds = updated)
        }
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
    }

    fun setLibrarySourceFilter(source: SourceType?) {
        _uiState.update { it.copy(librarySourceFilter = source) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectDuplicateSource(source: SourceType) {
        _uiState.update { it.copy(selectedDuplicateSource = source) }
    }

    fun rotateCloudFeed() {
        _uiState.update { it.copy(cloudPage = (it.cloudPage + 1) % 3, isCloudRefreshing = false) }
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

    fun navigateTo(destination: AppDestination) {
        _uiState.update { state ->
            if (state.currentDestination == destination) {
                state.copy(isQueueSheetVisible = false)
            } else {
                state.copy(
                    previousDestination = state.currentDestination,
                    currentDestination = destination,
                    isQueueSheetVisible = false
                )
            }
        }
    }

    fun openPlaylist(title: String) {
        _uiState.update { state ->
            state.copy(
                previousDestination = state.currentDestination,
                currentDestination = AppDestination.PLAYLIST,
                selectedPlaylistTitle = title,
                isQueueSheetVisible = false
            )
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

    fun setQualityPreference(preference: QualityPreference) {
        updateSettings { copy(preferredQuality = preference) }
    }

    fun setThemePreference(preference: ThemePreference) {
        updateSettings { copy(themePreference = preference) }
    }

    fun toggleInlineTranslation() {
        updateSettings { copy(inlineTranslation = !inlineTranslation) }
    }

    fun clearAudioCache() {
        updateSettings { copy(cacheMB = 0) }
    }

    fun updateSettings(transform: AppSettings.() -> AppSettings) {
        _uiState.update { state ->
            state.copy(settings = state.settings.transform())
        }
    }
}
