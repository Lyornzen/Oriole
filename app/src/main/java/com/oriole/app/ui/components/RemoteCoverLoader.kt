package com.oriole.app.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.oriole.app.backend.storage.DiskCacheHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

/**
 * Pure-Kotlin URL normalizer for NetEase and QQ Music CDN cover URLs (usable on JVM unit tests).
 */
internal object CoverUrlNormalizer {

    private val QQ_PHOTO_SIZE_REGEX = Regex("""(T00[12]R)\d+x\d+(M000)""", RegexOption.IGNORE_CASE)
    private val QQ_PLAYLIST_COVER_SIZE_REGEX =
        Regex("""(/music_cover/[^/?#]+/)(150|300)(?=[/?#]|$)""", RegexOption.IGNORE_CASE)

    fun normalize(url: String, maxSizePx: Int): String {
        var cleaned = url.trim()
        if (cleaned.startsWith("//")) {
            cleaned = "https:$cleaned"
        } else if (cleaned.startsWith("http://", ignoreCase = true)) {
            cleaned = "https://" + cleaned.substring(7)
        }
        val lower = cleaned.lowercase()
        if ("music.126.net" in lower || "music.163.com" in lower) {
            val base = cleaned.substringBefore("?param=").substringBefore("&param=")
            val reqSize = if (maxSizePx >= 600) 1000 else 400
            val separator = if ('?' in base) '&' else '?'
            return "$base${separator}param=${reqSize}y${reqSize}"
        }
        if ("gtimg.cn" in lower || "qpic.y.qq.com" in lower || "y.qq.com" in lower || "qqmusic.qq.com" in lower) {
            if (QQ_PHOTO_SIZE_REGEX.containsMatchIn(cleaned)) {
                val targetSize = if (maxSizePx >= 400) "800x800" else "500x500"
                cleaned = QQ_PHOTO_SIZE_REGEX.replace(cleaned) { match ->
                    "${match.groupValues[1]}${targetSize}${match.groupValues[2]}"
                }
            }
            if (QQ_PLAYLIST_COVER_SIZE_REGEX.containsMatchIn(cleaned)) {
                cleaned = QQ_PLAYLIST_COVER_SIZE_REGEX.replace(cleaned) { match ->
                    "${match.groupValues[1]}600"
                }
            }
        }
        return cleaned
    }
}

/**
 * Zero-dependency, 120 Hz-safe remote cover art loader backed by a 24 MB bounded [LruCache],
 * persistent disk caching via [DiskCacheHolder], and high-resolution CDN URL upgrades.
 */
object RemoteCoverLoader {

    private const val MAX_CACHE_BYTES = 24 * 1024 * 1024

    private val memoryCache = object : LruCache<String, ImageBitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1)
    }

    /**
     * Normalizes NetEase and QQ Music CDN URLs to `https://` and replaces low-resolution
     * thumbnail dimensions with crisp HD variants.
     */
    fun normalizeCoverUrl(url: String, maxSizePx: Int): String =
        CoverUrlNormalizer.normalize(url, maxSizePx)

    fun getCached(url: String?, maxSizePx: Int = 512): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        val normalized = normalizeCoverUrl(url, maxSizePx)
        return memoryCache.get(cacheKey(normalized, maxSizePx))
    }

    suspend fun loadCover(url: String, maxSizePx: Int = 512): ImageBitmap? {
        if (url.isBlank()) return null
        val normalized = normalizeCoverUrl(url, maxSizePx)
        val key = cacheKey(normalized, maxSizePx)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }

            val diskBytes = DiskCacheHolder.instance.readCoverCache(key)
            if (diskBytes != null && diskBytes.isNotEmpty()) {
                val decoded = decodeDownsampled(diskBytes, maxSizePx)
                if (decoded != null) {
                    memoryCache.put(key, decoded)
                    return@withContext decoded
                }
            }

            runCatching {
                fun openImageConn(targetUrl: String): HttpURLConnection =
                    (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 5_000
                        readTimeout = 7_000
                        instanceFollowRedirects = true
                        val lower = targetUrl.lowercase()
                        if ("hdslb.com" in lower || "biliimg.com" in lower || "bilibili.com" in lower) {
                            setRequestProperty("Referer", "https://www.bilibili.com/")
                            setRequestProperty("Accept", "image/webp,image/jpeg,image/png,*/*")
                            setRequestProperty(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                            )
                        } else if ("gtimg.cn" in lower || "qq.com" in lower || "qqmusic.qq.com" in lower) {
                            setRequestProperty("Referer", "https://y.qq.com/")
                            setRequestProperty("Accept", "image/webp,image/jpeg,image/png,*/*")
                            setRequestProperty(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                            )
                        }
                    }

                var conn = openImageConn(normalized)
                try {
                    if (conn.responseCode in 301..308) {
                        val redirectLocation = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                        if (redirectLocation != null) {
                            val resolvedTarget = normalizeCoverUrl(
                                URL(URL(normalized), redirectLocation).toString(),
                                maxSizePx
                            )
                            conn.disconnect()
                            conn = openImageConn(resolvedTarget)
                        }
                    }
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.isEmpty()) return@runCatching null

                    val imageBitmap = decodeDownsampled(bytes, maxSizePx)
                        ?: return@runCatching null
                    memoryCache.put(key, imageBitmap)
                    DiskCacheHolder.instance.writeCoverCache(key, bytes)
                    imageBitmap
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }

    fun decodeBase64Image(rawOrDataUri: String?): ImageBitmap? {
        if (rawOrDataUri.isNullOrBlank()) return null
        return runCatching {
            val payload = rawOrDataUri.substringAfter("base64,", rawOrDataUri).trim()
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    private fun decodeDownsampled(bytes: ByteArray, maxSizePx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }

    private fun cacheKey(normalizedUrl: String, maxSizePx: Int): String = "$maxSizePx|$normalizedUrl"

    private fun calculateInSampleSize(width: Int, height: Int, maxSizePx: Int): Int {
        if (width <= 0 || height <= 0 || maxSizePx <= 0) return 1
        var sample = 1
        val maxDim = max(width, height)
        while (maxDim / sample > maxSizePx) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }
}

/**
 * Remembers and asynchronously loads [coverUrl], returning cached bitmaps synchronously on frame 0
 * and retaining any loaded bitmap across URL refreshes so procedural placeholders never flash.
 */
@Composable
fun rememberRemoteCover(
    coverUrl: String?,
    maxSizePx: Int = 512
): ImageBitmap? {
    val cached = remember(coverUrl, maxSizePx) {
        RemoteCoverLoader.getCached(coverUrl, maxSizePx)
    }
    var activeBitmap by remember { mutableStateOf(cached) }
    if (cached != null) {
        activeBitmap = cached
    } else if (coverUrl.isNullOrBlank()) {
        activeBitmap = null
    }
    LaunchedEffect(coverUrl, maxSizePx) {
        if (!coverUrl.isNullOrBlank() && cached == null) {
            RemoteCoverLoader.loadCover(coverUrl, maxSizePx)?.let { loaded ->
                activeBitmap = loaded
            }
        }
    }
    return cached ?: activeBitmap
}
