package com.somdatt.spfilemanager.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.FileEntry
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.Thumbnails
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ClipboardState(val files: List<File>, val isMove: Boolean)

private enum class SortField { NAME, DATE, SIZE }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListScreen(
    title: String,
    browseDir: File?,
    breadcrumb: List<File>,
    loadFiles: suspend () -> List<FileEntry>,
    clipboard: ClipboardState?,
    onClipboardChange: (ClipboardState?) -> Unit,
    onOpenDir: (File) -> Unit,
    onBreadcrumb: (File) -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Progress callbacks arrive on the IO thread; post them to the main
    // thread before touching Compose state.
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var searchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<FileEntry>?>(null) }
    var searching by remember { mutableStateOf(false) }

    var sortField by remember { mutableStateOf(SortField.NAME) }
    var ascending by remember { mutableStateOf(true) }

    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var detailsTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    var progressActive by remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey, browseDir?.absolutePath, title) {
        loading = true
        entries = withContext(Dispatchers.IO) { loadFiles() }
        loading = false
    }

    LaunchedEffect(query, searchActive, browseDir?.absolutePath) {
        if (!searchActive || query.isBlank()) {
            searchResults = null
            searching = false
            return@LaunchedEffect
        }
        delay(300)
        searching = true
        val q = query
        searchResults = withContext(Dispatchers.IO) {
            if (browseDir != null) {
                Scanner.search(browseDir, q)
            } else {
                val needle = q.lowercase(Locale.ROOT)
                entries.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
            }
        }
        searching = false
    }

    val baseList = searchResults ?: entries
    val display = remember(baseList, sortField, ascending) {
        // Cached entry fields only — sorting never stats the filesystem.
        val fieldComparator: Comparator<FileEntry> = when (sortField) {
            SortField.NAME -> compareBy { it.name.lowercase(Locale.ROOT) }
            SortField.DATE -> compareBy { it.lastModified }
            SortField.SIZE -> compareBy { it.size }
        }
        val directed = if (ascending) fieldComparator else fieldComparator.reversed()
        // Folders always first, whatever the sort.
        baseList.sortedWith(
            compareByDescending<FileEntry> { it.isDirectory }.then(directed)
        )
    }

    fun selectedEntries(): List<FileEntry> {
        val known = (entries + (searchResults ?: emptyList())).distinctBy { it.path }
        return known.filter { it.path in selected }
    }

    fun clearSelection() {
        selectionMode = false
        selected = emptySet()
    }

    fun runOp(block: () -> String, after: () -> Unit = {}) {
        if (busy) return
        busy = true
        scope.launch {
            val message = withContext(Dispatchers.IO) { block() }
            busy = false
            after()
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    /**
     * Copy / Move / Delete with the progress dialog ("Moving… 9/10 | 90%").
     * [block] runs on IO and receives the progress callback to pass to
     * FileOps; updates are posted back to the main thread.
     */
    fun runProgressOp(
        verb: String,
        total: Int,
        block: ((OpProgress) -> Unit) -> String,
        after: () -> Unit = {},
    ) {
        if (busy) return
        busy = true
        progressActive = true
        progress = OpProgress(verb, 0, total, 0, "")
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                block { update ->
                    mainHandler.post {
                        if (progressActive) progress = update
                    }
                }
            }
            progressActive = false
            progress = null
            busy = false
            after()
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) {
            onOpenDir(entry.file)
        } else {
            // Sibling list for the viewers: same kind only, converted to
            // File at open time (never during composition).
            val siblings = display
                .filter { !it.isDirectory && it.kind == entry.kind }
                .map { it.file }
            onOpenFile(entry.file, siblings)
        }
    }

    Scaffold(
        // Consume system-bar insets so the paste bar / FAB / snackbar
        // never overlap the Android navigation bar (edge-to-edge is on).
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (selectionMode) {
                SelectionTopBar(
                    count = selected.size,
                    onClose = { clearSelection() },
                    onCopy = {
                        val sel = selectedEntries()
                        if (sel.isNotEmpty()) {
                            onClipboardChange(
                                ClipboardState(sel.map { it.file }, isMove = false)
                            )
                            clearSelection()
                            scope.launch {
                                snackbar.showSnackbar(
                                    "${sel.size} item(s) ready to copy — " +
                                        "open a folder and tap Paste"
                                )
                            }
                        }
                    },
                    onCut = {
                        val sel = selectedEntries()
                        if (sel.isNotEmpty()) {
                            onClipboardChange(
                                ClipboardState(sel.map { it.file }, isMove = true)
                            )
                            clearSelection()
                            scope.launch {
                                snackbar.showSnackbar(
                                    "${sel.size} item(s) ready to move — " +
                                        "open a folder and tap Paste"
                                )
                            }
                        }
                    },
                    onShare = {
                        val sel = selectedEntries()
                        if (sel.isNotEmpty()) {
                            FileOps.share(context, sel.map { it.file })
                        }
                    },
                    onDelete = {
                        val sel = selectedEntries()
                        if (sel.isNotEmpty()) deleteTargets = sel
                    },
                    onSelectAll = {
                        selected = display.map { it.path }.toSet()
                    },
                    onRename = {
                        val sel = selectedEntries()
                        if (sel.size == 1) renameTarget = sel.first()
                    },
                    onDetails = {
                        val sel = selectedEntries()
                        if (sel.size == 1) detailsTarget = sel.first()
                    },
                    canRenameOrDetails = selected.size == 1,
                )
            } else {
                NormalTopBar(
                    title = title,
                    showNewFolder = browseDir != null,
                    sortField = sortField,
                    ascending = ascending,
                    onBack = onBack,
                    onSearch = { searchActive = !searchActive; if (!searchActive) query = "" },
                    onSort = { field ->
                        if (sortField == field) ascending = !ascending
                        else {
                            sortField = field
                            ascending = field == SortField.NAME
                        }
                    },
                    onNewFolder = { showNewFolder = true },
                    onRefresh = { refreshKey++ },
                    onSelectMode = { selectionMode = true },
                )
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
        floatingActionButton = {
            if (browseDir != null && !selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = { showNewFolder = true },
                    modifier = Modifier.navigationBarsPadding(),
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("New Folder") },
                )
            }
        },
        bottomBar = {
            if (clipboard != null && browseDir != null) {
                PasteBar(
                    clipboard = clipboard,
                    busy = busy,
                    onPaste = {
                        val clip = clipboard
                        runProgressOp(
                            verb = if (clip.isMove) "Moving" else "Copying",
                            total = clip.files.size,
                            block = { onProgress ->
                                if (clip.isMove) {
                                    FileOps.move(clip.files, browseDir, onProgress).message
                                } else {
                                    FileOps.copy(clip.files, browseDir, onProgress).message
                                }
                            },
                            after = { onClipboardChange(null) },
                        )
                    },
                    onCancel = { onClipboardChange(null) },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (searchActive) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = {
                        Text(
                            if (browseDir != null) "Search inside this folder…"
                            else "Search by name…"
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                )
            }

            if (breadcrumb.isNotEmpty()) {
                BreadcrumbRow(breadcrumb, onBreadcrumb)
            }

            when {
                loading || searching -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.size(12.dp))
                            Text(
                                if (searching) "Searching…" else "Loading…",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                display.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(
                                if (searchResults != null) "Nothing found"
                                else "This is empty",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "If files should be here, check the " +
                                    "All Files Access permission on Home.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        // Bottom clearance for the FAB / paste bar so the
                        // last row is never hidden behind them.
                        contentPadding = PaddingValues(
                            top = 4.dp,
                            bottom = if (browseDir != null) 96.dp else 24.dp,
                        ),
                    ) {
                        items(display, key = { it.path }) { entry ->
                            FileRow(
                                entry = entry,
                                selectionMode = selectionMode,
                                isSelected = entry.path in selected,
                                onClick = {
                                    if (selectionMode) {
                                        selected = if (entry.path in selected) {
                                            selected - entry.path
                                        } else {
                                            selected + entry.path
                                        }
                                    } else {
                                        openEntry(entry)
                                    }
                                },
                                onLongClick = {
                                    selectionMode = true
                                    selected = selected + entry.path
                                },
                                onMenuAction = { action ->
                                    when (action) {
                                        RowAction.OPEN -> openEntry(entry)
                                        RowAction.SHARE ->
                                            FileOps.share(context, listOf(entry.file))
                                        RowAction.COPY -> {
                                            onClipboardChange(
                                                ClipboardState(
                                                    listOf(entry.file),
                                                    isMove = false,
                                                )
                                            )
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    "Ready to copy — open a folder " +
                                                        "and tap Paste"
                                                )
                                            }
                                        }
                                        RowAction.MOVE -> {
                                            onClipboardChange(
                                                ClipboardState(
                                                    listOf(entry.file),
                                                    isMove = true,
                                                )
                                            )
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    "Ready to move — open a folder " +
                                                        "and tap Paste"
                                                )
                                            }
                                        }
                                        RowAction.RENAME -> renameTarget = entry
                                        RowAction.DELETE -> deleteTargets = listOf(entry)
                                        RowAction.DETAILS -> detailsTarget = entry
                                    }
                                },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 76.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    // -- Dialogs -------------------------------------------------------------

    progress?.let { current ->
        // Non-dismissable while the operation runs.
        AlertDialog(
            onDismissRequest = { /* wait for the operation to finish */ },
            title = {
                Text(
                    "${current.verb}… ${current.current}/${current.total} | " +
                        "${current.percent}%",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { current.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (current.currentName.isNotEmpty()) {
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

    renameTarget?.let { target ->
        NameDialog(
            title = "Rename",
            initial = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                runOp(block = { FileOps.rename(target.file, newName).message })
            },
        )
    }

    if (showNewFolder && browseDir != null) {
        NameDialog(
            title = "New Folder",
            initial = "",
            confirmLabel = "Create",
            onDismiss = { showNewFolder = false },
            onConfirm = { name ->
                showNewFolder = false
                runOp(block = { FileOps.newFolder(browseDir, name).message })
            },
        )
    }

    deleteTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            title = {
                Text("Delete?", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Column {
                    Text(
                        "${targets.size} item(s) will be deleted permanently. " +
                            "This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.size(8.dp))
                    targets.take(5).forEach {
                        Text(
                            "• ${it.name}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (targets.size > 5) {
                        Text(
                            "…and ${targets.size - 5} more item(s)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = targets.map { it.file }
                    deleteTargets = null
                    runProgressOp(
                        verb = "Deleting",
                        total = toDelete.size,
                        block = { onProgress ->
                            FileOps.delete(toDelete, onProgress).message
                        },
                        after = { clearSelection() },
                    )
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) { Text("Cancel") }
            },
        )
    }

    detailsTarget?.let { target ->
        DetailsDialog(target) { detailsTarget = null }
    }
}

// ---------------------------------------------------------------------------
// Top bars
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NormalTopBar(
    title: String,
    showNewFolder: Boolean,
    sortField: SortField,
    ascending: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onSort: (SortField) -> Unit,
    onNewFolder: () -> Unit,
    onRefresh: () -> Unit,
    onSelectMode: () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            IconButton(onClick = onSearch) {
                Icon(Icons.Filled.Search, contentDescription = "Search")
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.Filled.Sort, contentDescription = "Sort")
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortField.entries.forEach { field ->
                        val label = when (field) {
                            SortField.NAME -> "By name"
                            SortField.DATE -> "By date"
                            SortField.SIZE -> "By size"
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    label + if (sortField == field) {
                                        if (ascending) "  ↑" else "  ↓"
                                    } else ""
                                )
                            },
                            onClick = {
                                sortMenu = false
                                onSort(field)
                            },
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { moreMenu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    if (showNewFolder) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            onClick = { moreMenu = false; onNewFolder() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Select items") },
                        onClick = { moreMenu = false; onSelectMode() },
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh") },
                        onClick = { moreMenu = false; onRefresh() },
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    canRenameOrDetails: Boolean,
    onClose: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onSelectAll: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
) {
    var moreMenu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Text(
                "$count selected",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close selection")
            }
        },
        actions = {
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy")
            }
            IconButton(onClick = onCut) {
                Icon(Icons.Filled.ContentCut, contentDescription = "Move / Cut")
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = "Share")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete")
            }
            Box {
                IconButton(onClick = { moreMenu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Select all") },
                        onClick = { moreMenu = false; onSelectAll() },
                    )
                    if (canRenameOrDetails) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { moreMenu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Details") },
                            onClick = { moreMenu = false; onDetails() },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun BreadcrumbRow(segments: List<File>, onBreadcrumb: (File) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { index, segment ->
            val isLast = index == segments.lastIndex
            Text(
                text = segment.name.ifEmpty { segment.absolutePath },
                style = if (isLast) {
                    MaterialTheme.typography.titleSmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = if (isLast) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onBreadcrumb(segment) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                maxLines = 1,
            )
            if (!isLast) {
                Text(
                    "›",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PasteBar(
    clipboard: ClipboardState,
    busy: Boolean,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            // Keep the bar above the Android navigation bar.
            .navigationBarsPadding()
            .padding(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.ContentPaste, contentDescription = null)
            Spacer(Modifier.size(10.dp))
            Text(
                "${clipboard.files.size} item(s) ready to " +
                    if (clipboard.isMove) "move" else "copy",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel") }
            TextButton(onClick = onPaste, enabled = !busy) {
                Text(if (busy) "Working…" else "Paste here")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Rows
// ---------------------------------------------------------------------------

private enum class RowAction { OPEN, SHARE, COPY, MOVE, RENAME, DELETE, DETAILS }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: FileEntry,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuAction: (RowAction) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(entry)
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            // Cached fields only — a row never stats the filesystem and
            // never counts a folder's children (that was the slow scan).
            // Item count lives in the Details dialog, computed on demand.
            val subtitle = remember(
                entry.path, entry.isDirectory, entry.size, entry.lastModified
            ) {
                if (entry.isDirectory) {
                    "Folder • ${Format.date(entry.lastModified)}"
                } else {
                    "${Format.size(entry.size)} • ${Format.date(entry.lastModified)}"
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onClick() })
        } else {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val items = listOf(
                        RowAction.OPEN to "Open",
                        RowAction.SHARE to "Share",
                        RowAction.COPY to "Copy",
                        RowAction.MOVE to "Move",
                        RowAction.RENAME to "Rename",
                        RowAction.DETAILS to "Details",
                        RowAction.DELETE to "Delete",
                    )
                    items.forEach { (action, label) ->
                        if (action == RowAction.SHARE && entry.isDirectory) return@forEach
                        DropdownMenuItem(
                            text = {
                                Text(
                                    label,
                                    color = if (action == RowAction.DELETE) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                            onClick = {
                                menu = false
                                onMenuAction(action)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Entry-based thumbnail: cached metadata, loaded on IO for visible rows. */
@Composable
fun FileThumb(entry: FileEntry, sizeDp: Int = 46) {
    val bitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        entry.path,
        entry.lastModified,
    ) {
        value = if (entry.kind == FileKind.IMAGE || entry.kind == FileKind.VIDEO ||
            entry.kind == FileKind.AUDIO
        ) {
            withContext(Dispatchers.IO) { Thumbnails.load(entry) }
        } else null
    }
    ThumbBox(kind = entry.kind, bitmap = bitmap, sizeDp = sizeDp)
}

/** File-based thumbnail (Cleaner screen). Kind from the name — no stat. */
@Composable
fun FileThumb(file: File, sizeDp: Int = 46) {
    val kind = FileTypes.kindFromName(file.name)
    val bitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        file.absolutePath,
    ) {
        value = if (kind == FileKind.IMAGE || kind == FileKind.VIDEO ||
            kind == FileKind.AUDIO
        ) {
            withContext(Dispatchers.IO) { Thumbnails.load(file) }
        } else null
    }
    ThumbBox(kind = kind, bitmap = bitmap, sizeDp = sizeDp)
}

@Composable
private fun ThumbBox(kind: FileKind, bitmap: android.graphics.Bitmap?, sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                imageVector = iconFor(kind),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

fun iconFor(kind: FileKind): ImageVector = when (kind) {
    FileKind.FOLDER -> Icons.Filled.Folder
    FileKind.IMAGE -> Icons.Filled.Image
    FileKind.VIDEO -> Icons.Filled.VideoLibrary
    FileKind.AUDIO -> Icons.Filled.MusicNote
    FileKind.PDF -> Icons.Filled.PictureAsPdf
    FileKind.TEXT -> Icons.Filled.TextSnippet
    FileKind.APK -> Icons.Filled.Android
    FileKind.ARCHIVE -> Icons.Filled.Archive
    FileKind.OTHER -> Icons.Filled.InsertDriveFile
}

// ---------------------------------------------------------------------------
// Small dialogs
// ---------------------------------------------------------------------------

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun DetailsDialog(entry: FileEntry, onDismiss: () -> Unit) {
    // On-demand, on IO only: folder item count and image dimensions are
    // never computed while rendering list rows.
    val itemCount by produceState<Int?>(initialValue = null, entry.path) {
        value = if (entry.isDirectory) {
            withContext(Dispatchers.IO) { Scanner.childCount(entry.file) }
        } else null
    }
    val dimensions by produceState<String?>(initialValue = null, entry.path) {
        value = if (entry.kind == FileKind.IMAGE) {
            withContext(Dispatchers.IO) { Thumbnails.imageDimensions(entry.file) }
        } else null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailLine("Name", entry.name)
                DetailLine("Path", entry.path)
                if (entry.isDirectory) {
                    DetailLine("Items", itemCount?.toString() ?: "Counting…")
                } else {
                    DetailLine("Size", Format.size(entry.size))
                }
                dimensions?.let { DetailLine("Dimensions", it) }
                DetailLine("Modified", Format.date(entry.lastModified))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
