package com.oriole.app.backend.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRouting
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.oriole.app.backend.storage.AppLogger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Android [MediaPlayer]-backed [AudioEngine] running lifecycle calls on a dedicated
 * [HandlerThread] to avoid main-thread audio stalls, holding audio focus, partial wake lock,
 * and Wi-Fi lock across transitions, plus hardware EQ and ReplayGain DSP.
 */
class AndroidAudioEngine(
    context: Context
) : AudioEngine {

    private val appContext = context.applicationContext
    private val audioThread = HandlerThread("Oriole-Audio").apply { start() }
    private val audioHandler = Handler(audioThread.looper)
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)
    private var wifiLock: WifiManager.WifiLock? = null
    private val musicAttributes = AudioAttributes.Builder()
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .build()

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var isPrepared: Boolean = false

    private var pendingSeekMs: Int? = null
    private var desiredPlaying: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private var eqEnabled: Boolean = false
    private var eqBandsDb: List<Float> = List(10) { 0f }
    private var replayGainEnabled: Boolean = false
    private var replayGainTargetLufs: Float = -18f
    private var replayGainToleranceLufs: Float = 2f

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((String) -> Unit)? = null
    override var onPrematureEof: ((Float) -> Unit)? = null
    override var onPauseRequestedBySystem: ((String) -> Unit)? = null

    private val knownOutputDeviceIds = LinkedHashSet<Int>()
    @Volatile
    private var deviceCallbackRegisteredAtMs: Long = 0L
    @Volatile
    private var lastRoutedDeviceId: Int? = null
    @Volatile
    private var lastOutputSwitchPauseAtMs: Long = 0L
    private var isSystemCallbacksRegistered: Boolean = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                runOnAudio {
                    pauseForOutputDeviceSwitch("becoming_noisy")
                }
            }
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            handleOutputDevicesChanged(addedDevices, isAdded = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            handleOutputDevicesChanged(removedDevices, isAdded = false)
        }
    }

    private val routingListener = AudioRouting.OnRoutingChangedListener { routing ->
        val newId = routing.routedDevice?.id ?: return@OnRoutingChangedListener
        runOnAudio {
            val mp = mediaPlayer ?: return@runOnAudio
            if (routing !== mp) return@runOnAudio
            val prevId = lastRoutedDeviceId
            lastRoutedDeviceId = newId
            if (prevId != null && prevId != newId && desiredPlaying && isPrepared) {
                pauseForOutputDeviceSwitch("audio_route_changed")
            }
        }
    }

    init {
        registerOutputDeviceListeners()
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runOnAudio {
                    mediaPlayer?.let { mp ->
                        if (isPrepared) {
                            runCatching { mp.setVolume(0.35f, 0.35f) }
                        }
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runOnAudio {
                    mediaPlayer?.let { mp ->
                        if (isPrepared) {
                            applyVolumeAndLoudness(mp)
                        }
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                AppLogger.w("Audio", "Audio focus changed: $change")
            }
        }
    }

    override fun playUrl(url: String, headers: Map<String, String>) {
        runOnAudio {
            playUrlOnAudioThread(url, headers)
        }
    }

    private fun playUrlOnAudioThread(url: String, headers: Map<String, String>) {
        if (url.isBlank()) {
            AppLogger.w("Audio", "playUrl rejected blank URL")
            onError?.invoke("Empty stream URL")
            return
        }
        releasePlayerInternal()
        isPrepared = false
        pendingSeekMs = null
        lastRoutedDeviceId = null
        desiredPlaying = true

        val player = MediaPlayer().apply {
            setAudioAttributes(musicAttributes)
            runCatching { setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK) }
            runCatching { addOnRoutingChangedListener(routingListener, audioHandler) }
            setOnPreparedListener { mp ->
                if (mp !== mediaPlayer) return@setOnPreparedListener
                isPrepared = true
                pendingSeekMs?.let { targetMs ->
                    runCatching { mp.seekTo(targetMs) }
                    pendingSeekMs = null
                }
                attachAndApplyEffects(mp)
                if (desiredPlaying) {
                    requestAudioFocus()
                    runCatching { mp.start() }
                    lastRoutedDeviceId = runCatching { mp.routedDevice?.id }.getOrNull()
                    audioHandler.postDelayed({
                        if (mp === mediaPlayer && isPrepared && desiredPlaying) {
                            val playingNow = runCatching { mp.isPlaying }.getOrDefault(false)
                            if (!playingNow) {
                                AppLogger.w("Audio", "MediaPlayer silent 180ms after prepare — retrying start()")
                                requestAudioFocus()
                                runCatching { mp.start() }
                                val retryPlaying = runCatching { mp.isPlaying }.getOrDefault(false)
                                if (!retryPlaying) {
                                    desiredPlaying = false
                                    isPrepared = false
                                    releaseWifiLock()
                                    onError?.invoke("Audio failed to start after prepare")
                                }
                            }
                        }
                    }, 180L)
                }
                AppLogger.i("Audio", "Stream prepared (duration=${runCatching { mp.duration }.getOrDefault(0)}ms)")
                onPrepared?.invoke()
            }
            setOnCompletionListener { mp ->
                if (mp !== mediaPlayer) return@setOnCompletionListener
                val curPos = runCatching { mp.currentPosition }.getOrDefault(0)
                val dur = runCatching { mp.duration }.getOrDefault(0)
                releaseWifiLock()
                when {
                    !isPrepared || (curPos < 1500 && dur > 5000) -> {
                        desiredPlaying = false
                        isPrepared = false
                        val msg = "Premature stream EOF at ${curPos}ms"
                        AppLogger.w("Audio", msg)
                        onError?.invoke(msg)
                    }
                    dur > 10_000 && curPos < dur - 5_000 -> {
                        desiredPlaying = false
                        isPrepared = false
                        val msg = "Premature mid-stream EOF at ${curPos}ms/${dur}ms"
                        AppLogger.w("Audio", msg)
                        onPrematureEof?.invoke(curPos / 1000f)
                    }
                    else -> {
                        desiredPlaying = false
                        AppLogger.i("Audio", "Track completed at ${curPos}ms/${dur}ms")
                        onCompletion?.invoke()
                    }
                }
            }
            setOnErrorListener { mp, what, extra ->
                if (mp !== mediaPlayer) return@setOnErrorListener true
                desiredPlaying = false
                isPrepared = false
                releaseWifiLock()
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
                acquireWifiLock()
                AppLogger.i("Audio", "Preparing remote stream (${url.substringBefore('?')})")
                val mergedHeaders = LinkedHashMap<String, String>().apply {
                    put("User-Agent", DESKTOP_UA)
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                    }
                }
                player.setDataSource(appContext, Uri.parse(url), mergedHeaders)
            } else {
                releaseWifiLock()
                AppLogger.i("Audio", "Preparing local cached audio ($url)")
                player.setDataSource(url)
            }
            player.prepareAsync()
        }.onFailure { err ->
            if (player === mediaPlayer) {
                desiredPlaying = false
                isPrepared = false
                releaseWifiLock()
            }
            AppLogger.e("Audio", "Failed to prepare stream", err)
            onError?.invoke(err.message ?: "Failed to prepare audio stream")
        }
    }

    override fun pause() {
        runOnAudio {
            desiredPlaying = false
            releaseWifiLock()
            val mp = mediaPlayer ?: return@runOnAudio
            if (isPrepared) {
                runCatching {
                    if (mp.isPlaying) mp.pause()
                }
            }
        }
    }

    override fun resume() {
        runOnAudio {
            desiredPlaying = true
            acquireWifiLock()
            val mp = mediaPlayer ?: return@runOnAudio
            if (isPrepared) {
                requestAudioFocus()
                runCatching {
                    if (!mp.isPlaying) mp.start()
                }
                lastRoutedDeviceId = runCatching { mp.routedDevice?.id }.getOrNull()
            }
        }
    }

    override fun seekToSec(positionSec: Float) {
        val targetMs = (positionSec.coerceAtLeast(0f) * 1000f).toInt()
        runOnAudio {
            val mp = mediaPlayer ?: return@runOnAudio
            if (isPrepared) {
                runCatching { mp.seekTo(targetMs) }
            } else {
                pendingSeekMs = targetMs
            }
        }
    }

    override fun stop() {
        runOnAudio {
            desiredPlaying = false
            isPrepared = false
            pendingSeekMs = null
            releasePlayerInternal()
            releaseWifiLock()
            abandonAudioFocus()
        }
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
        unregisterOutputDeviceListeners()
        runOnAudio {
            desiredPlaying = false
            isPrepared = false
            releasePlayerInternal()
            releaseWifiLock()
            abandonAudioFocus()
            audioThread.quitSafely()
        }
    }

    private fun registerOutputDeviceListeners() {
        if (isSystemCallbacksRegistered) return
        isSystemCallbacksRegistered = true
        runCatching {
            val existing = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            synchronized(knownOutputDeviceIds) {
                knownOutputDeviceIds.clear()
                existing.filter { it.isSink }.forEach { knownOutputDeviceIds.add(it.id) }
            }
            deviceCallbackRegisteredAtMs = SystemClock.elapsedRealtime()
            audioManager?.registerAudioDeviceCallback(deviceCallback, audioHandler)
        }
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(noisyReceiver, filter)
            }
        }
    }

    private fun unregisterOutputDeviceListeners() {
        if (!isSystemCallbacksRegistered) return
        isSystemCallbacksRegistered = false
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
    }

    private fun handleOutputDevicesChanged(devices: Array<out AudioDeviceInfo>, isAdded: Boolean) {
        val elapsedSinceReg = SystemClock.elapsedRealtime() - deviceCallbackRegisteredAtMs
        var genuineSwitch = false
        synchronized(knownOutputDeviceIds) {
            for (device in devices) {
                if (!device.isSink) continue
                val changed = if (isAdded) {
                    knownOutputDeviceIds.add(device.id)
                } else {
                    knownOutputDeviceIds.remove(device.id)
                }
                if (changed && isRoutableExternalOutput(device.type)) {
                    genuineSwitch = true
                }
            }
        }
        if (elapsedSinceReg >= 500L && genuineSwitch && desiredPlaying) {
            pauseForOutputDeviceSwitch(if (isAdded) "audio_device_added" else "audio_device_removed")
        }
    }

    private fun isRoutableExternalOutput(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HEARING_AID -> true
        else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    type == AudioDeviceInfo.TYPE_BLE_BROADCAST) ||
                type == AudioDeviceInfo.TYPE_HDMI_EARC)
    }

    private fun pauseForOutputDeviceSwitch(reason: String) {
        if (!desiredPlaying) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastOutputSwitchPauseAtMs < 400L) return
        lastOutputSwitchPauseAtMs = now
        desiredPlaying = false
        releaseWifiLock()
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            runCatching {
                if (mp.isPlaying) mp.pause()
            }
        }
        AppLogger.i("Audio", "Paused playback due to output device switch ($reason)")
        onPauseRequestedBySystem?.invoke(reason)
    }

    override fun applyAudioEffects(
        eqEnabled: Boolean,
        eqBandsDb: List<Float>,
        replayGainEnabled: Boolean,
        targetLufs: Float,
        toleranceLufs: Float
    ) {
        val bandsCopy = eqBandsDb.take(10)
        runOnAudio {
            this.eqEnabled = eqEnabled
            this.eqBandsDb = if (bandsCopy.size == 10) bandsCopy else List(10) { idx ->
                bandsCopy.getOrElse(idx) { 0f }
            }
            this.replayGainEnabled = replayGainEnabled
            this.replayGainTargetLufs = targetLufs
            this.replayGainToleranceLufs = toleranceLufs
            val mp = mediaPlayer
            if (mp != null && isPrepared) {
                attachAndApplyEffects(mp)
            }
        }
    }

    private fun attachAndApplyEffects(mp: MediaPlayer) {
        val sessionId = runCatching { mp.audioSessionId }.getOrDefault(0)
        if (sessionId <= 0) return

        if (equalizer == null) {
            equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
        }
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = eqEnabled
                if (eqEnabled) {
                    val bandCount = eq.numberOfBands.toInt()
                    val range = eq.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    for (b in 0 until bandCount) {
                        val centerHz = (eq.getCenterFreq(b.toShort()) / 1000.0).coerceAtLeast(20.0)
                        val db = interpolateIsoBandDb(centerHz, eqBandsDb)
                        val mb = (db * 100f).roundToInt().coerceIn(minMb, maxMb)
                        eq.setBandLevel(b.toShort(), mb.toShort())
                    }
                }
            }
        }

        if (loudnessEnhancer == null) {
            loudnessEnhancer = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        }
        applyVolumeAndLoudness(mp)
    }

    private fun applyVolumeAndLoudness(mp: MediaPlayer) {
        if (!replayGainEnabled) {
            runCatching { loudnessEnhancer?.enabled = false }
            runCatching { mp.setVolume(1f, 1f) }
            return
        }
        val tol = replayGainToleranceLufs.coerceIn(0.5f, 6f)
        val rawDeltaDb = replayGainTargetLufs - (-14f)
        if (rawDeltaDb < 0f) {
            runCatching { loudnessEnhancer?.enabled = false }
            val attenDb = rawDeltaDb.coerceAtLeast(-12f)
            val vol = 10.0.pow(attenDb / 20.0).toFloat().coerceIn(0.15f, 1f)
            runCatching { mp.setVolume(vol, vol) }
        } else {
            runCatching { mp.setVolume(1f, 1f) }
            val boostDb = rawDeltaDb.coerceAtMost(tol + 4f)
            runCatching {
                loudnessEnhancer?.apply {
                    setTargetGain((boostDb * 100f).roundToInt())
                    enabled = boostDb > 0.1f
                }
            }
        }
    }

    private fun interpolateIsoBandDb(centerHz: Double, bandsDb: List<Float>): Float {
        if (bandsDb.isEmpty()) return 0f
        if (centerHz <= ISO_FREQS_HZ.first()) return bandsDb.first()
        if (centerHz >= ISO_FREQS_HZ.last()) return bandsDb.last()
        val logTarget = ln(centerHz)
        for (i in 0 until ISO_FREQS_HZ.lastIndex) {
            val f0 = ISO_FREQS_HZ[i]
            val f1 = ISO_FREQS_HZ[i + 1]
            if (centerHz >= f0 && centerHz <= f1) {
                val l0 = ln(f0)
                val l1 = ln(f1)
                val t = if (abs(l1 - l0) > 1e-6) ((logTarget - l0) / (l1 - l0)).toFloat() else 0f
                val db0 = bandsDb.getOrElse(i) { 0f }
                val db1 = bandsDb.getOrElse(i + 1) { 0f }
                return db0 + (db1 - db0) * t
            }
        }
        return 0f
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(musicAttributes)
            .setOnAudioFocusChangeListener(focusListener, audioHandler)
            .build()
            .also { audioFocusRequest = it }
        runCatching { manager.requestAudioFocus(req) }
    }

    private fun abandonAudioFocus() {
        val req = audioFocusRequest ?: return
        audioFocusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
    }

    private fun releasePlayerInternal() {
        runCatching {
            equalizer?.release()
            equalizer = null
        }
        runCatching {
            loudnessEnhancer?.release()
            loudnessEnhancer = null
        }
        val mp = mediaPlayer ?: return
        mediaPlayer = null
        lastRoutedDeviceId = null
        runCatching { mp.removeOnRoutingChangedListener(routingListener) }
        runCatching {
            mp.setOnPreparedListener(null)
            mp.setOnCompletionListener(null)
            mp.setOnErrorListener(null)
            mp.setOnInfoListener(null)
        }
        runCatching { mp.reset() }
        runCatching { mp.release() }
    }

    private fun acquireWifiLock() {
        val lock = wifiLock ?: run {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiManager?.createWifiLock(mode, "Oriole:AudioStream")?.also {
                it.setReferenceCounted(false)
                wifiLock = it
            }
        }
        runCatching {
            if (lock != null && !lock.isHeld) {
                lock.acquire()
            }
        }
    }

    private fun releaseWifiLock() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
    }

    private inline fun runOnAudio(crossinline block: () -> Unit) {
        if (Looper.myLooper() == audioThread.looper) {
            block()
        } else {
            audioHandler.post { block() }
        }
    }

    private companion object {
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        val ISO_FREQS_HZ = doubleArrayOf(
            31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0
        )
    }
}
