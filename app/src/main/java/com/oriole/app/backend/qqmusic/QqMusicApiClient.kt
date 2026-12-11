package com.oriole.app.backend.qqmusic

import com.oriole.app.backend.core.PlaylistTrackPage
import com.oriole.app.backend.core.StreamSource
import com.oriole.app.backend.lyrics.LyricsParser
import com.oriole.app.backend.lyrics.ParsedLyrics
import com.oriole.app.backend.net.HttpClient
import com.oriole.app.backend.net.JsonObj
import com.oriole.app.backend.net.JsonValue
import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.arr
import com.oriole.app.backend.net.bool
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
import com.oriole.app.data.QrLoginStatus
import com.oriole.app.data.QqMusicAccount
import com.oriole.app.data.QqMusicConnectionMode
import com.oriole.app.data.QqMusicQrChannel
import com.oriole.app.data.QqMusicQrState
import com.oriole.app.data.QualityPreference
import com.oriole.app.data.RadarPlaylist
import com.oriole.app.data.RecommendedPlaylist
import com.oriole.app.data.SearchArtist
import com.oriole.app.data.Song
import com.oriole.app.data.SourcePlaylistItem
import com.oriole.app.data.SourceType
import com.oriole.app.data.StreamFailureReason
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class QqCredential(
    val uin: String,
    val musickey: String,
    val loginType: Int = 2,
    val encryptUin: String = "",
    val openid: String = "",
    val unionid: String = "",
    val refreshToken: String = "",
    val refreshKey: String = "",
    val nickname: String = "",
    val avatarUrl: String = ""
)

data class QqQrPollResult(
    val status: QrLoginStatus,
    val message: String,
    val cookie: String? = null
)

/**
 * Dual-mode QQ Music API client modeled after `yakult-green-tea/qq-music-api`:
 * - [QqMusicConnectionMode.DIRECT]: talks directly to QQ Music's `u.y.qq.com/cgi-bin/musicu.fcg`,
 *   legacy `c.y.qq.com` CGIs, `xui.ptlogin2.qq.com` / `graph.qq.com` HTTP QR login, and WeChat QR OAuth.
 * - [QqMusicConnectionMode.CUSTOM_SERVER]: talks to a user-hosted `@yakult-green-tea/qq-music-api`
 *   instance (default `http://192.168.1.100:3200`) using `X-QQ-Session` auth headers.
 */
