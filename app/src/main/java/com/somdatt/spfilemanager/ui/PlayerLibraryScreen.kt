package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.CustomPlaylist
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.PlayerStore
import com.somdatt.spfilemanager.data.ResumeEntry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SP Player home: Continue Watching/Listening, Favorites, Recently
 * Played and custom playlists. All data comes from [PlayerStore] and is
 * loaded off the UI thread; opening an item hands the file plus its
 * same-folder (or same-playlist) siblings to the normal player routing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerLibraryScreen(
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var openPlaylistId by remember { mutableStateOf<String?>(null) }
    var deletePlaylistTarget by remember { mutableStateOf<CustomPlaylist?>(null) }

    val continueList by produceState<List<ResumeEntry>>(
        initialValue = emptyList(), refreshKey
    ) {
        value = withContext(Dispatchers.IO) { PlayerStore.continueList(context) }
    }
    val favorites by produceState<List<String>>(
        initialValue = emptyList(), refreshKey
    ) {
        value = withContext(Dispatchers.IO) { PlayerStore.favorites(context) }
    }
    val recent by produceState<List<String>>(
        initialValue = emptyList(), refreshKey
    ) {
        value = withContext(Dispatchers.IO) { PlayerStore.recent(context) }
    }
    val playlists by produceState<List<CustomPlaylist>>(
        initialValue = emptyList(), refreshKey
    ) {
        value = withContext(Dispatchers.IO) {
            PlayerStore.playlists(context).map { playlist ->
                playlist.copy(
                    paths = playlist.paths.filter { File(it).isFile }
                )
            }
        }
    }
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }

    // Opening from the library: siblings are the same-kind files in the
    // same folder (one folder listing, on IO, only when tapped), so
    // next/previous in the player works like opening from the folder.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun openFromLibrary(path: String) {
        scope.launch {
            val file = File(path)
            val siblings = withContext(Dispatchers.IO) {
                val kind = FileTypes.kindFromName(file.name)
                val parent = file.parentFile
                val sameFolder = try {
                    parent?.listFiles()
                        ?.filter {
                            it.isFile &&
                                FileTypes.kindFromName(it.name) == kind
                        }
                        ?.sortedBy { it.name.lowercase() }
                        ?: emptyList()
                } catch (e: Exception) {
                    emptyList()
                }
                sameFolder.ifEmpty { listOf(file) }
            }
            onOpenFile(file, siblings)
        }
    }

    if (showSettings) {
        PlayerSettingsDialog(
            onChanged = {},
            onDismiss = { showSettings = false },
        )
    }
    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = {
                Text("New playlist", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Playlist name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        PlayerStore.createPlaylist(context, name)
                        showCreatePlaylist = false
                        refreshKey++
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) {
                    Text("Cancel")
                }
            },
        )
    }
    deletePlaylistTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deletePlaylistTarget = null },
            title = {
                Text("Delete playlist?", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Text(
                    "\"${target.name}\" will be deleted. " +
                        "The files themselves are not deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    PlayerStore.deletePlaylist(context, target.id)
                    if (openPlaylistId == target.id) openPlaylistId = null
                    deletePlaylistTarget = null
                    refreshKey++
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletePlaylistTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        openPlaylist?.name ?: "SP Player",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (openPlaylist != null) openPlaylistId = null
                        else onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "Player settings",
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (openPlaylist != null) {
                // ---- One playlist, in order. ----
                // Existence was already filtered on IO when loading
                // (see playlists produceState); no stat during composition.
                val existing = openPlaylist.paths
                if (existing.isEmpty()) {
                    item {
                        EmptyText(
                            "This playlist is empty. Add songs or videos " +
                                "from the file list menu or the player."
                        )
                    }
                } else {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                val first = File(existing.first())
                                val kind = FileTypes.kindFromName(first.name)
                                val sameKind = existing.map { File(it) }
                                    .filter {
                                        FileTypes.kindFromName(it.name) == kind
                                    }
                                onOpenFile(first, sameKind)
                            }) {
                                Icon(
                                    Icons.Filled.PlaylistPlay,
                                    contentDescription =
                                        "Play all (${existing.size})",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Text(
                                "${existing.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                    }
                    items(existing, key = { it }) { path ->
                        MediaRow(
                            path = path,
                            subtitle = File(path).parentFile?.name ?: "",
                            onClick = {
                                val file = File(path)
                                val kind = FileTypes.kindFromName(file.name)
                                val sameKind = existing.map { File(it) }
                                    .filter {
                                        FileTypes.kindFromName(it.name) == kind
                                    }
                                onOpenFile(file, sameKind)
                            },
                            trailing = {
                                IconButton(onClick = {
                                    PlayerStore.removeFromPlaylist(
                                        context, openPlaylist.id, path
                                    )
                                    refreshKey++
                                }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove from playlist",
                                    )
                                }
                            },
                        )
                    }
                }
                item {
                    Spacer(Modifier.size(16.dp))
                    TextButton(onClick = {
                        deletePlaylistTarget = openPlaylist
                    }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Delete this playlist",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            } else {
                // ---- Continue Watching / Listening ----
                item {
                    SectionTitle(
                        Icons.Filled.PlayArrow,
                        "Continue Watching / Listening",
                    )
                }
                if (continueList.isEmpty()) {
                    item {
                        EmptyText(
                            "Videos and songs you stop in the middle " +
                                "will appear here."
                        )
                    }
                } else {
                    items(continueList, key = { it.path }) { entry ->
                        Column {
                            MediaRow(
                                path = entry.path,
                                subtitle = "${Format.duration(entry.positionMs.toLong())}" +
                                    " of ${Format.duration(entry.durationMs.toLong())}" +
                                    if (entry.isVideo) " • Video" else " • Audio",
                                onClick = { openFromLibrary(entry.path) },
                                trailing = {
                                    IconButton(onClick = {
                                        PlayerStore.clearResume(
                                            context, entry.path
                                        )
                                        refreshKey++
                                    }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Remove",
                                        )
                                    }
                                },
                            )
                            LinearProgressIndicator(
                                progress = { entry.fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 56.dp, end = 16.dp),
                            )
                        }
                    }
                }

                // ---- Favorites ----
                item {
                    Spacer(Modifier.size(14.dp))
                    SectionTitle(Icons.Filled.Favorite, "Favorites")
                }
                if (favorites.isEmpty()) {
                    item {
                        EmptyText(
                            "Tap the heart in the player or file list " +
                                "to add favorites."
                        )
                    }
                } else {
                    items(favorites, key = { "fav|$it" }) { path ->
                        MediaRow(
                            path = path,
                            subtitle = File(path).parentFile?.name ?: "",
                            onClick = { openFromLibrary(path) },
                            trailing = {
                                IconButton(onClick = {
                                    PlayerStore.toggleFavorite(context, path)
                                    refreshKey++
                                }) {
                                    Icon(
                                        Icons.Filled.Favorite,
                                        contentDescription = "Remove favorite",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                    }
                }

                // ---- Playlists ----
                item {
                    Spacer(Modifier.size(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            SectionTitle(
                                Icons.Filled.PlaylistPlay, "Playlists"
                            )
                        }
                        IconButton(
                            onClick = { showCreatePlaylist = true }
                        ) {
                            Icon(
                                Icons.Filled.PlaylistAdd,
                                contentDescription = "New playlist",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (playlists.isEmpty()) {
                    item {
                        EmptyText("No playlists yet — tap + to create one.")
                    }
                } else {
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { openPlaylistId = playlist.id }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    playlist.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${playlist.paths.size} item(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                deletePlaylistTarget = playlist
                            }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete playlist",
                                    tint = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // ---- Recently played ----
                item {
                    Spacer(Modifier.size(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            SectionTitle(Icons.Filled.History, "Recently Played")
                        }
                        if (recent.isNotEmpty()) {
                            IconButton(onClick = {
                                PlayerStore.clearRecent(context)
                                refreshKey++
                            }) {
                                Icon(
                                    Icons.Filled.DeleteSweep,
                                    contentDescription = "Clear recently played",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
                if (recent.isEmpty()) {
                    item { EmptyText("Nothing played yet.") }
                } else {
                    items(recent, key = { "recent|$it" }) { path ->
                        MediaRow(
                            path = path,
                            subtitle = File(path).parentFile?.name ?: "",
                            onClick = { openFromLibrary(path) },
                            trailing = {},
                        )
                    }
                }
                item { Spacer(Modifier.size(24.dp)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, title: String) {
    Row(
        Modifier.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun MediaRow(
    path: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val file = File(path)
    val isVideo = FileTypes.kindFromName(file.name) == FileKind.VIDEO
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isVideo) Icons.Filled.VideoLibrary
                else Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}
