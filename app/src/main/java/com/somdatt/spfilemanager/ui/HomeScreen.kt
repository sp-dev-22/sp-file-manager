package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.CategoryKind
import com.somdatt.spfilemanager.data.VaultTrigger
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.CategorySummary
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.VolumeInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    volumes: List<VolumeInfo>,
    hasAllFilesAccess: Boolean,
    onRequestAllFiles: () -> Unit,
    onRequestMedia: () -> Unit,
    onOpenVolume: (File) -> Unit,
    onOpenCategory: (CategoryKind) -> Unit,
    onOpenCleaner: () -> Unit,
    onOpenWhatsAppCleaner: () -> Unit = {},
    onOpenPlayerLibrary: () -> Unit,
    showHidden: Boolean = false,
    onShowHiddenChange: (Boolean) -> Unit = {},
    recycleBinEnabled: Boolean = true,
    onRecycleBinChange: (Boolean) -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onVaultTrigger: () -> Unit = {},
    onOpenApps: () -> Unit = {},
    onOpenRecentFavorites: (Boolean) -> Unit = {},
    onOpenDualPane: () -> Unit = {},
) {
    val context = LocalContext.current
    var showAbout by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var vaultTrigger by remember {
        mutableStateOf(AppPrefs.vaultTrigger(context))
    }
    // Secret-trigger tap counters (title triple-tap / storage-bar 5 taps).
    var titleTapCount by remember { mutableStateOf(0) }
    var titleTapAt by remember { mutableStateOf(0L) }
    var storageTapCount by remember { mutableStateOf(0) }
    var storageTapAt by remember { mutableStateOf(0L) }

    fun onTitleTap() {
        if (vaultTrigger != VaultTrigger.TRIPLE_TAP_TITLE) return
        val now = System.currentTimeMillis()
        titleTapCount = if (now - titleTapAt < 800) titleTapCount + 1 else 1
        titleTapAt = now
        if (titleTapCount >= 3) {
            titleTapCount = 0
            onVaultTrigger()
        }
    }

    fun onStorageBarTap() {
        if (vaultTrigger != VaultTrigger.STORAGE_TAPS) return
        val now = System.currentTimeMillis()
        storageTapCount =
            if (now - storageTapAt < 1200) storageTapCount + 1 else 1
        storageTapAt = now
        if (storageTapCount >= 5) {
            storageTapCount = 0
            onVaultTrigger()
        }
    }

    // Category counts/sizes: one cached MediaStore pass on IO, started
    // after the first frame so launch never waits on it. Tiles show a
    // blank line until the numbers arrive.
    val summaries by produceState<List<CategorySummary>>(
        initialValue = emptyList()
    ) {
        delay(250)
        value = withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            Scanner.categorySummaries(context) { job.isActive }
        }
    }

    Scaffold(
        // Consume system-bar insets so content never sits under the
        // Android navigation bar (edge-to-edge is on in MainActivity).
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                // App title — single identifiable spot (the v1.1
                // hidden-vault secret trigger will attach here).
                title = {
                    Text(
                        "SP File Manager",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.combinedClickable(
                            onClick = { onTitleTap() },
                            onLongClick = {
                                if (vaultTrigger ==
                                    VaultTrigger.LONG_PRESS_TITLE
                                ) {
                                    onVaultTrigger()
                                }
                            },
                        ),
                    )
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "Settings",
                        )
                    }
                    IconButton(onClick = { showAbout = true }) {
                        Icon(Icons.Filled.Info, contentDescription = "About / What's New")
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!hasAllFilesAccess) {
                PermissionCard(onRequestAllFiles, onRequestMedia)
            }

            // Storage summary + volume entries
            volumes.forEach { volume ->
                VolumeCard(volume, onStorageBarTap = { onStorageBarTap() }) {
                    onOpenVolume(volume.root)
                }
            }

            Text(
                "Categories",
                style = MaterialTheme.typography.titleMedium,
            )
            val tiles = listOf(
                Triple(CategoryKind.IMAGES, Icons.Filled.Image, "Photos"),
                Triple(CategoryKind.VIDEOS, Icons.Filled.VideoLibrary, "Videos"),
                Triple(CategoryKind.AUDIO, Icons.Filled.MusicNote, "Audio"),
                Triple(CategoryKind.DOCUMENTS, Icons.Filled.Description, "Documents"),
                Triple(CategoryKind.DOWNLOADS, Icons.Filled.Download, "Downloads"),
                Triple(CategoryKind.APK, Icons.Filled.Android, "APK Files"),
            )
            tiles.chunked(2).forEach { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowTiles.forEach { (kind, icon, label) ->
                        val summary = summaries.firstOrNull { it.kind == kind }
                        CategoryTile(
                            icon = icon,
                            label = label,
                            subtitle = if (summary != null &&
                                summary.count > 0
                            ) {
                                "${summary.count} • " +
                                    Format.size(summary.totalBytes)
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f),
                        ) { onOpenCategory(kind) }
                    }
                    if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // SP Player entry: Continue / Favorites / Playlists / Recent
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenPlayerLibrary() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(Modifier.size(16.dp))
                    Column {
                        Text(
                            "SP Player",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme
                                .onSecondaryContainer,
                        )
                        Text(
                            "Continue watching/listening, Favorites, " +
                                "Playlists and Recently Played",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSecondaryContainer,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open SP Player",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            // Cleaner entry
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenCleaner() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.size(16.dp))
                    Column {
                        Text(
                            "Cleaner",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            "Empty folders, duplicate files, large files — " +
                                "nothing is deleted without asking you first",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open Cleaner",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // WhatsApp Cleaner entry (v1.1.0)
            HomeEntryCard(
                icon = Icons.Filled.CleaningServices,
                title = "WhatsApp Cleaner",
                subtitle = "WhatsApp / WhatsApp Business media by " +
                    "category — large, old, duplicate files; Save & " +
                    "Share old photos/videos; delete goes to the " +
                    "Recycle Bin, nothing auto-deletes",
                containerColor = MaterialTheme.colorScheme
                    .secondaryContainer,
                contentColor = MaterialTheme.colorScheme
                    .onSecondaryContainer,
                onClick = onOpenWhatsAppCleaner,
            )

            // Recycle Bin entry
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTrash() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Spacer(Modifier.size(16.dp))
                    Column {
                        Text(
                            "Recycle Bin",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme
                                .onTertiaryContainer,
                        )
                        Text(
                            "Restore deleted items — auto-cleaned " +
                                "after 30 days",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onTertiaryContainer,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open Recycle Bin",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }


            // Apps / App manager entry
            HomeEntryCard(
                icon = Icons.Filled.Apps,
                title = "Apps",
                subtitle = "Installed apps — open, app info, " +
                    "extract APK, uninstall",
                containerColor = MaterialTheme.colorScheme
                    .secondaryContainer,
                contentColor = MaterialTheme.colorScheme
                    .onSecondaryContainer,
                onClick = onOpenApps,
            )

            // Recent files + Favorite folders entry
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HomeEntryCard(
                    icon = Icons.Filled.History,
                    title = "Recent",
                    subtitle = "Recently opened files",
                    containerColor = MaterialTheme.colorScheme
                        .primaryContainer,
                    contentColor = MaterialTheme.colorScheme
                        .onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenRecentFavorites(false) },
                )
                HomeEntryCard(
                    icon = Icons.Filled.Star,
                    title = "Favorites",
                    subtitle = "Starred folders",
                    containerColor = MaterialTheme.colorScheme
                        .tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme
                        .onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenRecentFavorites(true) },
                )
            }

            // Dual-pane entry
            HomeEntryCard(
                icon = Icons.Filled.VerticalSplit,
                title = "Dual pane",
                subtitle = "Two folders at once — copy/move " +
                    "between panes",
                containerColor = MaterialTheme.colorScheme
                    .secondaryContainer,
                contentColor = MaterialTheme.colorScheme
                    .onSecondaryContainer,
                onClick = onOpenDualPane,
            )

            // Extra clearance above the navigation bar.
            Spacer(Modifier.height(16.dp).navigationBarsPadding())
        }
    }

    if (showSettings) {
        var secretWord by remember {
            mutableStateOf(AppPrefs.vaultSecretWord(context))
        }
        var showChangePin by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (showHidden) {
                                Icons.Filled.Visibility
                            } else {
                                Icons.Filled.VisibilityOff
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Show hidden files",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Dot-files and dot-folders in browsing " +
                                    "and search",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = showHidden,
                            onCheckedChange = onShowHiddenChange,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.RestoreFromTrash,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Recycle Bin",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Delete moves items to the bin " +
                                    "(auto-clean after 30 days)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = recycleBinEnabled,
                            onCheckedChange = onRecycleBinChange,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.PermMedia,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Small cards",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Compact rows in file and WhatsApp " +
                                    "lists (saved automatically)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        var smallCards by remember {
                            mutableStateOf(AppPrefs.smallCards(context))
                        }
                        Switch(
                            checked = smallCards,
                            onCheckedChange = {
                                smallCards = it
                                AppPrefs.setSmallCards(context, it)
                            },
                        )
                    }
                    Text(
                        "Vault opening trigger",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    VaultTrigger.entries.forEach { trigger ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vaultTrigger = trigger
                                    AppPrefs.setVaultTrigger(context, trigger)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = vaultTrigger == trigger,
                                onClick = {
                                    vaultTrigger = trigger
                                    AppPrefs.setVaultTrigger(context, trigger)
                                },
                            )
                            Text(
                                trigger.label,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    if (vaultTrigger == VaultTrigger.SECRET_WORD) {
                        OutlinedTextField(
                            value = secretWord,
                            onValueChange = {
                                secretWord = it
                                AppPrefs.setVaultSecretWord(context, it)
                            },
                            singleLine = true,
                            label = { Text("Secret search word") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Type this exact word in file search " +
                                "to open the Vault.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showChangePin = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                if (AppPrefs.hasVaultPin(context)) {
                                    "Change PIN"
                                } else {
                                    "Set PIN"
                                }
                            )
                        }
                        Button(
                            onClick = {
                                showSettings = false
                                onVaultTrigger()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("Open Vault")
                        }
                    }
                    Text(
                        "Vault files are hidden in app-private storage " +
                            "(not encrypted). Fingerprint or PIN " +
                            "unlocks it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Done")
                }
            },
        )
        if (showChangePin) {
            ChangeVaultPinDialog(onDismiss = { showChangePin = false })
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = {
                Text(
                    "SP File Manager v1.1.0",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "What's New in v1.1.0:\n\n" +
                            "• WhatsApp Cleaner inside the app: " +
                            "categories (incl. Video Notes, Sticker " +
                            "Packs, Shared Cache), Large / Old / " +
                            "Duplicate / Status Cache / Old Chat " +
                            "Backups tools, Save & Share WhatsApp " +
                            "data, delete via Recycle Bin\n" +
                            "• App Data Backups are labelled " +
                            "correctly (stickers/themes/settings, " +
                            "not chat backups) and never " +
                            "pre-selected\n" +
                            "• Open With in file menus, saved " +
                            "sort/filter choices, Small Cards " +
                            "compact lists, Currently Playing " +
                            "indicator in lists, thumbnails in " +
                            "WhatsApp lists\n\n" +
                            "SP File Manager is a separate app from SP Launcher, " +
                            "so the launcher stays light and stable.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("OK") }
            },
        )
    }
}


