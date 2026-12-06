package com.oriole.app.backend.bilibili

import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.backend.net.JsonArr
import com.oriole.app.backend.net.JsonObj
import com.oriole.app.backend.net.JsonValue
import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.arr
import com.oriole.app.backend.net.bool
import com.oriole.app.backend.net.double
import com.oriole.app.backend.net.int
import com.oriole.app.backend.net.long
import com.oriole.app.backend.net.obj
import com.oriole.app.backend.net.str
import com.oriole.app.backend.netease.NetEaseApiClient
import com.oriole.app.backend.storage.AppLogger
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.BiliAccount
import com.oriole.app.data.LyricLine
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistItem
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class BiliQrCreateResult(
    val key: String,
    val qrUrl: String
)

data class BiliQrCheckResult(
    val status: QrLoginStatus,
    val message: String,
    val cookie: String?
)

/**
 * Pure-Kotlin Bilibili Web & App API client (modeled on `cwuom/NeriPlayer`):
 * handles SPI anonymous fingerprint cookies, WBI MD5 parameter signing + GenWebTicket fallback,
 * Web QR login (`SESSDATA` / `DedeUserID`), music hot/copyright charts, WBI video/uploader search,
 * user favorite folders, DASH Hi-Res/Dolby/audio stream resolution with `Referer` headers,
 * and CC subtitle lyrics parsing.
 */
