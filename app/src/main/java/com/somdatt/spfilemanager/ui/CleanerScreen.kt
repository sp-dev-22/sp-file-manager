package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.somdatt.spfilemanager.data.Cleaner
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.ScanCancelToken
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.SystemAlerts
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CleanerTab(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    EMPTY("Empty Folders", Icons.Filled.FolderOff),
    DUPLICATES("Duplicates", Icons.Filled.ContentCopy),
    LARGE("Large Files", Icons.Filled.Storage),
}

/**
 * Cleaner session state (v1.2.0 bug fix, same as WhatsApp Cleaner):
 * scan results and selections live outside the composition, so
 * opening a file or going Home and coming back does NOT rescan.
 * A rescan happens only from the explicit refresh button or when a
 * tab was never scanned. Delete updates the lists in place.
 */
private object CleanerSession {
    val tab = mutableStateOf(CleanerTab.EMPTY)
    val partialScan = mutableStateOf(false)
    val emptyFolders =
        mutableStateOf<List<Cleaner.EmptyFolder>?>(null)
    val emptySelected = mutableStateOf<Set<String>>(emptySet())
    val duplicateGroups =
        mutableStateOf<List<Cleaner.DuplicateGroup>?>(null)
    val duplicateSelected = mutableStateOf<Set<String>>(emptySet())
    val largeFiles = mutableStateOf<List<File>?>(null)
    val largeSelected = mutableStateOf<Set<String>>(emptySet())
}

