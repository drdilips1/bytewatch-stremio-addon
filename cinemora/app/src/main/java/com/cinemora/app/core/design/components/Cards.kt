package com.cinemora.app.core.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cinemora.app.core.design.Cinemora
import com.cinemora.app.core.model.Title

/** Subtle press feedback shared by all cards. */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier = pressable(onClick, null)

/** [pressable] that also answers a long press (for a menu). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // TV remotes and keyboards: the focused card grows a little and gets an accent outline. Touch never focuses.
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else if (focused) 1.06f else 1f, label = "press")
    val ring = MaterialTheme.colorScheme.primary
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(if (focused) Modifier.border(2.dp, ring, MaterialTheme.shapes.small) else Modifier)
        .then(
            if (onLongClick == null) Modifier.clickable(interactionSource = source, indication = null, onClick = onClick)
            else Modifier.combinedClickable(interactionSource = source, indication = null, onLongClick = onLongClick, onClick = onClick)
        )
}

@Composable
fun PosterCard(title: Title, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp? = null) {
    val instance = rememberCardInstance()
    Column(
        (if (width != null) modifier.width(width) else modifier.fillMaxWidth()).pressable { SharedArt.tapped = instance; onClick() },
    ) {
        Artwork(
            url = title.poster,
            fallbackText = title.name,
            requestWidth = ImageUrls.POSTER,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .sharedArt(SharedArt.key(title.id), enabled = SharedArt.tapped == instance)
                .clip(MaterialTheme.shapes.small),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            title.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MetaLine(title, Modifier.padding(top = 2.dp))
    }
}

/** "2024 · ★ 7.8" in a quiet tone. */
@Composable
fun MetaLine(title: Title, modifier: Modifier = Modifier) {
    val year = title.year?.take(9)
    if (year == null && title.rating == null) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (year != null) Text(year, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (year != null && title.rating != null) Text("  ·  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (title.rating != null) {
            Icon(Icons.Filled.Star, null, Modifier.height(11.dp).width(11.dp), tint = MaterialTheme.colorScheme.primary)
            Text(" %.1f".format(title.rating), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PosterRow(titles: List<Title>, onClick: (Title) -> Unit, modifier: Modifier = Modifier) {
    val s = Cinemora.spacing
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = s.screen),
        horizontalArrangement = Arrangement.spacedBy(s.md),
    ) {
        items(titles, key = { it.id }) { PosterCard(it, onClick = { onClick(it) }, width = s.poster) }
    }
}

@Composable
fun PosterRowPlaceholder(modifier: Modifier = Modifier) {
    val s = Cinemora.spacing
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = s.screen),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        userScrollEnabled = false,
    ) {
        items(6) {
            Column(Modifier.width(s.poster)) {
                Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                Spacer(Modifier.height(8.dp))
                Shimmer(Modifier.width(s.poster * 0.7f).height(12.dp))
            }
        }
    }
}

/** Wide 16:9 backdrop card with the title over a gradient. */
@Composable
fun BackdropCard(title: Title, label: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.large)
            .pressable(onClick),
    ) {
        Artwork(title.background ?: title.poster, title.name, Modifier.fillMaxSize(), showFallbackText = false, requestWidth = 780)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            if (label != null) Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp), color = Color(0xFFD6BD91))
            Spacer(Modifier.height(4.dp))
            Text(
                title.name, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = com.cinemora.app.core.design.SerifDisplay, fontWeight = FontWeight.Normal),
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(title.year, title.genres.take(2).joinToString(" · ").ifEmpty { null }, title.rating?.let { "★ %.1f".format(it) }).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
    }
}
