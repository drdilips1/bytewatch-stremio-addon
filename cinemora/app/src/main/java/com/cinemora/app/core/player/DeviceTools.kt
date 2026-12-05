package com.cinemora.app.core.player

import android.media.AudioDeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * What the system media controls see (notification, lock screen, Bluetooth buttons, watches). Video players have no
 * "tracks", so Next and Previous skip forward and back by the seek step, and Play is ignored while the player is not
 * on screen: a watch or earbud press must never start a video playing as sound only behind a locked phone.
 */
@UnstableApi
class SessionPlayer(player: Player, private val canPlay: () -> Boolean) : ForwardingPlayer(player) {
    override fun play() { if (canPlay()) super.play() }
    override fun setPlayWhenReady(playWhenReady: Boolean) { if (!playWhenReady || canPlay()) super.setPlayWhenReady(playWhenReady) }
    override fun seekToNext() = seekForward()
    override fun seekToPrevious() = seekBack()
    override fun seekToNextMediaItem() = seekForward()
    override fun seekToPreviousMediaItem() = seekBack()
    override fun hasNextMediaItem() = true
    override fun hasPreviousMediaItem() = true
    override fun isCommandAvailable(command: Int) = command in EXTRA || super.isCommandAvailable(command)
    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon().addAll(*EXTRA.toIntArray()).build()

    private companion object {
        val EXTRA = listOf(
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD,
        )
    }
}

/**
 * Headphones: Media3 already pauses when they disconnect (Android's "becoming noisy"). This remembers that pause, so
 * the video carries on when the same kind of headphones come back within [WINDOW_MS], but only if the user hasn't
 * pressed anything in between and the player is still on screen.
 */
class HeadphoneResume {
    private var pausedAt: Long? = null

    fun onUnplugPause(now: Long) { pausedAt = now }
    /** Any play or pause by the user cancels the pending resume. */
    fun onUserChoice() { pausedAt = null }

    /** True when the headphones that just connected should resume playback (and clears the pending resume). */
    fun shouldResume(now: Long, headphoneConnected: Boolean, stillPaused: Boolean, onScreen: Boolean): Boolean {
        val at = pausedAt ?: return false
        if (!headphoneConnected) return false
        pausedAt = null
        return stillPaused && onScreen && now - at in 0..WINDOW_MS
    }

    val pending get() = pausedAt != null

    companion object {
        const val WINDOW_MS = 10 * 60_000L

        private val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID, 26, /* TYPE_BLE_HEADSET (API 31) */
        )

        /** Headphones, earbuds and Bluetooth audio, not the phone's own speaker or an HDMI screen. */
        fun isHeadphone(type: Int) = type in HEADPHONE_TYPES
    }
}

/** The second-screen (USB-C / HDMI) state, kept apart from Android so it can be tested. */
data class SecondScreen(val name: String? = null, val playingThere: Boolean = false) {
    val available get() = name != null
    /** The Tools row value. */
    val summary get() = when { name == null -> null; playingThere -> "On $name"; else -> "This phone" }

    fun connected(displayName: String) = copy(name = displayName.ifBlank { "External screen" })
    fun disconnected() = SecondScreen()
    fun show(there: Boolean) = if (name == null) this else copy(playingThere = there)
}
