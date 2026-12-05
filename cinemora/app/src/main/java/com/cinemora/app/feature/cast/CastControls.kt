package com.cinemora.app.feature.cast

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cinemora.app.R
import com.cinemora.app.core.cast.CastState
import com.cinemora.app.core.design.components.Artwork

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun posterOf(key: String) = key.takeIf { it.startsWith("tt") }?.substringBefore(':')?.let { "https://images.metahub.space/poster/medium/$it/img" }

@Composable
private fun PauseIcon(): ImageVector = ImageVector.vectorResource(R.drawable.ic_pause)

/** A slim bar above the tabs while something is casting: what, where, play/pause. Tap for the full controls. */
@Composable
fun CastMiniBar(state: CastState, onOpen: () -> Unit, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().background(c.surfaceContainerHigh).clickable(onClick = onOpen)) {
        val frac = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(2.dp), color = c.primary, trackColor = c.surfaceVariant)
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(32.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.extraSmall).background(c.surfaceVariant)) {
                Artwork(posterOf(state.key), state.title, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(state.title, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_cast), null, tint = c.primary, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(state.error ?: state.device, style = MaterialTheme.typography.labelSmall, color = if (state.error != null) c.error else c.onSurfaceVariant, maxLines = 1)
                }
            }
            IconButton(onClick = onToggle) {
                if (state.buffering) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (state.playing) Icon(PauseIcon(), "Pause", tint = c.onSurface)
                else Icon(Icons.Filled.PlayArrow, "Play", tint = c.onSurface)
            }
        }
    }
}

/** Full Cast controls: artwork, seek bar, skip, play/pause and stop. */
@Composable
fun CastController(
    state: CastState,
    seekStepMs: Long,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onStop: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    BackHandler(onBack = onClose)
    var dragging by remember { mutableStateOf<Float?>(null) }
    Box(Modifier.fillMaxSize().background(c.background).clickable(enabled = false) {}) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close", tint = c.onBackground) }
                Spacer(Modifier.weight(1f))
                Icon(ImageVector.vectorResource(R.drawable.ic_cast), null, tint = c.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Casting to ${state.device}", style = MaterialTheme.typography.labelLarge, color = c.primary)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.weight(0.5f))
            Box(Modifier.widthIn(max = 240.dp).fillMaxWidth(0.62f).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.large).background(c.surfaceVariant)) {
                Artwork(posterOf(state.key), state.title, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(24.dp))
            Text(state.title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            state.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.error, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.weight(0.4f))
            val dur = state.durationMs.coerceAtLeast(1)
            Slider(
                value = dragging ?: (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { onSeekTo((it * dur).toLong()) }; dragging = null },
                enabled = state.durationMs > 0,
                colors = SliderDefaults.colors(thumbColor = c.primary, activeTrackColor = c.primary),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Position" },
            )
            Row(Modifier.fillMaxWidth()) {
                Text(time(dragging?.let { (it * dur).toLong() } ?: state.positionMs), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(if (state.durationMs > 0) time(state.durationMs) else "", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                IconButton(onClick = { onSeekBy(-seekStepMs) }, modifier = Modifier.size(56.dp)) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_replay), "Back ${seekStepMs / 1000} seconds", tint = c.onBackground, modifier = Modifier.size(32.dp))
                }
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(c.primary).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.buffering) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = c.onPrimary)
                    else if (state.playing) Icon(PauseIcon(), "Pause", tint = c.onPrimary, modifier = Modifier.size(36.dp))
                    else Icon(Icons.Filled.PlayArrow, "Play", tint = c.onPrimary, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = { onSeekBy(seekStepMs) }, modifier = Modifier.size(56.dp)) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_forward), "Forward ${seekStepMs / 1000} seconds", tint = c.onBackground, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.weight(0.6f))
            OutlinedButton(onClick = onStop, modifier = Modifier.padding(bottom = 24.dp)) {
                Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Stop casting")
            }
        }
    }
}
