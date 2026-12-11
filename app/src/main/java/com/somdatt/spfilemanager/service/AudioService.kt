package com.somdatt.spfilemanager.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.somdatt.spfilemanager.MainActivity
import com.somdatt.spfilemanager.R
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.PlayerStore
import com.somdatt.spfilemanager.data.RepeatMode
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AudioState(
    val playlist: List<String> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Int = 0,
    val error: String? = null,
    /** Wall-clock time (System.currentTimeMillis) when the sleep timer
     *  expires, or null when no sleep timer is set. */
    val sleepTimerEndAtMillis: Long? = null,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    /** Playback speed 0.25x–3x. */
    val speed: Float = 1f,
    /** Volume boost in dB, 0–12 (LoudnessEnhancer gain). */
    val volumeBoostDb: Int = 0,
    /** Extra-low player volume 0–100% (100 = unchanged). */
    val playerVolumePercent: Int = 100,
    /**
     * True when this service is playing a video file's audio only
     * (background / audio-only mode from the video player). The video
     * screen takes playback back over when the same file is reopened.
     */
    val isVideoBackground: Boolean = false,
) {
    val currentPath: String? get() = playlist.getOrNull(index)
    val currentName: String get() = currentPath?.let { File(it).name } ?: ""
}

/**
 * Foreground service owning the background MediaPlayer so playback
 * continues with notification controls (play/pause, next, stop).
 * It serves both the audio player and the video player's
 * background/audio-only mode — one engine, no duplication.
 * Same-process UI talks to it through intents + the [state] StateFlow.
 * The sleep timer also lives here so it fires while the app is
 * backgrounded, and the resume position is saved periodically so
 * Continue Watching/Listening survives the app being killed.
 */
class AudioService : Service() {