class BiliApiClient(
    private val httpClient: HttpClient,
    @Volatile var cookie: String = ""
) {
    @Volatile
    var lastError: String? = null

    @Volatile
    private var spiCookies: String = ""

    @Volatile
    private var spiFetchedAtMs: Long = 0L

    @Volatile
    private var cachedMixinKey: String = ""

    @Volatile
    private var mixinFetchedAtMs: Long = 0L

    suspend fun ensureSpiCookies() {
        val existingMap = NetEaseApiClient.parseCookieMap(cookie)
        if (!existingMap["buvid3"].isNullOrBlank()) return
        val now = System.currentTimeMillis()
        if (spiCookies.isNotBlank() && (now - spiFetchedAtMs) < SPI_CACHE_TTL_MS) return

        val resp = executeRequest {
            httpClient.get(
                url = "$API_HOST/x/frontend/finger/spi",
                headers = mapOf(
                    "User-Agent" to SPI_UA,
                    "Referer" to REFERER_BILIBILI
                )
            )
        } ?: return

        val spiMap = LinkedHashMap<String, String>()
        for (sc in resp.cookies) {
            NetEaseApiClient.applyCookieStream(spiMap, sc)
        }
        val root = if (resp.code in 200..299 && resp.body.isNotBlank()) {
            MiniJson.parseOrNull(resp.body)
        } else {
            null
        }
        val data = root?.obj("data")
        data?.str("b_3")?.takeIf { it.isNotBlank() }?.let { spiMap["buvid3"] = it }
        data?.str("b_4")?.takeIf { it.isNotBlank() }?.let { spiMap["buvid4"] = it }
        if (spiMap.isNotEmpty()) {
            spiCookies = spiMap.entries.joinToString("; ") { (k, v) -> "$k=$v" }
            spiFetchedAtMs = now
        }
    }

    suspend fun generateQr(): BiliQrCreateResult? {
        lastError = null
        val resp = executeRequest {
            httpClient.get(
                url = "$PASSPORT_HOST/x/passport-login/web/qrcode/generate",
                headers = mapOf(
                    "Referer" to REFERER_LOGIN,
                    "User-Agent" to BILI_WEB_UA
                )
            )
        } ?: return null
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            lastError = "HTTP ${resp.code} from passport.bilibili.com"
            AppLogger.w("Bili", "QR generate failed: $lastError")
            return null
        }
        val data = MiniJson.parseOrNull(resp.body)?.obj("data") ?: return null
        val key = data.str("qrcode_key")?.takeIf { it.isNotBlank() } ?: return null
        val qrUrl = data.str("url")?.takeIf { it.isNotBlank() } ?: return null
        return BiliQrCreateResult(key = key, qrUrl = qrUrl)
    }

    suspend fun pollQr(qrcodeKey: String): BiliQrCheckResult {
        lastError = null
        val encodedKey = URLEncoder.encode(qrcodeKey, "UTF-8")
        val resp = executeRequest {
            httpClient.get(
                url = "$PASSPORT_HOST/x/passport-login/web/qrcode/poll?qrcode_key=$encodedKey",
                headers = mapOf(
                    "Referer" to REFERER_LOGIN,
                    "User-Agent" to BILI_WEB_UA
                )
            )
        } ?: return BiliQrCheckResult(
            status = QrLoginStatus.UNKNOWN,
            message = lastError ?: "Network error",
            cookie = null
        )

        val root = MiniJson.parseOrNull(resp.body)
        val data = root?.obj("data")
        val code = data?.int("code") ?: -1
        val message = data?.str("message").orEmpty()
        return when (code) {
            0 -> {
                var merged = NetEaseApiClient.mergeCookies(
                    existingCookie = "",
                    setCookies = resp.cookies,
                    bodyCookie = null
                )
                // Some mock/custom responses provide DedeUserID inside redirect URL if Set-Cookie omitted it.
                val callbackUrl = data?.str("url").orEmpty()
                if (extractDedeUserId(merged) == null && callbackUrl.contains("DedeUserID=")) {
                    val uid = Regex("""DedeUserID=(\d+)""").find(callbackUrl)?.groupValues?.getOrNull(1)
                    if (!uid.isNullOrBlank()) {
                        merged = if (merged.isBlank()) "DedeUserID=$uid" else "$merged; DedeUserID=$uid"
                    }
                }
                BiliQrCheckResult(
                    status = QrLoginStatus.AUTHORIZED,
                    message = message.ifBlank { "Authorized" },
                    cookie = merged.takeIf { it.isNotBlank() }
                )
            }
            86038 -> BiliQrCheckResult(QrLoginStatus.EXPIRED, message.ifBlank { "QR expired" }, null)
            86090 -> BiliQrCheckResult(QrLoginStatus.CONFIRMING, message.ifBlank { "Confirm on phone" }, null)
            86101 -> BiliQrCheckResult(QrLoginStatus.WAITING, message.ifBlank { "Waiting for scan" }, null)
            else -> BiliQrCheckResult(QrLoginStatus.UNKNOWN, message, null)
        }
    }

    suspend fun fetchLoginAccount(): BiliAccount? {
        lastError = null
        val root = getJson("$API_HOST/x/web-interface/nav") ?: return null
        if (root.int("code") != 0) return null
        val data = root.obj("data") ?: return null
        if (data.bool("isLogin") != true) return null
        val mid = data.long("mid") ?: return null
        if (mid <= 0L) return null
        val uname = data.str("uname")?.takeIf { it.isNotBlank() } ?: "Bilibili User"
        val face = normalizeBiliCover(data.str("face"))
        val vipType = data.obj("vip")?.int("type") ?: data.int("vipType") ?: 0
        return BiliAccount(
            mid = mid,
            uname = uname,
            faceUrl = face,
            vipType = vipType
        )
    }

    suspend fun fetchMusicHotRank(limit: Int = 30): List<Song> {
        lastError = null
        ensureSpiCookies()
        val pageSize = limit.coerceIn(50, 100)
        val root = getJson("$APP_HOST/x/v2/rank/region?rid=3&type=all&pn=1&ps=$pageSize")
        val arr = root?.arr("data")
        val songs = ArrayList<Song>(limit.coerceAtLeast(1))
        if (arr != null) {
            for (i in 0 until arr.size) {
                if (songs.size >= limit) break
                val item = arr.obj(i) ?: continue
                val aid = item.str("param")?.toLongOrNull()
                    ?: item.long("param")
                    ?: item.long("aid")
                val bvid = item.str("bvid")?.takeIf { it.startsWith("BV") }
                    ?: aid?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                    ?: continue
                val title = cleanHtmlText(item.str("title").orEmpty())
                if (title.isBlank()) continue
                val author = cleanHtmlText(
                    item.str("author")
                        ?: item.str("name")
                        ?: item.obj("owner")?.str("name")
                        ?: "Bilibili UP"
                )
                val cover = normalizeValidBiliCover(
                    item.str("cover") ?: item.str("pic") ?: item.str("first_frame")
                )
                val dur = item.int("duration") ?: parseDurationStr(item.str("duration")) ?: 180
                val mid = (item.long("mid") ?: item.obj("owner")?.long("mid"))?.takeIf { it > 0L }
                val albumName = cleanHtmlText(
                    item.str("rname") ?: item.str("tname") ?: item.str("name") ?: "Bilibili Music Hot"
                )
                songs.add(
                    Song(
                        id = "bili_$bvid",
                        title = title,
                        artist = author,
                        album = albumName,
                        durationSec = dur.coerceAtLeast(1),
                        source = SourceType.BILIBILI,
                        quality = AudioQuality.HQ,
                        coverIndex = coverIndexFor(bvid),
                        remoteId = bvid,
                        coverUrl = cover,
                        artistId = mid?.let { "bili_up_$it" },
                        albumId = bvid
                    )
                )
            }
        }

        if (songs.isEmpty() || songs.any { it.coverUrl.isNullOrBlank() }) {
            val webRoot = getWbiJson(
                "$API_HOST/x/web-interface/ranking/v2",
                mapOf("rid" to "3", "type" to "all")
            ) ?: getJson("$API_HOST/x/web-interface/ranking/v2?rid=3&type=all")
            val webArr = webRoot?.obj("data")?.arr("list")
            if (webArr != null && webArr.size > 0) {
                val webCoversByBvid = HashMap<String, String>(webArr.size)
                val webSongs = ArrayList<Song>(minOf(webArr.size, limit))
                for (i in 0 until webArr.size) {
                    val item = webArr.obj(i) ?: continue
                    val bvid = item.str("bvid")?.takeIf { it.startsWith("BV") }
                        ?: item.long("aid")?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                        ?: continue
                    val cover = normalizeValidBiliCover(
                        item.str("pic") ?: item.str("cover") ?: item.str("first_frame")
                    )
                    if (!cover.isNullOrBlank()) {
                        webCoversByBvid[bvid] = cover
                    }
                    if (songs.isEmpty() && webSongs.size < limit) {
                        val title = cleanHtmlText(item.str("title").orEmpty())
                        if (title.isBlank()) continue
                        val owner = item.obj("owner")
                        val author = cleanHtmlText(owner?.str("name") ?: item.str("author") ?: "Bilibili UP")
                        val mid = (owner?.long("mid") ?: item.long("mid"))?.takeIf { it > 0L }
                        val dur = item.int("duration") ?: parseDurationStr(item.str("duration")) ?: 180
                        val albumName = cleanHtmlText(item.str("tname") ?: "Bilibili Music Hot")
                        webSongs.add(
                            Song(
                                id = "bili_$bvid",
                                title = title,
                                artist = author,
                                album = albumName,
                                durationSec = dur.coerceAtLeast(1),
                                source = SourceType.BILIBILI,
                                quality = AudioQuality.HQ,
                                coverIndex = coverIndexFor(bvid),
                                remoteId = bvid,
                                coverUrl = cover,
                                artistId = mid?.let { "bili_up_$it" },
                                albumId = bvid
                            )
                        )
                    }
                }
                if (songs.isEmpty()) {
                    return webSongs
                }
                if (webCoversByBvid.isNotEmpty()) {
                    return songs.map { s ->
                        if (s.coverUrl.isNullOrBlank()) {
                            val fallbackCover = s.remoteId?.let { webCoversByBvid[it] }
                            if (!fallbackCover.isNullOrBlank()) s.copy(coverUrl = fallbackCover) else s
                        } else {
                            s
                        }
                    }
                }
            }
        }
        return songs
    }

    suspend fun fetchCopyrightMusicRank(listType: Int = 1, limit: Int = 30): List<Song> {
        lastError = null
        ensureSpiCookies()
        val periodsRoot = getJson(
            "$API_HOST/x/copyright-music-publicity/toplist/all_period?list_type=$listType"
        ) ?: return emptyList()
        val periodArr = periodsRoot.obj("data")?.arr("list") ?: return emptyList()
        if (periodArr.size == 0) return emptyList()
        var latestId: Long? = null
        for (i in 0 until periodArr.size) {
            val id = periodArr.obj(i)?.long("ID") ?: periodArr.obj(i)?.long("id") ?: continue
            if (latestId == null || id > latestId) {
                latestId = id
            }
        }
        if (latestId == null) return emptyList()

        val listRoot = getJson(
            "$API_HOST/x/copyright-music-publicity/toplist/music_list?list_id=$latestId"
        ) ?: return emptyList()
        val itemsArr = listRoot.obj("data")?.arr("list") ?: return emptyList()
        val songs = ArrayList<Song>(minOf(itemsArr.size, limit))
        for (i in 0 until itemsArr.size) {
            if (songs.size >= limit) break
            val item = itemsArr.obj(i) ?: continue
            val bvid = item.str("creation_bvid")?.takeIf { it.startsWith("BV") }
                ?: item.str("bvid")?.takeIf { it.startsWith("BV") }
                ?: item.long("creation_aid")?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                ?: continue
            val title = cleanHtmlText(
                item.str("music_title") ?: item.str("creation_title") ?: item.str("title") ?: ""
            )
            if (title.isBlank()) continue
            val artist = cleanHtmlText(
                item.str("creation_nickname")
                    ?: item.str("singer")
                    ?: item.str("author")
                    ?: "Bilibili Music"
            )
            val cover = normalizeValidBiliCover(
                item.str("creation_cover")
                    ?: item.str("mv_cover")
                    ?: item.str("cover")
                    ?: item.str("pic")
                    ?: item.str("music_cover")
            )
            val dur = item.int("creation_duration") ?: item.int("duration") ?: 180
            val mid = (item.long("creation_up") ?: item.long("mid"))?.takeIf { it > 0L }
            songs.add(
                Song(
                    id = "bili_$bvid",
                    title = title,
                    artist = artist,
                    album = cleanHtmlText(item.str("album") ?: "Bilibili Music Chart"),
                    durationSec = dur.coerceAtLeast(1),
                    source = SourceType.BILIBILI,
                    quality = AudioQuality.HQ,
                    coverIndex = coverIndexFor(bvid),
                    remoteId = bvid,
                    coverUrl = cover,
                    artistId = mid?.let { "bili_up_$it" },
                    albumId = bvid
                )
            )
        }
        return songs
    }

    suspend fun searchVideos(keyword: String, page: Int = 1, tids: Int = 0): List<Song> {
        if (keyword.isBlank()) return emptyList()
        lastError = null
        ensureSpiCookies()
        val root = getWbiJson(
            "$API_HOST/x/web-interface/wbi/search/type",
            mapOf(
                "search_type" to "video",
                "keyword" to keyword,
                "order" to "totalrank",
                "page" to page.toString(),
                "tids" to tids.toString()
            )
        ) ?: return emptyList()
        val arr = root.obj("data")?.arr("result") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val item = arr.obj(idx) ?: return@mapNotNull null
            val bvid = item.str("bvid")?.takeIf { it.isNotBlank() }
                ?: item.long("aid")?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val title = cleanHtmlText(item.str("title").orEmpty())
            if (title.isBlank()) return@mapNotNull null
            val author = cleanHtmlText(item.str("author") ?: "Bilibili UP")
            val dur = item.int("duration") ?: parseDurationStr(item.str("duration")) ?: 180
            val cover = normalizeBiliCover(item.str("pic"))
            val mid = item.long("mid")?.takeIf { it > 0L }
            val tname = cleanHtmlText(item.str("typename") ?: "Bilibili Video")
            Song(
                id = "bili_$bvid",
                title = title,
                artist = author,
                album = tname,
                durationSec = dur.coerceAtLeast(1),
                source = SourceType.BILIBILI,
                quality = AudioQuality.HQ,
                coverIndex = coverIndexFor(bvid),
                remoteId = bvid,
                coverUrl = cover,
                artistId = mid?.let { "bili_up_$it" },
                albumId = bvid
            )
        }
    }

    suspend fun searchUploaders(keyword: String, page: Int = 1): List<SearchArtist> {
        if (keyword.isBlank()) return emptyList()
        lastError = null
        ensureSpiCookies()
        val root = getWbiJson(
            "$API_HOST/x/web-interface/wbi/search/type",
            mapOf(
                "search_type" to "bili_user",
                "keyword" to keyword,
                "page" to page.toString()
            )
        ) ?: return emptyList()
        val arr = root.obj("data")?.arr("result") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val item = arr.obj(idx) ?: return@mapNotNull null
            val mid = item.long("mid") ?: return@mapNotNull null
            if (mid <= 0L) return@mapNotNull null
            val uname = cleanHtmlText(item.str("uname").orEmpty())
            if (uname.isBlank()) return@mapNotNull null
            SearchArtist(
                id = "bili_up_$mid",
                name = uname,
                avatarUrl = normalizeBiliCover(item.str("upic")),
                albumCount = 0,
                musicCount = item.int("videos") ?: 0,
                source = SourceType.BILIBILI
            )
        }
    }

    suspend fun fetchUploaderDetail(midOrId: String, fallbackName: String): ArtistDetailResult {
        lastError = null
        ensureSpiCookies()
        val mid = midOrId.removePrefix("bili_up_").removePrefix("bili_")
        var avatarUrl: String? = null
        var uploaderName = fallbackName
        var songs: List<Song> = emptyList()

        if (mid.toLongOrNull() != null) {
            val accRoot = getWbiJson(
                "$API_HOST/x/space/wbi/acc/info",
                mapOf("mid" to mid)
            )
            val accData = accRoot?.obj("data")
            avatarUrl = normalizeBiliCover(accData?.str("face"))
            accData?.str("name")?.takeIf { it.isNotBlank() }?.let { uploaderName = cleanHtmlText(it) }

            val arcRoot = getWbiJson(
                "$API_HOST/x/space/wbi/arc/search",
                mapOf(
                    "mid" to mid,
                    "pn" to "1",
                    "ps" to "30",
                    "order" to "pubdate"
                )
            )
            val vlist = arcRoot?.obj("data")?.obj("list")?.arr("vlist")
            if (vlist != null && vlist.size > 0) {
                songs = (0 until vlist.size).mapNotNull { idx ->
                    val item = vlist.obj(idx) ?: return@mapNotNull null
                    val bvid = item.str("bvid")?.takeIf { it.isNotBlank() }
                        ?: item.long("aid")?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val title = cleanHtmlText(item.str("title").orEmpty())
                    if (title.isBlank()) return@mapNotNull null
                    val dur = item.int("length") ?: parseDurationStr(item.str("length")) ?: 180
                    val author = cleanHtmlText(item.str("author") ?: uploaderName.ifBlank { "Bilibili UP" })
                    Song(
                        id = "bili_$bvid",
                        title = title,
                        artist = author,
                        album = cleanHtmlText(item.str("typeid")?.let { uploaderName } ?: "Bilibili Space"),
                        durationSec = dur.coerceAtLeast(1),
                        source = SourceType.BILIBILI,
                        quality = AudioQuality.HQ,
                        coverIndex = coverIndexFor(bvid),
                        remoteId = bvid,
                        coverUrl = normalizeBiliCover(item.str("pic")),
                        artistId = "bili_up_$mid",
                        albumId = bvid
                    )
                }
            }
        }

        if (avatarUrl.isNullOrBlank() && fallbackName.isNotBlank()) {
            avatarUrl = searchUploaders(fallbackName, 1).firstOrNull()?.avatarUrl
        }
        if (songs.isEmpty() && fallbackName.isNotBlank()) {
            songs = searchVideos(fallbackName)
        }
        return ArtistDetailResult(songs = songs, avatarUrl = avatarUrl)
    }

    suspend fun fetchUploaderAvatar(midOrId: String, fallbackName: String): String? {
        lastError = null
        ensureSpiCookies()
        val mid = midOrId.removePrefix("bili_up_").removePrefix("bili_")
        if (mid.toLongOrNull() != null) {
            val accRoot = getWbiJson(
                "$API_HOST/x/space/wbi/acc/info",
                mapOf("mid" to mid)
            )
            val face = normalizeBiliCover(accRoot?.obj("data")?.str("face"))
            if (!face.isNullOrBlank()) return face
        }
        if (fallbackName.isNotBlank()) {
            return searchUploaders(fallbackName, 1).firstOrNull()?.avatarUrl
        }
        return null
    }

    suspend fun fetchVideoDetail(bvidOrId: String, fallbackTitle: String): AlbumDetailResult {
        lastError = null
        ensureSpiCookies()
        val cleanBvid = bvidOrId.removePrefix("bili_")
        if (!cleanBvid.startsWith("BV", ignoreCase = true)) {
            val fallbackSongs = if (fallbackTitle.isNotBlank()) searchVideos(fallbackTitle) else emptyList()
            return AlbumDetailResult(songs = fallbackSongs, coverUrl = fallbackSongs.firstOrNull()?.coverUrl)
        }
        val root = getWbiJson(
            "$API_HOST/x/web-interface/wbi/view",
            mapOf("bvid" to cleanBvid)
        )
        val data = root?.obj("data") ?: return AlbumDetailResult()
        val title = cleanHtmlText(data.str("title") ?: fallbackTitle)
        val cover = normalizeBiliCover(data.str("pic"))
        val owner = data.obj("owner")
        val author = cleanHtmlText(owner?.str("name") ?: "Bilibili UP")
        val mid = owner?.long("mid")?.takeIf { it > 0L }
        val duration = data.int("duration") ?: 180
        val pages = data.arr("pages")
        val songs = if (pages != null && pages.size > 1) {
            (0 until pages.size).mapNotNull { idx ->
                val p = pages.obj(idx) ?: return@mapNotNull null
                val partTitle = cleanHtmlText(p.str("part") ?: "Part ${idx + 1}")
                val partDur = p.int("duration") ?: duration
                Song(
                    id = "bili_${cleanBvid}_p${idx + 1}",
                    title = partTitle,
                    artist = author,
                    album = title,
                    durationSec = partDur.coerceAtLeast(1),
                    source = SourceType.BILIBILI,
                    quality = AudioQuality.HQ,
                    coverIndex = coverIndexFor(cleanBvid),
                    remoteId = cleanBvid,
                    coverUrl = cover,
                    artistId = mid?.let { "bili_up_$it" },
                    albumId = cleanBvid
                )
            }
        } else {
            listOf(
                Song(
                    id = "bili_$cleanBvid",
                    title = title,
                    artist = author,
                    album = title,
                    durationSec = duration.coerceAtLeast(1),
                    source = SourceType.BILIBILI,
                    quality = AudioQuality.HQ,
                    coverIndex = coverIndexFor(cleanBvid),
                    remoteId = cleanBvid,
                    coverUrl = cover,
                    artistId = mid?.let { "bili_up_$it" },
                    albumId = cleanBvid
                )
            )
        }
        return AlbumDetailResult(songs = songs, coverUrl = cover)
    }

    suspend fun fetchUserFavFolders(mid: Long): List<SourcePlaylistItem> = coroutineScope {
        if (mid <= 0L) return@coroutineScope emptyList()
        lastError = null
        ensureSpiCookies()
        val root = getJson("$API_HOST/x/v3/fav/folder/created/list-all?up_mid=$mid") ?: return@coroutineScope emptyList()
        val arr = root.obj("data")?.arr("list") ?: return@coroutineScope emptyList()
        val baseFolders = (0 until arr.size).mapNotNull { idx ->
            val item = arr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id") ?: return@mapNotNull null
            val title = cleanHtmlText(item.str("title") ?: return@mapNotNull null)
            val count = item.int("media_count") ?: 0
            val intro = cleanHtmlText(item.str("intro").orEmpty())
            SourcePlaylistItem(
                id = "bili_fav_$id",
                title = title,
                songCount = count,
                coverIndex = idx % 8,
                detail = intro.ifBlank { "Bilibili Favorites" },
                coverUrl = normalizeValidBiliCover(item.str("cover"))
            )
        }
        val missingInitial = baseFolders.indices.filter { baseFolders[it].coverUrl.isNullOrBlank() }
        if (missingInitial.isEmpty()) return@coroutineScope baseFolders

        val bulkCovers = HashMap<String, String>()
        val bulkIntros = HashMap<String, String>()
        for (pn in 1..5) {
            val pageRoot = getJson("$API_HOST/x/v3/fav/folder/created/list?up_mid=$mid&pn=$pn&ps=20")
                ?: break
            val pageData = pageRoot.obj("data") ?: break
            val pageList = pageData.arr("list") ?: break
            if (pageList.size == 0) break
            for (i in 0 until pageList.size) {
                val item = pageList.obj(i) ?: continue
                val id = item.long("id") ?: continue
                val favId = "bili_fav_$id"
                normalizeValidBiliCover(item.str("cover"))?.let { bulkCovers[favId] = it }
                cleanHtmlText(item.str("intro").orEmpty()).takeIf { it.isNotBlank() }?.let {
                    bulkIntros[favId] = it
                }
            }
            if (pageData.bool("has_more") != true) break
        }

        val afterBulk = baseFolders.map { folder ->
            val updatedCover = folder.coverUrl ?: bulkCovers[folder.id]
            val updatedDetail = if (folder.detail == "Bilibili Favorites") {
                bulkIntros[folder.id] ?: folder.detail
            } else {
                folder.detail
            }
            folder.copy(coverUrl = updatedCover, detail = updatedDetail)
        }

        val missingIndices = afterBulk.indices.filter { idx ->
            afterBulk[idx].coverUrl.isNullOrBlank() && afterBulk[idx].songCount > 0
        }
        if (missingIndices.isEmpty()) return@coroutineScope afterBulk

        val enrichedCovers = HashMap<Int, String>()
        missingIndices.chunked(3).forEach { batch ->
            val fetched = batch.map { idx ->
                async {
                    val mediaId = afterBulk[idx].id.removePrefix("bili_fav_")
                    val firstRoot = getJson(
                        "$API_HOST/x/v3/fav/resource/list?media_id=$mediaId&pn=1&ps=10&platform=web"
                    )
                    val resData = firstRoot?.obj("data")
                    val infoCover = normalizeValidBiliCover(resData?.obj("info")?.str("cover"))
                    val medias = resData?.arr("medias")
                    val activeMediaCover = if (medias != null) {
                        (0 until medias.size).firstNotNullOfOrNull { mIdx ->
                            val media = medias.obj(mIdx) ?: return@firstNotNullOfOrNull null
                            val mediaTitle = cleanHtmlText(media.str("title").orEmpty())
                            val attr = media.int("attr") ?: 0
                            if (mediaTitle == "已失效视频" || attr == 9) {
                                null
                            } else {
                                normalizeValidBiliCover(media.str("cover"))
                            }
                        }
                    } else {
                        null
                    }
                    val anyMediaCover = if (medias != null) {
                        (0 until medias.size).firstNotNullOfOrNull { mIdx ->
                            normalizeValidBiliCover(medias.obj(mIdx)?.str("cover"))
                        }
                    } else {
                        null
                    }
                    var resolved = infoCover ?: activeMediaCover ?: anyMediaCover
                    if (resolved == null) {
                        val infoRoot = getJson("$API_HOST/x/v3/fav/folder/info?media_id=$mediaId")
                        resolved = normalizeValidBiliCover(infoRoot?.obj("data")?.str("cover"))
                    }
                    idx to resolved
                }
            }.awaitAll()
            fetched.forEach { (idx, url) ->
                if (!url.isNullOrBlank()) enrichedCovers[idx] = url
            }
        }

        afterBulk.mapIndexed { idx, item ->
            val resolvedCover = enrichedCovers[idx]
            if (!resolvedCover.isNullOrBlank()) item.copy(coverUrl = resolvedCover) else item
        }
    }

    suspend fun likeVideo(bvid: String, like: Boolean): Boolean {
        lastError = null
        val cleanBvid = bvid.removePrefix("bili_")
        if (cleanBvid.isBlank()) return false
        val csrf = NetEaseApiClient.parseCookieMap(cookie)["bili_jct"].orEmpty()
        val resp = executeRequest {
            httpClient.postForm(
                url = "$API_HOST/x/web-interface/archive/like",
                form = mapOf(
                    "bvid" to cleanBvid,
                    "like" to if (like) "1" else "2",
                    "csrf" to csrf
                ),
                headers = webHeaders()
            )
        } ?: return false
        if (resp.code !in 200..299 || resp.body.isBlank()) return false
        return MiniJson.parseOrNull(resp.body)?.int("code") == 0
    }

    suspend fun fetchFavFolderTracks(mediaIdOrPrefixed: String, limit: Int = 40): List<Song> =
        fetchFavFolderTracksPage(mediaIdOrPrefixed = mediaIdOrPrefixed, offset = 0, limit = limit).songs

    suspend fun fetchFavFolderTracksPage(
        mediaIdOrPrefixed: String,
        offset: Int = 0,
        limit: Int = 40
    ): PlaylistTrackPage {
        lastError = null
        ensureSpiCookies()
        val mediaId = mediaIdOrPrefixed.removePrefix("bili_fav_")
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceAtLeast(1)
        if (mediaId.isBlank()) return PlaylistTrackPage(nextOffset = safeOffset)

        val songs = ArrayList<Song>(safeLimit)
        var pn = (safeOffset / 20) + 1
        var skipInFirstPage = safeOffset % 20
        var consumedRawCount = 0
        var totalCount: Int? = null
        var hasMore = false

        while (songs.size < safeLimit) {
            val root = getJson(
                "$API_HOST/x/v3/fav/resource/list?media_id=$mediaId&pn=$pn&ps=20&platform=web"
            ) ?: break
            val data = root.obj("data") ?: break
            if (totalCount == null) {
                totalCount = data.obj("info")?.int("media_count")
            }
            val medias = data.arr("medias") ?: break
            if (medias.size == 0) {
                hasMore = false
                break
            }
            val pageHasMore = data.bool("has_more") == true
            val startIdx = skipInFirstPage.coerceIn(0, medias.size)
            skipInFirstPage = 0

            var reachedEndOfPage = true
            for (i in startIdx until medias.size) {
                consumedRawCount++
                val item = medias.obj(i)
                if (item != null) {
                    val bvid = item.str("bvid")?.takeIf { it.isNotBlank() }
                        ?: item.str("bv_id")?.takeIf { it.isNotBlank() }
                        ?: item.long("id")?.let { BiliVideoIdCodec.aidToBvid(it) }?.takeIf { it.isNotBlank() }
                    val title = cleanHtmlText(item.str("title").orEmpty())
                    val attr = item.int("attr") ?: 0
                    if (bvid != null && title.isNotBlank() && title != "已失效视频" && attr != 9) {
                        val upper = item.obj("upper")
                        val author = cleanHtmlText(upper?.str("name") ?: "Bilibili UP")
                        val mid = upper?.long("mid")?.takeIf { it > 0L }
                        val dur = item.int("duration") ?: 180
                        songs.add(
                            Song(
                                id = "bili_$bvid",
                                title = title,
                                artist = author,
                                album = "Bilibili Favorites",
                                durationSec = dur.coerceAtLeast(1),
                                source = SourceType.BILIBILI,
                                quality = AudioQuality.HQ,
                                coverIndex = coverIndexFor(bvid),
                                remoteId = bvid,
                                coverUrl = normalizeValidBiliCover(item.str("cover")),
                                artistId = mid?.let { "bili_up_$it" },
                                albumId = bvid
                            )
                        )
                    }
                }
                if (songs.size >= safeLimit) {
                    val remainingInPage = i < medias.size - 1
                    hasMore = remainingInPage || pageHasMore
                    reachedEndOfPage = false
                    break
                }
            }
            if (!reachedEndOfPage) break
            hasMore = pageHasMore
            if (!pageHasMore) break
            pn++
        }

        val nextOffset = safeOffset + consumedRawCount
        return PlaylistTrackPage(
            songs = songs,
            totalCount = totalCount,
            hasMore = hasMore && consumedRawCount > 0,
            nextOffset = nextOffset
        )
    }

    suspend fun fetchVideoCid(bvid: String): Long? {
        val cleanBvid = bvid.removePrefix("bili_")
        val viewRoot = getWbiJson(
            "$API_HOST/x/web-interface/wbi/view",
            mapOf("bvid" to cleanBvid)
        )
        val viewData = viewRoot?.obj("data")
        val directCid = viewData?.long("cid")?.takeIf { it > 0L }
            ?: viewData?.arr("pages")?.obj(0)?.long("cid")?.takeIf { it > 0L }
        if (directCid != null) return directCid

        val pageRoot = getJson("$API_HOST/x/player/pagelist?bvid=$cleanBvid")
        return pageRoot?.arr("data")?.obj(0)?.long("cid")?.takeIf { it > 0L }
    }

    suspend fun resolveAudioStream(
        bvid: String,
        quality: QualityPreference,
        excludedLevels: Set<String> = emptySet()
    ): StreamSource? {
        lastError = null
        ensureSpiCookies()
        val cleanBvid = bvid.removePrefix("bili_")
        val cid = fetchVideoCid(cleanBvid) ?: return null

        val playRoot = getWbiJson(
            "$API_HOST/x/player/wbi/playurl",
            mapOf(
                "bvid" to cleanBvid,
                "cid" to cid.toString(),
                "fnval" to "4048",
                "fnver" to "0",
                "fourk" to "0",
                "otype" to "json",
                "platform" to "pc"
            )
        )

        val candidates = ArrayList<BiliAudioCandidate>()
        val dash = playRoot?.obj("data")?.obj("dash")
        if (dash != null) {
            dash.obj("flac")?.obj("audio")?.let { flacAudio ->
                extractUrlsFromDashObj(flacAudio).let { urls ->
                    if (urls.isNotEmpty()) {
                        candidates.add(
                            BiliAudioCandidate(
                                level = "hires",
                                quality = AudioQuality.HI_RES,
                                bitrate = flacAudio.int("bandwidth") ?: 1_411_000,
                                format = "FLAC",
                                urls = urls
                            )
                        )
                    }
                }
            }
            dash.obj("dolby")?.arr("audio")?.let { dolbyArr ->
                for (i in 0 until dolbyArr.size) {
                    val item = dolbyArr.obj(i) ?: continue
                    val urls = extractUrlsFromDashObj(item)
                    if (urls.isNotEmpty()) {
                        candidates.add(
                            BiliAudioCandidate(
                                level = "dolby",
                                quality = AudioQuality.HI_RES,
                                bitrate = item.int("bandwidth") ?: 640_000,
                                format = "EAC3",
                                urls = urls
                            )
                        )
                    }
                }
            }
            dash.arr("audio")?.let { audioArr ->
                val dashItems = (0 until audioArr.size).mapNotNull { audioArr.obj(it) }
                    .sortedByDescending { it.int("bandwidth") ?: it.int("id") ?: 0 }
                for (item in dashItems) {
                    val urls = extractUrlsFromDashObj(item)
                    if (urls.isEmpty()) continue
                    val bw = item.int("bandwidth") ?: 128_000
                    val dashId = item.int("id") ?: 0
                    val tierLevel = when {
                        bw >= 180_000 || dashId >= 30280 -> "high"
                        bw >= 120_000 || dashId >= 30232 -> "medium"
                        else -> "low"
                    }
                    val tierQuality = when {
                        bw >= 900_000 -> AudioQuality.HI_RES
                        bw >= 256_000 || dashId >= 30280 -> AudioQuality.SQ
                        else -> AudioQuality.HQ
                    }
                    candidates.add(
                        BiliAudioCandidate(
                            level = tierLevel,
                            quality = tierQuality,
                            bitrate = bw,
                            format = "M4A",
                            urls = urls
                        )
                    )
                }
            }
        }

        val ordered = when (quality) {
            QualityPreference.HI_RES, QualityPreference.AUTO -> candidates.sortedBy { candidateRankHiRes(it.level) }
            QualityPreference.FLAC -> candidates.sortedBy { candidateRankFlac(it.level) }
        }.filterNot { it.level in excludedLevels }

        val headers = buildStreamHeaders()
        for (candidate in ordered) {
            val prioritized = prioritizeBiliStreamUrls(candidate.urls)
            val chosen = prioritized.firstOrNull { it.isNotBlank() } ?: continue
            AppLogger.i(
                "Bili",
                "Resolved DASH stream bvid=$cleanBvid level=${candidate.level} format=${candidate.format} br=${candidate.bitrate}"
            )
            return StreamSource(
                url = chosen,
                bitrate = candidate.bitrate,
                quality = candidate.quality,
                format = candidate.format,
                level = candidate.level,
                headers = headers
            )
        }

        if ("mp4" !in excludedLevels) {
            val html5Root = getJson(
                buildUrl(
                    "$API_HOST/x/player/playurl",
                    mapOf(
                        "bvid" to cleanBvid,
                        "cid" to cid.toString(),
                        "qn" to "64",
                        "fnval" to "0",
                        "fnver" to "0",
                        "fourk" to "0",
                        "otype" to "json",
                        "platform" to "html5",
                        "high_quality" to "1"
                    )
                )
            )
            val durl = html5Root?.obj("data")?.arr("durl")
            val mp4Urls = if (durl != null) {
                (0 until durl.size).mapNotNull { durl.obj(it)?.str("url")?.takeIf { u -> u.isNotBlank() } }
            } else {
                emptyList()
            }
            val chosenMp4 = prioritizeBiliStreamUrls(mp4Urls).firstOrNull()
            if (!chosenMp4.isNullOrBlank()) {
                AppLogger.i("Bili", "Resolved HTML5 MP4 fallback bvid=$cleanBvid")
                return StreamSource(
                    url = chosenMp4,
                    bitrate = 128_000,
                    quality = AudioQuality.HQ,
                    format = "MP4",
                    level = "mp4",
                    headers = headers
                )
            }
        }

        AppLogger.w("Bili", "No playable Bilibili stream resolved for bvid=$cleanBvid (excluded=$excludedLevels)")
        return null
    }

    suspend fun fetchLyrics(bvid: String): ParsedLyrics? {
        lastError = null
        ensureSpiCookies()
        val cleanBvid = bvid.removePrefix("bili_")
        val cid = fetchVideoCid(cleanBvid) ?: return null
        val root = getWbiJson(
            "$API_HOST/x/player/wbi/v2",
            mapOf("bvid" to cleanBvid, "cid" to cid.toString())
        ) ?: return null

        val subtitles = root.obj("data")?.obj("subtitle")?.arr("subtitles") ?: return null
        if (subtitles.size == 0) return null

        var bestUrl: String? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until subtitles.size) {
            val sub = subtitles.obj(i) ?: continue
            val url = normalizeBiliCover(sub.str("subtitle_url")) ?: continue
            val lan = sub.str("lan").orEmpty().lowercase(Locale.US)
            val isChinese = lan.contains("zh")
            val isAi = lan.startsWith("ai-") || (sub.int("type") ?: 0) == 1
            val score = when {
                isChinese && !isAi -> 4
                isChinese && isAi -> 3
                !isAi -> 2
                else -> 1
            }
            if (score > bestScore) {
                bestScore = score
                bestUrl = url
            }
        }

        val subtitleUrl = bestUrl ?: return null
        val resp = executeRequest {
            httpClient.get(url = subtitleUrl, headers = mapOf("Referer" to REFERER_BILIBILI, "User-Agent" to BILI_WEB_UA))
        } ?: return null
        if (resp.code !in 200..299 || resp.body.isBlank()) return null

        val subJson = MiniJson.parseOrNull(resp.body) ?: return null
        val listArr = subJson.arr("body") ?: return null
        val lines = ArrayList<LyricLine>(listArr.size)
        for (i in 0 until listArr.size) {
            val item = listArr.obj(i) ?: continue
            val fromSec = (item.double("from") ?: 0.0).toFloat()
            val toSec = (item.double("to") ?: (fromSec + 2.0)).toFloat()
            val cleaned = stripEdgeMusicNotes(item.str("content").orEmpty())
            if (cleaned.isBlank()) continue
            lines.add(
                LyricLine(
                    index = lines.size,
                    original = cleaned,
                    translation = "",
                    startSec = fromSec,
                    durationSec = (toSec - fromSec).coerceAtLeast(0.5f)
                )
            )
        }
        return if (lines.isNotEmpty()) ParsedLyrics(lines = lines, isWordByWord = false) else null
    }

    fun buildStreamHeaders(): Map<String, String> = LinkedHashMap<String, String>().apply {
        put("Referer", REFERER_BILIBILI)
        put("User-Agent", BILI_WEB_UA)
        val effCookie = effectiveCookieHeader()
        if (effCookie.isNotBlank()) {
            put("Cookie", effCookie)
        }
    }

    fun signWbiParams(
        params: Map<String, String>,
        mixinKey: String,
        wts: Long = System.currentTimeMillis() / 1000L
    ): String = Companion.signWbiParams(params, mixinKey, wts)

    private suspend fun getMixinKey(): String? {
        val now = System.currentTimeMillis()
        if (cachedMixinKey.isNotBlank() && (now - mixinFetchedAtMs) < MIXIN_CACHE_TTL_MS) {
            return cachedMixinKey
        }
        val navRoot = getJson("$API_HOST/x/web-interface/nav")
        val wbiImg = navRoot?.obj("data")?.obj("wbi_img")
        var imgUrl = wbiImg?.str("img_url").orEmpty()
        var subUrl = wbiImg?.str("sub_url").orEmpty()

        if (imgUrl.isBlank() || subUrl.isBlank()) {
            val ts = System.currentTimeMillis() / 1000L
            val hexsign = hmacSha256Hex("XgwSnGZ1p", "ts$ts")
            val ticketUrl = buildUrl(
                "$API_HOST/bapis/bilibili.api.ticket.v1.Ticket/GenWebTicket",
                mapOf(
                    "key_id" to "ec02",
                    "hexsign" to hexsign,
                    "context[ts]" to ts.toString(),
                    "csrf" to (NetEaseApiClient.parseCookieMap(cookie)["bili_jct"] ?: "")
                )
            )
            val ticketResp = executeRequest {
                httpClient.postForm(
                    url = ticketUrl,
                    form = emptyMap(),
                    headers = webHeaders()
                )
            }
            if (ticketResp != null && ticketResp.code in 200..299 && ticketResp.body.isNotBlank()) {
                val nav = MiniJson.parseOrNull(ticketResp.body)?.obj("data")?.obj("nav")
                imgUrl = nav?.str("img").orEmpty()
                subUrl = nav?.str("sub").orEmpty()
            }
        }

        val imgStem = imgUrl.substringAfterLast('/').substringBefore('.')
        val subStem = subUrl.substringAfterLast('/').substringBefore('.')
        val rawKey = imgStem + subStem
        if (rawKey.length < 64) {
            AppLogger.w("Bili", "Unable to build WBI mixin key (len=${rawKey.length})")
            return null
        }
        val mixin = MIXIN_INDEX.map { rawKey[it] }.joinToString("").take(32)
        cachedMixinKey = mixin
        mixinFetchedAtMs = now
        return mixin
    }

    private suspend fun getWbiJson(baseEndpoint: String, params: Map<String, String>): JsonValue? {
        val mixin = getMixinKey()
        val url = if (!mixin.isNullOrBlank()) {
            val signedQuery = signWbiParams(params, mixin)
            "$baseEndpoint?$signedQuery"
        } else {
            buildUrl(baseEndpoint, params)
        }
        return getJson(url)
    }

    private suspend fun getJson(url: String): JsonValue? {
        val resp = executeRequest {
            httpClient.get(url = url, headers = webHeaders())
        } ?: return null
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            lastError = "HTTP ${resp.code} from Bilibili"
            AppLogger.w("Bili", "$url failed: $lastError")
            return null
        }
        return MiniJson.parseOrNull(resp.body)
    }

    private suspend inline fun executeRequest(block: () -> HttpResponse): HttpResponse? {
        return try {
            block()
        } catch (t: Throwable) {
            lastError = t.message?.takeIf { it.isNotBlank() } ?: "Unable to reach Bilibili"
            AppLogger.e("Bili", "Network request failed: $lastError", t)
            null
        }
    }

    private fun webHeaders(): Map<String, String> = LinkedHashMap<String, String>().apply {
        put("Referer", REFERER_BILIBILI)
        put("Origin", ORIGIN_BILIBILI)
        put("User-Agent", BILI_WEB_UA)
        val effCookie = effectiveCookieHeader()
        if (effCookie.isNotBlank()) {
            put("Cookie", effCookie)
        }
    }

    private fun effectiveCookieHeader(): String {
        val map = LinkedHashMap<String, String>()
        if (spiCookies.isNotBlank()) NetEaseApiClient.applyCookieStream(map, spiCookies)
        if (cookie.isNotBlank()) NetEaseApiClient.applyCookieStream(map, cookie)
        return map.entries.joinToString("; ") { (k, v) -> "$k=$v" }
    }

    private fun extractUrlsFromDashObj(obj: JsonObj): List<String> {
        val urls = ArrayList<String>()
        (obj.str("baseUrl") ?: obj.str("base_url"))?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
        val backup: JsonArr? = obj.arr("backupUrl") ?: obj.arr("backup_url")
        if (backup != null) {
            for (i in 0 until backup.size) {
                backup.str(i)?.takeIf { it.isNotBlank() }?.let { urls.add(it) }
            }
        }
        return urls
    }

    private fun candidateRankHiRes(level: String): Int = when (level) {
        "hires" -> 0
        "dolby" -> 1
        "high" -> 2
        "medium" -> 3
        "low" -> 4
        else -> 5
    }

    private fun candidateRankFlac(level: String): Int = when (level) {
        "hires" -> 0
        "high" -> 1
        "dolby" -> 2
        "medium" -> 3
        "low" -> 4
        else -> 5
    }

    private fun buildUrl(base: String, params: Map<String, String>): String {
        if (params.isEmpty()) return base
        val q = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$base?$q"
    }

    private fun coverIndexFor(bvid: String): Int {
        val hash = bvid.hashCode()
        val positive = if (hash == Int.MIN_VALUE) 0 else kotlin.math.abs(hash)
        return positive % 8
    }

    private data class BiliAudioCandidate(
        val level: String,
        val quality: AudioQuality,
        val bitrate: Int,
        val format: String,
        val urls: List<String>
    )

    companion object {
        const val API_HOST = "https://api.bilibili.com"
        const val APP_HOST = "https://app.bilibili.com"
        const val PASSPORT_HOST = "https://passport.bilibili.com"
        const val REFERER_BILIBILI = "https://www.bilibili.com"
        const val ORIGIN_BILIBILI = "https://www.bilibili.com"
        const val REFERER_LOGIN = "https://passport.bilibili.com/login"
        const val BILI_WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val SPI_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0.3 Mobile/15E148 Safari/604.1 Edg/114.0.0.0"

        private const val SPI_CACHE_TTL_MS = 3_600_000L
        private const val MIXIN_CACHE_TTL_MS = 600_000L

        private val MIXIN_INDEX = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 62, 6, 63, 57, 20, 34, 52, 59, 11, 36, 44
        )

        private val WBI_FILTER_REGEX = Regex("""[!'()*]""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val EDGE_MUSIC_NOTES_REGEX = Regex("""^[\s♩♪♫♬🎵🎶]+|[\s♩♪♫♬🎵🎶]+$""")

        fun signWbiParams(
            params: Map<String, String>,
            mixinKey: String,
            wts: Long = System.currentTimeMillis() / 1000L
        ): String {
            val sorted = TreeMap<String, String>()
            for ((k, v) in params) {
                sorted[k] = v.replace(WBI_FILTER_REGEX, "")
            }
            sorted["wts"] = wts.toString()

            val query = sorted.entries.joinToString("&") { (k, v) ->
                "${encodeWbiComponent(k)}=${encodeWbiComponent(v)}"
            }
            val wRid = md5Hex(query + mixinKey)
            return "$query&w_rid=$wRid"
        }

        fun prioritizeBiliStreamUrls(urls: List<String>): List<String> =
            urls.filter { it.isNotBlank() }
                .distinct()
                .sortedBy { url ->
                    val lower = url.lowercase(Locale.US)
                    when {
                        "upos-" in lower && "bilivideo.com" in lower -> 0
                        "bilivideo.com" in lower -> 1
                        "mountaintoys.cn" in lower -> 2
                        else -> 3
                    }
                }

        fun extractSessData(cookie: String): String? =
            NetEaseApiClient.parseCookieMap(cookie)["SESSDATA"]?.takeIf { it.isNotBlank() }

        fun extractDedeUserId(cookie: String): Long? =
            NetEaseApiClient.parseCookieMap(cookie)["DedeUserID"]?.toLongOrNull()?.takeIf { it > 0L }

        fun isValidBiliCover(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val lower = raw.trim().lowercase(Locale.US)
            if (lower.isEmpty()) return false
            return !lower.contains("be27fd62c99036dce67efface486fb0a88ffed06") &&
                !lower.contains("video-placeholder")
        }

        fun normalizeValidBiliCover(raw: String?): String? =
            raw?.takeIf { isValidBiliCover(it) }?.let { normalizeBiliCover(it) }

        fun normalizeBiliCover(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            val withScheme = when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
                else -> trimmed
            }
            return NetEaseApiClient.normalizeCoverUrl(withScheme)
        }

        fun cleanHtmlText(raw: String): String {
            if (raw.isBlank()) return ""
            return HTML_TAG_REGEX.replace(raw, "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .trim()
        }

        fun stripEdgeMusicNotes(raw: String): String =
            EDGE_MUSIC_NOTES_REGEX.replace(raw, "").trim()

        fun parseDurationStr(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.trim().split(':')
            return when (parts.size) {
                1 -> parts[0].toIntOrNull()
                2 -> {
                    val m = parts[0].toIntOrNull() ?: return null
                    val s = parts[1].toIntOrNull() ?: return null
                    m * 60 + s
                }
                3 -> {
                    val h = parts[0].toIntOrNull() ?: return null
                    val m = parts[1].toIntOrNull() ?: return null
                    val s = parts[2].toIntOrNull() ?: return null
                    h * 3600 + m * 60 + s
                }
                else -> null
            }
        }

        private fun encodeWbiComponent(s: String): String =
            URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        private fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { b -> String.format(Locale.US, "%02x", b.toInt() and 0xFF) }
        }

        private fun hmacSha256Hex(key: String, data: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val digest = mac.doFinal(data.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { b -> String.format(Locale.US, "%02x", b.toInt() and 0xFF) }
        }
    }
}
