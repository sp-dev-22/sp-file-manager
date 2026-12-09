package com.somdatt.spfilemanager.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.Thumbnails
import com.somdatt.spfilemanager.service.AudioService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Video player (framework VideoView/MediaPlayer — no Media3, keeps APK small)
// Formats such as some MKV files depend on the phone's codecs; if a file
// cannot be played, an error message is shown.
// ---------------------------------------------------------------------------

@Composable
fun VideoPlayerScreen(file: File, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity

    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var fullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var brightness by remember { mutableFloatStateOf(0.5f) }
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var locked by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    // (deltaMs, nonce) — the nonce restarts the hide timer on repeated skips.
    var skipIndicator by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var skipNonce by remember { mutableIntStateOf(0) }

    fun applyFullscreen(on: Boolean) {
        fullscreen = on
        val act = activity ?: return
        act.requestedOrientation = if (on) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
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
        if (locked) return
        val vv = videoView ?: return
        val current = try {
            vv.currentPosition
        } catch (e: Exception) {
            positionMs
        }
        val target = if (durationMs > 0) {
            (current + deltaMs).coerceIn(0, durationMs)
        } else {
            (current + deltaMs).coerceAtLeast(0)
        }
        try {
            vv.seekTo(target)
        } catch (e: Exception) {
            // Player is going away; ignore.
        }
        positionMs = target
        skipNonce++
        skipIndicator = deltaMs to skipNonce
    }

    // While locked, Back must not leave the player; it only reveals the
    // unlock affordance and explains how to unlock.
    BackHandler(enabled = locked) {
        showUnlock = true
        gestureHint = "Locked — tap Unlock to unlock"
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoView?.stopPlayback()
            } catch (e: Exception) {
                // Ignore.
            }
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

    LaunchedEffect(videoView, file.absolutePath) {
        val vv = videoView ?: return@LaunchedEffect
        error = null
        vv.setOnPreparedListener { mp ->
            mediaPlayer = mp
            durationMs = mp.duration.coerceAtLeast(0)
            try {
                mp.playbackParams = mp.playbackParams.setSpeed(speed)
            } catch (e: Exception) {
                // Speed does not work on every codec; ignore.
            }
            vv.start()
            isPlaying = true
        }
        vv.setOnCompletionListener {
            isPlaying = false
            positionMs = durationMs
            controlsVisible = true
        }
        vv.setOnErrorListener { _, _, _ ->
            error = "This video could not be played. The format " +
                "(such as some MKV files) may not be supported on this phone."
            isPlaying = false
            true
        }
        vv.setVideoURI(android.net.Uri.fromFile(file))
        vv.requestFocus()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val vv = videoView
            if (vv != null && !scrubbing) {
                try {
                    positionMs = vv.currentPosition
                    if (durationMs <= 0) durationMs = vv.duration.coerceAtLeast(0)
                    isPlaying = vv.isPlaying
                } catch (e: Exception) {
                    // Player is closing; ignore.
                }
            }
        }
    }

    LaunchedEffect(gestureHint) {
        if (gestureHint != null) {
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

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).also { videoView = it }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Gesture layer: tap = show/hide controls, double-tap left/right
        // half = -10s/+10s, left vertical swipe = brightness, right
        // vertical swipe = volume. Tap and drag are separate pointerInput
        // blocks so neither detector starves the other. While locked every
        // gesture is a no-op (detectors restart on the lock toggle so they
        // always see the current value).
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            if (!locked) controlsVisible = !controlsVisible
                        },
                        onDoubleTap = { offset ->
                            if (!locked) {
                                if (offset.x < size.width / 2) {
                                    skipBy(-10_000)
                                } else {
                                    skipBy(10_000)
                                }
                            }
                        },
                    )
                }
                .pointerInput(locked) {
                    val audioManager =
                        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        if (locked) return@detectVerticalDragGestures
                        val leftSide = change.position.x < size.width / 2
                        if (leftSide) {
                            brightness = (brightness - dragAmount / 700f)
                                .coerceIn(0.01f, 1f)
                            activity?.let { act ->
                                val attrs = act.window.attributes
                                attrs.screenBrightness = brightness
                                act.window.attributes = attrs
                            }
                            gestureHint = "Brightness ${(brightness * 100).toInt()}%"
                        } else {
                            val max = audioManager.getStreamMaxVolume(
                                AudioManager.STREAM_MUSIC
                            )
                            val current = audioManager.getStreamVolume(
                                AudioManager.STREAM_MUSIC
                            )
                            val step = if (dragAmount < -8) 1 else if (dragAmount > 8) -1 else 0
                            if (step != 0) {
                                val next = (current + step).coerceIn(0, max)
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC, next, 0
                                )
                                gestureHint = "Volume ${(next * 100 / max.coerceAtLeast(1))}%"
                            }
                        }
                    }
                }
        )

        if (error != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    error ?: "",
                    color = Color.White,
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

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
                        if (forward) Icons.Filled.Forward10 else Icons.Filled.Replay10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        if (forward) "+10s" else "-10s",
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
                        videoView?.start()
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

        if (locked) {
            // Only affordance while locked: a small semi-transparent lock in
            // the corner, kept clear of the status/navigation bars and the
            // display cutout in both orientations. Tapping it reveals an
            // Unlock button briefly, so a stray tap cannot unlock.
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
                        contentDescription = "Locked. Tap to show the unlock button",
                        tint = Color.White.copy(alpha = 0.85f),
                    )
                }
                if (showUnlock) {
                    Spacer(Modifier.size(8.dp))
                    TextButton(
                        onClick = {
                            locked = false
                            showUnlock = false
                            controlsVisible = true
                            gestureHint = "Unlocked"
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.65f)),
                    ) {
                        Icon(
                            Icons.Filled.LockOpen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Unlock",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        } else if (controlsVisible) {
            // Top bar. The translucent background runs edge to edge, but the
            // content is padded clear of the status bar, navigation bar
            // (side-mounted in landscape) and display cutout, so every
            // control stays fully tappable with gesture or 3-button
            // navigation, in portrait and landscape. In fullscreen the bars
            // are hidden and these insets shrink to zero; the extra fixed
            // padding still keeps controls off the screen edges.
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
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Text(
                    file.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            // Bottom controls, padded above the navigation bar (see above).
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Format.duration(
                            (if (scrubbing) scrubValue else positionMs.toFloat()).toLong()
                        ),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = (if (scrubbing) scrubValue else positionMs.toFloat())
                            .coerceIn(0f, durationMs.coerceAtLeast(1).toFloat()),
                        onValueChange = {
                            scrubbing = true
                            scrubValue = it
                        },
                        onValueChangeFinished = {
                            videoView?.seekTo(scrubValue.toInt())
                            positionMs = scrubValue.toInt()
                            scrubbing = false
                        },
                        valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = {
                        val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
                        val next = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                        speed = next
                        val mp = mediaPlayer
                        if (mp != null) {
                            val wasPlaying = isPlaying
                            try {
                                mp.playbackParams = mp.playbackParams.setSpeed(next)
                                if (!wasPlaying) mp.pause()
                            } catch (e: Exception) {
                                // Ignore.
                            }
                        }
                    }) {
                        Text(
                            "${speed}x",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    IconButton(onClick = { skipBy(-10_000) }) {
                        Icon(
                            Icons.Filled.Replay10,
                            contentDescription = "Back 10 seconds",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = {
                        val vv = videoView ?: return@IconButton
                        if (vv.isPlaying) {
                            vv.pause()
                            isPlaying = false
                        } else {
                            vv.start()
                            isPlaying = true
                        }
                    }) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(onClick = { skipBy(10_000) }) {
                        Icon(
                            Icons.Filled.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = {
                        locked = true
                        showUnlock = false
                        controlsVisible = false
                        gestureHint = "Locked"
                    }) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Lock controls",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { applyFullscreen(!fullscreen) }) {
                        Icon(
                            if (fullscreen) Icons.Filled.FullscreenExit
                            else Icons.Filled.Fullscreen,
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
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(files, initialIndex) {
        val target = files.getOrNull(initialIndex) ?: return@LaunchedEffect
        if (state.currentPath != target.absolutePath) {
            AudioService.play(context, files, initialIndex)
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

    val sleepRemainingMs = state.sleepTimerEndAtMillis?.let { it - nowMillis }
        ?.takeIf { it > 0 }

    val currentFile = state.currentPath?.let { File(it) }
    val art by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        state.currentPath,
    ) {
        value = currentFile?.let {
            withContext(Dispatchers.IO) { Thumbnails.load(it, 512) }
        }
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
                    IconButton(onClick = { showSleepDialog = true }) {
                        Icon(
                            Icons.Filled.Bedtime,
                            contentDescription = "Sleep timer",
                            tint = if (sleepRemainingMs != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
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
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(220.dp)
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
            Spacer(Modifier.size(18.dp))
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
            Spacer(Modifier.size(16.dp))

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

            // Bottom playback controls: navigationBarsPadding keeps them
            // fully tappable above the navigation bar (gesture or 3-button)
            // in addition to the Scaffold safe-drawing insets.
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
                        AudioService.skip(context, -10_000)
                        positionMs = (positionMs - 10_000).coerceAtLeast(0)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.Replay10,
                        contentDescription = "Back 10 seconds",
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
                        AudioService.skip(context, 10_000)
                        positionMs = if (state.durationMs > 0) {
                            (positionMs + 10_000).coerceAtMost(state.durationMs)
                        } else {
                            positionMs + 10_000
                        }
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.Forward10,
                        contentDescription = "Forward 10 seconds",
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
                IconButton(
                    onClick = {
                        AudioService.send(context, AudioService.ACTION_STOP)
                        onBack()
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop")
                }
            }

            TextButton(onClick = { showSleepDialog = true }) {
                Icon(
                    Icons.Filled.Bedtime,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    if (sleepRemainingMs != null) {
                        "Sleep timer: ${formatCountdown(sleepRemainingMs)}"
                    } else {
                        "Sleep timer"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Text(
                "Keeps playing in the background — control it from the notification",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.size(16.dp))
            if (files.size > 1) {
                Text(
                    "Playlist (${files.size})",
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
                    itemsIndexed(files, key = { _, f -> f.absolutePath }) { index, f ->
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
                                .clickable { AudioService.play(context, files, index) }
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
            }
        }
    }
}
