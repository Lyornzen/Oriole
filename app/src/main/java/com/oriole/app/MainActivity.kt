package com.oriole.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.ui.theme.OrioleTheme
import kotlinx.coroutines.delay

/**
 * Single edge-to-edge activity hosting the Oriole Compose hierarchy.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            val stateHolder = remember { PlayerStateHolder() }
            val uiState by stateHolder.uiState.collectAsState()

            // Live 250ms playback ticker matching prototype/index.html progress & lyric sync.
            LaunchedEffect(stateHolder) {
                while (true) {
                    delay(250L)
                    stateHolder.tickPlayback(0.25f)
                }
            }

            OrioleTheme(themePreference = uiState.settings.themePreference) {
                OrioleApp(stateHolder = stateHolder)
            }
        }
    }
}
