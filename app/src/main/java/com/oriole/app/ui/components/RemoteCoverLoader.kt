package com.oriole.app.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

/**
 * Zero-dependency, 120 Hz-safe remote cover art loader backed by a bounded [LruCache]
 * and downsampled `BitmapFactory` decoding on [Dispatchers.IO].
 */
object RemoteCoverLoader {

    private const val MAX_CACHE_BYTES = 12 * 1024 * 1024

    private val memoryCache = object : LruCache<String, ImageBitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1)
    }

    fun getCached(url: String?, maxSizePx: Int = 512): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        return memoryCache.get(cacheKey(url, maxSizePx))
    }

    suspend fun loadCover(url: String, maxSizePx: Int = 512): ImageBitmap? {
        if (url.isBlank()) return null
        val key = cacheKey(url, maxSizePx)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5_000
                    readTimeout = 7_000
                    instanceFollowRedirects = true
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.isEmpty()) return@runCatching null

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: return@runCatching null
                    val imageBitmap = bitmap.asImageBitmap()
                    memoryCache.put(key, imageBitmap)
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

    private fun cacheKey(url: String, maxSizePx: Int): String = "$maxSizePx|$url"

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
 * Remembers and asynchronously loads [coverUrl], returning cached bitmaps synchronously on frame 0.
 */
@Composable
fun rememberRemoteCover(
    coverUrl: String?,
    maxSizePx: Int = 512
): ImageBitmap? {
    val cached = remember(coverUrl, maxSizePx) {
        RemoteCoverLoader.getCached(coverUrl, maxSizePx)
    }
    if (coverUrl.isNullOrBlank()) return null
    val loaded by produceState(initialValue = cached, key1 = coverUrl, key2 = maxSizePx) {
        if (value == null) {
            value = RemoteCoverLoader.loadCover(coverUrl, maxSizePx)
        }
    }
    return loaded
}
