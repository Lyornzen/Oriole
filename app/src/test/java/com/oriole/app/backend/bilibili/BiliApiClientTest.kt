package com.oriole.app.backend.bilibili

import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SourceType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Locale

class BiliApiClientTest {

    private class FakeHttpClient(
        private val handler: (method: String, url: String, headers: Map<String, String>) -> HttpResponse
    ) : HttpClient {
        val requests = mutableListOf<Triple<String, String, Map<String, String>>>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requests.add(Triple("GET", url, headers))
            return handler("GET", url, headers)
        }

        override suspend fun postForm(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>
        ): HttpResponse {
            requests.add(Triple("POST", url, headers))
            return handler("POST", url, headers)
        }
    }

    @Test
    fun `signWbiParams sorts keys filters special chars encodes spaces as percent-20 and appends MD5 w_rid`() {
        val signed = BiliApiClient.signWbiParams(
            params = mapOf(
                "keyword" to "hello world!'()*",
                "bvid" to "BV1xx411c7mD"
            ),
            mixinKey = "abcdef0123456789abcdef0123456789",
            wts = 1700000000L
        )
        val expectedQuery = "bvid=BV1xx411c7mD&keyword=hello%20world&wts=1700000000"
        val md5 = MessageDigest.getInstance("MD5")
            .digest((expectedQuery + "abcdef0123456789abcdef0123456789").toByteArray(Charsets.UTF_8))
            .joinToString("") { b -> String.format(Locale.US, "%02x", b.toInt() and 0xFF) }
        assertEquals("$expectedQuery&w_rid=$md5", signed)
    }

    @Test
    fun `ensureSpiCookies fetches buvid3 and buvid4 once when unsigned and injects Cookie header`() = runTest {
        var spiCalls = 0
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> {
                    spiCalls++
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"b_3":"BUVID3_VAL","b_4":"BUVID4_VAL"}}""",
                        cookies = listOf("b_nut=1700000000; Path=/")
                    )
                }
                url.contains("/x/v2/rank/region") -> HttpResponse(200, """{"code":0,"data":[]}""")
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)
        client.fetchMusicHotRank()
        client.fetchMusicHotRank()

        assertEquals(1, spiCalls)
        val rankHeaders = fakeHttp.requests.last().third
        val cookieHeader = rankHeaders["Cookie"].orEmpty()
        assertTrue(cookieHeader.contains("buvid3=BUVID3_VAL"))
        assertTrue(cookieHeader.contains("buvid4=BUVID4_VAL"))
        assertEquals(BiliApiClient.REFERER_BILIBILI, rankHeaders["Referer"])
    }

    @Test
    fun `QR login handles 86101 86090 0 AUTHORIZED 86038 EXPIRED and fetchLoginAccount`() = runTest {
        var pollIdx = 0
        val pollResponses = listOf(
            HttpResponse(200, """{"code":0,"data":{"code":86101,"message":"not scanned"}}"""),
            HttpResponse(200, """{"code":0,"data":{"code":86090,"message":"scanned"}}"""),
            HttpResponse(
                200,
                """{"code":0,"data":{"code":0,"message":"success"}}""",
                cookies = listOf(
                    "SESSDATA=bili_sess_123; Path=/; HttpOnly",
                    "bili_jct=csrf_abc; Path=/",
                    "DedeUserID=123456; Path=/"
                )
            ),
            HttpResponse(200, """{"code":0,"data":{"code":86038,"message":"expired"}}""")
        )
        val fakeHttp = FakeHttpClient { _, url, headers ->
            when {
                url.contains("/qrcode/generate") -> {
                    assertEquals(BiliApiClient.REFERER_LOGIN, headers["Referer"])
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"qrcode_key":"qkey_01","url":"https://passport.bilibili.com/h5-app/passport/login/scan?navhide=1&qrcode_key=qkey_01"}}"""
                    )
                }
                url.contains("/qrcode/poll") -> pollResponses[pollIdx++]
                url.contains("/x/web-interface/nav") -> {
                    assertTrue(headers["Cookie"].orEmpty().contains("SESSDATA=bili_sess_123"))
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"isLogin":true,"mid":123456,"uname":"BiliTester","face":"http://i0.hdslb.com/bfs/face/avatar.jpg","vip":{"type":2}}}"""
                    )
                }
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)

        val qr = client.generateQr()!!
        assertEquals("qkey_01", qr.key)
        assertTrue(qr.qrUrl.contains("qkey_01"))

        assertEquals(QrLoginStatus.WAITING, client.pollQr(qr.key).status)
        assertEquals(QrLoginStatus.CONFIRMING, client.pollQr(qr.key).status)
        val auth = client.pollQr(qr.key)
        assertEquals(QrLoginStatus.AUTHORIZED, auth.status)
        assertEquals("bili_sess_123", BiliApiClient.extractSessData(auth.cookie!!))
        assertEquals(123456L, BiliApiClient.extractDedeUserId(auth.cookie!!))
        assertEquals(QrLoginStatus.EXPIRED, client.pollQr(qr.key).status)

        client.cookie = auth.cookie!!
        val account = client.fetchLoginAccount()!!
        assertEquals(123456L, account.mid)
        assertEquals("BiliTester", account.uname)
        assertEquals("https://i0.hdslb.com/bfs/face/avatar.jpg", account.faceUrl)
        assertEquals(2, account.vipType)
    }

    @Test
    fun `searchVideos searchUploaders and fetchMusicHotRank strip tags parse durations and convert avid`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "a".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "b".repeat(32) + ".png"
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/web-interface/wbi/search/type") && url.contains("search_type=video") -> {
                    assertTrue(url.contains("w_rid="))
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"result":[{"bvid":"BV1xx411c7mD","title":"<em class=\"keyword\">Neri</em> &amp; Cover","author":"UploaderA","mid":77,"pic":"//i1.hdslb.com/bfs/archive/pic1.jpg","duration":"04:12","typename":"翻唱"}]}}"""
                    )
                }
                url.contains("/x/web-interface/wbi/search/type") && url.contains("search_type=bili_user") -> {
                    assertTrue(url.contains("w_rid="))
                    HttpResponse(
                        200,
                        """{"code":0,"data":{"result":[{"mid":77,"uname":"<em>UploaderA</em>","upic":"//i2.hdslb.com/bfs/face/u.jpg","videos":19}]}}"""
                    )
                }
                url.contains("/x/v2/rank/region") -> HttpResponse(
                    200,
                    """{"code":0,"data":[{"param":"170001","title":"Hot &quot;Track&quot;","author":"RankUP","mid":88,"pic":"http://i0.hdslb.com/bfs/archive/r.jpg","duration":"3:05","tname":"原创音乐"}]}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)

        val videos = client.searchVideos("Neri")
        assertEquals(1, videos.size)
        val v = videos.single()
        assertEquals("bili_BV1xx411c7mD", v.id)
        assertEquals("BV1xx411c7mD", v.remoteId)
        assertEquals("Neri & Cover", v.title)
        assertEquals(252, v.durationSec)
        assertEquals("https://i1.hdslb.com/bfs/archive/pic1.jpg", v.coverUrl)
        assertEquals(SourceType.BILIBILI, v.source)
        assertEquals("bili_up_77", v.artistId)

        val uploaders = client.searchUploaders("UploaderA")
        assertEquals("bili_up_77", uploaders.single().id)
        assertEquals("UploaderA", uploaders.single().name)
        assertEquals("https://i2.hdslb.com/bfs/face/u.jpg", uploaders.single().avatarUrl)
        assertEquals(19, uploaders.single().musicCount)

        val rankSongs = client.fetchMusicHotRank(limit = 5)
        val expectedBvid = BiliVideoIdCodec.aidToBvid(170001L)
        assertEquals("bili_$expectedBvid", rankSongs.single().id)
        assertEquals(expectedBvid, rankSongs.single().remoteId)
        assertEquals("Hot \"Track\"", rankSongs.single().title)
        assertEquals(185, rankSongs.single().durationSec)
        assertEquals(SourceType.BILIBILI, rankSongs.single().source)
    }

    @Test
    fun `resolveAudioStream prioritizes upos handles DASH flac hires fallback excludedLevels and mp4`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "c".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "d".repeat(32) + ".png"
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/web-interface/wbi/view") ->
                    HttpResponse(200, """{"code":0,"data":{"cid":998877}}""")
                url.contains("/x/player/wbi/playurl") -> HttpResponse(
                    200,
                    """{
                      "code": 0,
                      "data": {
                        "dash": {
                          "flac": {
                            "audio": {
                              "bandwidth": 1650000,
                              "baseUrl": "https://xy-mirror.example.com/hires.flac",
                              "backupUrl": ["https://upos-sz-mirrorcos.bilivideo.com/hires.flac"]
                            }
                          },
                          "audio": [
                            {"id": 30280, "bandwidth": 192000, "baseUrl": "https://upos-sz-mirrorali.bilivideo.com/high.m4a"},
                            {"id": 30216, "bandwidth": 64000, "baseUrl": "https://upos-sz-mirrorali.bilivideo.com/low.m4a"}
                          ]
                        }
                      }
                    }"""
                )
                url.contains("/x/player/playurl") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"durl":[{"url":"https://upos-sz-mirrorhw.bilivideo.com/fallback.mp4"}]}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)

        val prioritized = BiliApiClient.prioritizeBiliStreamUrls(
            listOf(
                "https://other.cdn.com/x.m4a",
                "https://cn-bj-cc-01.bilivideo.com/y.m4a",
                "https://upos-sz-mirrorcos.bilivideo.com/z.m4a"
            )
        )
        assertEquals("https://upos-sz-mirrorcos.bilivideo.com/z.m4a", prioritized.first())

        val hiRes = client.resolveAudioStream("BV1xx411c7mD", QualityPreference.HI_RES)!!
        assertEquals("https://upos-sz-mirrorcos.bilivideo.com/hires.flac", hiRes.url)
        assertEquals(AudioQuality.HI_RES, hiRes.quality)
        assertEquals("hires", hiRes.level)
        assertEquals("https://www.bilibili.com", hiRes.headers["Referer"])

        val highTier = client.resolveAudioStream(
            bvid = "BV1xx411c7mD",
            quality = QualityPreference.HI_RES,
            excludedLevels = setOf("hires", "dolby")
        )!!
        assertEquals("https://upos-sz-mirrorali.bilivideo.com/high.m4a", highTier.url)
        assertEquals(AudioQuality.SQ, highTier.quality)
        assertEquals("high", highTier.level)

        val mp4Fallback = client.resolveAudioStream(
            bvid = "BV1xx411c7mD",
            quality = QualityPreference.HI_RES,
            excludedLevels = setOf("hires", "dolby", "high", "medium", "low")
        )!!
        assertEquals("https://upos-sz-mirrorhw.bilivideo.com/fallback.mp4", mp4Fallback.url)
        assertEquals("mp4", mp4Fallback.level)
        assertEquals("https://www.bilibili.com", mp4Fallback.headers["Referer"])
    }

    @Test
    fun `fetchLyrics prefers Chinese manual subtitles and strips edge music notes`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "e".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "f".repeat(32) + ".png"
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/web-interface/wbi/view") -> HttpResponse(200, """{"code":0,"data":{"cid":555}}""")
                url.contains("/x/player/wbi/v2") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"subtitle":{"subtitles":[
                        {"lan":"ai-zh","type":1,"subtitle_url":"//aisub.hdslb.com/ai.json"},
                        {"lan":"zh-CN","type":0,"subtitle_url":"//aisub.hdslb.com/zh_manual.json"}
                    ]}}}"""
                )
                url.contains("zh_manual.json") -> HttpResponse(
                    200,
                    """{"body":[
                        {"from":1.2,"to":3.5,"content":"♪ 第一行歌词 ♫"},
                        {"from":4.0,"to":6.0,"content":"♪♪"}
                    ]}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)
        val lyrics = client.fetchLyrics("BV1xx411c7mD")
        assertNotNull(lyrics)
        assertFalse(lyrics!!.isWordByWord)
        assertEquals(1, lyrics.lines.size)
        assertEquals("第一行歌词", lyrics.lines.single().original)
        assertEquals(1.2f, lyrics.lines.single().startSec, 0.01f)
    }

    @Test
    fun `fetchUserFavFolders fetchFavFolderTracks and fetchUploaderDetail parse Bilibili metadata cleanly`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "1".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "2".repeat(32) + ".png"
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/v3/fav/folder/created/list-all") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"list":[{"id":4455,"title":"Bili Music Fav","media_count":12,"intro":"Saved OSTs","cover":"http://i0.hdslb.com/bfs/fav.jpg"}]}}"""
                )
                url.contains("/x/v3/fav/resource/list") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"has_more":false,"medias":[
                        {"bvid":"BV1aa411a7aA","title":"OST One","duration":240,"cover":"//i0.hdslb.com/bfs/ost1.jpg","upper":{"mid":90,"name":"OSTUploader"}},
                        {"bvid":"BV1bb411b7bB","title":"已失效视频","duration":10,"upper":{"mid":90,"name":"OSTUploader"}}
                    ]}}"""
                )
                url.contains("/x/space/wbi/acc/info") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"name":"OSTUploader","face":"http://i1.hdslb.com/bfs/face/up90.jpg"}}"""
                )
                url.contains("/x/space/wbi/arc/search") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"list":{"vlist":[{"bvid":"BV1cc411c7cC","title":"Space Track","length":"02:30","author":"OSTUploader","pic":"//i2.hdslb.com/bfs/sp.jpg"}]}}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)

        val folders = client.fetchUserFavFolders(123456L)
        assertEquals("bili_fav_4455", folders.single().id)
        assertEquals("Bili Music Fav", folders.single().title)
        assertEquals(12, folders.single().songCount)
        assertEquals("https://i0.hdslb.com/bfs/fav.jpg", folders.single().coverUrl)

        val favTracks = client.fetchFavFolderTracks("bili_fav_4455")
        assertEquals(1, favTracks.size)
        assertEquals("bili_BV1aa411a7aA", favTracks.single().id)
        assertEquals("https://i0.hdslb.com/bfs/ost1.jpg", favTracks.single().coverUrl)

        val upDetail = client.fetchUploaderDetail("bili_up_90", "OSTUploader")
        assertEquals("https://i1.hdslb.com/bfs/face/up90.jpg", upDetail.avatarUrl)
        assertEquals("bili_BV1cc411c7cC", upDetail.songs.single().id)
        assertEquals(150, upDetail.songs.single().durationSec)
    }

    @Test
    fun `Bilibili resolves real bitrate tiers fav folder first-video covers and likeVideo`() = runTest {
        val postedForms = mutableListOf<Pair<String, Map<String, String>>>()
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "a".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "b".repeat(32) + ".png"
        val fakeHttp = object : HttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): HttpResponse = when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":true,"mid":10,"uname":"U","wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/v3/fav/folder/created/list-all") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"list":[{"id":7001,"title":"Empty Cover Fav","media_count":3,"cover":""}]}}"""
                )
                url.contains("/x/v3/fav/resource/list") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"medias":[{"cover":"http://i2.hdslb.com/bfs/first_fav_video.jpg"}]}}"""
                )
                url.contains("/x/web-interface/wbi/view") -> HttpResponse(200, """{"code":0,"data":{"cid":111}}""")
                url.contains("/x/player/wbi/playurl") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"dash":{"audio":[
                        {"id":30280,"bandwidth":320000,"baseUrl":"https://upos-sz-mirrorcos.bilivideo.com/sq.m4a"},
                        {"id":30216,"bandwidth":128000,"baseUrl":"https://upos-sz-mirrorcos.bilivideo.com/hq.m4a"}
                    ]}}}"""
                )
                else -> HttpResponse(404, "")
            }

            override suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String>): HttpResponse {
                postedForms.add(url to form)
                return HttpResponse(200, """{"code":0,"message":"0"}""")
            }
        }
        val client = BiliApiClient(fakeHttp, cookie = "SESSDATA=s; bili_jct=csrf_token_99; DedeUserID=10")

        val folders = client.fetchUserFavFolders(10L)
        assertEquals("https://i2.hdslb.com/bfs/first_fav_video.jpg", folders.single().coverUrl)

        val sqStream = client.resolveAudioStream("BV1xx411c7mD", QualityPreference.FLAC)!!
        assertEquals(AudioQuality.SQ, sqStream.quality)
        assertEquals(320_000, sqStream.bitrate)
        assertEquals("M4A", sqStream.format)

        val hqStream = client.resolveAudioStream(
            bvid = "BV1xx411c7mD",
            quality = QualityPreference.FLAC,
            excludedLevels = setOf("high")
        )!!
        assertEquals(AudioQuality.HQ, hqStream.quality)
        assertEquals(128_000, hqStream.bitrate)

        assertTrue(client.likeVideo("bili_BV1xx411c7mD", like = true))
        assertEquals("BV1xx411c7mD", postedForms.last().second["bvid"])
        assertEquals("1", postedForms.last().second["like"])
        assertEquals("csrf_token_99", postedForms.last().second["csrf"])

        assertTrue(client.likeVideo("BV1xx411c7mD", like = false))
        assertEquals("2", postedForms.last().second["like"])
    }

    @Test
    fun `fetchUserFavFolders enriches beyond 12 folders skips empty or invalid covers and falls back cleanly`() = runTest {
        val listAllItems = (1..14).joinToString(",") { idx ->
            """{"id":${8000 + idx},"title":"Fav $idx","media_count":4,"cover":""}"""
        }
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/v3/fav/folder/created/list-all") ->
                    HttpResponse(200, """{"code":0,"data":{"list":[$listAllItems]}}""")
                url.contains("/x/v3/fav/folder/created/list?") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"has_more":false,"list":[
                        {"id":8001,"cover":"http://i0.hdslb.com/bfs/bulk_8001.jpg","intro":"Bulk Intro"},
                        {"id":8002,"cover":"https://i0.hdslb.com/bfs/archive/be27fd62c99036dce67efface486fb0a88ffed06.png"}
                    ]}}"""
                )
                url.contains("/x/v3/fav/resource/list") && url.contains("media_id=8002") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"info":{"cover":""},"medias":[
                        {"title":"已失效视频","attr":9,"cover":"http://i0.hdslb.com/bfs/archive/be27fd62c99036dce67efface486fb0a88ffed06.png"},
                        {"title":"Valid Track","attr":0,"cover":"//i1.hdslb.com/bfs/valid_8002.jpg"}
                    ]}}"""
                )
                url.contains("/x/v3/fav/resource/list") && url.contains("media_id=8003") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"info":{"cover":"http://i0.hdslb.com/bfs/info_8003.jpg"},"medias":[{"title":"NoCoverMedia","cover":""}]}}"""
                )
                url.contains("/x/v3/fav/resource/list") && url.contains("media_id=8004") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"info":{"cover":""},"medias":[]}}"""
                )
                url.contains("/x/v3/fav/folder/info") && url.contains("media_id=8004") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"cover":"http://i2.hdslb.com/bfs/folder_info_8004.jpg"}}"""
                )
                url.contains("/x/v3/fav/resource/list") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"medias":[{"title":"Track","cover":"//i0.hdslb.com/bfs/folder_cover.jpg"}]}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp, cookie = "SESSDATA=s; DedeUserID=10")

        val folders = client.fetchUserFavFolders(10L)
        assertEquals(14, folders.size)
        assertEquals("https://i0.hdslb.com/bfs/bulk_8001.jpg", folders[0].coverUrl)
        assertEquals("Bulk Intro", folders[0].detail)
        assertEquals("https://i1.hdslb.com/bfs/valid_8002.jpg", folders[1].coverUrl)
        assertEquals("https://i0.hdslb.com/bfs/info_8003.jpg", folders[2].coverUrl)
        assertEquals("https://i2.hdslb.com/bfs/folder_info_8004.jpg", folders[3].coverUrl)
        assertEquals("https://i0.hdslb.com/bfs/folder_cover.jpg", folders[13].coverUrl)
    }

    @Test
    fun `fetchMusicHotRank parses cover field filters placeholder and backfills from ranking v2`() = runTest {
        val sampleImg = "https://i0.hdslb.com/bfs/wbi/" + "a".repeat(32) + ".png"
        val sampleSub = "https://i0.hdslb.com/bfs/wbi/" + "b".repeat(32) + ".png"
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/web-interface/nav") ->
                    HttpResponse(200, """{"code":0,"data":{"isLogin":false,"wbi_img":{"img_url":"$sampleImg","sub_url":"$sampleSub"}}}""")
                url.contains("/x/v2/rank/region") -> HttpResponse(
                    200,
                    """{"code":0,"data":[
                        {"param":"170001","title":"Song With Cover","author":"UP1","cover":"http://i0.hdslb.com/bfs/archive/app_cover.jpg","duration":180,"rname":"音乐"},
                        {"param":"170002","title":"Placeholder Song","author":"UP2","cover":"https://i0.hdslb.com/bfs/archive/be27fd62c99036dce67efface486fb0a88ffed06.png","duration":200}
                    ]}"""
                )
                url.contains("/x/web-interface/ranking/v2") -> HttpResponse(
                    200,
                    """{"code":0,"data":{"list":[
                        {"bvid":"${BiliVideoIdCodec.aidToBvid(170002L)}","pic":"//i1.hdslb.com/bfs/archive/fallback_v2.jpg"}
                    ]}}"""
                )
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)
        val songs = client.fetchMusicHotRank(limit = 10)
        assertEquals(2, songs.size)
        assertEquals("https://i0.hdslb.com/bfs/archive/app_cover.jpg", songs[0].coverUrl)
        assertEquals("https://i1.hdslb.com/bfs/archive/fallback_v2.jpg", songs[1].coverUrl)
    }

    @Test
    fun `fetchFavFolderTracksPage paginates beyond 40 tracks across pages`() = runTest {
        fun pageJson(pn: Int, count: Int, hasMore: Boolean): String {
            val start = (pn - 1) * 20 + 1
            val medias = (start until start + count).joinToString(",") { idx ->
                val bvid = BiliVideoIdCodec.aidToBvid(100_000L + idx)
                """{"bvid":"$bvid","title":"Fav Track $idx","duration":180,"cover":"//i0.hdslb.com/bfs/$idx.jpg","upper":{"name":"UP $idx","mid":$idx}}"""
            }
            return """{"code":0,"data":{"info":{"media_count":45},"has_more":$hasMore,"medias":[$medias]}}"""
        }
        val fakeHttp = FakeHttpClient { _, url, _ ->
            when {
                url.contains("/x/frontend/finger/spi") -> HttpResponse(200, """{"code":0,"data":{"b_3":"b3","b_4":"b4"}}""")
                url.contains("/x/v3/fav/resource/list") && url.contains("pn=1") -> HttpResponse(200, pageJson(1, 20, true))
                url.contains("/x/v3/fav/resource/list") && url.contains("pn=2") -> HttpResponse(200, pageJson(2, 20, true))
                url.contains("/x/v3/fav/resource/list") && url.contains("pn=3") -> HttpResponse(200, pageJson(3, 5, false))
                else -> HttpResponse(404, "")
            }
        }
        val client = BiliApiClient(fakeHttp)
        val page1 = client.fetchFavFolderTracksPage("bili_fav_999", offset = 0, limit = 40)
        assertEquals(40, page1.songs.size)
        assertEquals(45, page1.totalCount)
        assertTrue(page1.hasMore)
        assertEquals(40, page1.nextOffset)

        val page2 = client.fetchFavFolderTracksPage("bili_fav_999", offset = page1.nextOffset, limit = 40)
        assertEquals(5, page2.songs.size)
        assertFalse(page2.hasMore)
        assertEquals("Fav Track 41", page2.songs.first().title)
        assertEquals("Fav Track 45", page2.songs.last().title)
    }
}
