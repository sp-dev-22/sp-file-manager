package com.somdatt.spfilemanager.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.somdatt.spfilemanager.MainActivity
import com.somdatt.spfilemanager.data.Format
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AudioState(
    val playlist: List<String> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Int = 0,
    val error: String? = null,
) {
    val currentPath: String? get() = playlist.getOrNull(index)
    val currentName: String get() = currentPath?.let { File(it).name } ?: ""
}

/**
 * Foreground service owning the audio MediaPlayer so playback continues in
 * the background with notification controls (play/pause, next, stop).
 * Same-process UI talks to it through intents + the [state] StateFlow.
 */
class AudioService : Service() {

    private var player: MediaPlayer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val paths = intent.getStringArrayListExtra(EXTRA_PATHS) ?: arrayListOf()
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                if (paths.isNotEmpty()) {
                    _state.value = AudioState(playlist = paths, index = index.coerceIn(paths.indices))
                    playCurrent()
                }
            }
            ACTION_TOGGLE -> toggle()
            ACTION_NEXT -> step(+1)
            ACTION_PREV -> step(-1)
            ACTION_SEEK -> {
                val ms = intent.getIntExtra(EXTRA_SEEK_MS, 0)
                try {
                    player?.seekTo(ms)
                } catch (e: Exception) {
                    // ignore bad seek
                }
            }
            ACTION_STOP -> stopPlayback()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releasePlayer()
        if (instance == this) instance = null
        super.onDestroy()
    }

    // -- Playback ------------------------------------------------------------

    private fun playCurrent() {
        val path = _state.value.currentPath ?: return
        releasePlayer()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setOnPreparedListener {
                _state.value = _state.value.copy(
                    isPlaying = true,
                    durationMs = it.duration.coerceAtLeast(0),
                    error = null,
                )
                it.start()
                startForegroundWithNotification()
            }
            mp.setOnCompletionListener { step(+1, auto = true) }
            mp.setOnErrorListener { _, _, _ ->
                _state.value = _state.value.copy(
                    isPlaying = false,
                    error = "Ye audio file nahi chal payi",
                )
                true
            }
            mp.prepareAsync()
            player = mp
            // Show the notification immediately; refreshed again onPrepared.
            startForegroundWithNotification()
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                isPlaying = false,
                error = "Ye audio file nahi chal payi",
            )
        }
    }

    private fun toggle() {
        val mp = player
        if (mp == null) {
            if (_state.value.currentPath != null) playCurrent()
            return
        }
        try {
            if (mp.isPlaying) {
                mp.pause()
                _state.value = _state.value.copy(isPlaying = false)
            } else {
                mp.start()
                _state.value = _state.value.copy(isPlaying = true)
            }
            startForegroundWithNotification()
        } catch (e: Exception) {
            playCurrent()
        }
    }

    private fun step(delta: Int, auto: Boolean = false) {
        val s = _state.value
        if (s.playlist.isEmpty()) return
        val next = s.index + delta
        if (next !in s.playlist.indices) {
            if (auto) {
                // Playlist finished: pause on the last track, keep notification.
                _state.value = s.copy(isPlaying = false)
                startForegroundWithNotification()
            }
            return
        }
        _state.value = s.copy(index = next)
        playCurrent()
    }

    private fun stopPlayback() {
        releasePlayer()
        _state.value = AudioState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        try {
            player?.stop()
        } catch (e: Exception) {
            // already stopped
        }
        try {
            player?.release()
        } catch (e: Exception) {
            // ignore
        }
        player = null
    }

    fun currentPositionMs(): Int = try {
        player?.currentPosition ?: 0
    } catch (e: Exception) {
        0
    }

    // -- Notification --------------------------------------------------------

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Audio Player",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "SP File Manager audio playback" }
        manager.createNotificationChannel(channel)
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AudioService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(): Notification {
        val s = _state.value
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val durationText = if (s.durationMs > 0) {
            " • ${Format.duration(s.durationMs.toLong())}"
        } else ""
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(s.currentName.ifEmpty { "SP File Manager" })
            .setContentText(
                (if (s.isPlaying) "Playing" else "Paused") + durationText
            )
            .setContentIntent(openIntent)
            .setOngoing(s.isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous, "Previous",
                servicePendingIntent(ACTION_PREV, 1)
            )
            .addAction(
                if (s.isPlaying) android.R.drawable.ic_media_pause
                else android.R.drawable.ic_media_play,
                if (s.isPlaying) "Pause" else "Play",
                servicePendingIntent(ACTION_TOGGLE, 2)
            )
            .addAction(
                android.R.drawable.ic_media_next, "Next",
                servicePendingIntent(ACTION_NEXT, 3)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel, "Stop",
                servicePendingIntent(ACTION_STOP, 4)
            )
            .build()
    }

    private fun startForegroundWithNotification() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // Foreground start can be rejected if the app is fully backgrounded
            // on newer Android; playback state is still kept in [state].
        }
    }

    companion object {
        private const val CHANNEL_ID = "sp_audio_player"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_PLAY = "com.somdatt.spfilemanager.AUDIO_PLAY"
        const val ACTION_TOGGLE = "com.somdatt.spfilemanager.AUDIO_TOGGLE"
        const val ACTION_NEXT = "com.somdatt.spfilemanager.AUDIO_NEXT"
        const val ACTION_PREV = "com.somdatt.spfilemanager.AUDIO_PREV"
        const val ACTION_SEEK = "com.somdatt.spfilemanager.AUDIO_SEEK"
        const val ACTION_STOP = "com.somdatt.spfilemanager.AUDIO_STOP"
        private const val EXTRA_PATHS = "paths"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_SEEK_MS = "seek_ms"

        private val _state = MutableStateFlow(AudioState())
        val state: StateFlow<AudioState> = _state

        @Volatile
        private var instance: AudioService? = null

        fun positionMs(): Int = instance?.currentPositionMs() ?: 0

        fun play(context: Context, files: List<File>, index: Int) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_PLAY
                putStringArrayListExtra(EXTRA_PATHS, ArrayList(files.map { it.absolutePath }))
                putExtra(EXTRA_INDEX, index)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun send(context: Context, action: String) {
            val intent = Intent(context, AudioService::class.java).setAction(action)
            // Service is already foreground while playing; a plain start is
            // enough and avoids foreground-start restrictions for toggles.
            try {
                context.startService(intent)
            } catch (e: Exception) {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun seek(context: Context, ms: Int) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_SEEK
                putExtra(EXTRA_SEEK_MS, ms)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                // Service not running; nothing to seek.
            }
        }
    }
}
