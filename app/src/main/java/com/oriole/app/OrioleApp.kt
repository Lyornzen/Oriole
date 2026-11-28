package com.oriole.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme

/**
 * Root navigation shell for Oriole.
 * Initially stubbed during Step A; will be wired to primary and player screens in Step B.
 */
@Composable
fun OrioleApp(
    stateHolder: PlayerStateHolder
) {
    val uiState by stateHolder.uiState.collectAsState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CrTheme.palette.canvas),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Oriole · ${uiState.currentSong.title}",
            style = CrTextStyles.Title,
            color = CrTheme.palette.inkPrimary
        )
    }
}
