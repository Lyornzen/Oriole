package com.oriole.app.backend.audio

import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * Android [MediaPlayer]-backed [AudioEngine] using async preparation and safe state guards.
 */
class AndroidAudioEngine : AudioEngine {
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared: Boolean = false
    private var pendingSeekMs: Int? = null
    private var desiredPlaying: Boolean = false

    override var onCompletion: (() -> Unit)? = null
    override var onError: ((String) -> Unit)? = null

    override fun playUrl(url: String) {
        if (url.isBlank()) {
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
                isPrepared = true
                pendingSeekMs?.let { targetMs ->
                    runCatching { mp.seekTo(targetMs) }
                    pendingSeekMs = null
                }
                if (desiredPlaying) {
                    runCatching { mp.start() }
                }
            }
            setOnCompletionListener {
                desiredPlaying = false
                onCompletion?.invoke()
            }
            setOnErrorListener { _, what, extra ->
                desiredPlaying = false
                isPrepared = false
                onError?.invoke("MediaPlayer error ($what, $extra)")
                true
            }
        }
        mediaPlayer = player

        runCatching {
            player.setDataSource(url)
            player.prepareAsync()
        }.onFailure { err ->
            desiredPlaying = false
            isPrepared = false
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
        runCatching { mp.reset() }
        runCatching { mp.release() }
    }
}
