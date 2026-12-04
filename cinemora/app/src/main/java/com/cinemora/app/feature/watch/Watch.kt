package com.cinemora.app.feature.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.cinemora.app.core.design.components.EmptyState
import com.cinemora.app.core.design.components.ScreenTitle

/** Playback hub. The player, sessions and history arrive with Phase 2; until then this is honest about it. */
@Composable
fun WatchContent(contentPadding: PaddingValues, onDiscover: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(bottom = contentPadding.calculateBottomPadding())) {
        ScreenTitle("Watch")
        EmptyState(
            icon = Icons.Filled.PlayArrow,
            title = "Nothing playing yet",
            message = "Your player, current session and recently played titles will live here once playback sources are connected.",
            actionLabel = "Find something to watch",
            onAction = onDiscover,
        )
    }
}
