package com.somdatt.spfilemanager.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.FileEntry
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.RecentFavorites
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.Trash
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mutable state of one dual-pane side. */
private class PaneState(initialDir: File) {
    var dir by mutableStateOf(initialDir)
    var entries by mutableStateOf<List<FileEntry>>(emptyList())
    var loading by mutableStateOf(true)
    var selected by mutableStateOf<Set<String>>(emptySet())
    var refreshKey by mutableIntStateOf(0)
    var favorite by mutableStateOf(false)
}

/**
 * Dual-pane browsing (v1.0.5): two folders at once, copy/move
 * straight from one pane to the other.
 *
 * Layout: side by side when the window is wide enough (landscape /
 * large screen); stacked top/bottom in portrait on a phone, so both
 * panes stay usable. Single-pane browsing remains the default
 * everywhere else. Each pane navigates and selects independently;
 * the highlighted pane is the active one, and the bottom action bar
 * acts on its selection (copy/move target = the other pane).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualPaneScreen(
    initialLeft: File,
    initialRight: File,
    roots: List<File>,
    showHidden: Boolean,
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val left = remember { PaneState(initialLeft) }
    val right = remember { PaneState(initialRight) }
    var activeIsLeft by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    val progressGeneration = remember { AtomicInteger(0) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Drag & drop (v1.2.0): long-press-drag a row (or drag its
    // handle) into the other pane; on drop a popup offers exactly
    // Move / Copy. No Swap button, per the user's decision.
    var dragFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var dragFromLeft by remember { mutableStateOf(true) }
    var dragPos by remember { mutableStateOf<Offset?>(null) }
    var leftBounds by remember { mutableStateOf<Rect?>(null) }
    var rightBounds by remember { mutableStateOf<Rect?>(null) }
    var dropRequest by remember {
        mutableStateOf<Pair<List<File>, File>?>(null)
    }

    fun selectedFiles(pane: PaneState): List<File> =
        pane.entries.filter { it.path in pane.selected }.map { it.file }

    fun onDragStart(fromLeft: Boolean, entry: FileEntry, pos: Offset) {
        val pane = if (fromLeft) left else right
        activeIsLeft = fromLeft
        dragFromLeft = fromLeft
        // Dragging a selected item drags the whole selection;
        // otherwise just this item.
        dragFiles = if (entry.path in pane.selected &&
            pane.selected.size > 1
        ) {
            selectedFiles(pane)
        } else {
            listOf(entry.file)
        }
        dragPos = pos
    }

    fun onDragEnd() {
        val pos = dragPos
        val targetBounds = if (dragFromLeft) rightBounds else leftBounds
        val destDir = if (dragFromLeft) right.dir else left.dir
        if (pos != null && dragFiles.isNotEmpty() &&
            targetBounds != null && targetBounds.contains(pos)
        ) {
            dropRequest = dragFiles to destDir
        }
        dragFiles = emptyList()
        dragPos = null
    }

    fun onDragCancel() {
        dragFiles = emptyList()
        dragPos = null
    }
    var showNewFolder by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    val active = if (activeIsLeft) left else right
    val other = if (activeIsLeft) right else left

    BackHandler(
        enabled = left.selected.isNotEmpty() || right.selected.isNotEmpty()
    ) {
        left.selected = emptySet()
        right.selected = emptySet()
    }

    fun runProgressOp(
        verb: String,
        total: Int,
        block: ((OpProgress) -> Unit) -> String,
    ) {
        if (busy) return
        busy = true
        val generation = progressGeneration.incrementAndGet()
        progress = OpProgress(verb, 0, total, 0, "")
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    block { update ->
                        mainHandler.post {
                            if (progressGeneration.get() == generation) {
                                progress = update
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                "$verb failed. Please try again."
            } finally {
                progressGeneration.incrementAndGet()
                progress = null
                busy = false
            }
            Scanner.invalidateCaches()
            left.selected = emptySet()
            right.selected = emptySet()
            left.refreshKey++
            right.refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.VerticalSplit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Dual pane",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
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
                    IconButton(onClick = { showInfo = true }) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription =
                                "How dual pane works",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
        bottomBar = {
            val count = active.selected.size
            if (count > 0) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.secondaryContainer
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    ) {
                        Text(
                            "$count selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            "Copy/Move → " +
                                other.dir.name.ifEmpty {
                                    other.dir.absolutePath
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            val files = selectedFiles(active)
                            val dest = other.dir
                            runProgressOp("Copying", files.size) {
                                FileOps.copy(files, dest, it).message
                            }
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription =
                                "Copy to other pane (${other.dir.name})",
                        )
                    }
                    IconButton(
                        onClick = {
                            val files = selectedFiles(active)
                            val dest = other.dir
                            runProgressOp("Moving", files.size) {
                                FileOps.move(files, dest, it).message
                            }
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.DriveFileMove,
                            contentDescription =
                                "Move to other pane (${other.dir.name})",
                        )
                    }
                    IconButton(
                        onClick = {
                            val files = selectedFiles(active)
                            if (files.isNotEmpty()) {
                                FileOps.share(context, files)
                            }
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = "Share selected",
                        )
                    }
                    IconButton(
                        onClick = { confirmDelete = true },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete selected",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    IconButton(
                        onClick = {
                            active.selected =
                                active.entries.map { it.path }.toSet()
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.SelectAll,
                            contentDescription = "Select all in this pane",
                        )
                    }
                    IconButton(
                        onClick = { active.selected = emptySet() },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Clear selection",
                        )
                    }
                }
            }
        },
    ) { padding ->
      Box(
        Modifier
            .fillMaxSize()
            .padding(padding)
      ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(8.dp),
        ) {
            val sideBySide = maxWidth >= 600.dp || maxWidth > maxHeight
            if (sideBySide) {
                Row(Modifier.fillMaxSize()) {
                    Pane(
                        pane = left,
                        isActive = activeIsLeft,
                        isDestination = (!activeIsLeft &&
                            right.selected.isNotEmpty()) ||
                            (dragFiles.isNotEmpty() && !dragFromLeft),
                        roots = roots,
                        showHidden = showHidden,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .onGloballyPositioned {
                                leftBounds = it.boundsInRoot()
                            },
                        onDragStart = { entry, pos ->
                            onDragStart(true, entry, pos)
                        },
                        onDrag = { dragPos = it },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() },
                        onActivate = { activeIsLeft = true },
                        onOpenFile = onOpenFile,
                        onNewFolder = {
                            activeIsLeft = true
                            showNewFolder = true
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Pane(
                        pane = right,
                        isActive = !activeIsLeft,
                        isDestination = (activeIsLeft &&
                            left.selected.isNotEmpty()) ||
                            (dragFiles.isNotEmpty() && dragFromLeft),
                        roots = roots,
                        showHidden = showHidden,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .onGloballyPositioned {
                                rightBounds = it.boundsInRoot()
                            },
                        onDragStart = { entry, pos ->
                            onDragStart(false, entry, pos)
                        },
                        onDrag = { dragPos = it },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() },
                        onActivate = { activeIsLeft = false },
                        onOpenFile = onOpenFile,
                        onNewFolder = {
                            activeIsLeft = false
                            showNewFolder = true
                        },
                    )
                }
            } else {
                // Portrait phone fallback: panes stacked, both visible
                // and independently scrollable.
                Column(Modifier.fillMaxSize()) {
                    Pane(
                        pane = left,
                        isActive = activeIsLeft,
                        isDestination = (!activeIsLeft &&
                            right.selected.isNotEmpty()) ||
                            (dragFiles.isNotEmpty() && !dragFromLeft),
                        roots = roots,
                        showHidden = showHidden,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .onGloballyPositioned {
                                leftBounds = it.boundsInRoot()
                            },
                        onDragStart = { entry, pos ->
                            onDragStart(true, entry, pos)
                        },
                        onDrag = { dragPos = it },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() },
                        onActivate = { activeIsLeft = true },
                        onOpenFile = onOpenFile,
                        onNewFolder = {
                            activeIsLeft = true
                            showNewFolder = true
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Pane(
                        pane = right,
                        isActive = !activeIsLeft,
                        isDestination = (activeIsLeft &&
                            left.selected.isNotEmpty()) ||
                            (dragFiles.isNotEmpty() && dragFromLeft),
                        roots = roots,
                        showHidden = showHidden,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .onGloballyPositioned {
                                rightBounds = it.boundsInRoot()
                            },
                        onDragStart = { entry, pos ->
                            onDragStart(false, entry, pos)
                        },
                        onDrag = { dragPos = it },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() },
                        onActivate = { activeIsLeft = false },
                        onOpenFile = onOpenFile,
                        onNewFolder = {
                            activeIsLeft = false
                            showNewFolder = true
                        },
                    )
                }
            }
        }

        // Floating chip following the finger while dragging.
        val chipPos = dragPos
        if (chipPos != null && dragFiles.isNotEmpty()) {
            Card(
                modifier = Modifier.offset {
                    IntOffset(
                        (chipPos.x - 70).toInt().coerceAtLeast(0),
                        (chipPos.y - 90).toInt().coerceAtLeast(0),
                    )
                },
                colors = CardDefaults.cardColors(
                    containerColor =
                        MaterialTheme.colorScheme.primaryContainer
                ),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.DragHandle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (dragFiles.size == 1) {
                            dragFiles.first().name
                        } else {
                            "${dragFiles.size} items"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
      }
    }

    // Drop popup: exactly two buttons, Move and Copy (icon + text).
    dropRequest?.let { (files, destDir) ->
        AlertDialog(
            onDismissRequest = { dropRequest = null },
            title = {
                Text(
                    if (files.size == 1) {
                        files.first().name
                    } else {
                        "${files.size} items"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Text(
                    "Move or copy to " +
                        destDir.name.ifEmpty { destDir.absolutePath } +
                        "?\n" + destDir.absolutePath,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(onClick = {
                        dropRequest = null
                        runProgressOp("Moving", files.size) {
                            FileOps.move(files, destDir, it).message
                        }
                    }) {
                        Icon(
                            Icons.Filled.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Move")
                    }
                    Button(onClick = {
                        dropRequest = null
                        runProgressOp("Copying", files.size) {
                            FileOps.copy(files, destDir, it).message
                        }
                    }) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Copy")
                    }
                }
            },
            dismissButton = {},
        )
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        "How dual pane works",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "1. Open a different folder in each pane.\n\n" +
                            "2. In one pane, open the folder where " +
                            "you want the files to go.\n\n" +
                            "3. In the other pane, long-press files " +
                            "to select them.\n\n" +
                            "4. The destination pane's current " +
                            "folder will blink and show " +
                            "\"DESTINATION\". Copy/Move will send " +
                            "the selected files there.\n\n" +
                            "5. Tap the Copy or Move icon in the " +
                            "bottom bar. The bottom bar also shows " +
                            "the destination folder name.\n\n" +
                            "6. Or drag & drop: long-press a file " +
                            "and drag it into the other pane " +
                            "(or drag by its handle icon). On " +
                            "drop, tap Move or Copy.\n\n" +
                            "In portrait, the panes are stacked " +
                            "top and bottom. In landscape, they are " +
                            "side by side. Share and Delete act on " +
                            "the selected files.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) {
                    Text("Got it")
                }
            },
        )
    }

    progress?.let { current ->
        AlertDialog(
            onDismissRequest = { /* wait for the operation */ },
            title = {
                Text(
                    "${current.verb}… ${current.current}/${current.total} | " +
                        "${current.percent}%",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { current.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (current.currentName.isNotEmpty()) {
                        Spacer(Modifier.size(10.dp))
                        Text(
                            current.currentName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {},
        )
    }

    if (confirmDelete) {
        val recycleOn = AppPrefs.recycleBinEnabled(context)
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (recycleOn) {
                            Icons.Filled.RestoreFromTrash
                        } else {
                            Icons.Filled.Delete
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        if (recycleOn) {
                            "Move to Recycle Bin?"
                        } else {
                            "Delete?"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Text(
                    if (recycleOn) {
                        "${active.selected.size} item(s) will move to " +
                            "the Recycle Bin. You can restore them " +
                            "within 30 days."
                    } else {
                        "${active.selected.size} item(s) will be " +
                            "deleted permanently. This cannot be undone."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val files = selectedFiles(active)
                    if (recycleOn) {
                        runProgressOp(
                            "Moving to Recycle Bin", files.size
                        ) {
                            Trash.moveToTrash(files, roots, it).message
                        }
                    } else {
                        runProgressOp("Deleting", files.size) {
                            FileOps.delete(files, it).message
                        }
                    }
                }) {
                    Text(if (recycleOn) "Move to Bin" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showNewFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = {
                Text(
                    "New Folder",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNewFolder = false
                        val pane = active
                        val folderName = name
                        scope.launch {
                            val message = withContext(Dispatchers.IO) {
                                FileOps.newFolder(pane.dir, folderName)
                                    .message
                            }
                            Scanner.invalidateCaches()
                            pane.refreshKey++
                            snackbar.showSnackbar(message)
                        }
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolder = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Pane(
    pane: PaneState,
    isActive: Boolean,
    isDestination: Boolean,
    roots: List<File>,
    showHidden: Boolean,
    modifier: Modifier = Modifier,
    onDragStart: (FileEntry, Offset) -> Unit = { _, _ -> },
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {},
    onActivate: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
    onNewFolder: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blinkOn by remember { mutableStateOf(true) }
    LaunchedEffect(isDestination) {
        blinkOn = true
        if (isDestination) {
            while (true) {
                delay(650)
                blinkOn = !blinkOn
            }
        }
    }
    val destinationAlpha by animateFloatAsState(
        targetValue = if (isDestination && !blinkOn) 0.35f else 1f,
        animationSpec = tween(durationMillis = 450),
        label = "destination-folder-alpha",
    )

    LaunchedEffect(pane.dir.absolutePath, pane.refreshKey, showHidden) {
        pane.loading = true
        pane.favorite = withContext(Dispatchers.IO) {
            RecentFavorites.isFavoriteFolder(context, pane.dir)
        }
        val outcome = withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            Scanner.listDirCached(
                pane.dir,
                forceRefresh = pane.refreshKey > 0,
                showHidden = showHidden,
                shouldContinue = { job.isActive },
            )
        }
        pane.entries = outcome.items.sortedWith(
            compareByDescending<FileEntry> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        pane.loading = false
    }

    val canGoUp = pane.dir.parentFile != null &&
        roots.none { it.absolutePath == pane.dir.absolutePath }

    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = when {
                    isDestination -> 3.dp
                    isActive -> 2.dp
                    else -> 1.dp
                },
                color = when {
                    isDestination -> MaterialTheme.colorScheme.primary
                        .copy(alpha = destinationAlpha)
                    isActive -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
                shape = RoundedCornerShape(12.dp),
            )
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onActivate() },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    when {
                        isDestination ->
                            MaterialTheme.colorScheme.primaryContainer
                                .copy(alpha = destinationAlpha)
                        isActive ->
                            MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    onActivate()
                    pane.dir.parentFile?.let { parent ->
                        pane.dir = parent
                        pane.selected = emptySet()
                    }
                },
                enabled = canGoUp,
            ) {
                Icon(
                    Icons.Filled.ArrowUpward,
                    contentDescription = "Go to parent folder",
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .alpha(destinationAlpha),
            ) {
                if (isDestination) {
                    Text(
                        "★ DESTINATION — Copy/Move goes here",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    pane.dir.name.ifEmpty { pane.dir.absolutePath },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pane.dir.absolutePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = {
                onActivate()
                scope.launch {
                    val nowFavorite = withContext(Dispatchers.IO) {
                        RecentFavorites.toggleFavoriteFolder(
                            context, pane.dir
                        )
                    }
                    pane.favorite = nowFavorite
                }
            }) {
                Icon(
                    if (pane.favorite) {
                        Icons.Filled.Star
                    } else {
                        Icons.Filled.StarBorder
                    },
                    contentDescription = if (pane.favorite) {
                        "Remove favorite folder"
                    } else {
                        "Add favorite folder"
                    },
                    tint = if (pane.favorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = onNewFolder) {
                Icon(
                    Icons.Filled.CreateNewFolder,
                    contentDescription = "New folder in this pane",
                )
            }
            IconButton(onClick = {
                onActivate()
                pane.refreshKey++
            }) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = "Refresh this pane",
                )
            }
        }
        HorizontalDivider()
        when {
            pane.loading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            pane.entries.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Filled.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "Empty",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(pane.entries, key = { it.path }) { entry ->
                    val isSelected = entry.path in pane.selected
                    var rowOrigin by remember(entry.path) {
                        mutableStateOf(Offset.Zero)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme
                                        .primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            )
                            .onGloballyPositioned {
                                rowOrigin = it.boundsInRoot().topLeft
                            }
                            .pointerInput(entry.path) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        onDragStart(
                                            entry, rowOrigin + offset
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        onDrag(
                                            rowOrigin + change.position
                                        )
                                    },
                                    onDragEnd = { onDragEnd() },
                                    onDragCancel = { onDragCancel() },
                                )
                            }
                            .combinedClickable(
                                onClick = {
                                    onActivate()
                                    if (pane.selected.isNotEmpty()) {
                                        pane.selected =
                                            if (isSelected) {
                                                pane.selected - entry.path
                                            } else {
                                                pane.selected + entry.path
                                            }
                                    } else if (entry.isDirectory) {
                                        pane.dir = entry.file
                                        pane.selected = emptySet()
                                    } else {
                                        val siblings = pane.entries
                                            .filter {
                                                !it.isDirectory &&
                                                    it.kind == entry.kind
                                            }
                                            .map { it.file }
                                        onOpenFile(entry.file, siblings)
                                    }
                                },
                                onLongClick = {
                                    onActivate()
                                    pane.selected =
                                        pane.selected + entry.path
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FileThumb(entry, sizeDp = 40)
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (entry.isDirectory) {
                                    "Folder • " +
                                        Format.date(entry.lastModified)
                                } else {
                                    "${Format.size(entry.size)} • " +
                                        Format.date(entry.lastModified)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Box(
                            Modifier
                                .size(40.dp)
                                .pointerInput(entry.path) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            onDragStart(
                                                entry,
                                                rowOrigin + Offset(
                                                    size.width.toFloat(),
                                                    0f,
                                                ) + offset,
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            onDrag(
                                                rowOrigin + Offset(
                                                    size.width.toFloat(),
                                                    0f,
                                                ) + change.position,
                                            )
                                        },
                                        onDragEnd = { onDragEnd() },
                                        onDragCancel = {
                                            onDragCancel()
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.DragHandle,
                                contentDescription =
                                    "Drag to other pane",
                                tint = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        if (pane.selected.isNotEmpty()) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = {
                                    onActivate()
                                    pane.selected = if (isSelected) {
                                        pane.selected - entry.path
                                    } else {
                                        pane.selected + entry.path
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
