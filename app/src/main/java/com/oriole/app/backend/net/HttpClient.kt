package com.oriole.app.backend.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Lightweight HTTP response carrying status code, UTF-8 body, captured `Set-Cookie` headers,
 * and optional `Location` redirect header.
 */
data class HttpResponse(
    val code: Int,
    val body: String,
    val cookies: List<String> = emptyList(),
    val location: String? = null
)

/**
 * Binary HTTP response carrying raw bytes (used for QR PNG/JPEG downloads).
 */
data class HttpBytesResponse(
    val code: Int,
    val bytes: ByteArray,
    val cookies: List<String> = emptyList(),
    val location: String? = null
)

/**
 * Minimal HTTP client abstraction so API calls can be tested with a fake client on JVM.
 */
interface HttpClient {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse
    suspend fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): HttpResponse
    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap()
    ): HttpResponse = HttpResponse(501, "")
    suspend fun getNoRedirect(url: String, headers: Map<String, String> = emptyMap()): HttpResponse =
        get(url, headers)
    suspend fun postFormNoRedirect(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): HttpResponse = postForm(url, form, headers)
    suspend fun getBytes(url: String, headers: Map<String, String> = emptyMap()): HttpBytesResponse =
        HttpBytesResponse(501, ByteArray(0))
}

/**
 * Built-in [HttpURLConnection] implementation running on [Dispatchers.IO].
 */
class UrlConnectionHttpClient(
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 12_000
) : HttpClient {

    override suspend fun get(
        url: String,
        headers: Map<String, String>
    ): HttpResponse = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
        }
        readResponse(conn)
    }

    override suspend fun getNoRedirect(
        url: String,
        headers: Map<String, String>
    ): HttpResponse = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = false
            setRequestProperty("Accept", "*/*")
            setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
        }
        readResponse(conn)
    }

    override suspend fun getBytes(
        url: String,
        headers: Map<String, String>
    ): HttpBytesResponse = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", "image/png,image/jpeg,image/*,*/*")
            setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
        }
        readBytesResponse(conn)
    }

    override suspend fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String>
    ): HttpResponse = postFormInternal(url, form, headers, followRedirects = false)

    override suspend fun postFormNoRedirect(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String>
    ): HttpResponse = postFormInternal(url, form, headers, followRedirects = false)

    private suspend fun postFormInternal(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String>,
        followRedirects: Boolean
    ): HttpResponse = withContext(Dispatchers.IO) {
        val encodedBody = form.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }.toByteArray(Charsets.UTF_8)

        val isPcEapi = url.contains("interfacepc.music.163.com")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = followRedirects
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            if (isPcEapi) {
                setRequestProperty("User-Agent", PC_NETEASE_USER_AGENT)
            } else {
                if (url.contains("163.com") || url.contains("126.net")) {
                    setRequestProperty("Referer", "https://music.163.com")
                    setRequestProperty("Origin", "https://music.163.com")
                }
                setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
            }
            setRequestProperty("Content-Length", encodedBody.size.toString())
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
            outputStream.use { it.write(encodedBody) }
        }
        readResponse(conn)
    }

    override suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String>
    ): HttpResponse = withContext(Dispatchers.IO) {
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", DESKTOP_USER_AGENT)
            setRequestProperty("Content-Length", bodyBytes.size.toString())
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
            outputStream.use { it.write(bodyBytes) }
        }
        readResponse(conn)
    }

    private fun readResponse(conn: HttpURLConnection): HttpResponse {
        return try {
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val bodyText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            val setCookies = conn.headerFields.entries
                .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            val location = conn.getHeaderField("Location")
            HttpResponse(code = statusCode, body = bodyText, cookies = setCookies, location = location)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBytesResponse(conn: HttpURLConnection): HttpBytesResponse {
        return try {
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val bodyBytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            val setCookies = conn.headerFields.entries
                .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            val location = conn.getHeaderField("Location")
            HttpBytesResponse(
                code = statusCode,
                bytes = bodyBytes,
                cookies = setCookies,
                location = location
            )
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val PC_NETEASE_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.29.205117"
    }
}