    private var player: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val sleepTimerRunnable = Runnable { onSleepTimerExpired() }
    private val savePositionRunnable = object : Runnable {
        override fun run() {
            if (_state.value.isPlaying) {
                saveResumePosition()
                // Keep the notification position / sleep countdown fresh.
                refreshNotification()
            }
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
        _state.value = _state.value.copy(
            repeatMode = PlayerStore.repeatMode(this),
            shuffle = PlayerStore.shuffle(this),
            speed = PlayerStore.audioSpeed(this),
            volumeBoostDb = PlayerStore.volumeBoostDb(this),
            playerVolumePercent = PlayerStore.playerVolumePercent(this),
        )
        handler.postDelayed(savePositionRunnable, SAVE_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val paths = intent.getStringArrayListExtra(EXTRA_PATHS) ?: arrayListOf()
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                if (paths.isNotEmpty()) {
                    saveResumePosition()
                    _state.value = AudioState(
                        playlist = paths,
                        index = index.coerceIn(paths.indices),
                        // Changing track must not cancel a running sleep timer.
                        sleepTimerEndAtMillis = _state.value.sleepTimerEndAtMillis,
                        repeatMode = PlayerStore.repeatMode(this),
                        shuffle = PlayerStore.shuffle(this),
                        // Background video keeps the video speed it was
                        // playing at; audio uses the remembered audio speed.
                        speed = intent.getFloatExtra(
                            EXTRA_SPEED, PlayerStore.audioSpeed(this)
                        ).coerceIn(0.25f, 3f),
                        volumeBoostDb = PlayerStore.volumeBoostDb(this),
                        playerVolumePercent =
                            PlayerStore.playerVolumePercent(this),
                        isVideoBackground =
                            intent.getBooleanExtra(EXTRA_IS_VIDEO, false),
                    )
                    playCurrent(
                        startPositionMs =
                            intent.getIntExtra(EXTRA_START_POSITION_MS, 0)
                    )
                }
            }
            ACTION_TOGGLE -> toggle()
            ACTION_NEXT -> step(+1)
            ACTION_PREV -> step(-1)
            ACTION_SEEK -> seekToClamped(intent.getIntExtra(EXTRA_SEEK_MS, 0))
            ACTION_SKIP -> skipBy(intent.getIntExtra(EXTRA_SKIP_MS, 0))
            ACTION_SLEEP_TIMER -> setSleepTimer(
                intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0)
            )
            ACTION_SET_REPEAT -> {
                val mode = try {
                    RepeatMode.valueOf(intent.getStringExtra(EXTRA_REPEAT) ?: "OFF")
                } catch (e: Exception) {
                    RepeatMode.OFF
                }
                PlayerStore.setRepeatMode(this, mode)
                _state.value = _state.value.copy(repeatMode = mode)
            }
            ACTION_SET_SHUFFLE -> {
                val on = intent.getBooleanExtra(EXTRA_SHUFFLE, false)
                PlayerStore.setShuffle(this, on)
                _state.value = _state.value.copy(shuffle = on)
            }
            ACTION_SET_SPEED -> {
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1f)
                    .coerceIn(0.25f, 3f)
                if (!_state.value.isVideoBackground) {
                    PlayerStore.setAudioSpeed(this, speed)
                }
                _state.value = _state.value.copy(speed = speed)
                applySpeed()
            }
            ACTION_SET_BOOST -> {
                val db = intent.getIntExtra(EXTRA_BOOST_DB, 0).coerceIn(0, 12)
                PlayerStore.setVolumeBoostDb(this, db)
                _state.value = _state.value.copy(volumeBoostDb = db)
                applyVolumeBoost()
            }
            ACTION_SET_PLAYER_VOLUME -> {
                val percent = intent.getIntExtra(EXTRA_PLAYER_VOLUME, 100)
                    .coerceIn(0, 100)
                PlayerStore.setPlayerVolumePercent(this, percent)
                _state.value = _state.value.copy(playerVolumePercent = percent)
                applyPlayerVolume()
            }
            ACTION_ENQUEUE -> {
                val paths = intent.getStringArrayListExtra(EXTRA_PATHS)
                    ?: arrayListOf()
                val playNext = intent.getBooleanExtra(EXTRA_PLAY_NEXT, false)
                enqueue(paths, playNext)
            }
            ACTION_STOP -> stopPlayback()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(sleepTimerRunnable)
        handler.removeCallbacks(savePositionRunnable)
        saveResumePosition()
        releasePlayer()
        if (instance == this) instance = null
        super.onDestroy()
    }

    // -- Sleep timer ---------------------------------------------------------

    /** [minutes] <= 0 cancels the timer. */
    private fun setSleepTimer(minutes: Int) {
        handler.removeCallbacks(sleepTimerRunnable)
        if (minutes <= 0) {
            _state.value = _state.value.copy(sleepTimerEndAtMillis = null)
        } else {
            val delayMs = minutes * 60_000L
            _state.value = _state.value.copy(
                sleepTimerEndAtMillis = System.currentTimeMillis() + delayMs
            )
            handler.postDelayed(sleepTimerRunnable, delayMs)
        }
        // Refresh the notification text if playback is set up. Do not start
        // foreground just for the timer when nothing is loaded.
        if (_state.value.currentPath != null) startForegroundWithNotification()
    }

    private fun cancelSleepTimer() {
        handler.removeCallbacks(sleepTimerRunnable)
    }

    private fun onSleepTimerExpired() {
        saveResumePosition()
        try {
            if (player?.isPlaying == true) player?.pause()
        } catch (e: Exception) {
            // Player already released/stopped; still shut down cleanly below.
        }
        // Keep the playlist/index/duration so the UI stays sane and Play can
        // restart the same track; only playback and the foreground
        // notification stop (onDestroy releases the player after stopSelf).
        _state.value = _state.value.copy(
            isPlaying = false,
            sleepTimerEndAtMillis = null,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // -- Playback ------------------------------------------------------------

    private fun playCurrent(startPositionMs: Int = 0) {
        val path = _state.value.currentPath ?: return
        PlayerStore.addRecent(this, path)
        releasePlayer()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setOnPreparedListener { prepared ->
                _state.value = _state.value.copy(
                    isPlaying = true,
                    durationMs = prepared.duration.coerceAtLeast(0),
                    error = null,
                )
                if (startPositionMs > 0) {
                    try {
                        prepared.seekTo(startPositionMs)
                    } catch (e: Exception) {
                        // Start from the beginning instead.
                    }
                }
                applySpeed()
                applyVolumeBoost()
                applyPlayerVolume()
                prepared.start()
                startForegroundWithNotification()
            }
            mp.setOnCompletionListener { onTrackCompleted() }
            mp.setOnErrorListener { _, _, _ ->
                _state.value = _state.value.copy(
                    isPlaying = false,
                    error = if (_state.value.isVideoBackground) {
                        "This video could not be played in the background"
                    } else {
                        "This audio file could not be played"
                    },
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
                error = "This file could not be played",
            )
        }
    }

    private fun onTrackCompleted() {
        val s = _state.value
        val finishedPath = s.currentPath
        if (finishedPath != null) PlayerStore.clearResume(this, finishedPath)
        when {
            s.repeatMode == RepeatMode.ONE -> {
                // Restart the same track.
                try {
                    player?.seekTo(0)
                    player?.start()
                    _state.value = s.copy(isPlaying = true)
                    startForegroundWithNotification()
                } catch (e: Exception) {
                    playCurrent()
                }
            }
            s.shuffle && s.playlist.size > 1 -> {
                _state.value = s.copy(index = randomOtherIndex(s))
                playCurrent()
            }
            s.index + 1 in s.playlist.indices -> {
                _state.value = s.copy(index = s.index + 1)
                playCurrent()
            }
            s.repeatMode == RepeatMode.ALL && s.playlist.isNotEmpty() -> {
                _state.value = s.copy(index = 0)
                playCurrent()
            }
            else -> {
                // Playlist finished: stay on the last track, keep notification.
                _state.value = s.copy(isPlaying = false)
                startForegroundWithNotification()
            }
        }
    }

    private fun randomOtherIndex(s: AudioState): Int {
        if (s.playlist.size <= 1) return s.index.coerceAtLeast(0)
        var next = s.index
        while (next == s.index) {
            next = Random.nextInt(s.playlist.size)
        }
        return next
    }

    private fun toggle() {
        val mp = player
        if (mp == null) {
            if (_state.value.currentPath != null) {
                // Restart from the saved resume position if there is one.
                val resume = _state.value.currentPath?.let {
                    PlayerStore.resumeFor(this, it)?.positionMs ?: 0
                } ?: 0
                playCurrent(startPositionMs = resume)
            }
            return
        }
        try {
            if (mp.isPlaying) {
                mp.pause()
                _state.value = _state.value.copy(isPlaying = false)
                saveResumePosition()
            } else {
                mp.start()
                _state.value = _state.value.copy(isPlaying = true)
            }
            startForegroundWithNotification()
        } catch (e: Exception) {
            playCurrent()
        }
    }

    private fun step(delta: Int) {
        val s = _state.value
        if (s.playlist.isEmpty()) return
        saveResumePosition()
        // Manual Next honours shuffle; Repeat One only affects auto-advance.
        if (delta > 0 && s.shuffle && s.playlist.size > 1) {
            _state.value = s.copy(index = randomOtherIndex(s))
            playCurrent()
            return
        }
        var next = s.index + delta
        if (next !in s.playlist.indices) {
            if (s.repeatMode == RepeatMode.ALL && s.playlist.size > 1) {
                next = if (delta > 0) 0 else s.playlist.lastIndex
            } else {
                return
            }
        }
        _state.value = s.copy(index = next)
        playCurrent()
    }

    /**
     * Insert queued files into the live playlist: right after the current
     * track for Play Next, at the end for Add to Queue. With nothing
     * loaded they go to the holding queue for the next player start.
     */
    private fun enqueue(paths: List<String>, playNext: Boolean) {
        if (paths.isEmpty()) return
        val s = _state.value
        if (s.currentPath == null) {
            paths.forEach { PlayerStore.enqueue(this, it, playNext) }
            return
        }
        val cleaned = paths.filter { it != s.currentPath }
        if (cleaned.isEmpty()) return
        val newPlaylist = s.playlist.toMutableList()
        if (playNext) {
            newPlaylist.addAll((s.index + 1).coerceIn(0, newPlaylist.size), cleaned)
        } else {
            newPlaylist.addAll(cleaned)
        }
        _state.value = s.copy(playlist = newPlaylist)
        startForegroundWithNotification()
    }

    private fun seekToClamped(ms: Int) {
        val duration = try {
            player?.duration?.takeIf { it > 0 } ?: _state.value.durationMs
        } catch (e: Exception) {
            _state.value.durationMs
        }
        val target = if (duration > 0) {
            ms.coerceIn(0, duration)
        } else {
            ms.coerceAtLeast(0)
        }
        try {
            player?.seekTo(target)
        } catch (e: Exception) {
            // Ignore bad seek.
        }
    }

    private fun skipBy(deltaMs: Int) {
        seekToClamped(currentPositionMs() + deltaMs)
    }

    private fun applySpeed() {
        val mp = player ?: return
        try {
            val wasPlaying = mp.isPlaying
            mp.playbackParams = mp.playbackParams.setSpeed(_state.value.speed)
            // Setting a non-zero speed can un-pause some codecs.
            if (!wasPlaying && _state.value.isPlaying.not()) {
                try {
                    mp.pause()
                } catch (e: Exception) {
                    // Ignore.
                }
            }
        } catch (e: Exception) {
            // Speed does not work on every codec; ignore.
        }
    }

    /**
     * Volume boost via the framework LoudnessEnhancer (gain in
     * millibels). This is the user-approved boost only — no equalizer,
     * no bass boost.
     */
    private fun applyVolumeBoost() {
        val mp = player ?: return
        try {
            if (loudnessEnhancer == null) {
                loudnessEnhancer = LoudnessEnhancer(mp.audioSessionId)
            }
            val db = _state.value.volumeBoostDb
            loudnessEnhancer?.setTargetGain(db * 100)
            loudnessEnhancer?.enabled = db > 0
        } catch (e: Exception) {
            // Some devices reject audio effects; playback continues plain.
            try {
                loudnessEnhancer?.release()
            } catch (ignored: Exception) {
                // Ignore.
            }
            loudnessEnhancer = null
        }
    }

    /**
     * Extra-low volume: scale this player's own output below Android's
     * lowest system step. Independent of (and combined with) the
     * LoudnessEnhancer boost.
     */
    private fun applyPlayerVolume() {
        val mp = player ?: return
        val gain = PlayerStore.playerVolumeGain(_state.value.playerVolumePercent)
        try {
            mp.setVolume(gain, gain)
        } catch (e: Exception) {
            // Player in a bad state; next prepared track reapplies it.
        }
    }

    private fun saveResumePosition() {
        val s = _state.value
        val path = s.currentPath ?: return
        val mp = player ?: return
        try {
            PlayerStore.saveResume(
                context = this,
                path = path,
                positionMs = mp.currentPosition,
                durationMs = mp.duration.coerceAtLeast(0),
                isVideo = s.isVideoBackground,
            )
        } catch (e: Exception) {
            // Player in a bad state; nothing to save.
        }
    }

    private fun stopPlayback() {
        saveResumePosition()
        cancelSleepTimer()
        releasePlayer()
        _state.value = AudioState(
            repeatMode = PlayerStore.repeatMode(this),
            shuffle = PlayerStore.shuffle(this),
            speed = PlayerStore.audioSpeed(this),
            volumeBoostDb = PlayerStore.volumeBoostDb(this),
            playerVolumePercent = PlayerStore.playerVolumePercent(this),
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        try {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        } catch (e: Exception) {
            // Ignore.
        }
        loudnessEnhancer = null
        try {
            player?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        try {
            player?.release()
        } catch (e: Exception) {
            // Ignore.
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
            "SP Player",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "SP File Manager audio and background video playback"
            setShowBadge(false)
        }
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

    /**
     * Modern media notification, framework-only (no Media3, no extra
     * dependency): MediaStyle with prev/play-pause/next in the compact
     * view and Stop in the expanded view, app small icon, transport
     * category, accent colour. Deliberately NO large icon/thumbnail
     * (user requirement). Tapping it opens the matching player screen
     * via [MainActivity] extras; swiping it away while paused stops
     * playback so no orphan service is left behind.
     */
    private fun buildNotification(): Notification {
        val s = _state.value
        val openIntent = PendingIntent.getActivity(
            this,
            if (s.isVideoBackground) 10 else 11,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                putExtra(
                    MainActivity.EXTRA_OPEN_PLAYER_IS_VIDEO,
                    s.isVideoBackground,
                )
                putExtra(
                    MainActivity.EXTRA_OPEN_PLAYER_PATH,
                    s.currentPath ?: "",
                )
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val positionText = if (s.durationMs > 0) {
            " • ${Format.duration(currentPositionMs().toLong())} / " +
                Format.duration(s.durationMs.toLong())
        } else ""
        val sleepText = s.sleepTimerEndAtMillis?.let { endAt ->
            val remainingMs = (endAt - System.currentTimeMillis())
                .coerceAtLeast(0)
            val totalSeconds = (remainingMs + 999) / 1000
            " • Sleep ${totalSeconds / 60}:" +
                (totalSeconds % 60).toString().padStart(2, '0')
        } ?: ""
        val stateText = when {
            s.isVideoBackground && s.isPlaying -> "Video • Playing in background"
            s.isVideoBackground -> "Video • Paused"
            s.isPlaying -> "Playing"
            else -> "Paused"
        }
        fun action(iconRes: Int, title: String, actionName: String, code: Int) =
            Notification.Action.Builder(
                Icon.createWithResource(this, iconRes),
                title,
                servicePendingIntent(actionName, code),
            ).build()
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sp_player)
            .setContentTitle(s.currentName.ifEmpty { "SP File Manager" })
            .setContentText(stateText + positionText + sleepText)
            .setSubText("SP Player")
            .setContentIntent(openIntent)
            .setDeleteIntent(servicePendingIntent(ACTION_STOP, 5))
            .setOngoing(s.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFF0E7490.toInt())
            .setStyle(
                Notification.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .addAction(
                action(
                    android.R.drawable.ic_media_previous,
                    "Previous", ACTION_PREV, 1,
                )
            )
            .addAction(
                action(
                    if (s.isPlaying) android.R.drawable.ic_media_pause
                    else android.R.drawable.ic_media_play,
                    if (s.isPlaying) "Pause" else "Play",
                    ACTION_TOGGLE, 2,
                )
            )
            .addAction(
                action(
                    android.R.drawable.ic_media_next,
                    "Next", ACTION_NEXT, 3,
                )
            )
            .addAction(
                action(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Stop", ACTION_STOP, 4,
                )
            )
            .build()
    }

    /** Update the already-posted notification (position/countdown). */
    private fun refreshNotification() {
        if (_state.value.currentPath == null) return
        try {
            val manager =
                getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            // Notification permission revoked etc.; playback continues.
        }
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
        private const val SAVE_INTERVAL_MS = 5_000L

        const val ACTION_PLAY = "com.somdatt.spfilemanager.AUDIO_PLAY"
        const val ACTION_TOGGLE = "com.somdatt.spfilemanager.AUDIO_TOGGLE"
        const val ACTION_NEXT = "com.somdatt.spfilemanager.AUDIO_NEXT"
        const val ACTION_PREV = "com.somdatt.spfilemanager.AUDIO_PREV"
        const val ACTION_SEEK = "com.somdatt.spfilemanager.AUDIO_SEEK"
        const val ACTION_SKIP = "com.somdatt.spfilemanager.AUDIO_SKIP"
        const val ACTION_SLEEP_TIMER = "com.somdatt.spfilemanager.AUDIO_SLEEP_TIMER"
        const val ACTION_STOP = "com.somdatt.spfilemanager.AUDIO_STOP"
        const val ACTION_SET_REPEAT = "com.somdatt.spfilemanager.AUDIO_SET_REPEAT"
        const val ACTION_SET_SHUFFLE = "com.somdatt.spfilemanager.AUDIO_SET_SHUFFLE"
        const val ACTION_SET_SPEED = "com.somdatt.spfilemanager.AUDIO_SET_SPEED"
        const val ACTION_SET_BOOST = "com.somdatt.spfilemanager.AUDIO_SET_BOOST"
        const val ACTION_SET_PLAYER_VOLUME =
            "com.somdatt.spfilemanager.AUDIO_SET_PLAYER_VOLUME"
        const val ACTION_ENQUEUE = "com.somdatt.spfilemanager.AUDIO_ENQUEUE"
        private const val EXTRA_PATHS = "paths"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_SEEK_MS = "seek_ms"
        private const val EXTRA_SKIP_MS = "skip_ms"
        private const val EXTRA_SLEEP_MINUTES = "sleep_minutes"
        private const val EXTRA_REPEAT = "repeat"
        private const val EXTRA_SHUFFLE = "shuffle"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_BOOST_DB = "boost_db"
        private const val EXTRA_PLAYER_VOLUME = "player_volume"
        private const val EXTRA_PLAY_NEXT = "play_next"
        private const val EXTRA_START_POSITION_MS = "start_position_ms"
        private const val EXTRA_IS_VIDEO = "is_video"

        private val _state = MutableStateFlow(AudioState())
        val state: StateFlow<AudioState> = _state

        @Volatile
        private var instance: AudioService? = null

        fun positionMs(): Int = instance?.currentPositionMs() ?: 0

        /** True while the service holds a loaded track (playing or paused). */
        fun isLoaded(): Boolean = instance != null && _state.value.currentPath != null

        fun play(
            context: Context,
            files: List<File>,
            index: Int,
            startPositionMs: Int = 0,
            isVideoBackground: Boolean = false,
            speed: Float? = null,
        ) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_PLAY
                putStringArrayListExtra(
                    EXTRA_PATHS, ArrayList(files.map { it.absolutePath })
                )
                putExtra(EXTRA_INDEX, index)
                putExtra(EXTRA_START_POSITION_MS, startPositionMs)
                putExtra(EXTRA_IS_VIDEO, isVideoBackground)
                if (speed != null) putExtra(EXTRA_SPEED, speed)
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

        private fun sendWithExtras(context: Context, intent: Intent) {
            if (instance == null) return
            try {
                context.startService(intent)
            } catch (e: Exception) {
                // Service not running; the value is already in PlayerStore
                // where the next start will read it.
            }
        }

        fun setRepeatMode(context: Context, mode: RepeatMode) {
            // Persist first so it applies even if the service is not running.
            PlayerStore.setRepeatMode(context, mode)
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_SET_REPEAT
                    putExtra(EXTRA_REPEAT, mode.name)
                }
            )
        }

        fun setShuffle(context: Context, on: Boolean) {
            PlayerStore.setShuffle(context, on)
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_SET_SHUFFLE
                    putExtra(EXTRA_SHUFFLE, on)
                }
            )
        }

        fun setSpeed(context: Context, speed: Float) {
            if (!_state.value.isVideoBackground) {
                PlayerStore.setAudioSpeed(context, speed)
            }
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_SET_SPEED
                    putExtra(EXTRA_SPEED, speed)
                }
            )
        }

        fun setVolumeBoostDb(context: Context, db: Int) {
            PlayerStore.setVolumeBoostDb(context, db)
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_SET_BOOST
                    putExtra(EXTRA_BOOST_DB, db)
                }
            )
        }

        /** Extra-low player volume 0–100%; persisted even if idle. */
        fun setPlayerVolumePercent(context: Context, percent: Int) {
            PlayerStore.setPlayerVolumePercent(context, percent)
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_SET_PLAYER_VOLUME
                    putExtra(EXTRA_PLAYER_VOLUME, percent.coerceIn(0, 100))
                }
            )
        }

        /**
         * Queue files into the live playlist. Callers check [isLoaded]
         * and kind first; with nothing loaded the service falls back to
         * the persisted holding queue.
         */
        fun enqueue(context: Context, files: List<File>, playNext: Boolean) {
            if (files.isEmpty()) return
            if (instance == null) {
                files.forEach {
                    PlayerStore.enqueue(context, it.absolutePath, playNext)
                }
                return
            }
            sendWithExtras(
                context,
                Intent(context, AudioService::class.java).apply {
                    action = ACTION_ENQUEUE
                    putStringArrayListExtra(
                        EXTRA_PATHS, ArrayList(files.map { it.absolutePath })
                    )
                    putExtra(EXTRA_PLAY_NEXT, playNext)
                }
            )
        }

        fun seek(context: Context, ms: Int) {
            if (instance == null) return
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

        /** Relative seek (e.g. -10_000 / +10_000), clamped in the service. */
        fun skip(context: Context, deltaMs: Int) {
            if (instance == null) return
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_SKIP
                putExtra(EXTRA_SKIP_MS, deltaMs)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                // Service not running; nothing to skip.
            }
        }

        /** [minutes] <= 0 cancels the sleep timer. */
        fun setSleepTimer(context: Context, minutes: Int) {
            // Avoid creating an idle service just to cancel/set a timer
            // when nothing is loaded (e.g. after the timer already fired).
            if (instance == null) return
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_SLEEP_TIMER
                putExtra(EXTRA_SLEEP_MINUTES, minutes)
            }
            try {
                // Plain start only, like seek(): the service is already
                // running/foreground while a track is loaded, and a
                // foreground-service start here would owe a startForeground
                // call even when nothing is playing.
                context.startService(intent)
            } catch (e: Exception) {
                // Service not running; no playback to put to sleep.
            }
        }
    }
}
