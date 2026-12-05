package com.cinemora.app

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The Cinema Mode controller inflates, shows and hides inside Media3's PlayerView, with every action in place. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class PlayerControlsTest {
    @Test fun controllerInflatesWithAllActions() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val view = activity.layoutInflater.inflate(R.layout.cinemora_player, null) as PlayerView
        val root = FrameLayout(activity).apply { setBackgroundColor(android.graphics.Color.DKGRAY) }
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.setContentView(root)
        val player = ExoPlayer.Builder(activity).build()
        view.player = player
        view.showController()
        ShadowLooper.idleMainLooper()
        listOf(R.id.cin_rew, R.id.cin_ffwd, R.id.cin_speed, R.id.cin_subs, R.id.cin_audio, R.id.cin_fit, R.id.cin_pip, R.id.cin_lock, R.id.cin_tools, R.id.cin_remaining)
            .forEach { assertNotNull(view.findViewById<View>(it)) }
        assertNotNull(view.findViewById<View>(androidx.media3.ui.R.id.exo_play_pause))
        assertNotNull(view.findViewById<View>(androidx.media3.ui.R.id.exo_progress))
        assertEquals("Lock", view.findViewById<TextView>(R.id.cin_lock_label).text)
        assertTrue(view.isControllerFullyVisible)
        view.findViewById<TextView>(R.id.cin_remaining).text = "−1:12:40"
        root.captureRoboImage("build/outputs/roborazzi/playerControls.png")
        view.hideController()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        player.release()
    }
}
