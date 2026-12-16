package com.somdatt.spfilemanager.ui

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.CloudEntry
import com.somdatt.spfilemanager.data.CloudFolder
import com.somdatt.spfilemanager.data.CloudFolders
import com.somdatt.spfilemanager.data.Format
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CloudCrumb(val documentId: String, val name: String)

/**
 * Browse one user-picked cloud folder (v1.3.0 SAF experiment):
 * Google Drive or any other documents provider, through the
 * persistent URI permission granted in the system picker.
 *
 * v1 actions: open (system viewer), download/copy to the phone,
 * rename, delete (always with confirmation — never auto-delete),
 * new folder. Uploading local files is parked for a later version.
 * Provider errors (offline, permission revoked, provider missing)
 * show a message instead of crashing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudFolderScreen(
    folder: CloudFolder,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var stack by remember(folder.uriString) {
        mutableStateOf(
            listOf(
                CloudCrumb(
                    CloudFolders.rootDocumentId(folder.uri),
                    folder.name,
                )
            )
        )
    }
    var entries by remember { mutableStateOf<List<CloudEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<CloudEntry?>(null) }
    var renameTarget by remember { mutableStateOf<CloudEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<CloudEntry?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderText by remember { mutableStateOf("") }
    var busyText by remember { mutableStateOf<String?>(null) }

    val current = stack.last()

    BackHandler(enabled = stack.size > 1) {
        stack = stack.dropLast(1)
    }

    LaunchedEffect(current.documentId, refreshKey) {
        entries = null
        error = null
        try {
            entries = withContext(Dispatchers.IO) {
                CloudFolders.listChildren(
                    context, folder.uri, current.documentId,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            error = "Access to this folder was removed. " +
                "Remove it on Home and add it again to restore access."
        } catch (e: Exception) {
            error = "Could not load this folder. Check your internet " +
                "connection and that the storage app (for example " +
                "Google Drive) is installed and signed in."
        }
    }

    fun openEntry(entry: CloudEntry) {
        if (entry.isDirectory) {
            stack = stack + CloudCrumb(entry.documentId, entry.name)
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    entry.uri,
                    entry.mimeType.ifEmpty { "*/*" },
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            scope.launch {
                snackbar.showSnackbar(
                    "No app found to open this file"
                )
            }
        }
    }

    fun downloadEntry(entry: CloudEntry) {
        if (busyText != null) return
        busyText = "Downloading ${entry.name}…"
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                CloudFolders.downloadToPhone(context, entry) { copied ->
                    mainHandler.post {
                        busyText = "Downloading ${entry.name}… " +
                            Format.size(copied)
                    }
                }
            }
            busyText = null
            snackbar.showSnackbar(
                if (saved != null) {
                    "Saved to Download/SP Cloud Downloads/${saved.name}"
                } else {
                    "Download failed — check connection and try again"
                }
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            current.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (stack.size > 1) {
                            Text(
                                stack.joinToString(" / ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme
                                    .colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (stack.size > 1) {
                            stack = stack.dropLast(1)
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
                    IconButton(onClick = {
                        newFolderText = ""
                        showNewFolder = true
                    }) {
                        Icon(
                            Icons.Filled.CreateNewFolder,
                            contentDescription = "New folder",
                        )
                    }
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
        ) {
            val list = entries
            val loadError = error
            when {
                loadError != null -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Filled.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        loadError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(16.dp))
                    Button(onClick = { refreshKey++ }) {
                        Text("Try again")
                    }
                    Spacer(Modifier.weight(1f))
                }
                list == null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "Loading cloud folder…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme
                                .colorScheme.onSurfaceVariant,
                        )
                    }
                }
                list.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "This folder is empty",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.documentId }) { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { openEntry(entry) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (entry.isDirectory) {
                                    Icons.Filled.Folder
                                } else {
                                    Icons.Filled.InsertDriveFile
                                },
                                contentDescription = null,
                                modifier = Modifier.size(42.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = buildList {
                                    if (entry.isDirectory) {
                                        add("Folder")
                                    } else if (entry.size >= 0) {
                                        add(Format.size(entry.size))
                                    }
                                    if (entry.lastModified > 0) {
                                        add(Format.date(entry.lastModified))
                                    }
                                }.joinToString(" • ")
                                if (subtitle.isNotEmpty()) {
                                    Text(
                                        subtitle,
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme
                                            .colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { menuFor = entry }
                                ) {
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = "More actions",
                                    )
                                }
                                DropdownMenu(
                                    expanded =
                                        menuFor?.documentId ==
                                            entry.documentId,
                                    onDismissRequest = { menuFor = null },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Open") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.OpenInNew,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            menuFor = null
                                            openEntry(entry)
                                        },
                                    )
                                    if (!entry.isDirectory) {
                                        DropdownMenuItem(
                                            text = {
                                                Text("Download to phone")
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Download,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuFor = null
                                                downloadEntry(entry)
                                            },
                                        )
                                    }
                                    if (entry.supportsRename) {
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Edit,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuFor = null
                                                renameText = entry.name
                                                renameTarget = entry
                                            },
                                        )
                                    }
                                    if (entry.supportsDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Delete") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuFor = null
                                                deleteTarget = entry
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

    if (showNewFolder) {
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = {
                Text(
                    "New folder",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                OutlinedTextField(
                    value = newFolderText,
                    onValueChange = { newFolderText = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newFolderText.isNotBlank(),
                    onClick = {
                        val name = newFolderText.trim()
                        showNewFolder = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                CloudFolders.createFolder(
                                    context,
                                    CloudFolders.documentUri(
                                        folder.uri, current.documentId,
                                    ),
                                    name,
                                )
                            }
                            if (ok) {
                                refreshKey++
                            } else {
                                snackbar.showSnackbar(
                                    "Could not create folder — the " +
                                        "provider may not allow it here"
                                )
                            }
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolder = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = {
                Text(
                    "Rename",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("New name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank() &&
                        renameText.trim() != target.name,
                    onClick = {
                        val newName = renameText.trim()
                        renameTarget = null
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                CloudFolders.rename(context, target, newName)
                            }
                            if (ok) {
                                refreshKey++
                            } else {
                                snackbar.showSnackbar(
                                    "Rename failed — the provider " +
                                        "may not allow it"
                                )
                            }
                        }
                    },
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    "Delete from cloud?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "\"${target.name}\" will be deleted from the " +
                        "cloud folder. This cannot be undone here.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            CloudFolders.delete(context, target)
                        }
                        if (ok) {
                            refreshKey++
                            snackbar.showSnackbar("Deleted ${target.name}")
                        } else {
                            snackbar.showSnackbar(
                                "Delete failed — the provider " +
                                    "may not allow it"
                            )
                        }
                    }
                }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    busyText?.let { text ->
        AlertDialog(
            onDismissRequest = { /* Download in progress. */ },
            title = {
                Text(
                    "Please wait",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.size(14.dp))
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {},
        )
    }
}
