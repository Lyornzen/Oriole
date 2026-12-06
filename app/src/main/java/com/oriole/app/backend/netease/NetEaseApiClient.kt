package com.oriole.app.backend.netease

import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.LyricsParser
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.HttpResponse
import com.oriole.app.backend.net.JsonObj
import com.oriole.app.backend.net.JsonValue
import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.arr
import com.oriole.app.backend.net.int
import com.oriole.app.backend.net.long
import com.oriole.app.backend.net.obj
import com.oriole.app.backend.net.str
import com.oriole.app.backend.storage.AppLogger
import com.oriole.app.data.Album
import com.oriole.app.data.AlbumDetailResult
import com.oriole.app.data.ArtistDetailResult
import com.oriole.app.data.ArtistRef
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.NetEaseAccount
import com.oriole.app.data.NetEaseConnectionMode
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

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
 * Dual-mode NetEase Cloud Music client modeled after SPlayer-Next / api-enhanced:
 * - [NetEaseConnectionMode.DIRECT]: talks to `https://interfacepc.music.163.com/eapi/...`
 *   using PC client `eapi` encryption (`os=pc`, `type=3` QR login), with `weapi` fallback.
 * - [NetEaseConnectionMode.CUSTOM_SERVER]: talks to a user-hosted `api-enhanced` REST server.
 */
