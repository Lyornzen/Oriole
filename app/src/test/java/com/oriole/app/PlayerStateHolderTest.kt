package com.oriole.app.data

import com.oriole.app.backend.audio.AudioEngine
import com.oriole.app.backend.bilibili.BiliApiClient
import com.oriole.app.backend.bilibili.BiliMusicProvider
import com.oriole.app.backend.core.AggregatedMusicRepository
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.backend.netease.NetEaseApiClient
import com.oriole.app.backend.netease.NetEaseMusicProvider
import com.oriole.app.backend.qqmusic.QqMusicApiClient
import com.oriole.app.backend.qqmusic.QqMusicProvider
import com.oriole.app.backend.storage.DiskCacheManager
import com.oriole.app.backend.storage.NoOpDiskCacheManager
import com.oriole.app.backend.storage.NoOpPreferencesStore
import com.oriole.app.backend.storage.StoredSession
import com.oriole.app.ui.motion.MotionConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStateHolderTest {

    private class RecordingAudioEngine : AudioEngine {
        var lastPlayedUrl: String? = null
        val playedUrls = mutableListOf<String>()
        var stoppedCount: Int = 0
        var pauseCount: Int = 0
        var resumeCount: Int = 0
        var playing: Boolean = false
        var autoPrepare: Boolean = false
        var mockPositionSec: Float = 0f
        var lastEqEnabled: Boolean = false
        var lastEqBands: List<Float> = emptyList()
        var lastReplayGainEnabled: Boolean = false
        var lastTargetLufs: Float = -18f
        var lastToleranceLufs: Float = 2f
        override var onPrepared: (() -> Unit)? = null
        override var onCompletion: (() -> Unit)? = null
        override var onError: ((String) -> Unit)? = null
        override var onPrematureEof: ((Float) -> Unit)? = null
        override var onPauseRequestedBySystem: ((String) -> Unit)? = null

        override fun playUrl(url: String, headers: Map<String, String>) {
            lastPlayedUrl = url
            playedUrls.add(url)
            playing = true
            if (autoPrepare) {
                onPrepared?.invoke()
            }
        }

        override fun pause() {
            pauseCount++
            playing = false
        }

        override fun resume() {
            resumeCount++
            playing = true
        }

        override fun seekToSec(positionSec: Float) {
            mockPositionSec = positionSec
        }

        override fun stop() {
            stoppedCount++
            playing = false
        }

        override fun currentPositionSec(): Float = mockPositionSec

        override fun isPlaying(): Boolean = playing

        override fun applyAudioEffects(
            eqEnabled: Boolean,
            eqBandsDb: List<Float>,
            replayGainEnabled: Boolean,
            targetLufs: Float,
            toleranceLufs: Float
        ) {
            lastEqEnabled = eqEnabled
            lastEqBands = eqBandsDb
            lastReplayGainEnabled = replayGainEnabled
            lastTargetLufs = targetLufs
            lastToleranceLufs = toleranceLufs
        }

        override fun release() {
            playing = false
        }
    }

    private fun populatedState(
        currentSongIndex: Int = 0,
        isPlaying: Boolean = true
    ): PlayerUiState = PlayerUiState(
        songs = MockCloudRepository.songs,
        currentSongIndex = currentSongIndex,
        isPlaying = isPlaying,
        likedSongIds = listOf("song_0", "song_2", "song_5"),
        homeRecommendedSongs = MockCloudRepository.songs.take(9),
        currentLyrics = MockCloudRepository.defaultParsedLyrics
    )

    @Test
    fun `default PlayerUiState starts with empty real state and zero listening stats`() {
        val holder = PlayerStateHolder()
        val state = holder.uiState.value

        assertNull(state.currentSong)
        assertTrue(state.songs.isEmpty())
        assertTrue(state.likedSongIds.isEmpty())
        assertTrue(state.upcomingSongIndices.isEmpty())
        assertTrue(state.historySongIndices.isEmpty())
        assertFalse(state.isPlaying)
        assertEquals(0, state.totalListeningSeconds)
        assertEquals("0m", state.currentListeningStats.totalDuration)
        assertEquals("0%", state.currentListeningStats.losslessRatio)
        assertEquals(0f, holder.progressFractionFor(10f, state.currentSong), 0.001f)
        assertNull(holder.activeLyricLine(0f))
    }

    @Test
    fun `togglePlayPause flips playing state when a song is loaded`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        assertTrue(holder.uiState.value.isPlaying)

        holder.togglePlayPause()
        assertFalse(holder.uiState.value.isPlaying)

        holder.togglePlayPause()
        assertTrue(holder.uiState.value.isPlaying)
    }

    @Test
    fun `playSong toggles when selecting current song and switches when selecting another`() {
        val holder = PlayerStateHolder(initialState = populatedState(), initialPositionSec = 42f)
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
            initialState = populatedState(currentSongIndex = lastIdx),
            initialPositionSec = 45f
        )

        holder.nextTrack()

        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `previousTrack switches directly to previous track even when past 3 seconds`() {
        val holder = PlayerStateHolder(
            initialState = populatedState(currentSongIndex = 0),
            initialPositionSec = 10f
        )

        holder.previousTrack()
        assertEquals(MockCloudRepository.songs.lastIndex, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)

        holder.seekTo(25f)
        holder.previousTrack()
        assertEquals(MockCloudRepository.songs.lastIndex - 1, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `tickPlayback decouples position ticks from uiState and tracks real listening stats`() {
        val holder = PlayerStateHolder(
            initialState = populatedState(currentSongIndex = 0, isPlaying = true),
            initialPositionSec = 10f
        )
        val snapshotBeforeTick = holder.uiState.value

        holder.tickPlayback(0.25f)
        assertEquals(10.25f, holder.playbackPositionSec.value, 0.001f)
        assertSame(snapshotBeforeTick, holder.uiState.value)

        // Accumulating >= 60s updates totalListeningSeconds cleanly
        holder.recordListeningSeconds(65)
        assertEquals(65, holder.uiState.value.totalListeningSeconds)
        assertEquals("1m", holder.uiState.value.currentListeningStats.totalDuration)

        holder.togglePlayPause()
        holder.tickPlayback(0.25f)
        assertEquals(10.25f, holder.playbackPositionSec.value, 0.001f)

        holder.togglePlayPause()
        val dur = holder.uiState.value.currentSong!!.durationSec.toFloat()
        holder.seekTo(dur - 0.1f)
        holder.tickPlayback(0.25f)
        assertEquals(1, holder.uiState.value.currentSongIndex)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)
    }

    @Test
    fun `seekTo and seekToFraction clamp to song duration`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        val song = holder.uiState.value.currentSong!!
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
        val holder = PlayerStateHolder(
            initialState = populatedState(),
            initialPositionSec = 0f
        )

        holder.seekToLyricLine(4)

        val pos = holder.playbackPositionSec.value
        assertEquals(4, holder.activeLyricIndex(pos))
        assertEquals(MockCloudRepository.lyrics[4].original, holder.activeLyricLine(pos)?.original)
    }

    @Test
    fun `importPlaylistToLiked appends non-duplicate songs and returns added count`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        assertEquals(listOf("song_0", "song_2", "song_5"), holder.uiState.value.likedSongIds)

        val dailyDiscovery = MockCloudRepository.sourcePlaylistGroups.first().items.first()
        val added = holder.importPlaylistToLiked(dailyDiscovery)

        assertEquals(3, added)
        assertEquals(
            listOf("song_0", "song_2", "song_5", "song_7", "song_10", "song_11"),
            holder.uiState.value.likedSongIds
        )
        assertEquals(6, holder.uiState.value.likedSongs.size)
        assertEquals(0, holder.importPlaylistToLiked(dailyDiscovery))
    }

    @Test
    fun `reorderLikedSong updates ordered likedSongIds and ignores invalid moves`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        assertEquals(listOf("song_0", "song_2", "song_5"), holder.uiState.value.likedSongIds)

        holder.reorderLikedSong(fromIndex = 0, toIndex = 2)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongIds)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongs.map { it.id })

        holder.reorderLikedSong(fromIndex = -1, toIndex = 1)
        holder.reorderLikedSong(fromIndex = 1, toIndex = 10)
        holder.reorderLikedSong(fromIndex = 1, toIndex = 1)
        assertEquals(listOf("song_2", "song_5", "song_0"), holder.uiState.value.likedSongIds)
    }

    @Test
    fun `openLyrics records enter style and navigateBack returns cleanly`() {
        val holder = PlayerStateHolder(initialState = populatedState())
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
    fun `rotateCloudFeed cycles pages 0-1-2-0 and rotates home recommendations`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        val initialFirst = holder.uiState.value.filteredHomeRecommendedSongs.first()

        holder.rotateCloudFeed()
        assertEquals(1, holder.uiState.value.cloudPage)
        assertNotEquals(initialFirst, holder.uiState.value.filteredHomeRecommendedSongs.first())

        holder.rotateCloudFeed()
        assertEquals(2, holder.uiState.value.cloudPage)

        holder.rotateCloudFeed()
        assertEquals(0, holder.uiState.value.cloudPage)
        assertEquals(initialFirst, holder.uiState.value.filteredHomeRecommendedSongs.first())
    }

    @Test
    fun `source filters update independently and filter home recommendations`() {
        val holder = PlayerStateHolder(initialState = populatedState())

        holder.setHomeSourceFilter(SourceType.NETEASE)
        holder.setSearchSourceFilter(SourceType.NAVIDROME)
        holder.setLibrarySourceFilter(SourceType.JELLYFIN)

        val state = holder.uiState.value
        assertEquals(SourceType.NETEASE, state.homeSourceFilter)
        assertEquals(SourceType.NAVIDROME, state.searchSourceFilter)
        assertEquals(SourceType.JELLYFIN, state.librarySourceFilter)
        assertTrue(state.filteredHomeRecommendedSongs.all { it.source == SourceType.NETEASE })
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
        assertEquals(6, holder.uiState.value.selectedStatBarIndex)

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
    fun `settings quality theme animation preset BetterLyrics motion and cache clear sync state`() {
        val holder = PlayerStateHolder()

        holder.setQualityPreference(QualityPreference.FLAC)
        holder.setThemePreference(ThemePreference.DARK)
        holder.setAnimationSpeedPreset(AnimationSpeedPreset.SMOOTH)
        assertTrue(holder.uiState.value.settings.inlineTranslation)

        holder.toggleInlineTranslation()
        assertFalse(holder.uiState.value.settings.inlineTranslation)
        assertFalse(holder.uiState.value.settings.lyricsMotion.inlineTranslation)

        holder.updateLyricsMotion {
            copy(
                alignment = LyricAlignment.CENTER,
                scrollAnchor = LyricScrollAnchor.CENTER,
                motionStyle = LyricMotionStyle.FLUID,
                blurLevel = LyricBlurLevel.DEEP,
                textScale = LyricTextScale.LARGE,
                activeWordGlow = false,
                syllableLiftBounce = false,
                showPhoneticRomaji = true,
                inlineTranslation = true
            )
        }
        val motion = holder.uiState.value.settings.lyricsMotion
        assertEquals(LyricAlignment.CENTER, motion.alignment)
        assertEquals(LyricScrollAnchor.CENTER, motion.scrollAnchor)
        assertEquals(LyricMotionStyle.FLUID, motion.motionStyle)
        assertEquals(LyricBlurLevel.DEEP, motion.blurLevel)
        assertEquals(LyricTextScale.LARGE, motion.textScale)
        assertFalse(motion.activeWordGlow)
        assertFalse(motion.syllableLiftBounce)
        assertTrue(motion.showPhoneticRomaji)
        assertTrue(holder.uiState.value.settings.inlineTranslation)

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

    @Test
    fun `strict session verification rejects unverified login and succeeds on verified PC EAPI account`() = runTest {
        val failHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                HttpResponse(200, """{"code":200,"data":{"account":{"id":0},"profile":null}}""")
        }
        val failClient = NetEaseApiClient(failHttp)
        val failScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val failHolder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(NetEaseMusicProvider(failClient))),
            netEaseClient = failClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = NoOpPreferencesStore(),
            scope = failScope
        )

        failHolder.connectNetEaseCookie("MUSIC_U=bad_cookie")
        failScope.advanceUntilIdle()
        assertFalse(failHolder.uiState.value.netEaseSession.isConnected)
        assertNull(failHolder.uiState.value.netEaseSession.account)
        assertTrue(!failHolder.uiState.value.netEaseSession.lastError.isNullOrBlank())

        val okHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/nuser/account/get") -> HttpResponse(
                    200,
                    """{"account":{"id":77,"vipType":1},"profile":{"userId":77,"nickname":"Tester","avatarUrl":"https://img/u.jpg","vipType":1}}"""
                )
                url.endsWith("/eapi/cloudsearch/pc") -> HttpResponse(
                    200,
                    """{"result":{"songs":[{"id":555,"name":"Cloud Song","ar":[{"name":"Artist A"}],"al":{"name":"Album A","picUrl":"https://img/c.jpg"},"dt":200000,"privilege":{"maxBrLevel":"hires"}}]}}"""
                )
                url.endsWith("/eapi/song/enhance/player/url/v1") -> HttpResponse(
                    200,
                    """{"data":[{"url":"https://cdn/audio.flac","br":1411000,"level":"lossless","type":"flac"}]}"""
                )
                url.endsWith("/eapi/song/lyric/v1") -> HttpResponse(
                    200,
                    """{"yrc":{"lyric":"[0,2000](0,1000,0)Cloud (1000,1000,0)beat"},"tlyric":{"lyric":"[00:00.00]云端节拍"}}"""
                )
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val okClient = NetEaseApiClient(okHttp)
        val okRepo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(okClient)))
        val audioEngine = RecordingAudioEngine()
        val okScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = okRepo,
            netEaseClient = okClient,
            audioEngine = audioEngine,
            preferencesStore = NoOpPreferencesStore(),
            scope = okScope
        )

        holder.updateNetEaseServerUrl("http://192.168.1.99:3000/")
        assertEquals("http://192.168.1.99:3000", holder.uiState.value.netEaseSession.serverUrl)

        holder.connectNetEaseCookie("MUSIC_U=valid_cookie")
        okScope.advanceUntilIdle()
        assertTrue(holder.uiState.value.netEaseSession.isConnected)
        assertEquals("Tester", holder.uiState.value.netEaseSession.account?.nickname)

        holder.performSearch("Cloud")
        okScope.advanceUntilIdle()
        assertFalse(holder.uiState.value.isSearching)
        val cloudSong = holder.uiState.value.searchResults.first()
        assertEquals("netease_555", cloudSong.id)

        holder.playSong(cloudSong)
        okScope.advanceUntilIdle()
        assertEquals("https://cdn/audio.flac", audioEngine.lastPlayedUrl)
        assertTrue(holder.uiState.value.currentLyrics.isWordByWord)
        assertEquals("Cloud beat", holder.uiState.value.currentLyrics.lines.first().original)
        assertEquals("云端节拍", holder.uiState.value.currentLyrics.lines.first().translation)

        holder.signOutNetEase()
        assertFalse(holder.uiState.value.netEaseSession.isConnected)
        assertNull(holder.uiState.value.netEaseSession.account)
        assertTrue(holder.uiState.value.sourcePlaylistGroups.isEmpty())
    }

    @Test
    fun `QR 803 with NMTID before MUSIC_U connects account and connectNetEaseCookie preserves MUSIC_U`() = runTest {
        val qrHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/login/qrcode/unikey") ->
                    HttpResponse(200, """{"code":200,"unikey":"qr_key_nmtid_first"}""")
                url.endsWith("/eapi/login/qrcode/client/login") ->
                    HttpResponse(
                        200,
                        """{"code":803,"message":"Authorized"}""",
                        cookies = listOf(
                            "NMTID=nmtid_first; Max-Age=315360000; Expires=Wed, 26 Nov 2036 10:16:31 GMT; Path=/",
                            "MUSIC_U=u_from_qr; Path=/; HttpOnly",
                            "__csrf=c_from_qr; Path=/"
                        )
                    )
                url.endsWith("/eapi/nuser/account/get") -> {
                    assertTrue(headers["Cookie"].orEmpty().contains("MUSIC_U=u_from_qr"))
                    HttpResponse(
                        200,
                        """{"account":{"id":909,"vipType":1},"profile":{"userId":909,"nickname":"QrUser","vipType":1}}"""
                    )
                }
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val qrClient = NetEaseApiClient(qrHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val qrScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val qrHolder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(NetEaseMusicProvider(qrClient))),
            netEaseClient = qrClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = NoOpPreferencesStore(),
            scope = qrScope
        )

        qrHolder.startNetEaseQrLogin()
        qrScope.advanceUntilIdle()
        assertTrue(qrHolder.uiState.value.netEaseSession.isConnected)
        assertEquals(909L, qrHolder.uiState.value.netEaseSession.account?.userId)
        assertEquals("QrUser", qrHolder.uiState.value.netEaseSession.account?.nickname)

        val pasteHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/nuser/account/get") -> {
                    val cookieHeader = headers["Cookie"].orEmpty()
                    assertTrue(cookieHeader.contains("MUSIC_U=u1"))
                    assertTrue(cookieHeader.contains("__csrf=c1"))
                    assertTrue(cookieHeader.contains("NMTID=a"))
                    HttpResponse(
                        200,
                        """{"account":{"id":303,"vipType":0},"profile":{"userId":303,"nickname":"PasteUser","vipType":0}}"""
                    )
                }
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val pasteClient = NetEaseApiClient(pasteHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val pasteScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val pasteHolder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(NetEaseMusicProvider(pasteClient))),
            netEaseClient = pasteClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = NoOpPreferencesStore(),
            scope = pasteScope
        )

        pasteHolder.connectNetEaseCookie("NMTID=a; MUSIC_U=u1; __csrf=c1")
        pasteScope.advanceUntilIdle()
        assertTrue(pasteHolder.uiState.value.netEaseSession.isConnected)
        assertEquals("u1", NetEaseApiClient.extractMusicU(pasteClient.cookie))
        assertEquals("PasteUser", pasteHolder.uiState.value.netEaseSession.account?.nickname)
    }

    @Test
    fun `navigation back stack unwinds multi-hop HOME Library Playlist NowPlaying Lyrics cleanly`() {
        val holder = PlayerStateHolder(initialState = populatedState())
        assertEquals(AppDestination.HOME, holder.uiState.value.currentDestination)

        holder.navigateTo(AppDestination.LIBRARY)
        holder.openLibrarySubView(LibrarySubView.SAVED_ALBUMS)
        holder.openPlaylist(title = "Weekend Mix", playlistId = null)
        holder.navigateTo(AppDestination.NOW_PLAYING)
        holder.openLyrics(LyricsEnterStyle.HORIZONTAL)

        assertEquals(AppDestination.LYRICS, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.NOW_PLAYING, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.PLAYLIST, holder.uiState.value.currentDestination)
        assertEquals("Weekend Mix", holder.uiState.value.selectedPlaylistTitle)

        holder.navigateBack()
        assertEquals(AppDestination.LIBRARY, holder.uiState.value.currentDestination)
        assertEquals(LibrarySubView.SAVED_ALBUMS, holder.uiState.value.librarySubView)

        holder.navigateBack()
        assertEquals(AppDestination.LIBRARY, holder.uiState.value.currentDestination)
        assertNull(holder.uiState.value.librarySubView)

        holder.navigateBack()
        assertEquals(AppDestination.HOME, holder.uiState.value.currentDestination)
        assertTrue(holder.uiState.value.navBackStack.isEmpty())
    }

    @Test
    fun `playFromList playPlaylistAll playPlaylistShuffled queue helpers and toggleLikePlaylist operate on full list`() {
        val holder = PlayerStateHolder()
        val tracks = MockCloudRepository.songs.take(6)

        holder.openLocalSongList(
            title = "Daily Mix",
            overline = "CLOUD PLAYLIST",
            songs = tracks
        )
        assertEquals(6, holder.uiState.value.activePlaylistSongs.size)

        holder.playFromList(tracks, startIndex = 2)
        assertEquals(6, holder.uiState.value.songs.size)
        assertEquals(2, holder.uiState.value.currentSongIndex)
        assertEquals(tracks[2].id, holder.uiState.value.currentSong?.id)

        holder.playPlaylistAll()
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals(tracks[0].id, holder.uiState.value.currentSong?.id)

        val extraA = MockCloudRepository.songs[8]
        val extraB = MockCloudRepository.songs[9]
        holder.addToQueueNext(extraA)
        assertEquals(extraA.id, holder.uiState.value.songs[1].id)
        holder.appendToQueue(extraB)
        assertEquals(extraB.id, holder.uiState.value.songs.last().id)

        holder.playPlaylistShuffled()
        assertTrue(holder.uiState.value.shuffleEnabled)
        assertEquals(6, holder.uiState.value.songs.size)

        val pid = holder.uiState.value.selectedPlaylistId!!
        holder.toggleLikePlaylist(pid)
        assertTrue(holder.uiState.value.isCurrentPlaylistLiked)
        holder.toggleLikePlaylist(pid)
        assertFalse(holder.uiState.value.isCurrentPlaylistLiked)
    }

    @Test
    fun `custom animation speed language switch and disk cache limit cleanup update state`() {
        val diskCache = NoOpDiskCacheManager()
        diskCache.writeCoverCache("cover_1", ByteArray(2 * 1024 * 1024))
        diskCache.writeCoverCache("cover_2", ByteArray(2 * 1024 * 1024))

        val defaultHolder = PlayerStateHolder()
        assertEquals(0, defaultHolder.uiState.value.settings.cacheMB)
        assertEquals(1024, defaultHolder.uiState.value.settings.maxCacheMB)

        val holder = PlayerStateHolder(diskCacheManager = diskCache)
        assertEquals(4, holder.uiState.value.settings.cacheMB)

        holder.setCustomAnimationSpeed(2.2f)
        assertEquals(AnimationSpeedPreset.CUSTOM, holder.uiState.value.settings.animationSpeedPreset)
        assertEquals(2.2f, holder.uiState.value.settings.customAnimationSpeed, 0.001f)
        assertTrue(
            MotionConfig(
                holder.uiState.value.settings.animationSpeedPreset,
                holder.uiState.value.settings.customAnimationSpeed
            ).durationScale < 0.6f
        )

        holder.setAppLanguage(AppLanguage.CHINESE)
        assertEquals(AppLanguage.CHINESE, holder.uiState.value.settings.appLanguage)

        holder.setMaxCacheMB(128)
        assertEquals(128, holder.uiState.value.settings.maxCacheMB)
        diskCache.writeCoverCache("cover_3", ByteArray(150 * 1024 * 1024))
        holder.setMaxCacheMB(128)
        assertTrue(holder.uiState.value.cacheBytes <= 128L * 1024L * 1024L)

        holder.clearAudioCache()
        assertEquals(0L, holder.uiState.value.cacheBytes)
        assertEquals(0, holder.uiState.value.settings.cacheMB)
    }

    @Test
    fun `remote track retries fallback quality on error and never silently skips when all tiers fail`() = runTest {
        val requestedLevels = mutableListOf<String>()
        val http = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
                if (url.endsWith("/eapi/song/enhance/player/url/v1")) {
                    val lvl = when (requestedLevels.size) {
                        0 -> "hires"
                        1 -> "lossless"
                        2 -> "exhigh"
                        else -> "standard"
                    }
                    requestedLevels.add(lvl)
                    return HttpResponse(
                        200,
                        """{"data":[{"url":"http://m701.music.126.net/$lvl.flac","br":1411000,"level":"$lvl","type":"flac"}]}"""
                    )
                }
                return HttpResponse(200, """{"code":200}""")
            }
        }
        val client = NetEaseApiClient(http, connectionMode = NetEaseConnectionMode.DIRECT)
        val audioEngine = RecordingAudioEngine()
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val remoteSongs = listOf(
            Song(
                id = "netease_1001",
                remoteId = "1001",
                title = "Track One",
                artist = "Artist 1",
                album = "Album 1",
                durationSec = 200,
                source = SourceType.NETEASE,
                quality = AudioQuality.HI_RES,
                coverIndex = 0
            ),
            Song(
                id = "netease_1002",
                remoteId = "1002",
                title = "Track Two",
                artist = "Artist 2",
                album = "Album 2",
                durationSec = 210,
                source = SourceType.NETEASE,
                quality = AudioQuality.FLAC,
                coverIndex = 1
            )
        )
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(songs = remoteSongs, currentSongIndex = -1),
            repository = AggregatedMusicRepository(listOf(NetEaseMusicProvider(client))),
            netEaseClient = client,
            audioEngine = audioEngine,
            preferencesStore = NoOpPreferencesStore(),
            scope = testScope
        )

        holder.playFromList(remoteSongs, startIndex = 0)
        testScope.advanceUntilIdle()
        assertEquals("netease_1001", holder.uiState.value.currentSong?.id)
        assertEquals("http://m701.music.126.net/hires.flac", audioEngine.lastPlayedUrl)

        // While streaming remote track, hardware clock feeds currentExactPlaybackSec, and remote tickPlayback never fake-advances
        audioEngine.mockPositionSec = 12.34f
        assertEquals(12.34f, holder.currentExactPlaybackSec(), 0.001f)
        audioEngine.playing = false
        holder.tickPlayback(0.25f)
        assertEquals(0f, holder.playbackPositionSec.value, 0.001f)

        // Fail every tier sequentially -> should retry until all 4 tiers exhausted, NEVER skip to Track Two
        repeat(4) {
            audioEngine.onError?.invoke("Premature stream EOF")
            testScope.advanceUntilIdle()
        }
        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertEquals("netease_1001", holder.uiState.value.currentSong?.id)
        assertFalse(holder.uiState.value.isPlaying)
        assertFalse(holder.uiState.value.isStreamBuffering)
        assertTrue(!holder.uiState.value.netEaseSession.lastError.isNullOrBlank())
        assertTrue(audioEngine.playedUrls.size >= 4)
    }

    @Test
    fun `hierarchical back nav skips sibling tabs and openArtist openAlbum fetch real covers`() = runTest {
        val http = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/v1/artist") -> HttpResponse(
                    200,
                    """{"artist":{"id":51,"name":"Singer","picUrl":"http://img/real_singer.jpg"},"hotSongs":[{"id":91,"name":"Hit","ar":[{"id":51,"name":"Singer"}],"al":{"id":61,"name":"Al"},"dt":180000}]}"""
                )
                url.endsWith("/eapi/v1/album/61") -> HttpResponse(
                    200,
                    """{"album":{"id":61,"name":"RealAlbum","picUrl":"http://img/real_album.jpg"},"songs":[{"id":92,"name":"Side A","ar":[{"id":51,"name":"Singer"}],"al":{"id":61,"name":"RealAlbum"},"dt":180000}]}"""
                )
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val client = NetEaseApiClient(http, connectionMode = NetEaseConnectionMode.DIRECT)
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            initialState = populatedState(),
            repository = AggregatedMusicRepository(listOf(NetEaseMusicProvider(client))),
            netEaseClient = client,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = NoOpPreferencesStore(),
            scope = testScope
        )

        // Switching tabs Search -> Library -> Me -> Settings should unwind Settings -> Me -> Home (never Library/Search)
        holder.navigateTo(AppDestination.SEARCH)
        holder.navigateTo(AppDestination.LIBRARY)
        holder.navigateTo(AppDestination.ME)
        holder.navigateTo(AppDestination.SETTINGS)
        assertEquals(AppDestination.SETTINGS, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.ME, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.HOME, holder.uiState.value.currentDestination)

        // openArtist & openAlbum replace passed cover with real fetched avatar/cover
        holder.navigateTo(AppDestination.LIBRARY)
        holder.openArtist("51", "Singer", coverUrl = "http://img/old_track.jpg")
        testScope.advanceUntilIdle()
        assertEquals("https://img/real_singer.jpg", holder.uiState.value.selectedPlaylistCoverUrl)

        holder.openAlbum("61", "RealAlbum", coverUrl = null)
        testScope.advanceUntilIdle()
        assertEquals("https://img/real_album.jpg", holder.uiState.value.selectedPlaylistCoverUrl)

        holder.navigateTo(AppDestination.NOW_PLAYING)
        holder.openLyrics(LyricsEnterStyle.VERTICAL)
        assertEquals(AppDestination.LYRICS, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.NOW_PLAYING, holder.uiState.value.currentDestination)

        holder.navigateBack()
        assertEquals(AppDestination.PLAYLIST, holder.uiState.value.currentDestination)

        // Hierarchical 4-tab scroll triggers, app font & autoClearCacheOnExit
        holder.triggerTabScrollToTop(AppDestination.HOME)
        holder.triggerTabScrollToTop(AppDestination.SEARCH)
        holder.triggerTabScrollToTop(AppDestination.LIBRARY)
        holder.triggerTabScrollToTop(AppDestination.ME)
        assertEquals(1, holder.uiState.value.homeScrollToTopTrigger)
        assertEquals(1, holder.uiState.value.searchScrollToTopTrigger)
        assertEquals(1, holder.uiState.value.libraryScrollToTopTrigger)
        assertEquals(1, holder.uiState.value.meScrollToTopTrigger)

        holder.setAppFont("MiSans", "/system/fonts/MiSans.ttf")
        assertEquals("MiSans", holder.uiState.value.settings.selectedFontName)
        assertEquals("/system/fonts/MiSans.ttf", holder.uiState.value.settings.selectedFontPath)

        holder.updateSettings { copy(autoClearCacheOnExit = true) }
        assertTrue(holder.uiState.value.settings.autoClearCacheOnExit)
    }

    @Test
    fun `AppVersion is 0_5_1-alpha and Bilibili QR cookie fav sync and multi-source search work cleanly`() = runTest {
        assertEquals("0.5.1-alpha", AppVersion.NAME)
        assertEquals(0xFFFB7299L, SourceType.BILIBILI.dotColorHex)

        val netEaseHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/cloudsearch/pc") -> HttpResponse(
                    200,
                    """{"result":{"songs":[{"id":101,"name":"NetEase Hit","ar":[{"id":11,"name":"NE Artist"}],"al":{"id":21,"name":"NE Album"},"dt":200000}]}}"""
                )
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "a".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "b".repeat(32) + ".png"
        val biliHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = when {
                url.contains("/x/frontend/finger/spi") ->
                    HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/qrcode/generate") ->
                    HttpResponse(200, """{"code":0,"data":{"qrcode_key":"bili_qr_1","url":"https://passport.bilibili.com/scan?key=bili_qr_1"}}""")
                url.contains("/qrcode/poll") ->
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"code":0,"message":"ok"}}""",
                        cookies = listOf("SESSDATA=qr_sess_99; Path=/", "DedeUserID=888001; Path=/")
                    )
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"isLogin":true,"mid":888001,"uname":"BiliMaster","face":"http://i0.hdslb.com/bfs/face/m.jpg","vip":{"type":2},"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}"""
                    )
                url.contains("/x/v3/fav/folder/created/list-all") ->
                    HttpResponse(200, """{"code":0,"data":{"list":[{"id":301,"title":"My Bili Music","media_count":5}]}}""")
                url.contains("/x/web-interface/wbi/search/type") && url.contains("search_type=video") ->
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"result":[{"bvid":"BV1xx411c7mD","title":"Bili Cover","author":"UPMaster","mid":888001,"pic":"//i0.hdslb.com/bfs/pic.jpg","duration":"03:20"}]}}"""
                    )
                else -> HttpResponse(200, """{"code":0,"data":{}}""")
            }

            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                HttpResponse(200, """{"code":0}""")
        }

        val neClient = NetEaseApiClient(netEaseHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val biliClient = BiliApiClient(biliHttp)
        val repo = AggregatedMusicRepository(
            listOf(
                NetEaseMusicProvider(neClient),
                BiliMusicProvider(biliClient)
            )
        )
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = repo,
            netEaseClient = neClient,
            biliClient = biliClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = NoOpPreferencesStore(),
            scope = testScope
        )

        holder.startBiliQrLogin()
        testScope.advanceUntilIdle()
        assertTrue(holder.uiState.value.biliSession.isConnected)
        assertEquals(888001L, holder.uiState.value.biliSession.account?.mid)
        assertEquals("BiliMaster", holder.uiState.value.biliSession.account?.uname)
        val biliGroup = holder.uiState.value.sourcePlaylistGroups.first { it.source == SourceType.BILIBILI }
        assertEquals("My Bili Music", biliGroup.items.single().title)

        holder.disconnectBili()
        assertFalse(holder.uiState.value.biliSession.isConnected)
        assertNull(holder.uiState.value.biliSession.account)
        assertTrue(holder.uiState.value.sourcePlaylistGroups.none { it.source == SourceType.BILIBILI })

        holder.connectBiliCookie("SESSDATA=pasted_sess; DedeUserID=888001")
        testScope.advanceUntilIdle()
        assertTrue(holder.uiState.value.biliSession.isConnected)

        holder.performSearch("Music")
        testScope.advanceUntilIdle()
        val sourcesInSearch = holder.uiState.value.searchResults.map { it.source }.toSet()
        assertTrue(SourceType.NETEASE in sourcesInSearch)
        assertTrue(SourceType.BILIBILI in sourcesInSearch)
    }

    @Test
    fun `Pass 3 covers EQ ReplayGain LUFS lyrics offset syncLike cross-source switch preload coverPreloader and watchdog`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "a".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "b".repeat(32) + ".png"
        val fetchedLyricsIds = mutableListOf<String>()
        val preloadedCovers = mutableListOf<String>()
        var netEaseLiked = false
        var biliLiked = false

        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.contains("/eapi/radio/like") -> {
                    netEaseLiked = true
                    HttpResponse(200, """{"code":200}""")
                }
                url.endsWith("/eapi/cloudsearch/pc") -> HttpResponse(
                    200,
                    """{"result":{"songs":[{"id":555,"name":"Shared Song","ar":[{"id":1,"name":"Shared Artist"}],"al":{"id":2,"name":"NE Al","picUrl":"http://img/ne_alt.jpg"},"dt":200000}]}}"""
                )
                url.endsWith("/eapi/song/enhance/player/url/v1") -> HttpResponse(
                    200,
                    """{"data":[{"url":"http://m701.music.126.net/alt.flac","br":1411000,"level":"lossless","type":"flac"}]}"""
                )
                url.endsWith("/eapi/song/lyric/v1") -> {
                    fetchedLyricsIds.add("ne")
                    HttpResponse(200, """{"lrc":{"lyric":"[00:01.00]Alt line"}}""")
                }
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val biliHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":true,"mid":10,"uname":"U","wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/web-interface/wbi/view") -> HttpResponse(200, """{"code":0,"data":{"cid":222}}""")
                url.contains("/x/player/wbi/playurl") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"dash":{"audio":[{"id":30280,"bandwidth":320000,"baseUrl":"https://upos-sz-mirrorcos.bilivideo.com/bili.m4a"}]}}}"""
                )
                url.contains("/x/web-interface/wbi/search/type") && url.contains("search_type=video") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"result":[{"bvid":"BV1bb411b7bB","title":"Shared Song","author":"Bili Artist","mid":10,"pic":"//i0.hdslb.com/bfs/bili_alt.jpg","duration":"03:20"}]}}"""
                )
                url.contains("/x/player/wbi/v2") -> HttpResponse(200, """{"code":0,"data":{"subtitle":{"subtitles":[]}}}""")
                else -> HttpResponse(200, """{"code":0}""")
            }

            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
                if (url.contains("/archive/like")) biliLiked = true
                return HttpResponse(200, """{"code":0}""")
            }
        }

        val neClient = NetEaseApiClient(neHttp, cookie = "MUSIC_U=u1", connectionMode = NetEaseConnectionMode.DIRECT)
        val biliClient = BiliApiClient(biliHttp, cookie = "SESSDATA=s1; bili_jct=csrf1; DedeUserID=10")
        val repo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient), BiliMusicProvider(biliClient)))
        val audioEngine = RecordingAudioEngine().apply { autoPrepare = true }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val biliSongA = Song(
            id = "bili_BV1aa411a7aA",
            remoteId = "BV1aa411a7aA",
            title = "Shared Song",
            artist = "Shared Artist",
            album = "Al",
            durationSec = 200,
            source = SourceType.BILIBILI,
            quality = AudioQuality.HQ,
            coverIndex = 0,
            coverUrl = "https://img/a.jpg"
        )
        val netEaseSongB = Song(
            id = "netease_555",
            remoteId = "555",
            title = "Shared Song",
            artist = "Shared Artist",
            album = "NE Al",
            durationSec = 200,
            source = SourceType.NETEASE,
            quality = AudioQuality.FLAC,
            coverIndex = 1,
            coverUrl = "https://img/b.jpg"
        )
        val prefs = NoOpPreferencesStore().apply {
            saveSession(
                StoredSession(
                    netEaseCookie = "MUSIC_U=u1",
                    userId = 1L,
                    nickname = "NE",
                    biliCookie = "SESSDATA=s1; bili_jct=csrf1; DedeUserID=10",
                    biliMid = 10L,
                    biliUname = "U"
                )
            )
        }
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(
                songs = listOf(biliSongA, netEaseSongB),
                currentSongIndex = -1,
                netEaseSession = NetEaseSessionState(isConnected = true),
                biliSession = BiliSessionState(isConnected = true)
            ),
            repository = repo,
            netEaseClient = neClient,
            biliClient = biliClient,
            audioEngine = audioEngine,
            preferencesStore = prefs,
            scope = testScope
        )
        holder.coverPreloader = { url, _ -> preloadedCovers.add(url) }

        // 10-band EQ + ReplayGain LUFS target/tolerance
        holder.setEqEnabled(true)
        holder.setEqBand(2, 4.5f)
        assertTrue(holder.uiState.value.settings.eqEnabled)
        assertEquals(4.5f, holder.uiState.value.settings.eqBandsDb[2], 0.001f)
        assertEquals("Custom", holder.uiState.value.settings.eqPresetName)
        assertTrue(audioEngine.lastEqEnabled)

        val bassBands = listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 1f, 2f, 2f)
        holder.applyEqPreset("Bass", bassBands)
        assertEquals("Bass", holder.uiState.value.settings.eqPresetName)
        assertEquals(bassBands, audioEngine.lastEqBands)

        holder.updateSettings { copy(replayGain = true) }
        holder.setReplayGainTargetLufs(-16f)
        holder.setReplayGainToleranceLufs(3.5f)
        assertTrue(audioEngine.lastReplayGainEnabled)
        assertEquals(-16f, audioEngine.lastTargetLufs, 0.001f)
        assertEquals(3.5f, audioEngine.lastToleranceLufs, 0.001f)

        // Play Bilibili track -> bitrate/format updated + adjacent preloaded + lyrics offset
        holder.playSong(0)
        testScope.advanceUntilIdle()
        val updatedA = holder.uiState.value.currentSong!!
        assertEquals(AudioQuality.SQ, updatedA.quality)
        assertEquals(320, updatedA.bitrateKbps)
        assertEquals("M4A", updatedA.formatLabel)
        assertTrue("Expected adjacent preload for song B cover", "https://img/b.jpg" in preloadedCovers)

        holder.adjustLyricsOffsetMs(-90)
        assertEquals(-90, holder.uiState.value.lyricsOffsetMs)
        holder.resetLyricsOffsetMs()
        assertEquals(0, holder.uiState.value.lyricsOffsetMs)
        holder.adjustLyricsOffsetMs(60)
        assertEquals(60, holder.uiState.value.lyricsOffsetMs)

        // Cross-platform Like sync
        holder.syncLikeToPlatforms(updatedA, appLiked = true, syncNetEase = false, syncBilibili = true)
        testScope.advanceUntilIdle()
        assertTrue(updatedA.id in holder.uiState.value.likedSongIds)
        assertTrue(biliLiked)

        // Alternative sources search & switch
        holder.loadAlternativeSourcesForCurrent()
        testScope.advanceUntilIdle()
        assertTrue(holder.uiState.value.alternativeSources.any { it.source == SourceType.NETEASE })
        holder.switchCurrentSongSource(netEaseSongB)
        testScope.advanceUntilIdle()
        assertEquals("netease_555", holder.uiState.value.currentSong?.id)
        assertEquals(0, holder.uiState.value.lyricsOffsetMs)

        holder.syncLikeToPlatforms(netEaseSongB, appLiked = true, syncNetEase = true, syncBilibili = false)
        testScope.advanceUntilIdle()
        assertTrue(netEaseLiked)

        // Cover preloader awaited when opening artist detail
        holder.openArtist("1", "Shared Artist", coverUrl = "https://img/artist_x.jpg")
        testScope.advanceUntilIdle()
        assertTrue("https://img/artist_x.jpg" in preloadedCovers)

        // Watchdog resumes once at 12 silent ticks
        audioEngine.playing = false
        val beforeResumes = audioEngine.resumeCount
        repeat(12) { holder.tickPlayback(0.25f) }
        assertEquals(beforeResumes + 1, audioEngine.resumeCount)
    }

    @Test
    fun `reorderSource updates sourceOrder reorders Library sourcePlaylistGroups persists and keeps synced order`() = runTest {
        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, """{"code":200}""")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) = when {
                url.endsWith("/eapi/nuser/account/get") -> HttpResponse(
                    200,
                    """{"code":200,"profile":{"userId":1,"nickname":"NE"}}"""
                )
                url.endsWith("/eapi/user/playlist") -> HttpResponse(
                    200,
                    """{"playlist":[{"id":9001,"name":"NE Playlist","trackCount":5,"coverImgUrl":"http://img/ne_pl.jpg"}]}"""
                )
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val biliHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"isLogin":true,"mid":10,"uname":"Bili"}}"""
                )
                url.contains("/x/v3/fav/folder/created/list-all") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"list":[{"id":301,"title":"Bili Fav","media_count":4,"cover":"http://i0.hdslb.com/bfs/fav.jpg"}]}}"""
                )
                else -> HttpResponse(200, """{"code":0,"data":{}}""")
            }
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                HttpResponse(200, """{"code":0}""")
        }

        val neClient = NetEaseApiClient(neHttp, cookie = "MUSIC_U=u1", connectionMode = NetEaseConnectionMode.DIRECT)
        val biliClient = BiliApiClient(biliHttp, cookie = "SESSDATA=s1; DedeUserID=10")
        val repo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient), BiliMusicProvider(biliClient)))
        val prefs = NoOpPreferencesStore().apply {
            saveSession(
                StoredSession(
                    netEaseCookie = "MUSIC_U=u1",
                    userId = 1L,
                    nickname = "NE",
                    biliCookie = "SESSDATA=s1; DedeUserID=10",
                    biliMid = 10L,
                    biliUname = "Bili"
                )
            )
        }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = repo,
            netEaseClient = neClient,
            biliClient = biliClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = prefs,
            scope = testScope
        )
        testScope.advanceUntilIdle()

        assertEquals(listOf(SourceType.NETEASE, SourceType.BILIBILI, SourceType.QQMUSIC), holder.uiState.value.sourceOrder)
        assertEquals(
            listOf(SourceType.NETEASE, SourceType.BILIBILI),
            holder.uiState.value.sourcePlaylistGroups.map { it.source }
        )

        holder.reorderSource(0, 1)
        assertEquals(listOf(SourceType.BILIBILI, SourceType.NETEASE, SourceType.QQMUSIC), holder.uiState.value.sourceOrder)
        assertEquals(
            listOf(SourceType.BILIBILI, SourceType.NETEASE),
            holder.uiState.value.sourcePlaylistGroups.map { it.source }
        )
        assertEquals(listOf(SourceType.BILIBILI, SourceType.NETEASE, SourceType.QQMUSIC), prefs.loadSourceOrder())

        holder.syncNetEaseData()
        holder.syncBiliData()
        testScope.advanceUntilIdle()
        assertEquals(
            listOf(SourceType.BILIBILI, SourceType.NETEASE),
            holder.uiState.value.sourcePlaylistGroups.map { it.source }
        )

        // New PlayerStateHolder restores persisted source order
        val restoredScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val restored = PlayerStateHolder(
            repository = repo,
            netEaseClient = neClient,
            biliClient = biliClient,
            audioEngine = RecordingAudioEngine(),
            preferencesStore = prefs,
            scope = restoredScope
        )
        restoredScope.advanceUntilIdle()
        assertEquals(listOf(SourceType.BILIBILI, SourceType.NETEASE, SourceType.QQMUSIC), restored.uiState.value.sourceOrder)
        assertEquals(
            listOf(SourceType.BILIBILI, SourceType.NETEASE),
            restored.uiState.value.sourcePlaylistGroups.map { it.source }
        )
    }

    @Test
    fun `Bilibili alternative source search extracts bracketed title via regex`() = runTest {
        val repo = AggregatedMusicRepository(emptyList())
        val biliSong1 = Song(
            id = "b1",
            title = "【洛天依原创/初投稿】《譬如我》| 可那些没有天赋的人呢？",
            artist = "某UP主",
            album = "Bilibili",
            durationSec = 240,
            source = SourceType.BILIBILI,
            quality = AudioQuality.HI_RES,
            coverIndex = 0,
            remoteId = "BV1abc"
        )
        assertEquals("譬如我", repo.extractAlternativeSearchQuery(biliSong1))

        val biliSong2 = biliSong1.copy(
            id = "b2",
            title = "ChiliChill「辞职信」广州Live版",
            artist = "ChiliChill"
        )
        assertEquals("辞职信", repo.extractAlternativeSearchQuery(biliSong2))

        val biliSong3 = biliSong1.copy(
            id = "b3",
            title = "【4K完整版】晴天 (Live) - 周杰伦",
            artist = "搬运号"
        )
        assertEquals("晴天", repo.extractAlternativeSearchQuery(biliSong3))

        var searchedQuery: String? = null
        val neClient = NetEaseApiClient(
            object : HttpClient {
                override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(404, "")
                override suspend fun postForm(
                    url: String,
                    form: Map<String, String>,
                    headers: Map<String, String>
                ): HttpResponse {
                    return if (url.endsWith("/eapi/cloudsearch/pc")) {
                        searchedQuery = url
                        HttpResponse(200, """{"code":200,"result":{"songs":[{"id":123,"name":"譬如我","ar":[{"id":1,"name":"洛天依"}],"al":{"id":2,"name":"专辑"},"dt":240000}]}}""")
                    } else {
                        HttpResponse(404, "")
                    }
                }
            },
            connectionMode = NetEaseConnectionMode.DIRECT
        )
        val searchRepo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient)))
        val alts = searchRepo.findAlternativeSources(biliSong1)
        assertTrue(searchedQuery != null)
        assertEquals(2, alts.size)
        assertEquals("譬如我", alts[1].title)
    }

    @Test
    fun `premature mid-stream EOF retries stream and seeks back to resume position`() = runTest {
        var playUrlResolves = 0
        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(404, "")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
                if (url.endsWith("/eapi/song/enhance/player/url/v1")) {
                    playUrlResolves++
                    return HttpResponse(
                        200,
                        """{"code":200,"data":[{"id":555,"url":"https://cdn.example.com/track_$playUrlResolves.flac","br":999000,"type":"flac","level":"lossless"}]}"""
                    )
                }
                if (url.endsWith("/eapi/song/lyric/v1")) {
                    return HttpResponse(200, """{"code":200,"lrc":{"lyric":""}}""")
                }
                return HttpResponse(404, "")
            }
        }
        val neClient = NetEaseApiClient(neHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val repo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient)))
        val audio = RecordingAudioEngine().apply { autoPrepare = true }
        val track = Song(
            id = "netease_555",
            title = "Long Track",
            artist = "Artist",
            album = "Album",
            durationSec = 268,
            source = SourceType.NETEASE,
            quality = AudioQuality.FLAC,
            coverIndex = 0,
            remoteId = "555"
        )
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(songs = listOf(track)),
            repository = repo,
            netEaseClient = neClient,
            audioEngine = audio,
            scope = testScope
        )
        holder.playSong(0)
        testScope.advanceUntilIdle()
        assertEquals(1, playUrlResolves)
        assertEquals("https://cdn.example.com/track_1.flac", audio.playedUrls.last())

        // Simulate premature mid-stream EOF at 115.7s
        audio.onPrematureEof?.invoke(115.7f)
        testScope.advanceUntilIdle()

        assertEquals(0, holder.uiState.value.currentSongIndex)
        assertTrue(holder.uiState.value.isPlaying)
        assertEquals(2, playUrlResolves)
        assertEquals("https://cdn.example.com/track_2.flac", audio.playedUrls.last())
        assertEquals(115.7f, audio.mockPositionSec, 0.01f)
        assertEquals(115.7f, holder.playbackPositionSec.value, 0.01f)
    }

    @Test
    fun `next Bilibili track audio stream is pre-cached during current track playback`() = runTest {
        val tempDir = Files.createTempDirectory("cr_precache_test").toFile()
        val cachedRequests = mutableListOf<Triple<String, String, Map<String, String>>>()
        val fakeCacheManager = object : DiskCacheManager {
            override fun measureCacheBytes(): Long = 0L
            override fun writeCoverCache(key: String, bytes: ByteArray) {}
            override fun readCoverCache(key: String): ByteArray? = null
            override suspend fun cacheAudioStream(
                songId: String,
                url: String,
                maxBytes: Long,
                headers: Map<String, String>
            ): File {
                cachedRequests.add(Triple(songId, url, headers))
                return File(tempDir, "$songId.audio").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            }
            override fun enforceLimit(maxBytes: Long): Long = 0L
            override fun clearAll(): Long = 0L
        }

        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(404, "")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                when {
                    url.endsWith("/eapi/song/enhance/player/url/v1") ->
                        HttpResponse(200, """{"code":200,"data":[{"id":101,"url":"https://ne.example.com/101.mp3","br":320000,"type":"mp3","level":"exhigh"}]}""")
                    url.endsWith("/eapi/song/lyric/v1") ->
                        HttpResponse(200, """{"code":200,"lrc":{"lyric":""}}""")
                    else -> HttpResponse(404, "")
                }
        }
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "c".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "d".repeat(32) + ".png"
        val biliHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) =
                when {
                    url.contains("/x/frontend/finger/spi") ->
                        HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                    url.contains("/x/web-interface/nav") ->
                        HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                    url.contains("/x/web-interface/wbi/view") || url.contains("/x/web-interface/view") ->
                        HttpResponse(200, """{"code":0,"data":{"bvid":"BV1next","aid":99,"cid":7777,"title":"Next Bili"}}""")
                    url.contains("/x/player/wbi/playurl") ->
                        HttpResponse(200, """{"code":0,"data":{"dash":{"audio":[{"id":30280,"baseUrl":"https://upos.bilivideo.com/next_7777.m4s","bandwidth":192000,"codecs":"mp4a.40.2"}]}}}""")
                    else -> HttpResponse(404, "")
                }
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                HttpResponse(404, "")
        }
        val repo = AggregatedMusicRepository(
            listOf(
                NetEaseMusicProvider(NetEaseApiClient(neHttp, connectionMode = NetEaseConnectionMode.DIRECT)),
                BiliMusicProvider(BiliApiClient(biliHttp))
            )
        )
        val song1 = Song("s1", "First NE", "A", "Al", 180, SourceType.NETEASE, AudioQuality.SQ, 0, remoteId = "101")
        val song2 = Song("bili_BV1next_7777", "Next Bili", "UP", "Bilibili", 200, SourceType.BILIBILI, AudioQuality.HQ, 1, remoteId = "BV1next:7777")
        val audio = RecordingAudioEngine().apply { autoPrepare = true }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            initialState = PlayerUiState(songs = listOf(song1, song2)),
            repository = repo,
            audioEngine = audio,
            diskCacheManager = fakeCacheManager,
            scope = testScope
        )
        holder.playSong(0)
        testScope.advanceUntilIdle()

        assertTrue(cachedRequests.any { (id, url, hdrs) ->
            id == "bili_BV1next_7777" &&
                url == "https://upos.bilivideo.com/next_7777.m4s" &&
                hdrs["Referer"]?.contains("bilibili.com") == true
        })
        tempDir.deleteRecursively()
    }

    @Test
    fun `resolveArtistAvatars fetches and caches multiple artist avatars in parallel`() = runTest {
        var headCalls = 0
        var searchCalls = 0
        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(404, "")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
                return when {
                    url.endsWith("/eapi/artist/head/info/get") -> {
                        headCalls++
                        HttpResponse(
                            200,
                            """{"code":200,"data":{"artist":{"id":101,"name":"Artist One","avatar":"http://p1.music.126.net/real_101.jpg"}}}"""
                        )
                    }
                    url.endsWith("/eapi/cloudsearch/pc") -> {
                        searchCalls++
                        HttpResponse(
                            200,
                            """{"code":200,"result":{"artists":[{"id":202,"name":"Artist Two","picUrl":"http://p1.music.126.net/real_202.jpg"}]}}"""
                        )
                    }
                    else -> HttpResponse(404, "")
                }
            }
        }
        val neClient = NetEaseApiClient(neHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val repo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient)))
        val holder = PlayerStateHolder(
            repository = repo,
            netEaseClient = neClient,
            audioEngine = RecordingAudioEngine(),
            scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        )
        val multiArtists = listOf(
            ArtistRef(id = "netease_artist_101", name = "Artist One"),
            ArtistRef(id = "", name = "Artist Two")
        )

        val firstPass = holder.resolveArtistAvatars(SourceType.NETEASE, multiArtists)
        assertEquals("https://p1.music.126.net/real_101.jpg", firstPass["netease_artist_101"])
        assertEquals("https://p1.music.126.net/real_202.jpg", firstPass["artist two"])
        assertEquals(1, headCalls)
        assertEquals(1, searchCalls)

        // Second pass hits repository cache without issuing new network calls
        val secondPass = holder.resolveArtistAvatars(SourceType.NETEASE, multiArtists)
        assertEquals(firstPass, secondPass)
        assertEquals(1, headCalls)
        assertEquals(1, searchCalls)
    }

    @Test
    fun `openArtist populates NetEase albums and artist sorting helpers order songs and albums`() = runTest {
        val neHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(404, "")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>) =
                when {
                    url.endsWith("/eapi/v1/artist") -> HttpResponse(
                        200,
                        """{
                          "code": 200,
                          "artist": {"id": 501, "name": "Artist One", "picUrl": "http://img/artist_501.jpg"},
                          "hotSongs": [
                            {"id": 1, "name": "Zebra", "ar": [{"id": 501, "name": "Artist One"}], "al": {"id": 11, "name": "Beta Album"}, "dt": 180000},
                            {"id": 2, "name": "Alpha", "ar": [{"id": 501, "name": "Artist One"}], "al": {"id": 12, "name": "Alpha Album"}, "dt": 200000}
                          ]
                        }"""
                    )
                    url.endsWith("/eapi/artist/albums/501") -> HttpResponse(
                        200,
                        """{
                          "code": 200,
                          "hotAlbums": [
                            {"id": 1001, "name": "Debut", "picUrl": "http://img/debut.jpg", "publishTime": 1500000000000, "size": 12, "type": "专辑", "artist": {"name": "Artist One"}},
                            {"id": 1002, "name": "Encore", "picUrl": "http://img/encore.jpg", "publishTime": 1700000000000, "size": 4, "subType": "EP", "artist": {"name": "Artist One"}},
                            {"id": 1003, "name": "A-Side", "picUrl": "http://img/aside.jpg", "publishTime": 1600000000000, "size": 20, "type": "Single", "artist": {"name": "Artist One"}}
                          ]
                        }"""
                    )
                    else -> HttpResponse(404, "")
                }
        }
        val neClient = NetEaseApiClient(neHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val repo = AggregatedMusicRepository(listOf(NetEaseMusicProvider(neClient)))
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = repo,
            netEaseClient = neClient,
            audioEngine = RecordingAudioEngine(),
            scope = testScope
        )

        holder.openArtist(
            artistId = "netease_artist_501",
            artistName = "Artist One",
            source = SourceType.NETEASE
        )
        testScope.advanceUntilIdle()

        val ui = holder.uiState.value
        assertEquals(SourceType.NETEASE, ui.selectedPlaylistSource)
        assertEquals(2, ui.activePlaylistSongs.size)
        assertEquals(3, ui.activeArtistAlbums.size)

        assertEquals(
            listOf("Encore", "A-Side", "Debut"),
            sortArtistAlbums(ui.activeArtistAlbums, ArtistAlbumSort.NEWEST).map { it.title }
        )
        assertEquals(
            listOf("Debut", "A-Side", "Encore"),
            sortArtistAlbums(ui.activeArtistAlbums, ArtistAlbumSort.OLDEST).map { it.title }
        )
        assertEquals(
            listOf("A-Side", "Debut", "Encore"),
            sortArtistAlbums(ui.activeArtistAlbums, ArtistAlbumSort.TRACK_COUNT).map { it.title }
        )
        assertEquals(
            listOf("A-Side", "Debut", "Encore"),
            sortArtistAlbums(ui.activeArtistAlbums, ArtistAlbumSort.TITLE).map { it.title }
        )

        assertEquals(
            listOf("Zebra", "Alpha"),
            sortArtistSongs(ui.activePlaylistSongs, ArtistSongSort.POPULAR).map { it.title }
        )
        assertEquals(
            listOf("Alpha", "Zebra"),
            sortArtistSongs(ui.activePlaylistSongs, ArtistSongSort.BY_ALBUM).map { it.title }
        )
        assertEquals(
            listOf("Alpha", "Zebra"),
            sortArtistSongs(ui.activePlaylistSongs, ArtistSongSort.TITLE).map { it.title }
        )
    }

    @Test
    fun `openPlaylist and loadMorePlaylistTracks continuously load past 60 tracks without duplicates`() = runTest {
        val allSongs = (1..120).map { i ->
            Song("s_$i", "Track $i", "Artist", "Album", 180, SourceType.NETEASE, AudioQuality.SQ, i % 8, remoteId = "$i")
        }
        val fakeProvider = object : com.oriole.app.backend.core.MusicSourceProvider {
            override val sourceType = SourceType.NETEASE
            override val isConfigured = true
            override suspend fun search(query: String, limit: Int) = emptyList<Song>()
            override suspend fun fetchRecommendations() = com.oriole.app.backend.core.SourceHomeFeed()
            override suspend fun fetchUserPlaylists(userId: Long) = emptyList<SourcePlaylistGroup>()
            override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int) = allSongs.take(limit)
            override suspend fun fetchPlaylistTracksPage(playlistId: String, offset: Int, limit: Int): com.oriole.app.backend.core.PlaylistTrackPage {
                val end = minOf(offset + limit, allSongs.size)
                val slice = if (offset < allSongs.size) allSongs.subList(offset, end) else emptyList()
                return com.oriole.app.backend.core.PlaylistTrackPage(
                    songs = slice,
                    totalCount = allSongs.size,
                    hasMore = end < allSongs.size,
                    nextOffset = end
                )
            }
            override suspend fun resolveStreamUrl(song: Song, quality: QualityPreference, excludedLevels: Set<String>) = null
            override suspend fun fetchLyrics(song: Song) = null
        }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(fakeProvider)),
            audioEngine = RecordingAudioEngine(),
            scope = testScope
        )

        holder.openPlaylist("Big Playlist", "netease_big", SourceType.NETEASE)
        testScope.advanceUntilIdle()
        assertEquals(50, holder.uiState.value.activePlaylistSongs.size)
        assertEquals(120, holder.uiState.value.activePlaylistTotalCount)
        assertTrue(holder.uiState.value.hasMorePlaylistTracks)

        holder.loadMorePlaylistTracks()
        testScope.advanceUntilIdle()
        assertEquals(100, holder.uiState.value.activePlaylistSongs.size)
        assertTrue(holder.uiState.value.hasMorePlaylistTracks)

        holder.loadMorePlaylistTracks()
        testScope.advanceUntilIdle()
        assertEquals(120, holder.uiState.value.activePlaylistSongs.size)
        assertFalse(holder.uiState.value.hasMorePlaylistTracks)
    }

    @Test
    fun `copyright blocked NetEase track falls back to Bilibili sets PlaybackAlert and output switch pauses`() = runTest {
        val blockedSong = Song(
            id = "netease_blocked",
            title = "Blocked Anthem",
            artist = "Singer",
            album = "Album",
            durationSec = 210,
            source = SourceType.NETEASE,
            quality = AudioQuality.SQ,
            coverIndex = 0,
            remoteId = "blocked"
        )
        val biliAlt = Song(
            id = "bili_BV1alt",
            title = "Blocked Anthem",
            artist = "Singer",
            album = "Bilibili",
            durationSec = 211,
            source = SourceType.BILIBILI,
            quality = AudioQuality.HQ,
            coverIndex = 1,
            remoteId = "BV1alt"
        )
        val neProvider = object : com.oriole.app.backend.core.MusicSourceProvider {
            override val sourceType = SourceType.NETEASE
            override val isConfigured = true
            override suspend fun search(query: String, limit: Int) = emptyList<Song>()
            override suspend fun fetchRecommendations() = com.oriole.app.backend.core.SourceHomeFeed()
            override suspend fun fetchUserPlaylists(userId: Long) = emptyList<SourcePlaylistGroup>()
            override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int) = emptyList<Song>()
            override suspend fun resolveStreamUrl(song: Song, quality: QualityPreference, excludedLevels: Set<String>) =
                com.oriole.app.backend.core.StreamSource("https://ne/trial.mp3", 128000, AudioQuality.HQ, "MP3", isPreviewOnly = true)
            override suspend fun fetchLyrics(song: Song) =
                ParsedLyrics(listOf(LyricLine(0, "Plain line", "", 0f, 1f)), isWordByWord = false, isSynced = false)
        }
        val biliProvider = object : com.oriole.app.backend.core.MusicSourceProvider {
            override val sourceType = SourceType.BILIBILI
            override val isConfigured = true
            override suspend fun search(query: String, limit: Int) = listOf(biliAlt)
            override suspend fun fetchRecommendations() = com.oriole.app.backend.core.SourceHomeFeed()
            override suspend fun fetchUserPlaylists(userId: Long) = emptyList<SourcePlaylistGroup>()
            override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int) = emptyList<Song>()
            override suspend fun resolveStreamUrl(song: Song, quality: QualityPreference, excludedLevels: Set<String>) =
                com.oriole.app.backend.core.StreamSource("https://upos.bilivideo.com/full.m4s", 320000, AudioQuality.SQ, "M4A")
            override suspend fun fetchLyrics(song: Song) = null
        }

        val audio = RecordingAudioEngine().apply { autoPrepare = true }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(neProvider, biliProvider)),
            audioEngine = audio,
            scope = testScope
        )

        holder.playSong(blockedSong)
        testScope.advanceUntilIdle()

        assertEquals("https://upos.bilivideo.com/full.m4s", audio.lastPlayedUrl)
        assertEquals(SourceType.BILIBILI, holder.uiState.value.currentSong?.source)
        val alert = holder.uiState.value.playbackAlert
        assertEquals(PlaybackAlertKind.SWITCHED_TO_ALTERNATIVE, alert?.kind)
        assertEquals(SourceType.NETEASE, alert?.originalSource)
        assertEquals(SourceType.BILIBILI, alert?.fallbackSource)

        // Plain/unsynced lyrics should not seek on tap
        audio.mockPositionSec = 10f
        holder.seekTo(10f)
        holder.seekToLyricLine(0)
        assertEquals(10f, holder.playbackPositionSec.value, 0.01f)

        // Output device switch callback should pause active playback
        audio.onPauseRequestedBySystem?.invoke("becoming_noisy")
        assertFalse(holder.uiState.value.isPlaying)
        assertTrue(audio.pauseCount >= 1)
    }

    @Test
    fun `unavailable track without alternative surfaces UNAVAILABLE_NO_ALTERNATIVE PlaybackAlert`() = runTest {
        val unavailable = Song(
            id = "netease_none",
            title = "Rare Track",
            artist = "Unknown",
            album = "Album",
            durationSec = 180,
            source = SourceType.NETEASE,
            quality = AudioQuality.HQ,
            coverIndex = 0,
            remoteId = "none"
        )
        val neProvider = object : com.oriole.app.backend.core.MusicSourceProvider {
            override val sourceType = SourceType.NETEASE
            override val isConfigured = true
            override suspend fun search(query: String, limit: Int) = emptyList<Song>()
            override suspend fun fetchRecommendations() = com.oriole.app.backend.core.SourceHomeFeed()
            override suspend fun fetchUserPlaylists(userId: Long) = emptyList<SourcePlaylistGroup>()
            override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int) = emptyList<Song>()
            override suspend fun resolveStreamUrl(song: Song, quality: QualityPreference, excludedLevels: Set<String>) = null
            override suspend fun fetchLyrics(song: Song) = null
        }
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(neProvider)),
            audioEngine = RecordingAudioEngine(),
            scope = testScope
        )
        holder.playSong(unavailable)
        testScope.advanceUntilIdle()

        assertFalse(holder.uiState.value.isPlaying)
        assertEquals(PlaybackAlertKind.UNAVAILABLE_NO_ALTERNATIVE, holder.uiState.value.playbackAlert?.kind)
        holder.dismissPlaybackAlert()
        assertNull(holder.uiState.value.playbackAlert)
    }

    @Test
    fun `QQ Music cookie sign in persists session syncs playlists plays stream and syncs likes`() = runTest {
        var likedRequested = false
        val fakeHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): HttpResponse = HttpResponse(404, "")
            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse =
                HttpResponse(404, "")
            override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): HttpResponse {
                return when {
                    jsonBody.contains("GetLoginUserInfo") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"info":{"nick":"QQUser","headpic":"https://example.com/u.jpg"}}}}"""
                    )
                    jsonBody.contains("SRFVipQuery_V2") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"infoMap":{"123456":{"HugeVip":0,"iVipFlag":1}}}}}"""
                    )
                    jsonBody.contains("GetPlaylistByUin") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"v_playlist":[{"tid":9001,"dissName":"QQ Favorites","songNum":15}]}}}"""
                    )
                    jsonBody.contains("DoSearchForQQMusicLite") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"body":{"item_song":[{"id":97773,"mid":"0039MnYb0qxYhV","name":"晴天","interval":269,"singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}],"album":{"mid":"000MkMni19ClKG","name":"叶惠美"},"file":{"media_mid":"0039MnYb0qxYhV","size_flac":25000000}}]},"meta":{"sum":1,"nextpage":0}}}}"""
                    )
                    jsonBody.contains("UrlGetVkey") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"sip":["http://sjy6.stream.qqmusic.qq.com/"],"midurlinfo":[{"songmid":"0039MnYb0qxYhV","purl":"F0000039MnYb0qxYhV0039MnYb0qxYhV.flac?vkey=VIP1"}]}}}"""
                    )
                    jsonBody.contains("AddSonglist") -> {
                        likedRequested = true
                        HttpResponse(200, """{"code":0,"req_0":{"code":0,"data":{"retCode":0}}}""")
                    }
                    jsonBody.contains("uniform_get_Dissinfo") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"songlist":[{"id":97773,"mid":"0039MnYb0qxYhV","name":"晴天","interval":269,"singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}],"album":{"mid":"000MkMni19ClKG","name":"叶惠美"},"file":{"media_mid":"0039MnYb0qxYhV","size_flac":25000000}}]}}}"""
                    )
                    else -> HttpResponse(200, """{"code":0,"req_0":{"code":0,"data":{}}}""")
                }
            }
        }

        val prefs = NoOpPreferencesStore()
        val qqClient = QqMusicApiClient(fakeHttp)
        val qqProvider = QqMusicProvider(qqClient)
        val repo = AggregatedMusicRepository(listOf(qqProvider))
        val audio = RecordingAudioEngine()
        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = repo,
            qqClient = qqClient,
            audioEngine = audio,
            preferencesStore = prefs,
            scope = testScope
        )
        testScope.advanceUntilIdle()

        holder.connectQqWithCookie("uin=123456; qm_keyst=KEY_VIP; tmeLoginType=2")
        testScope.advanceUntilIdle()

        assertTrue(holder.uiState.value.qqSession.isConnected)
        assertEquals("QQUser", holder.uiState.value.qqSession.account?.nickname)
        assertTrue(holder.uiState.value.qqSession.account?.isVip == true)
        assertEquals("green", holder.uiState.value.qqSession.account?.vipLevel)
        assertEquals("123456", prefs.loadSession().qqUserId)

        val qqGroup = holder.uiState.value.sourcePlaylistGroups.firstOrNull { it.source == SourceType.QQMUSIC }
        assertTrue(qqGroup != null && qqGroup.items.any { it.id == "qq_pl_9001" })

        holder.performSearch("晴天")
        testScope.advanceUntilIdle()
        val song = holder.uiState.value.searchResults.firstOrNull { it.source == SourceType.QQMUSIC }
        assertTrue(song != null)

        holder.playSong(song!!)
        testScope.advanceUntilIdle()
        assertEquals(
            "http://sjy6.stream.qqmusic.qq.com/F0000039MnYb0qxYhV0039MnYb0qxYhV.flac?vkey=VIP1",
            audio.lastPlayedUrl
        )

        holder.syncLikeToPlatforms(song, appLiked = true, syncNetEase = false, syncBilibili = false, syncQqMusic = true)
        testScope.advanceUntilIdle()
        assertTrue(likedRequested)
        assertTrue(song.id in holder.uiState.value.likedSongIds)

        holder.openPlaylist("QQ Favorites", "qq_pl_9001", SourceType.QQMUSIC)
        testScope.advanceUntilIdle()
        assertEquals(SourceType.QQMUSIC, holder.uiState.value.selectedPlaylistSource)
        assertEquals(1, holder.uiState.value.activePlaylistSongs.size)

        holder.disconnectQq()
        testScope.advanceUntilIdle()
        assertFalse(holder.uiState.value.qqSession.isConnected)
        assertNull(prefs.loadSession().qqUserId)
    }

    @Test
    fun `QQ Music playback failure distinguishes REQUIRES_VIP vs NO_COPYRIGHT and updates qqSession lastError`() = runTest {
        val vipSong = Song(
            id = "qq_001VIP",
            title = "VIP Track",
            artist = "Jay",
            album = "Album",
            durationSec = 240,
            source = SourceType.QQMUSIC,
            quality = AudioQuality.HQ,
            coverIndex = 0,
            remoteId = "001VIP"
        )
        val noCopySong = Song(
            id = "qq_001NOCOPY",
            title = "Removed Track",
            artist = "Singer",
            album = "Album",
            durationSec = 210,
            source = SourceType.QQMUSIC,
            quality = AudioQuality.HQ,
            coverIndex = 1,
            remoteId = "001NOCOPY"
        )
        val qqProvider = object : com.oriole.app.backend.core.MusicSourceProvider {
            override val sourceType = SourceType.QQMUSIC
            override val isConfigured = true
            override suspend fun search(query: String, limit: Int) = emptyList<Song>()
            override suspend fun fetchRecommendations() = com.oriole.app.backend.core.SourceHomeFeed()
            override suspend fun fetchUserPlaylists(userId: Long) = emptyList<SourcePlaylistGroup>()
            override suspend fun fetchPlaylistTracks(playlistId: String, limit: Int) = emptyList<Song>()
            override suspend fun resolveStreamUrl(song: Song, quality: QualityPreference, excludedLevels: Set<String>) =
                com.oriole.app.backend.core.StreamSource(
                    url = "",
                    bitrate = 0,
                    quality = AudioQuality.HQ,
                    format = "",
                    failureReason = if (song.id == vipSong.id) {
                        StreamFailureReason.REQUIRES_VIP
                    } else {
                        StreamFailureReason.NO_COPYRIGHT
                    }
                )
            override suspend fun fetchLyrics(song: Song) = null
        }

        val testScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val holder = PlayerStateHolder(
            repository = AggregatedMusicRepository(listOf(qqProvider)),
            audioEngine = RecordingAudioEngine(),
            scope = testScope
        )

        holder.playSong(vipSong)
        testScope.advanceUntilIdle()
        assertEquals(PlaybackAlertKind.UNAVAILABLE_NO_ALTERNATIVE, holder.uiState.value.playbackAlert?.kind)
        assertEquals(StreamFailureReason.REQUIRES_VIP, holder.uiState.value.playbackAlert?.failureReason)
        assertEquals("QQ Music VIP required", holder.uiState.value.qqSession.lastError)
        assertNull(holder.uiState.value.netEaseSession.lastError)

        holder.playSong(noCopySong)
        testScope.advanceUntilIdle()
        assertEquals(PlaybackAlertKind.UNAVAILABLE_NO_ALTERNATIVE, holder.uiState.value.playbackAlert?.kind)
        assertEquals(StreamFailureReason.NO_COPYRIGHT, holder.uiState.value.playbackAlert?.failureReason)
        assertEquals("QQ Music no copyright", holder.uiState.value.qqSession.lastError)
        assertNull(holder.uiState.value.netEaseSession.lastError)
    }
}
