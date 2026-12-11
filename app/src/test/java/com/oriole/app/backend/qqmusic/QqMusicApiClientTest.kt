package com.oriole.app.backend.qqmusic

import com.oriole.app.backend.net.HttpBytesResponse
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.int
import com.oriole.app.backend.net.obj
import com.oriole.app.backend.net.str
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QqMusicConnectionMode
import com.oriole.app.data.QqMusicQrChannel
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SourceType
import com.oriole.app.data.StreamFailureReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class QqMusicApiClientTest {

    private data class CapturedRequest(
        val method: String,
        val url: String,
        val body: String,
        val headers: Map<String, String>
    )

    private class FakeHttpClient(
        private val handler: (method: String, url: String, body: String, headers: Map<String, String>) -> HttpResponse =
            { _, _, _, _ -> HttpResponse(404, "") },
        private val bytesHandler: (url: String, headers: Map<String, String>) -> HttpBytesResponse =
            { _, _ -> HttpBytesResponse(404, ByteArray(0)) }
    ) : HttpClient {
        val requests = mutableListOf<CapturedRequest>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requests.add(CapturedRequest("GET", url, "", headers))
            return handler("GET", url, "", headers)
        }

        override suspend fun getNoRedirect(url: String, headers: Map<String, String>): HttpResponse {
            requests.add(CapturedRequest("GET_NO_REDIRECT", url, "", headers))
            return handler("GET_NO_REDIRECT", url, "", headers)
        }

        override suspend fun postForm(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>
        ): HttpResponse {
            val serialized = form.entries.joinToString("&") { "${it.key}=${it.value}" }
            requests.add(CapturedRequest("POST_FORM", url, serialized, headers))
            return handler("POST_FORM", url, serialized, headers)
        }

        override suspend fun postFormNoRedirect(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>
        ): HttpResponse {
            val serialized = form.entries.joinToString("&") { "${it.key}=${it.value}" }
            requests.add(CapturedRequest("POST_FORM_NO_REDIRECT", url, serialized, headers))
            return handler("POST_FORM_NO_REDIRECT", url, serialized, headers)
        }

        override suspend fun postJson(
            url: String,
            jsonBody: String,
            headers: Map<String, String>
        ): HttpResponse {
            requests.add(CapturedRequest("POST_JSON", url, jsonBody, headers))
            return handler("POST_JSON", url, jsonBody, headers)
        }

        override suspend fun getBytes(url: String, headers: Map<String, String>): HttpBytesResponse {
            requests.add(CapturedRequest("GET_BYTES", url, "", headers))
            return bytesHandler(url, headers)
        }
    }

    @Test
    fun `anonymous direct song search uses lite client and search_type 7`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, _, _ ->
                if (url == QqMusicApiClient.MUSICU_URL) {
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "body": {
                                "item_song": [
                                  {
                                    "id": 97773,
                                    "mid": "0039MnYb0qxYhV",
                                    "name": "晴天",
                                    "interval": 269,
                                    "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
                                    "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"},
                                    "file": {"media_mid": "0039MnYb0qxYhV", "size_flac": 25000000}
                                  }
                                ]
                              },
                              "meta": {"sum": 1, "nextpage": 0}
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else {
                    HttpResponse(404, "")
                }
            }
        )
        val client = QqMusicApiClient(fake)
        val songs = client.searchSongs("晴天")

        assertEquals(1, songs.size)
        val song = songs.first()
        assertEquals("qq_0039MnYb0qxYhV", song.id)
        assertEquals("晴天", song.title)
        assertEquals("周杰伦", song.artist)
        assertEquals("叶惠美", song.album)
        assertEquals(SourceType.QQMUSIC, song.source)
        assertEquals(AudioQuality.FLAC, song.quality)
        assertEquals("0039MnYb0qxYhV:0039MnYb0qxYhV:97773", song.remoteId)

        val sent = fake.requests.single()
        val body = MiniJson.parse(sent.body).asObj()!!
        assertEquals("qqmusiclight", body.obj("comm")?.str("tmeAppID"))
        assertEquals(7, body.obj("req_0")?.obj("param")?.int("search_type"))
        assertEquals("tmeLoginType=-1", sent.headers["Cookie"])
    }

    @Test
    fun `authenticated direct stream falls back from android 104003 to web player profile`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, _, body, _ ->
                val json = MiniJson.parse(body).asObj()!!
                val comm = json.obj("comm")!!
                val ct = comm.int("ct")
                val cv = comm.int("cv")
                if (ct == 11) {
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "sip": ["http://dl.stream.qqmusic.qq.com/"],
                              "midurlinfo": [{"songmid": "0039MnYb0qxYhV", "purl": "", "result": 104003}]
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else if (ct == 24 && cv == 4747474) {
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "sip": ["http://sjy6.stream.qqmusic.qq.com/"],
                              "midurlinfo": [{"songmid": "0039MnYb0qxYhV", "purl": "F0000039MnYb0qxYhV0029MnYb0qxYhV.flac?vkey=ABC"}]
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else {
                    HttpResponse(404, "")
                }
            }
        )
        val client = QqMusicApiClient(
            httpClient = fake,
            cookie = "uin=123456; qm_keyst=secretKey; tmeLoginType=2"
        )
        val stream = client.fetchSongUrl("0039MnYb0qxYhV:0029MnYb0qxYhV:97773", QualityPreference.HI_RES)

        assertNotNull(stream)
        assertEquals(
            "http://sjy6.stream.qqmusic.qq.com/F0000039MnYb0qxYhV0029MnYb0qxYhV.flac?vkey=ABC",
            stream!!.url
        )
        assertEquals(AudioQuality.FLAC, stream.quality)
        assertEquals("FLAC", stream.format)
        assertFalse(stream.isPreviewOnly)
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun `server mode playback flags RS02 preview streams`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, _, headers ->
                assertEquals("tok123", headers["X-QQ-Session"])
                assertTrue(url.startsWith("http://127.0.0.1:3200/getMusicPlay"))
                HttpResponse(
                    200,
                    """
                    {
                      "data": {
                        "playUrl": {
                          "0039MnYb0qxYhV": {
                            "url": "http://dl.stream.qqmusic.qq.com/RS020039MnYb0qxYhV.mp3?vkey=XYZ",
                            "preview": true
                          }
                        }
                      }
                    }
                    """.trimIndent()
                )
            }
        )
        val client = QqMusicApiClient(
            httpClient = fake,
            baseUrl = "http://127.0.0.1:3200",
            cookie = "qqmusic_session=tok123",
            connectionMode = QqMusicConnectionMode.CUSTOM_SERVER
        )
        val stream = client.fetchSongUrl("0039MnYb0qxYhV", QualityPreference.FLAC)
        assertNotNull(stream)
        assertTrue(stream!!.isPreviewOnly)
        assertEquals(AudioQuality.HQ, stream.quality)
    }

    @Test
    fun `direct lyrics decode base64 unescape HTML and supplement missing translation`() = runTest {
        val origB64 = Base64.getEncoder().encodeToString(
            "[00:01.00]I&apos;m flying\n[00:05.00]Sky &amp; sea".toByteArray(Charsets.UTF_8)
        )
        val transB64 = Base64.getEncoder().encodeToString(
            "[00:01.00]我在飞翔\n[00:05.00]天空与海".toByteArray(Charsets.UTF_8)
        )
        val fake = FakeHttpClient(
            handler = { _, url, _, _ ->
                when {
                    url.contains("fcg_query_lyric_new.fcg") -> HttpResponse(
                        200,
                        """{"code":0,"lyric":"$origB64","trans":""}"""
                    )
                    url == QqMusicApiClient.MUSICU_URL -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"trans":"$transB64"}}}"""
                    )
                    else -> HttpResponse(404, "")
                }
            }
        )
        val client = QqMusicApiClient(fake)
        val parsed = client.fetchLyrics("0039MnYb0qxYhV")

        assertEquals(2, parsed.lines.size)
        assertEquals("I'm flying", parsed.lines[0].original)
        assertEquals("我在飞翔", parsed.lines[0].translation)
        assertEquals("Sky & sea", parsed.lines[1].original)
        assertEquals("天空与海", parsed.lines[1].translation)
    }

    @Test
    fun `direct ptlogin QR creates polls and exchanges OAuth credential`() = runTest {
        var capturedState = ""
        val fake = FakeHttpClient(
            bytesHandler = { url, _ ->
                if (url.contains("/ssl/ptqrshow")) {
                    HttpBytesResponse(
                        code = 200,
                        bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
                        cookies = listOf("qrsig=QRSIG_VAL; Path=/")
                    )
                } else {
                    HttpBytesResponse(404, ByteArray(0))
                }
            },
            handler = { _, url, body, _ ->
                when {
                    url.contains("/ssl/ptqrlogin") -> HttpResponse(
                        200,
                        "ptuiCB('0','0','https://ssl.ptlogin2.graph.qq.com/check_sig?sig=1','0','登录成功','User')"
                    )
                    url.startsWith("https://ssl.ptlogin2.graph.qq.com/check_sig") -> HttpResponse(
                        code = 302,
                        body = "",
                        cookies = listOf(
                            "p_uin=o123456; Domain=.graph.qq.com",
                            "p_skey=PSKEY123; Domain=.graph.qq.com",
                            "pt_oauth_token=OATOK; Domain=.graph.qq.com"
                        ),
                        location = "https://graph.qq.com/oauth2.0/login_jump"
                    )
                    url.startsWith("https://graph.qq.com/oauth2.0/login_jump") -> HttpResponse(200, "ok")
                    url.startsWith("https://graph.qq.com/oauth2.0/authorize") -> {
                        capturedState = body.split('&').first { it.startsWith("state=") }.removePrefix("state=")
                        HttpResponse(
                            code = 302,
                            body = "",
                            location = "https://y.qq.com/portal/wx_redirect.html?code=CODE999&state=$capturedState"
                        )
                    }
                    url == QqMusicApiClient.MUSICU_URL -> HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req": {
                            "code": 0,
                            "data": {
                              "loginType": 2,
                              "musicid": 888888,
                              "str_musicid": "888888",
                              "musickey": "Q_H_L_2_TOKEN",
                              "encryptUin": "ENC888",
                              "nick": "JayFan"
                            }
                          }
                        }
                        """.trimIndent()
                    )
                    else -> HttpResponse(404, "")
                }
            }
        )

        val client = QqMusicApiClient(fake)
        val qr = client.createQrSession(QqMusicQrChannel.QQ)
        assertNotNull(qr)
        assertEquals("ptlogin:QRSIG_VAL", qr!!.key)
        assertTrue(qr.qrImageBase64.startsWith("data:image/png;base64,"))

        val poll = client.pollQrStatus(qr.key, QqMusicQrChannel.QQ)
        assertEquals(QrLoginStatus.AUTHORIZED, poll.status)
        assertTrue(client.cookie.contains("uin=888888"))
        assertTrue(client.cookie.contains("qm_keyst=Q_H_L_2_TOKEN"))
    }

    @Test
    fun `server mode QR login captures qqmusic_session token and fetches playlists`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, _, headers ->
                when {
                    url.contains("/login/qr/key") ->
                        HttpResponse(200, """{"code":200,"data":{"unikey":"UNIKEY_1"}}""")
                    url.contains("/login/qr/create") ->
                        HttpResponse(200, """{"code":200,"data":{"qrimg":"data:image/png;base64,AAAA"}}""")
                    url.contains("/login/qr/check") ->
                        HttpResponse(200, """{"code":803,"cookie":"qqmusic_session=SESS_ABC"}""")
                    url.contains("/login/status") -> {
                        assertEquals("SESS_ABC", headers["X-QQ-Session"])
                        HttpResponse(
                            200,
                            """{"code":200,"data":{"profile":{"str_musicid":"1000000000000000001","info":{"nick":"WeChatUser","headpic":"https://example.com/a.jpg"}}}}"""
                        )
                    }
                    url.contains("/user/vip") ->
                        HttpResponse(200, """{"code":200,"data":{"isVip":true,"vipLevel":"super"}}""")
                    url.contains("/user/playlist") ->
                        HttpResponse(
                            200,
                            """{"code":200,"playlist":[{"dirId":201,"dissName":"我喜欢","songNum":12},{"tid":778899,"dissName":"Chill Mix","songNum":25}]}"""
                        )
                    else -> HttpResponse(404, "")
                }
            }
        )

        val client = QqMusicApiClient(
            httpClient = fake,
            baseUrl = "http://192.168.1.50:3200",
            connectionMode = QqMusicConnectionMode.CUSTOM_SERVER
        )
        val qr = client.createQrSession(QqMusicQrChannel.QQMUSIC)
        assertEquals("UNIKEY_1", qr?.key)
        val poll = client.pollQrStatus("UNIKEY_1", QqMusicQrChannel.QQMUSIC)
        assertEquals(QrLoginStatus.AUTHORIZED, poll.status)

        val account = client.fetchLoginAccount()
        assertNotNull(account)
        assertEquals("1000000000000000001", account!!.userId)
        assertEquals("WeChatUser", account.nickname)
        assertTrue(account.isVip)
        assertEquals("super", account.vipLevel)

        val playlists = client.fetchUserPlaylists()
        assertEquals(2, playlists.size)
        assertEquals("qq_liked", playlists[0].id)
        assertEquals(12, playlists[0].songCount)
        assertEquals("qq_pl_778899", playlists[1].id)
    }

    @Test
    fun `extractAuthCredential and setSongLiked handle direct mode`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, body, _ ->
                assertEquals(QqMusicApiClient.MUSICU_URL, url)
                val req = MiniJson.parse(body).asObj()!!.obj("req_0")!!
                assertEquals("AddSonglist", req.str("method"))
                assertEquals(201, req.obj("param")?.int("dirId"))
                HttpResponse(200, """{"code":0,"req_0":{"code":0,"data":{"retCode":0}}}""")
            }
        )
        val client = QqMusicApiClient(fake, cookie = "uin=555; qm_keyst=KEY555; tmeLoginType=2")
        assertTrue(client.setSongLiked("0039MnYb0qxYhV:0039MnYb0qxYhV:97773", liked = true))
        assertNull(QqMusicApiClient.extractAuthCredential("uin=555"))
    }

    @Test
    fun `signed-in direct search falls back to lite anonymous when auth search returns empty`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, body, headers ->
                assertEquals(QqMusicApiClient.MUSICU_URL, url)
                val req = MiniJson.parse(body).asObj()!!
                val searchType = req.obj("req_0")?.obj("param")?.int("search_type")
                if (searchType == 0) {
                    HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"body":{"item_song":[]}}}}"""
                    )
                } else if (searchType == 7) {
                    assertEquals("tmeLoginType=-1", headers["Cookie"])
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "body": {
                                "item_song": [
                                  {
                                    "id": 97773,
                                    "mid": "0039MnYb0qxYhV",
                                    "name": "晴天",
                                    "interval": 269,
                                    "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
                                    "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"},
                                    "file": {"media_mid": "0039MnYb0qxYhV", "size_flac": 25000000}
                                  }
                                ]
                              }
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else {
                    HttpResponse(404, "")
                }
            }
        )
        val client = QqMusicApiClient(fake, cookie = "uin=123456; qm_keyst=KEY; tmeLoginType=2")
        val songs = client.searchSongs("晴天")

        assertEquals(1, songs.size)
        assertEquals("晴天", songs.first().title)
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun `server search reads top-level items and live album search parses albummid and HD cover`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, body, _ ->
                when {
                    url.startsWith("http://127.0.0.1:3200/search") -> HttpResponse(
                        200,
                        """
                        {
                          "code": 200,
                          "keyword": "叶惠美",
                          "type": "album",
                          "items": [
                            {
                              "albummid": "000MkMni19ClKG",
                              "albumName": "叶惠美",
                              "singer": "周杰伦",
                              "publish_date": "2003-07-31",
                              "song_num": 11,
                              "albumPic": "http://y.gtimg.cn/music/photo_new/T002R180x180M000000MkMni19ClKG.jpg"
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                    url == QqMusicApiClient.MUSICU_URL -> {
                        val req = MiniJson.parse(body).asObj()!!
                        val searchType = req.obj("req_0")?.obj("param")?.int("search_type")
                        assertEquals(2, searchType)
                        HttpResponse(
                            200,
                            """
                            {
                              "code": 0,
                              "req_0": {
                                "code": 0,
                                "data": {
                                  "body": {
                                    "item_album": [
                                      {
                                        "albummid": "000MkMni19ClKG",
                                        "albumName": "叶惠美",
                                        "singer": "周杰伦",
                                        "publish_date": "2003-07-31",
                                        "song_num": 11,
                                        "albumPic": "https://y.gtimg.cn/music/photo_new/T002R180x180M000000MkMni19ClKG.jpg"
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    }
                    else -> HttpResponse(404, "")
                }
            }
        )

        val serverClient = QqMusicApiClient(
            httpClient = fake,
            baseUrl = "http://127.0.0.1:3200",
            connectionMode = QqMusicConnectionMode.CUSTOM_SERVER
        )
        val serverAlbums = serverClient.searchAlbums("叶惠美")
        assertEquals(1, serverAlbums.size)
        assertEquals("qq_album_000MkMni19ClKG", serverAlbums[0].id)
        assertEquals("周杰伦", serverAlbums[0].artist)
        assertEquals(11, serverAlbums[0].trackCount)
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M000000MkMni19ClKG.jpg?max_age=2592000",
            serverAlbums[0].coverUrl
        )

        val directClient = QqMusicApiClient(fake)
        val directAlbums = directClient.searchAlbums("叶惠美")
        assertEquals(1, directAlbums.size)
        assertEquals("qq_album_000MkMni19ClKG", directAlbums[0].id)
    }

    @Test
    fun `fetchSongUrl classifies REQUIRES_VIP NO_COPYRIGHT and REGION_RESTRICTED failures`() = runTest {
        // 1. Direct VIP-required failure
        val vipHttp = FakeHttpClient(
            handler = { _, _, body, _ ->
                if (body.contains("get_song_detail_yqq")) {
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "track_info": {
                                "action": {"switch": 16897793, "msgid": 13, "alert": 41},
                                "pay": {"pay_play": 1, "pay_month": 1, "price_track": 200},
                                "file": {"media_mid": "0029VIP"}
                              }
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else {
                    HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"sip":[],"midurlinfo":[{"songmid":"001VIP","purl":""}]}}}"""
                    )
                }
            }
        )
        val vipClient = QqMusicApiClient(vipHttp, cookie = "uin=123456; qm_keyst=KEY; tmeLoginType=2")
        val vipFailure = vipClient.fetchSongUrl("001VIP:0029VIP:1", QualityPreference.AUTO)
        assertNotNull(vipFailure)
        assertEquals("", vipFailure!!.url)
        assertEquals(StreamFailureReason.REQUIRES_VIP, vipFailure.failureReason)

        // 2. Direct taken-down / no-copyright failure (bit 27 0x8000000 = 134217728)
        val noCopyHttp = FakeHttpClient(
            handler = { _, _, body, _ ->
                if (body.contains("get_song_detail_yqq")) {
                    HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "track_info": {
                                "action": {"switch": 134217728, "msgid": 0, "alert": 0},
                                "pay": {"pay_play": 0, "pay_month": 0}
                              }
                            }
                          }
                        }
                        """.trimIndent()
                    )
                } else {
                    HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"sip":[],"midurlinfo":[{"songmid":"001NOCOPY","purl":""}]}}}"""
                    )
                }
            }
        )
        val noCopyClient = QqMusicApiClient(noCopyHttp)
        val noCopyFailure = noCopyClient.fetchSongUrl("001NOCOPY", QualityPreference.AUTO)
        assertNotNull(noCopyFailure)
        assertEquals("", noCopyFailure!!.url)
        assertEquals(StreamFailureReason.NO_COPYRIGHT, noCopyFailure.failureReason)

        // 3. Server restriction classification for region_restricted
        val regionHttp = FakeHttpClient(
            handler = { _, _, _, _ ->
                HttpResponse(
                    200,
                    """
                    {
                      "code": 200,
                      "data": {
                        "playUrl": {
                          "001REG": {
                            "url": "",
                            "restriction": {
                              "key": "region_restricted",
                              "hint": {"key": "playback.maybe-region-restricted"}
                            }
                          }
                        }
                      }
                    }
                    """.trimIndent()
                )
            }
        )
        val regionClient = QqMusicApiClient(
            regionHttp,
            baseUrl = "http://127.0.0.1:3200",
            connectionMode = QqMusicConnectionMode.CUSTOM_SERVER
        )
        val regionFailure = regionClient.fetchSongUrl("001REG", QualityPreference.AUTO)
        assertNotNull(regionFailure)
        assertEquals("", regionFailure!!.url)
        assertEquals(StreamFailureReason.REGION_RESTRICTED, regionFailure.failureReason)
    }

    @Test
    fun `fetchUserPlaylists handles dirName name pagination official covers legacy fallback and liked enrichment`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, url, body, _ ->
                when {
                    url == QqMusicApiClient.MUSICU_URL && body.contains("GetPlaylistByUin") -> HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "v_playlist": [
                                {"dirId": 201, "dirName": "我喜欢", "songNum": 0, "picUrl": "http://y.qq.com/mediastyle/global/img/cover_love.png"},
                                {"dirId": 1, "tid": 555001, "dirName": "深夜单曲循环", "songNum": 42, "bigpicUrl": "http://y.gtimg.cn/music/photo_new/T002R300x300M000AAA.jpg"}
                              ]
                            }
                          }
                        }
                        """.trimIndent()
                    )
                    url == QqMusicApiClient.MUSICU_URL && body.contains("CgiGetDiss") && body.contains("\"dirid\":201") -> HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "req_0": {
                            "code": 0,
                            "data": {
                              "total_song_num": 182,
                              "songlist": [
                                {"id": 97773, "mid": "0039MnYb0qxYhV", "name": "晴天", "interval": 269, "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}], "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"}}
                              ]
                            }
                          }
                        }
                        """.trimIndent()
                    )
                    url == QqMusicApiClient.MUSICU_URL && body.contains("GetLoginUserInfo") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"info":{"nick":"User"}}}}"""
                    )
                    url.contains("fcg_get_profile_order_asset.fcg") && url.contains("reqtype=3") -> HttpResponse(
                        200,
                        """
                        {
                          "code": 0,
                          "data": {
                            "totalcdnum": 2,
                            "cdlist": [
                              {"dissid": 777001, "dissname": "每日30首", "songnum": 30, "dirType": 2, "logo": "https://y.gtimg.cn/calendar.png", "albumPicUrl": "https://y.gtimg.cn/music/photo_new/T002R300x300M000DAILY.jpg"},
                              {"dissid": 777002, "name": "收藏歌单乙", "songnum": 19, "logo": "http://qpic.y.qq.com/music_cover/abc/300?n=1"}
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    else -> HttpResponse(404, "")
                }
            }
        )

        // Cookie without encryptUin triggers legacy reqtype=3 favorite playlist fallback
        val client = QqMusicApiClient(fake, cookie = "uin=123456; qm_keyst=KEY; tmeLoginType=2")
        val playlists = client.fetchUserPlaylists()

        assertEquals(4, playlists.size)
        // Liked songs enriched from CgiGetDiss because dirId=201 had 0 + cover_love placeholder
        assertEquals("qq_liked", playlists[0].id)
        assertEquals(182, playlists[0].songCount)
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M000000MkMni19ClKG.jpg?max_age=2592000",
            playlists[0].coverUrl
        )
        // Created playlist using dirName + songNum + https normalization
        assertEquals("qq_pl_555001", playlists[1].id)
        assertEquals("深夜单曲循环", playlists[1].title)
        assertEquals(42, playlists[1].songCount)
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000AAA.jpg",
            playlists[1].coverUrl
        )
        // Official playlist (dirType = 2) prefers albumPicUrl over calendar logo
        assertEquals("qq_pl_777001", playlists[2].id)
        assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000DAILY.jpg", playlists[2].coverUrl)
        assertEquals(30, playlists[2].songCount)
        // Standard favorite playlist using name + songnum
        assertEquals("qq_pl_777002", playlists[3].id)
        assertEquals("收藏歌单乙", playlists[3].title)
        assertEquals(19, playlists[3].songCount)
    }

    @Test
    fun `fetchUserPlaylists paginates CgiGetPlaylistFavInfo across pages`() = runTest {
        val fake = FakeHttpClient(
            handler = { _, _, body, _ ->
                when {
                    body.contains("GetPlaylistByUin") -> HttpResponse(
                        200,
                        """{"code":0,"req_0":{"code":0,"data":{"v_playlist":[{"dirId":201,"dirName":"我喜欢","songNum":10,"picUrl":"https://y.gtimg.cn/liked.jpg"}]}}}"""
                    )
                    body.contains("CgiGetPlaylistFavInfo") -> {
                        val offset = MiniJson.parse(body).asObj()!!.obj("req_0")!!.obj("param")!!.int("offset") ?: 0
                        if (offset == 0) {
                            HttpResponse(
                                200,
                                """{"code":0,"req_0":{"code":0,"data":{"hasmore":1,"v_list":[{"tid":888001,"name":"Page 1 List","songnum":11,"logo":"https://qpic.y.qq.com/music_cover/p1/300?n=1"}]}}}"""
                            )
                        } else {
                            HttpResponse(
                                200,
                                """{"code":0,"req_0":{"code":0,"data":{"hasmore":0,"v_list":[{"tid":888002,"name":"Page 2 List","songnum":22,"logo":"https://qpic.y.qq.com/music_cover/p2/300?n=1"}]}}}"""
                            )
                        }
                    }
                    else -> HttpResponse(404, "")
                }
            }
        )
        val client = QqMusicApiClient(
            fake,
            cookie = "uin=123456; qm_keyst=KEY; tmeLoginType=2; encryptUin=ENC123"
        )
        val playlists = client.fetchUserPlaylists()
        assertEquals(3, playlists.size)
        assertEquals("qq_liked", playlists[0].id)
        assertEquals(10, playlists[0].songCount)
        assertEquals("qq_pl_888001", playlists[1].id)
        assertEquals("Page 1 List", playlists[1].title)
        assertEquals(11, playlists[1].songCount)
        assertEquals("qq_pl_888002", playlists[2].id)
        assertEquals("Page 2 List", playlists[2].title)
        assertEquals(22, playlists[2].songCount)
    }
}
