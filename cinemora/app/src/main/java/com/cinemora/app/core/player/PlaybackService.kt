package com.cinemora.app.core.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Gives the open player a media session, so Android shows its controls in the notification shade and on the lock
 * screen, Bluetooth and earbud buttons reach it, and watches that mirror the phone's media (Wear OS, Galaxy Watch)
 * can pause and skip. The player itself still belongs to [PlayerActivity]: this service only exposes it, lives only
 * while the player is open, and never keeps a video going on its own.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        waiting?.let { open(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private fun open(player: Player) {
        session?.let { if (it.player !== player) it.player = player; return }
        // Tapping the notification brings Cinemora back as it was (with the player on top), never a blank player.
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        session = MediaSession.Builder(this, player)
            .apply { if (launch != null) setSessionActivity(PendingIntent.getActivity(this@PlaybackService, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) }
            .build()
            .also { addSession(it) }
    }

    private fun close() {
        session?.let { removeSession(it); it.release() }
        session = null
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) { close() }

    override fun onDestroy() {
        session?.release()
        session = null
        if (running === this) running = null
        super.onDestroy()
    }

    companion object {
        private var running: PlaybackService? = null
        private var waiting: Player? = null

        /** Shows [player]'s controls system-wide. Called by the player whenever it builds a new ExoPlayer. */
        fun attach(context: Context, player: Player) {
            waiting = player
            val s = running
            if (s != null) s.open(player)
            else runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        }

        /** Removes the controls; called before the player is released, so the session never holds a dead player. */
        fun detach(player: Player?) {
            if (player != null && waiting !== player) return
            waiting = null
            running?.close()
        }
    }
}