class NetEaseApiClient(
    private val httpClient: HttpClient,
    baseUrl: String = DEFAULT_BASE_URL,
    cookie: String = "",
    var connectionMode: NetEaseConnectionMode = NetEaseConnectionMode.DIRECT
) {
    var baseUrl: String = normalizeBaseUrl(baseUrl)
        set(value) {
            field = normalizeBaseUrl(value)
        }

    var cookie: String = normalizeCookieString(cookie)
        set(value) {
            field = normalizeCookieString(value)
        }

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    private var sessionNmtid: String = ""

    private data class CachedPlaylistTracks(
        val trackIds: List<String>,
        val privileges: Map<Long, JsonObj>,
        val initialTracksById: Map<String, Song>
    )

    private val deviceId: String = generateDeviceId()
    private val playlistTrackCache = ConcurrentHashMap<String, CachedPlaylistTracks>()

    suspend fun fetchQrKey(): String? {
        lastError = null
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/login/qrcode/unikey",
                apiPath = "/api/login/qrcode/unikey",
                plainJson = """{"type":3,"noCheckToken":true,"e_r":false,"header":$header}"""
            )
        } else {
            getJson(buildUrl("/login/qr/key", mapOf("type" to "3", "timestamp" to nowMs())))
        } ?: return null
        return root.obj("data")?.str("unikey") ?: root.str("unikey")
    }

    suspend fun createQr(key: String): NetEaseQrCreateResult? {
        lastError = null
        if (connectionMode == NetEaseConnectionMode.DIRECT) {
            return NetEaseQrCreateResult(
                key = key,
                qrUrl = "https://music.163.com/login?codekey=$key",
                qrImageBase64 = ""
            )
        }
        val url = buildUrl(
            "/login/qr/create",
            mapOf("key" to key, "type" to "3", "qrimg" to "true", "timestamp" to nowMs())
        )
        val root = getJson(url) ?: return null
        val data = root.obj("data") ?: root.asObj() ?: return null
        val qrUrl = data.str("qrurl").orEmpty()
        val qrImg = data.str("qrimg").orEmpty()
        if (qrUrl.isBlank() && qrImg.isBlank()) return null
        return NetEaseQrCreateResult(key = key, qrUrl = qrUrl, qrImageBase64 = qrImg)
    }

    suspend fun checkQrStatus(key: String): NetEaseQrCheckResult {
        lastError = null
        val response = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            val plainJson = """{"key":"${escapeJson(key)}","type":3,"noCheckToken":true,"e_r":false,"header":$header}"""
            val encrypted = NetEaseCrypto.eapiEncrypt("/api/login/qrcode/client/login", plainJson)
            executeRequest {
                httpClient.postForm(
                    url = "$PC_EAPI_HOST/eapi/login/qrcode/client/login",
                    form = mapOf("params" to encrypted),
                    headers = authHeaders()
                )
            }
        } else {
            val url = buildUrl(
                "/login/qr/check",
                mapOf("key" to key, "type" to "3", "timestamp" to nowMs())
            )
            executeRequest { httpClient.get(url, authHeaders()) }
        } ?: return NetEaseQrCheckResult(QrLoginStatus.UNKNOWN, lastError ?: "Network error", null)

        captureNmtid(response.cookies)

        val root = MiniJson.parseOrNull(response.body)
        val code = root?.int("code") ?: -1
        val status = QrLoginStatus.fromCode(code)
        val msg = root?.str("message") ?: root?.str("msg") ?: status.name
        val bodyCookie = root?.str("cookie")?.takeIf { it.isNotBlank() }
        val merged = mergeCookies(
            existingCookie = cookie,
            setCookies = response.cookies,
            bodyCookie = bodyCookie
        ).takeIf { it.isNotBlank() }
        return NetEaseQrCheckResult(status = status, message = msg, cookie = merged)
    }

    suspend fun fetchLoginStatus(): NetEaseAccount? {
        lastError = null
        if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            val eapiRoot = postEapi(
                eapiPath = "/eapi/nuser/account/get",
                apiPath = "/api/nuser/account/get",
                plainJson = """{"e_r":false,"header":$header}"""
            )
            parseAccount(eapiRoot)?.let { return it }

            val csrf = extractCsrf(cookie).orEmpty()
            val weapiPath = if (csrf.isNotBlank()) {
                "/weapi/w/nuser/account/get?csrf_token=${URLEncoder.encode(csrf, "UTF-8")}"
            } else {
                "/weapi/w/nuser/account/get"
            }
            val weapiRoot = postWeApi(weapiPath, """{"csrf_token":"${escapeJson(csrf)}"}""")
            val account = parseAccount(weapiRoot)
            if (account == null && lastError == null) {
                lastError = "NetEase returned empty account profile"
            }
            return account
        } else {
            val params = buildMap {
                put("timestamp", nowMs())
                if (cookie.isNotBlank()) put("cookie", cookie)
            }
            val root = getJson(buildUrl("/login/status", params)) ?: return null
            val account = parseAccount(root)
            if (account == null && lastError == null) {
                lastError = "NetEase returned empty account profile"
            }
            return account
        }
    }

    suspend fun fetchRecommendSongs(): List<Song> {
        lastError = null
        if (extractMusicU(cookie) != null) {
            val dailyRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/v3/discovery/recommend/songs",
                    apiPath = "/api/v3/discovery/recommend/songs",
                    plainJson = """{"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/recommend/songs"))
            }
            val dailySongs = dailyRoot?.obj("data")?.arr("dailySongs")
            if (dailySongs != null && dailySongs.size > 0) {
                val privileges = buildPrivilegesMap(dailyRoot.obj("data") ?: dailyRoot)
                val mapped = (0 until dailySongs.size).mapNotNull { idx ->
                    dailySongs.obj(idx)?.let { track ->
                        val tid = track.long("id")
                        mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
                    }
                }
                if (mapped.isNotEmpty()) return mapped
            }
        }

        val fallbackRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/personalized/newsong",
                apiPath = "/api/personalized/newsong",
                plainJson = """{"type":"recommend","limit":18,"e_r":false,"header":$header}"""
            )
        } else {
            getJson(buildUrl("/personalized/newsong", mapOf("limit" to "18")))
        }
        val resultArr = fallbackRoot?.arr("result") ?: return emptyList()
        return (0 until resultArr.size).mapNotNull { idx ->
            val item = resultArr.obj(idx) ?: return@mapNotNull null
            val songObj = item.obj("song") ?: item
            val fallbackPic = item.str("picUrl")
            mapTrack(songObj, fallbackPicUrl = fallbackPic)
        }
    }

    suspend fun fetchRecommendPlaylists(): List<RecommendedPlaylist> {
        lastError = null
        if (extractMusicU(cookie) != null) {
            val resourceRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/v1/discovery/recommend/resource",
                    apiPath = "/api/v1/discovery/recommend/resource",
                    plainJson = """{"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/recommend/resource"))
            }
            val recArr = resourceRoot?.arr("recommend")
            if (recArr != null && recArr.size > 0) {
                val mapped = (0 until recArr.size).mapNotNull { idx ->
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
                        coverUrl = normalizeCoverUrl(item.str("picUrl"))
                    )
                }
                if (mapped.isNotEmpty()) return mapped
            }
        }

        val personalizedRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/personalized/playlist",
                apiPath = "/api/personalized/playlist",
                plainJson = """{"limit":12,"total":true,"n":1000,"e_r":false,"header":$header}"""
            )
        } else {
            getJson(buildUrl("/personalized", mapOf("limit" to "12")))
        }
        val resArr = personalizedRoot?.arr("result") ?: return emptyList()
        return (0 until resArr.size).mapNotNull { idx ->
            val item = resArr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id")?.toString() ?: return@mapNotNull null
            val name = item.str("name") ?: return@mapNotNull null
            RecommendedPlaylist(
                id = "netease_$id",
                tag = item.str("copywriter")?.takeIf { it.isNotBlank() } ?: "Cloud pick",
                caption = name,
                source = SourceType.NETEASE,
                coverIndex = idx % 8,
                coverUrl = normalizeCoverUrl(item.str("picUrl"))
            )
        }
    }

    suspend fun fetchTopLists(): List<RadarPlaylist> {
        lastError = null
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/toplist",
                apiPath = "/api/toplist",
                plainJson = """{"e_r":false,"header":$header}"""
            )
        } else {
            getJson(buildUrl("/toplist"))
        } ?: return emptyList()

        val listArr = root.arr("list") ?: return emptyList()
        return (0 until minOf(listArr.size, 8)).mapNotNull { idx ->
            val item = listArr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id")?.toString() ?: return@mapNotNull null
            val name = item.str("name") ?: return@mapNotNull null
            val playCount = item.long("playCount") ?: 0L
            val desc = item.str("description")?.takeIf { it.isNotBlank() } ?: name
            RadarPlaylist(
                id = "netease_$id",
                label = formatRadarTitle(name),
                playCountLabel = formatPlayCount(playCount),
                caption = desc,
                source = SourceType.NETEASE,
                coverIndex = idx % 8,
                coverUrl = normalizeCoverUrl(item.str("coverImgUrl"))
            )
        }
    }

    suspend fun fetchPersonalFm(targetCount: Int = 20): List<Song> {
        val desiredCount = targetCount.coerceAtLeast(1)
        val collected = LinkedHashMap<String, Song>()
        repeat(6) {
            if (collected.size >= desiredCount) return collected.values.toList()
            val batch = fetchPersonalFmBatch()
            if (batch.isEmpty()) return collected.values.toList()
            var added = 0
            for (song in batch) {
                val key = "${song.source.name}:${song.remoteId ?: song.id}"
                if (collected.putIfAbsent(key, song) == null) {
                    added++
                }
            }
            if (added == 0) return collected.values.toList()
        }
        return collected.values.toList()
    }

    private suspend fun fetchPersonalFmBatch(): List<Song> {
        lastError = null
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/v1/radio/get",
                apiPath = "/api/v1/radio/get",
                plainJson = """{"e_r":false,"header":$header}"""
            )
        } else {
            getJson(buildUrl("/personal_fm", mapOf("timestamp" to nowMs())))
        } ?: return emptyList()
        val data = root.arr("data") ?: return emptyList()
        val privileges = buildPrivilegesMap(root)
        return (0 until data.size).mapNotNull { idx ->
            data.obj(idx)?.let { track ->
                val tid = track.long("id")
                mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
            }
        }
    }

    suspend fun cloudSearch(keywords: String, limit: Int = 20, type: Int = 1): List<Song> {
        if (keywords.isBlank()) return emptyList()
        lastError = null
        val root = executeSearch(keywords, limit, type) ?: return emptyList()
        val resultObj = root.obj("result") ?: return emptyList()
        val songsArr = resultObj.arr("songs") ?: return emptyList()
        val privileges = buildPrivilegesMap(resultObj).ifEmpty { buildPrivilegesMap(root) }
        return (0 until songsArr.size).mapNotNull { idx ->
            songsArr.obj(idx)?.let { track ->
                val tid = track.long("id")
                mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
            }
        }
    }

    suspend fun searchArtists(keywords: String, limit: Int = 8): List<SearchArtist> {
        if (keywords.isBlank()) return emptyList()
        lastError = null
        val root = executeSearch(keywords, limit, type = 100) ?: return emptyList()
        val arr = root.obj("result")?.arr("artists") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val obj = arr.obj(idx) ?: return@mapNotNull null
            val id = obj.long("id")?.toString() ?: return@mapNotNull null
            val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SearchArtist(
                id = "netease_artist_$id",
                name = name,
                avatarUrl = normalizeArtistAvatarUrl(obj.str("picUrl") ?: obj.str("img1v1Url")),
                albumCount = obj.int("albumSize") ?: 0,
                musicCount = obj.int("musicSize") ?: 0,
                source = SourceType.NETEASE
            )
        }
    }

    suspend fun searchAlbums(keywords: String, limit: Int = 8): List<Album> {
        if (keywords.isBlank()) return emptyList()
        lastError = null
        val root = executeSearch(keywords, limit, type = 10) ?: return emptyList()
        val arr = root.obj("result")?.arr("albums") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val obj = arr.obj(idx) ?: return@mapNotNull null
            val idLong = obj.long("id") ?: return@mapNotNull null
            val title = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val artist = obj.obj("artist")?.str("name")
                ?: obj.arr("artists")?.obj(0)?.str("name")
                ?: "Unknown Artist"
            Album(
                id = "netease_album_$idLong",
                title = title,
                artist = artist,
                coverIndex = (idLong % 8).toInt().let { if (it < 0) -it else it },
                source = SourceType.NETEASE,
                coverUrl = normalizeCoverUrl(obj.str("picUrl")),
                publishTimeMs = obj.long("publishTime") ?: 0L,
                trackCount = obj.int("size") ?: 0,
                albumType = obj.str("subType")?.takeIf { it.isNotBlank() } ?: obj.str("type").orEmpty()
            )
        }
    }

    suspend fun searchPlaylists(keywords: String, limit: Int = 8): List<RecommendedPlaylist> {
        if (keywords.isBlank()) return emptyList()
        lastError = null
        val root = executeSearch(keywords, limit, type = 1000) ?: return emptyList()
        val arr = root.obj("result")?.arr("playlists") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val obj = arr.obj(idx) ?: return@mapNotNull null
            val idLong = obj.long("id") ?: return@mapNotNull null
            val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val count = obj.int("trackCount") ?: 0
            RecommendedPlaylist(
                id = "netease_$idLong",
                tag = if (count > 0) "$count tracks" else "Playlist",
                caption = name,
                source = SourceType.NETEASE,
                coverIndex = (idLong % 8).toInt().let { if (it < 0) -it else it },
                coverUrl = normalizeCoverUrl(obj.str("coverImgUrl"))
            )
        }
    }

    private suspend fun executeSearch(keywords: String, limit: Int, type: Int): JsonValue? {
        return if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/cloudsearch/pc",
                apiPath = "/api/cloudsearch/pc",
                plainJson = """{"s":"${escapeJson(keywords)}","type":$type,"limit":$limit,"offset":0,"total":true,"e_r":false,"header":$header}"""
            )
        } else {
            val url = buildUrl(
                "/cloudsearch",
                mapOf(
                    "keywords" to keywords,
                    "limit" to limit.toString(),
                    "type" to type.toString()
                )
            )
            getJson(url)
        }
    }

    suspend fun fetchArtistSongs(artistId: String, artistName: String): List<Song> =
        fetchArtistDetail(artistId, artistName).songs

    suspend fun fetchArtistAvatar(artistId: String, artistName: String): String? {
        lastError = null
        val cleanId = artistId.removePrefix("netease_artist_").removePrefix("netease_")
        if (cleanId.toLongOrNull() != null) {
            val headRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/artist/head/info/get",
                    apiPath = "/api/artist/head/info/get",
                    plainJson = """{"id":$idLit,"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/artist/detail", mapOf("id" to cleanId)))
            }
            val headArtist = headRoot?.obj("data")?.obj("artist")
            val headAvatar = normalizeArtistAvatarUrl(
                headArtist?.str("avatar") ?: headArtist?.str("cover") ?: headArtist?.str("picUrl")
            )
            if (!headAvatar.isNullOrBlank()) return headAvatar

            val detailRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/v1/artist",
                    apiPath = "/api/v1/artist",
                    plainJson = """{"id":$idLit,"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/artists", mapOf("id" to cleanId)))
            }
            val detailArtist = detailRoot?.obj("artist")
            val detailAvatar = normalizeArtistAvatarUrl(
                detailArtist?.str("picUrl") ?: detailArtist?.str("img1v1Url")
            )
            if (!detailAvatar.isNullOrBlank()) return detailAvatar
        }

        if (artistName.isNotBlank()) {
            val candidates = searchArtists(artistName, limit = 3)
            val matched = candidates.firstOrNull {
                cleanId.isNotBlank() && it.id == "netease_artist_$cleanId" && !it.avatarUrl.isNullOrBlank()
            } ?: candidates.firstOrNull {
                it.name.equals(artistName.trim(), ignoreCase = true) && !it.avatarUrl.isNullOrBlank()
            } ?: candidates.firstOrNull { !it.avatarUrl.isNullOrBlank() }
            if (matched != null) return matched.avatarUrl
        }
        return null
    }

    suspend fun fetchArtistAlbums(
        artistId: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<Album> {
        lastError = null
        val cleanId = artistId.removePrefix("netease_artist_").removePrefix("netease_")
        if (cleanId.toLongOrNull() == null) return emptyList()
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/artist/albums/$cleanId",
                apiPath = "/api/artist/albums/$cleanId",
                plainJson = """{"limit":$limit,"offset":$offset,"total":true,"e_r":false,"header":$header}"""
            )
        } else {
            getJson(
                buildUrl(
                    "/artist/album",
                    mapOf(
                        "id" to cleanId,
                        "limit" to limit.toString(),
                        "offset" to offset.toString()
                    )
                )
            )
        } ?: return emptyList()

        val arr = root.arr("hotAlbums") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val obj = arr.obj(idx) ?: return@mapNotNull null
            val idLong = obj.long("id") ?: return@mapNotNull null
            val title = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val artist = obj.obj("artist")?.str("name")
                ?: obj.arr("artists")?.obj(0)?.str("name")
                ?: "Unknown Artist"
            Album(
                id = "netease_album_$idLong",
                title = title,
                artist = artist,
                coverIndex = (idLong % 8).toInt().let { if (it < 0) -it else it },
                source = SourceType.NETEASE,
                coverUrl = normalizeCoverUrl(obj.str("picUrl")),
                publishTimeMs = obj.long("publishTime") ?: 0L,
                trackCount = obj.int("size") ?: 0,
                albumType = obj.str("subType")?.takeIf { it.isNotBlank() } ?: obj.str("type").orEmpty()
            )
        }
    }

    suspend fun fetchArtistDetail(artistId: String, artistName: String): ArtistDetailResult = coroutineScope {
        lastError = null
        val rawCleanId = artistId.removePrefix("netease_artist_").removePrefix("netease_")
        var effectiveId = rawCleanId
        var avatarUrl: String? = null
        var mappedSongs: List<Song> = emptyList()

        if (effectiveId.toLongOrNull() == null && artistName.isNotBlank()) {
            val matchedArtist = searchArtists(artistName, limit = 1).firstOrNull()
            if (matchedArtist != null) {
                val searchedClean = matchedArtist.id.removePrefix("netease_artist_").removePrefix("netease_")
                if (searchedClean.toLongOrNull() != null) {
                    effectiveId = searchedClean
                }
                avatarUrl = matchedArtist.avatarUrl
            }
        }

        val albumsDeferred = async {
            if (effectiveId.toLongOrNull() != null) {
                runCatching { fetchArtistAlbums(effectiveId, limit = 50) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }

        if (effectiveId.isNotBlank()) {
            val detailRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val idLit = effectiveId.toLongOrNull()?.toString() ?: "\"${escapeJson(effectiveId)}\""
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/v1/artist",
                    apiPath = "/api/v1/artist",
                    plainJson = """{"id":$idLit,"e_r":false,"header":$header}"""
                ) ?: postEapi(
                    eapiPath = "/eapi/v1/artist/$effectiveId",
                    apiPath = "/api/v1/artist/$effectiveId",
                    plainJson = """{"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/artists", mapOf("id" to effectiveId)))
            }
            if (detailRoot != null) {
                val artistObj = detailRoot.obj("artist")
                avatarUrl = normalizeArtistAvatarUrl(artistObj?.str("picUrl") ?: artistObj?.str("img1v1Url"))
                    ?: avatarUrl
                val privileges = buildPrivilegesMap(detailRoot)
                val hotArr = detailRoot.arr("hotSongs") ?: detailRoot.arr("songs")
                if (hotArr != null && hotArr.size > 0) {
                    mappedSongs = (0 until hotArr.size).mapNotNull { idx ->
                        hotArr.obj(idx)?.let { track ->
                            val tid = track.long("id")
                            mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
                        }
                    }
                }
            }

            if (mappedSongs.isEmpty()) {
                val topRoot = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                    val idLit = effectiveId.toLongOrNull()?.toString() ?: "\"${escapeJson(effectiveId)}\""
                    val header = buildEapiHeaderJson()
                    postEapi(
                        eapiPath = "/eapi/artist/top/song",
                        apiPath = "/api/artist/top/song",
                        plainJson = """{"id":$idLit,"e_r":false,"header":$header}"""
                    )
                } else {
                    getJson(buildUrl("/artist/top/song", mapOf("id" to effectiveId)))
                }
                if (topRoot != null) {
                    val privileges = buildPrivilegesMap(topRoot)
                    val arr = topRoot.arr("songs") ?: topRoot.arr("hotSongs")
                    if (arr != null && arr.size > 0) {
                        mappedSongs = (0 until arr.size).mapNotNull { idx ->
                            arr.obj(idx)?.let { track ->
                                val tid = track.long("id")
                                mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
                            }
                        }
                    }
                }
            }
        }

        if (avatarUrl.isNullOrBlank() && artistName.isNotBlank()) {
            avatarUrl = searchArtists(artistName, limit = 1).firstOrNull()?.avatarUrl
        }
        if (mappedSongs.isEmpty() && artistName.isNotBlank()) {
            mappedSongs = cloudSearch(artistName, limit = 30)
        }
        val albums = albumsDeferred.await()
        ArtistDetailResult(songs = mappedSongs, avatarUrl = avatarUrl, albums = albums)
    }

    suspend fun fetchAlbumTracks(albumId: String, albumTitle: String): List<Song> =
        fetchAlbumDetail(albumId, albumTitle).songs

    suspend fun fetchAlbumDetail(albumId: String, albumTitle: String): AlbumDetailResult {
        lastError = null
        val cleanId = albumId.removePrefix("netease_album_").removePrefix("netease_")
        var albumPic: String? = null
        var mappedSongs: List<Song> = emptyList()

        if (cleanId.isNotBlank()) {
            val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/v1/album/$cleanId",
                    apiPath = "/api/v1/album/$cleanId",
                    plainJson = """{"e_r":false,"header":$header}"""
                )
            } else {
                getJson(buildUrl("/album", mapOf("id" to cleanId)))
            }
            if (root != null) {
                albumPic = normalizeCoverUrl(root.obj("album")?.str("picUrl"))
                val privileges = buildPrivilegesMap(root)
                val arr = root.arr("songs")
                if (arr != null && arr.size > 0) {
                    mappedSongs = (0 until arr.size).mapNotNull { idx ->
                        arr.obj(idx)?.let { track ->
                            val tid = track.long("id")
                            mapTrack(
                                obj = track,
                                fallbackPicUrl = albumPic,
                                privilegeOverride = tid?.let { privileges[it] }
                            )
                        }
                    }
                }
            }
        }

        if (albumPic.isNullOrBlank() && albumTitle.isNotBlank()) {
            albumPic = searchAlbums(albumTitle, limit = 1).firstOrNull()?.coverUrl
        }
        if (mappedSongs.isEmpty() && albumTitle.isNotBlank()) {
            mappedSongs = cloudSearch(albumTitle, limit = 25)
        }
        return AlbumDetailResult(songs = mappedSongs, coverUrl = albumPic)
    }

    suspend fun fetchUserPlaylists(uid: Long): List<NetEasePlaylistSummary> {
        lastError = null
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/user/playlist",
                apiPath = "/api/user/playlist",
                plainJson = """{"uid":$uid,"limit":50,"offset":0,"includeVideo":true,"e_r":false,"header":$header}"""
            )
        } else {
            val url = buildUrl("/user/playlist", mapOf("uid" to uid.toString(), "limit" to "50"))
            getJson(url)
        } ?: return emptyList()
        val arr = root.arr("playlist") ?: return emptyList()
        return (0 until arr.size).mapNotNull { idx ->
            val item = arr.obj(idx) ?: return@mapNotNull null
            val id = item.long("id") ?: return@mapNotNull null
            val name = item.str("name") ?: return@mapNotNull null
            NetEasePlaylistSummary(
                id = id,
                title = name,
                trackCount = item.int("trackCount") ?: 0,
                coverUrl = normalizeCoverUrl(item.str("coverImgUrl")),
                description = item.str("description")
            )
        }
    }

    suspend fun fetchPlaylistTracks(playlistId: String, limit: Int = 60): List<Song> =
        fetchPlaylistTracksPage(playlistId = playlistId, offset = 0, limit = limit).songs

    suspend fun fetchPlaylistTracksPage(
        playlistId: String,
        offset: Int = 0,
        limit: Int = 50
    ): PlaylistTrackPage {
        lastError = null
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceAtLeast(1)
        val cleanId = playlistId.removePrefix("netease_").removePrefix("sp_netease_")

        if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val cached = if (safeOffset == 0 || !playlistTrackCache.containsKey(cleanId)) {
                val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
                val header = buildEapiHeaderJson()
                val reqCount = maxOf(safeLimit, 100)
                val root = postEapi(
                    eapiPath = "/eapi/v6/playlist/detail",
                    apiPath = "/api/v6/playlist/detail",
                    plainJson = """{"id":$idLit,"n":$reqCount,"s":8,"e_r":false,"header":$header}"""
                ) ?: return PlaylistTrackPage(nextOffset = safeOffset)

                val privileges = buildPrivilegesMap(root)
                val playlistObj = root.obj("playlist")
                val initialTracks = playlistObj?.arr("tracks")?.let { arr ->
                    (0 until arr.size).mapNotNull { idx ->
                        arr.obj(idx)?.let { track ->
                            val tid = track.long("id")
                            mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
                        }
                    }
                }.orEmpty()
                val initialById = initialTracks.mapNotNull { song ->
                    song.remoteId?.let { it to song }
                }.toMap()
                val trackIdsArr = playlistObj?.arr("trackIds")
                val allIds = if (trackIdsArr != null && trackIdsArr.size > 0) {
                    (0 until trackIdsArr.size).mapNotNull { idx ->
                        trackIdsArr.obj(idx)?.long("id")?.toString()
                    }
                } else {
                    initialTracks.mapNotNull { it.remoteId }
                }
                CachedPlaylistTracks(
                    trackIds = allIds,
                    privileges = privileges,
                    initialTracksById = initialById
                ).also {
                    if (allIds.isNotEmpty()) {
                        playlistTrackCache[cleanId] = it
                    }
                }
            } else {
                playlistTrackCache.getValue(cleanId)
            }

            if (cached.trackIds.isEmpty()) {
                return PlaylistTrackPage(
                    songs = emptyList(),
                    totalCount = 0,
                    hasMore = false,
                    nextOffset = safeOffset
                )
            }
            if (safeOffset >= cached.trackIds.size) {
                return PlaylistTrackPage(
                    songs = emptyList(),
                    totalCount = cached.trackIds.size,
                    hasMore = false,
                    nextOffset = cached.trackIds.size
                )
            }

            val end = minOf(safeOffset + safeLimit, cached.trackIds.size)
            val pageIds = cached.trackIds.subList(safeOffset, end)
            val missingIds = pageIds.filter { it !in cached.initialTracksById }
            val fetchedExtra = if (missingIds.isEmpty()) {
                emptyList()
            } else {
                fetchSongDetails(missingIds, extraPrivileges = cached.privileges)
            }
            val byRemoteId = HashMap<String, Song>(cached.initialTracksById.size + fetchedExtra.size)
            byRemoteId.putAll(cached.initialTracksById)
            fetchedExtra.forEach { song ->
                song.remoteId?.let { byRemoteId[it] = song }
            }
            val pageSongs = pageIds.mapNotNull { byRemoteId[it] }
            return PlaylistTrackPage(
                songs = pageSongs,
                totalCount = cached.trackIds.size,
                hasMore = end < cached.trackIds.size,
                nextOffset = end
            )
        }

        val url = buildUrl(
            "/playlist/track/all",
            mapOf(
                "id" to cleanId,
                "limit" to safeLimit.toString(),
                "offset" to safeOffset.toString()
            )
        )
        val root = getJson(url) ?: return PlaylistTrackPage(nextOffset = safeOffset)
        val privileges = buildPrivilegesMap(root)
        val arr = root.arr("songs") ?: root.obj("playlist")?.arr("tracks")
            ?: return PlaylistTrackPage(nextOffset = safeOffset)
        val tracks = (0 until arr.size).mapNotNull { idx ->
            arr.obj(idx)?.let { track ->
                val tid = track.long("id")
                mapTrack(track, privilegeOverride = tid?.let { privileges[it] })
            }
        }
        return PlaylistTrackPage(
            songs = tracks,
            totalCount = null,
            hasMore = tracks.size >= safeLimit,
            nextOffset = safeOffset + tracks.size
        )
    }

    suspend fun fetchSongDetails(
        songIds: List<String>,
        extraPrivileges: Map<Long, JsonObj> = emptyMap()
    ): List<Song> {
        if (songIds.isEmpty()) return emptyList()
        val results = ArrayList<Song>(songIds.size)
        for (chunk in songIds.chunked(200)) {
            val cArray = chunk.joinToString(",", prefix = "[", postfix = "]") { id ->
                val numeric = id.toLongOrNull()
                if (numeric != null) """{"id":$numeric}""" else """{"id":"${escapeJson(id)}"}"""
            }
            val header = buildEapiHeaderJson()
            val root = postEapi(
                eapiPath = "/eapi/v3/song/detail",
                apiPath = "/api/v3/song/detail",
                plainJson = """{"c":"${escapeJson(cArray)}","e_r":false,"header":$header}"""
            ) ?: continue
            val privileges = extraPrivileges + buildPrivilegesMap(root)
            val arr = root.arr("songs") ?: continue
            for (idx in 0 until arr.size) {
                val track = arr.obj(idx) ?: continue
                val tid = track.long("id")
                mapTrack(track, privilegeOverride = tid?.let { privileges[it] })?.let { results.add(it) }
            }
        }
        return results
    }

    suspend fun fetchSongUrl(
        songId: String,
        quality: QualityPreference,
        excludedLevels: Set<String> = emptySet()
    ): StreamSource? {
        lastError = null
        val cleanId = songId.removePrefix("netease_")
        val levels = when (quality) {
            QualityPreference.HI_RES -> listOf("hires", "lossless", "exhigh", "standard")
            QualityPreference.FLAC -> listOf("lossless", "exhigh", "standard")
            QualityPreference.AUTO -> listOf("hires", "lossless", "exhigh", "standard")
        }.filterNot { it in excludedLevels }

        var firstPreviewFallback: StreamSource? = null
        for (level in levels) {
            val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
                val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
                val header = buildEapiHeaderJson()
                postEapi(
                    eapiPath = "/eapi/song/enhance/player/url/v1",
                    apiPath = "/api/song/enhance/player/url/v1",
                    plainJson = """{"ids":[$idLit],"level":"$level","encodeType":"flac","e_r":false,"header":$header}"""
                )
            } else {
                val url = buildUrl("/song/url/v1", mapOf("id" to cleanId, "level" to level))
                getJson(url)
            } ?: continue

            val first = root.arr("data")?.obj(0) ?: continue
            // Never rewrite NetEase audio CDN URLs (http -> https can fail TLS on m701/m801 hosts).
            val streamUrl = first.str("url")?.takeIf { it.isNotBlank() } ?: continue
            val freeTrial = first.obj("freeTrialInfo")
            val isPreviewOnly = freeTrial != null &&
                ((freeTrial.int("end") ?: 0) > 0 || (freeTrial.int("start") ?: -1) >= 0)
            val br = first.int("br") ?: 320_000
            val resolvedLevel = first.str("level").orEmpty().lowercase(Locale.US).ifBlank { level }
            val format = first.str("type")?.uppercase(Locale.US) ?: "MP3"
            val resolvedQuality = when {
                resolvedLevel == "jymaster" || resolvedLevel == "sky" ||
                    resolvedLevel == "jyeffect" || resolvedLevel == "hires" -> AudioQuality.HI_RES
                resolvedLevel == "lossless" || format == "FLAC" -> AudioQuality.FLAC
                resolvedLevel == "exhigh" || br >= 320_000 -> AudioQuality.SQ
                else -> AudioQuality.HQ
            }
            val candidate = StreamSource(
                url = streamUrl,
                bitrate = br,
                quality = resolvedQuality,
                format = format,
                level = resolvedLevel,
                isPreviewOnly = isPreviewOnly
            )
            if (!isPreviewOnly) {
                AppLogger.i("NetEase", "Resolved stream id=$cleanId level=$resolvedLevel format=$format br=$br")
                return candidate
            }
            if (firstPreviewFallback == null) {
                firstPreviewFallback = candidate
                AppLogger.w("NetEase", "Stream id=$cleanId level=$resolvedLevel is VIP/copyright preview only")
            }
        }
        if (firstPreviewFallback != null) {
            return firstPreviewFallback
        }
        AppLogger.w("NetEase", "No stream URL resolved for id=$cleanId (excluded=$excludedLevels)")
        return null
    }

    suspend fun fetchLyrics(songId: String): ParsedLyrics? {
        lastError = null
        val cleanId = songId.removePrefix("netease_")
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
            val header = buildEapiHeaderJson()
            postEapi(
                eapiPath = "/eapi/song/lyric/v1",
                apiPath = "/api/song/lyric/v1",
                plainJson = """{"id":$idLit,"cp":false,"tv":0,"lv":0,"rv":0,"kv":0,"yv":0,"ytv":0,"yrv":0,"e_r":false,"header":$header}"""
            )
        } else {
            val newRoot = getJson(buildUrl("/lyric/new", mapOf("id" to cleanId)))
            if (newRoot != null && (newRoot.obj("yrc") != null || newRoot.obj("lrc") != null)) {
                newRoot
            } else {
                getJson(buildUrl("/lyric", mapOf("id" to cleanId)))
            }
        } ?: return null

        val yrc = root.obj("yrc")?.str("lyric")
        val lrc = root.obj("lrc")?.str("lyric")
        val tlyric = root.obj("tlyric")?.str("lyric")
        val romalrc = root.obj("romalrc")?.str("lyric")
        val parsed = LyricsParser.parse(yrc = yrc, lrc = lrc, tlyric = tlyric, romalrc = romalrc)
        return parsed.takeIf { it.lines.isNotEmpty() }
    }

    suspend fun likeTrack(songId: String, like: Boolean): Boolean {
        lastError = null
        val cleanId = songId.removePrefix("netease_")
        if (cleanId.isBlank()) return false
        val root = if (connectionMode == NetEaseConnectionMode.DIRECT) {
            val idLit = cleanId.toLongOrNull()?.toString() ?: "\"${escapeJson(cleanId)}\""
            val header = buildEapiHeaderJson()
            val primary = postEapi(
                eapiPath = "/eapi/radio/like?alg=itembased&trackId=$cleanId&like=$like",
                apiPath = "/api/radio/like",
                plainJson = """{"alg":"itembased","trackId":$idLit,"like":$like,"time":"0","e_r":false,"header":$header}"""
            )
            if (primary != null && primary.int("code") == 200) {
                primary
            } else {
                postEapi(
                    eapiPath = "/eapi/song/like",
                    apiPath = "/api/song/like",
                    plainJson = """{"trackId":$idLit,"like":$like,"e_r":false,"header":$header}"""
                )
            }
        } else {
            getJson(buildUrl("/like", mapOf("id" to cleanId, "like" to like.toString())))
        }
        return root?.int("code") == 200
    }

    private fun buildPrivilegesMap(root: JsonValue?): Map<Long, JsonObj> {
        val arr = root?.arr("privileges") ?: return emptyMap()
        val map = HashMap<Long, JsonObj>(arr.size)
        for (i in 0 until arr.size) {
            val obj = arr.obj(i) ?: continue
            val id = obj.long("id") ?: continue
            map[id] = obj
        }
        return map
    }

    private fun parseAccount(root: JsonValue?): NetEaseAccount? {
        if (root == null) return null
        val data = root.obj("data") ?: root.asObj() ?: return null
        val profile = data.obj("profile")
        val account = data.obj("account")
        val uid = profile?.long("userId") ?: account?.long("id") ?: return null
        if (uid <= 0L) return null
        val nickname = profile?.str("nickname")?.takeIf { it.isNotBlank() } ?: return null
        val avatarUrl = normalizeCoverUrl(profile.str("avatarUrl"))
        val vipType = profile.int("vipType") ?: account?.int("vipType") ?: 0
        return NetEaseAccount(
            userId = uid,
            nickname = nickname,
            avatarUrl = avatarUrl,
            vipType = vipType
        )
    }

    private suspend fun postEapi(eapiPath: String, apiPath: String, plainJson: String): JsonValue? {
        val encrypted = NetEaseCrypto.eapiEncrypt(apiPath, plainJson)
        val resp = executeRequest {
            httpClient.postForm(
                url = "$PC_EAPI_HOST$eapiPath",
                form = mapOf("params" to encrypted),
                headers = authHeaders()
            )
        } ?: return null
        captureNmtid(resp.cookies)
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            lastError = "HTTP ${resp.code} from interfacepc.music.163.com"
            AppLogger.w("NetEase", "$eapiPath failed: $lastError")
            return null
        }
        return MiniJson.parseOrNull(resp.body)
    }

    private suspend fun postWeApi(path: String, jsonPayload: String): JsonValue? {
        val payload = NetEaseCrypto.weapiEncrypt(jsonPayload)
        val resp = executeRequest {
            httpClient.postForm(
                url = "$DIRECT_HOST$path",
                form = mapOf("params" to payload.params, "encSecKey" to payload.encSecKey),
                headers = authHeaders()
            )
        } ?: return null
        captureNmtid(resp.cookies)
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            lastError = "HTTP ${resp.code} from music.163.com"
            return null
        }
        return MiniJson.parseOrNull(resp.body)
    }

    private suspend fun getJson(url: String): JsonValue? {
        if (baseUrl.isBlank()) {
            lastError = "Server URL is empty"
            return null
        }
        val resp = executeRequest { httpClient.get(url, authHeaders()) } ?: return null
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            lastError = "HTTP ${resp.code} from $baseUrl"
            return null
        }
        return MiniJson.parseOrNull(resp.body)
    }

    private suspend inline fun executeRequest(block: () -> HttpResponse): HttpResponse? {
        return try {
            block()
        } catch (t: Throwable) {
            lastError = formatNetworkError(t)
            AppLogger.e("NetEase", "Network request failed: $lastError", t)
            null
        }
    }

    private fun formatNetworkError(t: Throwable): String {
        val isLocalhost = baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost")
        if (connectionMode == NetEaseConnectionMode.CUSTOM_SERVER && isLocalhost) {
            return "127.0.0.1 refers to this phone — switch to Direct mode, use your PC LAN IP, or run adb reverse tcp:3000 tcp:3000"
        }
        return t.message?.takeIf { it.isNotBlank() } ?: "Unable to reach NetEase server"
    }

    private fun captureNmtid(setCookies: List<String>) {
        if (setCookies.isEmpty()) return
        val temp = LinkedHashMap<String, String>()
        for (header in setCookies) {
            applyCookieStream(temp, header)
        }
        temp["NMTID"]?.takeIf { it.isNotBlank() }?.let { sessionNmtid = it }
    }

    private fun authHeaders(): Map<String, String> =
        mapOf("Cookie" to buildRequestCookieHeader(cookie, sessionNmtid, deviceId))

    private fun buildEapiHeaderJson(): String {
        val cookies = parseCookieMap(cookie)
        val musicU = cookies["MUSIC_U"].orEmpty()
        val csrf = cookies["__csrf"].orEmpty()
        val nmtid = cookies["NMTID"]?.takeIf { it.isNotBlank() } ?: sessionNmtid
        val buildVer = System.currentTimeMillis() / 1000L
        val requestId = "${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}"
        val sb = StringBuilder()
        sb.append(
            """{"os":"pc","appver":"$PC_APPVER","osver":"$PC_OSVER","versioncode":"140","resolution":"1920x1080","buildver":"$buildVer","channel":"$PC_CHANNEL","deviceId":"$deviceId","requestId":"$requestId""""
        )
        if (nmtid.isNotBlank()) sb.append(""","NMTID":"${escapeJson(nmtid)}"""")
        if (musicU.isNotBlank()) sb.append(""","MUSIC_U":"${escapeJson(musicU)}"""")
        if (csrf.isNotBlank()) sb.append(""","__csrf":"${escapeJson(csrf)}"""")
        sb.append("}")
        return sb.toString()
    }

    private fun buildUrl(path: String, params: Map<String, String> = emptyMap()): String {
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return if (query.isEmpty()) "$baseUrl$path" else "$baseUrl$path?$query"
    }

    private fun mapTrack(
        obj: JsonObj,
        fallbackPicUrl: String? = null,
        privilegeOverride: JsonObj? = null
    ): Song? {
        val remoteIdLong = obj.long("id") ?: return null
        val remoteId = remoteIdLong.toString()
        val title = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null

        val arArr = obj.arr("ar") ?: obj.arr("artists")
        val firstArtistId = arArr?.obj(0)?.long("id")?.takeIf { it > 0L }?.toString()
        val artistRefs = if (arArr != null) {
            (0 until arArr.size).mapNotNull { i ->
                val arObj = arArr.obj(i) ?: return@mapNotNull null
                val name = arObj.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val idStr = arObj.long("id")?.takeIf { it > 0L }?.let { "netease_artist_$it" }.orEmpty()
                val arAvatar = normalizeArtistAvatarUrl(arObj.str("picUrl") ?: arObj.str("img1v1Url"))
                ArtistRef(id = idStr, name = name, avatarUrl = arAvatar)
            }
        } else {
            emptyList()
        }
        val artist = artistRefs.joinToString(" / ") { it.name }.ifBlank { "Unknown Artist" }

        val alObj = obj.obj("al") ?: obj.obj("album")
        val albumId = alObj?.long("id")?.takeIf { it > 0L }?.toString()
        val album = alObj?.str("name")?.takeIf { it.isNotBlank() } ?: title
        val coverUrl = normalizeCoverUrl(alObj?.str("picUrl") ?: fallbackPicUrl)

        val durationMs = obj.long("dt") ?: obj.long("duration") ?: 180_000L
        val durationSec = (durationMs / 1000L).toInt().coerceAtLeast(1)

        val priv = privilegeOverride ?: obj.obj("privilege")
        val maxBrLevel = priv?.str("maxBrLevel")?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            ?: priv?.str("plLevel")?.lowercase(Locale.US)
            ?: ""
        val quality = when {
            maxBrLevel == "jymaster" || maxBrLevel == "sky" ||
                maxBrLevel == "jyeffect" || maxBrLevel == "hires" -> AudioQuality.HI_RES
            maxBrLevel == "lossless" -> AudioQuality.FLAC
            maxBrLevel == "exhigh" -> AudioQuality.SQ
            obj.obj("hr") != null -> AudioQuality.HI_RES
            obj.obj("sq") != null -> AudioQuality.FLAC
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
            coverUrl = coverUrl,
            artistId = firstArtistId,
            albumId = albumId,
            artists = artistRefs
        )
    }

    private fun formatRadarTitle(name: String): String {
        val parts = name.trim().split(Regex("\\s+"))
        return if (parts.size >= 2) "${parts[0]}\n${parts.drop(1).joinToString(" ")}" else name
    }

    private fun formatPlayCount(count: Long): String = when {
        count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> "${count / 1_000L}K"
        count > 0L -> count.toString()
        else -> "Chart"
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun nowMs(): String = System.currentTimeMillis().toString()

    companion object {
        const val PC_EAPI_HOST = "https://interfacepc.music.163.com"
        const val DIRECT_HOST = "https://music.163.com"
        const val DEFAULT_BASE_URL = "http://192.168.1.100:3000"
        const val PC_APPVER = "3.1.17.204416"
        const val PC_OSVER = "Microsoft-Windows-10-Professional-build-19045-64bit"
        const val PC_CHANNEL = "netease"

        private val PARAM_REGEX = Regex("""([?&])param=\d+y\d+(&?)""")

        private val COOKIE_ATTRIBUTES = setOf(
            "path", "domain", "expires", "max-age", "samesite",
            "httponly", "secure", "priority", "version", "comment", "partitioned"
        )

        /** Upgrades NetEase `http://` artwork URLs to `https://` and strips tiny `?param=...` thumbnails. */
        fun normalizeCoverUrl(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val https = if (raw.startsWith("http://", ignoreCase = true)) {
                "https://" + raw.substring(7)
            } else {
                raw
            }
            return PARAM_REGEX.replace(https) { match ->
                val sep = match.groupValues[1]
                val trail = match.groupValues[2]
                if (sep == "?" && trail == "&") "?" else ""
            }.trimEnd('?', '&')
        }

        private const val NETEASE_BLANK_AVATAR_ID = "5639395138885805"

        /** Filters out NetEase's blank silhouette avatar URL so real photos or fallback search can be used. */
        fun normalizeArtistAvatarUrl(raw: String?): String? {
            val normalized = normalizeCoverUrl(raw) ?: return null
            return normalized.takeUnless { it.contains(NETEASE_BLANK_AVATAR_ID) }
        }

        private fun generateDeviceId(): String {
            val bytes = Random.Default.nextBytes(16)
            return bytes.joinToString("") { b ->
                String.format(Locale.US, "%02X", b.toInt() and 0xFF)
            }
        }

        fun normalizeBaseUrl(raw: String): String =
            raw.trim().trimEnd('/')

        /**
         * Stateful cookie token parser supporting single-`Set-Cookie` headers, `;`-joined
         * multi-cookie streams, and `;;`-joined `api-enhanced` cookie strings.
         */
        fun applyCookieStream(map: LinkedHashMap<String, String>, raw: String) {
            if (raw.isBlank()) return
            var pendingName: String? = null
            var pendingValue = ""
            var pendingIsDeletion = false

            fun flushPending() {
                val name = pendingName ?: return
                if (pendingIsDeletion || pendingValue.isEmpty()) {
                    map.remove(name)
                } else {
                    map[name] = pendingValue
                }
                pendingName = null
                pendingValue = ""
                pendingIsDeletion = false
            }

            for (segment in raw.split(';')) {
                val trimmed = segment.trim()
                if (trimmed.isEmpty()) continue
                val eqIdx = trimmed.indexOf('=')
                val keyLower = if (eqIdx > 0) {
                    trimmed.substring(0, eqIdx).trim().lowercase(Locale.US)
                } else {
                    trimmed.lowercase(Locale.US)
                }

                if (eqIdx <= 0 || keyLower in COOKIE_ATTRIBUTES) {
                    if (pendingName != null && keyLower == "max-age" && eqIdx > 0) {
                        val age = trimmed.substring(eqIdx + 1).trim().toLongOrNull()
                        if (age != null && age <= 0L) {
                            pendingIsDeletion = true
                        }
                    }
                } else {
                    flushPending()
                    pendingName = trimmed.substring(0, eqIdx).trim()
                    pendingValue = trimmed.substring(eqIdx + 1).trim()
                    pendingIsDeletion = false
                }
            }
            flushPending()
        }

        /** Parses a `name=value; ...` cookie string into an insertion-ordered map keyed by cookie name. */
        fun parseCookieMap(cookieString: String): LinkedHashMap<String, String> {
            val map = LinkedHashMap<String, String>()
            applyCookieStream(map, cookieString)
            return map
        }

        /** Merges `Set-Cookie` headers and optional body `cookie`, handling `Max-Age=0` deletions & `MUSIC_A`. */
        fun mergeCookies(
            existingCookie: String,
            setCookies: List<String>,
            bodyCookie: String? = null
        ): String {
            val map = parseCookieMap(existingCookie)
            for (header in setCookies) {
                applyCookieStream(map, header)
            }
            if (!bodyCookie.isNullOrBlank()) {
                applyCookieStream(map, bodyCookie)
            }
            if (!map["MUSIC_U"].isNullOrBlank()) {
                map.remove("MUSIC_A")
            }
            return map.entries.joinToString("; ") { (k, v) -> "$k=$v" }
        }

        fun normalizeCookieString(raw: String): String =
            mergeCookies(existingCookie = "", setCookies = emptyList(), bodyCookie = raw)

        fun buildRequestCookieHeader(
            userCookie: String,
            extraNmtid: String = "",
            extraDeviceId: String = ""
        ): String {
            val map = parseCookieMap(userCookie)
            if (!map["MUSIC_U"].isNullOrBlank()) {
                map.remove("MUSIC_A")
            }
            if (map["NMTID"].isNullOrBlank() && extraNmtid.isNotBlank()) {
                map["NMTID"] = extraNmtid
            }
            if (map["deviceId"].isNullOrBlank() && extraDeviceId.isNotBlank()) {
                map["deviceId"] = extraDeviceId
            }
            map["os"] = "pc"
            map["appver"] = PC_APPVER
            map["osver"] = PC_OSVER
            map["channel"] = PC_CHANNEL
            return map.entries.joinToString("; ") { (k, v) -> "$k=$v" }
        }

        fun extractMusicU(cookieString: String): String? =
            parseCookieMap(cookieString)["MUSIC_U"]?.takeIf { it.isNotBlank() }

        fun extractCsrf(cookieString: String): String? =
            parseCookieMap(cookieString)["__csrf"]?.takeIf { it.isNotBlank() }
    }
}
