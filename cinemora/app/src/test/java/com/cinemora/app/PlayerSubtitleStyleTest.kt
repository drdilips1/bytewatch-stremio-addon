package com.cinemora.app

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.settings.SubtitleColor
import com.cinemora.app.core.data.settings.SubtitleEdge
import com.cinemora.app.core.data.settings.SubtitleSize
import com.cinemora.app.core.data.settings.SubtitleStyle
import com.cinemora.app.core.player.PlayerActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class PlayerSubtitleStyleTest {
    private fun find(v: View): SubtitleView? = when (v) {
        is SubtitleView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
        else -> null
    }

    private fun field(o: Any, name: String): Any? = SubtitleView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(o)

    @Test fun savedStyleReachesThePlayer() {
        val app = ApplicationProvider.getApplicationContext<CinemoraApp>()
        runBlocking { app.container.settings.setSubtitleStyle(SubtitleStyle(SubtitleSize.Huge, SubtitleColor.Yellow, SubtitleEdge.Box)) }
        val intent = Intent(app, PlayerActivity::class.java).putExtra("uri", "file:///nonexistent.mp4").putExtra("title", "Test")
        ActivityScenario.launch<PlayerActivity>(intent).use { sc ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a ->
                val sv = find(a.window.decorView)!!
                val style = field(sv, "style") as androidx.media3.ui.CaptionStyleCompat
                assertEquals(SubtitleColor.Yellow.argb, style.foregroundColor)
                assertEquals(androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE, style.edgeType)
                assertTrue(style.backgroundColor != android.graphics.Color.TRANSPARENT)
                assertEquals(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.6f, field(sv, "defaultTextSize") as Float, 0.0001f)
                // 1.8.2: the file's styling is removed earlier, by SubtitleLook, so the view keeps the line spacing it adds.
                assertEquals(true, field(sv, "applyEmbeddedStyles"))
            }
            // A change made while the video is open is applied straight away.
            runBlocking { app.container.settings.setSubtitleStyle(SubtitleStyle(SubtitleSize.Small, SubtitleColor.White, SubtitleEdge.Outline)) }
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            sc.onActivity { a ->
                val style = field(find(a.window.decorView)!!, "style") as androidx.media3.ui.CaptionStyleCompat
                assertEquals(SubtitleColor.White.argb, style.foregroundColor)
                assertEquals(androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE, style.edgeType)
            }
        }
    }
}
