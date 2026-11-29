package com.oriole.app.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    val lyricsEnterStyle: LyricsEnterStyle = LyricsEnterStyle.HORIZONTAL,
    val selectedPlaylistTitle: String = "Late Night Focus",
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = true,
    val settings: AppSettings = AppSettings()
) {
    val currentSong: Song
        get() = songs.getOrElse(currentSongIndex) { songs.first() }

    val isCurrentLiked: Boolean
        get() = currentSong.id in likedSongIds

    /** Ordered list of app-level Liked Songs matching user drag-sort order. */
    val likedSongs: List<Song>
        get() {
            val byId = songs.associateBy { it.id }
            return likedSongIds.mapNotNull { byId[it] }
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
 * Decouples [playbackPositionSec] from [uiState] to keep scroll/navigation recomposition minimal.
 */
class PlayerStateHolder(
    initialState: PlayerUiState = PlayerUiState(),
    initialPositionSec: Float = 58f
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackPositionSec = MutableStateFlow(
        initialPositionSec.coerceIn(0f, initialState.currentSong.durationSec.toFloat())
    )
    val playbackPositionSec: StateFlow<Float> = _playbackPositionSec.asStateFlow()

    fun progressFractionFor(positionSec: Float, song: Song = _uiState.value.currentSong): Float =
        MockCloudRepository.progressFractionFor(positionSec, song)

    fun activeLyricIndex(positionSec: Float): Int =
        MockCloudRepository.activeLyricIndex(positionSec)

    fun activeLyricLine(positionSec: Float): LyricLine =
        MockCloudRepository.lyrics[activeLyricIndex(positionSec)]

    fun togglePlayPause() {
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun playSong(index: Int) {
        var resetPosition = false
        _uiState.update { state ->
            val safeIndex = index.coerceIn(0, state.songs.lastIndex)
            if (safeIndex == state.currentSongIndex) {
                state.copy(isPlaying = !state.isPlaying)
            } else {
                resetPosition = true
                state.copy(
                    currentSongIndex = safeIndex,
                    isPlaying = true
                )
            }
        }
        if (resetPosition) {
            _playbackPositionSec.value = 0f
        }
    }

    fun nextTrack() {
        _uiState.update { state ->
            val nextIdx = (state.currentSongIndex + 1) % state.songs.size
            state.copy(currentSongIndex = nextIdx)
        }
        _playbackPositionSec.value = 0f
    }

    fun previousTrack() {
        if (_playbackPositionSec.value > 3f) {
            _playbackPositionSec.value = 0f
        } else {
            _uiState.update { state ->
                val n = state.songs.size
                val prevIdx = (state.currentSongIndex - 1 + n) % n
                state.copy(currentSongIndex = prevIdx)
            }
            _playbackPositionSec.value = 0f
        }
    }

    fun seekTo(positionSec: Float) {
        val maxSec = _uiState.value.currentSong.durationSec.toFloat()
        _playbackPositionSec.value = positionSec.coerceIn(0f, maxSec)
    }

    fun seekToFraction(fraction: Float) {
        val currentDur = _uiState.value.currentSong.durationSec.toFloat()
        seekTo(fraction.coerceIn(0f, 1f) * currentDur)
    }

    fun seekToLyricLine(lineIndex: Int) {
        val lines = MockCloudRepository.lyrics
        val targetLine = lines[lineIndex.coerceIn(0, lines.lastIndex)]
        val cycle = MockCloudRepository.lyricCycleDurationSec(lines)
        val currentPos = _playbackPositionSec.value
        val currentCycleStart = floor((currentPos / cycle).toDouble()).toFloat() * cycle
        val maxSec = _uiState.value.currentSong.durationSec.toFloat()
        _playbackPositionSec.value = (currentCycleStart + targetLine.startSec + 0.05f)
            .coerceIn(0f, maxSec)
    }

    fun tickPlayback(deltaSec: Float = 0.25f) {
        val state = _uiState.value
        if (!state.isPlaying) return
        val nextPos = _playbackPositionSec.value + deltaSec
        if (nextPos >= state.currentSong.durationSec.toFloat()) {
            _uiState.update { cur ->
                val nextIdx = (cur.currentSongIndex + 1) % cur.songs.size
                cur.copy(currentSongIndex = nextIdx)
            }
            _playbackPositionSec.value = 0f
        } else {
            _playbackPositionSec.value = nextPos
        }
    }

    fun toggleLikeCurrent() {
        val id = _uiState.value.currentSong.id
        toggleLikeSong(id)
    }

    fun toggleLikeSong(songId: String) {
        _uiState.update { state ->
            val updated = if (songId in state.likedSongIds) {
                state.likedSongIds.filterNot { it == songId }
            } else {
                state.likedSongIds + songId
            }
            state.copy(likedSongIds = updated)
        }
    }

    /**
     * Appends non-duplicate songs from an external [SourcePlaylistItem] into app-level
     * [PlayerUiState.likedSongIds], preserving existing order. Returns the number of newly added songs.
     */
    fun importPlaylistToLiked(playlistItem: SourcePlaylistItem): Int {
        var addedCount = 0
        _uiState.update { state ->
            val validSongIds = state.songs.map { it.id }.toSet()
            val existing = state.likedSongIds.toHashSet()
            val additions = playlistItem.songIds.filter { id ->
                id in validSongIds && existing.add(id)
            }
            addedCount = additions.size
            if (additions.isEmpty()) {
                state
            } else {
                state.copy(likedSongIds = state.likedSongIds + additions)
            }
        }
        return addedCount
    }

    /**
     * Reorders an app-level Liked Song from [fromIndex] to [toIndex] inside [PlayerUiState.likedSongIds].
     */
    fun reorderLikedSong(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val list = state.likedSongIds
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            state.copy(likedSongIds = mutable)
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

    fun setAnimationSpeedPreset(preset: AnimationSpeedPreset) {
        updateSettings { copy(animationSpeedPreset = preset) }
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
