package com.oriole.app.backend.qqmusic

import com.oriole.app.backend.net.MiniJson
import com.oriole.app.backend.net.int
import com.oriole.app.backend.net.long
import com.oriole.app.backend.net.str
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Synthetic Android device context used for QQ Music `musicu.fcg` and QIMEI bootstrap,
 * matching `yakult-green-tea/qq-music-api` (`androidDevice.ts` & `clientProfiles.ts`).
 */
data class QqAndroidDevice(
    val display: String,
    val product: String,
    val device: String,
    val board: String,
    val model: String,
    val fingerprint: String,
    val procVersion: String,
    val imei: String,
    val brand: String,
    val androidId: String,
    val openUdid: String,
    val osRelease: String = "10",
    val sdk: Int = 29,
    val qimei: String = "",
    val qimei36: String = "",
    val qimeiSavedAt: Long = 0L,
    val sessionUid: String = "",
    val sessionSid: String = ""
) {
    fun hasFreshQimei(nowMs: Long): Boolean =
        qimei.isNotBlank() && qimei36.isNotBlank() && qimeiSavedAt > 0L && (nowMs - qimeiSavedAt) < QIMEI_TTL_MS

    fun toJson(): String = buildString {
        append('{')
        append("\"display\":\"").append(QqDeviceCrypto.escapeJson(display)).append("\",")
        append("\"product\":\"").append(QqDeviceCrypto.escapeJson(product)).append("\",")
        append("\"device\":\"").append(QqDeviceCrypto.escapeJson(device)).append("\",")
        append("\"board\":\"").append(QqDeviceCrypto.escapeJson(board)).append("\",")
        append("\"model\":\"").append(QqDeviceCrypto.escapeJson(model)).append("\",")
        append("\"fingerprint\":\"").append(QqDeviceCrypto.escapeJson(fingerprint)).append("\",")
        append("\"procVersion\":\"").append(QqDeviceCrypto.escapeJson(procVersion)).append("\",")
        append("\"imei\":\"").append(QqDeviceCrypto.escapeJson(imei)).append("\",")
        append("\"brand\":\"").append(QqDeviceCrypto.escapeJson(brand)).append("\",")
        append("\"androidId\":\"").append(QqDeviceCrypto.escapeJson(androidId)).append("\",")
        append("\"openUdid\":\"").append(QqDeviceCrypto.escapeJson(openUdid)).append("\",")
        append("\"osRelease\":\"").append(QqDeviceCrypto.escapeJson(osRelease)).append("\",")
        append("\"sdk\":").append(sdk).append(',')
        append("\"qimei\":\"").append(QqDeviceCrypto.escapeJson(qimei)).append("\",")
        append("\"qimei36\":\"").append(QqDeviceCrypto.escapeJson(qimei36)).append("\",")
        append("\"qimeiSavedAt\":").append(qimeiSavedAt).append(',')
        append("\"sessionUid\":\"").append(QqDeviceCrypto.escapeJson(sessionUid)).append("\",")
        append("\"sessionSid\":\"").append(QqDeviceCrypto.escapeJson(sessionSid)).append('"')
        append('}')
    }

    companion object {
        private const val QIMEI_TTL_MS = 24L * 60L * 60L * 1000L

        fun fromJson(raw: String?): QqAndroidDevice? {
            if (raw.isNullOrBlank()) return null
            val obj = MiniJson.parseOrNull(raw)?.asObj() ?: return null
            val display = obj.str("display")?.takeIf { it.isNotBlank() } ?: return null
            val product = obj.str("product")?.takeIf { it.isNotBlank() } ?: return null
            val device = obj.str("device")?.takeIf { it.isNotBlank() } ?: return null
            val board = obj.str("board")?.takeIf { it.isNotBlank() } ?: return null
            val model = obj.str("model")?.takeIf { it.isNotBlank() } ?: return null
            val fingerprint = obj.str("fingerprint")?.takeIf { it.isNotBlank() } ?: return null
            val procVersion = obj.str("procVersion")?.takeIf { it.isNotBlank() } ?: return null
            val imei = obj.str("imei")?.takeIf { it.isNotBlank() } ?: return null
            val brand = obj.str("brand")?.takeIf { it.isNotBlank() } ?: return null
            val androidId = obj.str("androidId")?.takeIf { it.isNotBlank() } ?: return null
            val openUdid = obj.str("openUdid")?.takeIf { it.isNotBlank() } ?: return null
            return QqAndroidDevice(
                display = display,
                product = product,
                device = device,
                board = board,
                model = model,
                fingerprint = fingerprint,
                procVersion = procVersion,
                imei = imei,
                brand = brand,
                androidId = androidId,
                openUdid = openUdid,
                osRelease = obj.str("osRelease")?.takeIf { it.isNotBlank() } ?: "10",
                sdk = obj.int("sdk") ?: 29,
                qimei = obj.str("qimei").orEmpty(),
                qimei36 = obj.str("qimei36").orEmpty(),
                qimeiSavedAt = obj.long("qimeiSavedAt") ?: 0L,
                sessionUid = obj.str("sessionUid").orEmpty(),
                sessionSid = obj.str("sessionSid").orEmpty()
            )
        }
    }
}

