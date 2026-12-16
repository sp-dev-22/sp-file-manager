package com.somdatt.spfilemanager.ui

import android.os.Handler
import androidx.activity.compose.BackHandler
import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.somdatt.spfilemanager.data.ScanCancelToken
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.SystemAlerts
import com.somdatt.spfilemanager.data.Thumbnails
import com.somdatt.spfilemanager.data.Trash
import com.somdatt.spfilemanager.data.WaCategory
import com.somdatt.spfilemanager.data.WaFile
import com.somdatt.spfilemanager.data.WhatsAppCleaner
import com.somdatt.spfilemanager.service.AudioService
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class WaTool(val title: String, val subtitle: String) {
    LARGE("Large Files", "Bigger than 10 MB, largest first"),
    OLD("Old Files", "Older than 90 days — check before deleting"),
    DUPLICATES("Duplicate Files", "Exact copies — one copy is always kept"),
    STATUS("Status Cache", "Status photos/videos WhatsApp cached"),
    OLD_CHAT_BACKUPS(
        "Old Chat Backups",
        "Old msgstore backups — the newest is always kept",
    ),
}

private sealed interface WaView {
    data object Dashboard : WaView
    data class Category(val category: WaCategory) : WaView
    data class Tool(val tool: WaTool) : WaView
}

private enum class WaSort { SIZE, DATE, NAME }
private enum class WaFilter { ALL, SENT, RECEIVED }

/**
 * WhatsApp Cleaner session state (v1.2.0 bug fix).
 *
 * Scan results, the current dashboard/list view, selection and
 * duplicate groups live here — outside the composition — so they
 * survive the screen leaving composition (opening a file in a
 * viewer, or going Home and coming back). Before this, that state
 * was plain `remember`, so returning always landed on the Scanning
 * page and rescanned. Now Back returns to the dashboard/list with
 * results intact; a rescan happens only from the explicit Rescan
 * (refresh) button. Totals update in place after delete.
 */
private object WaSession {
    val view = mutableStateOf<WaView>(WaView.Dashboard)
    val files = mutableStateOf<List<WaFile>?>(null)
    val rootLabels = mutableStateOf<List<String>>(emptyList())
    val scanCancelled = mutableStateOf(false)
    val selected = mutableStateOf<Set<String>>(emptySet())
    val duplicateGroups =
        mutableStateOf<List<WhatsAppCleaner.DuplicateGroup>?>(null)
}

