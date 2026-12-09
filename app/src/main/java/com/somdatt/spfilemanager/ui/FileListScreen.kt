package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Format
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
    loadFiles: suspend () -> List<File>,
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

    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var searchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<File>?>(null) }
    var searching by remember { mutableStateOf(false) }

    var sortField by remember { mutableStateOf(SortField.NAME) }
    var ascending by remember { mutableStateOf(true) }

    var renameTarget by remember { mutableStateOf<File?>(null) }
    var deleteTargets by remember { mutableStateOf<List<File>?>(null) }
    var detailsTarget by remember { mutableStateOf<File?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey, browseDir?.absolutePath, title) {
        loading = true
        files = withContext(Dispatchers.IO) { loadFiles() }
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
            if (browseDir != null) Scanner.search(browseDir, q)
            else files.filter { it.name.lowercase(Locale.ROOT).contains(q.lowercase(Locale.ROOT)) }
        }
        searching = false
    }

    val baseList = searchResults ?: files
    val display = remember(baseList, sortField, ascending) {
        val comparator: Comparator<File> = when (sortField) {
            SortField.NAME -> compareBy { it.name.lowercase(Locale.ROOT) }
            SortField.DATE -> compareBy { it.lastModified() }
            SortField.SIZE -> compareBy { it.length() }
        }
        val sorted = baseList.sortedWith(comparator)
        val ordered = if (ascending) sorted else sorted.reversed()
        // Folders always first, whatever the sort.
        ordered.sortedByDescending { it.isDirectory }
    }

    fun selectedFiles(): List<File> {
        val known = (files + (searchResults ?: emptyList())).distinctBy { it.absolutePath }
        return known.filter { it.absolutePath in selected }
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

    Scaffold(
        topBar = {
            if (selectionMode) {
                SelectionTopBar(
                    count = selected.size,
                    onClose = { clearSelection() },
                    onCopy = {
                        val sel = selectedFiles()
                        if (sel.isNotEmpty()) {
                            onClipboardChange(ClipboardState(sel, isMove = false))
                            clearSelection()
                            scope.launch {
                                snackbar.showSnackbar(
                                    "${sel.size} item copy — folder me jaakar Paste karo"
                                )
                            }
                        }
                    },
                    onCut = {
                        val sel = selectedFiles()
                        if (sel.isNotEmpty()) {
                            onClipboardChange(ClipboardState(sel, isMove = true))
                            clearSelection()
                            scope.launch {
                                snackbar.showSnackbar(
                                    "${sel.size} item move — folder me jaakar Paste karo"
                                )
                            }
                        }
                    },
                    onShare = {
                        val sel = selectedFiles()
                        if (sel.isNotEmpty()) FileOps.share(context, sel)
                    },
                    onDelete = {
                        val sel = selectedFiles()
                        if (sel.isNotEmpty()) deleteTargets = sel
                    },
                    onSelectAll = {
                        selected = display.map { it.absolutePath }.toSet()
                    },
                    onRename = {
                        val sel = selectedFiles()
                        if (sel.size == 1) renameTarget = sel.first()
                    },
                    onDetails = {
                        val sel = selectedFiles()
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
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (browseDir != null && !selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = { showNewFolder = true },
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
                        runOp(
                            block = {
                                if (clip.isMove) {
                                    FileOps.move(clip.files, browseDir).message
                                } else {
                                    FileOps.copy(clip.files, browseDir).message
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
                            if (browseDir != null) "Is folder ke andar search karo…"
                            else "Naam se search karo…"
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear")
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
                            Text(if (searching) "Search ho raha hai…" else "Loading…")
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
                                if (searchResults != null) "Kuch nahi mila"
                                else "Ye khaali hai",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "Agar file honi chahiye thi, to Home par " +
                                    "All Files Access permission check karo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(display, key = { it.absolutePath }) { file ->
                            FileRow(
                                file = file,
                                selectionMode = selectionMode,
                                isSelected = file.absolutePath in selected,
                                onClick = {
                                    if (selectionMode) {
                                        selected = if (file.absolutePath in selected) {
                                            selected - file.absolutePath
                                        } else {
                                            selected + file.absolutePath
                                        }
                                    } else if (file.isDirectory) {
                                        onOpenDir(file)
                                    } else {
                                        onOpenFile(file, display.filter { it.isFile })
                                    }
                                },
                                onLongClick = {
                                    selectionMode = true
                                    selected = selected + file.absolutePath
                                },
                                onMenuAction = { action ->
                                    when (action) {
                                        RowAction.OPEN ->
                                            if (file.isDirectory) onOpenDir(file)
                                            else onOpenFile(file, display.filter { it.isFile })
                                        RowAction.SHARE -> FileOps.share(context, listOf(file))
                                        RowAction.COPY -> {
                                            onClipboardChange(
                                                ClipboardState(listOf(file), isMove = false)
                                            )
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    "Copy ready — folder me jaakar Paste karo"
                                                )
                                            }
                                        }
                                        RowAction.MOVE -> {
                                            onClipboardChange(
                                                ClipboardState(listOf(file), isMove = true)
                                            )
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    "Move ready — folder me jaakar Paste karo"
                                                )
                                            }
                                        }
                                        RowAction.RENAME -> renameTarget = file
                                        RowAction.DELETE -> deleteTargets = listOf(file)
                                        RowAction.DETAILS -> detailsTarget = file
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

    renameTarget?.let { target ->
        NameDialog(
            title = "Rename karo",
            initial = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                runOp(block = { FileOps.rename(target, newName).message })
            },
        )
    }

    if (showNewFolder && browseDir != null) {
        NameDialog(
            title = "New Folder",
            initial = "",
            confirmLabel = "Banao",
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
            title = { Text("Delete karein?") },
            text = {
                Column {
                    Text(
                        "${targets.size} item hamesha ke liye delete ho jayenge. " +
                            "Ye wapas nahi aayenge."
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
                            "…aur ${targets.size - 5} item",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = targets
                    deleteTargets = null
                    runOp(
                        block = { FileOps.delete(toDelete).message },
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
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            SortField.NAME -> "Naam se"
                            SortField.DATE -> "Date se"
                            SortField.SIZE -> "Size se"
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
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    if (showNewFolder) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            onClick = { moreMenu = false; onNewFolder() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Select karo") },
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
        title = { Text("$count selected") },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Selection band karo")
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
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Sab select karo") },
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
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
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
            .padding(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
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
                "${clipboard.files.size} item ${if (clipboard.isMove) "move" else "copy"} " +
                    "ke liye ready hai",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel") }
            TextButton(onClick = onPaste, enabled = !busy) {
                Text(if (busy) "Ho raha hai…" else "Yahan Paste karo")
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
    file: File,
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
        FileThumb(file)
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                file.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            val subtitle = remember(file.absolutePath, file.lastModified()) {
                if (file.isDirectory) {
                    "${Scanner.childCount(file)} item • ${Format.date(file.lastModified())}"
                } else {
                    "${Format.size(file.length())} • ${Format.date(file.lastModified())}"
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
                        if (action == RowAction.SHARE && file.isDirectory) return@forEach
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

@Composable
fun FileThumb(file: File, sizeDp: Int = 46) {
    val kind = FileTypes.kind(file)
    val bitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        file.absolutePath,
        file.lastModified(),
    ) {
        value = if (kind == FileKind.IMAGE || kind == FileKind.VIDEO ||
            kind == FileKind.AUDIO
        ) {
            withContext(Dispatchers.IO) { Thumbnails.load(file) }
        } else null
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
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
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Naam") },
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
private fun DetailsDialog(file: File, onDismiss: () -> Unit) {
    val dimensions by produceState<String?>(initialValue = null, file.absolutePath) {
        value = if (FileTypes.kind(file) == FileKind.IMAGE) {
            withContext(Dispatchers.IO) { Thumbnails.imageDimensions(file) }
        } else null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailLine("Naam", file.name)
                DetailLine("Path", file.absolutePath)
                if (file.isDirectory) {
                    DetailLine("Items", "${Scanner.childCount(file)}")
                } else {
                    DetailLine("Size", Format.size(file.length()))
                }
                dimensions?.let { DetailLine("Dimensions", it) }
                DetailLine("Modified", Format.date(file.lastModified()))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Band karo") }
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
