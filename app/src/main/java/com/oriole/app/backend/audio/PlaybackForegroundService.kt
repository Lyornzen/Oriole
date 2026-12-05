package com.oriole.app.backend.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Foreground media service that keeps the process and audio pipeline alive when the app
 * enters the background or the screen turns off during playback.
 */
class PlaybackForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = latestNotification ?: buildFallbackNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_DETACH)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(false)
            }
        }
        super.onDestroy()
    }

    private fun buildFallbackNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Playback",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                        description = "Media playback controls"
                    }
                )
            }
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Oriole")
            .setContentText("Playing")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "oriole_playback"
        const val NOTIFICATION_ID = 1001

        @Volatile
        private var latestNotification: Notification? = null

        @Volatile
        private var isRunning: Boolean = false

        fun startOrUpdate(context: Context, notification: Notification) {
            latestNotification = notification
            val appContext = context.applicationContext
            val intent = Intent(appContext, PlaybackForegroundService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appContext.startForegroundService(intent)
                } else {
                    appContext.startService(intent)
                }
            }
        }

        fun demote(context: Context) {
            if (!isRunning) return
            val appContext = context.applicationContext
            runCatching {
                appContext.stopService(Intent(appContext, PlaybackForegroundService::class.java))
            }
        }

        fun stop(context: Context) {
            latestNotification = null
            isRunning = false
            val appContext = context.applicationContext
            runCatching {
                appContext.stopService(Intent(appContext, PlaybackForegroundService::class.java))
            }
        }
    }
}