/**
 * Pure-JVM cryptographic & protocol helpers modeled on `yakult-green-tea/qq-music-api`.
 */
object QqDeviceCrypto {

    const val ANDROID_CT = 11
    const val ANDROID_VERSION = 14090008
    const val ANDROID_VERSION_NAME = "14.9.0.8"
    const val CHANNEL_ID = "10003505"
    const val APP_ID = "qqmusic"
    const val QIMEI_URL = "https://api.tencentmusic.com/tme/trpc/proxy"
    private const val QIMEI_SECRET = "ZdJqM15EeO2zWc08"
    private const val QIMEI_APP_KEY = "0AND0HD6FE4HY80F"
    private const val PACKAGE_ID = "com.tencent.qqmusic"

    private const val QIMEI_RSA_MODULUS_HEX =
        "c4231830a2eb5fc2827170641e79d80fec51bda9a22e4b4ab37d1f205a4ae44d928cda25879f66a3429051663312a12" +
            "7faf8a246bdaaf63918417e90d7c95b5908aa6a2d0f852e4a6770294a548ac1c2fe8f1f252fb826f4ac86ab9a00e7ce4" +
            "7d002a56e7c4b51eb889acc60ca6adbc9f72e81f4d31b1dd7464805264530ab1d"
    private val QIMEI_RSA_EXPONENT = BigInteger.valueOf(65537L)

    const val WEB_ANONYMOUS_COMM_JSON = """{"ct":24,"cv":0}"""
    const val WEB_ANONYMOUS_COMM_WITH_UIN_JSON = """{"ct":24,"cv":0,"uin":0}"""
    const val LITE_ANONYMOUS_COMM_JSON =
        """{"ct":11,"cv":"1003006","v":"1003006","tmeAppID":"qqmusiclight","nettype":"NETWORK_WIFI","udid":"0","uid":"0"}"""

    val LITE_ANONYMOUS_HEADERS: Map<String, String> = mapOf(
        "Cookie" to "tmeLoginType=-1",
        "User-Agent" to "okhttp/3.14.9"
    )

