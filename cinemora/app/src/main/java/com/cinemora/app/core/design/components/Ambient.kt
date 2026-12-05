package com.cinemora.app.core.design.components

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
