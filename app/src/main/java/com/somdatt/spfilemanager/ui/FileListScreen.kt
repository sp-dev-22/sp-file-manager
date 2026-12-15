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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.collectAsState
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
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.FileEntry
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.FolderStats
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.PlayerStore
import com.somdatt.spfilemanager.data.RecentFavorites
import com.somdatt.spfilemanager.data.ScanOutcome
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.Trash
import com.somdatt.spfilemanager.data.Vault
import com.somdatt.spfilemanager.data.VaultTrigger
import com.somdatt.spfilemanager.data.ZipOps
import com.somdatt.spfilemanager.data.Thumbnails
import com.somdatt.spfilemanager.service.AudioService
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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
    loadFiles: suspend (Boolean) -> ScanOutcome<FileEntry>,
    clipboard: ClipboardState?,
    onClipboardChange: (ClipboardState?) -> Unit,
    onOpenDir: (File) -> Unit,
    onBreadcrumb: (File) -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
    onBack: () -> Unit,
    showHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    roots: List<File> = emptyList(),
    onVaultTrigger: () -> Unit = {},
    onOpenDualPane: (File) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Progress callbacks arrive on the IO thread; post them to the main
    // thread before touching Compose state.
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var partialResults by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var searchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<FileEntry>?>(null) }
    var searchPartial by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var playlistTarget by remember { mutableStateOf<FileEntry?>(null) }

    var isFavoriteFolder by remember(browseDir?.absolutePath) {
        mutableStateOf(false)
    }
    LaunchedEffect(browseDir?.absolutePath) {
        val dir = browseDir
        isFavoriteFolder = dir != null && withContext(Dispatchers.IO) {
            RecentFavorites.isFavoriteFolder(context, dir)
        }
    }

    // Save Filters (v1.1.0): sort choice survives app restarts.
    var sortField by remember {
        mutableStateOf(
            SortField.entries.firstOrNull {
                it.name == AppPrefs.fileSortField(context)
            } ?: SortField.NAME
        )
    }
    var ascending by remember {
        mutableStateOf(AppPrefs.fileSortAscending(context))
    }
    var smallCards by remember {
        mutableStateOf(AppPrefs.smallCards(context))
    }
    // Currently Playing status in list (v1.1.0).
    val audioState by AudioService.state.collectAsState()

    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var detailsTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var compressTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var zipTarget by remember { mutableStateOf<FileEntry?>(null) }
    val opCancelled = remember { AtomicBoolean(false) }
    var progressCancellable by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    var progressActive by remember { mutableStateOf(false) }
    // Each operation gets a generation number. Progress callbacks are
    // posted from IO threads, so a late callback from a finished copy /
    // move must never reopen (or overwrite) the progress dialog.
    val progressGeneration = remember { AtomicInteger(0) }

    // Keyed on refresh/browse/title only: recomposition never restarts
    // the scan, and leaving the screen cancels it (loadFiles receives
    // a shouldContinue tied to this coroutine).
    LaunchedEffect(refreshKey, browseDir?.absolutePath, title, showHidden) {
        loading = true
        val outcome = withContext(Dispatchers.IO) {
            loadFiles(refreshKey > 0)
        }
        entries = outcome.items
        partialResults = outcome.partial
        loading = false
    }

    LaunchedEffect(query, searchActive, browseDir?.absolutePath, showHidden) {
        // Secret-word vault trigger: exact word opens the Vault.
        if (searchActive && query.isNotEmpty() &&
            AppPrefs.vaultTrigger(context) == VaultTrigger.SECRET_WORD &&
            AppPrefs.vaultSecretWord(context).isNotEmpty() &&
            query == AppPrefs.vaultSecretWord(context)
        ) {
            query = ""
            searchActive = false
            onVaultTrigger()
            return@LaunchedEffect
        }
        if (!searchActive || query.isBlank()) {
            searchResults = null
            searching = false
            return@LaunchedEffect
        }
        delay(300)
        searching = true
        val q = query
        val outcome = withContext(Dispatchers.IO) {
            if (browseDir != null) {
                val job = currentCoroutineContext()
                Scanner.searchOutcome(browseDir, q, showHidden) { job.isActive }
            } else {
                val needle = q.lowercase(Locale.ROOT)
                ScanOutcome(
                    entries.filter {
                        it.name.lowercase(Locale.ROOT).contains(needle)
                    }
                )
            }
        }
        searchResults = outcome.items
        searchPartial = outcome.partial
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
            Scanner.invalidateCaches()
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
        cancellable: Boolean = false,
    ) {
        if (busy) return
        busy = true
        opCancelled.set(false)
        progressCancellable = cancellable
        progressActive = true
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
                // Invalidate queued callbacks first, then hide the popup.
                // This runs even if the operation throws, so the dialog
                // cannot stay on screen after the work is over.
                progressGeneration.incrementAndGet()
                progressActive = false
                progressCancellable = false
                progress = null
                busy = false
            }
            Scanner.invalidateCaches()
            after()
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) {
            onOpenDir(entry.file)
        } else if (ZipOps.isZip(entry.file)) {
            RecentFavorites.recordOpened(context, entry.file)
            zipTarget = entry
        } else {
            // Sibling list for the viewers: same kind only, converted to
            // File at open time (never during composition).
            val siblings = display
                .filter { !it.isDirectory && it.kind == entry.kind }
                .map { it.file }
            onOpenFile(entry.file, siblings)
        }
    }

    /**
     * Play Next / Add to Queue for audio/video. If the matching player
     * is already loaded in the background service, the file joins its
     * live playlist; otherwise it waits in the holding queue and the
     * next player of that kind picks it up after the starting file.
     */
    fun queueFile(entry: FileEntry, playNext: Boolean) {
        val serviceState = AudioService.state.value
        val currentKind = serviceState.currentPath?.let {
            FileTypes.kindFromName(File(it).name)
        }
        val message = if (AudioService.isLoaded() && currentKind == entry.kind) {
            AudioService.enqueue(context, listOf(entry.file), playNext)
            if (playNext) "Will play next" else "Added to queue"
        } else {
            PlayerStore.enqueue(context, entry.path, playNext)
            if (playNext) {
                "Queued — will play after the next " +
                    if (entry.kind == FileKind.VIDEO) "video" else "song"
            } else {
                "Added to queue"
            }
        }
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun moveSelectionToVault(entries: List<FileEntry>) {
        if (entries.isEmpty()) return
        runProgressOp(
            verb = "Moving to Vault",
            total = entries.size,
            block = { onProgress ->
                Vault.moveIn(context, entries.map { it.file }, onProgress)
                    .message
            },
            after = { clearSelection() },
        )
    }

    fun extractZip(entry: FileEntry, toNewFolder: Boolean) {
        val parent = browseDir ?: entry.file.parentFile ?: return
        val dest = if (toNewFolder) {
            FileOps.uniqueTarget(
                parent,
                entry.name.removeSuffix(".zip").removeSuffix(".ZIP")
                    .ifEmpty { "Extracted" },
            )
        } else {
            parent
        }
        runProgressOp(
            verb = "Extracting",
            total = 0, // ZipOps reports the real entry total
            block = { onProgress ->
                ZipOps.extract(
                    entry.file, dest, onProgress,
                    isCancelled = { opCancelled.get() },
                ).message
            },
            cancellable = true,
        )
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
                    onCompress = {
                        val sel = selectedEntries()
                        if (sel.isNotEmpty()) compressTargets = sel
                    },
                    onVault = { moveSelectionToVault(selectedEntries()) },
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
                        AppPrefs.setFileSort(
                            context, sortField.name, ascending
                        )
                    },
                    smallCards = smallCards,
                    onToggleSmallCards = {
                        smallCards = !smallCards
                        AppPrefs.setSmallCards(context, smallCards)
                    },
                    onNewFolder = { showNewFolder = true },
                    onRefresh = { refreshKey++ },
                    onSelectMode = { selectionMode = true },
                    showHidden = showHidden,
                    onToggleHidden = onToggleHidden,
                    isFavoriteFolder = isFavoriteFolder,
                    onToggleFavoriteFolder = if (browseDir != null) {
                        {
                            scope.launch {
                                val nowFavorite =
                                    withContext(Dispatchers.IO) {
                                        RecentFavorites
                                            .toggleFavoriteFolder(
                                                context, browseDir
                                            )
                                    }
                                isFavoriteFolder = nowFavorite
                                snackbar.showSnackbar(
                                    if (nowFavorite) {
                                        "Added to Favorite folders"
                                    } else {
                                        "Removed from Favorite folders"
                                    }
                                )
                            }
                        }
                    } else {
                        null
                    },
                    onOpenDualPane = if (browseDir != null) {
                        { onOpenDualPane(browseDir) }
                    } else {
                        null
                    },
                )
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
        floatingActionButton = {
            if (browseDir != null && !selectionMode) {
                FloatingActionButton(
                    onClick = { showNewFolder = true },
                    modifier = Modifier.navigationBarsPadding(),
                ) {
                    Icon(
                        Icons.Filled.CreateNewFolder,
                        contentDescription = "New Folder",
                    )
                }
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

            if ((partialResults && searchResults == null) ||
                (searchPartial && searchResults != null)
            ) {
                Text(
                    "Showing partial results — this is very large, " +
                        "so only the first matches are listed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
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
                                smallCards = smallCards,
                                isCurrentTrack =
                                    audioState.currentPath == entry.path,
                                isPlaying = audioState.isPlaying,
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
                                        RowAction.OPEN_WITH -> {
                                            if (!FileOps.openWith(
                                                    context, entry.file
                                                )
                                            ) {
                                                scope.launch {
                                                    snackbar.showSnackbar(
                                                        "No app can open " +
                                                            "this file"
                                                    )
                                                }
                                            }
                                        }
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
                                        RowAction.COMPRESS ->
                                            compressTargets = listOf(entry)
                                        RowAction.EXTRACT -> zipTarget = entry
                                        RowAction.VAULT ->
                                            moveSelectionToVault(listOf(entry))
                                        RowAction.DETAILS -> detailsTarget = entry
                                        RowAction.PLAY_NEXT ->
                                            queueFile(entry, playNext = true)
                                        RowAction.ADD_QUEUE ->
                                            queueFile(entry, playNext = false)
                                        RowAction.ADD_PLAYLIST ->
                                            playlistTarget = entry
                                        RowAction.FAVORITE_FOLDER -> {
                                            scope.launch {
                                                val nowFavorite =
                                                    withContext(
                                                        Dispatchers.IO
                                                    ) {
                                                        RecentFavorites
                                                            .toggleFavoriteFolder(
                                                                context,
                                                                entry.file,
                                                            )
                                                    }
                                                if (browseDir != null &&
                                                    entry.file.absolutePath ==
                                                    browseDir.absolutePath
                                                ) {
                                                    isFavoriteFolder =
                                                        nowFavorite
                                                }
                                                snackbar.showSnackbar(
                                                    if (nowFavorite) {
                                                        "Added to " +
                                                            "Favorite folders"
                                                    } else {
                                                        "Removed from " +
                                                            "Favorite folders"
                                                    }
                                                )
                                            }
                                        }
                                        RowAction.FAVORITE -> {
                                            val nowFavorite =
                                                PlayerStore.toggleFavorite(
                                                    context, entry.path
                                                )
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    if (nowFavorite) {
                                                        "Added to Favorites"
                                                    } else {
                                                        "Removed from Favorites"
                                                    }
                                                )
                                            }
                                        }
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
            dismissButton = if (progressCancellable) {
                {
                    TextButton(onClick = { opCancelled.set(true) }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Cancel")
                    }
                }
            } else {
                null
            },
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
        val recycleOn = AppPrefs.recycleBinEnabled(context)
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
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
                        if (recycleOn) "Move to Recycle Bin?" else "Delete?",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Column {
                    Text(
                        if (recycleOn) {
                            "${targets.size} item(s) will move to the " +
                                "Recycle Bin. You can restore them " +
                                "within 30 days."
                        } else {
                            "${targets.size} item(s) will be deleted " +
                                "permanently. This cannot be undone."
                        },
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
                    if (recycleOn) {
                        Spacer(Modifier.size(8.dp))
                        TextButton(onClick = {
                            val toDelete = targets.map { it.file }
                            deleteTargets = null
                            runProgressOp(
                                verb = "Deleting",
                                total = toDelete.size,
                                block = { onProgress ->
                                    FileOps.delete(toDelete, onProgress)
                                        .message
                                },
                                after = { clearSelection() },
                            )
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                "Delete permanently instead",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = targets.map { it.file }
                    deleteTargets = null
                    if (recycleOn) {
                        runProgressOp(
                            verb = "Moving to Recycle Bin",
                            total = toDelete.size,
                            block = { onProgress ->
                                Trash.moveToTrash(
                                    toDelete, roots, onProgress
                                ).message
                            },
                            after = { clearSelection() },
                        )
                    } else {
                        runProgressOp(
                            verb = "Deleting",
                            total = toDelete.size,
                            block = { onProgress ->
                                FileOps.delete(toDelete, onProgress).message
                            },
                            after = { clearSelection() },
                        )
                    }
                }) {
                    Icon(
                        if (recycleOn) {
                            Icons.Filled.RestoreFromTrash
                        } else {
                            Icons.Filled.Delete
                        },
                        contentDescription = null,
                        tint = if (recycleOn) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        if (recycleOn) "Move to Bin" else "Delete",
                        color = if (recycleOn) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    compressTargets?.let { targets ->
        var zipName by remember(targets) {
            mutableStateOf(
                if (targets.size == 1) {
                    targets.first().name.substringBeforeLast('.')
                } else {
                    "Archive"
                }
            )
        }
        AlertDialog(
            onDismissRequest = { compressTargets = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        "Compress to ZIP",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${targets.size} item(s) will be zipped in " +
                            "this folder.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = zipName,
                        onValueChange = { zipName = it },
                        singleLine = true,
                        label = { Text("ZIP name") },
                        suffix = { Text(".zip") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val dest = browseDir
                            ?: targets.first().file.parentFile
                        compressTargets = null
                        if (dest != null) {
                            runProgressOp(
                                verb = "Zipping",
                                total = targets.size,
                                block = { onProgress ->
                                    ZipOps.compress(
                                        targets.map { it.file },
                                        dest,
                                        zipName,
                                        onProgress,
                                        isCancelled = { opCancelled.get() },
                                    ).message
                                },
                                after = { clearSelection() },
                                cancellable = true,
                            )
                        }
                    },
                    enabled = zipName.isNotBlank(),
                ) {
                    Icon(
                        Icons.Filled.FolderZip,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Compress")
                }
            },
            dismissButton = {
                TextButton(onClick = { compressTargets = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    zipTarget?.let { entry ->
        val preview by produceState<List<com.somdatt.spfilemanager.data.ZipEntryInfo>?>(
            null, entry.path
        ) {
            value = withContext(Dispatchers.IO) {
                ZipOps.preview(entry.file)
            }
        }
        AlertDialog(
            onDismissRequest = { zipTarget = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        entry.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            text = {
                Column {
                    val list = preview
                    when {
                        list == null -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.size(10.dp))
                            Text("Reading ZIP contents…")
                        }
                        list.isEmpty() -> Text(
                            "This ZIP is empty or could not be read.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        else -> {
                            Text(
                                "${list.size} item(s) inside" +
                                    if (list.size >= 500) {
                                        " (first 500 shown)"
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                            Spacer(Modifier.size(8.dp))
                            LazyColumn(Modifier.height(240.dp)) {
                                itemsIndexed(list, key = { index, _ -> index }) { _, zipEntry ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment =
                                            Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            if (zipEntry.isDirectory) {
                                                Icons.Filled.Folder
                                            } else {
                                                Icons.Filled.InsertDriveFile
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme
                                                .primary,
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            zipEntry.name,
                                            style = MaterialTheme.typography
                                                .bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (!zipEntry.isDirectory) {
                                            Text(
                                                Format.size(
                                                    zipEntry.sizeBytes
                                                ),
                                                style = MaterialTheme
                                                    .typography.bodySmall,
                                                color = MaterialTheme
                                                    .colorScheme
                                                    .onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.size(8.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        zipTarget = null
                                        extractZip(entry, toNewFolder = false)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Filled.Unarchive,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    Text("Extract here")
                                }
                                Button(
                                    onClick = {
                                        zipTarget = null
                                        extractZip(entry, toNewFolder = true)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Filled.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    Text("New folder")
                                }
                            }
                            Text(
                                "Existing files are never overwritten — " +
                                    "extracted copies get a new name.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { zipTarget = null }) {
                    Text("Close")
                }
            },
        )
    }

    detailsTarget?.let { target ->
        DetailsDialog(target) { detailsTarget = null }
    }

    playlistTarget?.let { target ->
        PlaylistPickerDialog(
            path = target.path,
            onDone = { message ->
                playlistTarget = null
                scope.launch { snackbar.showSnackbar(message) }
            },
            onDismiss = { playlistTarget = null },
        )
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
    showHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    isFavoriteFolder: Boolean = false,
    onToggleFavoriteFolder: (() -> Unit)? = null,
    onOpenDualPane: (() -> Unit)? = null,
    smallCards: Boolean = false,
    onToggleSmallCards: () -> Unit = {},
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
            if (onToggleFavoriteFolder != null) {
                IconButton(onClick = onToggleFavoriteFolder) {
                    Icon(
                        if (isFavoriteFolder) {
                            Icons.Filled.Star
                        } else {
                            Icons.Filled.StarBorder
                        },
                        contentDescription = if (isFavoriteFolder) {
                            "Remove favorite folder"
                        } else {
                            "Add favorite folder"
                        },
                        tint = if (isFavoriteFolder) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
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
                            leadingIcon = {
                                Icon(
                                    when (field) {
                                        SortField.NAME ->
                                            Icons.Filled.SortByAlpha
                                        SortField.DATE ->
                                            Icons.Filled.DateRange
                                        SortField.SIZE ->
                                            Icons.Filled.DataUsage
                                    },
                                    contentDescription = null,
                                )
                            },
                            trailingIcon = if (sortField == field) {
                                {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = "Selected",
                                    )
                                }
                            } else {
                                null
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
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.CreateNewFolder,
                                    contentDescription = null,
                                )
                            },
                            onClick = { moreMenu = false; onNewFolder() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Select items") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Checklist,
                                contentDescription = null,
                            )
                        },
                        onClick = { moreMenu = false; onSelectMode() },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (showHidden) {
                                    "Hide hidden files"
                                } else {
                                    "Show hidden files"
                                }
                            )
                        },
                        leadingIcon = {
                            Icon(
                                if (showHidden) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = null,
                            )
                        },
                        onClick = { moreMenu = false; onToggleHidden() },
                    )
                    if (onOpenDualPane != null) {
                        DropdownMenuItem(
                            text = { Text("Dual pane") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.VerticalSplit,
                                    contentDescription = null,
                                )
                            },
                            onClick = { moreMenu = false; onOpenDualPane() },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (smallCards) {
                                    "Small cards: On"
                                } else {
                                    "Small cards: Off"
                                }
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.PermMedia,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = if (smallCards) {
                            {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "On",
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            moreMenu = false
                            onToggleSmallCards()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = null,
                            )
                        },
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
    onCompress: () -> Unit = {},
    onVault: () -> Unit = {},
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
                        leadingIcon = {
                            Icon(
                                Icons.Filled.SelectAll,
                                contentDescription = null,
                            )
                        },
                        onClick = { moreMenu = false; onSelectAll() },
                    )
                    DropdownMenuItem(
                        text = { Text("Compress to ZIP") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.FolderZip,
                                contentDescription = null,
                            )
                        },
                        onClick = { moreMenu = false; onCompress() },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Vault") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                            )
                        },
                        onClick = { moreMenu = false; onVault() },
                    )
                    if (canRenameOrDetails) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = null,
                                )
                            },
                            onClick = { moreMenu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Details") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Info,
                                    contentDescription = null,
                                )
                            },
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
            IconButton(onClick = onCancel, enabled = !busy) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel paste")
            }
            IconButton(onClick = onPaste, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                } else {
                    Icon(
                        Icons.Filled.ContentPaste,
                        contentDescription = "Paste here",
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Rows
// ---------------------------------------------------------------------------

private enum class RowAction {
    OPEN, OPEN_WITH, SHARE, COPY, MOVE, RENAME, DELETE, DETAILS,
    PLAY_NEXT, ADD_QUEUE, ADD_PLAYLIST, FAVORITE,
    COMPRESS, EXTRACT, VAULT, FAVORITE_FOLDER,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: FileEntry,
    selectionMode: Boolean,
    isSelected: Boolean,
    smallCards: Boolean = false,
    isCurrentTrack: Boolean = false,
    isPlaying: Boolean = false,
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
            .padding(
                horizontal = 16.dp,
                vertical = if (smallCards) 5.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(entry, sizeDp = if (smallCards) 34 else 46)
        Spacer(Modifier.size(if (smallCards) 10.dp else 14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                maxLines = if (smallCards) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                style = if (smallCards) {
                    MaterialTheme.typography.bodyMedium
                } else {
                    MaterialTheme.typography.bodyLarge
                },
            )
            // Cached fields only — a row never stats the filesystem and
            // never counts a folder's children (that was the slow scan).
            // Item count lives in the Details dialog, computed on demand.
            val subtitle = remember(
                entry.path, entry.isDirectory, entry.size,
                entry.lastModified, isCurrentTrack, isPlaying,
            ) {
                if (entry.isDirectory) {
                    "Folder • ${Format.date(entry.lastModified)}"
                } else {
                    "${Format.size(entry.size)} • ${Format.date(entry.lastModified)}"
                } + if (isCurrentTrack) {
                    if (isPlaying) " • Playing" else " • Paused"
                } else {
                    ""
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isCurrentTrack) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrentTrack && !selectionMode) {
            Icon(
                if (isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = if (isPlaying) "Playing" else "Paused",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.size(4.dp))
        }
        if (selectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onClick() })
        } else {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val isMedia = entry.kind == FileKind.VIDEO ||
                        entry.kind == FileKind.AUDIO
                    val items = buildList {
                        add(RowAction.OPEN to "Open")
                        if (!entry.isDirectory) {
                            add(RowAction.OPEN_WITH to "Open with")
                        }
                        if (isMedia) {
                            add(RowAction.PLAY_NEXT to "Play Next")
                            add(RowAction.ADD_QUEUE to "Add to Queue")
                            add(RowAction.ADD_PLAYLIST to "Add to Playlist")
                            add(RowAction.FAVORITE to "Add / remove Favorite")
                        }
                        if (!entry.isDirectory && ZipOps.isZip(entry.file)) {
                            add(RowAction.EXTRACT to "Extract ZIP")
                        }
                        if (entry.isDirectory) {
                            add(
                                RowAction.FAVORITE_FOLDER to
                                    "Add / remove Favorite folder"
                            )
                        }
                        add(RowAction.COMPRESS to "Compress to ZIP")
                        add(RowAction.VAULT to "Move to Vault")
                        add(RowAction.SHARE to "Share")
                        add(RowAction.COPY to "Copy")
                        add(RowAction.MOVE to "Move")
                        add(RowAction.RENAME to "Rename")
                        add(RowAction.DETAILS to "Details")
                        add(RowAction.DELETE to "Delete")
                    }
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
                            leadingIcon = {
                                Icon(
                                    when (action) {
                                        RowAction.OPEN ->
                                            Icons.Filled.FolderOpen
                                        RowAction.OPEN_WITH ->
                                            Icons.Filled.OpenInNew
                                        RowAction.PLAY_NEXT ->
                                            Icons.Filled.SkipNext
                                        RowAction.ADD_QUEUE ->
                                            Icons.Filled.QueueMusic
                                        RowAction.ADD_PLAYLIST ->
                                            Icons.Filled.PlaylistAdd
                                        RowAction.FAVORITE ->
                                            Icons.Filled.Favorite
                                        RowAction.SHARE ->
                                            Icons.Filled.Share
                                        RowAction.COPY ->
                                            Icons.Filled.ContentCopy
                                        RowAction.MOVE ->
                                            Icons.Filled.DriveFileMove
                                        RowAction.RENAME ->
                                            Icons.Filled.Edit
                                        RowAction.DETAILS ->
                                            Icons.Filled.Info
                                        RowAction.DELETE ->
                                            Icons.Filled.Delete
                                        RowAction.COMPRESS ->
                                            Icons.Filled.FolderZip
                                        RowAction.EXTRACT ->
                                            Icons.Filled.Unarchive
                                        RowAction.VAULT ->
                                            Icons.Filled.Lock
                                        RowAction.FAVORITE_FOLDER ->
                                            Icons.Filled.Star
                                    },
                                    contentDescription = null,
                                    tint = if (action == RowAction.DELETE) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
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
    // Folder totals: one on-demand walk (cached), never per-row.
    val folderStats by produceState<FolderStats?>(
        initialValue = null, entry.path
    ) {
        value = if (entry.isDirectory) {
            withContext(Dispatchers.IO) { Scanner.folderStats(entry.file) }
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
                    val stats = folderStats
                    if (stats == null) {
                        DetailLine("Items", "Counting…")
                    } else {
                        DetailLine(
                            "Items",
                            "${stats.fileCount + stats.folderCount}" +
                                if (stats.partial) " (partial count)" else ""
                        )
                        DetailLine("Files", stats.fileCount.toString())
                        DetailLine("Folders", stats.folderCount.toString())
                        DetailLine(
                            "Total size",
                            Format.size(stats.totalBytes) +
                                if (stats.partial) " (partial)" else ""
                        )
                    }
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
