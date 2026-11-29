package com.oriole.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.PerformanceHintManager
import android.os.Process
import android.view.Choreographer
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.oriole.app.backend.audio.AndroidAudioEngine
import com.oriole.app.backend.core.AggregatedMusicRepository
import com.oriole.app.backend.net.UrlConnectionHttpClient
import com.oriole.app.backend.netease.NetEaseApiClient
import com.oriole.app.backend.netease.NetEaseMusicProvider
import com.oriole.app.backend.storage.SharedPreferencesStore
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.ThemePreference
import com.oriole.app.ui.theme.OrioleTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Single edge-to-edge activity hosting the Oriole Compose hierarchy,
 * native NetEase Cloud backend, AudioEngine, 120Hz display hints, unbuffered touch
 * dispatch, and Android ADPF frame-timing hints for MediaTek/HyperOS scheduling.
 */
class MainActivity : ComponentActivity() {

    private var activeStateHolder: PlayerStateHolder? = null
    private var hintSession: PerformanceHintManager.Session? = null
    private var isFrameCallbackActive = false
    private var interactionBoostUntilNanos = 0L
    private var lastFrameNanos = 0L

    private val adpfFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val session = hintSession
                if (session != null && lastFrameNanos > 0L) {
                    val actualNs = (frameTimeNanos - lastFrameNanos).coerceIn(500_000L, 16_000_000L)
                    session.reportActualWorkDuration(actualNs)
                }
            }
            lastFrameNanos = frameTimeNanos
            if (System.nanoTime() < interactionBoostUntilNanos) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isFrameCallbackActive = false
                lastFrameNanos = 0L
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        requestHighestRefreshRate()
        initAdpfHintSession()

        val stateHolder = createStateHolder().also { activeStateHolder = it }

        setContent {
            // Only recompose MainActivity when theme or animation preset actually changes.
            val themeConfig by remember(stateHolder) {
                stateHolder.uiState
                    .map { it.settings.themePreference to it.settings.animationSpeedPreset }
                    .distinctUntilChanged()
            }.collectAsState(initial = ThemePreference.LIGHT to AnimationSpeedPreset.NORMAL)

            // Live 250ms playback ticker mutates only StateFlow<Float> playbackPositionSec.
            LaunchedEffect(stateHolder) {
                while (true) {
                    delay(250L)
                    stateHolder.tickPlayback(0.25f)
                }
            }

            OrioleTheme(
                themePreference = themeConfig.first,
                animationSpeedPreset = themeConfig.second
            ) {
                OrioleApp(stateHolder = stateHolder)
            }
        }

        requestUnbufferedTouch()
    }

    override fun onResume() {
        super.onResume()
        requestHighestRefreshRate()
        requestUnbufferedTouch()
    }

    override fun onPause() {
        super.onPause()
        Choreographer.getInstance().removeFrameCallback(adpfFrameCallback)
        isFrameCallbackActive = false
        lastFrameNanos = 0L
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            ) {
                window.decorView.requestUnbufferedDispatch(ev)
            }
            if (ev.actionMasked == MotionEvent.ACTION_DOWN ||
                ev.actionMasked == MotionEvent.ACTION_MOVE ||
                ev.actionMasked == MotionEvent.ACTION_UP
            ) {
                boostInteractionFrames()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        super.onDestroy()
        Choreographer.getInstance().removeFrameCallback(adpfFrameCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { hintSession?.close() }
            hintSession = null
        }
        if (isFinishing) {
            activeStateHolder?.release()
            activeStateHolder = null
        }
    }

    private fun createStateHolder(): PlayerStateHolder {
        val preferencesStore = SharedPreferencesStore(applicationContext)
        val initialSession = preferencesStore.loadSession()
        val httpClient = UrlConnectionHttpClient()
        val netEaseClient = NetEaseApiClient(
            httpClient = httpClient,
            baseUrl = initialSession.netEaseBaseUrl,
            cookie = initialSession.netEaseCookie,
            connectionMode = initialSession.connectionMode
        )
        val netEaseProvider = NetEaseMusicProvider(netEaseClient)
        val repository = AggregatedMusicRepository(providers = listOf(netEaseProvider))
        val audioEngine = AndroidAudioEngine()
        val backendScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        return PlayerStateHolder(
            repository = repository,
            netEaseClient = netEaseClient,
            audioEngine = audioEngine,
            preferencesStore = preferencesStore,
            scope = backendScope
        )
    }

    private fun initAdpfHintSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(PerformanceHintManager::class.java) ?: return
            hintSession = runCatching {
                manager.createHintSession(
                    intArrayOf(Process.myTid()),
                    8_333_333L // 120 Hz frame budget
                )
            }.getOrNull()
        }
    }

    private fun boostInteractionFrames() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hintSession == null) return
        interactionBoostUntilNanos = System.nanoTime() + 450_000_000L
        if (!isFrameCallbackActive) {
            isFrameCallbackActive = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(adpfFrameCallback)
        }
    }

    private fun requestUnbufferedTouch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
    }

    private fun requestHighestRefreshRate() {
        val activeDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val currentMode = activeDisplay?.mode
        if (currentMode != null) {
            val matchingModes = activeDisplay.supportedModes.filter { mode ->
                mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight
            }
            val bestMode = (matchingModes.ifEmpty { activeDisplay.supportedModes.toList() })
                .maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                val attrs = window.attributes
                if (attrs.preferredDisplayModeId != bestMode.modeId ||
                    attrs.preferredRefreshRate != bestMode.refreshRate
                ) {
                    attrs.preferredDisplayModeId = bestMode.modeId
                    attrs.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = attrs
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.decorView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            window.setFrameRateBoostOnTouchEnabled(true)
            window.setFrameRatePowerSavingsBalanced(false)
        }
    }
}
