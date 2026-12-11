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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.Thumbnails
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Shared zoomable container (pinch zoom + pan + double-tap reset).
// Scale/offset state is hoisted so callers can also drive zoom from buttons.
// ---------------------------------------------------------------------------

@Composable
fun ZoomableBox(
    modifier: Modifier = Modifier,
    scaleState: MutableFloatState,
    offsetState: MutableState<Offset>,
    onZoomChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val scale = scaleState.floatValue
    val offset = offsetState.value

    LaunchedEffect(scale > 1.01f) { onZoomChanged(scale > 1.01f) }

    Box(
        modifier = modifier
            // Two fingers always zoom; one finger pans only while zoomed.
            // At scale 1 nothing is consumed, so the HorizontalPager swipe
            // to the next photo/page keeps working.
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
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        current?.name ?: "Image",
                        style = MaterialTheme.typography.titleLarge,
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
                Surface(tonalElevation = 3.dp) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${pagerState.currentPage + 1} / ${files.size}  •  " +
                                "Swipe for next photo, pinch to zoom",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
            val pageScale = remember(page) { mutableFloatStateOf(1f) }
            val pageOffset = remember(page) { mutableStateOf(Offset.Zero) }
            val bitmap by produceState<Bitmap?>(initialValue = null, file.absolutePath) {
                value = withContext(Dispatchers.IO) {
                    Thumbnails.decodeSampled(file, 2048)
                }
            }
            ZoomableBox(
                modifier = Modifier.fillMaxSize(),
                scaleState = pageScale,
                offsetState = pageOffset,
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
            title = {
                Text("Photo Details", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Name: ${current.name}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    dimensions?.let {
                        Text(
                            "Dimensions: $it px",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        "File size: ${Format.size(current.length())}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Date: ${Format.date(current.lastModified())}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Path: ${current.absolutePath}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) {
                    Text("Close", style = MaterialTheme.typography.labelLarge)
                }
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
            err = "This PDF could not be opened. The file may be damaged " +
                "or permission may be missing."
        }
        pageCount = count
        error = err
    }

    fun renderPage(index: Int, widthPx: Int = 1440): Bitmap? {
        // PdfRenderer is not thread-safe: every render/close is serialized.
        synchronized(lock) {
            if (closed) return null
            val r = renderer ?: return null
            if (index !in 0 until r.pageCount) return null
            return try {
                r.openPage(index).use { page ->
                    var width = widthPx.coerceIn(360, 2160)
                    var height = (width.toFloat() * page.height / page.width)
                        .toInt().coerceAtLeast(200)
                    // Keep memory bounded (~7 MP max, about 28 MB) even for
                    // very tall pages or the high-resolution zoom render.
                    val maxPixels = 7_000_000L
                    val pixels = width.toLong() * height.toLong()
                    if (pixels > maxPixels) {
                        val factor = sqrt(maxPixels.toDouble() / pixels.toDouble())
                        width = (width * factor).toInt().coerceAtLeast(1)
                        height = (height * factor).toInt().coerceAtLeast(1)
                    }
                    val bitmap = Bitmap.createBitmap(
                        width, height, Bitmap.Config.ARGB_8888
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

@Composable
private fun PdfPage(
    doc: PdfDoc,
    page: Int,
    isCurrent: Boolean,
    zoom: Float,
    scaleState: MutableFloatState,
    offsetState: MutableState<Offset>,
    onZoomChanged: (Boolean) -> Unit,
) {
    // Sharper render: 1440 px wide normally; the current page re-renders at
    // 2160 px once zoomed in, so text stays crisp. The previous bitmap stays
    // on screen until the sharper one is ready (no flicker to a spinner).
    val targetWidth = if (isCurrent && zoom > 1.4f) 2160 else 1440
    var bitmap by remember(page) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page, targetWidth) {
        val rendered = withContext(Dispatchers.IO) { doc.renderPage(page, targetWidth) }
        if (rendered != null) bitmap = rendered
    }
    ZoomableBox(
        modifier = Modifier.fillMaxSize(),
        scaleState = scaleState,
        offsetState = offsetState,
        onZoomChanged = onZoomChanged,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            // Fit-to-width by default; if the page would overflow vertically
            // (landscape / very tall page), fit by height instead so the
            // whole page is always visible at 100%.
            BoxWithConstraints(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                val widthAtFullWidth = maxWidth
                val heightAtFullWidth = maxWidth / aspect
                val displayWidth: androidx.compose.ui.unit.Dp
                val displayHeight: androidx.compose.ui.unit.Dp
                if (heightAtFullWidth <= maxHeight) {
                    displayWidth = widthAtFullWidth
                    displayHeight = heightAtFullWidth
                } else {
                    displayHeight = maxHeight
                    displayWidth = maxHeight * aspect
                }
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${page + 1}",
                    modifier = Modifier.size(displayWidth, displayHeight),
                    contentScale = ContentScale.FillBounds,
                )
            }
        } else {
            CircularProgressIndicator()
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
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    var zoomed by remember { mutableStateOf(false) }
    var showGoTo by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableFloatStateOf(1f) }
    var sliderDragging by remember { mutableStateOf(false) }

    fun resetZoom() {
        scaleState.floatValue = 1f
        offsetState.value = Offset.Zero
    }

    // A new page always starts at 100% (fit-to-width).
    LaunchedEffect(pagerState.currentPage) {
        if (!sliderDragging) {
            sliderValue = (pagerState.currentPage + 1).toFloat()
        }
        if (scaleState.floatValue > 1.01f) resetZoom()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.titleLarge,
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
                    if (doc.pageCount > 0) {
                        TextButton(onClick = { showGoTo = true }) {
                            Text(
                                "${pagerState.currentPage + 1}/${doc.pageCount}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (doc.pageCount > 0) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        if (doc.pageCount > 1) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "1",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Slider(
                                    value = sliderValue.coerceIn(
                                        1f, doc.pageCount.toFloat()
                                    ),
                                    onValueChange = {
                                        sliderDragging = true
                                        sliderValue = it
                                    },
                                    onValueChangeFinished = {
                                        sliderDragging = false
                                        val target = sliderValue.roundToInt()
                                            .coerceIn(1, doc.pageCount)
                                        sliderValue = target.toFloat()
                                        resetZoom()
                                        scope.launch {
                                            pagerState.scrollToPage(target - 1)
                                        }
                                    },
                                    valueRange = 1f..doc.pageCount.toFloat(),
                                    steps = if (doc.pageCount > 2) {
                                        doc.pageCount - 2
                                    } else {
                                        0
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${doc.pageCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Page " +
                                    "${if (sliderDragging) sliderValue.roundToInt() else pagerState.currentPage + 1}" +
                                    " of ${doc.pageCount}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    val next = (scaleState.floatValue / 1.25f)
                                        .coerceIn(1f, 5f)
                                    scaleState.floatValue = next
                                    if (next <= 1.01f) offsetState.value = Offset.Zero
                                },
                                enabled = scaleState.floatValue > 1.01f,
                            ) {
                                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                            }
                            TextButton(onClick = { resetZoom() }) {
                                Text(
                                    "${(scaleState.floatValue * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            IconButton(
                                onClick = {
                                    scaleState.floatValue =
                                        (scaleState.floatValue * 1.25f)
                                            .coerceIn(1f, 5f)
                                },
                                enabled = scaleState.floatValue < 4.99f,
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                            }
                        }
                    }
                }
            }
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
                doc.pageCount == 0 -> Text(
                    "This PDF has no pages.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !zoomed,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    PdfPage(
                        doc = doc,
                        page = page,
                        isCurrent = page == pagerState.currentPage,
                        zoom = scaleState.floatValue,
                        scaleState = scaleState,
                        offsetState = offsetState,
                        onZoomChanged = {
                            if (page == pagerState.currentPage) zoomed = it
                        },
                    )
                }
            }
        }
    }

    if (showGoTo) {
        var pageText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGoTo = false },
            title = {
                Text(
                    "Go to page (1–${doc.pageCount})",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.filter { c -> c.isDigit() } },
                    singleLine = true,
                    label = {
                        Text(
                            "Page number",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = pageText.toIntOrNull()
                    showGoTo = false
                    if (target != null && target in 1..doc.pageCount) {
                        resetZoom()
                        scope.launch { pagerState.scrollToPage(target - 1) }
                    }
                }) {
                    Text("Go", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoTo = false }) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Text viewer / editor
// ---------------------------------------------------------------------------

private data class LineMatch(val matchIndex: Int, val start: Int, val end: Int)

private fun findMatches(text: String, query: String): List<Int> {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val result = ArrayList<Int>()
    var from = 0
    while (result.size < 10_000) {
        val index = text.indexOf(query, from, ignoreCase = true)
        if (index < 0) break
        result.add(index)
        from = index + query.length.coerceAtLeast(1)
    }
    return result
}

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
    var editing by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(true) }
    var showLineNumbers by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var currentMatch by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val horizontalState = rememberScrollState()
    val searchFocus = remember { FocusRequester() }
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
            message = "This file could not be opened. Please check permission " +
                "or encoding."
            text = ""
            original = ""
        } else {
            text = loaded.first
            original = loaded.first ?: ""
            truncated = loaded.second
        }
    }

    BackHandler(enabled = dirty) { showDiscard = true }

    val currentText = text
    val lines = remember(currentText) {
        (currentText ?: "").split('\n')
    }
    // Search is a viewing feature: it turns off gracefully while editing.
    val matches = remember(currentText, query, editing, showSearch) {
        if (editing || !showSearch) {
            emptyList()
        } else {
            findMatches(currentText ?: "", query)
        }
    }
    val safeMatch = if (matches.isEmpty()) {
        0
    } else {
        currentMatch.coerceIn(0, matches.size - 1)
    }
    val matchesByLine = remember(lines, matches, query) {
        val map = HashMap<Int, MutableList<LineMatch>>()
        if (matches.isNotEmpty() && query.isNotEmpty()) {
            val starts = IntArray(lines.size)
            var offset = 0
            for (i in lines.indices) {
                starts[i] = offset
                offset += lines[i].length + 1
            }
            matches.forEachIndexed { matchIndex, start ->
                var lo = 0
                var hi = starts.size - 1
                var line = 0
                while (lo <= hi) {
                    val mid = (lo + hi) / 2
                    if (starts[mid] <= start) {
                        line = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                val startInLine = start - starts[line]
                map.getOrPut(line) { ArrayList() }.add(
                    LineMatch(matchIndex, startInLine, startInLine + query.length)
                )
            }
        }
        map
    }
    val currentMatchLine = remember(matchesByLine, safeMatch) {
        matchesByLine.entries.firstOrNull { entry ->
            entry.value.any { it.matchIndex == safeMatch }
        }?.key
    }

    LaunchedEffect(query) { currentMatch = 0 }
    LaunchedEffect(showSearch) {
        if (showSearch) {
            runCatching { searchFocus.requestFocus() }
        }
    }
    // Scroll the current match into view (line index based, robust for
    // both wrapped and unwrapped layouts).
    LaunchedEffect(safeMatch, matches, currentMatchLine) {
        val line = currentMatchLine
        if (matches.isNotEmpty() && line != null && line in lines.indices) {
            runCatching { listState.animateScrollToItem(line, -80) }
        }
    }

    // User-controlled text size is a feature; it is based on a theme style.
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = fontSize.sp,
        lineHeight = (fontSize + 6).sp,
        fontFamily = FontFamily.Monospace,
    )
    val matchBackground = MaterialTheme.colorScheme.tertiaryContainer
    val currentMatchBackground = MaterialTheme.colorScheme.primaryContainer

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        file.name + if (dirty) " *" else "",
                        style = MaterialTheme.typography.titleLarge,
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
                        onClick = { showSearch = !showSearch },
                        enabled = !editing,
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search in file")
                    }
                    IconButton(
                        onClick = {
                            editing = !editing
                            if (editing) showSearch = false
                        },
                        enabled = !truncated,
                    ) {
                        Icon(
                            if (editing) Icons.Filled.Check else Icons.Filled.Edit,
                            contentDescription = if (editing) "Done editing" else "Edit",
                        )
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
                                    message = "Saved ✓"
                                } else {
                                    message = "Could not save. Please check permission."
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
                .padding(horizontal = 16.dp)
        ) {
            if (truncated) {
                Text(
                    "This file is very large, so only the first part is shown. " +
                        "Editing and saving are disabled to protect the file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (showSearch && !editing) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                "Search in file",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (matches.isNotEmpty()) {
                                    currentMatch = (safeMatch + 1) % matches.size
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFocus),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        when {
                            query.isEmpty() -> ""
                            matches.isEmpty() -> "No matches"
                            else -> "${safeMatch + 1}/${matches.size}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(
                        onClick = {
                            if (matches.isNotEmpty()) {
                                currentMatch =
                                    (safeMatch - 1 + matches.size) % matches.size
                            }
                        },
                        enabled = matches.isNotEmpty(),
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Previous match",
                        )
                    }
                    IconButton(
                        onClick = {
                            if (matches.isNotEmpty()) {
                                currentMatch = (safeMatch + 1) % matches.size
                            }
                        },
                        enabled = matches.isNotEmpty(),
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Next match",
                        )
                    }
                    IconButton(onClick = {
                        showSearch = false
                        query = ""
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close search")
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = { fontSize = (fontSize - 1).coerceAtLeast(11) }
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Smaller font")
                }
                Text(
                    "$fontSize",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { fontSize = (fontSize + 1).coerceAtMost(28) }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Larger font")
                }
                Spacer(Modifier.weight(1f))
                FilterChip(
                    selected = wrap,
                    onClick = { wrap = !wrap },
                    enabled = !editing,
                    leadingIcon = {
                        Icon(
                            Icons.Filled.WrapText,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        Text("Wrap", style = MaterialTheme.typography.labelLarge)
                    },
                )
                FilterChip(
                    selected = showLineNumbers,
                    onClick = { showLineNumbers = !showLineNumbers },
                    enabled = !editing,
                    leadingIcon = {
                        Icon(
                            Icons.Filled.FormatListNumbered,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        Text("Lines", style = MaterialTheme.typography.labelLarge)
                    },
                )
            }

            when {
                currentText == null -> Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                editing -> OutlinedTextField(
                    value = currentText,
                    onValueChange = { if (!truncated) text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    textStyle = textStyle,
                    readOnly = truncated,
                )
                else -> {
                    val longestLine = remember(lines) {
                        lines.maxOfOrNull { it.length } ?: 0
                    }
                    // Monospace advance is about 0.6em; include the system
                    // font scale so unwrapped lines are not clipped.
                    val charWidthDp =
                        fontSize * LocalDensity.current.fontScale * 0.68f
                    val gutterWidth = if (showLineNumbers) {
                        (lines.size.toString().length * charWidthDp + 12f).dp
                    } else {
                        0.dp
                    }
                    BoxWithConstraints(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        // Capture before nested scopes shadow the receiver
                        // (LazyColumn's scope also has maxHeight semantics).
                        val boxMaxHeight = maxHeight
                        val contentWidth = if (wrap) {
                            maxWidth
                        } else {
                            maxOf(
                                maxWidth,
                                (longestLine * charWidthDp).dp +
                                    gutterWidth + 40.dp,
                            ).coerceAtMost(6000.dp)
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .horizontalScroll(horizontalState, enabled = !wrap)
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .width(contentWidth)
                                    .height(boxMaxHeight),
                                contentPadding = PaddingValues(vertical = 8.dp),
                            ) {
                                itemsIndexed(
                                    lines,
                                    key = { index, _ -> index },
                                ) { index, line ->
                                    val lineMatches = matchesByLine[index].orEmpty()
                                    val isCurrentLine = index == currentMatchLine &&
                                        matches.isNotEmpty()
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(
                                                if (isCurrentLine) {
                                                    MaterialTheme.colorScheme
                                                        .surfaceVariant
                                                } else {
                                                    Color.Transparent
                                                }
                                            )
                                            .padding(horizontal = 4.dp),
                                    ) {
                                        if (showLineNumbers) {
                                            Text(
                                                "${index + 1}",
                                                style = textStyle,
                                                color = MaterialTheme.colorScheme
                                                    .onSurfaceVariant,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                modifier = Modifier.width(gutterWidth),
                                            )
                                            Spacer(Modifier.size(10.dp))
                                        }
                                        val annotated = remember(
                                            line, lineMatches, safeMatch
                                        ) {
                                            buildAnnotatedString {
                                                if (line.isEmpty()) {
                                                    append(" ")
                                                } else if (lineMatches.isEmpty()) {
                                                    append(line)
                                                } else {
                                                    var pos = 0
                                                    for (match in lineMatches) {
                                                        val start = match.start
                                                            .coerceIn(0, line.length)
                                                        val end = match.end
                                                            .coerceIn(start, line.length)
                                                        if (start > pos) {
                                                            append(
                                                                line.substring(pos, start)
                                                            )
                                                        }
                                                        val isCurrent =
                                                            match.matchIndex == safeMatch
                                                        withStyle(
                                                            SpanStyle(
                                                                background = if (isCurrent) {
                                                                    currentMatchBackground
                                                                } else {
                                                                    matchBackground
                                                                },
                                                                fontWeight = if (isCurrent) {
                                                                    FontWeight.Bold
                                                                } else {
                                                                    FontWeight.Normal
                                                                },
                                                            )
                                                        ) {
                                                            append(
                                                                line.substring(start, end)
                                                            )
                                                        }
                                                        pos = end
                                                    }
                                                    if (pos < line.length) {
                                                        append(line.substring(pos))
                                                    }
                                                }
                                            }
                                        }
                                        Text(
                                            annotated,
                                            style = textStyle,
                                            softWrap = wrap,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${Format.size(file.length())} • ${lines.size} lines",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (dirty) "Unsaved changes" else "Saved",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = {
                Text(
                    "Unsaved changes",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "Go back without saving? Your changes will be lost.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    onBack()
                }) {
                    Text("Go back", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) {
                    Text("Stay", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}
