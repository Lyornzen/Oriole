package com.oriole.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerStateHolderTest {

    @Test
    fun `togglePlayPause flips playing state`() {
        val holder = PlayerStateHolder()
        assertTrue(holder.uiState.value.isPlaying)

        holder.togglePlayPause()
        assertFalse(holder.uiState.value.isPlaying)

        holder.togglePlayPause()
        assertTrue(holder.uiState.value.isPlaying)
    }

    @Test
    fun `playSong toggles when selecting current song and switches when selecting another`() {
        val holder = PlayerStateHolder(initialPositionSec = 42f)
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertTrue(holder.uiState.value.isPlaying)

        holder.playSong(0)
        assertFalse(holder.uiState.value.isPlaying)
        assertEquals(42f, holder.playbackPositionSec.value, 0.001f)

        holder.playSong(3)
        assertEquals(3, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
        assertTrue(holder.uiState.value.isPlaying)
    }

    @Test
    fun `nextTrack wraps around to first track and resets playbackPositionSec`() {
        val lastIdx = MockCloudRepository.songs.lastIndex
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(currentSongIndex = lastIdx),
            initialPositionSec = 45f
        )

        holder.nextTrack()

        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `previousTrack rewinds when past 3 seconds and goes to previous track otherwise`() {
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(currentSongIndex = 0),
            initialPositionSec = 10f
        )

        holder.previousTrack()
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)

        holder.previousTrack()
        assertEquals(MockCloudRepository.songs.lastIndex, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `tickPlayback decouples position ticks from uiState and advances track at duration`() {
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(currentSongIndex = 0, isPlaying = true),
            initialPositionSec = 10f
        )
        val snapshotBeforeTick = holder.uiState.value

        holder.tickPlayback(0.25f)
        assertEquals(10.25f, holder.playbackPositionSec.value, 0.001f)
        // Normal playback ticks must not emit a new PlayerUiState snapshot
        assertSame(snapshotBeforeTick, holder.uiState.value)

        // When paused, tickPlayback does nothing
        holder.togglePlayPause()
        holder.tickPlayback(0.25f)
        assertEquals(10.25f, holder.playbackPositionSec.value, 0.001f)

        // Reaching duration advances to next track and resets playbackPositionSec
        holder.togglePlayPause()
        holder.seekTo(holder.uiState.value.currentSong.durationSec - 0.1f)
        holder.tickPlayback(0.25f)
        assertEquals(1, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `seekTo and seekToFraction clamp to song duration`() {
        val holder = PlayerStateHolder()
        val song = holder.uiState.value.currentSong
        val maxSec = song.durationSec.toFloat()

        holder.seekTo(-15f)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)

        holder.seekTo(maxSec + 100f)
        assertEquals(maxSec, holder.playbackPositionSec.value, 0.001f)

        holder.seekToFraction(1.5f)
        assertEquals(1f, holder.progressFractionFor(holder.playbackPositionSec.value, song), 0.001f)

        holder.seekToFraction(-0.5f)
        assertEquals(0f, holder.progressFractionFor(holder.playbackPositionSec.value, song), 0.001f)
    }

    @Test
    fun `seekToLyricLine moves playbackPositionSec to target lyric line`() {
        val holder = PlayerStateHolder(initialPositionSec = 0f)

        holder.seekToLyricLine(4)

        val pos = holder.playbackPositionSec.value
        assertEquals(4, holder.activeLyricIndex(pos))
        assertEquals(MockCloudRepository.lyrics[4].original, holder.activeLyricLine(pos).original)
    }

    @Test
    fun `importPlaylistToLiked appends non-duplicate songs and returns added count`() {
        val holder = PlayerStateHolder()
        assertEquals(listOf("song_0", "song_2", "song_5"), holder.uiState.value.likedSongIds)

        // Daily Discovery has song_2 (already liked), song_7, song_10, song_11
        val dailyDiscovery = MockCloudRepository.sourcePlaylistGroups.first().items.first()
        val added = holder.importPlaylistToLiked(dailyDiscovery)

        assertEquals(3, added)
        assertEquals(
            listOf("song_0", "song_2", "song_5", "song_7", "song_10", "song_11"),
            holder.uiState.value.likedSongIds
        )
        assertEquals(6, holder.uiState.value.likedSongs.size)

        // Importing again yields 0 new songs
        assertEquals(0, holder.importPlaylistToLiked(dailyDiscovery))
    }

    @Test
    fun `reorderLikedSong updates ordered likedSongIds and ignores invalid moves`() {
        val holder = PlayerStateHolder()
        assertEquals(listOf("song_0", "song_2", "song_5"), holder.uiState.value.likedSongIds)

        holder.reorderLikedSong(fromIndex = 0, toIndex = 2)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongIds)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongs.map { it.id })

        // Out-of-bounds or no-op moves keep list unchanged
        holder.reorderLikedSong(fromIndex = -1, toIndex = 1)
        holder.reorderLikedSong(fromIndex = 1, toIndex = 10)
        holder.reorderLikedSong(fromIndex = 1, toIndex = 1)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongIds)
    }

    @Test
    fun `openLyrics records enter style and navigateBack returns cleanly`() {
        val holder = PlayerStateHolder()
        holder.navigateTo(AppDestination.NOW_PLAYING)

        holder.openLyrics(LyricsEnterStyle.VERTICAL)
        assertEquals(AppDestination.LYRICS, holder.uiState.value.currentDestination)
        assertEquals(LyricsEnterStyle.VERTICAL, holder.uiState.value.lyricsEnterStyle)

        holder.navigateBack()
        assertEquals(AppDestination.NOW_PLAYING, holder.uiState.value.currentDestination)

        holder.openLyrics(LyricsEnterStyle.HORIZONTAL)
        assertEquals(AppDestination.LYRICS, holder.uiState.value.currentDestination)
        assertEquals(LyricsEnterStyle.HORIZONTAL, holder.uiState.value.lyricsEnterStyle)
    }

    @Test
    fun `rotateCloudFeed cycles pages 0-1-2-0 and rotates picked recommendations`() {
        val holder = PlayerStateHolder()
        val initialFirst = holder.uiState.value.filteredPickedRecommendations.first()

        holder.rotateCloudFeed()
        assertEquals(1, holder.uiState.value.cloudPage)
        assertNotEquals(initialFirst, holder.uiState.value.filteredPickedRecommendations.first())

        holder.rotateCloudFeed()
        assertEquals(2, holder.uiState.value.cloudPage)

        holder.rotateCloudFeed()
        assertEquals(0, holder.uiState.value.cloudPage)
        assertEquals(initialFirst, holder.uiState.value.filteredPickedRecommendations.first())
    }

    @Test
    fun `source filters update independently and filter home recommendations`() {
        val holder = PlayerStateHolder()

        holder.setHomeSourceFilter(SourceType.NETEASE)
        holder.setSearchSourceFilter(SourceType.NAVIDROME)
        holder.setLibrarySourceFilter(SourceType.JELLYFIN)

        val state = holder.uiState.value
        assertEquals(SourceType.NETEASE, state.homeSourceFilter)
        assertEquals(SourceType.NAVIDROME, state.searchSourceFilter)
        assertEquals(SourceType.JELLYFIN, state.librarySourceFilter)
        assertTrue(state.filteredPickedRecommendations.all { state.songs[it.songIndex].source == SourceType.NETEASE })
    }

    @Test
    fun `library level 1 drill-down opens subview and navigateBack clears it first`() {
        val holder = PlayerStateHolder()
        holder.navigateTo(AppDestination.LIBRARY)
        holder.openLibrarySubView(LibrarySubView.SAVED_ALBUMS)

        assertEquals(AppDestination.LIBRARY, holder.uiState.value.currentDestination)
        assertEquals(LibrarySubView.SAVED_ALBUMS, holder.uiState.value.librarySubView)

        holder.navigateBack()
        assertEquals(AppDestination.LIBRARY, holder.uiState.value.currentDestination)
        assertNull(holder.uiState.value.librarySubView)
    }

    @Test
    fun `listening stats range switches default bar and selectStatBar clamps`() {
        val holder = PlayerStateHolder()
        assertEquals(StatsRange.SEVEN_DAYS, holder.uiState.value.statsRange)
        assertEquals(5, holder.uiState.value.selectedStatBarIndex)

        holder.setStatsRange(StatsRange.THIRTY_DAYS)
        assertEquals(StatsRange.THIRTY_DAYS, holder.uiState.value.statsRange)
        assertEquals(3, holder.uiState.value.selectedStatBarIndex)
        assertEquals("W4", holder.uiState.value.selectedStatBar.label)

        holder.selectStatBar(99)
        assertEquals(3, holder.uiState.value.selectedStatBarIndex)

        holder.selectStatBar(-4)
        assertEquals(0, holder.uiState.value.selectedStatBarIndex)
    }

    @Test
    fun `settings quality theme animation preset translation and cache clear sync state`() {
        val holder = PlayerStateHolder()

        holder.setQualityPreference(QualityPreference.FLAC)
        holder.setThemePreference(ThemePreference.DARK)
        holder.setAnimationSpeedPreset(AnimationSpeedPreset.SMOOTH)
        assertTrue(holder.uiState.value.settings.inlineTranslation)

        holder.toggleInlineTranslation()
        assertFalse(holder.uiState.value.settings.inlineTranslation)

        assertTrue(holder.uiState.value.settings.cacheMB > 0)
        holder.clearAudioCache()

        val settings = holder.uiState.value.settings
        assertEquals(QualityPreference.FLAC, settings.preferredQuality)
        assertEquals(ThemePreference.DARK, settings.themePreference)
        assertEquals(AnimationSpeedPreset.SMOOTH, settings.animationSpeedPreset)
        assertEquals(0, settings.cacheMB)
    }

    @Test
    fun `queue sheet open close and tab switching behave cleanly`() {
        val holder = PlayerStateHolder()

        holder.openQueueSheet()
        assertTrue(holder.uiState.value.isQueueSheetVisible)

        holder.setQueueTab(QueueTab.HISTORY)
        assertEquals(QueueTab.HISTORY, holder.uiState.value.queueTab)

        holder.navigateBack()
        assertFalse(holder.uiState.value.isQueueSheetVisible)
    }
}
