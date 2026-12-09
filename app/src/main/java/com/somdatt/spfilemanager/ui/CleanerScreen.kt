package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.Cleaner
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.Format
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CleanerTab(val title: String) {
    EMPTY("Empty Folders"),
    DUPLICATES("Duplicates"),
    LARGE("Large Files"),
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
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var tab by remember { mutableStateOf(CleanerTab.EMPTY) }

    var scanning by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    var emptyFolders by remember { mutableStateOf<List<Cleaner.EmptyFolder>?>(null) }
    var emptySelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var duplicateGroups by remember { mutableStateOf<List<Cleaner.DuplicateGroup>?>(null) }
    var duplicateSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var largeFiles by remember { mutableStateOf<List<File>?>(null) }
    var largeSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var confirmDelete by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmText by remember { mutableStateOf("") }

    fun scanEmpty() {
        if (scanning) return
        scanning = true
        scannedCount = 0
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                Cleaner.scanEmptyFolders(roots) { scannedCount = it }
            }
            emptyFolders = result
            emptySelected = emptySet()
            scanning = false
        }
    }

    fun scanDuplicates() {
        if (scanning) return
        scanning = true
        scannedCount = 0
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                Cleaner.scanDuplicates(roots) { scannedCount = it }
            }
            duplicateGroups = result
            // Pehle se select: har group ki pehli copy chhodkar baaki.
            // Delete phir bhi confirm ke baad hi hoga.
            duplicateSelected = result.flatMap { group ->
                group.files.drop(1).map { it.absolutePath }
            }.toSet()
            scanning = false
        }
    }

    fun scanLarge() {
        if (scanning) return
        scanning = true
        scannedCount = 0
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                Cleaner.scanLargeFiles(roots) { scannedCount = it }
            }
            largeFiles = result
            largeSelected = emptySet()
            scanning = false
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

    fun runDelete(block: () -> String, after: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val message = withContext(Dispatchers.IO) { block() }
            busy = false
            snackbar.showSnackbar(message)
            after()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cleaner — Safai") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { scanCurrent() }, enabled = !scanning) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Dobara scan karo")
                    }
                },
            )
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
                        text = { Text(entry.title, maxLines = 1) },
                    )
                }
            }

            if (scanning) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(14.dp))
                        Text("Scan ho raha hai…")
                        if (scannedCount > 0) {
                            Text(
                                "$scannedCount item check hue",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "System/Android folder ko haath nahi lagega",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                return@Column
            }

            when (tab) {
                CleanerTab.EMPTY -> {
                    val list = emptyFolders ?: emptyList()
                    CleanerHeader(
                        summary = if (list.isEmpty()) {
                            "Koi empty folder nahi mila ✓"
                        } else {
                            "${list.size} empty folder mile — ${emptySelected.size} selected"
                        },
                        selectAllLabel = if (emptySelected.size == list.size && list.isNotEmpty()) {
                            "Sab hatao"
                        } else "Sab select karo",
                        onSelectAll = {
                            emptySelected = if (emptySelected.size == list.size) {
                                emptySet()
                            } else {
                                list.map { it.dir.absolutePath }.toSet()
                            }
                        },
                        deleteEnabled = emptySelected.isNotEmpty() && !busy,
                        onDelete = {
                            val targets = list
                                .filter { it.dir.absolutePath in emptySelected }
                                .map { it.dir }
                            confirmText = "${targets.size} empty folder delete karein? " +
                                "Inme koi file nahi hai."
                            confirmDelete = {
                                runDelete(
                                    block = { FileOps.delete(targets).message },
                                    after = { scanEmpty() },
                                )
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.dir.absolutePath +
                                            if (item.subFolderCount > 0) {
                                                "  (+${item.subFolderCount} khaali sub-folder)"
                                            } else "",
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
                            "Koi duplicate file nahi mili ✓"
                        } else {
                            "${groups.size} duplicate group • " +
                                "${duplicateSelected.size} copy selected • " +
                                "${Format.size(selectedSize)} jagah khaali hogi"
                        },
                        selectAllLabel = "Reset selection",
                        onSelectAll = {
                            duplicateSelected = groups.flatMap { group ->
                                group.files.drop(1).map { it.absolutePath }
                            }.toSet()
                        },
                        deleteEnabled = duplicateSelected.isNotEmpty() && !busy,
                        onDelete = {
                            val selected = duplicateSelected
                            confirmText = "${selected.size} duplicate copy delete karein? " +
                                "${Format.size(selectedSize)} jagah khaali hogi. " +
                                "Har group ki kam se kam 1 copy hamesha rakhi jayegi."
                            confirmDelete = {
                                runDelete(
                                    block = {
                                        Cleaner.deleteDuplicates(groups, selected).message
                                    },
                                    after = { scanDuplicates() },
                                )
                            }
                        },
                    )
                    Text(
                        "Har group me 1 copy \"rakhi jayegi\" wali hai — " +
                            "use select nahi kar sakte, taaki file kabhi poori na ude.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        groups.forEach { group ->
                            item(key = "header-${group.hash}") {
                                Text(
                                    "${group.files.first().name}  •  " +
                                        "${Format.size(group.sizeBytes)} × ${group.files.size} copy  •  " +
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
                                                    // UI guard: group ki saari copy
                                                    // kabhi select nahi hongi.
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
                                                "Ye copy rakhi jayegi ✓",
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
                            "10 MB se badi koi file nahi mili ✓"
                        } else {
                            "${list.size} badi file (10 MB+) • " +
                                "${largeSelected.size} selected • " +
                                Format.size(selectedSize)
                        },
                        selectAllLabel = if (largeSelected.size == list.size && list.isNotEmpty()) {
                            "Sab hatao"
                        } else "Sab select karo",
                        onSelectAll = {
                            largeSelected = if (largeSelected.size == list.size) {
                                emptySet()
                            } else {
                                list.map { it.absolutePath }.toSet()
                            }
                        },
                        deleteEnabled = largeSelected.isNotEmpty() && !busy,
                        onDelete = {
                            val targets = list.filter {
                                it.absolutePath in largeSelected
                            }
                            confirmText = "${targets.size} badi file delete karein? " +
                                "${Format.size(selectedSize)} jagah khaali hogi. " +
                                "Ye wapas nahi aayengi."
                            confirmDelete = {
                                runDelete(
                                    block = { FileOps.delete(targets).message },
                                    after = { scanLarge() },
                                )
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
            title = { Text("Pakka delete karein?") },
            text = { Text(confirmText) },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = null
                    action()
                }) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Delete karo")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun CleanerHeader(
    summary: String,
    selectAllLabel: String,
    onSelectAll: () -> Unit,
    deleteEnabled: Boolean,
    onDelete: () -> Unit,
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
        Spacer(Modifier.size(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSelectAll) { Text(selectAllLabel) }
            Spacer(Modifier.weight(1f))
            Button(onClick = onDelete, enabled = deleteEnabled) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("Selected delete karo")
            }
        }
    }
}
