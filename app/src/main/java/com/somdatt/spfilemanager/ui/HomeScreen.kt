package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.CategoryKind
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.VolumeInfo
import java.io.File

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
) {
    var showAbout by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                // App title — single identifiable spot (v1.1 hidden-vault trigger yahin lagega).
                title = { Text("SP File Manager", fontWeight = FontWeight.Bold) },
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
                fontWeight = FontWeight.Bold,
            )
            val tiles = listOf(
                Triple(CategoryKind.IMAGES, Icons.Filled.Image, "Photos"),
                Triple(CategoryKind.VIDEOS, Icons.Filled.VideoLibrary, "Videos"),
                Triple(CategoryKind.AUDIO, Icons.Filled.MusicNote, "Gaane / Audio"),
                Triple(CategoryKind.DOCUMENTS, Icons.Filled.Description, "PDF / Text"),
                Triple(CategoryKind.DOWNLOADS, Icons.Filled.Download, "Downloads"),
                Triple(CategoryKind.APK, Icons.Filled.Android, "APK Files"),
            )
            tiles.chunked(2).forEach { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowTiles.forEach { (kind, icon, label) ->
                        CategoryTile(
                            icon = icon,
                            label = label,
                            modifier = Modifier.weight(1f),
                        ) { onOpenCategory(kind) }
                    }
                    if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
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
                            "Cleaner — Safai",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            "Empty folders, duplicate files, badi files — " +
                                "bina puche kuch delete nahi hoga",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("SP File Manager v1.0.0") },
            text = {
                Text(
                    "What's New — pehla version:\n\n" +
                        "• Files + SD Card browsing, breadcrumb path\n" +
                        "• Categories: Images, Videos, Audio, Documents, Downloads, APK\n" +
                        "• Copy / Move / Rename / Delete / Share / Search / Sort\n" +
                        "• Inbuilt Image, Video, Audio, PDF aur Text viewer\n" +
                        "• Safe Cleaner: empty folders, duplicates (hash se pakke), large files\n\n" +
                        "SP Launcher se alag app hai, taaki Launcher halka aur stable rahe."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("Theek hai") }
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
                "Permission chahiye — All Files Access",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                "Saare folder aur file dekhne ke liye Android ko " +
                    "\"All Files Access\" permission deni hogi. " +
                    "Bina iske kuch folder khaali dikhenge. " +
                    "Ye permission sirf isi app ko milegi.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(onClick = onRequestAllFiles) {
                Text("All Files Access do")
            }
            OutlinedButton(onClick = onRequestMedia) {
                Text("Sirf Photos/Videos/Audio permission")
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
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (volume.totalBytes > 0) {
                            "${Format.size(volume.freeBytes)} free / " +
                                "${Format.size(volume.totalBytes)} total"
                        } else {
                            volume.root.absolutePath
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
                    "${Format.size(used)} use ho raha hai",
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
        }
    }
}

