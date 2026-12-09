package com.somdatt.spfilemanager.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.Thumbnails
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Shared zoomable container (pinch zoom + pan + double-tap reset)
// ---------------------------------------------------------------------------

@Composable
fun ZoomableBox(
    modifier: Modifier = Modifier,
    onZoomChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    // Explicit state objects so the gesture coroutine always reads current
    // values (a captured delegated var could go stale inside pointerInput).
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    val scale = scaleState.floatValue
    val offset = offsetState.value

    LaunchedEffect(scale > 1.01f) { onZoomChanged(scale > 1.01f) }

    Box(
        modifier = modifier
            // Pinch (2 ungli) hamesha zoom; 1 ungli pan sirf jab zoomed ho.
            // Scale 1 par kuch consume nahi hota, isliye HorizontalPager ka
            // swipe agli photo/page par sahi kaam karta hai.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var prevDistance = 0f
                    var prevCentroid = Offset.Zero
                    var prevSingle: Offset? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val p0 = pressed[0].position
                            val p1 = pressed[1].position
                            val centroid = Offset(
                                (p0.x + p1.x) / 2f,
                                (p0.y + p1.y) / 2f,
                            )
                            val distance = (p0 - p1).getDistance()
                            if (prevDistance > 0f && distance > 0f) {
                                val newScale = (scaleState.floatValue *
                                    (distance / prevDistance)).coerceIn(1f, 5f)
                                scaleState.floatValue = newScale
                                offsetState.value = if (newScale <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    clampOffset(
                                        offsetState.value + (centroid - prevCentroid),
                                        size.width, size.height, newScale,
                                    )
                                }
                                pressed.forEach { it.consume() }
                            }
                            prevDistance = distance
                            prevCentroid = centroid
                            prevSingle = null
                        } else if (pressed.size == 1 &&
                            scaleState.floatValue > 1.01f
                        ) {
                            val pos = pressed[0].position
                            val prev = prevSingle
                            if (prev != null) {
                                offsetState.value = clampOffset(
                                    offsetState.value + (pos - prev),
                                    size.width, size.height,
                                    scaleState.floatValue,
                                )
                                pressed[0].consume()
                            }
                            prevSingle = pos
                            prevDistance = 0f
                        } else {
                            prevDistance = 0f
                            prevSingle = null
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scaleState.floatValue > 1.01f) {
                        scaleState.floatValue = 1f
                        offsetState.value = Offset.Zero
                    } else {
                        scaleState.floatValue = 2.5f
                    }
                })
            }
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun clampOffset(
    offset: Offset,
    widthPx: Int,
    heightPx: Int,
    scale: Float,
): Offset {
    // Rough clamp so the image/page cannot be flung off-screen.
    val maxX = widthPx * (scale - 1f) / 2f
    val maxY = heightPx * (scale - 1f) / 2f
    return Offset(
        offset.x.coerceIn(-maxX, maxX),
        offset.y.coerceIn(-maxY, maxY),
    )
}