/**
 * Safe cleaner: scan -> list -> select -> confirm -> delete.
 * Nothing here auto-deletes, and duplicate deletion keeps one copy always
 * (enforced in Cleaner.deleteDuplicates as well as in this UI).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanerScreen(
    roots: List<File>,
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var tab by CleanerSession.tab

    var scanning by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var partialScan by CleanerSession.partialScan
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var scanToken by remember { mutableStateOf<ScanCancelToken?>(null) }

    // Leaving the Cleaner stops any running scan for real: the scan
    // functions poll shouldContinue, tied to the token. The Cancel
    // button sets the token instead of cancelling the job —
    // cancelling the job discarded the partial result and left the
    // UI stuck on "Scanning…" (v1.3.0 fix).
    DisposableEffect(Unit) {
        onDispose {
            scanToken?.cancelled = true
            scanJob?.cancel()
        }
    }

    fun newScanToken(): ScanCancelToken {
        scanToken?.cancelled = true
        val token = ScanCancelToken()
        scanToken = token
        return token
    }
    var busy by remember { mutableStateOf(false) }
    var deleteProgress by remember { mutableStateOf<OpProgress?>(null) }
    val progressGeneration = remember { AtomicInteger(0) }

    var emptyFolders by CleanerSession.emptyFolders
    var emptySelected by CleanerSession.emptySelected

    var duplicateGroups by CleanerSession.duplicateGroups
    var duplicateSelected by CleanerSession.duplicateSelected

    var largeFiles by CleanerSession.largeFiles
    var largeSelected by CleanerSession.largeSelected

    var confirmDelete by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmText by remember { mutableStateOf("") }

    fun scanEmpty() {
        val token = newScanToken()
        scanning = true
        scannedCount = 0
        scanJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                Cleaner.scanEmptyFoldersOutcome(
                    roots,
                    shouldContinue = { !token.cancelled },
                ) { scannedCount = it }
            }
            if (scanToken === token) {
                emptyFolders = outcome.items
                partialScan = outcome.partial
                emptySelected = emptySet()
                scanning = false
            }
        }
    }

    fun scanDuplicates() {
        val token = newScanToken()
        scanning = true
        scannedCount = 0
        scanJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                Cleaner.scanDuplicatesOutcome(
                    roots,
                    shouldContinue = { !token.cancelled },
                ) { scannedCount = it }
            }
            if (scanToken === token) {
                duplicateGroups = outcome.items
                partialScan = outcome.partial
                // Pre-selected: every copy except the first in each group.
                // Deletion still happens only after confirmation.
                duplicateSelected = outcome.items.flatMap { group ->
                    group.files.drop(1).map { it.absolutePath }
                }.toSet()
                scanning = false
                val waste = outcome.items.sumOf { it.wastedBytes }
                withContext(Dispatchers.IO) {
                    SystemAlerts.afterCleanerScan(context, 0L, waste)
                }
            }
        }
    }

    fun scanLarge() {
        val token = newScanToken()
        scanning = true
        scannedCount = 0
        scanJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                Cleaner.scanLargeFilesOutcome(
                    roots,
                    shouldContinue = { !token.cancelled },
                ) { scannedCount = it }
            }
            if (scanToken === token) {
                largeFiles = outcome.items
                partialScan = outcome.partial
                largeSelected = emptySet()
                scanning = false
                val total = outcome.items.sumOf {
                    try { it.length() } catch (e: Exception) { 0L }
                }
                withContext(Dispatchers.IO) {
                    SystemAlerts.afterCleanerScan(context, total, 0L)
                }
            }
        }
    }

    fun scanCurrent() {
        when (tab) {
            CleanerTab.EMPTY -> scanEmpty()
            CleanerTab.DUPLICATES -> scanDuplicates()
            CleanerTab.LARGE -> scanLarge()
        }
    }

    LaunchedEffect(tab) {
        val alreadyScanned = when (tab) {
            CleanerTab.EMPTY -> emptyFolders != null
            CleanerTab.DUPLICATES -> duplicateGroups != null
            CleanerTab.LARGE -> largeFiles != null
        }
        if (!alreadyScanned) scanCurrent()
    }

    fun runDelete(
        block: ((OpProgress) -> Unit) -> String,
        after: () -> Unit,
    ) {
        if (busy) return
        busy = true
        val generation = progressGeneration.incrementAndGet()
        deleteProgress = OpProgress("Deleting", 0, 0, 0, "")
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    block { progress ->
                        // Progress arrives on the IO thread. Ignore any
                        // callback that arrives after this delete finished;
                        // otherwise it can reopen the popup.
                        if (progressGeneration.get() != generation) {
                            return@block
                        }
                        val previous = deleteProgress ?: return@block
                        if (previous.current != progress.current ||
                            previous.percent != progress.percent ||
                            previous.currentName != progress.currentName
                        ) {
                            deleteProgress = progress
                        }
                    }
                }
            } catch (e: Exception) {
                "Delete failed. Please try again."
            } finally {
                progressGeneration.incrementAndGet()
                deleteProgress = null
                busy = false
            }
            Scanner.invalidateCaches()
            snackbar.showSnackbar(message)
            after()
        }
    }

    fun requestDeleteEmpty() {
        val list = emptyFolders ?: return
        val targets = list
            .filter { it.dir.absolutePath in emptySelected }
            .map { it.dir }
        if (targets.isEmpty()) return
        confirmText = "Delete ${targets.size} empty folders? " +
            "They contain no files."
        confirmDelete = {
            val deletedPaths = targets.map { it.absolutePath }.toSet()
            runDelete(
                block = { onProgress ->
                    FileOps.delete(targets, onProgress).message
                },
                after = {
                    // Update in place — no rescan after delete.
                    emptyFolders = (emptyFolders ?: emptyList())
                        .filter { it.dir.absolutePath !in deletedPaths }
                    emptySelected = emptySet()
                },
            )
        }
    }

    fun requestDeleteDuplicates() {
        val groups = duplicateGroups ?: return
        val selected = duplicateSelected
        if (selected.isEmpty()) return
        val selectedSize = groups.sumOf { group ->
            group.files.count { it.absolutePath in selected } * group.sizeBytes
        }
        confirmText = "Delete ${selected.size} duplicate copies? " +
            "${Format.size(selectedSize)} will be freed. " +
            "At least 1 copy in every group will always be kept."
        confirmDelete = {
            runDelete(
                block = { onProgress ->
                    Cleaner.deleteDuplicates(groups, selected, onProgress).message
                },
                after = {
                    duplicateGroups = (duplicateGroups ?: emptyList())
                        .map { group ->
                            group.copy(
                                files = group.files.filter {
                                    it.absolutePath !in selected
                                }
                            )
                        }
                        .filter { it.files.size > 1 }
                    duplicateSelected = emptySet()
                },
            )
        }
    }

    fun requestDeleteLarge() {
        val list = largeFiles ?: return
        val targets = list.filter { it.absolutePath in largeSelected }
        if (targets.isEmpty()) return
        val selectedSize = targets.sumOf { it.length() }
        confirmText = "Delete ${targets.size} large files? " +
            "${Format.size(selectedSize)} will be freed. " +
            "This cannot be undone."
        confirmDelete = {
            val deletedPaths = targets.map { it.absolutePath }.toSet()
            runDelete(
                block = { onProgress ->
                    FileOps.delete(targets, onProgress).message
                },
                after = {
                    largeFiles = (largeFiles ?: emptyList())
                        .filter { it.absolutePath !in deletedPaths }
                    largeSelected = emptySet()
                },
            )
        }
    }

    fun requestDeleteCurrent() {
        when (tab) {
            CleanerTab.EMPTY -> requestDeleteEmpty()
            CleanerTab.DUPLICATES -> requestDeleteDuplicates()
            CleanerTab.LARGE -> requestDeleteLarge()
        }
    }

    val selectedCount = when (tab) {
        CleanerTab.EMPTY -> emptySelected.size
        CleanerTab.DUPLICATES -> duplicateSelected.size
        CleanerTab.LARGE -> largeSelected.size
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Cleaner",
                        style = MaterialTheme.typography.titleLarge,
                    )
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
                    IconButton(
                        onClick = { scanCurrent() },
                        enabled = !scanning && !busy,
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Scan again")
                    }
                },
            )
        },
        bottomBar = {
            if (!scanning) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (selectedCount == 0) {
                                "Nothing selected"
                            } else {
                                "$selectedCount selected"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        FilledIconButton(
                            onClick = { requestDeleteCurrent() },
                            enabled = selectedCount > 0 && !busy,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor =
                                    MaterialTheme.colorScheme.error,
                                contentColor =
                                    MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete selected",
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = tab.ordinal) {
                CleanerTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        icon = {
                            Icon(entry.icon, contentDescription = null)
                        },
                        text = {
                            Text(
                                entry.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            if (!scanning && partialScan) {
                Text(
                    "Partial results — the scan stopped before " +
                        "finishing (cancelled, or storage is very " +
                        "large and it hit its safety limit).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            if (scanning) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(14.dp))
                        Text(
                            "Scanning…",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (scannedCount > 0) {
                            Text(
                                "$scannedCount items checked",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "System and Android folders are never touched",
                            style = MaterialTheme.typography.bodySmall,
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
                return@Column
            }

            when (tab) {
                CleanerTab.EMPTY -> {
                    val list = emptyFolders ?: emptyList()
                    CleanerHeader(
                        summary = if (list.isEmpty()) {
                            "No empty folders found ✓"
                        } else {
                            "${list.size} empty folders found — " +
                                "${emptySelected.size} selected"
                        },
                        selectAllLabel = if (
                            emptySelected.size == list.size && list.isNotEmpty()
                        ) {
                            "Clear selection"
                        } else {
                            "Select all"
                        },
                        onSelectAll = {
                            emptySelected = if (emptySelected.size == list.size) {
                                emptySet()
                            } else {
                                list.map { it.dir.absolutePath }.toSet()
                            }
                        },
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.dir.absolutePath }) { item ->
                            val path = item.dir.absolutePath
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        emptySelected = if (path in emptySelected) {
                                            emptySelected - path
                                        } else {
                                            emptySelected + path
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.dir.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.dir.absolutePath +
                                            if (item.subFolderCount > 0) {
                                                "  (+${item.subFolderCount} " +
                                                    "empty sub-folders)"
                                            } else {
                                                ""
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Checkbox(
                                    checked = path in emptySelected,
                                    onCheckedChange = {
                                        emptySelected = if (path in emptySelected) {
                                            emptySelected - path
                                        } else {
                                            emptySelected + path
                                        }
                                    },
                                )
                            }
                            HorizontalDivider(Modifier.padding(start = 52.dp))
                        }
                    }
                }

                CleanerTab.DUPLICATES -> {
                    val groups = duplicateGroups ?: emptyList()
                    val selectedSize = groups.sumOf { group ->
                        group.files.count { it.absolutePath in duplicateSelected } *
                            group.sizeBytes
                    }
                    CleanerHeader(
                        summary = if (groups.isEmpty()) {
                            "No duplicate files found ✓"
                        } else {
                            "${groups.size} duplicate groups • " +
                                "${duplicateSelected.size} copies selected • " +
                                "${Format.size(selectedSize)} will be freed"
                        },
                        selectAllLabel = "Reset selection",
                        onSelectAll = {
                            duplicateSelected = groups.flatMap { group ->
                                group.files.drop(1).map { it.absolutePath }
                            }.toSet()
                        },
                    )
                    Text(
                        "One copy in every group is marked \"will be kept\" and " +
                            "cannot be selected, so a file can never be " +
                            "deleted completely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        groups.forEach { group ->
                            item(key = "header-${group.hash}") {
                                Text(
                                    "${group.files.first().name}  •  " +
                                        "${Format.size(group.sizeBytes)} × " +
                                        "${group.files.size} copies  •  " +
                                        "${Format.size(group.wastedBytes)} extra",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            items(group.files, key = { it.absolutePath }) { file ->
                                val path = file.absolutePath
                                val isKeptCopy = group.files.first().absolutePath == path
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isKeptCopy) {
                                            duplicateSelected =
                                                if (path in duplicateSelected) {
                                                    duplicateSelected - path
                                                } else {
                                                    // UI guard: never select every
                                                    // copy in a group.
                                                    val selectedInGroup = group.files.count {
                                                        it.absolutePath in duplicateSelected
                                                    }
                                                    if (selectedInGroup >= group.files.size - 1) {
                                                        duplicateSelected
                                                    } else {
                                                        duplicateSelected + path
                                                    }
                                                }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FileThumb(file, sizeDp = 40)
                                    Spacer(Modifier.size(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            file.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            file.absolutePath,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isKeptCopy) {
                                            Text(
                                                "This copy will be kept ✓",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    Checkbox(
                                        checked = path in duplicateSelected,
                                        enabled = !isKeptCopy,
                                        onCheckedChange = { checked ->
                                            duplicateSelected = if (checked) {
                                                duplicateSelected + path
                                            } else {
                                                duplicateSelected - path
                                            }
                                        },
                                    )
                                }
                                HorizontalDivider(Modifier.padding(start = 68.dp))
                            }
                        }
                    }
                }

                CleanerTab.LARGE -> {
                    val list = largeFiles ?: emptyList()
                    val selectedSize = list
                        .filter { it.absolutePath in largeSelected }
                        .sumOf { it.length() }
                    CleanerHeader(
                        summary = if (list.isEmpty()) {
                            "No files larger than 10 MB found ✓"
                        } else {
                            "${list.size} large files (10 MB+) • " +
                                "${largeSelected.size} selected • " +
                                Format.size(selectedSize)
                        },
                        selectAllLabel = if (
                            largeSelected.size == list.size && list.isNotEmpty()
                        ) {
                            "Clear selection"
                        } else {
                            "Select all"
                        },
                        onSelectAll = {
                            largeSelected = if (largeSelected.size == list.size) {
                                emptySet()
                            } else {
                                list.map { it.absolutePath }.toSet()
                            }
                        },
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.absolutePath }) { file ->
                            val path = file.absolutePath
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFile(file, list) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FileThumb(file, sizeDp = 44)
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        file.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${Format.size(file.length())} • " +
                                            file.absolutePath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Checkbox(
                                    checked = path in largeSelected,
                                    onCheckedChange = { checked ->
                                        largeSelected = if (checked) {
                                            largeSelected + path
                                        } else {
                                            largeSelected - path
                                        }
                                    },
                                )
                            }
                            HorizontalDivider(Modifier.padding(start = 72.dp))
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = {
                Text(
                    "Delete permanently?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                // Cleaner deletes permanently (not via Recycle Bin)
                // so the freed-space promise is real.
                Text(
                    confirmText +
                        "\n\nCleaner deletes permanently — items " +
                        "do not go to the Recycle Bin.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = null
                    action()
                }) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Delete", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (busy) {
        val progress = deleteProgress
        AlertDialog(
            // Non-dismissable while deletion is running.
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
            title = {
                Text(
                    "Deleting…",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (progress != null && progress.total > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (progress.percent.coerceIn(0, 100)) / 100f
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "${progress.verb}… ${progress.current}/${progress.total} " +
                                "| ${progress.percent}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "Deleting…",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!progress?.currentName.isNullOrEmpty()) {
                        Text(
                            progress?.currentName ?: "",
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
}

@Composable
private fun CleanerHeader(
    summary: String,
    selectAllLabel: String,
    onSelectAll: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.CleaningServices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onSelectAll) {
                Icon(
                    when (selectAllLabel) {
                        "Clear selection" -> Icons.Filled.Deselect
                        "Reset selection" -> Icons.Filled.RestartAlt
                        else -> Icons.Filled.SelectAll
                    },
                    contentDescription = selectAllLabel,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                selectAllLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
