package com.somdatt.spfilemanager.ui

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.Trash
import com.somdatt.spfilemanager.data.TrashItem
import com.somdatt.spfilemanager.data.Vault
import com.somdatt.spfilemanager.data.VaultItem
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Recycle Bin
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    roots: List<File>,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var refreshKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<TrashItem?>(null) }

    // Listing also auto-cleans items older than 30 days (in Trash.list).
    val items by produceState<List<TrashItem>?>(null, refreshKey, roots) {
        value = withContext(Dispatchers.IO) { Trash.list(roots) }
    }

    fun runOp(block: () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            val message = withContext(Dispatchers.IO) { block() }
            busy = false
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Recycle Bin",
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
                        onClick = { confirmEmpty = true },
                        enabled = !items.isNullOrEmpty() && !busy,
                    ) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = "Empty Recycle Bin",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
    ) { padding ->
        val list = items
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            when {
                list == null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                list.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.RestoreFromTrash,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "Recycle Bin is empty",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Deleted items stay here for 30 days, " +
                                "then they are removed automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.RestoreFromTrash,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "${list.size} item(s) • " +
                                Format.size(Trash.totalSize(list)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (busy) {
                            Spacer(Modifier.size(12.dp))
                            CircularProgressIndicator(Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.id }) { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (item.isDirectory) {
                                    Icon(
                                        Icons.Filled.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(44.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    FileThumb(item.payload, sizeDp = 44)
                                }
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${Format.size(item.sizeBytes)} • " +
                                            "Deleted ${Format.date(item.deletedAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    Text(
                                        item.originalPath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        runOp { Trash.restore(item).message }
                                    },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        Icons.Filled.RestoreFromTrash,
                                        contentDescription = "Restore",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = item },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteForever,
                                        contentDescription = "Delete forever",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = {
                Text(
                    "Empty Recycle Bin?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "Everything in the Recycle Bin will be deleted " +
                        "permanently. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmpty = false
                    runOp { Trash.emptyBin(roots).message }
                }) {
                    Icon(
                        Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Empty bin",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) {
                    Text("Cancel")
                }
            },
        )
    }
    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    "Delete forever?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "\"${item.name}\" will be deleted permanently. " +
                        "This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    runOp {
                        if (Trash.deleteForever(item)) {
                            "Deleted forever ✓"
                        } else {
                            "Delete failed"
                        }
                    }
                }) {
                    Icon(
                        Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Delete forever",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Hidden vault (hide-only, app-private storage)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var refreshKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<VaultItem?>(null) }
    var confirmExport by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    val progressGeneration = remember { AtomicInteger(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // Backup export/import go through the system file picker, so the
    // backup can live anywhere (Download, SD card, another app).
    // This screen is only reachable after fingerprint/PIN unlock,
    // so export/import are unlock-gated by construction.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        val generation = progressGeneration.incrementAndGet()
        progress = OpProgress("Exporting Vault backup", 0, 0, 0, "")
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver
                        .openOutputStream(uri, "wt")
                    if (output == null) {
                        "Vault backup export failed"
                    } else {
                        output.use {
                            Vault.exportBackup(context, it) { update ->
                                mainHandler.post {
                                    if (progressGeneration.get() ==
                                        generation
                                    ) {
                                        progress = update
                                    }
                                }
                            }.message
                        }
                    }
                }
            } catch (e: Exception) {
                "Vault backup export failed"
            } finally {
                progressGeneration.incrementAndGet()
                progress = null
                busy = false
            }
            snackbar.showSnackbar(message)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        val generation = progressGeneration.incrementAndGet()
        progress = OpProgress("Importing Vault backup", 0, 0, 0, "")
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver
                        .openInputStream(uri)
                    if (input == null) {
                        "Vault backup import failed"
                    } else {
                        input.use {
                            Vault.importBackup(context, it) { update ->
                                mainHandler.post {
                                    if (progressGeneration.get() ==
                                        generation
                                    ) {
                                        progress = update
                                    }
                                }
                            }.message
                        }
                    }
                }
            } catch (e: Exception) {
                "Vault backup import failed"
            } finally {
                progressGeneration.incrementAndGet()
                progress = null
                busy = false
            }
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    val items by produceState<List<VaultItem>?>(null, refreshKey) {
        value = withContext(Dispatchers.IO) { Vault.list(context) }
    }

    fun runOp(block: () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            val message = withContext(Dispatchers.IO) { block() }
            busy = false
            refreshKey++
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
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Vault",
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
                    IconButton(
                        onClick = { confirmExport = true },
                        enabled = !busy && !items.isNullOrEmpty(),
                    ) {
                        Icon(
                            Icons.Filled.FileUpload,
                            contentDescription = "Export Vault backup",
                        )
                    }
                    IconButton(
                        onClick = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/octet-stream",
                                )
                            )
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Filled.FileDownload,
                            contentDescription = "Import Vault backup",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
    ) { padding ->
        val list = items
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            when {
                list == null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                list.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "Vault is empty",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Use \"Move to Vault\" from a file's menu " +
                                "to hide it here, or import a Vault " +
                                "backup with the download icon above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${list.size} item(s) • " +
                                Format.size(Vault.totalSize(list)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (busy) {
                            Spacer(Modifier.size(12.dp))
                            CircularProgressIndicator(Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.id }) { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !item.isDirectory) {
                                        val siblings = list
                                            .filter { !it.isDirectory }
                                            .map { it.payload }
                                        onOpenFile(item.payload, siblings)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (item.isDirectory) {
                                    Icon(
                                        Icons.Filled.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(44.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    FileThumb(item.payload, sizeDp = 44)
                                }
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${Format.size(item.sizeBytes)} • " +
                                            "Hidden ${Format.date(item.addedAt)}" +
                                            if (item.isDirectory) {
                                                " • Folder (move out to browse)"
                                            } else {
                                                ""
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    Text(
                                        item.originalPath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        runOp { Vault.moveOut(item).message }
                                    },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        Icons.Filled.LockOpen,
                                        contentDescription = "Move out of Vault",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = item },
                                    enabled = !busy,
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete forever",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    "Delete forever?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "\"${item.name}\" will be deleted permanently " +
                        "from the Vault. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    runOp {
                        if (Vault.deleteForever(item)) {
                            "Deleted forever ✓"
                        } else {
                            "Delete failed"
                        }
                    }
                }) {
                    Icon(
                        Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Delete forever",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.FileUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        "Export Vault backup?",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Text(
                    "All Vault items will be saved into one backup " +
                        "file, so they survive uninstalling or " +
                        "updating the app. Import it back from this " +
                        "screen after reinstalling.\n\n" +
                        "⚠️ The backup is NOT encrypted (the Vault " +
                        "is hide-only). Anyone who gets the backup " +
                        "file can open it — store it somewhere safe.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExport = false
                    exportLauncher.launch("sp-vault-backup.zip")
                }) {
                    Icon(
                        Icons.Filled.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Export backup")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    progress?.let { current ->
        AlertDialog(
            onDismissRequest = { /* wait for backup operation */ },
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
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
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

// ---------------------------------------------------------------------------
// Vault unlock: fingerprint (framework BiometricPrompt) + PIN fallback.
// First use sets the PIN. No androidx.biometric dependency needed.
// ---------------------------------------------------------------------------

@android.annotation.SuppressLint("NewApi")
private fun biometricAvailable(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    return try {
        val manager = context.getSystemService(BiometricManager::class.java)
            ?: return false
        manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
    } catch (e: Exception) {
        false
    }
}

@Composable
fun VaultAuthDialog(
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val hasPin = remember { AppPrefs.hasVaultPin(context) }
    val canBiometric = remember { biometricAvailable(context) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var biometricTried by remember { mutableStateOf(false) }

    @android.annotation.SuppressLint("NewApi")
    fun launchBiometric() {
        if (Build.VERSION.SDK_INT < 29) return
        try {
            val prompt = BiometricPrompt.Builder(context)
                .setTitle("Unlock Vault")
                .setSubtitle("Use your fingerprint")
                .setNegativeButton(
                    "Use PIN",
                    context.mainExecutor,
                ) { _, _ -> /* fall through to PIN field */ }
                .build()
            prompt.authenticate(
                CancellationSignal(),
                context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult?,
                    ) {
                        onUnlocked()
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence?,
                    ) {
                        // PIN field stays available as fallback.
                    }
                },
            )
        } catch (e: Exception) {
            error = "Fingerprint unavailable — enter PIN"
        }
    }

    LaunchedEffect(Unit) {
        if (hasPin && canBiometric && !biometricTried) {
            biometricTried = true
            launchBiometric()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(10.dp))
                Text(
                    if (hasPin) "Unlock Vault" else "Set Vault PIN",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (hasPin) {
                        if (canBiometric) {
                            "Use your fingerprint, or enter your PIN."
                        } else {
                            "Enter your PIN."
                        }
                    } else {
                        "First time: choose a 4–6 digit PIN. " +
                            "Fingerprint unlock also works after this. " +
                            "Remember the PIN — there is no recovery."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter { c -> c.isDigit() }.take(6)
                        error = null
                    },
                    singleLine = true,
                    label = { Text(if (hasPin) "PIN" else "New PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!hasPin) {
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = {
                            confirmPin = it.filter { c -> c.isDigit() }.take(6)
                            error = null
                        },
                        singleLine = true,
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (hasPin && canBiometric) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        IconButton(onClick = { launchBiometric() }) {
                            Icon(
                                Icons.Filled.Fingerprint,
                                contentDescription = "Unlock with fingerprint",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (hasPin) {
                    if (AppPrefs.checkVaultPin(context, pin)) {
                        onUnlocked()
                    } else {
                        error = "Wrong PIN"
                        pin = ""
                    }
                } else {
                    when {
                        pin.length < 4 ->
                            error = "PIN must be 4–6 digits"
                        pin != confirmPin ->
                            error = "PINs do not match"
                        else -> {
                            AppPrefs.setVaultPin(context, pin)
                            onUnlocked()
                        }
                    }
                }
            }) {
                Icon(
                    Icons.Filled.LockOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(if (hasPin) "Unlock" else "Set PIN and open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