// ---------------------------------------------------------------------------
// Image viewer
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    files: List<File>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (files.size - 1).coerceAtLeast(0)),
        pageCount = { files.size },
    )
    var zoomed by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val current = files.getOrNull(pagerState.currentPage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        current?.name ?: "Image",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDetails = true }) {
                        Icon(Icons.Filled.Info, contentDescription = "Details")
                    }
                    IconButton(onClick = {
                        current?.let { FileOps.share(context, listOf(it)) }
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share")
                    }
                },
            )
        },
        bottomBar = {
            if (files.size > 1) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${pagerState.currentPage + 1} / ${files.size}  •  " +
                            "swipe = agli photo, pinch = zoom",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black),
        ) { page ->
            val file = files[page]
            val bitmap by produceState<Bitmap?>(initialValue = null, file.absolutePath) {
                value = withContext(Dispatchers.IO) {
                    Thumbnails.decodeSampled(file, 2048)
                }
            }
            ZoomableBox(
                modifier = Modifier.fillMaxSize(),
                onZoomChanged = { if (page == pagerState.currentPage) zoomed = it },
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = file.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }

    if (showDetails && current != null) {
        val dimensions by produceState<String?>(initialValue = null, current.absolutePath) {
            value = withContext(Dispatchers.IO) { Thumbnails.imageDimensions(current) }
        }
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Photo Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Naam: ${current.name}")
                    dimensions?.let { Text("Size: $it px") }
                    Text("File size: ${Format.size(current.length())}")
                    Text("Date: ${Format.date(current.lastModified())}")
                    Text("Path: ${current.absolutePath}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text("Band karo") }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// PDF viewer (framework PdfRenderer)
// ---------------------------------------------------------------------------

private class PdfDoc(file: File) {
    private val lock = Any()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var closed = false
    val pageCount: Int
    val error: String?

    init {
        var count = 0
        var err: String? = null
        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = PdfRenderer(pfd)
            descriptor = pfd
            renderer = r
            count = r.pageCount
        } catch (e: Exception) {
            err = "Ye PDF nahi khul payi — file kharab ho sakti hai ya permission nahi hai."
        }
        pageCount = count
        error = err
    }

    fun renderPage(index: Int, widthPx: Int = 1080): Bitmap? {
        synchronized(lock) {
            if (closed) return null
            val r = renderer ?: return null
            if (index !in 0 until r.pageCount) return null
            return try {
                r.openPage(index).use { page ->
                    val heightPx = (widthPx.toFloat() * page.height / page.width)
                        .toInt().coerceIn(200, 4000)
                    val bitmap = Bitmap.createBitmap(
                        widthPx, heightPx, Bitmap.Config.ARGB_8888
                    )
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(
                        bitmap, null, null,
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )
                    bitmap
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            try {
                renderer?.close()
            } catch (e: Exception) {
                // ignore
            }
            try {
                descriptor?.close()
            } catch (e: Exception) {
                // ignore
            }
            renderer = null
            descriptor = null
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(file: File, onBack: () -> Unit) {
    val doc = remember(file.absolutePath) { PdfDoc(file) }
    DisposableEffect(doc) {
        onDispose { doc.close() }
    }
    val pagerState = rememberPagerState(pageCount = { doc.pageCount })
    val scope = rememberCoroutineScope()
    var zoomed by remember { mutableStateOf(false) }
    var showGoTo by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (doc.pageCount > 0) {
                        TextButton(onClick = { showGoTo = true }) {
                            Text("${pagerState.currentPage + 1}/${doc.pageCount}")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            when {
                doc.error != null -> Text(
                    doc.error,
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                doc.pageCount == 0 -> Text("Is PDF me koi page nahi hai.")
                else -> HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !zoomed,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val bitmap by produceState<Bitmap?>(
                        initialValue = null,
                        file.absolutePath,
                        page,
                    ) {
                        value = withContext(Dispatchers.IO) { doc.renderPage(page) }
                    }
                    ZoomableBox(
                        modifier = Modifier.fillMaxSize(),
                        onZoomChanged = {
                            if (page == pagerState.currentPage) zoomed = it
                        },
                    ) {
                        val bmp = bitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Page ${page + 1}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }

    if (showGoTo) {
        var pageText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGoTo = false },
            title = { Text("Page par jao (1–${doc.pageCount})") },
            text = {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.filter { c -> c.isDigit() } },
                    singleLine = true,
                    label = { Text("Page number") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = pageText.toIntOrNull()
                    showGoTo = false
                    if (target != null && target in 1..doc.pageCount) {
                        scope.launch { pagerState.scrollToPage(target - 1) }
                    }
                }) { Text("Jao") }
            },
            dismissButton = {
                TextButton(onClick = { showGoTo = false }) { Text("Cancel") }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Text viewer / editor
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextViewerScreen(file: File, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf<String?>(null) }
    var original by remember { mutableStateOf("") }
    var truncated by remember { mutableStateOf(false) }
    var fontSize by remember { mutableIntStateOf(16) }
    var message by remember { mutableStateOf<String?>(null) }
    var showDiscard by remember { mutableStateOf(false) }
    val dirty = text != null && text != original

    LaunchedEffect(file.absolutePath) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                val maxBytes = 2 * 1024 * 1024
                if (file.length() > maxBytes) {
                    val bytes = file.inputStream().use { input ->
                        val buffer = ByteArray(maxBytes)
                        var offset = 0
                        while (offset < maxBytes) {
                            val read = input.read(buffer, offset, maxBytes - offset)
                            if (read <= 0) break
                            offset += read
                        }
                        buffer.copyOf(offset)
                    }
                    String(bytes, Charsets.UTF_8) to true
                } else {
                    file.readText(Charsets.UTF_8) to false
                }
            } catch (e: Exception) {
                null to false
            }
        }
        if (loaded.first == null) {
            message = "Ye file nahi khul payi — permission ya encoding check karo."
            text = ""
            original = ""
        } else {
            text = loaded.first
            original = loaded.first ?: ""
            truncated = loaded.second
        }
    }

    BackHandler(enabled = dirty) { showDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        file.name + if (dirty) " *" else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (dirty) showDiscard = true else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { fontSize = (fontSize - 1).coerceAtLeast(11) }
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "Font chhota")
                    }
                    Text("${fontSize}sp", style = MaterialTheme.typography.bodySmall)
                    IconButton(
                        onClick = { fontSize = (fontSize + 1).coerceAtMost(28) }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Font bada")
                    }
                    IconButton(
                        enabled = dirty && !truncated,
                        onClick = {
                            val toSave = text ?: return@IconButton
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    try {
                                        file.writeText(toSave, Charsets.UTF_8)
                                        true
                                    } catch (e: Exception) {
                                        false
                                    }
                                }
                                if (ok) {
                                    original = toSave
                                    message = "Save ho gaya ✓"
                                } else {
                                    message = "Save nahi hua — permission check karo."
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            if (truncated) {
                Text(
                    "File bahut badi hai — sirf pehla hissa dikh raha hai, " +
                        "edit/save band hai taaki file kharab na ho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
            }
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(8.dp))
            }
            val currentText = text
            if (currentText == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                OutlinedTextField(
                    value = currentText,
                    onValueChange = { if (!truncated) text = it },
                    // Height bandhi hai, isliye text field khud andar scroll hota hai.
                    modifier = Modifier.fillMaxSize(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize + 6).sp,
                    ),
                    readOnly = truncated,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    Format.size(file.length()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (dirty) "Unsaved changes hain" else "Saved",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Changes save nahi hue") },
            text = { Text("Bina save kiye wapas jayein? Changes kho jayenge.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    onBack()
                }) { Text("Wapas jao") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Ruko") }
            },
        )
    }
}
