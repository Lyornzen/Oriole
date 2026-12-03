package com.oriole.app.backend.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.oriole.app.backend.storage.AppLogger

/**
 * Android [MediaPlayer]-backed [AudioEngine] with desktop User-Agent headers for HTTP CDN streams,
 * instance-identity listener guards, premature EOF detection, and zero-leak player teardown.
 */
class AndroidAudioEngine(
    context: Context
) : AudioEngine {

    private val appContext = context.applicationContext
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared: Boolean = false
    private var pendingSeekMs: Int? = null
    private var desiredPlaying: Boolean = false

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((String) -> Unit)? = null

    override fun playUrl(url: String, headers: Map<String, String>) {
        if (url.isBlank()) {
            AppLogger.w("Audio", "playUrl rejected blank URL")
            onError?.invoke("Empty stream URL")
            return
        }
        releasePlayerInternal()
        isPrepared = false
        pendingSeekMs = null
        desiredPlaying = true

        val player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setOnPreparedListener { mp ->
                if (mp !== mediaPlayer) return@setOnPreparedListener
                isPrepared = true
                pendingSeekMs?.let { targetMs ->
                    runCatching { mp.seekTo(targetMs) }
                    pendingSeekMs = null
                }
                if (desiredPlaying) {
                    runCatching { mp.start() }
                }
                AppLogger.i("Audio", "Stream prepared (duration=${runCatching { mp.duration }.getOrDefault(0)}ms)")
                onPrepared?.invoke()
            }
            setOnCompletionListener { mp ->
                if (mp !== mediaPlayer) return@setOnCompletionListener
                val curPos = runCatching { mp.currentPosition }.getOrDefault(0)
                val dur = runCatching { mp.duration }.getOrDefault(0)
                if (!isPrepared || (curPos < 1500 && dur > 5000)) {
                    desiredPlaying = false
                    isPrepared = false
                    val msg = "Premature stream EOF at ${curPos}ms"
                    AppLogger.w("Audio", msg)
                    onError?.invoke(msg)
                } else {
                    desiredPlaying = false
                    AppLogger.i("Audio", "Track completed at ${curPos}ms/${dur}ms")
                    onCompletion?.invoke()
                }
            }
            setOnErrorListener { mp, what, extra ->
                if (mp !== mediaPlayer) return@setOnErrorListener true
                desiredPlaying = false
                isPrepared = false
                val msg = "MediaPlayer error ($what, $extra)"
                AppLogger.e("Audio", msg)
                onError?.invoke(msg)
                true
            }
            setOnInfoListener { mp, what, extra ->
                if (mp !== mediaPlayer) return@setOnInfoListener false
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    AppLogger.i("Audio", "Buffering started ($extra)")
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                    AppLogger.i("Audio", "Buffering ended ($extra)")
                }
                false
            }
        }
        mediaPlayer = player

        runCatching {
            if (url.startsWith("http", ignoreCase = true)) {
                AppLogger.i("Audio", "Preparing remote stream (${url.substringBefore('?')})")
                val mergedHeaders = LinkedHashMap<String, String>().apply {
                    put("User-Agent", DESKTOP_UA)
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                    }
                }
                player.setDataSource(
                    appContext,
                    Uri.parse(url),
                    mergedHeaders
                )
            } else {
                AppLogger.i("Audio", "Preparing local cached audio ($url)")
                player.setDataSource(url)
            }
            player.prepareAsync()
        }.onFailure { err ->
            if (player === mediaPlayer) {
                desiredPlaying = false
                isPrepared = false
            }
            AppLogger.e("Audio", "Failed to prepare stream", err)
            onError?.invoke(err.message ?: "Failed to prepare audio stream")
        }
    }

    override fun pause() {
        desiredPlaying = false
        val mp = mediaPlayer ?: return
        if (isPrepared) {
            runCatching {
                if (mp.isPlaying) mp.pause()
            }
        }
    }

    override fun resume() {
        desiredPlaying = true
        val mp = mediaPlayer ?: return
        if (isPrepared) {
            runCatching {
                if (!mp.isPlaying) mp.start()
            }
        }
    }

    override fun seekToSec(positionSec: Float) {
        val targetMs = (positionSec.coerceAtLeast(0f) * 1000f).toInt()
        val mp = mediaPlayer ?: return
        if (isPrepared) {
            runCatching { mp.seekTo(targetMs) }
        } else {
            pendingSeekMs = targetMs
        }
    }

    override fun stop() {
        desiredPlaying = false
        isPrepared = false
        pendingSeekMs = null
        releasePlayerInternal()
    }

    override fun currentPositionSec(): Float {
        val mp = mediaPlayer ?: return 0f
        if (!isPrepared) return 0f
        return runCatching { mp.currentPosition / 1000f }.getOrDefault(0f)
    }

    override fun isPlaying(): Boolean {
        val mp = mediaPlayer ?: return false
        if (!isPrepared) return false
        return runCatching { mp.isPlaying }.getOrDefault(false)
    }

    override fun release() {
        desiredPlaying = false
        isPrepared = false
        releasePlayerInternal()
    }

    private fun releasePlayerInternal() {
        val mp = mediaPlayer ?: return
        mediaPlayer = null
        runCatching {
            mp.setOnPreparedListener(null)
            mp.setOnCompletionListener(null)
            mp.setOnErrorListener(null)
            mp.setOnInfoListener(null)
        }
        runCatching { mp.reset() }
        runCatching { mp.release() }
    }

    private companion object {
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
    }
}
