package com.oriole.app.backend.netease

import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.data.ArtistRef
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.data.resolvedArtists
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class NetEaseApiClientTest {

    private class FakeHttpClient(
        private val handler: (method: String, url: String, form: Map<String, String>, headers: Map<String, String>) -> HttpResponse
    ) : HttpClient {
        val requests = mutableListOf<Triple<String, String, Map<String, String>>>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requests.add(Triple("GET", url, headers))
            return handler("GET", url, emptyMap(), headers)
        }

        override suspend fun postForm(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>
        ): HttpResponse {
            requests.add(Triple("POST", url, headers))
            return handler("POST", url, form, headers)
        }
    }

    private fun decryptEapiBody(hexParams: String): String {
        val cipherBytes = hexParams.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec("e82ckenh8dichen8".toByteArray(Charsets.UTF_8), "AES"))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    @Test
    fun `DIRECT PC EAPI mode sends type=3 QR login and os=pc requests to interfacepc`() = runTest {
        var checkIdx = 0
        val checkResponses = listOf(
            HttpResponse(200, """{"code":801,"message":"Waiting"}"""),
            HttpResponse(
                200,
                """{"code":803,"message":"Authorized"}""",
                cookies = listOf(
                    "MUSIC_A=anon_token; Path=/",
                    "MUSIC_U=pc_token_123; Path=/; HttpOnly",
                    "__csrf=csrf_456; Path=/",
                    "DELETED_KEY=gone; Max-Age=0; Path=/"
                )
            )
        )
        val fakeHttp = FakeHttpClient { method, url, form, headers ->
            assertEquals("POST", method)
            assertTrue(url.startsWith("https://interfacepc.music.163.com/eapi/"))
            assertTrue(headers["Cookie"].orEmpty().contains("os=pc"))
            val encryptedHex = form["params"].orEmpty()
            assertTrue(encryptedHex.isNotBlank())
            val decrypted = decryptEapiBody(encryptedHex)

            when {
                url.endsWith("/eapi/login/qrcode/unikey") -> {
                    assertTrue(decrypted.contains("\"type\":3"))
                    HttpResponse(200, """{"code":200,"unikey":"pc_key_001"}""")
                }
                url.endsWith("/eapi/login/qrcode/client/login") -> {
                    assertTrue(decrypted.contains("\"type\":3"))
                    checkResponses[checkIdx++]
                }
                url.endsWith("/eapi/nuser/account/get") -> {
                    assertTrue(headers["Cookie"].orEmpty().contains("MUSIC_U=pc_token_123"))
                    assertTrue(!headers["Cookie"].orEmpty().contains("MUSIC_A="))
                    HttpResponse(200, """{"account":{"id":88,"vipType":1},"profile":{"userId":88,"nickname":"DirectPcUser","vipType":1}}""")
                }
                url.endsWith("/eapi/cloudsearch/pc") ->
                    HttpResponse(200, """{"result":{"songs":[{"id":701,"name":"Direct Track","ar":[{"name":"Artist Z"}],"al":{"name":"Album Z","picUrl":"https://img/z.jpg"},"dt":210000,"privilege":{"maxBrLevel":"hires"}}]}}""")
                url.endsWith("/eapi/song/enhance/player/url/v1") ->
                    HttpResponse(200, """{"data":[{"url":"https://cdn/direct.flac","br":1411000,"level":"lossless","type":"flac"}]}""")
                url.endsWith("/eapi/song/lyric/v1") ->
                    HttpResponse(200, """{"yrc":{"lyric":"[0,1500](0,1500,0)Direct"},"tlyric":{"lyric":"[00:00.00]直连"}}""")
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)

        val key = client.fetchQrKey()
        assertEquals("pc_key_001", key)

        val qr = client.createQr(key!!)!!
        assertEquals("https://music.163.com/login?codekey=pc_key_001", qr.qrUrl)
        assertEquals("", qr.qrImageBase64)

        assertEquals(QrLoginStatus.WAITING, client.checkQrStatus(key).status)
        val authorized = client.checkQrStatus(key)
        assertEquals(QrLoginStatus.AUTHORIZED, authorized.status)
        assertEquals("MUSIC_U=pc_token_123; __csrf=csrf_456", authorized.cookie)

        client.cookie = authorized.cookie!!
        val account = client.fetchLoginStatus()!!
        assertEquals(88L, account.userId)
        assertEquals("DirectPcUser", account.nickname)

        val search = client.cloudSearch("Direct")
        assertEquals("netease_701", search.single().id)
        assertEquals(AudioQuality.HI_RES, search.single().quality)

        val stream = client.fetchSongUrl("netease_701", QualityPreference.FLAC)!!
        assertEquals("https://cdn/direct.flac", stream.url)

        val lyrics = client.fetchLyrics("netease_701")!!
        assertTrue(lyrics.isWordByWord)
        assertEquals("直连", lyrics.lines.single().translation)
    }

    @Test
    fun `cookie helpers ignore Max-Age=0 deletions strip MUSIC_A and inject os=pc`() {
        val merged = NetEaseApiClient.mergeCookies(
            existingCookie = "MUSIC_A=anon; OLD_COOKIE=keep",
            setCookies = listOf(
                "OLD_COOKIE=; Max-Age=0; Path=/",
                "MUSIC_U=real_user_cookie; Path=/; HttpOnly",
                "__csrf=token99; SameSite=Lax"
            ),
            bodyCookie = "EMPTY_KEY=; __csrf=token99"
        )
        assertEquals("MUSIC_U=real_user_cookie; __csrf=token99", merged)
        assertEquals("real_user_cookie", NetEaseApiClient.extractMusicU(merged))
        assertEquals("token99", NetEaseApiClient.extractCsrf(merged))

        val header = NetEaseApiClient.buildRequestCookieHeader("MUSIC_A=anon; MUSIC_U=u1")
        assertTrue(header.contains("MUSIC_U=u1"))
        assertTrue(!header.contains("MUSIC_A="))
        assertTrue(header.contains("os=pc"))
        assertTrue(header.contains("appver=${NetEaseApiClient.PC_APPVER}"))
    }

    @Test
    fun `CUSTOM_SERVER mode handles qr login 800-801-802-803 and localhost guidance`() = runTest {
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
            httpClient = FakeHttpClient { _, url, _, _ ->
                when {
                    url.contains("/login/qr/key") -> {
                        assertTrue(url.contains("type=3"))
                        HttpResponse(200, """{"code":200,"data":{"unikey":"key_001"}}""")
                    }
                    url.contains("/login/qr/create") ->
                        HttpResponse(200, """{"code":200,"data":{"qrurl":"https://music.163.com/login?codekey=key_001","qrimg":"data:image/png;base64,AAAA"}}""")
                    url.contains("/login/qr/check") -> checkResponses[checkIdx++]
                    else -> HttpResponse(404, "")
                }
            },
            baseUrl = "http://192.168.1.10:3000/",
            connectionMode = NetEaseConnectionMode.CUSTOM_SERVER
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

        val localhostClient = NetEaseApiClient(
            httpClient = FakeHttpClient { _, _, _, _ -> throw IOException("Connection refused") },
            baseUrl = "http://127.0.0.1:3000",
            connectionMode = NetEaseConnectionMode.CUSTOM_SERVER
        )
        assertNull(localhostClient.fetchQrKey())
        assertTrue(localhostClient.lastError!!.contains("adb reverse tcp:3000 tcp:3000"))
    }

    @Test
    fun `CUSTOM_SERVER login status search recommendations playlists stream url and lyrics parse cleanly`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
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
        val client = NetEaseApiClient(
            httpClient = fakeHttp,
            baseUrl = "http://localhost:3000",
            cookie = "MUSIC_U=test",
            connectionMode = NetEaseConnectionMode.CUSTOM_SERVER
        )

        val account = client.fetchLoginStatus()!!
        assertEquals(42L, account.userId)
        assertEquals("Lyorn", account.nickname)
        assertEquals(11, account.vipType)
        assertTrue(fakeHttp.requests.last().third["Cookie"].orEmpty().contains("MUSIC_U=test"))

        val searched = client.cloudSearch("midnight")
        assertEquals(1, searched.size)
        assertEquals("netease_1001", searched[0].id)
        assertEquals("1001", searched[0].remoteId)
        assertEquals(SourceType.NETEASE, searched[0].source)
        assertEquals(AudioQuality.HI_RES, searched[0].quality)
        assertEquals("https://img/cover.jpg", searched[0].coverUrl)

        val recs = client.fetchRecommendSongs()
        assertEquals(1, recs.size)
        assertEquals(AudioQuality.FLAC, recs[0].quality)

        val playlists = client.fetchUserPlaylists(42L)
        assertEquals(1, playlists.size)
        assertEquals(9001L, playlists[0].id)
        assertEquals(30, playlists[0].trackCount)

        val plTracks = client.fetchPlaylistTracks("netease_9001")
        assertEquals("netease_3003", plTracks[0].id)

        val stream = client.fetchSongUrl("netease_1001", QualityPreference.HI_RES)!!
        assertEquals("https://stream/track.flac", stream.url)
        assertEquals(AudioQuality.HI_RES, stream.quality)
        assertTrue(fakeHttp.requests.any { it.second.contains("level=jymaster") || it.second.contains("level=hires") })

        val lyrics = client.fetchLyrics("netease_1001")
        assertNotNull(lyrics)
        assertTrue(lyrics!!.isWordByWord)
        assertEquals("你好世界", lyrics.lines[0].translation)
        assertEquals("ni hao shi jie", lyrics.lines[0].romaji)
    }

    @Test
    fun `DIRECT QR 803 preserves NMTID-first Set-Cookie order and EAPI payloads include e_r=false and noCheckToken=true`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, form, _ ->
            val decrypted = decryptEapiBody(form["params"].orEmpty())
            assertTrue("Expected e_r=false in $url payload: $decrypted", decrypted.contains("\"e_r\":false"))
            when {
                url.endsWith("/eapi/login/qrcode/unikey") ->
                    HttpResponse(
                        200,
                        """{"code":200,"unikey":"real_dev_key"}""",
                        cookies = listOf("NMTID=init_nmtid; Path=/")
                    )
                url.endsWith("/eapi/login/qrcode/client/login") -> {
                    assertTrue("Expected noCheckToken=true: $decrypted", decrypted.contains("\"noCheckToken\":true"))
                    HttpResponse(
                        200,
                        """{"code":803,"message":"Authorized"}""",
                        cookies = listOf(
                            "NMTID=nmtid_first; Max-Age=315360000; Expires=Wed, 26 Nov 2036 10:16:31 GMT; Path=/",
                            "__csrf=csrf_second; Path=/",
                            "MUSIC_U=music_u_third; Path=/; HttpOnly"
                        )
                    )
                }
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val key = client.fetchQrKey()!!
        val authorized = client.checkQrStatus(key)
        assertEquals(QrLoginStatus.AUTHORIZED, authorized.status)
        val rawCookie = authorized.cookie!!
        assertEquals("nmtid_first", NetEaseApiClient.parseCookieMap(rawCookie)["NMTID"])
        assertEquals("csrf_second", NetEaseApiClient.extractCsrf(rawCookie))
        assertEquals("music_u_third", NetEaseApiClient.extractMusicU(rawCookie))

        val reMerged = NetEaseApiClient.mergeCookies(
            existingCookie = "",
            setCookies = emptyList(),
            bodyCookie = rawCookie
        )
        assertEquals("music_u_third", NetEaseApiClient.extractMusicU(reMerged))
        assertEquals("csrf_second", NetEaseApiClient.extractCsrf(reMerged))
        assertEquals("nmtid_first", NetEaseApiClient.parseCookieMap(reMerged)["NMTID"])

        client.cookie = rawCookie
        assertEquals("music_u_third", NetEaseApiClient.extractMusicU(client.cookie))
        assertEquals("csrf_second", NetEaseApiClient.extractCsrf(client.cookie))
        assertEquals("nmtid_first", NetEaseApiClient.parseCookieMap(client.cookie)["NMTID"])
    }

    @Test
    fun `mergeCookies parses single-semicolon Set-Cookie stream with Expires and Max-Age=0`() {
        val stream =
            "OLD=x; Max-Age=0; Path=/; NMTID=n1; Max-Age=315360000; Expires=Wed, 26 Nov 2036 10:16:31 GMT; Path=/; MUSIC_U=u_real; Path=/; HttpOnly; __csrf=c1; Path=/"
        val merged = NetEaseApiClient.mergeCookies(
            existingCookie = "OLD=stale",
            setCookies = emptyList(),
            bodyCookie = stream
        )
        val map = NetEaseApiClient.parseCookieMap(merged)
        assertFalse(map.containsKey("OLD"))
        assertEquals("n1", map["NMTID"])
        assertEquals("u_real", map["MUSIC_U"])
        assertEquals("c1", map["__csrf"])
    }

    @Test
    fun `DIRECT fetchLoginStatus sets non-null lastError when EAPI and WEAPI return empty account`() = runTest {
        val fakeHttp = FakeHttpClient { _, _, _, _ ->
            HttpResponse(200, """{"code":200,"account":null,"profile":null}""")
        }
        val client = NetEaseApiClient(
            httpClient = fakeHttp,
            cookie = "MUSIC_U=token_without_session",
            connectionMode = NetEaseConnectionMode.DIRECT
        )
        assertNull(client.fetchLoginStatus())
        assertNotNull(client.lastError)
        assertTrue(client.lastError!!.isNotBlank())
    }

    @Test
    fun `fetchPlaylistTracks and fetchSongDetails resolve top-level privileges hr sq artistId albumId and https covers`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            when {
                url.endsWith("/eapi/v6/playlist/detail") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "playlist": {
                        "tracks": [
                          {
                            "id": 101,
                            "name": "HiRes Song",
                            "ar": [{"id": 501, "name": "Artist One"}],
                            "al": {"id": 601, "name": "Album One", "picUrl": "http://p1.music.126.net/abc/1.jpg?param=130y130"},
                            "dt": 180000
                          },
                          {
                            "id": 102,
                            "name": "HrFallback Song",
                            "ar": [{"id": 502, "name": "Artist Two"}],
                            "al": {"id": 602, "name": "Album Two", "picUrl": "http://p2.music.126.net/def/2.jpg"},
                            "dt": 200000,
                            "hr": {"br": 1920000}
                          },
                          {
                            "id": 103,
                            "name": "SqFallback Song",
                            "ar": [{"id": 503, "name": "Artist Three"}],
                            "al": {"id": 603, "name": "Album Three", "picUrl": "https://p3.music.126.net/ghi/3.jpg"},
                            "dt": 210000,
                            "sq": {"br": 999000}
                          }
                        ],
                        "trackIds": [{"id": 101}, {"id": 102}, {"id": 103}, {"id": 104}]
                      },
                      "privileges": [
                        {"id": 101, "maxBrLevel": "jymaster"},
                        {"id": 104, "maxBrLevel": "lossless"}
                      ]
                    }"""
                )
                url.endsWith("/eapi/v3/song/detail") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "songs": [
                        {
                          "id": 104,
                          "name": "Extra Flac",
                          "ar": [{"id": 504, "name": "Artist Four"}],
                          "al": {"id": 604, "name": "Album Four", "picUrl": "http://p4.music.126.net/jkl/4.jpg"},
                          "dt": 220000
                        }
                      ],
                      "privileges": [
                        {"id": 104, "maxBrLevel": "lossless"}
                      ]
                    }"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val tracks = client.fetchPlaylistTracks("netease_999", limit = 10)
        assertEquals(4, tracks.size)

        assertEquals(AudioQuality.HI_RES, tracks[0].quality)
        assertEquals("501", tracks[0].artistId)
        assertEquals("601", tracks[0].albumId)
        assertEquals("https://p1.music.126.net/abc/1.jpg", tracks[0].coverUrl)

        assertEquals(AudioQuality.HI_RES, tracks[1].quality)
        assertEquals(AudioQuality.FLAC, tracks[2].quality)
        assertEquals(AudioQuality.FLAC, tracks[3].quality)
        assertEquals("504", tracks[3].artistId)
        assertEquals("604", tracks[3].albumId)
    }

    @Test
    fun `fetchSongUrl tries hires then lossless preserves http CDN URL verbatim and respects excludedLevels`() = runTest {
        val triedLevels = mutableListOf<String>()
        val fakeHttp = FakeHttpClient { _, url, form, _ ->
            if (!url.endsWith("/eapi/song/enhance/player/url/v1")) return@FakeHttpClient HttpResponse(404, "")
            val decrypted = decryptEapiBody(form["params"].orEmpty())
            when {
                decrypted.contains("\"level\":\"hires\"") -> {
                    triedLevels.add("hires")
                    HttpResponse(200, """{"code":200,"data":[{"url":""}]}""")
                }
                decrypted.contains("\"level\":\"lossless\"") -> {
                    triedLevels.add("lossless")
                    HttpResponse(200, """{"code":200,"data":[{"url":"http://m701.music.126.net/raw/stream.flac","br":1411000,"level":"lossless","type":"flac"}]}""")
                }
                decrypted.contains("\"level\":\"exhigh\"") -> {
                    triedLevels.add("exhigh")
                    HttpResponse(200, """{"code":200,"data":[{"url":"http://m801.music.126.net/raw/320.mp3","br":320000,"level":"exhigh","type":"mp3"}]}""")
                }
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val stream = client.fetchSongUrl("netease_888", QualityPreference.HI_RES)!!
        assertEquals(listOf("hires", "lossless"), triedLevels)
        // Must preserve http:// verbatim on NetEase CDN audio URLs (no TLS rewrite)
        assertEquals("http://m701.music.126.net/raw/stream.flac", stream.url)
        assertEquals("lossless", stream.level)
        assertEquals(AudioQuality.FLAC, stream.quality)

        triedLevels.clear()
        val fallback = client.fetchSongUrl(
            songId = "netease_888",
            quality = QualityPreference.HI_RES,
            excludedLevels = setOf("hires", "lossless")
        )!!
        assertEquals(listOf("exhigh"), triedLevels)
        assertEquals("http://m801.music.126.net/raw/320.mp3", fallback.url)
        assertEquals("exhigh", fallback.level)
        assertEquals(AudioQuality.SQ, fallback.quality)
    }

    @Test
    fun `fetchArtistDetail and fetchAlbumDetail return real artist avatar and album cover URLs`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            when {
                url.endsWith("/eapi/v1/artist") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "artist": {"id": 501, "name": "Artist One", "picUrl": "http://p1.music.126.net/artist/real_avatar.jpg?param=300y300"},
                      "hotSongs": [
                        {"id": 701, "name": "Top Song", "ar": [{"id": 501, "name": "Artist One"}], "al": {"id": 601, "name": "Album One", "picUrl": "http://img/track.jpg"}, "dt": 210000}
                      ]
                    }"""
                )
                url.endsWith("/eapi/v1/album/601") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "album": {"id": 601, "name": "Album One", "picUrl": "http://p2.music.126.net/album/real_cover.jpg?param=500y500"},
                      "songs": [
                        {"id": 702, "name": "Album Track", "ar": [{"id": 501, "name": "Artist One"}], "al": {"id": 601, "name": "Album One"}, "dt": 195000}
                      ]
                    }"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)

        val artistDetail = client.fetchArtistDetail("netease_artist_501", "Artist One")
        assertEquals("https://p1.music.126.net/artist/real_avatar.jpg", artistDetail.avatarUrl)
        assertEquals("netease_701", artistDetail.songs.single().id)

        val albumDetail = client.fetchAlbumDetail("netease_album_601", "Album One")
        assertEquals("https://p2.music.126.net/album/real_cover.jpg", albumDetail.coverUrl)
        assertEquals("netease_702", albumDetail.songs.single().id)
        assertEquals("https://p2.music.126.net/album/real_cover.jpg", albumDetail.songs.single().coverUrl)
    }

    @Test
    fun `aggregated searchArtists searchAlbums searchPlaylists and Radar first-song cover work cleanly`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, form, _ ->
            val decrypted = decryptEapiBody(form["params"].orEmpty())
            when {
                url.endsWith("/eapi/cloudsearch/pc") && decrypted.contains("\"type\":100,") ->
                    HttpResponse(200, """{"result":{"artists":[{"id":12,"name":"Radial Waves","picUrl":"http://img/ar.jpg","albumSize":5,"musicSize":42}]}}""")
                url.endsWith("/eapi/cloudsearch/pc") && decrypted.contains("\"type\":10,") ->
                    HttpResponse(200, """{"result":{"albums":[{"id":34,"name":"Signal Drift","artist":{"name":"Radial Waves"},"picUrl":"http://img/al.jpg"}]}}""")
                url.endsWith("/eapi/cloudsearch/pc") && decrypted.contains("\"type\":1000,") ->
                    HttpResponse(200, """{"result":{"playlists":[{"id":56,"name":"Midnight Focus","trackCount":18,"coverImgUrl":"http://img/pl.jpg"}]}}""")
                url.endsWith("/eapi/toplist") ->
                    HttpResponse(200, """{"list":[{"id":19723756,"name":"Soaring Chart","playCount":1200000,"updateFrequency":"Daily","coverImgUrl":"http://img/generic_chart.jpg"}]}""")
                url.endsWith("/eapi/v6/playlist/detail") ->
                    HttpResponse(200, """{"playlist":{"tracks":[{"id":777,"name":"First Chart Track","ar":[{"id":9,"name":"Chart Singer"}],"al":{"id":8,"name":"Chart Album","picUrl":"http://img/first_song_cover.jpg?param=200y200"},"dt":195000}]}}""")
                url.endsWith("/eapi/personalized/newsong") ->
                    HttpResponse(200, """{"result":[]}""")
                url.endsWith("/eapi/v1/radio/get") ->
                    HttpResponse(200, """{"data":[]}""")
                url.endsWith("/eapi/personalized/playlist") ->
                    HttpResponse(200, """{"result":[]}""")
                else -> HttpResponse(200, """{"code":200}""")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val artists = client.searchArtists("Radial")
        assertEquals("netease_artist_12", artists.single().id)
        assertEquals("https://img/ar.jpg", artists.single().avatarUrl)
        assertEquals(42, artists.single().musicCount)

        val albums = client.searchAlbums("Signal")
        assertEquals("netease_album_34", albums.single().id)
        assertEquals("Radial Waves", albums.single().artist)
        assertEquals("https://img/al.jpg", albums.single().coverUrl)

        val playlists = client.searchPlaylists("Midnight")
        assertEquals("netease_56", playlists.single().id)
        assertEquals("18 tracks", playlists.single().tag)

        val feed = NetEaseMusicProvider(client).fetchRecommendations()
        assertEquals("https://img/first_song_cover.jpg", feed.radarPlaylists.single().coverUrl)
    }

    @Test
    fun `NetEase parses multi-artist list qualitySpecDisplay and likeTrack falls back cleanly`() = runTest {
        val hitPaths = mutableListOf<String>()
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            hitPaths.add(url)
            when {
                url.endsWith("/eapi/v3/song/detail") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "songs": [{
                        "id": 901,
                        "name": "Duet Track",
                        "ar": [{"id": 11, "name": "Alice"}, {"id": 22, "name": "Bob"}],
                        "al": {"id": 33, "name": "Shared"},
                        "dt": 200000
                      }]
                    }"""
                )
                url.contains("/eapi/radio/like") -> HttpResponse(200, """{"code":400}""")
                url.endsWith("/eapi/song/like") -> HttpResponse(200, """{"code":200}""")
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val song = client.fetchSongDetails(listOf("901")).single()
        assertEquals(
            listOf(ArtistRef("netease_artist_11", "Alice"), ArtistRef("netease_artist_22", "Bob")),
            song.artists
        )
        assertEquals(listOf("Alice", "Bob"), song.resolvedArtists().map { it.name })
        assertEquals("Alice / Bob", song.artist)

        val splitSong = Song(
            id = "s1",
            title = "Split",
            artist = "One / Two feat. Three",
            album = "Al",
            durationSec = 100,
            source = SourceType.NETEASE,
            quality = AudioQuality.SQ,
            coverIndex = 0,
            bitrateKbps = 320,
            formatLabel = "MP3"
        )
        assertEquals(listOf("One", "Two", "Three"), splitSong.resolvedArtists().map { it.name })
        assertEquals("320 kbps · MP3", splitSong.qualitySpecDisplay)

        assertTrue(client.likeTrack("netease_901", like = true))
        assertTrue(hitPaths.any { it.contains("/eapi/radio/like") })
        assertTrue(hitPaths.any { it.endsWith("/eapi/song/like") })
    }

    @Test
    fun `fetchPersonalFm loops multiple batches until reaching targetCount`() = runTest {
        var fmCalls = 0
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            if (!url.endsWith("/eapi/v1/radio/get")) return@FakeHttpClient HttpResponse(404, "")
            val batch = fmCalls++
            val tracksJson = (1..5).joinToString(",") { i ->
                val id = batch * 10 + i
                """{"id":$id,"name":"FM Track $id","ar":[{"id":1,"name":"Singer"}],"al":{"id":2,"name":"Album"},"dt":180000}"""
            }
            HttpResponse(200, """{"code":200,"data":[$tracksJson]}""")
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val songs = client.fetchPersonalFm(targetCount = 12)
        assertEquals(15, songs.size)
        assertEquals(3, fmCalls)
        assertEquals("netease_1", songs.first().id)
        assertEquals("netease_25", songs.last().id)
    }

    @Test
    fun `fetchArtistAvatar filters NetEase silhouette placeholder and resolves real avatar`() = runTest {
        assertNull(
            NetEaseApiClient.normalizeArtistAvatarUrl(
                "http://p1.music.126.net/VnZiScyynLG7atLIZ2YPkw==/5639395138885805.jpg?param=130y130"
            )
        )
        assertEquals(
            "https://p1.music.126.net/abc/99887766.jpg",
            NetEaseApiClient.normalizeArtistAvatarUrl(
                "http://p1.music.126.net/abc/99887766.jpg?param=130y130"
            )
        )

        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            when {
                url.endsWith("/eapi/artist/head/info/get") -> HttpResponse(
                    200,
                    """{"code":200,"data":{"artist":{"id":777,"name":"Real Singer","avatar":"http://p2.music.126.net/real_head.jpg"}}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        assertEquals(
            "https://p2.music.126.net/real_head.jpg",
            client.fetchArtistAvatar("netease_artist_777", "Real Singer")
        )
    }

    @Test
    fun `fetchArtistAlbums and fetchArtistDetail parse hotAlbums metadata`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, _, _ ->
            when {
                url.endsWith("/eapi/v1/artist") -> HttpResponse(
                    200,
                    """{"code":200,"artist":{"id":888,"name":"Band","picUrl":"http://img/band.jpg"},"hotSongs":[]}"""
                )
                url.endsWith("/eapi/artist/albums/888") -> HttpResponse(
                    200,
                    """{
                      "code": 200,
                      "hotAlbums": [
                        {
                          "id": 9001,
                          "name": "First LP",
                          "picUrl": "http://img/first_lp.jpg?param=200y200",
                          "publishTime": 1710000000000,
                          "size": 11,
                          "type": "专辑",
                          "subType": "录音室版",
                          "artist": {"id": 888, "name": "Band"}
                        }
                      ]
                    }"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val albums = client.fetchArtistAlbums("netease_artist_888")
        assertEquals(1, albums.size)
        val first = albums.single()
        assertEquals("netease_album_9001", first.id)
        assertEquals("First LP", first.title)
        assertEquals("Band", first.artist)
        assertEquals("https://img/first_lp.jpg", first.coverUrl)
        assertEquals(1710000000000L, first.publishTimeMs)
        assertEquals(11, first.trackCount)
        assertEquals("录音室版", first.albumType)

        val detail = client.fetchArtistDetail("netease_artist_888", "Band")
        assertEquals("https://img/band.jpg", detail.avatarUrl)
        assertEquals(1, detail.albums.size)
        assertEquals("First LP", detail.albums.single().title)
    }

    @Test
    fun `fetchPlaylistTracksPage paginates past 60 tracks and fetchSongUrl flags freeTrialInfo`() = runTest {
        val fakeHttp = FakeHttpClient { _, url, form, _ ->
            when {
                url.endsWith("/eapi/v6/playlist/detail") -> {
                    val trackIds = (1..75).joinToString(",") { """{"id":$it}""" }
                    val initialTracks = (1..10).joinToString(",") {
                        """{"id":$it,"name":"Track $it","ar":[{"id":1,"name":"Artist"}],"al":{"id":2,"name":"Album"},"dt":180000}"""
                    }
                    HttpResponse(
                        200,
                        """{"code":200,"playlist":{"tracks":[$initialTracks],"trackIds":[$trackIds]}}"""
                    )
                }
                url.endsWith("/eapi/v3/song/detail") -> {
                    val body = decryptEapiBody(form["params"].orEmpty())
                    val idMatches = Regex("""\\"id\\":(\d+)""").findAll(body).map { it.groupValues[1].toInt() }.toList()
                    val songsJson = idMatches.joinToString(",") { id ->
                        """{"id":$id,"name":"Track $id","ar":[{"id":1,"name":"Artist"}],"al":{"id":2,"name":"Album"},"dt":180000}"""
                    }
                    HttpResponse(200, """{"code":200,"songs":[$songsJson]}""")
                }
                url.endsWith("/eapi/song/enhance/player/url/v1") -> HttpResponse(
                    200,
                    """{"code":200,"data":[{"id":999,"url":"https://stream/trial.mp3","br":128000,"type":"mp3","level":"standard","freeTrialInfo":{"start":0,"end":30}}]}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = NetEaseApiClient(fakeHttp, connectionMode = NetEaseConnectionMode.DIRECT)
        val p1 = client.fetchPlaylistTracksPage("netease_700", offset = 0, limit = 50)
        assertEquals(50, p1.songs.size)
        assertEquals(75, p1.totalCount)
        assertTrue(p1.hasMore)
        assertEquals(50, p1.nextOffset)

        val p2 = client.fetchPlaylistTracksPage("netease_700", offset = p1.nextOffset, limit = 50)
        assertEquals(25, p2.songs.size)
        assertFalse(p2.hasMore)
        assertEquals("Track 51", p2.songs.first().title)
        assertEquals("Track 75", p2.songs.last().title)

        val trialStream = client.fetchSongUrl("netease_999", QualityPreference.HI_RES)!!
        assertTrue(trialStream.isPreviewOnly)
    }
}
