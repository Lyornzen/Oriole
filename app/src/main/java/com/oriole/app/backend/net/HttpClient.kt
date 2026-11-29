package com.oriole.app.backend.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight HTTP response carrying status code, UTF-8 body, and captured `Set-Cookie` headers.
 */
data class HttpResponse(
    val code: Int,
    val body: String,
    val cookies: List<String> = emptyList()
)

/**
 * Minimal HTTP client abstraction so NetEase API calls can be tested with a fake client on JVM.
 */
interface HttpClient {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse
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
            setRequestProperty("User-Agent", "Oriole/1.0 (Android)")
            headers.forEach { (k, v) ->
                if (v.isNotEmpty()) setRequestProperty(k, v)
            }
        }
        try {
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
            HttpResponse(code = statusCode, body = bodyText, cookies = setCookies)
        } finally {
            conn.disconnect()
        }
    }
}
