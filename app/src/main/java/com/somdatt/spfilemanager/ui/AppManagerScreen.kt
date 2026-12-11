package com.somdatt.spfilemanager.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.AppManager
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.InstalledApp
import com.somdatt.spfilemanager.data.OpProgress
import com.somdatt.spfilemanager.data.Storage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppFilter { ALL, USER, SYSTEM }
private enum class AppSort { NAME, SIZE, UPDATED }

/**
 * App manager (v1.0.5): installed apps with search, User/System
 * filter and sort. Loaded only when this screen opens, off the UI
 * thread; icons load per visible row into a bounded cache.
 * "APK size" is base + splits only — app data/cache would need
 * Usage Access, which the app deliberately does not request.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppFilter.USER) }
    var sort by remember { mutableStateOf(AppSort.NAME) }
    var sortMenu by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var pendingExport by remember {
        mutableStateOf<Pair<String, List<InstalledApp>>?>(null)
    }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<OpProgress?>(null) }
    val progressGeneration = remember { AtomicInteger(0) }
    var uninstallTarget by remember { mutableStateOf<InstalledApp?>(null) }

    val apps by produceState<List<InstalledApp>?>(null, refreshKey) {
        value = null
        value = withContext(Dispatchers.IO) { AppManager.loadApps(context) }
    }

    val uninstallLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshKey++ }

    // JSON export goes through the system file picker, so the user
    // chooses exactly where the apps-list file is saved.
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri == null || pending == null || busy) {
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver
                        .openOutputStream(uri, "wt")
                    if (output == null) {
                        "Apps JSON export failed"
                    } else {
                        output.use {
                            AppManager.exportAppsJson(
                                pending.second, pending.first, it
                            ).message
                        }
                    }
                }
            } catch (e: Exception) {
                "Apps JSON export failed"
            } finally {
                busy = false
            }
            snackbar.showSnackbar(message)
        }
    }

    fun startJsonExport(listName: String, list: List<InstalledApp>) {
        if (busy || list.isEmpty()) return
        pendingExport = listName to list
        val stamp = SimpleDateFormat(
            "yyyyMMdd-HHmmss", Locale.ROOT
        ).format(Date())
        try {
            exportJsonLauncher.launch("sp-apps-list-$stamp.json")
        } catch (e: Exception) {
            pendingExport = null
            scope.launch {
                snackbar.showSnackbar("JSON export could not be started")
            }
        }
    }

    val display = remember(apps, query, filter, sort) {
        val all = apps ?: emptyList()
        val needle = query.trim().lowercase(Locale.ROOT)
        val filtered = all.filter { app ->
            when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystem
                AppFilter.SYSTEM -> app.isSystem
            } && (needle.isEmpty() ||
                app.label.lowercase(Locale.ROOT).contains(needle) ||
                app.packageName.lowercase(Locale.ROOT).contains(needle))
        }
        when (sort) {
            AppSort.NAME -> filtered.sortedBy {
                it.label.lowercase(Locale.ROOT)
            }
            AppSort.SIZE -> filtered.sortedByDescending { it.apkSizeBytes }
            AppSort.UPDATED -> filtered.sortedByDescending {
                it.lastUpdateTime
            }
        }
    }

    fun extract(app: InstalledApp) {
        if (busy) return
        busy = true
        val generation = progressGeneration.incrementAndGet()
        progress = OpProgress("Extracting APK", 0, 1, 0, app.label)
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val downloads = File(Storage.primaryRoot(), "Download")
                    AppManager.extractApk(app, downloads) { update ->
                        mainHandler.post {
                            if (progressGeneration.get() == generation) {
                                progress = update
                            }
                        }
                    }.message
                }
            } catch (e: Exception) {
                "APK extraction failed. Please try again."
            } finally {
                progressGeneration.incrementAndGet()
                progress = null
                busy = false
            }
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
                            Icons.Filled.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Apps",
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
                    Box {
                        IconButton(
                            onClick = { exportMenu = true },
                            enabled = apps != null && !busy,
                        ) {
                            Icon(
                                Icons.Filled.FileDownload,
                                contentDescription =
                                    "Export apps list as JSON",
                            )
                        }
                        DropdownMenu(
                            expanded = exportMenu,
                            onDismissRequest = { exportMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Export current list JSON " +
                                            "(${display.size})"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.FileDownload,
                                        contentDescription = null,
                                    )
                                },
                                enabled = display.isNotEmpty(),
                                onClick = {
                                    exportMenu = false
                                    val listName = when (filter) {
                                        AppFilter.ALL -> "all"
                                        AppFilter.USER -> "user"
                                        AppFilter.SYSTEM -> "system"
                                    } + if (query.isBlank()) {
                                        ""
                                    } else {
                                        "-search"
                                    }
                                    startJsonExport(listName, display)
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Export all apps JSON " +
                                            "(${apps?.size ?: 0})"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Apps,
                                        contentDescription = null,
                                    )
                                },
                                enabled = !apps.isNullOrEmpty(),
                                onClick = {
                                    exportMenu = false
                                    startJsonExport(
                                        "all", apps ?: emptyList()
                                    )
                                },
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(
                                Icons.Filled.Sort,
                                contentDescription = "Sort apps",
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenu,
                            onDismissRequest = { sortMenu = false },
                        ) {
                            val options = listOf(
                                AppSort.NAME to
                                    ("By name" to Icons.Filled.SortByAlpha),
                                AppSort.SIZE to
                                    ("By APK size" to Icons.Filled.DataUsage),
                                AppSort.UPDATED to
                                    ("By updated date" to
                                        Icons.Filled.DateRange),
                            )
                            options.forEach { (field, labelIcon) ->
                                DropdownMenuItem(
                                    text = { Text(labelIcon.first) },
                                    leadingIcon = {
                                        Icon(
                                            labelIcon.second,
                                            contentDescription = null,
                                        )
                                    },
                                    trailingIcon = if (sort == field) {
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
                                        sort = field
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Refresh apps",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search apps…") },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Clear search",
                            )
                        }
                    }
                },
                singleLine = true,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val all = apps
                FilterChip(
                    selected = filter == AppFilter.USER,
                    onClick = { filter = AppFilter.USER },
                    label = {
                        Text(
                            "User" + if (all != null) {
                                " (${all.count { !it.isSystem }})"
                            } else {
                                ""
                            }
                        )
                    },
                )
                Spacer(Modifier.size(8.dp))
                FilterChip(
                    selected = filter == AppFilter.SYSTEM,
                    onClick = { filter = AppFilter.SYSTEM },
                    label = {
                        Text(
                            "System" + if (all != null) {
                                " (${all.count { it.isSystem }})"
                            } else {
                                ""
                            }
                        )
                    },
                )
                Spacer(Modifier.size(8.dp))
                FilterChip(
                    selected = filter == AppFilter.ALL,
                    onClick = { filter = AppFilter.ALL },
                    label = {
                        Text(
                            "All" + if (all != null) {
                                " (${all.size})"
                            } else {
                                ""
                            }
                        )
                    },
                )
            }
            Spacer(Modifier.size(8.dp))
            when {
                apps == null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "Loading apps…",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                display.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "No apps found",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(display, key = { it.packageName }) { app ->
                        AppRow(
                            app = app,
                            busy = busy,
                            onOpen = {
                                if (!AppManager.openApp(context, app)) {
                                    scope.launch {
                                        snackbar.showSnackbar(
                                            "This app cannot be opened " +
                                                "directly"
                                        )
                                    }
                                }
                            },
                            onInfo = {
                                AppManager.openAppInfo(context, app)
                            },
                            onExtract = { extract(app) },
                            onUninstall = { uninstallTarget = app },
                        )
                    }
                }
            }
        }
    }

    progress?.let { current ->
        AlertDialog(
            onDismissRequest = { /* wait for extraction */ },
            title = {
                Text(
                    "${current.verb}… ${current.percent}%",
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

    uninstallTarget?.let { app ->
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = {
                Text(
                    "Uninstall ${app.label}?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "Android will ask you to confirm. " +
                        "The app and its data will be removed.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    uninstallTarget = null
                    try {
                        uninstallLauncher.launch(
                            AppManager.uninstallIntent(app)
                        )
                    } catch (e: Exception) {
                        scope.launch {
                            snackbar.showSnackbar(
                                "Uninstall could not be started"
                            )
                        }
                    }
                }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Uninstall",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { uninstallTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun AppRow(
    app: InstalledApp,
    busy: Boolean,
    onOpen: () -> Unit,
    onInfo: () -> Unit,
    onExtract: () -> Unit,
    onUninstall: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val icon by produceState<android.graphics.Bitmap?>(
        null, app.packageName
    ) {
        value = withContext(Dispatchers.IO) {
            AppManager.iconBitmap(context, app.packageName)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { if (app.isLaunchable) onOpen() else menu = true }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val bitmap = icon
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(46.dp),
            )
        } else {
            Icon(
                Icons.Filled.Android,
                contentDescription = null,
                modifier = Modifier.size(46.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    if (app.versionName.isNotEmpty()) {
                        append("v${app.versionName} • ")
                    }
                    append("APK ${Format.size(app.apkSizeBytes)}")
                    if (app.splitCount > 0) {
                        append(" • ${app.splitCount} split(s)")
                    }
                    if (app.isSystem) append(" • System")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menu = true }, enabled = !busy) {
                Icon(Icons.Filled.MoreVert, contentDescription = "App options")
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
            ) {
                if (app.isLaunchable) {
                    DropdownMenuItem(
                        text = { Text("Open") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.OpenInNew,
                                contentDescription = null,
                            )
                        },
                        onClick = { menu = false; onOpen() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("App info") },
                    leadingIcon = {
                        Icon(Icons.Filled.Info, contentDescription = null)
                    },
                    onClick = { menu = false; onInfo() },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            if (app.splitCount > 0) {
                                "Extract APK (base + splits → .apks)"
                            } else {
                                "Extract APK to Download"
                            }
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.GetApp, contentDescription = null)
                    },
                    onClick = { menu = false; onExtract() },
                )
                if (!app.isSystem) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Uninstall",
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
                        onClick = { menu = false; onUninstall() },
                    )
                }
            }
        }
    }
}
