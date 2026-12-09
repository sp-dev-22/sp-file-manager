package com.somdatt.spfilemanager.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.VideoView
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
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
// Video player (framework VideoView/MediaPlayer — no Media3, APK halka rahe)
// MKV jaise format phone ke codec par nirbhar hain; na chale to error dikhega.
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

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoView?.stopPlayback()
            } catch (e: Exception) {
                // ignore
            }
            // Screen wapas normal karo.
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
                // Speed har codec par nahi chalta; ignore.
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
            error = "Ye video nahi chal payi — format (jaise kuch MKV) " +
                "phone support nahi karta hoga."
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
                    // Player band ho raha hai; ignore.
                }
            }
        }
    }

    LaunchedEffect(gestureHint) {
        if (gestureHint != null) {
            delay(900)
            gestureHint = null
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

        // Gesture layer: tap = controls, left swipe = brightness,
        // right swipe = volume.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { controlsVisible = !controlsVisible })
                }
                .pointerInput(Unit) {
                    val audioManager =
                        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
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
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Text(
                    hint,
                    color = Color.White,
                    modifier = Modifier
                        .padding(top = 64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        if (!isPlaying && error == null) {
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

        if (controlsVisible) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .background(Color.Black.copy(alpha = 0.45f))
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            // Bottom controls
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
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
                                // ignore
                            }
                        }
                    }) {
                        Text("${speed}x", color = Color.White)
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
                    IconButton(onClick = { applyFullscreen(!fullscreen) }) {
                        Icon(
                            if (fullscreen) Icons.Filled.FullscreenExit
                            else Icons.Filled.Fullscreen,
                            contentDescription = "Fullscreen",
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

    val currentFile = state.currentPath?.let { File(it) }
    val art by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        state.currentPath,
    ) {
        value = currentFile?.let {
            withContext(Dispatchers.IO) { Thumbnails.load(it, 512) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Audio Player") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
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
                .padding(20.dp),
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
                state.currentName.ifEmpty { "Koi gaana nahi" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.error?.let {
                Spacer(Modifier.size(6.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_PREV) },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_TOGGLE) },
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(36.dp))
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(40.dp),
                    )
                }
                IconButton(
                    onClick = { AudioService.send(context, AudioService.ACTION_NEXT) },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        modifier = Modifier.size(36.dp),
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
            Text(
                "Background me bhi chalega — notification se control karo",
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
                LazyColumn(Modifier.fillMaxWidth()) {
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
