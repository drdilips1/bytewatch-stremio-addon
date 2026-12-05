package com.cinemora.app.core.design.components

import androidx.compose.material.icons.automirrored.filled.ArrowBack

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cinemora.app.core.design.Cinemora

/** Large page title used by the top-level tabs (Discover, Watch, Library, Settings). */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, inset: Boolean = true) {
    val s = Cinemora.spacing
    val h = if (inset) s.screen else 0.dp
    Column(modifier.statusBarsPadding().padding(start = h, end = h, top = s.lg, bottom = s.md)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    val s = Cinemora.spacing
    Column(modifier.padding(start = s.screen, end = s.screen, bottom = s.md)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Rounded selectable pill used for genres, decades and filters. */
@Composable
fun Pill(text: String, selected: Boolean = false, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) c.primary else c.surfaceVariant, label = "pill")
    val fg by animateColorAsState(if (selected) c.onPrimary else c.onSurface, label = "pillText")
    Box(
        modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = fg) }
}

/** Two to four mutually exclusive options in one capsule. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(CircleShape)
            .background(c.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val isSel = option == selected
            val bg by animateColorAsState(if (isSel) c.onSurface.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0f), label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onSelect(option) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSel) c.onSurface else c.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(c.surfaceVariant)
                .border(BorderStroke(1.dp, c.outline), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = c.primary, modifier = Modifier.size(30.dp)) }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Couldn’t load this", style = MaterialTheme.typography.titleMedium, color = c.onBackground)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = c.surfaceVariant, contentColor = c.onSurface)) {
            Text("Try again")
        }
    }
}

/** Grouped settings card. */
@Composable
fun SettingsCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(horizontal = s.screen)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surface)
                .border(BorderStroke(1.dp, c.outline.copy(alpha = 0.6f)), MaterialTheme.shapes.large)
                .padding(vertical = 6.dp),
        ) { content() }
    }
}

/**
 * A settings section that folds away: a tappable header (name, a one-line summary of what's inside, a turning
 * chevron) and, when open, the section's rows in the same card.
 */
@Composable
fun CollapsibleCard(title: String, summary: String?, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val s = Cinemora.spacing
    val c = MaterialTheme.colorScheme
    val turn by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, androidx.compose.animation.core.tween(220), label = "chevron")
    Column(
        modifier.padding(horizontal = s.screen).fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surface)
            .border(BorderStroke(1.dp, c.outline.copy(alpha = 0.6f)), MaterialTheme.shapes.large),
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Close $title" else "Open $title", onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Open" else "Closed" }
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, null, tint = c.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
        androidx.compose.animation.AnimatedVisibility(expanded, enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()) {
            Column {
                androidx.compose.material3.HorizontalDivider(color = c.outline.copy(alpha = 0.4f), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 18.dp))
                Column(Modifier.padding(vertical = 6.dp)) { content() }
            }
        }
    }
}

/** Title row with a back arrow, for screens opened from a tab. */
@Composable
fun BackHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier.statusBarsPadding().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.IconButton(onClick = onBack) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Back",
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
    }
}
