package com.oriole.app.backend.netease

import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SourceType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetEaseApiClientTest {

    private class FakeHttpClient(
        private val handler: (url: String, headers: Map<String, String>) -> HttpResponse
    ) : HttpClient {
        val requests = mutableListOf<Pair<String, Map<String, String>>>()
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requests.add(url to headers)
            return handler(url, headers)
        }
    }

    @Test
    fun `qr login endpoints handle key creation and 800-801-802-803 polling`() = runTest {
        var checkIdx = 0
        val checkResponses = listOf(
            HttpResponse(200, """{"code":801,"message":"Waiting"}"""),
            HttpResponse(200, """{"code":802,"message":"Confirming"}"""),
            HttpResponse(
                200,
                """{"code":803,"message":"Success"}""",
                cookies = listOf("MUSIC_U=abc123; Path=/; HttpOnly", "__csrf=xyz; Path=/")
            ),
            HttpResponse(200, """{"code":800,"message":"Expired"}""")
        )
        val client = NetEaseApiClient(
            httpClient = FakeHttpClient { url, _ ->
                when {
                    url.contains("/login/qr/key") ->
                        HttpResponse(200, """{"code":200,"data":{"unikey":"key_001"}}""")
                    url.contains("/login/qr/create") ->
                        HttpResponse(200, """{"code":200,"data":{"qrurl":"https://music.163.com/login?codekey=key_001","qrimg":"data:image/png;base64,AAAA"}}""")
                    url.contains("/login/qr/check") -> checkResponses[checkIdx++]
                    else -> HttpResponse(404, "")
                }
            },
            baseUrl = "http://192.168.1.10:3000/"
        )

        assertEquals("http://192.168.1.10:3000", client.baseUrl)
        val key = client.fetchQrKey()
        assertEquals("key_001", key)

        val qr = client.createQr(key!!)!!
        assertEquals("https://music.163.com/login?codekey=key_001", qr.qrUrl)
        assertTrue(qr.qrImageBase64.startsWith("data:image/png;base64,"))

        assertEquals(QrLoginStatus.WAITING, client.checkQrStatus(key).status)
        assertEquals(QrLoginStatus.CONFIRMING, client.checkQrStatus(key).status)
        val authorized = client.checkQrStatus(key)
        assertEquals(QrLoginStatus.AUTHORIZED, authorized.status)
        assertEquals("MUSIC_U=abc123; __csrf=xyz", authorized.cookie)
        assertEquals(QrLoginStatus.EXPIRED, client.checkQrStatus(key).status)
    }

    @Test
    fun `login status search recommendations playlists stream url and lyrics parse cleanly`() = runTest {
        val fakeHttp = FakeHttpClient { url, _ ->
            when {
                url.contains("/login/status") -> HttpResponse(
                    200,
                    """{"data":{"account":{"id":42,"vipType":11},"profile":{"userId":42,"nickname":"Lyorn","avatarUrl":"https://img/a.jpg","vipType":11}}}"""
                )
                url.contains("/cloudsearch") -> HttpResponse(
                    200,
                    """{"result":{"songs":[{"id":1001,"name":"Midnight Drive","ar":[{"name":"Lumen Coast"}],"al":{"name":"Neon Tides","picUrl":"https://img/cover.jpg"},"dt":222000,"privilege":{"maxBrLevel":"hires"}}]}}"""
                )
                url.contains("/recommend/songs") -> HttpResponse(
                    200,
                    """{"data":{"dailySongs":[{"id":2002,"name":"Paper Planes","ar":[{"name":"Hollow Pines"}],"al":{"name":"Northbound","picUrl":"https://img/p.jpg"},"dt":245000,"privilege":{"maxBrLevel":"lossless"}}]}}"""
                )
                url.contains("/user/playlist") -> HttpResponse(
                    200,
                    """{"playlist":[{"id":9001,"name":"Late Night","trackCount":30,"coverImgUrl":"https://img/pl.jpg","description":"Focus"}]}"""
                )
                url.contains("/playlist/track/all") -> HttpResponse(
                    200,
                    """{"songs":[{"id":3003,"name":"Glass Garden","ar":[{"name":"Mira Sol"}],"al":{"name":"Glass Garden"},"dt":198000}]}"""
                )
                url.contains("/song/url/v1") -> HttpResponse(
                    200,
                    """{"data":[{"url":"https://stream/track.flac","br":1920000,"level":"hires","type":"flac"}]}"""
                )
                url.contains("/lyric/new") -> HttpResponse(
                    200,
                    """{"yrc":{"lyric":"[0,2000](0,1000,0)Hello (1000,1000,0)world"},"tlyric":{"lyric":"[00:00.00]你好世界"},"romalrc":{"lyric":"[00:00.00]ni hao shi jie"}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, baseUrl = "http://localhost:3000", cookie = "MUSIC_U=test")

        val account = client.fetchLoginStatus()!!
        assertEquals(42L, account.userId)
        assertEquals("Lyorn", account.nickname)
        assertEquals(11, account.vipType)
        assertEquals("MUSIC_U=test", fakeHttp.requests.last().second["Cookie"])

        val searched = client.cloudSearch("midnight")
        assertEquals(1, searched.size)
        assertEquals("netease_1001", searched[0].id)
        assertEquals("1001", searched[0].remoteId)
        assertEquals(SourceType.NETEASE, searched[0].source)
        assertEquals(AudioQuality.HI_RES, searched[0].quality)
        assertEquals("https://img/cover.jpg", searched[0].coverUrl)

        val recs = client.fetchRecommendSongs()
        assertEquals(1, recs.size)
        assertEquals(AudioQuality.SQ, recs[0].quality)

        val playlists = client.fetchUserPlaylists(42L)
        assertEquals(1, playlists.size)
        assertEquals(9001L, playlists[0].id)
        assertEquals(30, playlists[0].trackCount)

        val plTracks = client.fetchPlaylistTracks("netease_9001")
        assertEquals("netease_3003", plTracks[0].id)

        val stream = client.fetchSongUrl("netease_1001", QualityPreference.HI_RES)!!
        assertEquals("https://stream/track.flac", stream.url)
        assertEquals(AudioQuality.HI_RES, stream.quality)
        assertTrue(fakeHttp.requests.any { it.first.contains("level=hires") })

        val lyrics = client.fetchLyrics("netease_1001")
        assertNotNull(lyrics)
        assertTrue(lyrics!!.isWordByWord)
        assertEquals("你好世界", lyrics.lines[0].translation)
        assertEquals("ni hao shi jie", lyrics.lines[0].romaji)
    }
}
