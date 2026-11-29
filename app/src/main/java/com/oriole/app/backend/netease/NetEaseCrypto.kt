package com.oriole.app.backend.netease

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted `weapi` form payload (`params` + `encSecKey`) accepted by `https://music.163.com/weapi/...`.
 */
data class WeApiPayload(
    val params: String,
    val encSecKey: String
)

/**
 * Pure-Kotlin cryptography for NetEase Cloud Music:
 * - `eapiEncrypt`: PC desktop client (`interfacepc.music.163.com/eapi/...`) AES-128-ECB + MD5
 * - `weapiEncrypt`: Web client (`music.163.com/weapi/...`) double AES-128-CBC + RSA fallback
 */
object NetEaseCrypto {

    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val EAPI_SEPARATOR = "-36cd479b6b5-"

    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val PUBLIC_MODULUS_HEX =
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"
    private const val PUBLIC_EXPONENT_HEX = "010001"

    private val rsaModulus = BigInteger(PUBLIC_MODULUS_HEX, 16)
    private val rsaExponent = BigInteger(PUBLIC_EXPONENT_HEX, 16)
    private val secureRandom = SecureRandom()

    /**
     * Encrypts an `eapi` request payload for `https://interfacepc.music.163.com/eapi/...`
     * returning uppercase hex `params`.
     */
    fun eapiEncrypt(apiPath: String, plainJson: String): String {
        val digestSource = "nobody${apiPath}use${plainJson}md5forencrypt"
        val digestHex = md5LowerHex(digestSource)
        val combined = "$apiPath$EAPI_SEPARATOR$plainJson$EAPI_SEPARATOR$digestHex"
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = SecretKeySpec(EAPI_KEY.toByteArray(Charsets.UTF_8), "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = cipher.doFinal(combined.toByteArray(Charsets.UTF_8))
        return bytesToUpperHex(encrypted)
    }

    fun generateSecretKey(length: Int = 16): String =
        buildString(length) {
            repeat(length) {
                append(BASE62[secureRandom.nextInt(BASE62.length)])
            }
        }

    fun weapiEncrypt(
        plainJson: String,
        secretKey: String = generateSecretKey()
    ): WeApiPayload {
        require(secretKey.length == 16) { "weapi secretKey must be 16 chars" }
        val firstPass = aesCbcEncryptBase64(
            plainBytes = plainJson.toByteArray(Charsets.UTF_8),
            keyBytes = PRESET_KEY.toByteArray(Charsets.UTF_8)
        )
        val params = aesCbcEncryptBase64(
            plainBytes = firstPass.toByteArray(Charsets.UTF_8),
            keyBytes = secretKey.toByteArray(Charsets.UTF_8)
        )
        val encSecKey = rsaEncryptNoPadding(secretKey.reversed().toByteArray(Charsets.UTF_8))
        return WeApiPayload(params = params, encSecKey = encSecKey)
    }

    private fun md5LowerHex(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(LOWER_HEX[v ushr 4])
            sb.append(LOWER_HEX[v and 0x0F])
        }
        return sb.toString()
    }

    private fun bytesToUpperHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(UPPER_HEX[v ushr 4])
            sb.append(UPPER_HEX[v and 0x0F])
        }
        return sb.toString()
    }

    private fun aesCbcEncryptBase64(plainBytes: ByteArray, keyBytes: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val ivSpec = IvParameterSpec(IV.toByteArray(Charsets.UTF_8))
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
        val encrypted = cipher.doFinal(plainBytes)
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun rsaEncryptNoPadding(reversedBytes: ByteArray): String {
        val message = BigInteger(1, reversedBytes)
        val encrypted = message.modPow(rsaExponent, rsaModulus)
        return encrypted.toString(16).padStart(256, '0')
    }

    private val LOWER_HEX = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )
    private val UPPER_HEX = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
    )
}
