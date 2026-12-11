package com.somdatt.spfilemanager.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import android.util.Rational
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.somdatt.spfilemanager.MainActivity
import com.somdatt.spfilemanager.data.AspectMode
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.InfoLine
import com.somdatt.spfilemanager.data.LyricLine
import com.somdatt.spfilemanager.data.Lyrics
import com.somdatt.spfilemanager.data.MediaInfo
import com.somdatt.spfilemanager.data.PlayerStore
import com.somdatt.spfilemanager.data.RepeatMode
import com.somdatt.spfilemanager.data.Thumbnails
import com.somdatt.spfilemanager.service.AudioService
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// ---------------------------------------------------------------------------
// SP Player — video (framework TextureView/MediaPlayer, no Media3) and audio
// (background AudioService). Formats such as some MKV files depend on the
// phone's codecs; if a file cannot be played, an error message is shown.
// ---------------------------------------------------------------------------

private fun skipBackIcon(seconds: Int): ImageVector = when (seconds) {
    5 -> Icons.Filled.Replay5
    30 -> Icons.Filled.Replay30
    else -> Icons.Filled.Replay10
}

private fun skipForwardIcon(seconds: Int): ImageVector = when (seconds) {
    5 -> Icons.Filled.Forward5
    30 -> Icons.Filled.Forward30
    else -> Icons.Filled.Forward10
}

private fun nextRepeatMode(mode: RepeatMode): RepeatMode = when (mode) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

private fun repeatLabel(mode: RepeatMode): String = when (mode) {
    RepeatMode.OFF -> "Off"
    RepeatMode.ALL -> "All"
    RepeatMode.ONE -> "One"
}

