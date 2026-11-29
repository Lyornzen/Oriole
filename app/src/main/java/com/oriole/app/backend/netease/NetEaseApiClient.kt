package com.oriole.app.backend.netease

import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.LyricsParser
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.JsonObj
import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.arr
import com.oriole.app.backend.net.int
import com.oriole.app.backend.net.long
import com.oriole.app.backend.net.obj
import com.oriole.app.backend.net.str
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.NetEaseAccount
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import java.net.URLEncoder

data class NetEaseQrCreateResult(
    val key: String,
    val qrUrl: String,
    val qrImageBase64: String
)

data class NetEaseQrCheckResult(
    val status: QrLoginStatus,
    val message: String,
    val cookie: String?
)

data class NetEasePlaylistSummary(
    val id: Long,
    val title: String,
    val trackCount: Int,
    val coverUrl: String?,
    val description: String?
)

/**
 * Client for self-hosted `NeteaseCloudMusicApiEnhanced/api-enhanced` HTTP servers.
 */
class NetEaseApiClient(
    private val httpClient: HttpClient,
    baseUrl: String = DEFAULT_BASE_URL,
    cookie: String = ""
) {
    var baseUrl: String = normalizeBaseUrl(baseUrl)
        set(value) {
            field = normalizeBaseUrl(value)
        }

    var cookie: String = cookie.trim()
        set(value) {
            field = value.trim()
        }

    suspend fun fetchQrKey(): String? {
        val url = buildUrl("/login/qr/key", mapOf("timestamp" to nowMs()))
        val root = getJson(url) ?: return null
        return root.obj("data")?.str("unikey") ?: root.str("unikey")
    }

    suspend fun createQr(key: String): NetEaseQrCreateResult? {
        val url = buildUrl(
            "/login/qr/create",
            mapOf("key" to key, "qrimg" to "true", "timestamp" to nowMs())
        )
        val root = getJson(url) ?: return null
        val data = root.obj("data") ?: root.asObj() ?: return null
        val qrUrl = data.str("qrurl").orEmpty()
        val qrImg = data.str("qrimg").orEmpty()
        if (qrUrl.isBlank() && qrImg.isBlank()) return null
        return NetEaseQrCreateResult(key = key, qrUrl = qrUrl, qrImageBase64 = qrImg)
    }

    suspend fun checkQrStatus(key: String): NetEaseQrCheckResult {
        val url = buildUrl(
            "/login/qr/check",
            mapOf("key" to key, "timestamp" to nowMs())
        )
        val response = runCatching { httpClient.get(url, authHeaders()) }.getOrNull()
            ?: return NetEaseQrCheckResult(QrLoginStatus.UNKNOWN, "Network error", null)
        val root = MiniJson.parseOrNull(response.body)
        val code = root?.int("code") ?: -1
        val status = QrLoginStatus.fromCode(code)
        val msg = root?.str("message") ?: status.name
        val bodyCookie = root?.str("cookie")?.takeIf { it.isNotBlank() }
        val headerCookie = mergeCookies(response.cookies)
        val resolvedCookie = bodyCookie ?: headerCookie.takeIf { it.isNotBlank() }
        return NetEaseQrCheckResult(status = status, message = msg, cookie = resolvedCookie)
    }

    suspend fun fetchLoginStatus(): NetEaseAccount? {
        val url = buildUrl("/login/status", mapOf("timestamp" to nowMs()))
        val root = getJson(url) ?: return null
        val data = root.obj("data") ?: root.asObj() ?: return null
        val profile = data.obj("profile")
        val account = data.obj("account")
        val uid = profile?.long("userId") ?: account?.long("id") ?: return null
        if (uid <= 0L) return null
        val nickname = profile?.str("nickname")?.takeIf { it.isNotBlank() } ?: "NetEase User"
        val avatarUrl = profile?.str("avatarUrl")
        val vipType = profile?.int("vipType") ?: account?.int("vipType") ?: 0
        return NetEaseAccount(
            userId = uid,
            nickname = nickname,
            avatarUrl = avatarUrl,
            vipType = vipType
        )
    }

    suspend fun fetchRecommendSongs(): List<Song> {
        val dailyRoot = getJson(buildUrl("/recommend/songs"))
        val dailySongs = dailyRoot?.obj("data")?.arr("dailySongs")
        if (dailySongs != null && dailySongs.size > 0) {
            val mapped = (0 until dailySongs.size).mapNotNull { idx ->
                dailySongs.obj(idx)?.let { mapTrack(it, idx) }
            }
            if (mapped.isNotEmpty()) return mapped
        }

        val fallbackRoot = getJson(buildUrl("/personalized/newsong", mapOf("limit" to "15")))
        val resultArr = fallbackRoot?.arr("result") ?: return emptyList()
        return (0 until resultArr.size).mapNotNull { idx ->
            val item = resultArr.obj(idx) ?: return@mapNotNull null
            val songObj = item.obj("song") ?: item
            val fallbackPic = item.str("picUrl")
            mapTrack(songObj, idx, fallbackPicUrl = fallbackPic)
        }
    }

    suspend fun fetchRecommendPlaylists(): List<RecommendedPlaylist> {
        val resourceRoot = getJson(buildUrl("/recommend/resource"))
        val recArr = resourceRoot?.arr("recommend")
        if (recArr != null && recArr.size > 0) {
            return (0 until recArr.size).mapNotNull { idx ->
                val item = recArr.obj(idx) ?: return@mapNotNull null
                val id = item.long("id")?.toString() ?: return@mapNotNull null
                val name = item.str("name") ?: return@mapNotNull null
                val tag = item.str("copywriter")?.takeIf { it.isNotBlank() } ?: "Daily pick"
                RecommendedPlaylist(
                    id = "netease_$id",
                    tag = tag,
                    caption = name,
                    source = SourceType.NETEASE,
                    coverIndex = idx % 8,
                    coverUrl = item.str("picUrl")
                )
            }
        }

        val personalizedRoot = getJson(buildUrl("/personalized", mapOf("limit" to "10")))
        val resArr = personalizedRoot?.arr("result") ?: return emptyList()
        return (0 until resArr.size).mapNotNull { idx ->
            val item = resArr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id")?.toString() ?: return@mapNotNull null
            val name = item.str("name") ?: return@mapNotNull null
            RecommendedPlaylist(
                id = "netease_$id",
                tag = item.str("copywriter")?.takeIf { it.isNotBlank() } ?: "Based on plays",
                caption = name,
                source = SourceType.NETEASE,
                coverIndex = idx % 8,
                coverUrl = item.str("picUrl")
            )
        }
    }

    suspend fun fetchPersonalFm(): List<Song> {
        val root = getJson(buildUrl("/personal_fm", mapOf("timestamp" to nowMs()))) ?: return emptyList()
        val data = root.arr("data") ?: return emptyList()
        return (0 until data.size).mapNotNull { idx ->
            data.obj(idx)?.let { mapTrack(it, idx) }
        }
    }

    suspend fun cloudSearch(keywords: String, limit: Int = 20, type: Int = 1): List<Song> {
        if (keywords.isBlank()) return emptyList()
        val url = buildUrl(
            "/cloudsearch",
            mapOf(
                "keywords" to keywords,
                "limit" to limit.toString(),
                "type" to type.toString()
            )
        )
        val root = getJson(url) ?: return emptyList()
        val songsArr = root.obj("result")?.arr("songs") ?: return emptyList()
        return (0 until songsArr.size).mapNotNull { idx ->
            songsArr.obj(idx)?.let { mapTrack(it, idx) }
        }
    }

    suspend fun fetchUserPlaylists(uid: Long): List<NetEasePlaylistSummary> {
        val url = buildUrl("/user/playlist", mapOf("uid" to uid.toString(), "limit" to "30"))
        val root = getJson(url) ?: return emptyList()
        val arr = root.arr("playlist") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val item = arr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id") ?: return@mapNotNull null
            val name = item.str("name") ?: return@mapNotNull null
            NetEasePlaylistSummary(
                id = id,
                title = name,
                trackCount = item.int("trackCount") ?: 0,
                coverUrl = item.str("coverImgUrl"),
                description = item.str("description")
            )
        }
    }

    suspend fun fetchPlaylistTracks(playlistId: String, limit: Int = 60): List<Song> {
        val cleanId = playlistId.removePrefix("netease_").removePrefix("sp_netease_")
        val url = buildUrl("/playlist/track/all", mapOf("id" to cleanId, "limit" to limit.toString()))
        val root = getJson(url) ?: return emptyList()
        val arr = root.arr("songs") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            arr.obj(idx)?.let { mapTrack(it, idx) }
        }
    }

    suspend fun fetchSongUrl(songId: String, quality: QualityPreference): StreamSource? {
        val cleanId = songId.removePrefix("netease_")
        val level = when (quality) {
            QualityPreference.AUTO -> "exhigh"
            QualityPreference.FLAC -> "lossless"
            QualityPreference.HI_RES -> "hires"
        }
        val url = buildUrl("/song/url/v1", mapOf("id" to cleanId, "level" to level))
        val root = getJson(url) ?: return null
        val first = root.arr("data")?.obj(0) ?: return null
        val streamUrl = first.str("url")?.takeIf { it.isNotBlank() } ?: return null
        val br = first.int("br") ?: 320_000
        val resolvedLevel = first.str("level").orEmpty().lowercase()
        val format = first.str("type")?.uppercase() ?: "MP3"
        val resolvedQuality = when {
            resolvedLevel == "hires" || resolvedLevel == "jymaster" -> AudioQuality.HI_RES
            resolvedLevel == "lossless" || format == "FLAC" -> AudioQuality.FLAC
            br >= 320_000 -> AudioQuality.SQ
            else -> AudioQuality.HQ
        }
        return StreamSource(
            url = streamUrl,
            bitrate = br,
            quality = resolvedQuality,
            format = format
        )
    }

    suspend fun fetchLyrics(songId: String): ParsedLyrics? {
        val cleanId = songId.removePrefix("netease_")
        val newRoot = getJson(buildUrl("/lyric/new", mapOf("id" to cleanId)))
        val root = if (newRoot != null && (newRoot.obj("yrc") != null || newRoot.obj("lrc") != null)) {
            newRoot
        } else {
            getJson(buildUrl("/lyric", mapOf("id" to cleanId))) ?: return null
        }
        val yrc = root.obj("yrc")?.str("lyric")
        val lrc = root.obj("lrc")?.str("lyric")
        val tlyric = root.obj("tlyric")?.str("lyric")
        val romalrc = root.obj("romalrc")?.str("lyric")
        val parsed = LyricsParser.parse(yrc = yrc, lrc = lrc, tlyric = tlyric, romalrc = romalrc)
        return parsed.takeIf { it.lines.isNotEmpty() }
    }

    private suspend fun getJson(url: String): com.oriole.app.backend.net.JsonValue? {
        if (baseUrl.isBlank()) return null
        val resp = runCatching { httpClient.get(url, authHeaders()) }.getOrNull() ?: return null
        if (resp.code !in 200..299 || resp.body.isBlank()) return null
        return MiniJson.parseOrNull(resp.body)
    }

    private fun authHeaders(): Map<String, String> =
        if (cookie.isBlank()) emptyMap() else mapOf("Cookie" to cookie)

    private fun buildUrl(path: String, params: Map<String, String> = emptyMap()): String {
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return if (query.isEmpty()) "$baseUrl$path" else "$baseUrl$path?$query"
    }

    private fun mapTrack(obj: JsonObj, index: Int, fallbackPicUrl: String? = null): Song? {
        val remoteIdLong = obj.long("id") ?: return null
        val remoteId = remoteIdLong.toString()
        val title = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null

        val arArr = obj.arr("ar") ?: obj.arr("artists")
        val artistNames = if (arArr != null) {
            (0 until arArr.size).mapNotNull { i -> arArr.obj(i)?.str("name") }
        } else {
            emptyList()
        }
        val artist = artistNames.joinToString(" / ").ifBlank { "Unknown Artist" }

        val alObj = obj.obj("al") ?: obj.obj("album")
        val album = alObj?.str("name")?.takeIf { it.isNotBlank() } ?: title
        val coverUrl = alObj?.str("picUrl") ?: fallbackPicUrl

        val durationMs = obj.long("dt") ?: obj.long("duration") ?: 180_000L
        val durationSec = (durationMs / 1000L).toInt().coerceAtLeast(1)

        val priv = obj.obj("privilege")
        val maxBrLevel = priv?.str("maxBrLevel")?.lowercase().orEmpty()
        val quality = when {
            maxBrLevel == "hires" || maxBrLevel == "jymaster" -> AudioQuality.HI_RES
            maxBrLevel == "lossless" -> AudioQuality.SQ
            else -> AudioQuality.HQ
        }

        return Song(
            id = "netease_$remoteId",
            title = title,
            artist = artist,
            album = album,
            durationSec = durationSec,
            source = SourceType.NETEASE,
            quality = quality,
            coverIndex = (remoteIdLong % 8).toInt().let { if (it < 0) -it else it },
            remoteId = remoteId,
            coverUrl = coverUrl
        )
    }

    private fun mergeCookies(setCookies: List<String>): String {
        if (setCookies.isEmpty()) return ""
        return setCookies.mapNotNull { header ->
            header.substringBefore(';').trim().takeIf { it.contains('=') }
        }.distinct().joinToString("; ")
    }

    private fun nowMs(): String = System.currentTimeMillis().toString()

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:3000"

        fun normalizeBaseUrl(raw: String): String =
            raw.trim().trimEnd('/')
    }
}
