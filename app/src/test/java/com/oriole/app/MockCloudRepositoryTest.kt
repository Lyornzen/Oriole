package com.oriole.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MockCloudRepositoryTest {

    @Test
    fun `songs and catalog collections mirror prototype counts`() {
        assertEquals(10, MockCloudRepository.songs.size)
        assertEquals(4, MockCloudRepository.searchSongs.size)
        assertEquals(3, MockCloudRepository.duplicateOptions.size)
        assertEquals(6, MockCloudRepository.albums.size)
        assertEquals(4, MockCloudRepository.playlists.size)
        assertEquals(4, MockCloudRepository.sourcePlaylistGroups.size)
        assertEquals(7, MockCloudRepository.artists.size)
        assertEquals(4, MockCloudRepository.cloudTopCards.size)
        assertEquals(9, MockCloudRepository.likedRecommendations.size)
        assertEquals(4, MockCloudRepository.radarPlaylists.size)
        assertEquals(4, MockCloudRepository.recommendedPlaylists.size)
        assertEquals(4, MockCloudRepository.connectedSources.size)
        assertEquals(11, MockCloudRepository.lyrics.size)
    }

    @Test
    fun `duration and remaining formatting handle zero and standard values`() {
        assertEquals("0:00", MockCloudRepository.formatDuration(-5))
        assertEquals("3:42", MockCloudRepository.formatDuration(222))
        assertEquals("-2:44", MockCloudRepository.formatRemaining(222, 58f))
        assertEquals("-0:00", MockCloudRepository.formatRemaining(222, 250f))
    }

    @Test
    fun `lyric timing helpers compute active index and bounded word progress`() {
        val lines = MockCloudRepository.lyrics
        assertEquals(0, MockCloudRepository.activeLyricIndex(0f, lines))
        assertEquals(9, MockCloudRepository.activeLyricIndex(58f, lines))

        val activeLine = lines[MockCloudRepository.activeLyricIndex(58f, lines)]
        val progress = MockCloudRepository.lyricLineProgress(58f, activeLine, lines)
        assertTrue(progress in 0f..1f)
    }

    @Test
    fun `listening stats return expected 7D and 30D bar counts`() {
        val stats7d = MockCloudRepository.listeningStats(StatsRange.SEVEN_DAYS)
        val stats30d = MockCloudRepository.listeningStats(StatsRange.THIRTY_DAYS)

        assertEquals(7, stats7d.bars.size)
        assertEquals("18h 42m", stats7d.totalDuration)
        assertEquals(4, stats30d.bars.size)
        assertEquals("74h 15m", stats30d.totalDuration)
    }
}