@Composable
fun VideoPlayerScreen(
    files: List<File>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val inPip by MainActivity.isInPip.collectAsState()

    // Playlist = same-folder siblings with any queued videos (Play Next /
    // Add to Queue from the file list) inserted after the starting file.
    val playlistAndQueue = remember(files, initialIndex) {
        val queued = PlayerStore.consumeQueue(context, FileKind.VIDEO)
            .map { File(it) }
            .filter { q -> files.none { it.absolutePath == q.absolutePath } }
        val merged = files.toMutableList()
        if (merged.isEmpty()) merged.addAll(queued)
        else merged.addAll(
            (initialIndex + 1).coerceIn(0, merged.size), queued
        )
        merged.toList() to queued
    }
    val playlist = playlistAndQueue.first
    val queueInserted = playlistAndQueue.second

    var index by remember(files, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (playlist.size - 1).coerceAtLeast(0)))
    }
    val file = playlist.getOrNull(index) ?: files.firstOrNull() ?: File("")
    // Long-lived closures (player listeners, dispose, ticker) must always
    // see the current file, not the one from first composition.
    val currentFileState = rememberUpdatedState(file)

    var textureView by remember { mutableStateOf<TextureView?>(null) }
    var surfaceReady by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var autoplayOnLoad by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var fullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var locked by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    // (deltaMs, nonce) — the nonce restarts the hide timer on repeated skips.
    var skipIndicator by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var skipNonce by remember { mutableIntStateOf(0) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pendingStartMs by remember { mutableIntStateOf(0) }
    var resumedFromMs by remember { mutableIntStateOf(0) }
    var holdSpeedActive by remember { mutableStateOf(false) }
    var backgroundHandoff by remember { mutableStateOf(false) }

    // Player settings (remembered across sessions).
    var seekSeconds by remember { mutableIntStateOf(PlayerStore.seekSeconds(context)) }
    var orientationLock by remember {
        mutableStateOf(PlayerStore.orientationLock(context))
    }
    var brightness by remember { mutableFloatStateOf(PlayerStore.brightness(context)) }
    var speed by remember { mutableFloatStateOf(PlayerStore.videoSpeed(context)) }
    var aspectMode by remember { mutableStateOf(PlayerStore.aspectMode(context)) }
    var playerVolumePercent by remember {
        mutableIntStateOf(PlayerStore.playerVolumePercent(context))
    }
    // PiP button only exists on phones that actually have PiP.
    val pipSupported = remember { MainActivity.isPipSupported(context) }
    var repeatMode by remember { mutableStateOf(PlayerStore.repeatMode(context)) }
    var shuffle by remember { mutableStateOf(PlayerStore.shuffle(context)) }
    var isFavorite by remember(file.absolutePath) {
        mutableStateOf(PlayerStore.isFavorite(context, file.absolutePath))
    }

    var showMenu by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAspectDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showVolumeDialog by remember { mutableStateOf(false) }

    fun saveResume() {
        val mp = mediaPlayer ?: return
        try {
            PlayerStore.saveResume(
                context = context,
                path = currentFileState.value.absolutePath,
                positionMs = mp.currentPosition,
                durationMs = mp.duration.coerceAtLeast(0),
                isVideo = true,
            )
        } catch (e: Exception) {
            // Player is going away; ignore.
        }
    }

    fun releaseVideoPlayer() {
        try {
            mediaPlayer?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        try {
            mediaPlayer?.release()
        } catch (e: Exception) {
            // Ignore.
        }
        mediaPlayer = null
        try {
            surfaceRef?.release()
        } catch (e: Exception) {
            // Ignore.
        }
        surfaceRef = null
    }

    fun applySpeedToPlayer(value: Float) {
        val mp = mediaPlayer ?: return
        try {
            val wasPlaying = isPlaying
            mp.playbackParams = mp.playbackParams.setSpeed(value)
            if (!wasPlaying) {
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

    fun setSpeed(value: Float) {
        val clamped = value.coerceIn(0.25f, 3f)
        speed = clamped
        PlayerStore.setVideoSpeed(context, clamped)
        if (!holdSpeedActive) applySpeedToPlayer(clamped)
    }

    fun applyPlayerVolume() {
        val gain = PlayerStore.playerVolumeGain(playerVolumePercent)
        try {
            mediaPlayer?.setVolume(gain, gain)
        } catch (e: Exception) {
            // Player not prepared yet; applied again onPrepared.
        }
    }

    fun setPlayerVolumePercent(percent: Int) {
        playerVolumePercent = percent.coerceIn(0, 100)
        PlayerStore.setPlayerVolumePercent(context, playerVolumePercent)
        applyPlayerVolume()
        // Keep a background service (if any) on the same level.
        AudioService.setPlayerVolumePercent(context, playerVolumePercent)
    }

    fun applyFullscreen(on: Boolean) {
        fullscreen = on
        val act = activity ?: return
        val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
        if (on) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun skipBy(deltaMs: Int) {
        if (locked || inPip) return
        val mp = mediaPlayer ?: return
        val current = try {
            mp.currentPosition
        } catch (e: Exception) {
            positionMs
        }
        val target = if (durationMs > 0) {
            (current + deltaMs).coerceIn(0, durationMs)
        } else {
            (current + deltaMs).coerceAtLeast(0)
        }
        try {
            mp.seekTo(target)
        } catch (e: Exception) {
            // Player is going away; ignore.
        }
        positionMs = target
        skipNonce++
        skipIndicator = deltaMs to skipNonce
    }

    fun goTo(newIndex: Int) {
        if (newIndex !in playlist.indices || newIndex == index) return
        saveResume()
        autoplayOnLoad = true
        index = newIndex
    }

    fun playNext(manual: Boolean) {
        when {
            shuffle && playlist.size > 1 -> {
                var next = index
                while (next == index) next = Random.nextInt(playlist.size)
                goTo(next)
            }
            index + 1 in playlist.indices -> goTo(index + 1)
            repeatMode == RepeatMode.ALL && playlist.size > 1 -> goTo(0)
            manual -> gestureHint = "End of playlist"
            else -> {
                isPlaying = false
                controlsVisible = true
            }
        }
    }

    fun playPrevious() {
        when {
            index - 1 in playlist.indices -> goTo(index - 1)
            repeatMode == RepeatMode.ALL && playlist.size > 1 ->
                goTo(playlist.lastIndex)
            else -> gestureHint = "Start of playlist"
        }
    }

    fun onCompleted() {
        PlayerStore.clearResume(context, currentFileState.value.absolutePath)
        if (repeatMode == RepeatMode.ONE) {
            try {
                mediaPlayer?.seekTo(0)
                mediaPlayer?.start()
                isPlaying = true
                positionMs = 0
            } catch (e: Exception) {
                isPlaying = false
                controlsVisible = true
            }
            return
        }
        if (shuffle && playlist.size > 1 ||
            index + 1 in playlist.indices ||
            (repeatMode == RepeatMode.ALL && playlist.size > 1)
        ) {
            playNext(manual = false)
        } else {
            isPlaying = false
            positionMs = durationMs
            controlsVisible = true
        }
    }

    fun enterPip() {
        val act = activity ?: return
        if (!pipSupported) return // Button is hidden; defensive only.
        if (!MainActivity.isPipAllowed(context)) {
            // Supported but blocked in system settings: guide the user
            // there instead of failing silently. PiP has no runtime
            // permission dialog to request.
            gestureHint =
                "Allow Picture-in-picture for SP File Manager, then try again"
            // The PiP settings action is not a public SDK constant,
            // so use its string value with an app-details fallback.
            val pipSettings = Intent(
                "android.settings.PICTURE_IN_PICTURE_SETTINGS",
                Uri.parse("package:${context.packageName}"),
            )
            try {
                context.startActivity(pipSettings)
            } catch (e: Exception) {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"),
                        )
                    )
                } catch (e2: Exception) {
                    // No settings screen opened; hint above explains.
                }
            }
            return
        }
        try {
            val ratio = if (videoWidth > 0 && videoHeight > 0) {
                // PiP aspect must stay within Android's allowed range.
                val value = (videoWidth.toFloat() / videoHeight.toFloat())
                    .coerceIn(0.42f, 2.38f)
                Rational((value * 100).toInt(), 100)
            } else {
                Rational(16, 9)
            }
            val entered = act.enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(ratio)
                    .build()
            )
            if (!entered) {
                gestureHint =
                    "Picture-in-picture could not start on this phone"
            }
        } catch (e: Exception) {
            gestureHint = "Picture-in-picture is not available on this phone"
        }
    }

    fun startBackgroundPlay() {
        saveResume()
        backgroundHandoff = true
        AudioService.play(
            context = context,
            files = playlist,
            index = index,
            startPositionMs = try {
                mediaPlayer?.currentPosition ?: positionMs
            } catch (e: Exception) {
                positionMs
            },
            isVideoBackground = true,
            speed = speed,
        )
        onBack()
    }

    // While locked, Back must not leave the player; it only reveals the
    // unlock affordance and explains how to unlock.
    BackHandler(enabled = locked) {
        showUnlock = true
        gestureHint = "Locked — tap Unlock to unlock"
    }

    // Orientation: locked landscape when the setting is on or in
    // fullscreen; otherwise the phone's own rotation is respected.
    LaunchedEffect(fullscreen, orientationLock) {
        activity?.requestedOrientation =
            if (fullscreen || orientationLock) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
    }

    // Remembered brightness, applied as soon as the player opens.
    LaunchedEffect(Unit) {
        activity?.let { act ->
            val attrs = act.window.attributes
            attrs.screenBrightness = brightness
            act.window.attributes = attrs
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            saveResume()
            // Unplayed queued videos go back to the holding queue, unless
            // background play took the whole playlist over.
            if (!backgroundHandoff && queueInserted.isNotEmpty()) {
                val remaining = playlist.drop(index + 1).filter { candidate ->
                    queueInserted.any { it.absolutePath == candidate.absolutePath }
                }
                if (remaining.isNotEmpty()) {
                    PlayerStore.requeueFront(
                        context, remaining.map { it.absolutePath }
                    )
                }
            }
            MainActivity.pipAutoEnter = false
            releaseVideoPlayer()
            // Restore the normal screen setup.
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.let { act ->
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                val attrs = act.window.attributes
                attrs.screenBrightness = -1f
                act.window.attributes = attrs
            }
        }
    }

    // Load (or switch) the current playlist item. Also reruns when the
    // TextureView surface returns (e.g. after screen-off), resuming
    // from the saved position.
    LaunchedEffect(textureView, index, surfaceReady) {
        val tv = textureView ?: return@LaunchedEffect
        if (!surfaceReady) return@LaunchedEffect
        val current = playlist.getOrNull(index) ?: return@LaunchedEffect
        error = null
        positionMs = 0
        durationMs = 0
        zoom = 1f
        resumedFromMs = 0
        PlayerStore.addRecent(context, current.absolutePath)

        // Take over from background/audio-only playback of the same file:
        // stop the service and continue exactly where it had reached.
        // A different background track is paused so sounds never overlap.
        val serviceState = AudioService.state.value
        pendingStartMs = if (
            serviceState.isVideoBackground &&
            serviceState.currentPath == current.absolutePath
        ) {
            val at = AudioService.positionMs()
            AudioService.send(context, AudioService.ACTION_STOP)
            resumedFromMs = at
            at
        } else {
            if (serviceState.currentPath != null && serviceState.isPlaying) {
                AudioService.send(context, AudioService.ACTION_TOGGLE)
            }
            val resume = PlayerStore.resumeFor(context, current.absolutePath)
            val at = resume?.positionMs ?: 0
            if (at >= 5_000) resumedFromMs = at
            at
        }

        releaseVideoPlayer()
        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setDataSource(current.absolutePath)
            val surface = Surface(tv.surfaceTexture)
            surfaceRef = surface
            mp.setSurface(surface)
            mp.setOnPreparedListener { prepared ->
                durationMs = prepared.duration.coerceAtLeast(0)
                videoWidth = prepared.videoWidth
                videoHeight = prepared.videoHeight
                prepared.setOnVideoSizeChangedListener { _, w, h ->
                    videoWidth = w
                    videoHeight = h
                }
                applySpeedToPlayer(if (holdSpeedActive) 2f else speed)
                applyPlayerVolume()
                if (pendingStartMs > 0) {
                    try {
                        prepared.seekTo(pendingStartMs)
                        positionMs = pendingStartMs
                    } catch (e: Exception) {
                        // Start from the beginning instead.
                    }
                }
                if (autoplayOnLoad) {
                    prepared.start()
                    isPlaying = true
                } else {
                    isPlaying = false
                }
            }
            mp.setOnCompletionListener { onCompleted() }
            mp.setOnErrorListener { _, _, _ ->
                error = "This video could not be played. The format " +
                    "(such as some MKV files) may not be supported on this phone."
                isPlaying = false
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            error = "This video could not be played. The format " +
                "(such as some MKV files) may not be supported on this phone."
            isPlaying = false
        }
    }

    // Position ticker + periodic resume save + PiP auto-enter flag.
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            delay(500)
            ticks++
            val mp = mediaPlayer
            if (mp != null && !scrubbing) {
                try {
                    positionMs = mp.currentPosition
                    if (durationMs <= 0) durationMs = mp.duration.coerceAtLeast(0)
                    isPlaying = mp.isPlaying
                } catch (e: Exception) {
                    // Player is closing; ignore.
                }
            }
            if (ticks % 10 == 0 && isPlaying) saveResume()
            MainActivity.pipAutoEnter = isPlaying && !locked && error == null
            if (videoWidth > 0 && videoHeight > 0) {
                MainActivity.pipAspectWidth = videoWidth
                MainActivity.pipAspectHeight = videoHeight
            }
        }
    }

    LaunchedEffect(gestureHint) {
        if (gestureHint != null && !holdSpeedActive) {
            delay(1400)
            gestureHint = null
        }
    }

    LaunchedEffect(skipIndicator) {
        if (skipIndicator != null) {
            delay(700)
            skipIndicator = null
        }
    }

    LaunchedEffect(showUnlock, locked) {
        if (locked && showUnlock) {
            delay(3000)
            showUnlock = false
        }
    }

    LaunchedEffect(resumedFromMs) {
        if (resumedFromMs > 0) {
            delay(6_000)
            resumedFromMs = 0
        }
    }

    if (showSpeedDialog) {
        SpeedDialog(
            title = "Playback speed",
            current = speed,
            onPick = { setSpeed(it) },
            onDismiss = { showSpeedDialog = false },
        )
    }
    if (showVolumeDialog) {
        VolumeDialog(
            currentPercent = playerVolumePercent,
            onPickPercent = { setPlayerVolumePercent(it) },
            // Boost lives in the audio/background engine; it applies
            // as soon as background play starts.
            currentBoostDb = null,
            onPickBoostDb = {},
            onDismiss = { showVolumeDialog = false },
        )
    }
    if (showSettingsDialog) {
        PlayerSettingsDialog(
            onChanged = {
                seekSeconds = PlayerStore.seekSeconds(context)
                orientationLock = PlayerStore.orientationLock(context)
            },
            onDismiss = { showSettingsDialog = false },
        )
    }
    if (showAspectDialog) {
        AlertDialog(
            onDismissRequest = { showAspectDialog = false },
            title = { Text("Aspect ratio", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    AspectMode.entries.forEach { mode ->
                        TextButton(
                            onClick = {
                                aspectMode = mode
                                PlayerStore.setAspectMode(context, mode)
                                zoom = 1f
                                showAspectDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                if (mode == aspectMode) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAspectDialog = false }) { Text("Close") }
            },
        )
    }
    if (showInfoDialog) {
        VideoInfoDialog(file = file) { showInfoDialog = false }
    }
    if (showPlaylistDialog) {
        PlaylistPickerDialog(
            path = file.absolutePath,
            onDone = {
                showPlaylistDialog = false
                gestureHint = it
            },
            onDismiss = { showPlaylistDialog = false },
        )
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
    ) {
        // -- Video surface, sized by aspect mode, pinch-zoomed by scale. --
        val containerW = maxWidth
        val containerH = maxHeight
        val videoAspect = if (videoWidth > 0 && videoHeight > 0) {
            videoWidth.toFloat() / videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val targetAspect = when (aspectMode) {
            AspectMode.FIT, AspectMode.FILL -> videoAspect
            AspectMode.STRETCH ->
                if (containerH.value > 0f) containerW.value / containerH.value
                else videoAspect
            AspectMode.RATIO_16_9 -> 16f / 9f
            AspectMode.RATIO_4_3 -> 4f / 3f
        }
        val containerAspect = if (containerH.value > 0f) {
            containerW.value / containerH.value
        } else {
            targetAspect
        }
        val displayW: Float
        val displayH: Float
        when (aspectMode) {
            AspectMode.STRETCH -> {
                displayW = containerW.value
                displayH = containerH.value
            }
            AspectMode.FILL -> {
                // Cover the screen; overflow is cropped by clipToBounds.
                if (targetAspect > containerAspect) {
                    displayH = containerH.value
                    displayW = displayH * targetAspect
                } else {
                    displayW = containerW.value
                    displayH = displayW / targetAspect
                }
            }
            else -> {
                // Fit inside the screen, keeping the target aspect.
                if (targetAspect > containerAspect) {
                    displayW = containerW.value
                    displayH = displayW / targetAspect
                } else {
                    displayH = containerH.value
                    displayW = displayH * targetAspect
                }
            }
        }
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { view ->
                    textureView = view
                    view.surfaceTextureListener =
                        object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surface: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                surfaceReady = true
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surface: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                // Aspect layout is handled in Compose.
                            }

                            override fun onSurfaceTextureDestroyed(
                                surface: SurfaceTexture,
                            ): Boolean {
                                // Screen off / leaving: save and release;
                                // the load effect recreates the player
                                // and resumes when the surface returns.
                                saveResume()
                                autoplayOnLoad = isPlaying
                                releaseVideoPlayer()
                                surfaceReady = false
                                return true
                            }

                            override fun onSurfaceTextureUpdated(
                                surface: SurfaceTexture,
                            ) {
                                // Per-frame callback: nothing to do.
                            }
                        }
                }
            },
            modifier = Modifier
                .align(Alignment.Center)
                .size(displayW.dp, displayH.dp)
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                },
        )

        // -- Gesture layer ---------------------------------------------------
        // One custom detector so every gesture coexists:
        //  tap = show/hide controls, double-tap left/right = -/+ seek step,
        //  press-and-hold = temporary 2x speed, left vertical swipe =
        //  brightness, right vertical swipe = volume (system volume, then
        //  extra-low player volume below its lowest step), pinch =
        //  zoom (centre-anchored). While locked or in PiP gestures do
        //  nothing. The detector restarts when lock/PiP/seek-step changes
        //  so it always sees current values.
        var lastTapAt by remember { mutableLongStateOf(0L) }
        var lastTapX by remember { mutableFloatStateOf(0f) }
        var tapToken by remember { mutableIntStateOf(0) }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked, inPip, seekSeconds) {
                    val audioManager =
                        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    awaitPointerEventScope {
                        var primaryId: PointerId? = null
                        var downTime = 0L
                        var downPos = Offset.Zero
                        var lastPos = Offset.Zero
                        var moved = false
                        var longActive = false
                        var pinching = false
                        var prevPinchDist = 0f
                        var volumeAccum = 0f
                        while (true) {
                            val event = withTimeoutOrNull(60) {
                                awaitPointerEvent()
                            }
                            if (event == null) {
                                // No touch event: check for press-and-hold.
                                if (primaryId != null && !moved && !longActive &&
                                    !locked && !inPip && isPlaying &&
                                    System.currentTimeMillis() - downTime > 450
                                ) {
                                    longActive = true
                                    holdSpeedActive = true
                                    applySpeedToPlayer(2f)
                                    gestureHint = "2x speed"
                                }
                                continue
                            }
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                if (longActive) {
                                    longActive = false
                                    holdSpeedActive = false
                                    applySpeedToPlayer(speed)
                                    gestureHint = null
                                }
                                pinching = true
                                moved = true
                                val dist =
                                    (pressed[0].position - pressed[1].position)
                                        .getDistance()
                                if (prevPinchDist > 0f && dist > 0f &&
                                    !locked && !inPip
                                ) {
                                    zoom = (zoom * dist / prevPinchDist)
                                        .coerceIn(1f, 3f)
                                }
                                prevPinchDist = dist
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            prevPinchDist = 0f
                            if (pressed.size == 1) {
                                val change = pressed[0]
                                if (primaryId == null) {
                                    primaryId = change.id
                                    downTime = System.currentTimeMillis()
                                    downPos = change.position
                                    lastPos = change.position
                                    moved = false
                                    pinching = false
                                    volumeAccum = 0f
                                } else if (change.id == primaryId) {
                                    val dy = change.position.y - lastPos.y
                                    if ((change.position - downPos)
                                            .getDistance() > 36f
                                    ) {
                                        moved = true
                                    }
                                    if (moved && !longActive && !locked &&
                                        !inPip && zoom <= 1.01f
                                    ) {
                                        if (downPos.x < size.width / 2) {
                                            brightness =
                                                (brightness - dy / 700f)
                                                    .coerceIn(0.01f, 1f)
                                            activity?.let { act ->
                                                val attrs = act.window.attributes
                                                attrs.screenBrightness = brightness
                                                act.window.attributes = attrs
                                            }
                                            gestureHint =
                                                "Brightness " +
                                                    "${(brightness * 100).toInt()}%"
                                        } else {
                                            // One volume ladder: swipe up
                                            // first restores extra-low
                                            // player volume to 100%, then
                                            // raises system volume; swipe
                                            // down lowers system volume to
                                            // its lowest step, then keeps
                                            // going into extra-low player
                                            // volume (5% per step).
                                            volumeAccum += dy
                                            val max = audioManager
                                                .getStreamMaxVolume(
                                                    AudioManager.STREAM_MUSIC
                                                )
                                            var current = audioManager
                                                .getStreamVolume(
                                                    AudioManager.STREAM_MUSIC
                                                )
                                            while (volumeAccum < -40f) {
                                                volumeAccum += 40f
                                                if (playerVolumePercent < 100) {
                                                    setPlayerVolumePercent(
                                                        (playerVolumePercent + 5)
                                                            .coerceAtMost(100)
                                                    )
                                                    if (current == 0) current = 1
                                                } else {
                                                    current = (current + 1)
                                                        .coerceIn(0, max)
                                                }
                                            }
                                            while (volumeAccum > 40f) {
                                                volumeAccum -= 40f
                                                when {
                                                    current > 1 -> current -= 1
                                                    current == 1 &&
                                                        playerVolumePercent > 0 ->
                                                        setPlayerVolumePercent(
                                                            (playerVolumePercent - 5)
                                                                .coerceAtLeast(0)
                                                        )
                                                    current == 1 -> current = 0
                                                }
                                            }
                                            audioManager.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                current, 0
                                            )
                                            gestureHint = if (
                                                playerVolumePercent < 100
                                            ) {
                                                "Player volume " +
                                                    "$playerVolumePercent% " +
                                                    "(extra-low)"
                                            } else {
                                                "Volume " +
                                                    "${current * 100 / max.coerceAtLeast(1)}%"
                                            }
                                        }
                                    }
                                    lastPos = change.position
                                }
                                change.consume()
                            } else if (pressed.isEmpty() && primaryId != null) {
                                val heldMs =
                                    System.currentTimeMillis() - downTime
                                if (longActive) {
                                    longActive = false
                                    holdSpeedActive = false
                                    applySpeedToPlayer(speed)
                                    gestureHint = null
                                } else if (!moved && !pinching && heldMs < 400 &&
                                    !locked && !inPip
                                ) {
                                    // Tap, with manual double-tap detection.
                                    val now = System.currentTimeMillis()
                                    val sameHalf =
                                        (downPos.x < size.width / 2) ==
                                            (lastTapX < size.width / 2)
                                    if (now - lastTapAt < 350 && sameHalf) {
                                        tapToken++
                                        lastTapAt = 0L
                                        if (downPos.x < size.width / 2) {
                                            skipBy(-seekSeconds * 1000)
                                        } else {
                                            skipBy(seekSeconds * 1000)
                                        }
                                    } else {
                                        lastTapAt = now
                                        lastTapX = downPos.x
                                        val token = ++tapToken
                                        scope.launch {
                                            delay(350)
                                            if (token == tapToken) {
                                                controlsVisible =
                                                    !controlsVisible
                                            }
                                        }
                                    }
                                }
                                if (moved) {
                                    // Remember the brightness for next time.
                                    PlayerStore.setBrightness(
                                        context, brightness
                                    )
                                }
                                primaryId = null
                                moved = false
                                pinching = false
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
        )

        if (error != null && !inPip) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    error ?: "",
                    color = Color.White,
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        if (!inPip) {
            gestureHint?.let { hint ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .displayCutoutPadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        hint,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(top = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            skipIndicator?.let { (deltaMs, _) ->
                val forward = deltaMs > 0
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 48.dp),
                    contentAlignment = if (forward) {
                        Alignment.CenterEnd
                    } else {
                        Alignment.CenterStart
                    },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Icon(
                            if (forward) skipForwardIcon(seekSeconds)
                            else skipBackIcon(seekSeconds),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            if (forward) "+${seekSeconds}s"
                            else "-${seekSeconds}s",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            if (!isPlaying && error == null && !locked) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = {
                            mediaPlayer?.start()
                            isPlaying = true
                        },
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(38.dp))
                            .background(Color.Black.copy(alpha = 0.5f)),
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
            }

            // Resume / zoom chips, clear of the navigation bar.
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (controlsVisible && !locked) 132.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (resumedFromMs > 0 && !locked) {
                    TextButton(
                        onClick = {
                            mediaPlayer?.seekTo(0)
                            positionMs = 0
                            resumedFromMs = 0
                            PlayerStore.clearResume(context, file.absolutePath)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.65f)),
                    ) {
                        Icon(
                            Icons.Filled.RestartAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "${Format.duration(resumedFromMs.toLong())} — " +
                                    "start over",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (zoom > 1.01f && !locked) {
                    TextButton(
                        onClick = { zoom = 1f },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.65f)),
                    ) {
                        Icon(
                            Icons.Filled.ZoomOutMap,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "${formatSpeed(zoom)} — reset",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            if (locked) {
                // Only affordance while locked: a small semi-transparent
                // lock in the corner, kept clear of the status/navigation
                // bars and the display cutout in both orientations.
                // Tapping it reveals an Unlock button briefly, so a stray
                // tap cannot unlock.
                Column(
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(12.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    IconButton(
                        onClick = { showUnlock = !showUnlock },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription =
                                "Locked. Tap to show the unlock button",
                            tint = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    if (showUnlock) {
                        Spacer(Modifier.size(8.dp))
                        IconButton(
                            onClick = {
                                locked = false
                                showUnlock = false
                                controlsVisible = true
                                gestureHint = "Unlocked"
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color.Black.copy(alpha = 0.65f)),
                        ) {
                            Icon(
                                Icons.Filled.LockOpen,
                                contentDescription = "Unlock controls",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            } else if (controlsVisible) {
                // Top bar. The translucent background runs edge to edge,
                // but the content is padded clear of the status bar,
                // navigation bar (side-mounted in landscape) and display
                // cutout, so every control stays fully tappable with
                // gesture or 3-button navigation, in portrait and
                // landscape. In fullscreen the bars are hidden and these
                // insets shrink to zero; the extra fixed padding still
                // keeps controls off the screen edges.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        saveResume()
                        onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            file.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (playlist.size > 1) {
                            Text(
                                "${index + 1} of ${playlist.size}" +
                                    if (shuffle) " • Shuffle" else "" +
                                    if (repeatMode != RepeatMode.OFF) {
                                        " • Repeat ${repeatLabel(repeatMode)}"
                                    } else "",
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                            )
                        }
                    }
                    IconButton(onClick = {
                        isFavorite = PlayerStore.toggleFavorite(
                            context, file.absolutePath
                        )
                        gestureHint = if (isFavorite) {
                            "Added to Favorites"
                        } else {
                            "Removed from Favorites"
                        }
                    }) {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite
                            else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = Color.White,
                        )
                    }
                    if (pipSupported) {
                        IconButton(onClick = { enterPip() }) {
                            Icon(
                                Icons.Filled.PictureInPictureAlt,
                                contentDescription = "Picture-in-picture",
                                tint = Color.White,
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = Color.White,
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text("Aspect ratio: ${aspectMode.label}")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.AspectRatio,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showAspectDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text("Repeat: ${repeatLabel(repeatMode)}")
                                },
                                leadingIcon = {
                                    Icon(
                                        if (repeatMode == RepeatMode.ONE) {
                                            Icons.Filled.RepeatOne
                                        } else {
                                            Icons.Filled.Repeat
                                        },
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    repeatMode = nextRepeatMode(repeatMode)
                                    PlayerStore.setRepeatMode(
                                        context, repeatMode
                                    )
                                    gestureHint =
                                        "Repeat ${repeatLabel(repeatMode)}"
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Shuffle: " +
                                            if (shuffle) "On" else "Off"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Shuffle,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    shuffle = !shuffle
                                    PlayerStore.setShuffle(context, shuffle)
                                    gestureHint = if (shuffle) {
                                        "Shuffle on"
                                    } else {
                                        "Shuffle off"
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Volume: $playerVolumePercent%" +
                                            if (playerVolumePercent < 100) {
                                                " (extra-low)"
                                            } else ""
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.VolumeUp,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showVolumeDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Background play (audio only)") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Headphones,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    startBackgroundPlay()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Add to playlist") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.PlaylistAdd,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showPlaylistDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Video info") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Info,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showInfoDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Player settings") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Settings,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showSettingsDialog = true
                                },
                            )
                        }
                    }
                }

                // Bottom controls, padded above the navigation bar.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Format.duration(
                                (if (scrubbing) scrubValue
                                else positionMs.toFloat()).toLong()
                            ),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = (if (scrubbing) scrubValue
                            else positionMs.toFloat())
                                .coerceIn(
                                    0f,
                                    durationMs.coerceAtLeast(1).toFloat()
                                ),
                            onValueChange = {
                                scrubbing = true
                                scrubValue = it
                            },
                            onValueChangeFinished = {
                                mediaPlayer?.seekTo(scrubValue.toInt())
                                positionMs = scrubValue.toInt()
                                scrubbing = false
                            },
                            valueRange = 0f..
                                durationMs.coerceAtLeast(1).toFloat(),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )
                        Text(
                            Format.duration(durationMs.toLong()),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = { showSpeedDialog = true }) {
                            Text(
                                if (holdSpeedActive) "2x"
                                else formatSpeed(speed),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        IconButton(
                            onClick = { playPrevious() },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Filled.SkipPrevious,
                                contentDescription = "Previous video",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { skipBy(-seekSeconds * 1000) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                skipBackIcon(seekSeconds),
                                contentDescription =
                                    "Back $seekSeconds seconds",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = {
                                val mp = mediaPlayer ?: return@IconButton
                                try {
                                    if (mp.isPlaying) {
                                        mp.pause()
                                        isPlaying = false
                                        saveResume()
                                    } else {
                                        mp.start()
                                        isPlaying = true
                                    }
                                } catch (e: Exception) {
                                    // Player not prepared yet; ignore.
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                if (isPlaying) Icons.Filled.Pause
                                else Icons.Filled.PlayArrow,
                                contentDescription =
                                    if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        IconButton(
                            onClick = { skipBy(seekSeconds * 1000) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                skipForwardIcon(seekSeconds),
                                contentDescription =
                                    "Forward $seekSeconds seconds",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { playNext(manual = true) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Filled.SkipNext,
                                contentDescription = "Next video",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = {
                                locked = true
                                showUnlock = false
                                controlsVisible = false
                                gestureHint = "Locked"
                            },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = "Lock controls",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { applyFullscreen(!fullscreen) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                if (fullscreen) {
                                    Icons.Filled.FullscreenExit
                                } else {
                                    Icons.Filled.Fullscreen
                                },
                                contentDescription = if (fullscreen) {
                                    "Exit fullscreen"
                                } else {
                                    "Fullscreen"
                                },
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoInfoDialog(file: File, onDismiss: () -> Unit) {
    val lines by produceState<List<InfoLine>?>(
        initialValue = null,
        file.absolutePath,
    ) {
        value = withContext(Dispatchers.IO) { MediaInfo.load(file) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Video info", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val loaded = lines
                if (loaded == null) {
                    Text(
                        "Reading video details…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    loaded.forEach { line ->
                        Column {
                            Text(
                                line.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                line.value,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

// ---------------------------------------------------------------------------
// Audio player (background playback via AudioService)
// ---------------------------------------------------------------------------

private fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = ((remainingMs + 999) / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    files: List<File>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by AudioService.state.collectAsState()
    var positionMs by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showVolumeDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var resumedFromMs by remember { mutableIntStateOf(0) }
    var seekSeconds by remember { mutableIntStateOf(PlayerStore.seekSeconds(context)) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Queued audio (Play Next / Add to Queue) joins after the starting
    // track; if that track is already playing in the service, the queue
    // is inserted into the live playlist instead.
    val playlistAndQueue = remember(files, initialIndex) {
        val queued = PlayerStore.consumeQueue(context, FileKind.AUDIO)
            .map { File(it) }
            .filter { q -> files.none { it.absolutePath == q.absolutePath } }
        val merged = files.toMutableList()
        if (merged.isEmpty()) merged.addAll(queued)
        else merged.addAll(
            (initialIndex + 1).coerceIn(0, merged.size), queued
        )
        merged.toList() to queued
    }
    val mergedFiles = playlistAndQueue.first
    val queueInserted = playlistAndQueue.second

    LaunchedEffect(files, initialIndex) {
        val target = files.getOrNull(initialIndex) ?: return@LaunchedEffect
        if (state.currentPath == target.absolutePath &&
            !state.isVideoBackground
        ) {
            if (queueInserted.isNotEmpty()) {
                AudioService.enqueue(context, queueInserted, playNext = true)
            }
        } else {
            val resume = PlayerStore.resumeFor(context, target.absolutePath)
            val startAt = resume?.positionMs ?: 0
            if (startAt >= 5_000) resumedFromMs = startAt
            AudioService.play(
                context = context,
                files = mergedFiles,
                index = initialIndex.coerceIn(
                    0, (mergedFiles.size - 1).coerceAtLeast(0)
                ),
                startPositionMs = startAt,
            )
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            if (!scrubbing) positionMs = AudioService.positionMs()
        }
    }

    // Tick once a second while a sleep timer is running so the countdown
    // stays current. The timer itself lives in AudioService and keeps
    // running in the background even if this screen is closed.
    LaunchedEffect(state.sleepTimerEndAtMillis) {
        while (state.sleepTimerEndAtMillis != null) {
            nowMillis = System.currentTimeMillis()
            if (nowMillis >= (state.sleepTimerEndAtMillis ?: 0L)) break
            delay(1000)
        }
        nowMillis = System.currentTimeMillis()
    }

    LaunchedEffect(resumedFromMs) {
        if (resumedFromMs > 0) {
            delay(6_000)
            resumedFromMs = 0
        }
    }

    LaunchedEffect(message) {
        if (message != null) {
            delay(2_500)
            message = null
        }
    }

    val sleepRemainingMs = state.sleepTimerEndAtMillis?.let { it - nowMillis }
        ?.takeIf { it > 0 }

    val currentFile = state.currentPath?.let { File(it) }
    var isFavorite by remember(state.currentPath) {
        mutableStateOf(
            state.currentPath?.let { PlayerStore.isFavorite(context, it) }
                ?: false
        )
    }
    val art by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        state.currentPath,
    ) {
        value = currentFile?.let {
            withContext(Dispatchers.IO) { Thumbnails.load(it, 512) }
        }
    }
    val lyrics by produceState<List<LyricLine>>(
        initialValue = emptyList(),
        state.currentPath,
    ) {
        value = currentFile?.let {
            withContext(Dispatchers.IO) { Lyrics.loadFor(it) }
        } ?: emptyList()
    }
    val currentLyricIndex = remember(lyrics, positionMs) {
        var found = -1
        for ((i, line) in lyrics.withIndex()) {
            if (line.timeMs in 0..positionMs.toLong()) found = i
            else if (line.timeMs > positionMs) break
        }
        found
    }

    // Show the live service playlist when it is the one playing (it may
    // contain queued tracks); otherwise the list this screen opened with.
    val displayFiles = if (
        state.playlist.isNotEmpty() &&
        state.currentPath != null &&
        mergedFiles.any { it.absolutePath == state.currentPath }
    ) {
        state.playlist.map { File(it) }
    } else {
        mergedFiles
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = {
                Text("Sleep timer", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Column {
                    if (sleepRemainingMs != null) {
                        Text(
                            "Stops in ${formatCountdown(sleepRemainingMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    val options = listOf(0, 5, 10, 15, 30, 45, 60)
                    options.forEach { minutes ->
                        TextButton(
                            onClick = {
                                AudioService.setSleepTimer(context, minutes)
                                showSleepDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (minutes == 0) "Off" else "$minutes minutes",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) {
                    Text("Close", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
    if (showSpeedDialog) {
        SpeedDialog(
            title = "Playback speed",
            current = state.speed,
            onPick = { AudioService.setSpeed(context, it) },
            onDismiss = { showSpeedDialog = false },
        )
    }
    if (showVolumeDialog) {
        VolumeDialog(
            currentPercent = state.playerVolumePercent,
            onPickPercent = {
                AudioService.setPlayerVolumePercent(context, it)
            },
            currentBoostDb = state.volumeBoostDb,
            onPickBoostDb = { AudioService.setVolumeBoostDb(context, it) },
            onDismiss = { showVolumeDialog = false },
        )
    }
    if (showSettingsDialog) {
        PlayerSettingsDialog(
            onChanged = { seekSeconds = PlayerStore.seekSeconds(context) },
            onDismiss = { showSettingsDialog = false },
        )
    }
    if (showPlaylistDialog && currentFile != null) {
        PlaylistPickerDialog(
            path = currentFile.absolutePath,
            onDone = {
                showPlaylistDialog = false
                message = it
            },
            onDismiss = { showPlaylistDialog = false },
        )
    }

    Scaffold(
        // Keep all content (especially the playback controls) clear of the
        // status bar, navigation bar and display cutout.
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text("Audio Player", style = MaterialTheme.typography.titleLarge)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val path = state.currentPath ?: return@IconButton
                        isFavorite = PlayerStore.toggleFavorite(context, path)
                        message = if (isFavorite) {
                            "Added to Favorites"
                        } else {
                            "Removed from Favorites"
                        }
                    }) {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite
                            else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    IconButton(onClick = { showPlaylistDialog = true }) {
                        Icon(
                            Icons.Filled.PlaylistAdd,
                            contentDescription = "Add to playlist",
                        )
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "Player settings",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!showLyrics) {
                Box(
                    Modifier
                        .size(200.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = art
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            Icons.Filled.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(96.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.size(14.dp))
            }
            Text(
                state.currentName.ifEmpty { "No track selected" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.error?.let {
                Spacer(Modifier.size(6.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            message?.let {
                Spacer(Modifier.size(6.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (resumedFromMs > 0) {
                TextButton(onClick = {
                    AudioService.seek(context, 0)
                    positionMs = 0
                    resumedFromMs = 0
                    state.currentPath?.let {
                        PlayerStore.clearResume(context, it)
                    }
                }) {
                    Icon(
                        Icons.Filled.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "${Format.duration(resumedFromMs.toLong())} — " +
                            "start over",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Spacer(Modifier.size(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Format.duration(
                        (if (scrubbing) scrubValue else positionMs.toFloat()).toLong()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Slider(
                    value = (if (scrubbing) scrubValue else positionMs.toFloat())
                        .coerceIn(0f, state.durationMs.coerceAtLeast(1).toFloat()),
                    onValueChange = {
                        scrubbing = true
                        scrubValue = it
                    },
                    onValueChangeFinished = {
                        AudioService.seek(context, scrubValue.toInt())
                        positionMs = scrubValue.toInt()
                        scrubbing = false
                    },
                    valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                Text(
                    Format.duration(state.durationMs.toLong()),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Main transport controls: navigationBarsPadding keeps them
            // fully tappable above the navigation bar (gesture or
            // 3-button) in addition to the Scaffold safe-drawing insets.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.navigationBarsPadding(),
            ) {
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_PREV) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(
                    onClick = {
                        AudioService.skip(context, -seekSeconds * 1000)
                        positionMs = (positionMs - seekSeconds * 1000)
                            .coerceAtLeast(0)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        skipBackIcon(seekSeconds),
                        contentDescription = "Back $seekSeconds seconds",
                    )
                }
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_TOGGLE) },
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(
                    onClick = {
                        AudioService.skip(context, seekSeconds * 1000)
                        positionMs = if (state.durationMs > 0) {
                            (positionMs + seekSeconds * 1000)
                                .coerceAtMost(state.durationMs)
                        } else {
                            positionMs + seekSeconds * 1000
                        }
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        skipForwardIcon(seekSeconds),
                        contentDescription = "Forward $seekSeconds seconds",
                    )
                }
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_NEXT) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            // Repeat / shuffle / speed / boost / lyrics / stop.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                IconButton(onClick = {
                    AudioService.setShuffle(context, !state.shuffle)
                }) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffle) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = {
                        AudioService.setRepeatMode(
                            context, nextRepeatMode(state.repeatMode)
                        )
                    }) {
                        Icon(
                            if (state.repeatMode == RepeatMode.ONE) {
                                Icons.Filled.RepeatOne
                            } else {
                                Icons.Filled.Repeat
                            },
                            contentDescription =
                                "Repeat ${repeatLabel(state.repeatMode)}",
                            tint = if (state.repeatMode != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        repeatLabel(state.repeatMode),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.repeatMode != RepeatMode.OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { showSpeedDialog = true }) {
                        Icon(
                            Icons.Filled.Speed,
                            contentDescription =
                                "Playback speed ${formatSpeed(state.speed)}",
                            tint = if (state.speed != 1f) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        formatSpeed(state.speed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = { showVolumeDialog = true }) {
                        Icon(
                            when {
                                state.playerVolumePercent == 0 ->
                                    Icons.Filled.VolumeOff
                                state.playerVolumePercent < 100 ->
                                    Icons.Filled.VolumeDown
                                else -> Icons.Filled.VolumeUp
                            },
                            contentDescription = "Volume " +
                                "${state.playerVolumePercent}%" +
                                if (state.volumeBoostDb > 0) {
                                    ", boost +${state.volumeBoostDb} dB"
                                } else {
                                    ""
                                },
                            tint = if (state.playerVolumePercent < 100 ||
                                state.volumeBoostDb > 0
                            ) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        when {
                            state.playerVolumePercent < 100 &&
                                state.volumeBoostDb > 0 ->
                                "${state.playerVolumePercent}% " +
                                    "+${state.volumeBoostDb}dB"
                            state.playerVolumePercent < 100 ->
                                "${state.playerVolumePercent}%"
                            state.volumeBoostDb > 0 ->
                                "+${state.volumeBoostDb}dB"
                            else -> "100%"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(
                        Icons.Filled.TextSnippet,
                        contentDescription = "Lyrics",
                        tint = if (showLyrics) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(
                    onClick = {
                        AudioService.send(context, AudioService.ACTION_STOP)
                        onBack()
                    },
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop")
                }
            }
            // The one sleep-timer control (merged in v1.0.3; icon
            // button since v1.0.4, countdown shown only while active).
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = { showSleepDialog = true }) {
                    Icon(
                        Icons.Filled.Bedtime,
                        contentDescription = if (sleepRemainingMs != null) {
                            "Sleep timer, stops in " +
                                formatCountdown(sleepRemainingMs)
                        } else {
                            "Sleep timer"
                        },
                        tint = if (sleepRemainingMs != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    if (sleepRemainingMs != null) {
                        formatCountdown(sleepRemainingMs)
                    } else {
                        "Sleep"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (sleepRemainingMs != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Text(
                "Keeps playing in the background — control it from the notification",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.size(12.dp))
            if (showLyrics) {
                Text(
                    "Lyrics",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                )
                if (lyrics.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "No lyrics found. Put a .lrc file with the " +
                                "same name next to this song.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    val listState = rememberLazyListState()
                    LaunchedEffect(currentLyricIndex) {
                        if (currentLyricIndex >= 0) {
                            try {
                                listState.animateScrollToItem(
                                    (currentLyricIndex - 2).coerceAtLeast(0)
                                )
                            } catch (e: Exception) {
                                // List is going away; ignore.
                            }
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        itemsIndexed(lyrics) { lineIndex, line ->
                            val isCurrent = lineIndex == currentLyricIndex
                            Text(
                                line.text,
                                style = if (isCurrent) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                                fontWeight = if (isCurrent) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = line.timeMs >= 0) {
                                        AudioService.seek(
                                            context, line.timeMs.toInt()
                                        )
                                        positionMs = line.timeMs.toInt()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            } else if (displayFiles.size > 1) {
                Text(
                    "Playlist (${displayFiles.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                )
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    itemsIndexed(
                        displayFiles,
                        key = { itemIndex, f -> "$itemIndex|${f.absolutePath}" },
                    ) { index, f ->
                        val isCurrent = f.absolutePath == state.currentPath
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isCurrent) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                )
                                .clickable {
                                    AudioService.play(
                                        context, displayFiles, index
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (isCurrent && state.isPlaying) {
                                    Icons.Filled.Pause
                                } else {
                                    Icons.Filled.MusicNote
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                f.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isCurrent) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