@Composable
private fun HomeEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = contentColor,
            )
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open $title",
                tint = contentColor,
            )
        }
    }
}

@Composable
private fun PermissionCard(
    onRequestAllFiles: () -> Unit,
    onRequestMedia: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Permission needed — All Files Access",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                "To show all your folders and files, Android needs the " +
                    "\"All Files Access\" permission. Without it, some " +
                    "folders will look empty. This permission goes only " +
                    "to this app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(onClick = onRequestAllFiles) {
                Icon(
                    Icons.Filled.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Grant All Files Access")
            }
            OutlinedButton(onClick = onRequestMedia) {
                Icon(
                    Icons.Filled.PermMedia,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Only Photos / Videos / Audio permission")
            }
        }
    }
}

@Composable
private fun VolumeCard(
    volume: VolumeInfo,
    onStorageBarTap: () -> Unit = {},
    onClick: () -> Unit,
) {
    val used = (volume.totalBytes - volume.freeBytes).coerceAtLeast(0)
    val fraction = if (volume.totalBytes > 0) {
        (used.toFloat() / volume.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (volume.isRemovable) Icons.Filled.SdCard
                    else Icons.Filled.PhoneAndroid,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(
                        volume.label,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (volume.totalBytes > 0) {
                            "${Format.size(volume.freeBytes)} free / " +
                                "${Format.size(volume.totalBytes)} total"
                        } else {
                            // Placeholder while storage is calculated
                            // off the UI thread after launch.
                            "Calculating storage…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Filled.Folder,
                    contentDescription = "Open",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (volume.totalBytes > 0) {
                // The storage bar doubles as the optional secret
                // vault trigger (5 taps) when that trigger is chosen.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onStorageBarTap() }
                        .padding(vertical = 6.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "${Format.size(used)} used",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CategoryTile(
    icon: ImageVector,
    label: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.clickable { onClick() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(label, style = MaterialTheme.typography.titleSmall)
            // Fixed-height line so tiles do not jump when counts arrive.
            Text(
                subtitle ?: " ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


/** Set/change the vault PIN (current PIN required when one exists). */
@Composable
private fun ChangeVaultPinDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hasPin = remember { AppPrefs.hasVaultPin(context) }
    var current by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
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
                    if (hasPin) "Change Vault PIN" else "Set Vault PIN",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasPin) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = {
                            current = it.filter { c -> c.isDigit() }.take(6)
                            error = null
                        },
                        singleLine = true,
                        label = { Text("Current PIN") },
                        visualTransformation =
                            androidx.compose.ui.text.input
                                .PasswordVisualTransformation(),
                        keyboardOptions =
                            androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input
                                    .KeyboardType.NumberPassword
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = newPin,
                    onValueChange = {
                        newPin = it.filter { c -> c.isDigit() }.take(6)
                        error = null
                    },
                    singleLine = true,
                    label = { Text("New PIN (4-6 digits)") },
                    visualTransformation =
                        androidx.compose.ui.text.input
                            .PasswordVisualTransformation(),
                    keyboardOptions =
                        androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input
                                .KeyboardType.NumberPassword
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = {
                        confirm = it.filter { c -> c.isDigit() }.take(6)
                        error = null
                    },
                    singleLine = true,
                    label = { Text("Confirm new PIN") },
                    visualTransformation =
                        androidx.compose.ui.text.input
                            .PasswordVisualTransformation(),
                    keyboardOptions =
                        androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input
                                .KeyboardType.NumberPassword
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    hasPin && !AppPrefs.checkVaultPin(context, current) ->
                        error = "Current PIN is wrong"
                    newPin.length < 4 -> error = "PIN must be 4-6 digits"
                    newPin != confirm -> error = "PINs do not match"
                    else -> {
                        AppPrefs.setVaultPin(context, newPin)
                        onDismiss()
                    }
                }
            }) { Text("Save PIN") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
