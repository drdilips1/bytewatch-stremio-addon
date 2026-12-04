package com.cinemora.app.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cinemora.app.core.data.playback.PlaybackEntry
import com.cinemora.app.core.player.PlayerActivity

/** A played item with its progress: used by Continue Watching and Recently Played. */
@Composable
fun PlaybackRow(entry: PlaybackEntry, onPlay: () -> Unit, onRemove: (() -> Unit)?, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surface).pressable(onPlay).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(c.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, "Play", tint = c.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val status = when {
                entry.finished -> "Watched"
                entry.durationMs > 0 -> "${PlayerActivity.formatTime(entry.positionMs)} of ${PlayerActivity.formatTime(entry.durationMs)}"
                else -> "Started"
            }
            Text("${entry.origin}  ·  $status", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
            if (!entry.finished && entry.durationMs > 0) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(c.outline)) {
                    Box(Modifier.fillMaxWidth(entry.progress).fillMaxHeight().background(c.primary))
                }
            }
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, "Remove", tint = c.onSurfaceVariant) }
    }
}
