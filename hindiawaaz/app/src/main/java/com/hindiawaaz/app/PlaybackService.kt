package com.hindiawaaz.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Keeps Listen and Save going with the screen off or the app in the background: a media-playback foreground
 * service with a notification (and its Stop button) plus a partial wake lock, for as long as [Studio] is busy.
 * Without it, phones (Samsung especially) stopped the app part-way through a script.
 */
class PlaybackService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "सुनना और सहेजना", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        })
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HindiAwaaz:studio").apply { acquire(3 * 60 * 60 * 1000L) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Studio.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Studio.busy) {
            stopSelf()
            return START_NOT_STICKY
        }
        val n = notification(intent?.getStringExtra(EXTRA_TEXT) ?: "हिंदी आवाज़")
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(ID, n)
        return START_NOT_STICKY
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, PlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("हिंदी आवाज़")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "रोकें", stop).build())
            .build()
    }

    override fun onDestroy() {
        wake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "studio"
        private const val ID = 1
        private const val ACTION_STOP = "stop"
        private const val EXTRA_TEXT = "text"

        /** Starts (or updates) the service while Studio works. */
        fun start(context: Context, text: String) {
            val i = Intent(context, PlaybackService::class.java).putExtra(EXTRA_TEXT, text)
            runCatching { context.startForegroundService(i) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        }
    }
}
