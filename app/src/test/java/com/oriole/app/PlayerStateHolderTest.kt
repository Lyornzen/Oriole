package com.oriole.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
        val holder = PlayerStateHolder()
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertTrue(holder.uiState.value.isPlaying)

        holder.playSong(0)
        assertFalse(holder.uiState.value.isPlaying)

        holder.playSong(3)
        assertEquals(3, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)
        assertTrue(holder.uiState.value.isPlaying)
    }

    @Test
    fun `nextTrack wraps around to first track and resets position`() {
        val lastIdx = MockCloudRepository.songs.lastIndex
        val holder = PlayerStateHolder(PlayerUiState(currentSongIndex = lastIdx, positionSec = 45f))

        holder.nextTrack()

        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)
    }

    @Test
    fun `previousTrack rewinds when past 3 seconds and goes to previous track otherwise`() {
        val holder = PlayerStateHolder(PlayerUiState(currentSongIndex = 0, positionSec = 10f))

        holder.previousTrack()
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)

        holder.previousTrack()
        assertEquals(MockCloudRepository.songs.lastIndex, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)
    }

    @Test
    fun `tickPlayback advances position and advances to next song at duration`() {
        val holder = PlayerStateHolder(PlayerUiState(currentSongIndex = 0, positionSec = 221.9f, isPlaying = true))

        holder.tickPlayback(0.25f)
        assertEquals(1, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)
    }

    @Test
    fun `seekTo and seekToFraction clamp to song duration`() {
        val holder = PlayerStateHolder()
        val maxSec = holder.uiState.value.currentSong.durationSec.toFloat()

        holder.seekTo(-15f)
        assertEquals(0f, holder.uiState.value.positionSec, 0.001f)

        holder.seekTo(maxSec + 100f)
        assertEquals(maxSec, holder.uiState.value.positionSec, 0.001f)

        holder.seekToFraction(1.5f)
        assertEquals(1f, holder.uiState.value.progressFraction, 0.001f)

        holder.seekToFraction(-0.5f)
        assertEquals(0f, holder.uiState.value.progressFraction, 0.001f)
    }

    @Test
    fun `seekToLyricLine moves position to target lyric line`() {
        val holder = PlayerStateHolder(PlayerUiState(positionSec = 0f))

        holder.seekToLyricLine(4)

        assertEquals(4, holder.uiState.value.activeLyricIndex)
        assertEquals(MockCloudRepository.lyrics[4].original, holder.uiState.value.activeLyricLine.original)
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
    fun `settings quality theme translation and cache clear sync state`() {
        val holder = PlayerStateHolder()

        holder.setQualityPreference(QualityPreference.FLAC)
        holder.setThemePreference(ThemePreference.DARK)
        assertTrue(holder.uiState.value.settings.inlineTranslation)

        holder.toggleInlineTranslation()
        assertFalse(holder.uiState.value.settings.inlineTranslation)

        assertTrue(holder.uiState.value.settings.cacheMB > 0)
        holder.clearAudioCache()

        val settings = holder.uiState.value.settings
        assertEquals(QualityPreference.FLAC, settings.preferredQuality)
        assertEquals(ThemePreference.DARK, settings.themePreference)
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
