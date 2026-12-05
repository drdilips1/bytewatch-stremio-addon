package com.cinemora.app.core.player

/**
 * Turns taps on the video into "show/hide controls" or "seek", the way the big players do:
 * two quick taps on one side seek, and once seeking, every further tap within [streakMs] seeks again straight away
 * (10 s, 20 s, 30 s…) instead of needing another pair. A lone tap only counts as a tap once [doubleMs] has passed
 * with no second one. Pure logic with times passed in, so it is tested without a screen.
 */
class TapTracker(private val doubleMs: Long = DOUBLE_MS, private val streakMs: Long = STREAK_MS) {
    sealed interface Action {
        /** Wait [doubleMs], then ask [confirmSingle]. */
        data object Wait : Action
        data class Seek(val forward: Boolean) : Action
    }

    private var pendingAt = -1L
    private var streakUntil = -1L

    /** A quick tap ended at [time] on the right half ([forward]) or the left. */
    fun onTap(time: Long, forward: Boolean): Action {
        if (time < streakUntil) { streakUntil = time + streakMs; return Action.Seek(forward) }
        if (pendingAt >= 0 && time - pendingAt <= doubleMs) {
            pendingAt = -1; streakUntil = time + streakMs
            return Action.Seek(forward)
        }
        pendingAt = time
        return Action.Wait
    }

    /** True once if the tap at [pendingAt] stayed alone: show or hide the controls. */
    fun confirmSingle(time: Long): Boolean {
        if (pendingAt < 0 || time - pendingAt < doubleMs) return false
        pendingAt = -1
        return true
    }

    /** Seeking in a row: the next tap seeks at once. */
    fun streaking(time: Long) = time < streakUntil

    fun reset() { pendingAt = -1; streakUntil = -1 }

    companion object {
        const val DOUBLE_MS = 350L
        const val STREAK_MS = 800L
    }
}
