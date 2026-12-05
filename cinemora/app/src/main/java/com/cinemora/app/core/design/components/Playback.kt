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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
        if (entry.artwork != null) {
            Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                Artwork(entry.artwork, entry.displayName, Modifier.fillMaxSize(), showFallbackText = false)
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Play", tint = c.primary)
            }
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

/** "1h 28m left" / "12m left". */
fun remainingLabel(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(1)
    return if (m >= 60) "${m / 60}h ${m % 60}m left" else "${m}m left"
}

/** Cover card for the Continue Watching row: artwork, progress along the bottom, what's left underneath. */
/**
 * Continue Watching / Continue Series card: a poster the same size as the other rows, with a corner tag,
 * a thin progress line and one line of detail underneath.
 */
@Composable
fun ProgressPosterCard(
    poster: String?,
    name: String,
    tag: String?,
    progress: Float?,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: androidx.compose.ui.unit.Dp? = com.cinemora.app.core.design.Cinemora.spacing.poster,
    onLongClick: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    Column((if (width != null) modifier.width(width) else modifier.fillMaxWidth()).pressable(onClick, onLongClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small)) {
            Artwork(poster, name, Modifier.fillMaxSize(), requestWidth = ImageUrls.POSTER)
            if (tag != null) {
                Text(
                    tag, style = MaterialTheme.typography.labelMedium, color = Color.White,
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            if (progress != null) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))).padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 8.dp)) {
                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(c.primary))
                    }
                }
            }
        }
        Text(name, style = MaterialTheme.typography.titleSmall, color = c.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A played item as a cover for the Watch grid: the poster (or a title card for files and links without one),
 * progress on the cover, how far in underneath. Long-press offers Remove.
 */
@Composable
fun PlaybackCover(entry: PlaybackEntry, onPlay: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val menuState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val menu = menuState.value
    Box(modifier) {
        ProgressPosterCard(
            poster = entry.poster, name = entry.displayName,
            tag = entry.episode?.let { (s, e) -> "S$s E$e" },
            progress = if (!entry.finished && entry.durationMs > 0) entry.progress else null,
            detail = when {
                entry.finished -> "Watched"
                entry.durationMs > 0 -> remainingLabel(entry.remainingMs)
                else -> entry.origin
            },
            onClick = onPlay, width = null, onLongClick = { menuState.value = true },
        )
        androidx.compose.material3.DropdownMenu(menu, { menuState.value = false }) {
            androidx.compose.material3.DropdownMenuItem({ Text("Play") }, onClick = { menuState.value = false; onPlay() })
            androidx.compose.material3.DropdownMenuItem({ Text("Remove from Watch") }, onClick = { menuState.value = false; onRemove() })
        }
    }
}

@Composable
fun ContinueCard(entry: PlaybackEntry, onPlay: () -> Unit, modifier: Modifier = Modifier, poster: String? = entry.poster) {
    ProgressPosterCard(
        poster = poster, name = entry.displayName,
        tag = entry.episode?.let { (s, e) -> "S$s E$e" },
        progress = if (entry.durationMs > 0) entry.progress else null,
        detail = if (entry.durationMs > 0) remainingLabel(entry.remainingMs) else entry.origin,
        onClick = onPlay, modifier = modifier,
    )
}
