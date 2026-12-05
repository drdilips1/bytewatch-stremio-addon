package com.cinemora.app.core.player

import android.view.KeyEvent

/** What a remote-control key does in the player while the controls are hidden. */
enum class TvKey { TogglePlay, SeekBack, SeekForward, ShowControls, PassThrough }

/**
 * D-pad and remote keys for TVs (and keyboards). With the controls hidden: centre plays or pauses and shows the
 * controls, left and right skip by the seek step, up and down bring the controls up. With the controls or a panel
 * showing, keys move focus as usual. Media keys (play, pause, fast-forward) go to the media session.
 */
object TvKeys {
    fun action(keyCode: Int, controlsShowing: Boolean, locked: Boolean, panelOpen: Boolean): TvKey {
        if (locked || panelOpen || controlsShowing) return TvKey.PassThrough
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE -> TvKey.TogglePlay
            KeyEvent.KEYCODE_DPAD_LEFT -> TvKey.SeekBack
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvKey.SeekForward
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> TvKey.ShowControls
            else -> TvKey.PassThrough
        }
    }
}
