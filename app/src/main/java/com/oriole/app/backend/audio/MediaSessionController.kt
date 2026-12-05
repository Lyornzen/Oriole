package com.oriole.app.backend.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import com.oriole.app.MainActivity
import com.oriole.app.data.Song

/**
 * Pure Android SDK [MediaSession] + [Notification.MediaStyle] controller integrating
 * Oriole into the system notification shade, lock screen, and Bluetooth controls.
 */
class MediaSessionController(
    context: Context,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onNext: () -> Unit,
    private val onPrev: () -> Unit,
    private val onSeekTo: (Float) -> Unit
) {
    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val mediaSession = MediaSession(appContext, "Oriole").apply {
        setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() = this@MediaSessionController.onPlay()
                override fun onPause() = this@MediaSessionController.onPause()
                override fun onSkipToNext() = this@MediaSessionController.onNext()
                override fun onSkipToPrevious() = this@MediaSessionController.onPrev()
                override fun onSeekTo(pos: Long) = this@MediaSessionController.onSeekTo(pos / 1000f)
            }
        )
        isActive = true
    }

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PREV -> onPrev()
                ACTION_PLAY_PAUSE -> if (lastIsPlaying) onPause() else onPlay()
                ACTION_NEXT -> onNext()
            }
        }
    }

    private var lastIsPlaying = false
    private var released = false

    init {
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(ACTION_PREV)
            addAction(ACTION_PLAY_PAUSE)
            addAction(ACTION_NEXT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(actionReceiver, filter)
        }
    }

    fun updatePlayback(
        song: Song?,
        isPlaying: Boolean,
        positionSec: Float,
        artwork: Bitmap?
    ) {
        if (released) return
        lastIsPlaying = isPlaying

        if (song == null) {
            mediaSession.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_NONE, 0L, 0f)
                    .build()
            )
            PlaybackForegroundService.stop(appContext)
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, song.durationSec * 1000L)
            .apply {
                if (artwork != null) {
                    putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                    putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork)
                }
            }
            .build()
        mediaSession.setMetadata(metadata)

        val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val speed = if (isPlaying) 1.0f else 0f
        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
            )
            .setState(stateCode, (positionSec.coerceAtLeast(0f) * 1000f).toLong(), speed)
            .build()
        mediaSession.setPlaybackState(playbackState)

        val contentIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            "Previous",
            broadcastPendingIntent(ACTION_PREV, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (isPlaying) "Pause" else "Play",
            broadcastPendingIntent(ACTION_PLAY_PAUSE, 2)
        ).build()

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            broadcastPendingIntent(ACTION_NEXT, 3)
        ).build()

        val notification = Notification.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(if (isPlaying) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
            .setContentTitle(song.title)
            .setContentText("${song.artist} · ${song.album}")
            .setContentIntent(contentIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .apply {
                if (artwork != null) setLargeIcon(artwork)
            }
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()

        if (isPlaying) {
            PlaybackForegroundService.startOrUpdate(appContext, notification)
        } else {
            PlaybackForegroundService.demote(appContext)
        }
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    fun release() {
        if (released) return
        released = true
        PlaybackForegroundService.stop(appContext)
        runCatching { appContext.unregisterReceiver(actionReceiver) }
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
        runCatching {
            mediaSession.isActive = false
            mediaSession.release()
        }
    }

    private fun broadcastPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(appContext.packageName)
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            description = "Media playback controls"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = PlaybackForegroundService.CHANNEL_ID
        const val NOTIFICATION_ID = PlaybackForegroundService.NOTIFICATION_ID
        const val ACTION_PREV = "com.oriole.app.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "com.oriole.app.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.oriole.app.ACTION_NEXT"
    }
}
