package com.oriole.app.backend.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Disk cache abstraction tracking real cover artwork and downloaded audio streams.
 */
interface DiskCacheManager {
    fun measureCacheBytes(): Long
    fun writeCoverCache(key: String, bytes: ByteArray)
    fun readCoverCache(key: String): ByteArray?
    fun getCachedAudioFile(songId: String): File? = null
    fun deleteCachedAudio(songId: String): Boolean = false
    suspend fun cacheAudioStream(
        songId: String,
        url: String,
        maxBytes: Long,
        headers: Map<String, String> = emptyMap()
    ): File?
    fun enforceLimit(maxBytes: Long): Long
    fun clearAll(): Long
}

/**
 * Global bridge allowing UI utilities such as `RemoteCoverLoader` to read/write disk covers
 * and report updated disk usage back to `PlayerStateHolder` without Context coupling.
 */
object DiskCacheHolder {
    @Volatile
    var instance: DiskCacheManager = NoOpDiskCacheManager()

    @Volatile
    var onCacheUpdated: ((Long) -> Unit)? = null
}

/**
 * Pure-JVM no-op [DiskCacheManager] for unit tests.
 */
class NoOpDiskCacheManager : DiskCacheManager {
    private val covers = LinkedHashMap<String, ByteArray>()
    private var bytesUsed = 0L

    override fun measureCacheBytes(): Long = bytesUsed

    override fun writeCoverCache(key: String, bytes: ByteArray) {
        val prev = covers.put(key, bytes)
        bytesUsed += bytes.size - (prev?.size ?: 0)
    }

    override fun readCoverCache(key: String): ByteArray? = covers[key]

    override suspend fun cacheAudioStream(
        songId: String,
        url: String,
        maxBytes: Long,
        headers: Map<String, String>
    ): File? = null

    override fun enforceLimit(maxBytes: Long): Long {
        if (maxBytes <= 0L) return clearAll()
        val iter = covers.entries.iterator()
        while (bytesUsed > maxBytes && iter.hasNext()) {
            val removed = iter.next()
            bytesUsed -= removed.value.size
            iter.remove()
        }
        return bytesUsed.coerceAtLeast(0L)
    }

    override fun clearAll(): Long {
        covers.clear()
        bytesUsed = 0L
        return 0L
    }
}

/**
 * Real Android filesystem cache inside `cacheDir/audio_cache` and `cacheDir/cover_cache`,
 * with LRU-style oldest-file eviction when [enforceLimit] is triggered.
 */
class AndroidDiskCacheManager(context: Context) : DiskCacheManager {

    private val audioDir = File(context.cacheDir, "audio_cache").apply { mkdirs() }
    private val coverDir = File(context.cacheDir, "cover_cache").apply { mkdirs() }
    private val lock = Any()

    override fun measureCacheBytes(): Long = synchronized(lock) {
        dirSize(audioDir) + dirSize(coverDir)
    }

    override fun writeCoverCache(key: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        synchronized(lock) {
            coverDir.mkdirs()
            val file = File(coverDir, sha256Hex(key))
            runCatching {
                file.writeBytes(bytes)
                file.setLastModified(System.currentTimeMillis())
            }
        }
        DiskCacheHolder.onCacheUpdated?.invoke(measureCacheBytes())
    }

    override fun readCoverCache(key: String): ByteArray? = synchronized(lock) {
        val file = File(coverDir, sha256Hex(key))
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            file.setLastModified(System.currentTimeMillis())
            file.readBytes()
        }.getOrNull()
    }

    override fun getCachedAudioFile(songId: String): File? = synchronized(lock) {
        val safeName = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".audio"
        val target = File(audioDir, safeName)
        if (target.exists() && target.isFile && target.length() > 0L) {
            runCatching { target.setLastModified(System.currentTimeMillis()) }
            target
        } else {
            null
        }
    }

    override fun deleteCachedAudio(songId: String): Boolean {
        val safeName = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".audio"
        val deleted = synchronized(lock) {
            val target = File(audioDir, safeName)
            target.exists() && target.delete()
        }
        if (deleted) {
            DiskCacheHolder.onCacheUpdated?.invoke(measureCacheBytes())
        }
        return deleted
    }

    override suspend fun cacheAudioStream(
        songId: String,
        url: String,
        maxBytes: Long,
        headers: Map<String, String>
    ): File? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val safeName = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".audio"
        val target = File(audioDir, safeName)
        if (target.exists() && target.length() > 0L) {
            target.setLastModified(System.currentTimeMillis())
            return@withContext target
        }

        val success = runCatching {
            audioDir.mkdirs()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", DEFAULT_UA)
                headers.forEach { (k, v) ->
                    if (k.isNotBlank() && v.isNotBlank()) {
                        setRequestProperty(k, v)
                    }
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching false
                val tmp = File(audioDir, "$safeName.tmp")
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        input.copyTo(output, bufferSize = 8192)
                    }
                }
                if (tmp.length() > 0L) {
                    tmp.renameTo(target)
                    target.setLastModified(System.currentTimeMillis())
                    true
                } else {
                    tmp.delete()
                    false
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)

        if (!success) return@withContext null
        val totalAfter = enforceLimit(maxBytes)
        DiskCacheHolder.onCacheUpdated?.invoke(totalAfter)
        target.takeIf { it.exists() }
    }

    override fun enforceLimit(maxBytes: Long): Long = synchronized(lock) {
        if (maxBytes <= 0L) return clearAllLocked()
        val files = (audioDir.listFiles()?.toList().orEmpty() + coverDir.listFiles()?.toList().orEmpty())
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= maxBytes) break
            val len = file.length()
            if (file.delete()) {
                total = (total - len).coerceAtLeast(0L)
            }
        }
        total
    }

    override fun clearAll(): Long = synchronized(lock) {
        clearAllLocked()
    }

    private fun clearAllLocked(): Long {
        audioDir.listFiles()?.forEach { it.delete() }
        coverDir.listFiles()?.forEach { it.delete() }
        return 0L
    }

    private fun dirSize(dir: File): Long {
        val children = dir.listFiles() ?: return 0L
        var sum = 0L
        for (file in children) {
            if (file.isFile) sum += file.length()
        }
        return sum
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4])
            sb.append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        val HEX = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
        )
    }
}
