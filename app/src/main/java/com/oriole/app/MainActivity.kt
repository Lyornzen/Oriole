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
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.ThemePreference
import com.oriole.app.ui.theme.OrioleTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Single edge-to-edge activity hosting the Oriole Compose hierarchy.
 * Explicitly requests the display's highest supported refresh rate (e.g. 120Hz/144Hz)
 * and sets Android 15+ View frame-rate category hints for smooth 120Hz rendering.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        requestHighestRefreshRate()

        setContent {
            val stateHolder = remember { PlayerStateHolder() }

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
            window.decorView.setFrameRateBoostOnTouchEnabled(true)
            window.decorView.setFrameRatePowerSavingsBalanced(false)
        }
    }
}
