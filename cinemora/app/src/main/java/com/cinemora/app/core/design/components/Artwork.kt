package com.cinemora.app.core.design.components

import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Remote artwork over a placeholder: a soft gradient with the title's name always sits underneath,
 * so a card is never blank while loading, offline, or if an image fails. The image fades in on success.
 */
@Composable
fun Artwork(
    url: String?,
    fallbackText: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showFallbackText: Boolean = true,
    /** Pixel width to request from hosts that can resize, 0 for as-is. */
    requestWidth: Int = 0,
) {
    var shown by remember(url) { mutableStateOf(false) }
    // A failed image keeps being retried, waiting longer each time, for as long as it is on screen.
    // If Cinemeta's server has none, another source (TMDB, with the user's key) is asked once.
    var attempt by remember(url) { mutableStateOf(0) }
    var alternative by remember(url) { mutableStateOf<String?>(null) }
    var askedAlternative by remember(url) { mutableStateOf(false) }
    val model = remember(url, requestWidth, alternative) { ImageUrls.sized(alternative ?: url, requestWidth) }
    val retry = remember(url) { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(280), label = "artwork")
    Box(modifier.background(placeholderBrush(fallbackText)), contentAlignment = Alignment.Center) {
        if (showFallbackText) {
            Text(
                fallbackText,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp),
            )
        }
        if (model != null) key(model, attempt) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                onSuccess = { shown = true },
                onError = { e ->
                    Log.w("Artwork", "Image failed: $model", e.result.throwable)
                    retry.value = true
                },
            )
        }
        LaunchedEffect(retry.value) {
            if (!retry.value) return@LaunchedEffect
            if (!askedAlternative && alternative == null && ArtworkFallback.parse(url) != null) {
                askedAlternative = true
                ArtworkFallback.alternative(url)?.let { alternative = it; retry.value = false; return@LaunchedEffect }
            }
            kotlinx.coroutines.delay(ArtworkFallback.backoffMs(attempt))
            retry.value = false
            attempt++
        }
    }
}

/** Deterministic per-title gradient so placeholders feel intentional rather than empty. */
private fun placeholderBrush(seed: String): Brush {
    val hues = listOf(
        Color(0xFF2B2440) to Color(0xFF15131F),
        Color(0xFF1F3038) to Color(0xFF10181C),
        Color(0xFF3A2A22) to Color(0xFF1A1310),
        Color(0xFF2C2F3F) to Color(0xFF13141B),
        Color(0xFF33242E) to Color(0xFF171015),
    )
    val (a, b) = hues[(seed.hashCode() and 0x7fffffff) % hues.size]
    return Brush.linearGradient(listOf(a, b))
}

/** Animated loading block. */
@Composable
fun Shimmer(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val alpha by t.animateFloat(
        initialValue = 0.35f, targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "alpha",
    )
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha), MaterialTheme.shapes.medium))
}
