package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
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
import com.somdatt.spfilemanager.data.CategoryKind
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    volumes: List<VolumeInfo>,
    hasAllFilesAccess: Boolean,
    onRequestAllFiles: () -> Unit,
    onRequestMedia: () -> Unit,
    onOpenVolume: (File) -> Unit,
    onOpenCategory: (CategoryKind) -> Unit,
    onOpenCleaner: () -> Unit,
    onOpenPlayerLibrary: () -> Unit,
) {
    val context = LocalContext.current
    var showAbout by remember { mutableStateOf(false) }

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
                    )
                },
                actions = {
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
                VolumeCard(volume) { onOpenVolume(volume.root) }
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
                }
            }

            // Extra clearance above the navigation bar.
            Spacer(Modifier.height(16.dp).navigationBarsPadding())
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = {
                Text(
                    "SP File Manager v1.0.2",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "What's New in v1.0.2 — SP Player:\n\n" +
                            "• Resume playback + Continue Watching/" +
                            "Listening (Home → SP Player)\n" +
                            "• Video playlist: next/previous, auto-play " +
                            "next, Play Next / Add to Queue\n" +
                            "• Repeat (Off/All/One) and Shuffle for " +
                            "video and audio\n" +
                            "• Aspect ratio Fit/Fill/Stretch/16:9/4:3 " +
                            "and pinch zoom\n" +
                            "• Picture-in-picture video\n" +
                            "• Background play: video audio keeps playing " +
                            "with the screen off\n" +
                            "• Press-and-hold for 2x speed, fine speed " +
                            "0.25x–3x\n" +
                            "• Audio speed, volume boost, .lrc lyrics, " +
                            "Favorites, Recently Played, playlists\n" +
                            "• Player settings: seek step 5/10/15/30s, " +
                            "orientation lock, remembered brightness/" +
                            "speed\n" +
                            "• Video info: resolution, codec, FPS, " +
                            "bitrate, audio channels\n" +
                            "• Faster app launch, smarter calculations " +
                            "and scan rules (lazy folder scan, cached " +
                            "counts/sizes, partial-result notes)\n\n" +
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
                Text("Grant All Files Access")
            }
            OutlinedButton(onClick = onRequestMedia) {
                Text("Only Photos / Videos / Audio permission")
            }
        }
    }
}

@Composable
private fun VolumeCard(volume: VolumeInfo, onClick: () -> Unit) {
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
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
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

