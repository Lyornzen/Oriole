package com.oriole.app.backend.audio

/**
 * Cross-layer audio playback engine interface decoupled from Android [android.media.MediaPlayer].
 */
interface AudioEngine {
    fun playUrl(url: String, headers: Map<String, String> = emptyMap())
    fun pause()
    fun resume()
    fun seekToSec(positionSec: Float)
    fun stop()
    fun currentPositionSec(): Float
    fun isPlaying(): Boolean
    fun release()
    fun applyAudioEffects(
        eqEnabled: Boolean,
        eqBandsDb: List<Float>,
        replayGainEnabled: Boolean,
        targetLufs: Float,
        toleranceLufs: Float
    ) {}
    var onPrepared: (() -> Unit)?
        get() = null
        set(_) {}
    var onCompletion: (() -> Unit)?
    var onError: ((String) -> Unit)?
    var onPrematureEof: ((Float) -> Unit)?
        get() = null
        set(_) {}
    var onPauseRequestedBySystem: ((String) -> Unit)?
        get() = null
        set(_) {}
}

/**
 * In-memory no-op [AudioEngine] used by unit tests and offline/demo fallback mode.
 */
class NoOpAudioEngine : AudioEngine {
    private var playing = false
    private var posSec = 0f

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((String) -> Unit)? = null
    override var onPrematureEof: ((Float) -> Unit)? = null
    override var onPauseRequestedBySystem: ((String) -> Unit)? = null

    override fun playUrl(url: String, headers: Map<String, String>) {
        posSec = 0f
        playing = true
        onPrepared?.invoke()
    }

    override fun pause() {
        playing = false
    }

    override fun resume() {
        playing = true
    }

    override fun seekToSec(positionSec: Float) {
        posSec = positionSec.coerceAtLeast(0f)
    }

    override fun stop() {
        playing = false
        posSec = 0f
    }

    override fun currentPositionSec(): Float = posSec

    override fun isPlaying(): Boolean = playing

    override fun release() {
        playing = false
    }
}
