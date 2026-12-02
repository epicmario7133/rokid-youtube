package it.rokidyoutube.player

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
import android.util.Log
import it.rokidyoutube.MainActivity
import it.rokidyoutube.R
import it.rokidyoutube.tr

/**
 * "Music only" with the display off: a foreground service, with its notification, keeps the
 * app alive. The player stays in the activity; this service does nothing else.
 */
class PlaybackService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notification(this, intent?.getStringExtra(EXTRA_TITLE).orEmpty())
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(ID, n)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "YTLite"
        private const val ID = 1
        private const val CHANNEL = "music"
        private const val EXTRA_TITLE = "title"

        /**
         * Starts the service. Android allows it only while the app is on screen: false if it
         * was refused.
         */
        fun start(context: Context, title: String): Boolean = try {
            context.startForegroundService(Intent(context, PlaybackService::class.java).putExtra(EXTRA_TITLE, title))
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (Android 12+): the app is not on screen.
            Log.w(TAG, "Music service not started", e)
            false
        }

        /** A new title in the notification, with the service already running. */
        fun update(context: Context, title: String) {
            context.getSystemService(NotificationManager::class.java)?.notify(ID, notification(context, title))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }

        private fun notification(context: Context, title: String): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("Music only", "Solo musica"), NotificationManager.IMPORTANCE_LOW),
            )
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle(tr("YT Lite · Music only", "YT Lite · Solo musica"))
                .setContentText(title)
                .setContentIntent(open)
                .setOngoing(true)
                .setShowWhen(false)
                .build()
        }
    }
}