/**
 * WhatsApp Cleaner inside SP File Manager (v1.1.0).
 *
 * Scan -> dashboard -> category/tool list -> select -> Save / Share /
 * Delete (existing Recycle Bin) with confirmation. Nothing is ever
 * auto-deleted. "App Data Backups" (stickers/themes/settings extras)
 * is never pre-selected; real old chat backups are the dated
 * msgstore files in Databases, newest always kept.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WhatsAppCleanerScreen(
    roots: List<File>,
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var view by WaSession.view
    var scanning by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var files by WaSession.files
    var rootLabels by WaSession.rootLabels
    var scanCancelled by WaSession.scanCancelled
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var scanToken by remember { mutableStateOf<ScanCancelToken?>(null) }

    var selected by WaSession.selected
    var sort by remember {
        mutableStateOf(
            WaSort.entries.firstOrNull {
                it.name == AppPrefs.whatsAppSort(context)
            } ?: WaSort.SIZE
        )
    }
    var filter by remember {
        mutableStateOf(
            WaFilter.entries.firstOrNull {
                it.name == AppPrefs.whatsAppFilter(context)
            } ?: WaFilter.ALL
        )
    }
    var smallCards by remember {
        mutableStateOf(AppPrefs.smallCards(context))
    }

    var duplicateGroups by WaSession.duplicateGroups
    var duplicateScanning by remember { mutableStateOf(false) }
    var duplicateProgress by remember { mutableStateOf("") }
    var duplicateJob by remember { mutableStateOf<Job?>(null) }
    var duplicateToken by remember {
        mutableStateOf<ScanCancelToken?>(null)
    }

    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    val progressGeneration = remember { AtomicInteger(0) }
    var confirmDelete by remember { mutableStateOf<List<WaFile>?>(null) }

    val audioState by AudioService.state.collectAsState()

    BackHandler(enabled = view != WaView.Dashboard) {
        view = WaView.Dashboard
        selected = emptySet()
    }

    // Cancel buttons set the scan token instead of cancelling the
    // job: cancelling the job discarded the partial result and
    // left the UI stuck on "Scanning…" (v1.3.0 fix).
    DisposableEffect(Unit) {
        onDispose {
            scanToken?.cancelled = true
            duplicateToken?.cancelled = true
            scanJob?.cancel()
            duplicateJob?.cancel()
        }
    }

    fun startScan() {
        scanToken?.cancelled = true
        duplicateToken?.cancelled = true
        val token = ScanCancelToken()
        scanToken = token
        scanning = true
        scannedCount = 0
        scanCancelled = false
        duplicateGroups = null
        selected = emptySet()
        scanJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                WhatsAppCleaner.scan(
                    context,
                    shouldContinue = { !token.cancelled },
                    onProgress = { count ->
                        mainHandler.post { scannedCount = count }
                    },
                )
            }
            if (scanToken === token) {
                files = result.files
                rootLabels = result.roots.map { it.label }
                scanCancelled = result.cancelled
                scanning = false
                if (!result.cancelled) {
                    val total = result.files.sumOf { it.size }
                    withContext(Dispatchers.IO) {
                        SystemAlerts.afterWhatsAppScan(context, total)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (files == null && !scanning) startScan()
    }

    fun startDuplicates() {
        val all = files ?: return
        duplicateToken?.cancelled = true
        val token = ScanCancelToken()
        duplicateToken = token
        duplicateScanning = true
        duplicateProgress = ""
        duplicateJob = scope.launch {
            val groups = withContext(Dispatchers.IO) {
                WhatsAppCleaner.findDuplicates(
                    all,
                    shouldContinue = { !token.cancelled },
                    onProgress = { done, total ->
                        mainHandler.post {
                            duplicateProgress = "$done / $total files checked"
                        }
                    },
                )
            }
            if (duplicateToken === token) {
                duplicateGroups = groups
                // Pre-select every copy except the newest in each group.
                selected = groups.flatMap { group ->
                    group.files.drop(1).map { it.path }
                }.toSet()
                duplicateScanning = false
            }
        }
    }

    fun openView(next: WaView) {
        view = next
        selected = when {
            next is WaView.Tool && next.tool == WaTool.OLD_CHAT_BACKUPS ->
                WhatsAppCleaner.oldChatBackups(files ?: emptyList())
                    .map { it.path }.toSet()
            next is WaView.Tool && next.tool == WaTool.DUPLICATES &&
                duplicateGroups != null ->
                duplicateGroups!!.flatMap { it.files.drop(1) }
                    .map { it.path }.toSet()
            else -> emptySet()
        }
        if (next is WaView.Tool && next.tool == WaTool.DUPLICATES &&
            duplicateGroups == null && !duplicateScanning
        ) {
            startDuplicates()
        }
    }

    fun runProgressOp(
        verb: String,
        total: Int,
        block: ((OpProgress) -> Unit) -> String,
        after: () -> Unit = {},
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
            after()
            snackbar.showSnackbar(message)
        }
    }

    fun deleteSelected(targets: List<WaFile>) {
        if (targets.isEmpty()) return
        // Duplicates safety: never delete every copy of a group.
        var safe = targets
        val groups = duplicateGroups
        if (view is WaView.Tool &&
            (view as WaView.Tool).tool == WaTool.DUPLICATES && groups != null
        ) {
            val targetPaths = targets.map { it.path }.toSet()
            val keep = mutableSetOf<String>()
            for (group in groups) {
                if (group.files.all { it.path in targetPaths }) {
                    keep.add(group.files.first().path)
                }
            }
            safe = targets.filter { it.path !in keep }
        }
        if (safe.isEmpty()) {
            scope.launch {
                snackbar.showSnackbar("One copy of each duplicate is always kept")
            }
            return
        }
        val paths = safe.map { it.path }.toSet()
        runProgressOp(
            verb = "Moving to Recycle Bin",
            total = safe.size,
            block = { onProgress ->
                Trash.moveToTrash(safe.map { it.file }, roots, onProgress).message
            },
            after = {
                files = (files ?: emptyList()).filter { it.path !in paths }
                duplicateGroups = duplicateGroups?.map { group ->
                    group.copy(files = group.files.filter { it.path !in paths })
                }?.filter { it.files.size > 1 }
                selected = emptySet()
            },
        )
    }

    fun saveSelected(targets: List<WaFile>) {
        if (targets.isEmpty()) return
        runProgressOp(
            verb = "Saving",
            total = targets.size,
            block = { onProgress ->
                val (ok, fail, folder) =
                    WhatsAppCleaner.saveCopies(targets, onProgress)
                when {
                    fail == 0 ->
                        "Saved $ok file(s) to Download/SP WhatsApp Saved ✓"
                    ok == 0 -> "Save failed — check permission"
                    else -> "Saved $ok file(s), $fail failed ($folder)"
                }
            },
        )
    }

    val allFiles = files ?: emptyList()
    val totalSize = allFiles.sumOf { it.size }

    fun listFor(current: WaView): List<WaFile> {
        val base = when (current) {
            WaView.Dashboard -> emptyList()
            is WaView.Category ->
                allFiles.filter { it.category == current.category }
            is WaView.Tool -> when (current.tool) {
                WaTool.LARGE -> WhatsAppCleaner.largeFiles(allFiles)
                WaTool.OLD -> WhatsAppCleaner.oldFiles(allFiles)
                WaTool.STATUS -> allFiles.filter {
                    it.category == WaCategory.STATUS_CACHE
                }
                WaTool.OLD_CHAT_BACKUPS ->
                    WhatsAppCleaner.oldChatBackups(allFiles)
                WaTool.DUPLICATES ->
                    (duplicateGroups ?: emptyList()).flatMap { it.files }
            }
        }
        val filtered = when (filter) {
            WaFilter.ALL -> base
            WaFilter.SENT -> base.filter { it.sent }
            WaFilter.RECEIVED -> base.filter { !it.sent }
        }
        // Duplicates keep their group order; other lists use saved sort.
        if (current is WaView.Tool && current.tool == WaTool.DUPLICATES) {
            return filtered
        }
        return when (sort) {
            WaSort.SIZE -> filtered.sortedByDescending { it.size }
            WaSort.DATE -> filtered.sortedByDescending { it.modified }
            WaSort.NAME -> filtered.sortedBy {
                it.name.lowercase(Locale.ROOT)
            }
        }
    }

    val currentList = listFor(view)
    val selectedFiles = currentList.filter { it.path in selected }
    val selectedSize = selectedFiles.sumOf { it.size }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (val v = view) {
                            WaView.Dashboard -> "WhatsApp Cleaner"
                            is WaView.Category -> v.category.label
                            is WaView.Tool -> v.tool.title
                        },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (view != WaView.Dashboard) {
                            view = WaView.Dashboard
                            selected = emptySet()
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (view == WaView.Dashboard) {
                        IconButton(
                            onClick = { startScan() },
                            enabled = !scanning,
                        ) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = "Rescan",
                            )
                        }
                    } else {
                        var sortMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { sortMenu = true }) {
                                Icon(
                                    Icons.Filled.Sort,
                                    contentDescription = "Sort",
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenu,
                                onDismissRequest = { sortMenu = false },
                            ) {
                                WaSort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                when (option) {
                                                    WaSort.SIZE -> "By size"
                                                    WaSort.DATE -> "By date"
                                                    WaSort.NAME -> "By name"
                                                }
                                            )
                                        },
                                        trailingIcon = if (sort == option) {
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
                                            sort = option
                                            AppPrefs.setWhatsAppSort(
                                                context, option.name
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
        bottomBar = {
            if (view != WaView.Dashboard && selectedFiles.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor =
                            MaterialTheme.colorScheme.secondaryContainer
                    ),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            "${selectedFiles.size} selected • " +
                                Format.size(selectedSize),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { saveSelected(selectedFiles) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Save")
                            }
                            OutlinedButton(
                                onClick = {
                                    FileOps.share(
                                        context,
                                        selectedFiles.map { it.file },
                                    )
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Share")
                            }
                            Button(
                                onClick = { confirmDelete = selectedFiles },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Delete")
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
        ) {
            when {
                scanning -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(16.dp))
                        Text(
                            "Scanning WhatsApp media…",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "$scannedCount files found so far",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(16.dp))
                        OutlinedButton(
                            onClick = { scanToken?.cancelled = true }
                        ) {
                            Text("Cancel scan")
                        }
                    }
                }

                files == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                view == WaView.Dashboard -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor =
                                    MaterialTheme.colorScheme.primaryContainer
                            ),
                        ) {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.CleaningServices,
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp),
                                    tint = MaterialTheme.colorScheme
                                        .onPrimaryContainer,
                                )
                                Spacer(Modifier.size(16.dp))
                                Column {
                                    Text(
                                        if (rootLabels.isEmpty()) {
                                            "WhatsApp not found"
                                        } else {
                                            "WhatsApp data: " +
                                                Format.size(totalSize)
                                        },
                                        style = MaterialTheme.typography
                                            .titleMedium,
                                        color = MaterialTheme.colorScheme
                                            .onPrimaryContainer,
                                    )
                                    Text(
                                        when {
                                            rootLabels.isEmpty() ->
                                                "No WhatsApp or WhatsApp " +
                                                    "Business folder was " +
                                                    "found. Check the All " +
                                                    "Files Access permission " +
                                                    "on Home."
                                            scanCancelled ->
                                                "Scan cancelled — showing " +
                                                    "partial results " +
                                                    "(${allFiles.size} files)."
                                            else ->
                                                "${allFiles.size} files • " +
                                                    rootLabels.joinToString(", ") +
                                                    "\nNothing is deleted " +
                                                    "without your confirmation."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onPrimaryContainer,
                                    )
                                }
                            }
                        }

                        Text(
                            "Categories",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        WaCategory.entries.forEach { category ->
                            val list = allFiles.filter {
                                it.category == category
                            }
                            if (list.isNotEmpty()) {
                                WaEntryCard(
                                    icon = iconForCategory(category),
                                    title = category.label,
                                    subtitle = "${list.size} files • " +
                                        Format.size(list.sumOf { it.size }) +
                                        categoryNote(category),
                                    onClick = {
                                        openView(WaView.Category(category))
                                    },
                                )
                            }
                        }

                        Text(
                            "Tools",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        WaTool.entries.forEach { tool ->
                            val count = when (tool) {
                                WaTool.LARGE ->
                                    WhatsAppCleaner.largeFiles(allFiles).size
                                WaTool.OLD ->
                                    WhatsAppCleaner.oldFiles(allFiles).size
                                WaTool.STATUS -> allFiles.count {
                                    it.category == WaCategory.STATUS_CACHE
                                }
                                WaTool.OLD_CHAT_BACKUPS ->
                                    WhatsAppCleaner
                                        .oldChatBackups(allFiles).size
                                WaTool.DUPLICATES -> -1
                            }
                            WaEntryCard(
                                icon = when (tool) {
                                    WaTool.LARGE -> Icons.Filled.Storage
                                    WaTool.OLD -> Icons.Filled.History
                                    WaTool.DUPLICATES ->
                                        Icons.Filled.ContentCopy
                                    WaTool.STATUS -> Icons.Filled.PermMedia
                                    WaTool.OLD_CHAT_BACKUPS ->
                                        Icons.Filled.Save
                                },
                                title = tool.title,
                                subtitle = tool.subtitle +
                                    if (count >= 0) " • $count files" else "",
                                onClick = { openView(WaView.Tool(tool)) },
                            )
                        }
                        Spacer(Modifier.height(16.dp).navigationBarsPadding())
                    }
                }

                else -> {
                    Column(Modifier.fillMaxSize()) {
                        val description = when (val v = view) {
                            is WaView.Category -> categoryDescription(v.category)
                            is WaView.Tool -> toolDescription(
                                v.tool, allFiles,
                            )
                            WaView.Dashboard -> ""
                        }
                        if (description.isNotEmpty()) {
                            Text(
                                description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = 16.dp, vertical = 8.dp,
                                ),
                            )
                        }
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WaFilter.entries.forEach { option ->
                                FilterChip(
                                    selected = filter == option,
                                    onClick = {
                                        filter = option
                                        AppPrefs.setWhatsAppFilter(
                                            context, option.name
                                        )
                                    },
                                    label = {
                                        Text(
                                            when (option) {
                                                WaFilter.ALL -> "All"
                                                WaFilter.SENT -> "Sent"
                                                WaFilter.RECEIVED -> "Received"
                                            }
                                        )
                                    },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                selected = currentList.map { it.path }.toSet()
                            }) {
                                Icon(
                                    Icons.Filled.SelectAll,
                                    contentDescription = "Select all",
                                )
                            }
                            IconButton(onClick = { selected = emptySet() }) {
                                Icon(
                                    Icons.Filled.Deselect,
                                    contentDescription = "Select none",
                                )
                            }
                        }
                        Text(
                            "${currentList.size} files • " +
                                Format.size(currentList.sumOf { it.size }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(
                                horizontal = 16.dp, vertical = 4.dp,
                            ),
                        )
                        HorizontalDivider()

                        val isDuplicates = view is WaView.Tool &&
                            (view as WaView.Tool).tool == WaTool.DUPLICATES
                        when {
                            isDuplicates && duplicateScanning -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    horizontalAlignment =
                                        Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.size(16.dp))
                                    Text(
                                        "Checking duplicates…",
                                        style = MaterialTheme.typography
                                            .titleMedium,
                                    )
                                    if (duplicateProgress.isNotEmpty()) {
                                        Text(
                                            duplicateProgress,
                                            style = MaterialTheme.typography
                                                .bodyMedium,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.size(16.dp))
                                    OutlinedButton(
                                        onClick = {
                                            duplicateToken?.cancelled = true
                                        }
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }
                            currentList.isEmpty() -> {
                                Box(
                                    Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "Nothing here",
                                        style = MaterialTheme.typography
                                            .titleMedium,
                                    )
                                }
                            }
                            else -> {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        top = 4.dp,
                                        bottom = if (selectedFiles.isNotEmpty()) {
                                            150.dp
                                        } else {
                                            24.dp
                                        },
                                    ),
                                ) {
                                    items(currentList, key = { it.path }) { item ->
                                        WaFileRow(
                                            item = item,
                                            isSelected = item.path in selected,
                                            smallCards = smallCards,
                                            isCurrentTrack =
                                                audioState.currentPath ==
                                                    item.path,
                                            isPlaying = audioState.isPlaying,
                                            onToggle = {
                                                selected =
                                                    if (item.path in selected) {
                                                        selected - item.path
                                                    } else {
                                                        selected + item.path
                                                    }
                                            },
                                            onOpen = {
                                                openWaFile(
                                                    context, item, currentList,
                                                    onOpenFile,
                                                ) { message ->
                                                    scope.launch {
                                                        snackbar
                                                            .showSnackbar(message)
                                                    }
                                                }
                                            },
                                            onOpenWith = {
                                                if (!FileOps.openWith(
                                                        context, item.file
                                                    )
                                                ) {
                                                    scope.launch {
                                                        snackbar.showSnackbar(
                                                            "No app can open " +
                                                                "this file"
                                                        )
                                                    }
                                                }
                                            },
                                            onSave = {
                                                saveSelected(listOf(item))
                                            },
                                            onShare = {
                                                FileOps.share(
                                                    context, listOf(item.file)
                                                )
                                            },
                                            onDelete = {
                                                confirmDelete = listOf(item)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { targets ->
        val size = targets.sumOf { it.size }
        val hasSensitive = targets.any {
            it.category == WaCategory.DATABASES ||
                it.category == WaCategory.APP_DATA_BACKUPS
        }
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = {
                Text(
                    "Move to Recycle Bin?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "${targets.size} file(s), ${Format.size(size)}, will " +
                        "move to the Recycle Bin (auto-cleaned after " +
                        "30 days, restorable until then).\n\n" +
                        "Deleted media will show as missing inside " +
                        "WhatsApp chats. The messages themselves are " +
                        "not deleted." +
                        if (hasSensitive) {
                            "\n\nWarning: this includes Databases / App " +
                                "Data Backups files. Deleting them can " +
                                "break chat restore, stickers, themes " +
                                "or settings. Continue only if you are sure."
                        } else {
                            ""
                        }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    deleteSelected(targets)
                }) {
                    Text(
                        "Move to Recycle Bin",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    progress?.let { current ->
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    "${current.verb}…",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { current.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "${current.current}/${current.total} • " +
                            "${current.percent}%" +
                            if (current.currentName.isNotEmpty()) {
                                "\n${current.currentName}"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {},
        )
    }
}

private fun openWaFile(
    context: android.content.Context,
    item: WaFile,
    siblings: List<WaFile>,
    onOpenFile: (File, List<File>) -> Unit,
    onMessage: (String) -> Unit,
) {
    val kind = FileTypes.kindFromName(item.name)
    when (kind) {
        FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO,
        FileKind.PDF, FileKind.TEXT -> {
            val sameKind = siblings
                .filter { FileTypes.kindFromName(it.name) == kind }
                .map { it.file }
                .ifEmpty { listOf(item.file) }
            onOpenFile(item.file, sameKind)
        }
        else -> {
            // Extensionless WhatsApp blobs etc.: external chooser.
            if (!FileOps.openWith(context, item.file)) {
                onMessage("No app can open this file")
            }
        }
    }
}

private fun categoryNote(category: WaCategory): String = when (category) {
    WaCategory.APP_DATA_BACKUPS ->
        "\nStickers/themes/settings data — not chat backups"
    WaCategory.DATABASES -> "\nChat databases — delete with care"
    else -> ""
}

private fun categoryDescription(category: WaCategory): String =
    when (category) {
        WaCategory.APP_DATA_BACKUPS ->
            "Encrypted extras from WhatsApp's Backups folder: " +
                "stickers, themes/wallpapers and chat settings. " +
                "These are NOT chat backups, and nothing here is " +
                "pre-selected. Deleting them can lose stickers, " +
                "themes or settings."
        WaCategory.DATABASES ->
            "WhatsApp database files, including encrypted chat " +
                "backups (msgstore). Deleting these can break chat " +
                "restore. Delete only if you are sure — use Old " +
                "Chat Backups for the safe cleanup."
        WaCategory.STATUS_CACHE ->
            "Status photos/videos WhatsApp cached on this phone. " +
                "Safe to clean; viewed statuses may need to " +
                "download again."
        WaCategory.SHARED_CACHE ->
            "Shared/download cache blobs (often hash-named, no " +
                "extension). WhatsApp may re-download them if a " +
                "chat still needs them."
        else ->
            "Tap a file to open it. \"Sent\" means you sent it; " +
                "other files were received. Select files to Save " +
                "(copy to Download/SP WhatsApp Saved), Share, or " +
                "Delete to the Recycle Bin."
    }

private fun toolDescription(tool: WaTool, allFiles: List<WaFile>): String =
    when (tool) {
        WaTool.LARGE ->
            "Files bigger than 10 MB, largest first."
        WaTool.OLD ->
            "Files older than 90 days. Check before deleting — " +
                "old family photos also appear here. Databases and " +
                "App Data Backups are not listed here."
        WaTool.DUPLICATES -> {
            val wastedNote = "All but one copy of each group is " +
                "pre-selected. One copy is always kept, even if " +
                "you select all."
            wastedNote
        }
        WaTool.STATUS ->
            "Status photos/videos WhatsApp cached on this phone."
        WaTool.OLD_CHAT_BACKUPS -> {
            val newest = WhatsAppCleaner.newestChatBackup(allFiles)
            if (newest != null) {
                "Your newest chat backup (${newest.name}, " +
                    "${Format.date(newest.modified)}) is kept and " +
                    "not listed. Only older dated msgstore backups " +
                    "are shown and pre-selected."
            } else {
                "No chat backup found."
            }
        }
    }

private fun iconForCategory(category: WaCategory): ImageVector =
    when (category) {
        WaCategory.IMAGES, WaCategory.PROFILE_PHOTOS,
        WaCategory.WALLPAPERS -> Icons.Filled.Image
        WaCategory.VIDEOS -> Icons.Filled.VideoLibrary
        WaCategory.VIDEO_NOTES -> Icons.Filled.PlayCircle
        WaCategory.AUDIO, WaCategory.VOICE_NOTES -> Icons.Filled.MusicNote
        WaCategory.DOCUMENTS -> Icons.Filled.Description
        WaCategory.GIFS, WaCategory.STATUS_CACHE,
        WaCategory.THUMBNAILS -> Icons.Filled.PermMedia
        WaCategory.STICKERS, WaCategory.STICKER_PACKS,
        WaCategory.BACKUP_EXCLUDED_STICKERS -> Icons.Filled.Star
        WaCategory.SHARED_CACHE -> Icons.Filled.ContentCopy
        WaCategory.APP_DATA_BACKUPS -> Icons.Filled.Save
        WaCategory.DATABASES -> Icons.Filled.Storage
        WaCategory.OTHER -> Icons.Filled.InsertDriveFile
    }

@Composable
private fun WaEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaFileRow(
    item: WaFile,
    isSelected: Boolean,
    smallCards: Boolean,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val thumbSize = if (smallCards) 34 else 46
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                }
            )
            .combinedClickable(onClick = onOpen, onLongClick = onToggle)
            .padding(
                horizontal = 16.dp,
                vertical = if (smallCards) 5.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WaThumb(item, thumbSize)
        Spacer(Modifier.size(if (smallCards) 10.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                maxLines = if (smallCards) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                style = if (smallCards) {
                    MaterialTheme.typography.bodyMedium
                } else {
                    MaterialTheme.typography.bodyLarge
                },
            )
            val subtitle = buildString {
                append(Format.size(item.size))
                append(" • ")
                append(Format.date(item.modified))
                append(" • ")
                append(item.folderName)
                if (item.sent) append(" • Sent")
                if (isCurrentTrack) {
                    append(if (isPlaying) " • Playing" else " • Paused")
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
        if (isCurrentTrack) {
            Icon(
                if (isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = if (isPlaying) "Playing" else "Paused",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.size(4.dp))
        }
        Checkbox(checked = isSelected, onCheckedChange = { onToggle() })
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Options")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Open") },
                    leadingIcon = {
                        Icon(Icons.Filled.PlayCircle, contentDescription = null)
                    },
                    onClick = { menu = false; onOpen() },
                )
                DropdownMenuItem(
                    text = { Text("Open with") },
                    leadingIcon = {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null)
                    },
                    onClick = { menu = false; onOpenWith() },
                )
                DropdownMenuItem(
                    text = { Text("Save copy") },
                    leadingIcon = {
                        Icon(Icons.Filled.Save, contentDescription = null)
                    },
                    onClick = { menu = false; onSave() },
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    leadingIcon = {
                        Icon(Icons.Filled.Share, contentDescription = null)
                    },
                    onClick = { menu = false; onShare() },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            "Delete",
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun WaThumb(item: WaFile, sizeDp: Int) {
    val tryThumb = item.category != WaCategory.DATABASES &&
        item.category != WaCategory.APP_DATA_BACKUPS &&
        item.category != WaCategory.DOCUMENTS &&
        item.category != WaCategory.AUDIO &&
        item.category != WaCategory.VOICE_NOTES
    val bitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        item.path,
        item.modified,
    ) {
        value = if (tryThumb) {
            withContext(Dispatchers.IO) { Thumbnails.loadAny(item.file) }
        } else {
            null
        }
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
                imageVector = iconForCategory(item.category),
                contentDescription = null,
                modifier = Modifier.size(if (sizeDp < 40) 20.dp else 28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
