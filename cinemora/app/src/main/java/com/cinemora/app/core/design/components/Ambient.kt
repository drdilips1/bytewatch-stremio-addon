package com.cinemora.app.core.design.components

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.cinemora.app.core.design.Cinemora
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle

/**
 * The average colour of a piece of artwork, used for the soft ambient glow behind the home banner.
 * Loads a tiny copy (24 px), so it costs almost nothing; null until it's ready or if it fails.
 */
@Composable
fun rememberArtworkTint(url: String?): Color? {
    val context = LocalContext.current
    var tint by remember(url) { mutableStateOf(AmbientCache.get(url)) }
    LaunchedEffect(url) {
        if (url == null || tint != null) return@LaunchedEffect
        val result = SingletonImageLoader.get(context).execute(
            ImageRequest.Builder(context).data(url).size(Size(24, 24)).allowHardware(false).build()
        )
        val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return@LaunchedEffect
        tint = withContext(Dispatchers.Default) { averageColor(bitmap) }?.also { AmbientCache.put(url, it) }
    }
    return tint
}

/** Mean colour of the pixels, ignoring near-black and near-white ones that would wash the glow out. */
fun averageColor(bitmap: android.graphics.Bitmap): Color? {
    var r = 0L; var g = 0L; var b = 0L; var n = 0
    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
        val p = bitmap.getPixel(x, y)
        val pr = p shr 16 and 0xFF; val pg = p shr 8 and 0xFF; val pb = p and 0xFF
        val max = maxOf(pr, pg, pb); val min = minOf(pr, pg, pb)
        if (max < 24 || min > 235) continue
        r += pr; g += pg; b += pb; n++
    }
    if (n == 0) return null
    return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}

private object AmbientCache {
    private val map = object : LinkedHashMap<String, Color>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color>?) = size > 64
    }
    @Synchronized fun get(url: String?): Color? = url?.let { map[it] }
    @Synchronized fun put(url: String, c: Color) { map[url] = c }
}

/** Lifts a muddy average colour into a glow: enough saturation to read as a hue, never neon. */
fun Color.asGlow(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.38f, 0.75f)
    hsv[2] = hsv[2].coerceIn(0.45f, 0.85f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * The page background: the theme colour with two soft pools of light in the artwork's hue that drift
 * very slowly.
 *
 * Battery: the motion is so slow that 10 redraws a second look the same as 60 or 120, so it runs on its
 * own 10 fps clock instead of every display frame. It holds still while [moving] is false (e.g. while
 * the page scrolls), while the screen isn't in the foreground, after two minutes on the same page, and
 * when the system's animations are turned off.
 */
@Composable
fun AmbientGlow(tint: Color?, modifier: Modifier = Modifier, strength: Float = 1f, moving: Boolean = true) {
    val bg = MaterialTheme.colorScheme.background
    val dark = Cinemora.palette.dark
    val target = tint?.asGlow() ?: bg
    val color by animateColorAsState(target, tween(900), label = "ambient")
    val context = LocalContext.current
    val still = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    // Seconds of drift so far; only the draw phase reads it, so a tick redraws the canvas and nothing else.
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(8f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(moving, still, tint != null) {
        if (still || !moving || tint == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (clock.floatValue < GLOW_REST_S) {
                kotlinx.coroutines.delay(100)
                clock.floatValue += 0.1f
            }
        }
    }
    // 1.8.1: lighter than before, so the page stays deep and clean and the artwork carries the colour.
    val alpha = (if (dark) 0.20f else 0.14f) * strength
    Canvas(modifier.fillMaxSize()) {
        drawRect(bg)
        if (tint == null) return@Canvas
        val sec = clock.floatValue
        val k = if (still) 0.3f else triangle(sec / 26f)
        val p = if (still) 0.5f else (1 - cos(sec / 9f * 3.1416f)) / 2
        val w = size.width
        val h = size.height.coerceAtMost(w * 2.4f)
        val a = Offset(w * (0.15f + 0.45f * k), h * (0.22f + 0.08f * sin(k * 6.283f)))
        val b = Offset(w * (0.9f - 0.4f * k), h * (0.55f + 0.1f * cos(k * 6.283f)))
        val ra = w * (0.95f + 0.1f * p)
        val rb = w * (0.8f + 0.1f * (1 - p))
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), a, ra), ra, a)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha * 0.7f), Color.Transparent), b, rb), rb, b)
    }
}

/** After this long on one page the glow comes to rest, so a page left open doesn't keep drawing. */
private const val GLOW_REST_S = 128f

/** 0 → 1 → 0 over each unit of [x], with eased ends. */
private fun triangle(x: Float): Float {
    val f = x - kotlin.math.floor(x)
    val lin = if (f < 0.5f) f * 2 else 2 - f * 2
    return lin * lin * (3 - 2 * lin)
}

/** Fades the bottom of a layer to transparent, so artwork melts into whatever lies behind it. */
fun Modifier.fadeOutBottom(from: Float = 0.5f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }
