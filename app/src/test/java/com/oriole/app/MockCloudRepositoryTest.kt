package com.oriole.app.data

import com.oriole.app.ui.motion.MotionConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MockCloudRepositoryTest {

    @Test
    fun `songs and catalog collections expose expected test fixture counts`() {
        assertEquals(16, MockCloudRepository.songs.size)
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

        val validSongIds = MockCloudRepository.songs.map { it.id }.toSet()
        MockCloudRepository.sourcePlaylistGroups.flatMap { it.items }.forEach { item ->
            assertTrue("Playlist ${item.title} must expose songIds", item.songIds.isNotEmpty())
            assertTrue("Playlist ${item.title} contains unknown songId", item.songIds.all { it in validSongIds })
        }
    }

    @Test
    fun `duration remaining and progressFractionFor handle bounds cleanly`() {
        val song = MockCloudRepository.songs.first()
        assertEquals("0:00", MockCloudRepository.formatDuration(-5))
        assertEquals("3:42", MockCloudRepository.formatDuration(222))
        assertEquals("-2:44", MockCloudRepository.formatRemaining(222, 58f))
        assertEquals("-0:00", MockCloudRepository.formatRemaining(222, 250f))

        assertEquals(0f, MockCloudRepository.progressFractionFor(-10f, song), 0.001f)
        assertEquals(1f, MockCloudRepository.progressFractionFor(500f, song), 0.001f)
        assertEquals(58f / 222f, MockCloudRepository.progressFractionFor(58f, song), 0.001f)
    }

    @Test
    fun `lyric timing helpers compute active index safely on empty demo and cloud lyrics`() {
        assertEquals(0, MockCloudRepository.activeLyricIndex(10f, emptyList()))

        val lines = MockCloudRepository.lyrics
        assertEquals(0, MockCloudRepository.activeLyricIndex(0f, lines))
        assertEquals(9, MockCloudRepository.activeLyricIndex(58f, lines))

        val activeLine = lines[MockCloudRepository.activeLyricIndex(58f, lines)]
        val progress = MockCloudRepository.lyricLineProgress(58f, activeLine, lines)
        assertTrue(progress in 0f..1f)

        val cloudWord = LyricWord("Hello", startSec = 10f, durationSec = 2f)
        assertEquals(0f, MockCloudRepository.lyricWordProgress(9f, cloudWord), 0.001f)
        assertEquals(0.5f, MockCloudRepository.lyricWordProgress(11f, cloudWord), 0.001f)
        assertEquals(1f, MockCloudRepository.lyricWordProgress(13f, cloudWord), 0.001f)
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

    @Test
    fun `animation speed presets remove OFF and MotionConfig scales duration smoothly`() {
        assertFalse(AnimationSpeedPreset.entries.any { it.name == "OFF" })
        assertTrue(AnimationSpeedPreset.CUSTOM in AnimationSpeedPreset.entries)
        val fastCfg = MotionConfig(AnimationSpeedPreset.FAST)
        val normalCfg = MotionConfig(AnimationSpeedPreset.NORMAL)
        val smoothCfg = MotionConfig(AnimationSpeedPreset.SMOOTH)
        assertTrue(fastCfg.durationScale < normalCfg.durationScale)
        assertTrue(normalCfg.durationScale < smoothCfg.durationScale)

        val customFast = MotionConfig(AnimationSpeedPreset.CUSTOM, customSpeed = 2.0f)
        val customSlow = MotionConfig(AnimationSpeedPreset.CUSTOM, customSpeed = 0.5f)
        assertTrue(customFast.durationScale < normalCfg.durationScale)
        assertTrue(customSlow.durationScale > normalCfg.durationScale)
        assertEquals(2, LyricsEnterStyle.entries.size)
    }
}