class QqMusicApiClient(
    private val httpClient: HttpClient,
    baseUrl: String = DEFAULT_BASE_URL,
    cookie: String = "",
    @Volatile var connectionMode: QqMusicConnectionMode = QqMusicConnectionMode.DIRECT,
    deviceJson: String = ""
) {
    @Volatile
    var baseUrl: String = normalizeBaseUrl(baseUrl)
        set(value) {
            field = normalizeBaseUrl(value)
        }

    @Volatile
    var cookie: String = cookie.trim()
        set(value) {
            field = value.trim()
        }

    @Volatile
    var device: QqAndroidDevice = QqDeviceCrypto.let {
        QqAndroidDevice.fromJson(deviceJson) ?: it.createAndroidDevice()
    }
        private set

    val currentDeviceJson: String
        get() = device.toJson()

    @Volatile
    var lastError: String? = null
        private set

    private val resolvedEncryptUins = ConcurrentHashMap<String, String>()

    fun updateDeviceFromJson(raw: String?) {
        val parsed = QqAndroidDevice.fromJson(raw)
        if (parsed != null) {
            device = parsed
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Authentication & QR Login
    // ---------------------------------------------------------------------------------------------

    suspend fun createQrSession(channel: QqMusicQrChannel): QqMusicQrState? {
        lastError = null
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val keyResp = getServerJson("/login/qr/key?channel=${encode(channel.apiValue)}") ?: return null
            val unikey = keyResp.obj("data")?.str("unikey")?.takeIf { it.isNotBlank() } ?: return null
            val createResp = getServerJson("/login/qr/create?key=${encode(unikey)}") ?: return null
            val qrimg = createResp.obj("data")?.str("qrimg").orEmpty()
            return QqMusicQrState(
                key = unikey,
                channel = channel,
                qrImageBase64 = qrimg,
                status = QrLoginStatus.WAITING,
                statusText = scanPromptFor(channel)
            )
        }

        return when (channel) {
            QqMusicQrChannel.QQ -> createPtloginQr()
            QqMusicQrChannel.WECHAT -> createWechatQr()
            QqMusicQrChannel.QQMUSIC -> {
                lastError = "QQ Music App QR requires Server mode (MQTT); use QQ or WeChat in Direct mode"
                null
            }
        }
    }

    private suspend fun createPtloginQr(): QqMusicQrState? {
        val url = "https://xui.ptlogin2.qq.com/ssl/ptqrshow" +
            "?appid=$PTLOGIN_APP_ID&e=2&l=M&s=3&d=72&v=4&t=${Math.random()}" +
            "&daid=383&pt_3rd_aid=$CONNECT_CLIENT_ID&u1=${encode(LOGIN_JUMP_URL)}"
        val resp = runCatching { httpClient.getBytes(url) }.getOrNull()
        if (resp == null || resp.code !in 200..299 || resp.bytes.isEmpty()) {
            lastError = "Failed to load QQ QR image"
            return null
        }
        val qrsig = extractCookieValue(resp.cookies, "qrsig")
        if (qrsig.isNullOrBlank()) {
            lastError = "Missing qrsig cookie from ptlogin"
            return null
        }
        val b64 = Base64.getEncoder().encodeToString(resp.bytes)
        return QqMusicQrState(
            key = "ptlogin:$qrsig",
            channel = QqMusicQrChannel.QQ,
            qrImageBase64 = "data:image/png;base64,$b64",
            status = QrLoginStatus.WAITING,
            statusText = scanPromptFor(QqMusicQrChannel.QQ)
        )
    }

    private suspend fun createWechatQr(): QqMusicQrState? {
        val connectUrl = "https://open.weixin.qq.com/connect/qrconnect" +
            "?appid=$WECHAT_APP_ID" +
            "&redirect_uri=${encode("https://y.qq.com/portal/wx_redirect.html?login_type=2&surl=https://y.qq.com/")}" +
            "&response_type=code&scope=snsapi_login&state=STATE" +
            "&href=${encode("https://y.qq.com/mediastyle/music_v17/src/css/popup_wechat.css#wechat_redirect")}"
        val pageResp = runCatching { httpClient.get(connectUrl) }.getOrNull()
        if (pageResp == null || pageResp.code !in 200..299) {
            lastError = "Failed to start WeChat QR login"
            return null
        }
        val uuid = WECHAT_UUID_REGEX.find(pageResp.body)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (uuid.isEmpty()) {
            lastError = "WeChat QR response missing uuid"
            return null
        }
        val imgResp = runCatching {
            httpClient.getBytes(
                url = "https://open.weixin.qq.com/connect/qrcode/$uuid",
                headers = mapOf("Referer" to "https://open.weixin.qq.com/connect/qrconnect")
            )
        }.getOrNull()
        if (imgResp == null || imgResp.code !in 200..299 || imgResp.bytes.isEmpty()) {
            lastError = "Failed to download WeChat QR image"
            return null
        }
        val mime = if (imgResp.bytes.size >= 3 &&
            imgResp.bytes[0] == 0xFF.toByte() &&
            imgResp.bytes[1] == 0xD8.toByte()
        ) "image/jpeg" else "image/png"
        val b64 = Base64.getEncoder().encodeToString(imgResp.bytes)
        return QqMusicQrState(
            key = "wechat:$uuid",
            channel = QqMusicQrChannel.WECHAT,
            qrImageBase64 = "data:$mime;base64,$b64",
            status = QrLoginStatus.WAITING,
            statusText = scanPromptFor(QqMusicQrChannel.WECHAT)
        )
    }

    suspend fun pollQrStatus(key: String, channel: QqMusicQrChannel): QqQrPollResult {
        lastError = null
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val resp = runCatching {
                httpClient.get(buildServerUrl("/login/qr/check?key=${encode(key)}"), serverHeaders())
            }.getOrNull() ?: return QqQrPollResult(QrLoginStatus.WAITING, "Waiting for network…")
            val json = MiniJson.parseOrNull(resp.body)?.asObj()
                ?: return QqQrPollResult(QrLoginStatus.UNKNOWN, "Invalid server response")
            val code = json.int("code") ?: -1
            val message = json.str("message").orEmpty()
            val status = QrLoginStatus.fromCode(code)
            if (status == QrLoginStatus.AUTHORIZED) {
                val token = extractSessionToken(json.str("cookie").orEmpty())
                    ?: extractSessionToken(json.str("token").orEmpty())
                    ?: extractCookieValue(resp.cookies, "qqmusic_session")
                if (!token.isNullOrBlank()) {
                    val sessionCookie = "qqmusic_session=$token"
                    cookie = sessionCookie
                    return QqQrPollResult(QrLoginStatus.AUTHORIZED, "Login confirmed", sessionCookie)
                }
            }
            val displayMsg = when (status) {
                QrLoginStatus.WAITING -> scanPromptFor(channel)
                QrLoginStatus.CONFIRMING -> "Scanned · Confirm on phone"
                QrLoginStatus.EXPIRED -> message.ifBlank { "QR code expired" }
                QrLoginStatus.AUTHORIZED -> "Login confirmed"
                QrLoginStatus.UNKNOWN -> message.ifBlank { "Checking status…" }
            }
            return QqQrPollResult(status, displayMsg)
        }

        return when {
            key.startsWith("ptlogin:") -> pollPtloginQr(key.removePrefix("ptlogin:"))
            key.startsWith("wechat:") -> pollWechatQr(key.removePrefix("wechat:"))
            else -> QqQrPollResult(QrLoginStatus.EXPIRED, "Unsupported QR session key")
        }
    }

    private suspend fun pollPtloginQr(qrsig: String): QqQrPollResult {
        val ptqrtoken = QqDeviceCrypto.hash33(qrsig, 0)
        val url = "https://xui.ptlogin2.qq.com/ssl/ptqrlogin" +
            "?u1=${encode(LOGIN_JUMP_URL)}&from_ui=1&aid=$PTLOGIN_APP_ID&daid=383" +
            "&pt_3rd_aid=$CONNECT_CLIENT_ID&ptqrtoken=$ptqrtoken"
        val resp = runCatching {
            httpClient.get(url, mapOf("Cookie" to "qrsig=$qrsig"))
        }.getOrNull() ?: return QqQrPollResult(QrLoginStatus.WAITING, "Polling QQ login…")

        val args = parsePtuiCbArgs(resp.body)
        if (args.size < 6) {
            return QqQrPollResult(QrLoginStatus.UNKNOWN, "Unexpected ptlogin response")
        }
        return when (args[0].toIntOrNull()) {
            66 -> QqQrPollResult(QrLoginStatus.WAITING, scanPromptFor(QqMusicQrChannel.QQ))
            67 -> QqQrPollResult(QrLoginStatus.CONFIRMING, "Scanned · Confirm on mobile QQ")
            65 -> QqQrPollResult(QrLoginStatus.EXPIRED, "QR code expired")
            0 -> {
                val checkSigUrl = args[2]
                val exchanged = exchangePtloginCredential(checkSigUrl)
                if (exchanged != null) {
                    val savedCookie = buildCredentialCookie(exchanged)
                    cookie = savedCookie
                    QqQrPollResult(QrLoginStatus.AUTHORIZED, "Signed in via QQ", savedCookie)
                } else {
                    QqQrPollResult(QrLoginStatus.EXPIRED, lastError ?: "QQ credential exchange failed")
                }
            }
            else -> QqQrPollResult(QrLoginStatus.EXPIRED, "QQ login error (${args[0]})")
        }
    }

    private suspend fun exchangePtloginCredential(checkSigUrl: String): QqCredential? {
        if (!checkSigUrl.startsWith("https://ssl.ptlogin2.graph.qq.com/check_sig")) {
            lastError = "Unexpected check_sig redirect host"
            return null
        }
        val checked = runCatching { httpClient.getNoRedirect(checkSigUrl) }.getOrNull() ?: return null
        if (checked.code !in 300..399) {
            lastError = "ptlogin check_sig did not redirect (${checked.code})"
            return null
        }
        val jumpUrl = checked.location?.takeIf { it.startsWith("https://graph.qq.com/oauth2.0/login_jump") }
            ?: run {
                lastError = "Missing login_jump redirect"
                return null
            }
        val pUin = extractCookieValue(checked.cookies, "p_uin")
        val pSkey = extractCookieValue(checked.cookies, "p_skey")
        val ptOauthToken = extractCookieValue(checked.cookies, "pt_oauth_token")
        if (pUin.isNullOrBlank() || pSkey.isNullOrBlank() || ptOauthToken.isNullOrBlank()) {
            lastError = "Missing graph.qq.com session cookies"
            return null
        }
        val graphCookie = "p_uin=$pUin; p_skey=$pSkey; pt_oauth_token=$ptOauthToken"
        runCatching { httpClient.get(jumpUrl) }

        val state = QqDeviceCrypto.randomHex(32)
        val redirectUri = "https://y.qq.com/portal/wx_redirect.html?login_type=1&surl=https://y.qq.com/"
        val form = mapOf(
            "response_type" to "code",
            "client_id" to CONNECT_CLIENT_ID,
            "redirect_uri" to redirectUri,
            "scope" to "get_user_info,get_app_friends",
            "state" to state,
            "switch" to "",
            "from_ptlogin" to "1",
            "src" to "1",
            "update_auth" to "1",
            "openapi" to "1010_1030",
            "g_tk" to QqDeviceCrypto.hash33(pSkey, 5381).toString(),
            "auth_time" to System.currentTimeMillis().toString(),
            "ui" to UUID.randomUUID().toString()
        )
        val authorized = runCatching {
            httpClient.postFormNoRedirect(
                url = "https://graph.qq.com/oauth2.0/authorize",
                form = form,
                headers = mapOf("Cookie" to graphCookie)
            )
        }.getOrNull() ?: return null

        val location = authorized.location.orEmpty()
        if (!location.startsWith("https://y.qq.com/portal/wx_redirect.html")) {
            lastError = "OAuth authorize did not redirect to y.qq.com"
            return null
        }
        val authCode = extractQueryParam(location, "code")
        val returnedState = extractQueryParam(location, "state")
        if (authCode.isNullOrBlank() || returnedState != state) {
            lastError = "Invalid OAuth code or state mismatch"
            return null
        }

        val loginBody = """{"comm":{"g_tk":5381,"platform":"yqq","ct":24,"cv":0},"req":{"module":"QQConnectLogin.LoginServer","method":"QQLogin","param":{"code":"${QqDeviceCrypto.escapeJson(authCode)}"}}}"""
        val loginResp = runCatching {
            httpClient.postJson(MUSICU_URL, loginBody)
        }.getOrNull() ?: return null

        val root = MiniJson.parseOrNull(loginResp.body)?.asObj() ?: return null
        if ((root.int("code") ?: -1) != 0) return null
        val req = root.obj("req") ?: return null
        if ((req.int("code") ?: -1) != 0) {
            lastError = "QQLogin rejected (${req.int("code")})"
            return null
        }
        val data = req.obj("data") ?: return null
        return parseCredentialFromJson(data, defaultLoginType = 2)
    }

    private suspend fun pollWechatQr(uuid: String): QqQrPollResult {
        val url = "https://lp.open.weixin.qq.com/connect/l/qrconnect?uuid=${encode(uuid)}&_=${System.currentTimeMillis()}"
        val resp = runCatching {
            httpClient.get(url, mapOf("Referer" to "https://open.weixin.qq.com/"))
        }.getOrNull() ?: return QqQrPollResult(QrLoginStatus.WAITING, "Polling WeChat login…")

        val match = WECHAT_STATUS_REGEX.find(resp.body)
            ?: return QqQrPollResult(QrLoginStatus.WAITING, scanPromptFor(QqMusicQrChannel.WECHAT))
        val errCode = match.groupValues[1].toIntOrNull() ?: -1
        val wxCode = match.groupValues[2]
        return when (errCode) {
            408 -> QqQrPollResult(QrLoginStatus.WAITING, scanPromptFor(QqMusicQrChannel.WECHAT))
            404 -> QqQrPollResult(QrLoginStatus.CONFIRMING, "Scanned · Confirm on WeChat")
            402, 403 -> QqQrPollResult(QrLoginStatus.EXPIRED, "WeChat QR expired or canceled")
            405 -> {
                if (wxCode.isBlank()) {
                    QqQrPollResult(QrLoginStatus.EXPIRED, "WeChat login missing code")
                } else {
                    val cred = exchangeWechatCredential(wxCode)
                    if (cred != null) {
                        val savedCookie = buildCredentialCookie(cred)
                        cookie = savedCookie
                        QqQrPollResult(QrLoginStatus.AUTHORIZED, "Signed in via WeChat", savedCookie)
                    } else {
                        QqQrPollResult(QrLoginStatus.EXPIRED, lastError ?: "WeChat credential exchange failed")
                    }
                }
            }
            else -> QqQrPollResult(QrLoginStatus.UNKNOWN, "WeChat code $errCode")
        }
    }

    private suspend fun exchangeWechatCredential(wxCode: String): QqCredential? {
        ensureQimei()
        val commJson = QqDeviceCrypto.buildAndroidCommJson(
            device = device,
            overrides = mapOf("tmeLoginType" to 1)
        )
        val reqJson = QqDeviceCrypto.mapToJson(
            mapOf(
                "module" to "music.login.LoginServer",
                "method" to "Login",
                "param" to mapOf("code" to wxCode, "strAppid" to WECHAT_APP_ID)
            )
        )
        val payload = """{"comm":$commJson,"req_0":$reqJson}"""
        val resp = runCatching {
            httpClient.postJson(
                MUSICU_URL,
                payload,
                mapOf("User-Agent" to QqDeviceCrypto.androidUserAgent(device.osRelease))
            )
        }.getOrNull() ?: return null
        val data = extractMusicuData(resp.body) ?: return null
        return parseCredentialFromJson(data, defaultLoginType = 1)
    }

    suspend fun cancelQrSession(key: String) {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER && key.isNotBlank()) {
            runCatching {
                httpClient.get(buildServerUrl("/login/qr/cancel?key=${encode(key)}"), serverHeaders())
            }
        }
    }

    suspend fun ensureQimei(): Boolean {
        val now = System.currentTimeMillis()
        if (device.hasFreshQimei(now)) return true
        val envelope = QqDeviceCrypto.buildQimeiRequest(device, now)
        val resp = runCatching {
            httpClient.postJson(QqDeviceCrypto.QIMEI_URL, envelope.bodyJson, envelope.headers)
        }.getOrNull() ?: return false
        val outer = MiniJson.parseOrNull(resp.body)?.asObj() ?: return false
        val innerStr = outer.str("data")
        val inner = if (!innerStr.isNullOrBlank()) {
            MiniJson.parseOrNull(innerStr)?.asObj()
        } else {
            outer.obj("data")
        }
        val data = inner?.obj("data") ?: return false
        val q16 = data.str("q16").orEmpty()
        val q36 = data.str("q36").orEmpty()
        if (q16.isNotBlank() && q36.isNotBlank()) {
            device = device.copy(qimei = q16, qimei36 = q36, qimeiSavedAt = now)
            return true
        }
        return false
    }

    suspend fun fetchLoginAccount(): QqMusicAccount? {
        lastError = null
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return null
            val statusJson = getServerJson("/login/status") ?: return null
            val profile = statusJson.obj("data")?.obj("profile") ?: return null
            val info = profile.obj("info")
            val userId = firstNonBlank(
                profile.str("str_musicid"),
                profile.str("musicid"),
                profile.long("musicid")?.toString(),
                info?.str("uin")
            ) ?: return null
            val nickname = firstNonBlank(
                info?.str("nick"),
                profile.str("nickname"),
                profile.str("nick")
            ) ?: "QQ Music User"
            val avatarUrl = firstNonBlank(
                info?.str("headpic"),
                info?.str("picurl"),
                profile.str("avatarUrl")
            )
            val vipJson = runCatching { getServerJson("/user/vip") }.getOrNull()
            val vipData = if (vipJson != null && (vipJson.bool("isVip") != null || vipJson.str("vipLevel") != null)) {
                vipJson
            } else {
                vipJson?.obj("data")
            }
            val vipLevel = vipData?.str("vipLevel").orEmpty()
            val isVip = vipData?.bool("isVip") == true || vipLevel == "green" || vipLevel == "super"
            return QqMusicAccount(
                userId = userId,
                nickname = nickname,
                avatarUrl = avatarUrl,
                isVip = isVip,
                vipLevel = vipLevel
            )
        }

        val cred = extractAuthCredential(cookie) ?: return null
        val userData = callDirectMusicu(
            module = "music.UserInfo.userInfoServer",
            method = "GetLoginUserInfo",
            param = emptyMap(),
            credential = cred
        )
        val info = userData?.obj("info")
        val resolvedEncryptUin = firstNonBlank(
            cred.encryptUin,
            info?.str("euin"),
            info?.str("encrypt_uin"),
            info?.str("encryptUin"),
            userData?.str("encrypt_uin"),
            userData?.str("encryptUin")
        ).orEmpty()
        if (resolvedEncryptUin.isNotBlank()) {
            resolvedEncryptUins[cred.uin] = resolvedEncryptUin
        }
        val nickname = firstNonBlank(
            info?.str("nick"),
            cred.nickname
        ) ?: "QQ Music User"
        val avatarUrl = firstNonBlank(
            info?.str("headpic"),
            info?.str("picurl"),
            cred.avatarUrl
        )
        val vipData = callDirectMusicu(
            module = "userInfo.VipQueryServer",
            method = "SRFVipQuery_V2",
            param = mapOf("uin_list" to listOf(cred.uin)),
            credential = cred
        )
        val vipInfo = vipData?.obj("infoMap")?.obj(cred.uin)
        val hugeVip = vipInfo?.int("HugeVip") ?: 0
        val vipFlag = vipInfo?.int("iVipFlag") ?: 0
        val vipLevel = when {
            hugeVip == 1 -> "super"
            vipFlag == 1 -> "green"
            else -> ""
        }
        return QqMusicAccount(
            userId = cred.uin,
            nickname = nickname,
            avatarUrl = avatarUrl,
            isVip = hugeVip == 1 || vipFlag == 1,
            vipLevel = vipLevel,
            encryptUin = resolvedEncryptUin,
            loginType = cred.loginType
        )
    }

    suspend fun refreshSessionIfNeeded(): String? {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return null
            val resp = runCatching {
                httpClient.postJson(buildServerUrl("/login/refresh"), "{}", serverHeaders())
            }.getOrNull() ?: return null
            val json = MiniJson.parseOrNull(resp.body)?.asObj() ?: return null
            val newToken = json.obj("data")?.str("token")?.takeIf { it.isNotBlank() }
            if (newToken != null && json.obj("data")?.bool("rotated") == true) {
                val updated = "qqmusic_session=$newToken"
                cookie = updated
                return updated
            }
            return null
        }

        val cred = extractAuthCredential(cookie) ?: return null
        if (cred.refreshToken.isBlank() && cred.refreshKey.isBlank()) return null
        val data = callDirectMusicu(
            module = "music.login.LoginServer",
            method = "Login",
            param = mapOf(
                "openid" to cred.openid,
                "refresh_token" to cred.refreshToken,
                "str_musicid" to cred.uin,
                "musickey" to cred.musickey,
                "unionid" to cred.unionid,
                "refresh_key" to cred.refreshKey,
                "loginMode" to 2
            ),
            credential = cred,
            commOverrides = mapOf("tmeLoginType" to cred.loginType)
        ) ?: return null
        val refreshed = parseCredentialFromJson(data, cred.loginType) ?: return null
        val updatedCookie = buildCredentialCookie(refreshed)
        cookie = updatedCookie
        return updatedCookie
    }

    suspend fun logout() {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER &&
            !extractSessionToken(cookie).isNullOrBlank()
        ) {
            runCatching {
                httpClient.get(buildServerUrl("/logout"), serverHeaders())
            }
        }
        cookie = ""
    }

    // ---------------------------------------------------------------------------------------------
    // Search (Songs, Artists, Albums, Playlists)
    // ---------------------------------------------------------------------------------------------

    suspend fun searchSongs(query: String, limit: Int = 20): List<Song> {
        if (query.isBlank()) return emptyList()
        val items = searchRaw(query, type = "song", limit = limit.coerceIn(1, 20))
        return items.mapIndexedNotNull { idx, item -> parseQqTrack(item, idx) }
    }

    suspend fun searchArtists(query: String, limit: Int = 8): List<SearchArtist> {
        if (query.isBlank()) return emptyList()
        val items = searchRaw(query, type = "singer", limit = limit.coerceIn(1, 20))
        return items.mapNotNull { item ->
            val mid = firstNonBlank(item.str("singerMID"), item.str("singer_mid"), item.str("mid"))
                ?: return@mapNotNull null
            val name = firstNonBlank(item.str("singerName"), item.str("singer_name"), item.str("name"))
                ?: return@mapNotNull null
            val avatar = QqTrackIdCodec.singerAvatarUrl(mid)
                ?: normalizeHttpsUrl(firstNonBlank(item.str("singerPic"), item.str("singer_pic")))
            SearchArtist(
                id = "qq_artist_$mid",
                name = name,
                avatarUrl = avatar,
                albumCount = item.int("albumNum") ?: item.int("album_num") ?: 0,
                musicCount = item.int("songNum") ?: item.int("song_num") ?: 0,
                source = SourceType.QQMUSIC
            )
        }
    }

    suspend fun searchAlbums(query: String, limit: Int = 8): List<Album> {
        if (query.isBlank()) return emptyList()
        val items = searchRaw(query, type = "album", limit = limit.coerceIn(1, 20))
        return items.mapIndexedNotNull { idx, item ->
            val mid = firstNonBlank(
                item.str("albumMID"),
                item.str("album_mid"),
                item.str("albummid"),
                item.str("mid")
            ) ?: return@mapIndexedNotNull null
            val title = firstNonBlank(
                item.str("albumName"),
                item.str("album_name"),
                item.str("albumname"),
                item.str("name")
            ) ?: return@mapIndexedNotNull null
            val artist = firstNonBlank(
                item.str("singerName"),
                item.str("singer_name"),
                item.str("singer"),
                extractSingerNames(item.arr("singer_list"))
            ) ?: "Unknown Artist"
            val pic = QqTrackIdCodec.albumCoverUrl(mid)
                ?: normalizeHttpsUrl(firstNonBlank(item.str("albumPic"), item.str("pic")))
            Album(
                id = "qq_album_$mid",
                title = title,
                artist = artist,
                coverIndex = idx % 8,
                source = SourceType.QQMUSIC,
                coverUrl = pic,
                publishTimeMs = parsePublishTimeMs(
                    firstNonBlank(item.str("publicTime"), item.str("pub_time"), item.str("publish_date"))
                ),
                trackCount = item.int("song_count") ?: item.int("song_num") ?: item.int("songNum") ?: 0
            )
        }
    }

    suspend fun searchPlaylists(query: String, limit: Int = 8): List<RecommendedPlaylist> {
        if (query.isBlank()) return emptyList()
        val items = searchRaw(query, type = "playlist", limit = limit.coerceIn(1, 20))
        return items.mapIndexedNotNull { idx, item ->
            val id = firstNonBlank(
                item.str("dissid"),
                item.long("dissid")?.toString(),
                item.long("tid")?.toString(),
                item.long("id")?.toString()
            ) ?: return@mapIndexedNotNull null
            val title = firstNonBlank(item.str("dissname"), item.str("title"), item.str("name"))
                ?: return@mapIndexedNotNull null
            val creator = item.obj("creator")?.let {
                firstNonBlank(it.str("name"), it.str("nick"))
            } ?: firstNonBlank(item.str("nickname"), item.str("creator_name")).orEmpty()
            val cover = normalizeHttpsUrl(
                firstNonBlank(item.str("imgurl"), item.str("logo"), item.str("picurl"))
            )
            RecommendedPlaylist(
                id = "qq_pl_$id",
                tag = if (creator.isNotBlank()) creator else "QQ Music",
                caption = title,
                source = SourceType.QQMUSIC,
                coverIndex = idx % 8,
                coverUrl = cover
            )
        }
    }

    private suspend fun searchRaw(query: String, type: String, limit: Int): List<JsonObj> {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/search?keyword=${encode(query)}&type=$type&limit=$limit")
                ?: return emptyList()
            val arr = serverArr(json, "items") ?: return emptyList()
            return arr.items.mapNotNull { it.asObj() }
        }

        val cred = extractAuthCredential(cookie)
        val anonSearchType = when (type) {
            "song" -> 7
            "singer" -> 1
            "album" -> 2
            "playlist" -> 3
            else -> 7
        }
        val listKey = when (type) {
            "song" -> "item_song"
            "singer" -> "singer"
            "album" -> "item_album"
            "playlist" -> "item_songlist"
            else -> "item_song"
        }
        val searchId = "${(1..9).random()}${QqDeviceCrypto.randomDigits(17)}"
        fun buildParam(searchTypeCode: Int) = mapOf(
            "search_id" to searchId,
            "remoteplace" to "search.android.keyboard",
            "query" to query,
            "search_type" to searchTypeCode,
            "num_per_page" to limit,
            "page_num" to 1,
            "highlight" to 0,
            "nqc_flag" to 0,
            "page_id" to 1,
            "grp" to 1
        )
        if (cred != null) {
            val authType = if (type == "song") 0 else anonSearchType
            val authData = callDirectMusicu(
                module = "music.search.SearchCgiService",
                method = "DoSearchForQQMusicLite",
                param = buildParam(authType),
                credential = cred
            )
            val authItems = authData?.obj("body")?.arr(listKey)?.items?.mapNotNull { it.asObj() }.orEmpty()
            if (authItems.isNotEmpty()) {
                return authItems
            }
        }
        val anonData = callLiteAnonymousMusicu(
            module = "music.search.SearchCgiService",
            method = "DoSearchForQQMusicLite",
            param = buildParam(anonSearchType)
        ) ?: return emptyList()
        val arr = anonData.obj("body")?.arr(listKey) ?: return emptyList()
        return arr.items.mapNotNull { it.asObj() }
    }

    // ---------------------------------------------------------------------------------------------
    // Home / Discovery (Daily 30, Radar, Recommend Playlists, Toplists, New Songs)
    // ---------------------------------------------------------------------------------------------

    suspend fun fetchDailySongs(): List<Song> {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return emptyList()
            val json = getServerJson("/user/daily-songs") ?: return emptyList()
            val arr = serverArr(json, "songs") ?: return emptyList()
            return arr.items.mapIndexedNotNull { idx, item -> item.asObj()?.let { parseQqTrack(it, idx) } }
        }
        val cred = extractAuthCredential(cookie) ?: return emptyList()
        val data = callDirectMusicu(
            module = "music.srfDissInfo.aiDissInfo",
            method = "uniform_get_Dissinfo",
            param = mapOf("dirid" to 202, "optype" to 3, "tag" to 1, "userinfo" to 0, "pic_dpi" to 800),
            credential = cred
        ) ?: return emptyList()
        val arr = data.arr("songlist") ?: return emptyList()
        return arr.items.mapIndexedNotNull { idx, item -> item.asObj()?.let { parseQqTrack(it, idx) } }
    }

    suspend fun fetchRadarSongs(page: Int = 1): List<Song> {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/recommend/radar?page=${page.coerceIn(1, 100)}") ?: return emptyList()
            val arr = serverArr(json, "songs") ?: return emptyList()
            return arr.items.mapIndexedNotNull { idx, item -> item.asObj()?.let { parseQqTrack(it, idx) } }
        }
        val cred = extractAuthCredential(cookie)
        val data = callDirectMusicu(
            module = "music.recommend.TrackRelationServer",
            method = "GetRadarSong",
            param = mapOf(
                "Page" to page.coerceIn(1, 100),
                "ReqType" to 0,
                "FavSongs" to emptyList<Any>(),
                "EntranceSongs" to emptyList<Any>()
            ),
            credential = cred
        ) ?: return emptyList()
        val vec = data.arr("VecSongs") ?: return emptyList()
        return vec.items.mapIndexedNotNull { idx, entry ->
            val track = entry.asObj()?.obj("Track") ?: return@mapIndexedNotNull null
            parseQqTrack(track, idx)
        }
    }

    suspend fun fetchNewSongs(area: Int = 5): List<Song> {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/recommend/new-songs?area=$area") ?: return emptyList()
            val arr = serverArr(json, "songs") ?: return emptyList()
            return arr.items.mapIndexedNotNull { idx, item -> item.asObj()?.let { parseQqTrack(it, idx) } }
        }
        val data = callDirectMusicu(
            module = "newsong.NewSongServer",
            method = "get_new_song_info",
            param = mapOf("type" to area),
            credential = null
        ) ?: return emptyList()
        val arr = data.arr("songlist") ?: return emptyList()
        return arr.items.mapIndexedNotNull { idx, item -> item.asObj()?.let { parseQqTrack(it, idx) } }
    }

    suspend fun fetchRecommendPlaylists(limit: Int = 20): List<RecommendedPlaylist> {
        val safeLimit = limit.coerceIn(1, 60)
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/recommend/playlists?limit=$safeLimit") ?: return emptyList()
            val arr = serverArr(json, "playlists") ?: return emptyList()
            return arr.items.mapIndexedNotNull { idx, item ->
                val obj = item.asObj() ?: return@mapIndexedNotNull null
                val tid = obj.long("tid")?.takeIf { it > 0L } ?: return@mapIndexedNotNull null
                val title = obj.str("title").orEmpty()
                if (title.isBlank()) return@mapIndexedNotNull null
                val creatorNick = obj.obj("creator")?.str("nick").orEmpty()
                RecommendedPlaylist(
                    id = "qq_pl_$tid",
                    tag = creatorNick.ifBlank { "QQ Music" },
                    caption = title,
                    source = SourceType.QQMUSIC,
                    coverIndex = idx % 8,
                    coverUrl = normalizeHttpsUrl(obj.str("picurl"))
                )
            }
        }
        val cred = extractAuthCredential(cookie)
        val data = callDirectMusicu(
            module = "music.playlist.PlaylistSquare",
            method = "GetRecommendFeed",
            param = mapOf("From" to 0, "Size" to safeLimit),
            credential = cred
        ) ?: return emptyList()
        val list = data.arr("List") ?: return emptyList()
        return list.items.mapIndexedNotNull { idx, entry ->
            val basic = entry.asObj()?.obj("Playlist")?.obj("basic") ?: return@mapIndexedNotNull null
            val tid = basic.long("tid")?.takeIf { it > 0L } ?: return@mapIndexedNotNull null
            val title = basic.str("title").orEmpty()
            if (title.isBlank()) return@mapIndexedNotNull null
            val cover = normalizeHttpsUrl(
                basic.obj("cover")?.let { c ->
                    firstNonBlank(c.str("default_url"), c.str("big_url"), c.str("medium_url"), c.str("small_url"))
                }
            )
            val creatorNick = basic.obj("creator")?.str("nick").orEmpty()
            RecommendedPlaylist(
                id = "qq_pl_$tid",
                tag = creatorNick.ifBlank { "QQ Music" },
                caption = title,
                source = SourceType.QQMUSIC,
                coverIndex = idx % 8,
                coverUrl = cover
            )
        }
    }

    suspend fun fetchTopLists(): List<RadarPlaylist> {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/recommend/toplists") ?: return emptyList()
            val groups = serverArr(json, "groups") ?: return emptyList()
            val result = ArrayList<RadarPlaylist>()
            groups.items.forEach { groupVal ->
                val toplists = groupVal.asObj()?.arr("toplists") ?: return@forEach
                toplists.items.forEach { itemVal ->
                    val obj = itemVal.asObj() ?: return@forEach
                    val topId = obj.long("id")?.takeIf { it > 0L } ?: return@forEach
                    val title = obj.str("title").orEmpty()
                    if (title.isBlank()) return@forEach
                    val listenNum = obj.long("listenNum") ?: 0L
                    result.add(
                        RadarPlaylist(
                            id = "qq_top_$topId",
                            label = formatChartLabel(title),
                            playCountLabel = formatPlayCount(listenNum),
                            caption = obj.str("intro")?.takeIf { it.isNotBlank() } ?: title,
                            source = SourceType.QQMUSIC,
                            coverIndex = result.size % 8,
                            coverUrl = normalizeHttpsUrl(obj.str("cover"))
                        )
                    )
                }
            }
            return result
        }

        val data = callDirectMusicu(
            module = "musicToplist.ToplistInfoServer",
            method = "GetAll",
            param = emptyMap(),
            credential = null
        ) ?: return emptyList()
        val groups = data.arr("group") ?: return emptyList()
        val result = ArrayList<RadarPlaylist>()
        groups.items.forEach { groupVal ->
            val toplists = groupVal.asObj()?.arr("toplist") ?: return@forEach
            toplists.items.forEach { itemVal ->
                val obj = itemVal.asObj() ?: return@forEach
                val topId = obj.long("topId")?.takeIf { it > 0L } ?: return@forEach
                val title = obj.str("title").orEmpty()
                if (title.isBlank()) return@forEach
                val listenNum = obj.long("listenNum") ?: 0L
                val cover = normalizeHttpsUrl(
                    firstNonBlank(
                        obj.str("headPicUrl"),
                        obj.str("frontPicUrl"),
                        obj.str("musichallPicUrl")
                    )
                )
                result.add(
                    RadarPlaylist(
                        id = "qq_top_$topId",
                        label = formatChartLabel(title),
                        playCountLabel = formatPlayCount(listenNum),
                        caption = obj.str("intro")?.takeIf { it.isNotBlank() } ?: title,
                        source = SourceType.QQMUSIC,
                        coverIndex = result.size % 8,
                        coverUrl = cover
                    )
                )
            }
        }
        return result
    }

    // ---------------------------------------------------------------------------------------------
    // User Playlists & Playlist / Toplist Track Pagination
    // ---------------------------------------------------------------------------------------------

    suspend fun fetchUserPlaylists(): List<SourcePlaylistItem> {
        val rawList: List<JsonObj> = if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return emptyList()
            val collected = ArrayList<JsonObj>()
            var favoriteOffset: Int? = null
            var pages = 0
            while (pages < 15) {
                val path = if (favoriteOffset == null) {
                    "/user/playlist"
                } else {
                    "/user/playlist?favoriteOffset=$favoriteOffset"
                }
                val json = getServerJson(path) ?: break
                val pageItems = (json.arr("playlist") ?: json.obj("data")?.arr("playlist"))
                    ?.items?.mapNotNull { it.asObj() }.orEmpty()
                if (pageItems.isEmpty() && pages > 0) break
                collected.addAll(pageItems)
                val more = json.bool("more") == true || json.obj("data")?.bool("more") == true
                val nextOffset = json.int("nextFavoriteOffset") ?: json.obj("data")?.int("nextFavoriteOffset")
                if (!more || nextOffset == null || nextOffset == favoriteOffset) break
                favoriteOffset = nextOffset
                pages++
            }
            collected
        } else {
            val cred = extractAuthCredential(cookie) ?: return emptyList()
            val createdData = callDirectMusicu(
                module = "music.musicasset.PlaylistBaseRead",
                method = "GetPlaylistByUin",
                param = mapOf("uin" to cred.uin),
                credential = cred
            )
            val created = createdData?.arr("v_playlist")?.items?.mapNotNull { it.asObj() }.orEmpty()

            var encryptUin = cred.encryptUin.ifBlank { resolvedEncryptUins[cred.uin].orEmpty() }
            if (encryptUin.isBlank()) {
                val userData = runCatching {
                    callDirectMusicu(
                        module = "music.UserInfo.userInfoServer",
                        method = "GetLoginUserInfo",
                        param = emptyMap(),
                        credential = cred
                    )
                }.getOrNull()
                val info = userData?.obj("info")
                encryptUin = firstNonBlank(
                    info?.str("euin"),
                    info?.str("encrypt_uin"),
                    info?.str("encryptUin"),
                    userData?.str("encrypt_uin"),
                    userData?.str("encryptUin")
                ).orEmpty()
                if (encryptUin.isNotBlank()) {
                    resolvedEncryptUins[cred.uin] = encryptUin
                }
            }

            val favorites = ArrayList<JsonObj>()
            if (encryptUin.isNotBlank()) {
                var offset = 0
                val seenFavKeys = HashSet<String>()
                while (offset < 1000) {
                    val favData = callDirectMusicu(
                        module = "music.musicasset.PlaylistFavRead",
                        method = "CgiGetPlaylistFavInfo",
                        param = mapOf("uin" to encryptUin, "offset" to offset, "size" to 100),
                        credential = cred
                    ) ?: break
                    val pageItems = favData.arr("v_list")?.items?.mapNotNull { it.asObj() }.orEmpty()
                    if (pageItems.isEmpty()) break
                    var addedNew = 0
                    for (entry in pageItems) {
                        val favKey = firstNonBlank(
                            entry.long("tid")?.takeIf { it > 0L }?.toString(),
                            entry.str("tid")?.takeIf { it.isNotBlank() && it != "0" },
                            entry.long("dissid")?.takeIf { it > 0L }?.toString(),
                            entry.str("dissid")?.takeIf { it.isNotBlank() && it != "0" },
                            entry.int("dirId")?.takeIf { it > 0 }?.let { "dir:$it" }
                        ) ?: ""
                        if (favKey.isEmpty() || seenFavKeys.add(favKey)) {
                            favorites.add(entry)
                            addedNew++
                        }
                    }
                    val hasMore = favData.int("hasmore") == 1 || favData.bool("hasmore") == true
                    if (!hasMore && pageItems.size < 100) break
                    if (addedNew == 0) break
                    offset += pageItems.size
                }
            }
            if (favorites.isEmpty()) {
                favorites.addAll(fetchLegacyFavoritePlaylists(cred))
            }
            created + favorites
        }

        val items = ArrayList<SourcePlaylistItem>()
        val seenIds = HashSet<String>()
        var likedCover: String? = null
        var likedCount = 0

        for (entry in rawList) {
            val dirId = entry.int("dirId") ?: entry.int("dirid") ?: 0
            val title = firstNonBlank(
                entry.str("dirName"),
                entry.str("name"),
                entry.str("dissName"),
                entry.str("title"),
                entry.str("dissname")
            ) ?: if (dirId == 201) "我喜欢" else continue
            val count = entry.int("songNum")
                ?: entry.int("songnum")
                ?: entry.int("song_cnt")
                ?: entry.int("song_num")
                ?: entry.int("total_song_num")
                ?: entry.str("songNum")?.toIntOrNull()
                ?: entry.str("songnum")?.toIntOrNull()
                ?: 0
            val dirType = entry.int("dirType") ?: entry.int("dirtype") ?: 0
            val rawCover = if (dirType == 2 || dirType == 3) {
                // Official playlists (Daily 30, Million Likes) carry the real song/album art in albumPicUrl
                firstNonBlank(
                    entry.str("albumPicUrl"),
                    entry.str("bigpicUrl"),
                    entry.str("picUrl"),
                    entry.str("picurl"),
                    entry.str("coverUrl"),
                    entry.str("logo"),
                    entry.str("dir_pic_url2"),
                    entry.str("pic_url")
                )
            } else {
                firstNonBlank(
                    entry.str("bigpicUrl"),
                    entry.str("picUrl"),
                    entry.str("picurl"),
                    entry.str("coverUrl"),
                    entry.str("logo"),
                    entry.str("albumPicUrl"),
                    entry.str("dir_pic_url2"),
                    entry.str("pic_url")
                )
            }
            val cover = normalizeHttpsUrl(rawCover)
            if (dirId == 201) {
                if (cover != null && (likedCover == null || isPlaceholderLoveCover(likedCover)) &&
                    !isPlaceholderLoveCover(cover)
                ) {
                    likedCover = cover
                } else if (likedCover == null && cover != null) {
                    likedCover = cover
                }
                likedCount = maxOf(likedCount, count)
                continue
            }
            val tid = firstNonBlank(
                entry.long("tid")?.takeIf { it > 0L }?.toString(),
                entry.str("tid")?.takeIf { it.isNotBlank() && it != "0" },
                entry.long("dissid")?.takeIf { it > 0L }?.toString(),
                entry.str("dissid")?.takeIf { it.isNotBlank() && it != "0" }
            )
            val playlistId: String
            val dedupeKey: String
            if (tid != null) {
                playlistId = "qq_pl_$tid"
                dedupeKey = "tid:$tid"
            } else if (dirId > 0) {
                playlistId = "qq_dir_$dirId"
                dedupeKey = "dir:$dirId"
            } else {
                continue
            }
            if (!seenIds.add(dedupeKey)) continue
            val detailText = firstNonBlank(
                entry.str("desc"),
                entry.str("nickname"),
                entry.str("creatorName")
            )?.take(36) ?: "QQ Music playlist"
            items.add(
                SourcePlaylistItem(
                    id = playlistId,
                    title = title,
                    songCount = count,
                    coverIndex = items.size % 8,
                    detail = detailText,
                    coverUrl = cover
                )
            )
        }

        if (likedCount == 0 || likedCover.isNullOrBlank() || isPlaceholderLoveCover(likedCover)) {
            val likedProbe = runCatching { fetchLikedSongsPage(offset = 0, limit = 1) }.getOrNull()
            if (likedProbe != null) {
                if (likedProbe.totalCount != null && likedProbe.totalCount > 0) {
                    likedCount = maxOf(likedCount, likedProbe.totalCount)
                }
                if (likedCover.isNullOrBlank() || isPlaceholderLoveCover(likedCover)) {
                    val firstTrackCover = likedProbe.songs.firstOrNull()?.coverUrl?.takeIf { it.isNotBlank() }
                    if (firstTrackCover != null) {
                        likedCover = firstTrackCover
                    }
                }
            }
        }

        val likedEntry = SourcePlaylistItem(
            id = "qq_liked",
            title = "我喜欢 (QQ Music)",
            songCount = likedCount,
            coverIndex = 0,
            detail = "QQ Music Liked Songs",
            coverUrl = likedCover
        )
        return listOf(likedEntry) + items
    }

    private suspend fun fetchLegacyFavoritePlaylists(cred: QqCredential): List<JsonObj> {
        val collected = ArrayList<JsonObj>()
        val seenTids = HashSet<String>()
        var offset = 0
        while (offset < 1000) {
            val ein = offset + 99
            val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg" +
                "?ct=20&cid=205360956&userid=${encode(cred.uin)}&reqtype=3&sin=$offset&ein=$ein&format=json"
            val resp = runCatching {
                httpClient.get(
                    url,
                    mapOf(
                        "Referer" to "https://y.qq.com/",
                        "Cookie" to buildUpstreamCookieHeader(cred)
                    )
                )
            }.getOrNull() ?: break
            val json = MiniJson.parseOrNull(stripJsonp(resp.body))?.asObj() ?: break
            val data = json.obj("data") ?: break
            val cdlist = data.arr("cdlist")?.items?.mapNotNull { it.asObj() }.orEmpty()
            if (cdlist.isEmpty()) break
            var addedNew = 0
            for (cd in cdlist) {
                val tid = firstNonBlank(
                    cd.long("dissid")?.takeIf { it > 0L }?.toString(),
                    cd.str("dissid")?.takeIf { it.isNotBlank() && it != "0" },
                    cd.long("tid")?.takeIf { it > 0L }?.toString()
                ) ?: continue
                if (seenTids.add(tid)) {
                    collected.add(cd)
                    addedNew++
                }
            }
            val total = data.int("totalcdnum") ?: 0
            if (addedNew == 0 || cdlist.size < 100 || (total > 0 && offset + cdlist.size >= total)) {
                break
            }
            offset += cdlist.size
        }
        return collected
    }

    suspend fun fetchPlaylistTracksPage(
        playlistId: String,
        offset: Int = 0,
        limit: Int = 50
    ): PlaylistTrackPage {
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceIn(1, 100)
        return when {
            playlistId == "qq_liked" -> fetchLikedSongsPage(safeOffset, safeLimit)
            playlistId == "qq_daily" -> {
                if (safeOffset > 0) return PlaylistTrackPage(nextOffset = safeOffset)
                val songs = fetchDailySongs()
                PlaylistTrackPage(songs = songs, totalCount = songs.size, hasMore = false, nextOffset = songs.size)
            }
            playlistId == "qq_radar" -> {
                val page = (safeOffset / 10) + 1
                val songs = fetchRadarSongs(page)
                PlaylistTrackPage(
                    songs = songs,
                    totalCount = null,
                    hasMore = songs.isNotEmpty() && page < 10,
                    nextOffset = safeOffset + songs.size
                )
            }
            playlistId.startsWith("qq_top_") -> {
                val topId = playlistId.removePrefix("qq_top_").toLongOrNull()
                    ?: return PlaylistTrackPage(nextOffset = safeOffset)
                fetchToplistSongsPage(topId, safeOffset, safeLimit)
            }
            playlistId.startsWith("qq_dir_") -> {
                val dirId = playlistId.removePrefix("qq_dir_").toIntOrNull()
                    ?: return PlaylistTrackPage(nextOffset = safeOffset)
                fetchOwnedDirSongsPage(dirId, safeOffset, safeLimit)
            }
            else -> {
                val cleanId = playlistId.removePrefix("qq_pl_")
                fetchSongListDetailPage(cleanId, safeOffset, safeLimit)
            }
        }
    }

    private suspend fun fetchOwnedDirSongsPage(dirId: Int, offset: Int, limit: Int): PlaylistTrackPage {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return PlaylistTrackPage(nextOffset = offset)
            val json = getServerJson("/user/playlist-detail?dirId=$dirId&offset=$offset&limit=$limit")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val container = if (json.arr("songs") != null) json else json.obj("data")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val songs = container.arr("songs")?.items?.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, offset + idx) }
            }.orEmpty()
            val total = container.int("total")
            val more = container.bool("more") == true || (total != null && offset + songs.size < total)
            return PlaylistTrackPage(
                songs = songs,
                totalCount = total,
                hasMore = more && songs.isNotEmpty(),
                nextOffset = offset + songs.size
            )
        }

        val cred = extractAuthCredential(cookie) ?: return PlaylistTrackPage(nextOffset = offset)
        val encUin = cred.encryptUin.ifBlank { resolvedEncryptUins[cred.uin].orEmpty() }
        val data = callDirectMusicu(
            module = "music.srfDissInfo.DissInfo",
            method = "CgiGetDiss",
            param = mapOf(
                "disstid" to 0,
                "dirid" to dirId,
                "tag" to true,
                "song_begin" to offset,
                "song_num" to limit,
                "userinfo" to true,
                "orderlist" to true,
                "enc_host_uin" to encUin
            ),
            credential = cred
        ) ?: return PlaylistTrackPage(nextOffset = offset)
        val songs = data.arr("songlist")?.items?.mapIndexedNotNull { idx, v ->
            v.asObj()?.let { parseQqTrack(it, offset + idx) }
        }.orEmpty()
        val total = data.int("total_song_num")
        val hasMore = (data.int("hasmore") == 1 || data.bool("hasmore") == true) ||
            (total != null && offset + songs.size < total)
        return PlaylistTrackPage(
            songs = songs,
            totalCount = total,
            hasMore = hasMore && songs.isNotEmpty(),
            nextOffset = offset + songs.size
        )
    }

    private suspend fun fetchLikedSongsPage(offset: Int, limit: Int): PlaylistTrackPage {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return PlaylistTrackPage(nextOffset = offset)
            val json = getServerJson("/user/liked-songs?offset=$offset&limit=$limit")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val songs = json.arr("songs")?.items?.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, offset + idx) }
            }.orEmpty()
            val total = json.int("total")
            val more = json.bool("more") == true || (total != null && offset + songs.size < total)
            return PlaylistTrackPage(
                songs = songs,
                totalCount = total,
                hasMore = more && songs.isNotEmpty(),
                nextOffset = offset + songs.size
            )
        }

        val cred = extractAuthCredential(cookie) ?: return PlaylistTrackPage(nextOffset = offset)
        val data = callDirectMusicu(
            module = "music.srfDissInfo.DissInfo",
            method = "CgiGetDiss",
            param = mapOf(
                "disstid" to 0,
                "dirid" to 201,
                "tag" to true,
                "song_begin" to offset,
                "song_num" to limit,
                "userinfo" to true,
                "orderlist" to true,
                "enc_host_uin" to cred.encryptUin
            ),
            credential = cred
        ) ?: return PlaylistTrackPage(nextOffset = offset)
        val songs = data.arr("songlist")?.items?.mapIndexedNotNull { idx, v ->
            v.asObj()?.let { parseQqTrack(it, offset + idx) }
        }.orEmpty()
        val total = data.int("total_song_num")
        val hasMore = (data.int("hasmore") == 1 || data.bool("hasmore") == true) ||
            (total != null && offset + songs.size < total)
        return PlaylistTrackPage(
            songs = songs,
            totalCount = total,
            hasMore = hasMore && songs.isNotEmpty(),
            nextOffset = offset + songs.size
        )
    }

    private suspend fun fetchToplistSongsPage(topId: Long, offset: Int, limit: Int): PlaylistTrackPage {
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/recommend/toplist?id=$topId&offset=$offset&limit=$limit")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val data = if (json.arr("songs") != null) json else json.obj("data")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val songs = data.arr("songs")?.items?.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, offset + idx) }
            }.orEmpty()
            val total = data.int("total")
            val more = data.bool("more") == true || (total != null && offset + songs.size < total)
            return PlaylistTrackPage(
                songs = songs,
                totalCount = total,
                hasMore = more && songs.isNotEmpty(),
                nextOffset = offset + songs.size
            )
        }

        val data = callDirectMusicu(
            module = "musicToplist.ToplistInfoServer",
            method = "GetDetail",
            param = mapOf("topid" to topId, "offset" to offset, "num" to limit, "period" to ""),
            credential = null
        ) ?: return PlaylistTrackPage(nextOffset = offset)
        val songs = data.arr("songInfoList")?.items?.mapIndexedNotNull { idx, v ->
            v.asObj()?.let { parseQqTrack(it, offset + idx) }
        }.orEmpty()
        val total = data.obj("data")?.int("totalNum")
        return PlaylistTrackPage(
            songs = songs,
            totalCount = total,
            hasMore = total != null && offset + songs.size < total && songs.isNotEmpty(),
            nextOffset = offset + songs.size
        )
    }

    private suspend fun fetchSongListDetailPage(
        disstid: String,
        offset: Int,
        limit: Int
    ): PlaylistTrackPage {
        val idNum = disstid.toLongOrNull() ?: return PlaylistTrackPage(nextOffset = offset)
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            // Try authenticated playlist-detail first if signed in and offset > 0 or private list
            if (!extractSessionToken(cookie).isNullOrBlank()) {
                val authJson = runCatching {
                    getServerJson("/user/playlist-detail?tid=$idNum&offset=$offset&limit=$limit")
                }.getOrNull()
                val authData = if (authJson?.arr("songs") != null) authJson else authJson?.obj("data")
                val authSongs = authData?.arr("songs")?.items?.mapIndexedNotNull { idx, v ->
                    v.asObj()?.let { parseQqTrack(it, offset + idx) }
                }
                if (!authSongs.isNullOrEmpty()) {
                    val total = authData.int("total")
                    val more = authData.bool("more") == true || (total != null && offset + authSongs.size < total)
                    return PlaylistTrackPage(
                        songs = authSongs,
                        totalCount = total,
                        hasMore = more,
                        nextOffset = offset + authSongs.size
                    )
                }
            }
            if (offset > 0) return PlaylistTrackPage(nextOffset = offset)
            val json = getServerJson("/getSongListDetail?disstid=$idNum")
                ?: return PlaylistTrackPage(nextOffset = offset)
            val cd0 = json.obj("response")?.arr("cdlist")?.obj(0)
                ?: return PlaylistTrackPage(nextOffset = offset)
            val songs = cd0.arr("songlist")?.items?.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, idx) }
            }.orEmpty()
            val total = cd0.int("total_song_num") ?: cd0.int("songnum") ?: songs.size
            return PlaylistTrackPage(songs = songs, totalCount = total, hasMore = false, nextOffset = songs.size)
        }

        val cred = extractAuthCredential(cookie)
        val encUin = if (cred != null) cred.encryptUin.ifBlank { resolvedEncryptUins[cred.uin].orEmpty() } else ""
        val pageSize = limit.coerceAtLeast(100)
        val data = callDirectMusicu(
            module = "music.srfDissInfo.aiDissInfo",
            method = "uniform_get_Dissinfo",
            param = mapOf(
                "disstid" to idNum,
                "userinfo" to 1,
                "tag" to 1,
                "orderlist" to 1,
                "song_begin" to offset,
                "song_num" to pageSize,
                "onlysonglist" to 0,
                "enc_host_uin" to encUin
            ),
            credential = cred
        )
        val songlist = data?.arr("songlist")
        if (songlist != null && songlist.size > 0) {
            val songs = songlist.items.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, offset + idx) }
            }
            val total = data.int("total_song_num") ?: data.obj("dirinfo")?.int("songnum")
            val hasMore = (data.int("hasmore") == 1 || data.bool("hasmore") == true) ||
                (total != null && offset + songs.size < total)
            return PlaylistTrackPage(
                songs = songs,
                totalCount = total,
                hasMore = hasMore && songs.isNotEmpty(),
                nextOffset = offset + songs.size
            )
        }

        if (cred != null) {
            val authData = callDirectMusicu(
                module = "music.srfDissInfo.DissInfo",
                method = "CgiGetDiss",
                param = mapOf(
                    "disstid" to idNum,
                    "dirid" to 0,
                    "tag" to true,
                    "song_begin" to offset,
                    "song_num" to pageSize,
                    "userinfo" to true,
                    "orderlist" to true,
                    "enc_host_uin" to encUin
                ),
                credential = cred
            )
            val authList = authData?.arr("songlist")
            if (authList != null && authList.size > 0) {
                val songs = authList.items.mapIndexedNotNull { idx, v ->
                    v.asObj()?.let { parseQqTrack(it, offset + idx) }
                }
                val total = authData.int("total_song_num") ?: authData.obj("dirinfo")?.int("songnum")
                val hasMore = (authData.int("hasmore") == 1 || authData.bool("hasmore") == true) ||
                    (total != null && offset + songs.size < total)
                return PlaylistTrackPage(
                    songs = songs,
                    totalCount = total,
                    hasMore = hasMore && songs.isNotEmpty(),
                    nextOffset = offset + songs.size
                )
            }
        }

        if (offset > 0) return PlaylistTrackPage(nextOffset = offset)
        // Legacy CGI fallback for public playlists
        val legacyUrl = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg" +
            "?disstid=$idNum&type=1&json=1&utf8=1&onlysong=0&new_format=1&format=json&outCharset=utf-8"
        val resp = runCatching {
            httpClient.get(legacyUrl, mapOf("Referer" to "https://y.qq.com/"))
        }.getOrNull() ?: return PlaylistTrackPage(nextOffset = offset)
        val legacyJson = MiniJson.parseOrNull(stripJsonp(resp.body))?.asObj()
            ?: return PlaylistTrackPage(nextOffset = offset)
        val cd0 = legacyJson.arr("cdlist")?.obj(0) ?: return PlaylistTrackPage(nextOffset = offset)
        val songs = cd0.arr("songlist")?.items?.mapIndexedNotNull { idx, v ->
            v.asObj()?.let { parseQqTrack(it, idx) }
        }.orEmpty()
        return PlaylistTrackPage(
            songs = songs,
            totalCount = cd0.int("total_song_num") ?: songs.size,
            hasMore = false,
            nextOffset = songs.size
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Artist & Album Details
    // ---------------------------------------------------------------------------------------------

    suspend fun fetchArtistDetail(artistId: String, artistName: String): ArtistDetailResult {
        val mid = resolveSingerMid(artistId, artistName) ?: return ArtistDetailResult()
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val detailJson = runCatching { getServerJson("/singer/detail?mid=${encode(mid)}") }.getOrNull()
            val songsJson = runCatching { getServerJson("/singer/songs?mid=${encode(mid)}&limit=30") }.getOrNull()
            val albumsJson = runCatching { getServerJson("/getSingerAlbum?singermid=${encode(mid)}&limit=30&page=0") }.getOrNull()

            val singerObj = detailJson?.obj("singer") ?: detailJson?.obj("data")?.obj("singer")
            val avatarUrl = QqTrackIdCodec.singerAvatarUrl(mid)
                ?: normalizeHttpsUrl(singerObj?.str("pic"))
            val songs = songsJson?.let { serverArr(it, "songs") }?.items?.mapIndexedNotNull { idx, v ->
                v.asObj()?.let { parseQqTrack(it, idx) }
            }.orEmpty()
            val albumList = albumsJson?.obj("response")?.obj("singer")?.obj("data")?.arr("albumList")
            val albums = parseArtistAlbums(albumList)
            return ArtistDetailResult(songs = songs, avatarUrl = avatarUrl, albums = albums)
        }

        val detailData = callDirectMusicu(
            module = "music.musichallSinger.SingerInfoInter",
            method = "GetSingerDetail",
            param = mapOf("singer_mids" to listOf(mid), "pic" to 1, "group_singer" to 1, "wiki_singer" to 1, "ex_singer" to 1),
            credential = null
        )
        val picObj = detailData?.arr("singer_list")?.obj(0)?.obj("pic")
        val avatarUrl = QqTrackIdCodec.singerAvatarUrl(mid)
            ?: normalizeHttpsUrl(
                firstNonBlank(
                    picObj?.str("pic"),
                    picObj?.str("big_black"),
                    picObj?.str("big_white")
                )
            )

        val songsData = callDirectMusicu(
            module = "musichall.song_list_server",
            method = "GetSingerSongList",
            param = mapOf("singerMid" to mid, "order" to 1, "number" to 30, "begin" to 0),
            credential = null
        )
        val songs = songsData?.arr("songList")?.items?.mapIndexedNotNull { idx, entry ->
            val track = entry.asObj()?.obj("songInfo") ?: return@mapIndexedNotNull null
            parseQqTrack(track, idx)
        }.orEmpty()

        val albumsData = callDirectMusicu(
            module = "music.musichallAlbum.AlbumListServer",
            method = "GetAlbumList",
            param = mapOf("sort" to 5, "singermid" to mid, "begin" to 0, "num" to 30),
            credential = null
        )
        val albums = parseArtistAlbums(albumsData?.arr("albumList"))
        return ArtistDetailResult(songs = songs, avatarUrl = avatarUrl, albums = albums)
    }

    suspend fun fetchArtistAvatar(artistId: String, artistName: String): String? {
        val mid = resolveSingerMid(artistId, artistName) ?: return null
        return QqTrackIdCodec.singerAvatarUrl(mid)
    }

    private suspend fun resolveSingerMid(artistId: String, artistName: String): String? {
        val raw = artistId.removePrefix("qq_artist_").trim()
        if (raw.isNotEmpty() && !raw.all { it.isDigit() }) {
            return raw
        }
        if (artistName.isBlank()) return null
        return searchArtists(artistName, limit = 1).firstOrNull()?.id?.removePrefix("qq_artist_")
    }

    private fun parseArtistAlbums(albumArr: com.oriole.app.backend.net.JsonArr?): List<Album> {
        if (albumArr == null) return emptyList()
        return albumArr.items.mapIndexedNotNull { idx, entry ->
            val obj = entry.asObj() ?: return@mapIndexedNotNull null
            val albumMid = firstNonBlank(obj.str("albumMid"), obj.str("album_mid"), obj.str("mid"))
                ?: return@mapIndexedNotNull null
            val title = firstNonBlank(obj.str("albumName"), obj.str("album_name"), obj.str("name"))
                ?: return@mapIndexedNotNull null
            val artist = firstNonBlank(obj.str("singerName"), obj.str("singer_name")) ?: ""
            Album(
                id = "qq_album_$albumMid",
                title = title,
                artist = artist,
                coverIndex = idx % 8,
                source = SourceType.QQMUSIC,
                coverUrl = QqTrackIdCodec.albumCoverUrl(albumMid),
                publishTimeMs = parsePublishTimeMs(obj.str("publishDate") ?: obj.str("pubTime")),
                trackCount = obj.int("totalNum") ?: obj.int("songNum") ?: 0,
                albumType = obj.str("albumType").orEmpty()
            )
        }
    }

    suspend fun fetchAlbumDetail(albumId: String, albumTitle: String): AlbumDetailResult {
        val mid = albumId.removePrefix("qq_album_").trim()
        val resolvedMid = if (mid.isNotEmpty()) {
            mid
        } else {
            searchAlbums(albumTitle, limit = 1).firstOrNull()?.id?.removePrefix("qq_album_")
                ?: return AlbumDetailResult()
        }
        val coverUrl = QqTrackIdCodec.albumCoverUrl(resolvedMid)
        val root = if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            getServerJson("/getAlbumInfo?albummid=${encode(resolvedMid)}")?.obj("response")
        } else {
            val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_info_cp.fcg" +
                "?albummid=${encode(resolvedMid)}&format=json&outCharset=utf-8"
            val resp = runCatching {
                httpClient.get(url, mapOf("Referer" to "https://y.qq.com/"))
            }.getOrNull()
            resp?.body?.let { MiniJson.parseOrNull(stripJsonp(it))?.asObj() }
        } ?: return AlbumDetailResult(coverUrl = coverUrl)

        val list = root.obj("data")?.arr("list") ?: return AlbumDetailResult(coverUrl = coverUrl)
        val songs = list.items.mapIndexedNotNull { idx, v ->
            v.asObj()?.let { parseQqTrack(it, idx) }
        }
        return AlbumDetailResult(songs = songs, coverUrl = coverUrl)
    }

    // ---------------------------------------------------------------------------------------------
    // Playback Stream Resolution
    // ---------------------------------------------------------------------------------------------

    suspend fun fetchSongUrl(
        remoteId: String,
        quality: QualityPreference,
        excludedLevels: Set<String> = emptySet()
    ): StreamSource? {
        val decoded = QqTrackIdCodec.decode(remoteId) ?: return null
        val songMid = decoded.songMid
        var mediaMid = decoded.mediaMid

        val preferredOrder = when (quality) {
            QualityPreference.HI_RES, QualityPreference.FLAC -> listOf("flac", "320", "128", "m4a")
            QualityPreference.AUTO -> listOf("320", "128", "m4a")
        }.filterNot { it in excludedLevels }
        if (preferredOrder.isEmpty()) return null

        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            return fetchSongUrlFromServer(songMid, mediaMid, preferredOrder)
        }

        val cred = extractAuthCredential(cookie)
        var cachedTrackInfo: JsonObj? = null
        if (cred != null) {
            if (mediaMid.isBlank()) {
                cachedTrackInfo = fetchDirectSongDetail(songMid, cred)
                mediaMid = cachedTrackInfo?.obj("file")?.str("media_mid").orEmpty()
            }
            val effectiveMediaMid = mediaMid.ifBlank { songMid }
            val guid = UUID.randomUUID().toString().replace("-", "")
            for (level in preferredOrder) {
                val fileSpec = FILE_SPECS[level] ?: continue
                val filename = "${fileSpec.prefix}$songMid$effectiveMediaMid${fileSpec.ext}"

                // Primary: Android client vkey
                val primaryData = callDirectMusicu(
                    module = "music.vkey.GetVkey",
                    method = "UrlGetVkey",
                    param = mapOf(
                        "filename" to listOf(filename),
                        "guid" to guid,
                        "songmid" to listOf(songMid),
                        "songtype" to listOf(0),
                        "uin" to cred.uin,
                        "ctx" to 0
                    ),
                    credential = cred
                )
                val primaryResult = extractPlayableFromVkeyData(primaryData, songMid, fileSpec, level)
                if (primaryResult != null) {
                    if (!primaryResult.isPreviewOnly) return primaryResult
                    val info = cachedTrackInfo ?: fetchDirectSongDetail(songMid, cred).also { cachedTrackInfo = it }
                    val reason = classifyPlaybackFailure(info).takeIf {
                        it != StreamFailureReason.NONE && it != StreamFailureReason.UNKNOWN
                    } ?: StreamFailureReason.REQUIRES_VIP
                    return primaryResult.copy(failureReason = reason)
                }

                // Fallback on 104003 (or empty purl with auth): Official Web Player profile (`playbackFallback.ts`)
                val firstEntry = primaryData?.arr("midurlinfo")?.obj(0)
                val entryResult = firstEntry?.int("result")
                if (entryResult == 104003 || firstEntry?.str("purl").isNullOrBlank()) {
                    val webData = callWebPlayerMusicu(
                        module = "music.vkey.GetVkey",
                        method = "UrlGetVkey",
                        param = mapOf(
                            "filename" to listOf(filename),
                            "guid" to guid,
                            "songmid" to listOf(songMid),
                            "songtype" to listOf(0),
                            "uin" to cred.uin,
                            "loginflag" to 1,
                            "platform" to "20"
                        ),
                        credential = cred
                    )
                    val webResult = extractPlayableFromVkeyData(webData, songMid, fileSpec, level)
                    if (webResult != null) {
                        if (!webResult.isPreviewOnly) return webResult
                        val info = cachedTrackInfo ?: fetchDirectSongDetail(songMid, cred).also { cachedTrackInfo = it }
                        val reason = classifyPlaybackFailure(info).takeIf {
                            it != StreamFailureReason.NONE && it != StreamFailureReason.UNKNOWN
                        } ?: StreamFailureReason.REQUIRES_VIP
                        return webResult.copy(failureReason = reason)
                    }
                }
            }
            val trackInfo = cachedTrackInfo ?: fetchDirectSongDetail(songMid, cred)
            val reason = classifyPlaybackFailure(trackInfo)
            return StreamSource(
                url = "",
                bitrate = 0,
                quality = AudioQuality.HQ,
                format = "",
                level = "",
                isPreviewOnly = false,
                failureReason = reason
            )
        }

        // Anonymous Direct mode: legacy CgiGetVkey supports 128 / m4a
        val anonOrder = preferredOrder.filter { it == "128" || it == "m4a" }.ifEmpty { listOf("128") }
        val effectiveMediaMid = mediaMid.ifBlank { songMid }
        for (level in anonOrder) {
            val fileSpec = FILE_SPECS[level] ?: continue
            val filename = "${fileSpec.prefix}$songMid$effectiveMediaMid${fileSpec.ext}"
            val payload = QqDeviceCrypto.mapToJson(
                mapOf(
                    "req_0" to mapOf(
                        "module" to "vkey.GetVkeyServer",
                        "method" to "CgiGetVkey",
                        "param" to mapOf(
                            "filename" to listOf(filename),
                            "guid" to "1429839143",
                            "songmid" to listOf(songMid),
                            "songtype" to listOf(0),
                            "uin" to "0",
                            "loginflag" to 1,
                            "platform" to "20"
                        )
                    ),
                    "loginUin" to "0",
                    "comm" to mapOf("uin" to "0", "format" to "json", "ct" to 24, "cv" to 0)
                )
            )
            val resp = runCatching {
                httpClient.postJson(
                    MUSICU_URL,
                    payload,
                    mapOf("Referer" to "https://y.qq.com/")
                )
            }.getOrNull() ?: continue
            val data = extractMusicuData(resp.body) ?: continue
            val source = extractPlayableFromVkeyData(data, songMid, fileSpec, level)
            if (source != null) {
                if (!source.isPreviewOnly) return source
                val info = cachedTrackInfo ?: fetchDirectSongDetail(songMid, null).also { cachedTrackInfo = it }
                val reason = classifyPlaybackFailure(info).takeIf {
                    it != StreamFailureReason.NONE && it != StreamFailureReason.UNKNOWN
                } ?: StreamFailureReason.REQUIRES_VIP
                return source.copy(failureReason = reason)
            }
        }
        val anonTrackInfo = cachedTrackInfo ?: fetchDirectSongDetail(songMid, null)
        return StreamSource(
            url = "",
            bitrate = 0,
            quality = AudioQuality.HQ,
            format = "",
            level = "",
            isPreviewOnly = false,
            failureReason = classifyPlaybackFailure(anonTrackInfo)
        )
    }

    private suspend fun fetchSongUrlFromServer(
        songMid: String,
        mediaMid: String,
        preferredOrder: List<String>
    ): StreamSource? {
        var lastRestriction: JsonObj? = null
        for (level in preferredOrder) {
            val fileSpec = FILE_SPECS[level] ?: continue
            val query = buildString {
                append("/getMusicPlay?songmid=").append(encode(songMid))
                append("&quality=").append(encode(level))
                if (mediaMid.isNotBlank()) append("&mediaId=").append(encode(mediaMid))
            }
            val json = getServerJson(query) ?: continue
            val dataObj = json.obj("data") ?: json
            val entry = dataObj.obj("playUrl")?.obj(songMid)
                ?: json.obj("playUrl")?.obj(songMid)
                ?: continue
            val restriction = entry.obj("restriction") ?: entry.obj("playbackRestriction")
            if (restriction != null) {
                lastRestriction = restriction
            }
            val rawUrl = entry.str("url").orEmpty().trim()
            if (rawUrl.isEmpty()) continue
            val isPreview = entry.bool("preview") == true || rawUrl.contains("/RS02")
            val previewReason = if (isPreview) {
                classifyPlaybackFailure(null, restriction).let {
                    if (it == StreamFailureReason.UNKNOWN || it == StreamFailureReason.NONE) {
                        StreamFailureReason.REQUIRES_VIP
                    } else {
                        it
                    }
                }
            } else {
                StreamFailureReason.NONE
            }
            return StreamSource(
                url = rawUrl,
                bitrate = fileSpec.bitrate,
                quality = if (isPreview) AudioQuality.HQ else fileSpec.audioQuality,
                format = fileSpec.format,
                level = level,
                headers = mapOf("Referer" to "https://y.qq.com/"),
                isPreviewOnly = isPreview,
                failureReason = previewReason
            )
        }
        var reason = classifyPlaybackFailure(null, lastRestriction)
        if (reason == StreamFailureReason.UNKNOWN) {
            val songInfoJson = runCatching { getServerJson("/getSongInfo?songmid=${encode(songMid)}") }.getOrNull()
            val trackInfo = songInfoJson?.obj("response")?.obj("songinfo")?.obj("data")?.obj("track_info")
                ?: songInfoJson?.obj("data")?.obj("track_info")
            if (trackInfo != null) {
                reason = classifyPlaybackFailure(trackInfo, lastRestriction)
            }
        }
        return StreamSource(
            url = "",
            bitrate = 0,
            quality = AudioQuality.HQ,
            format = "",
            level = "",
            isPreviewOnly = false,
            failureReason = reason
        )
    }

    internal fun classifyPlaybackFailure(
        trackInfo: JsonObj?,
        serverRestriction: JsonObj? = null
    ): StreamFailureReason {
        if (serverRestriction != null) {
            val key = serverRestriction.str("key").orEmpty()
            val hintKey = serverRestriction.obj("hint")?.str("key").orEmpty()
            when {
                key == "region_restricted" || hintKey == "playback.maybe-region-restricted" ->
                    return StreamFailureReason.REGION_RESTRICTED
                key == "taken_down" || hintKey == "playback.maybe-taken-down" ->
                    return StreamFailureReason.NO_COPYRIGHT
                key in MEMBERSHIP_RESTRICTION_KEYS || hintKey in MEMBERSHIP_HINT_KEYS ->
                    return StreamFailureReason.REQUIRES_VIP
            }
        }
        if (trackInfo == null) return StreamFailureReason.UNKNOWN
        val action = trackInfo.obj("action")
        val pay = trackInfo.obj("pay")
        val switchVal = action?.long("switch")
        val msgId = action?.int("msgid") ?: 0
        val alert = action?.int("alert") ?: 0
        val payPlay = pay?.int("pay_play") ?: 0
        val payMonth = pay?.int("pay_month") ?: 0
        val priceAlbum = pay?.int("price_album") ?: 0
        val priceTrack = pay?.int("price_track") ?: 0
        val tuple = if (switchVal != null) "$switchVal/$msgId/$alert/$payPlay" else ""

        if (tuple in REGION_TUPLES || msgId == 23 || alert == 35) {
            return StreamFailureReason.REGION_RESTRICTED
        }
        if (switchVal != null && ((switchVal and 0x8000000L) != 0L || switchVal == 0L || (switchVal and 1L) == 0L)) {
            return StreamFailureReason.NO_COPYRIGHT
        }
        if (payPlay == 1 ||
            payMonth == 1 ||
            priceAlbum > 0 ||
            priceTrack > 0 ||
            tuple in MEMBERSHIP_TUPLES ||
            msgId == 13 ||
            alert == 21 ||
            alert == 41
        ) {
            return StreamFailureReason.REQUIRES_VIP
        }
        return StreamFailureReason.UNKNOWN
    }

    private fun extractPlayableFromVkeyData(
        data: JsonObj?,
        songMid: String,
        fileSpec: FileSpec,
        level: String
    ): StreamSource? {
        if (data == null) return null
        val entries = data.arr("midurlinfo") ?: return null
        var purl = ""
        for (item in entries.items) {
            val obj = item.asObj() ?: continue
            if (obj.str("songmid") == songMid) {
                purl = obj.str("purl").orEmpty().trim()
                break
            }
        }
        if (purl.isEmpty()) {
            purl = entries.obj(0)?.str("purl").orEmpty().trim()
        }
        if (purl.isEmpty()) return null

        val sipList = data.arr("sip")?.items?.mapNotNull { it.asStr()?.takeIf { s -> s.isNotBlank() } }.orEmpty()
        val domain = sipList.firstOrNull { !it.startsWith("http://ws") }
            ?: sipList.firstOrNull()
            ?: PREFERRED_STREAM_DOMAIN
        val normalizedDomain = if (domain.endsWith('/')) domain else "$domain/"
        val isPreview = purl.startsWith("RS02")
        return StreamSource(
            url = "$normalizedDomain$purl",
            bitrate = fileSpec.bitrate,
            quality = if (isPreview) AudioQuality.HQ else fileSpec.audioQuality,
            format = fileSpec.format,
            level = level,
            headers = mapOf("Referer" to "https://y.qq.com/"),
            isPreviewOnly = isPreview
        )
    }

    private suspend fun fetchDirectSongDetail(songMid: String, cred: QqCredential?): JsonObj? {
        val data = callDirectMusicu(
            module = "music.pf_song_detail_svr",
            method = "get_song_detail_yqq",
            param = mapOf("song_type" to 0, "song_mid" to songMid),
            credential = cred
        )
        return data?.obj("track_info")
    }

    // ---------------------------------------------------------------------------------------------
    // Lyrics (Base64 LRC + Translation Supplement)
    // ---------------------------------------------------------------------------------------------

    suspend fun fetchLyrics(remoteId: String): ParsedLyrics {
        val songMid = QqTrackIdCodec.decode(remoteId)?.songMid ?: return ParsedLyrics(emptyList(), isWordByWord = false)
        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            val json = getServerJson("/getLyric?songmid=${encode(songMid)}&trans=1")
                ?: return ParsedLyrics(emptyList(), isWordByWord = false)
            val responseObj = json.obj("response") ?: return ParsedLyrics(emptyList(), isWordByWord = false)
            val rawLyric = decodeMaybeBase64Lrc(responseObj.str("lyric"))
            val rawTrans = decodeMaybeBase64Lrc(responseObj.str("trans"))
            return LyricsParser.parse(
                lrc = rawLyric?.let(QqTrackIdCodec::unescapeHtmlEntities),
                tlyric = rawTrans?.let(QqTrackIdCodec::unescapeHtmlEntities)
            )
        }

        val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
            "?songmid=${encode(songMid)}&format=json&outCharset=utf-8&pcachetime=${System.currentTimeMillis()}"
        val resp = runCatching {
            httpClient.get(url, mapOf("Referer" to "https://y.qq.com/"))
        }.getOrNull() ?: return ParsedLyrics(emptyList(), isWordByWord = false)

        val json = MiniJson.parseOrNull(stripJsonp(resp.body))?.asObj()
            ?: return ParsedLyrics(emptyList(), isWordByWord = false)
        val lyric = decodeBase64Utf8(json.str("lyric"))?.let(QqTrackIdCodec::unescapeHtmlEntities)
        var trans = decodeBase64Utf8(json.str("trans"))?.let(QqTrackIdCodec::unescapeHtmlEntities)

        if (trans.isNullOrBlank()) {
            trans = fetchPlayLyricTranslation(songMid)?.let(QqTrackIdCodec::unescapeHtmlEntities)
        }
        return LyricsParser.parse(lrc = lyric, tlyric = trans)
    }

    private suspend fun fetchPlayLyricTranslation(songMid: String): String? {
        val data = callLiteAnonymousMusicu(
            module = "music.musichallSong.PlayLyricInfo",
            method = "GetPlayLyricInfo",
            param = mapOf(
                "songMID" to songMid,
                "songName" to "",
                "singerName" to "",
                "albumName" to "",
                "interval" to 0,
                "crypt" to 0,
                "ct" to 19,
                "cv" to 2111,
                "lrc_t" to 0,
                "qrc" to 0,
                "qrc_t" to 0,
                "roma" to 0,
                "roma_t" to 0,
                "trans" to 1,
                "trans_t" to 0,
                "type" to 0
            )
        ) ?: return null
        val transB64 = data.str("trans")?.takeIf { it.isNotBlank() } ?: return null
        val decoded = decodeBase64Utf8(transB64) ?: return null
        return decoded.takeIf { LRC_TIME_TAG_REGEX.containsMatchIn(it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Like / Unlike Song
    // ---------------------------------------------------------------------------------------------

    suspend fun setSongLiked(remoteId: String, liked: Boolean): Boolean {
        val decoded = QqTrackIdCodec.decode(remoteId) ?: return false
        val songMid = decoded.songMid
        var songId = decoded.songId
        if (songId <= 0L) {
            val cred = extractAuthCredential(cookie)
            val detail = fetchDirectSongDetail(songMid, cred)
            songId = detail?.long("id") ?: 0L
        }
        if (songId <= 0L) return false

        if (connectionMode == QqMusicConnectionMode.CUSTOM_SERVER) {
            if (extractSessionToken(cookie).isNullOrBlank()) return false
            val body = """{"song":{"id":$songId,"mid":"${QqDeviceCrypto.escapeJson(songMid)}","type":0},"liked":$liked}"""
            val resp = runCatching {
                httpClient.postJson(buildServerUrl("/user/song/like"), body, serverHeaders())
            }.getOrNull() ?: return false
            val json = MiniJson.parseOrNull(resp.body)?.asObj() ?: return false
            return (json.int("code") ?: -1) == 200
        }

        val cred = extractAuthCredential(cookie) ?: return false
        val method = if (liked) "AddSonglist" else "DelSonglist"
        val data = callDirectMusicu(
            module = "music.musicasset.PlaylistDetailWrite",
            method = method,
            param = mapOf(
                "dirId" to 201,
                "v_songInfo" to listOf(mapOf("songId" to songId, "songType" to 0))
            ),
            credential = cred
        ) ?: return false
        return (data.int("retCode") ?: -1) == 0
    }

    // ---------------------------------------------------------------------------------------------
    // Track JSON Parser (handles both musicu track_info & legacy CGI shapes)
    // ---------------------------------------------------------------------------------------------

    fun parseQqTrack(item: JsonObj, index: Int): Song? {
        val songMid = firstNonBlank(item.str("mid"), item.str("songmid")) ?: return null
        val title = firstNonBlank(item.str("title"), item.str("name"), item.str("songname"))
            ?: return null
        val songId = item.long("id") ?: item.long("songid") ?: 0L

        val fileObj = item.obj("file")
        val mediaMid = firstNonBlank(
            fileObj?.str("media_mid"),
            item.str("strMediaMid")
        ).orEmpty()

        val albumObj = item.obj("album")
        val albumMid = firstNonBlank(albumObj?.str("mid"), item.str("albummid"))
        val albumName = firstNonBlank(albumObj?.str("name"), item.str("albumname")) ?: "QQ Music"

        val singerRefs = ArrayList<ArtistRef>()
        val singerArr = item.arr("singer")
        if (singerArr != null) {
            for (s in singerArr.items) {
                val sObj = s.asObj() ?: continue
                val sName = sObj.str("name")?.trim().orEmpty()
                if (sName.isEmpty()) continue
                val sMid = sObj.str("mid")?.trim().orEmpty()
                singerRefs.add(
                    ArtistRef(
                        id = if (sMid.isNotEmpty()) "qq_artist_$sMid" else "",
                        name = sName,
                        avatarUrl = QqTrackIdCodec.singerAvatarUrl(sMid)
                    )
                )
            }
        }
        val artistText = singerRefs.joinToString(" / ") { it.name }
            .ifBlank { item.str("singerName").orEmpty().ifBlank { "Unknown Artist" } }

        val durationSec = (item.int("interval") ?: 0).coerceAtLeast(0)
        val sizeFlac = fileObj?.long("size_flac") ?: item.long("sizeflac") ?: 0L
        val quality = if (sizeFlac > 0L) AudioQuality.FLAC else AudioQuality.HQ

        return Song(
            id = "qq_$songMid",
            title = title,
            artist = artistText,
            album = albumName,
            durationSec = durationSec,
            source = SourceType.QQMUSIC,
            quality = quality,
            coverIndex = index % 8,
            remoteId = QqTrackIdCodec.encode(songMid, mediaMid, songId),
            coverUrl = QqTrackIdCodec.albumCoverUrl(albumMid),
            artistId = singerRefs.firstOrNull()?.id?.takeIf { it.isNotBlank() },
            albumId = albumMid?.let { "qq_album_$it" },
            artists = singerRefs
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Transport Helpers
    // ---------------------------------------------------------------------------------------------

    private suspend fun getServerJson(pathWithQuery: String): JsonObj? {
        val url = buildServerUrl(pathWithQuery)
        val resp = runCatching { httpClient.get(url, serverHeaders()) }.getOrNull() ?: return null
        if (resp.code !in 200..299) {
            lastError = "QQ Music server HTTP ${resp.code}"
            AppLogger.w(TAG, "Server request failed ($url): HTTP ${resp.code}")
            return null
        }
        return MiniJson.parseOrNull(resp.body)?.asObj()
    }

    private suspend fun callDirectMusicu(
        module: String,
        method: String,
        param: Map<String, Any?>,
        credential: QqCredential?,
        commOverrides: Map<String, Any> = emptyMap()
    ): JsonObj? {
        val commJson = if (credential != null) {
            QqDeviceCrypto.buildAndroidCommJson(
                device = device,
                uin = credential.uin,
                musickey = credential.musickey,
                loginType = credential.loginType,
                overrides = commOverrides
            )
        } else {
            QqDeviceCrypto.WEB_ANONYMOUS_COMM_JSON
        }
        val reqJson = QqDeviceCrypto.mapToJson(
            mapOf("module" to module, "method" to method, "param" to param)
        )
        val body = """{"comm":$commJson,"req_0":$reqJson}"""
        val headers = if (credential != null) {
            mapOf(
                "User-Agent" to QqDeviceCrypto.androidUserAgent(device.osRelease),
                "Cookie" to buildUpstreamCookieHeader(credential)
            )
        } else {
            mapOf("Referer" to "https://y.qq.com/")
        }
        val resp = runCatching { httpClient.postJson(MUSICU_URL, body, headers) }.getOrNull() ?: return null
        if (resp.code !in 200..299) return null
        return extractMusicuData(resp.body)
    }

    private suspend fun callLiteAnonymousMusicu(
        module: String,
        method: String,
        param: Map<String, Any?>
    ): JsonObj? {
        val reqJson = QqDeviceCrypto.mapToJson(
            mapOf("module" to module, "method" to method, "param" to param)
        )
        val body = """{"comm":${QqDeviceCrypto.LITE_ANONYMOUS_COMM_JSON},"req_0":$reqJson}"""
        val resp = runCatching {
            httpClient.postJson(MUSICU_URL, body, QqDeviceCrypto.LITE_ANONYMOUS_HEADERS)
        }.getOrNull() ?: return null
        if (resp.code !in 200..299) return null
        return extractMusicuData(resp.body)
    }

    private suspend fun callWebPlayerMusicu(
        module: String,
        method: String,
        param: Map<String, Any?>,
        credential: QqCredential
    ): JsonObj? {
        val commJson = QqDeviceCrypto.buildWebPlayerCommJson(credential.uin, credential.musickey)
        val reqJson = QqDeviceCrypto.mapToJson(
            mapOf("module" to module, "method" to method, "param" to param)
        )
        val body = """{"comm":$commJson,"req_0":$reqJson}"""
        val headers = QqDeviceCrypto.WEB_PLAYER_HEADERS + mapOf(
            "Cookie" to buildUpstreamCookieHeader(credential)
        )
        val resp = runCatching { httpClient.postJson(MUSICU_URL, body, headers) }.getOrNull() ?: return null
        if (resp.code !in 200..299) return null
        return extractMusicuData(resp.body)
    }

    private fun extractMusicuData(rawBody: String): JsonObj? {
        val root = MiniJson.parseOrNull(rawBody)?.asObj() ?: return null
        if ((root.int("code") ?: -1) != 0) return null
        val req0 = root.obj("req_0") ?: return null
        if ((req0.int("code") ?: -1) != 0) return null
        return req0.obj("data")
    }

    private fun serverHeaders(): Map<String, String> {
        val token = extractSessionToken(cookie)
        return if (!token.isNullOrBlank()) mapOf("X-QQ-Session" to token) else emptyMap()
    }

    private fun buildServerUrl(pathWithQuery: String): String {
        val cleanPath = if (pathWithQuery.startsWith('/')) pathWithQuery else "/$pathWithQuery"
        return "$baseUrl$cleanPath"
    }

    private fun parseCredentialFromJson(data: JsonObj, defaultLoginType: Int): QqCredential? {
        val strId = data.str("str_musicid")?.trim()?.takeIf { it.isNotBlank() && it != "0" }
        val numId = data.long("musicid")?.takeIf { it > 0L }?.toString()
            ?: data.str("musicid")?.trim()?.takeIf { it.isNotBlank() && it != "0" }
        val uin = strId ?: numId ?: return null
        val musickey = data.str("musickey")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return QqCredential(
            uin = uin,
            musickey = musickey,
            loginType = data.int("loginType") ?: defaultLoginType,
            encryptUin = data.str("encryptUin").orEmpty(),
            openid = data.str("openid").orEmpty(),
            unionid = data.str("unionid").orEmpty(),
            refreshToken = data.str("refresh_token").orEmpty(),
            refreshKey = data.str("refresh_key").orEmpty(),
            nickname = firstNonBlank(data.str("nick"), data.str("nickname")).orEmpty(),
            avatarUrl = firstNonBlank(data.str("logo"), data.str("avatarUrl")).orEmpty()
        )
    }

    private data class FileSpec(
        val prefix: String,
        val ext: String,
        val bitrate: Int,
        val audioQuality: AudioQuality,
        val format: String
    )

    companion object {
        private const val TAG = "QqMusicApiClient"
        const val DEFAULT_BASE_URL = "http://192.168.1.100:3200"
        const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val PREFERRED_STREAM_DOMAIN = "http://sjy6.stream.qqmusic.qq.com/"
        private const val PTLOGIN_APP_ID = "716027609"
        private const val CONNECT_CLIENT_ID = "100497308"
        private const val LOGIN_JUMP_URL = "https://graph.qq.com/oauth2.0/login_jump"
        private const val WECHAT_APP_ID = "wx48db31d50e334801"

        private val WECHAT_UUID_REGEX = Regex("""uuid=(.+?)"""")
        private val WECHAT_STATUS_REGEX = Regex("""window\.wx_errcode=(\d+);window\.wx_code='([^']*)'""")
        private val LRC_TIME_TAG_REGEX = Regex("""\[\d{1,3}:\d{2}""")

        private val REGION_TUPLES = setOf("1/23/0/0", "769/0/35/0", "769/0/35/1")
        private val MEMBERSHIP_TUPLES = setOf("16897793/13/21/1", "16897793/13/41/1", "16881409/13/41/1")
        private val MEMBERSHIP_RESTRICTION_KEYS = setOf("membership_required", "purchase_required", "entitlement_required")
        private val MEMBERSHIP_HINT_KEYS = setOf("playback.maybe-membership", "playback.maybe-music-pack")

        private fun serverArr(json: JsonObj, key: String): com.oriole.app.backend.net.JsonArr? =
            json.arr(key) ?: json.obj("data")?.arr(key)

        private fun normalizeHttpsUrl(url: String?): String? {
            val trimmed = url?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
                else -> trimmed
            }
        }

        private fun isPlaceholderLoveCover(url: String?): Boolean {
            if (url.isNullOrBlank()) return true
            val lower = url.lowercase()
            return "cover_love" in lower || "default_pic" in lower
        }

        private val FILE_SPECS = mapOf(
            "flac" to FileSpec("F000", ".flac", 960_000, AudioQuality.FLAC, "FLAC"),
            "320" to FileSpec("M800", ".mp3", 320_000, AudioQuality.HQ, "MP3"),
            "128" to FileSpec("M500", ".mp3", 128_000, AudioQuality.HQ, "MP3"),
            "m4a" to FileSpec("C400", ".m4a", 96_000, AudioQuality.HQ, "M4A")
        )

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }

        fun extractSessionToken(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (!trimmed.contains('=') && !trimmed.contains(';')) {
                return trimmed
            }
            val map = parseCookiePairs(trimmed)
            return map["qqmusic_session"]?.takeIf { it.isNotBlank() }
        }

        fun extractAuthCredential(rawCookie: String): QqCredential? {
            if (rawCookie.isBlank()) return null
            val pairs = parseCookiePairs(rawCookie)
            val uin = firstNonBlank(pairs["uin"], pairs["qqmusic_uin"], pairs["str_musicid"]) ?: return null
            val key = firstNonBlank(pairs["qm_keyst"], pairs["qqmusic_key"], pairs["musickey"]) ?: return null
            val loginType = pairs["tmeLoginType"]?.toIntOrNull()
                ?: pairs["loginType"]?.toIntOrNull()
                ?: if (uin.length >= 16) 1 else 2
            return QqCredential(
                uin = uin,
                musickey = key,
                loginType = loginType,
                encryptUin = pairs["encryptUin"].orEmpty(),
                openid = pairs["openid"].orEmpty(),
                unionid = pairs["unionid"].orEmpty(),
                refreshToken = pairs["refresh_token"].orEmpty(),
                refreshKey = pairs["refresh_key"].orEmpty(),
                nickname = pairs["nick"].orEmpty(),
                avatarUrl = pairs["logo"].orEmpty()
            )
        }

        fun hasValidAuth(cookie: String, mode: QqMusicConnectionMode): Boolean = when (mode) {
            QqMusicConnectionMode.DIRECT -> extractAuthCredential(cookie) != null
            QqMusicConnectionMode.CUSTOM_SERVER -> !extractSessionToken(cookie).isNullOrBlank()
        }

        fun buildCredentialCookie(cred: QqCredential): String = buildList {
            add("uin=${cred.uin}")
            add("qqmusic_uin=${cred.uin}")
            add("qm_keyst=${cred.musickey}")
            add("qqmusic_key=${cred.musickey}")
            add("tmeLoginType=${cred.loginType}")
            if (cred.encryptUin.isNotBlank()) add("encryptUin=${cred.encryptUin}")
            if (cred.openid.isNotBlank()) add("openid=${cred.openid}")
            if (cred.unionid.isNotBlank()) add("unionid=${cred.unionid}")
            if (cred.refreshToken.isNotBlank()) add("refresh_token=${cred.refreshToken}")
            if (cred.refreshKey.isNotBlank()) add("refresh_key=${cred.refreshKey}")
            if (cred.nickname.isNotBlank()) add("nick=${cred.nickname}")
            if (cred.avatarUrl.isNotBlank()) add("logo=${cred.avatarUrl}")
        }.joinToString("; ")

        private fun buildUpstreamCookieHeader(cred: QqCredential): String =
            "uin=${cred.uin}; qqmusic_uin=${cred.uin}; qm_keyst=${cred.musickey}; qqmusic_key=${cred.musickey}"

        private fun parseCookiePairs(raw: String): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            raw.split(';').forEach { segment ->
                val idx = segment.indexOf('=')
                if (idx > 0) {
                    val k = segment.substring(0, idx).trim()
                    val v = segment.substring(idx + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        map[k] = v
                    }
                }
            }
            return map
        }

        private fun extractCookieValue(setCookies: List<String>, name: String): String? {
            var found: String? = null
            for (header in setCookies) {
                val firstPart = header.substringBefore(';').trim()
                val idx = firstPart.indexOf('=')
                if (idx > 0 && firstPart.substring(0, idx).trim() == name) {
                    val value = firstPart.substring(idx + 1).trim()
                    if (value.isNotEmpty() && !header.contains("max-age=0", ignoreCase = true)) {
                        found = value
                    }
                }
            }
            return found
        }

        private fun parsePtuiCbArgs(body: String): List<String> {
            val outer = Regex("""ptuiCB\((.*)\)""", RegexOption.DOT_MATCHES_ALL)
                .find(body)?.groupValues?.getOrNull(1) ?: return emptyList()
            val result = ArrayList<String>()
            val regex = Regex("""'((?:[^'\\]|\\.)*)'""")
            regex.findAll(outer).forEach { match ->
                result.add(match.groupValues[1].replace("\\'", "'").replace("\\\\", "\\"))
            }
            return result
        }

        private fun extractQueryParam(url: String, param: String): String? {
            val query = url.substringAfter('?', "").substringBefore('#')
            if (query.isEmpty()) return null
            for (pair in query.split('&')) {
                val idx = pair.indexOf('=')
                if (idx > 0 && pair.substring(0, idx) == param) {
                    return pair.substring(idx + 1)
                }
            }
            return null
        }

        private fun scanPromptFor(channel: QqMusicQrChannel): String = when (channel) {
            QqMusicQrChannel.QQ -> "Scan with Mobile QQ"
            QqMusicQrChannel.WECHAT -> "Scan with WeChat"
            QqMusicQrChannel.QQMUSIC -> "Scan with QQ Music App"
        }

        private fun stripJsonp(raw: String): String {
            val trimmed = raw.trim()
            val match = Regex("""^\w+\(([\s\S]*)\);?\s*$""").matchEntire(trimmed)
            return match?.groupValues?.getOrNull(1) ?: trimmed
        }

        private fun decodeBase64Utf8(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return runCatching {
                String(Base64.getDecoder().decode(trimmed), Charsets.UTF_8)
            }.getOrNull()
        }

        private fun decodeMaybeBase64Lrc(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            if (LRC_TIME_TAG_REGEX.containsMatchIn(trimmed) || trimmed.contains('\n')) {
                return trimmed
            }
            return decodeBase64Utf8(trimmed) ?: trimmed
        }

        private fun extractSingerNames(arr: com.oriole.app.backend.net.JsonArr?): String? {
            if (arr == null || arr.size == 0) return null
            return arr.items.mapNotNull { it.asObj()?.str("name")?.takeIf { n -> n.isNotBlank() } }
                .joinToString(" / ")
                .takeIf { it.isNotBlank() }
        }

        private fun parsePublishTimeMs(dateStr: String?): Long {
            val trimmed = dateStr?.trim().orEmpty()
            if (trimmed.isEmpty()) return 0L
            return runCatching {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.parse(trimmed)?.time ?: 0L
            }.getOrDefault(0L)
        }

        private fun formatChartLabel(title: String): String {
            val clean = title.trim()
            return if (clean.length > 8 && clean.contains('·')) {
                clean.replace("·", "\n")
            } else {
                clean
            }
        }

        private fun formatPlayCount(count: Long): String = when {
            count >= 100_000_000L -> "${count / 100_000_000L}亿"
            count >= 10_000L -> "${count / 10_000L}万"
            count > 0L -> count.toString()
            else -> "QQ"
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun firstNonBlank(vararg values: String?): String? =
            values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }
}