    val WEB_PLAYER_HEADERS: Map<String, String> = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Referer" to "https://y.qq.com/"
    )

    private val random = SecureRandom()

    fun androidUserAgent(osRelease: String = "10"): String =
        "QQMusic $ANDROID_VERSION(android $osRelease)"

    /**
     * QQ Login hash33 (`initial = 0` for `ptqrtoken`, `initial = 5381` for `g_tk`).
     */
    fun hash33(value: String, initial: Int): Int {
        var result = initial
        for (ch in value) {
            result += (result shl 5) + ch.code
        }
        return result and 0x7fffffff
    }

    fun md5Hex(vararg values: String): String {
        val digest = MessageDigest.getInstance("MD5")
        val combined = values.joinToString("")
        val bytes = digest.digest(combined.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun randomHex(length: Int): String {
        if (length <= 0) return ""
        val bytes = ByteArray((length + 1) / 2)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }.take(length)
    }

    fun randomDigits(length: Int): String = buildString(length) {
        repeat(length) {
            append(random.nextInt(10))
        }
    }

    private fun randomImei(): String {
        val digits = IntArray(15)
        var sum = 0
        for (i in 0 until 14) {
            val d = random.nextInt(10)
            digits[i] = d
            val weighted = if (i % 2 == 1) {
                val doubled = d * 2
                if (doubled > 9) doubled - 9 else doubled
            } else {
                d
            }
            sum += weighted
        }
        digits[14] = (10 - (sum % 10)) % 10
        return digits.joinToString("")
    }

    fun createAndroidDevice(): QqAndroidDevice = QqAndroidDevice(
        display = "QMAPI.${randomDigits(6)}.001",
        product = "iarim",
        device = "sagit",
        board = "eomam",
        model = "MI 6",
        fingerprint = "xiaomi/iarim/sagit:10/eomam.200122.001/${randomDigits(7)}:user/release-keys",
        procVersion = "Linux 5.4.0-54-generic-${randomHex(8)} (android-build@google.com)",
        imei = randomImei(),
        brand = "Xiaomi",
        androidId = randomHex(16),
        openUdid = randomHex(32),
        osRelease = "10",
        sdk = 29
    )

    /**
     * RSAES-PKCS1-v1_5 encryption over raw BigInteger modular exponentiation matching `androidDevice.ts`.
     */
    fun rsaesPkcs1Encrypt(
        message: ByteArray,
        modulusHex: String = QIMEI_RSA_MODULUS_HEX,
        exponent: BigInteger = QIMEI_RSA_EXPONENT
    ): ByteArray {
        val modulus = BigInteger(modulusHex, 16)
        val k = modulusHex.length / 2
        require(message.size <= k - 11) { "RSAES-PKCS1-v1_5 payload too long for this key" }
        val paddingLength = k - message.size - 3
        val padding = ByteArray(paddingLength)
        var filled = 0
        while (filled < paddingLength) {
            val b = (random.nextInt(255) + 1).toByte()
            padding[filled++] = b
        }
        val block = ByteArray(k)
        block[0] = 0x00
        block[1] = 0x02
        System.arraycopy(padding, 0, block, 2, paddingLength)
        block[2 + paddingLength] = 0x00
        System.arraycopy(message, 0, block, 3 + paddingLength, message.size)

        val encoded = BigInteger(1, block).modPow(exponent, modulus)
        val raw = encoded.toByteArray()
        return when {
            raw.size == k -> raw
            raw.size > k -> raw.copyOfRange(raw.size - k, raw.size)
            else -> ByteArray(k - raw.size) + raw
        }
    }

    fun aes128CbcEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plaintext)
    }

    data class QimeiRequestEnvelope(
        val headers: Map<String, String>,
        val bodyJson: String
    )

    fun buildQimeiRequest(
        device: QqAndroidDevice,
        nowMs: Long = System.currentTimeMillis()
    ): QimeiRequestEnvelope {
        val cryptKey = randomHex(16)
        val nonce = randomHex(16)
        val timestampSec = nowMs / 1000L
        val keyBytes = cryptKey.toByteArray(Charsets.UTF_8)
        val encryptedKey = rsaesPkcs1Encrypt(keyBytes)

        val payloadJson = buildQimeiPayloadJson(device, nowMs)
        val encryptedPayload = aes128CbcEncrypt(keyBytes, keyBytes, payloadJson.toByteArray(Charsets.UTF_8))

        val encoder = Base64.getEncoder()
        val keyB64 = encoder.encodeToString(encryptedKey)
        val paramsB64 = encoder.encodeToString(encryptedPayload)
        val extra = """{"appKey":"$QIMEI_APP_KEY"}"""
        val bodySign = md5Hex(keyB64, paramsB64, (timestampSec * 1000L).toString(), nonce, QIMEI_SECRET, extra)
        val headerSign = md5Hex("qimei_qq_androidpzAuCmaFAaFaHrdakPjLIEqKrGnSOOvH", timestampSec.toString())

        val headers = mapOf(
            "Host" to "api.tencentmusic.com",
            "method" to "GetQimei",
            "service" to "trpc.tme_datasvr.qimeiproxy.QimeiProxy",
            "appid" to "qimei_qq_android",
            "sign" to headerSign,
            "user-agent" to "QQMusic",
            "timestamp" to timestampSec.toString()
        )
        val bodyJson = buildString {
            append('{')
            append("\"app\":0,\"os\":1,")
            append("\"qimeiParams\":{")
            append("\"key\":\"").append(escapeJson(keyB64)).append("\",")
            append("\"params\":\"").append(escapeJson(paramsB64)).append("\",")
            append("\"time\":\"").append(timestampSec).append("\",")
            append("\"nonce\":\"").append(nonce).append("\",")
            append("\"sign\":\"").append(bodySign).append("\",")
            append("\"extra\":\"").append(escapeJson(extra)).append('"')
            append("}}")
        }
        return QimeiRequestEnvelope(headers = headers, bodyJson = bodyJson)
    }

    private fun randomBeaconId(nowMs: Long): String {
        val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val month = "${monthFmt.format(Date(nowMs))}-01"
        val first = randomDigits(6)
        val second = randomDigits(9)
        val dated = setOf(1, 2, 13, 14, 17, 18, 21, 22, 25, 26, 29, 30, 33, 34, 37, 38)
        val fields = ArrayList<String>(40)
        for (key in 1..40) {
            when {
                key in dated -> fields.add("k$key:$month$first.$second")
                key == 3 -> fields.add("k3:0000000000000000")
                key == 4 -> fields.add("k4:${randomHex(16).replace('0', '1')}")
                else -> fields.add("k$key:${random.nextInt(10000)}")
            }
        }
        return "${fields.joinToString(";")};"
    }

    private fun buildQimeiPayloadJson(device: QqAndroidDevice, nowMs: Long): String {
        val uptimeMs = nowMs - random.nextInt(14401) * 1000L
        val uptimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val uptime = uptimeFmt.format(Date(uptimeMs))
        val reservedJson = buildString {
            append('{')
            append("\"harmony\":\"0\",\"clone\":\"0\",\"containe\":\"\",")
            append("\"oz\":\"UhYmelwouA+V2nPWbOvLTgN2/m8jwGB+yUB5v9tysQg=\",")
            append("\"oo\":\"Xecjt+9S1+f8Pz2VLSxgpw==\",")
            append("\"kelong\":\"0\",")
            append("\"uptimes\":\"").append(escapeJson(uptime)).append("\",")
            append("\"multiUser\":\"0\",")
            append("\"bod\":\"").append(escapeJson(device.brand)).append("\",")
            append("\"dv\":\"").append(escapeJson(device.device)).append("\",")
            append("\"firstLevel\":\"\",")
            append("\"manufact\":\"").append(escapeJson(device.brand)).append("\",")
            append("\"name\":\"").append(escapeJson(device.model)).append("\",")
            append("\"host\":\"se.infra\",")
            append("\"kernel\":\"").append(escapeJson(device.procVersion)).append('"')
            append('}')
        }
        return buildString {
            append('{')
            append("\"androidId\":\"").append(escapeJson(device.androidId)).append("\",")
            append("\"platformId\":1,")
            append("\"appKey\":\"").append(QIMEI_APP_KEY).append("\",")
            append("\"appVersion\":\"").append(ANDROID_VERSION_NAME).append("\",")
            append("\"beaconIdSrc\":\"").append(escapeJson(randomBeaconId(nowMs))).append("\",")
            append("\"brand\":\"").append(escapeJson(device.brand)).append("\",")
            append("\"channelId\":\"").append(CHANNEL_ID).append("\",")
            append("\"cid\":\"\",")
            append("\"imei\":\"").append(escapeJson(device.imei)).append("\",")
            append("\"imsi\":\"\",\"mac\":\"\",")
            append("\"model\":\"").append(escapeJson(device.model)).append("\",")
            append("\"networkType\":\"unknown\",\"oaid\":\"\",")
            append("\"osVersion\":\"Android ").append(escapeJson(device.osRelease)).append(",level ").append(device.sdk).append("\",")
            append("\"qimei\":\"\",\"qimei36\":\"\",")
            append("\"sdkVersion\":\"1.2.13.6\",\"targetSdkVersion\":\"33\",")
            append("\"audit\":\"\",\"userId\":\"{}\",")
            append("\"packageId\":\"").append(PACKAGE_ID).append("\",")
            append("\"deviceType\":\"Phone\",\"sdkName\":\"\",")
            append("\"reserved\":\"").append(escapeJson(reservedJson)).append('"')
            append('}')
        }
    }

    fun buildAndroidCommJson(
        device: QqAndroidDevice,
        uin: String? = null,
        musickey: String? = null,
        loginType: Int? = null,
        overrides: Map<String, Any> = emptyMap()
    ): String {
        val entries = LinkedHashMap<String, Any>()
        entries["ct"] = ANDROID_CT
        entries["cv"] = ANDROID_VERSION
        entries["v"] = ANDROID_VERSION
        entries["chid"] = CHANNEL_ID
        entries["tmeAppID"] = APP_ID
        entries["QIMEI"] = device.qimei
        entries["QIMEI36"] = device.qimei36
        entries["OpenUDID"] = device.openUdid
        entries["udid"] = device.openUdid
        entries["OpenUDID2"] = device.openUdid
        entries["aid"] = device.androidId
        entries["os_ver"] = device.osRelease
        entries["phonetype"] = device.model
        entries["devicelevel"] = device.sdk.toString()
        entries["newdevicelevel"] = device.sdk.toString()
        entries["rom"] = device.fingerprint
        if (device.sessionUid.isNotBlank()) entries["uid"] = device.sessionUid
        if (device.sessionSid.isNotBlank()) entries["sid"] = device.sessionSid
        if (!uin.isNullOrBlank() && !musickey.isNullOrBlank()) {
            entries["qq"] = uin
            entries["authst"] = musickey
            if (loginType != null) entries["tmeLoginType"] = loginType
        }
        overrides.forEach { (k, v) -> entries[k] = v }
        return mapToJson(entries)
    }

    fun buildWebPlayerCommJson(uin: String, musickey: String): String {
        val gtk = hash33(musickey, 5381)
        return buildString {
            append('{')
            append("\"ct\":24,\"cv\":4747474,\"platform\":\"yqq.json\",")
            append("\"format\":\"json\",\"inCharset\":\"utf-8\",\"outCharset\":\"utf-8\",")
            append("\"notice\":0,\"needNewCode\":1,")
            append("\"uin\":\"").append(escapeJson(uin)).append("\",")
            append("\"g_tk\":").append(gtk).append(',')
            append("\"g_tk_new_20200303\":").append(gtk)
            append('}')
        }
    }

    fun mapToJson(map: Map<String, Any?>): String = buildString {
        append('{')
        var first = true
        for ((k, v) in map) {
            if (v == null) continue
            if (!first) append(',')
            first = false
            append('"').append(escapeJson(k)).append("\":")
            appendJsonValue(v)
        }
        append('}')
    }

    private fun StringBuilder.appendJsonValue(value: Any?) {
        when (value) {
            null -> append("null")
            is Number, is Boolean -> append(value.toString())
            is RawJson -> append(value.json)
            is List<*> -> {
                append('[')
                value.forEachIndexed { idx, item ->
                    if (idx > 0) append(',')
                    appendJsonValue(item)
                }
                append(']')
            }
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                append(mapToJson(value as Map<String, Any?>))
            }
            else -> append('"').append(escapeJson(value.toString())).append('"')
        }
    }

    /** Marker for injecting an unquoted JSON literal (e.g. 19-digit ExactInteger). */
    data class RawJson(val json: String)

    fun escapeJson(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }
}
