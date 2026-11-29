package com.oriole.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Display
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
 * native NetEase Cloud backend, AudioEngine, and 120Hz display refresh hints.
 */
class MainActivity : ComponentActivity() {

    private var activeStateHolder: PlayerStateHolder? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        requestHighestRefreshRate()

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
    }

    override fun onResume() {
        super.onResume()
        requestHighestRefreshRate()
    }

    override fun onDestroy() {
        super.onDestroy()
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
            cookie = initialSession.netEaseCookie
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
