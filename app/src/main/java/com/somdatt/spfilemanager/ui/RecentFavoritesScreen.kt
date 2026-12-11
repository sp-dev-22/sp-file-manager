package com.somdatt.spfilemanager.ui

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.Format
import com.somdatt.spfilemanager.data.RecentFavorites
import com.somdatt.spfilemanager.data.RecentFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RecentTab { RECENT, FAVORITES }

/**
 * Recent files + Favorite folders (v1.0.5), one screen with two
 * tabs. File-manager level — separate from SP Player's media
 * Favorites / Recently Played, which stay in the player library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentFavoritesScreen(
    initialTabFavorites: Boolean = false,
    onBack: () -> Unit,
    onOpenFile: (File, List<File>) -> Unit,
    onOpenDir: (File) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var tab by remember {
        mutableStateOf(
            if (initialTabFavorites) RecentTab.FAVORITES else RecentTab.RECENT
        )
    }
    var refreshKey by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }

    val recent by produceState<List<RecentFile>?>(null, refreshKey) {
        value = null
        value = withContext(Dispatchers.IO) {
            RecentFavorites.recentFiles(context)
        }
    }
    val favorites by produceState<List<File>?>(null, refreshKey) {
        value = null
        value = withContext(Dispatchers.IO) {
            RecentFavorites.favoriteFolders(context)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (tab == RecentTab.RECENT) {
                                Icons.Filled.History
                            } else {
                                Icons.Filled.Star
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            if (tab == RecentTab.RECENT) {
                                "Recent files"
                            } else {
                                "Favorite folders"
                            },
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
                    if (tab == RecentTab.RECENT &&
                        !recent.isNullOrEmpty()
                    ) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(
                                Icons.Filled.DeleteSweep,
                                contentDescription = "Clear recent files",
                            )
                        }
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = tab == RecentTab.RECENT,
                    onClick = { tab = RecentTab.RECENT },
                    label = { Text("Recent") },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                Spacer(Modifier.size(8.dp))
                FilterChip(
                    selected = tab == RecentTab.FAVORITES,
                    onClick = { tab = RecentTab.FAVORITES },
                    label = { Text("Favorite folders") },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
            when (tab) {
                RecentTab.RECENT -> {
                    val list = recent
                    when {
                        list == null -> LoadingBox()
                        list.isEmpty() -> EmptyBox(
                            icon = { Icons.Filled.History },
                            title = "No recent files",
                            subtitle = "Files you open in the app " +
                                "will appear here.",
                        )
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(list, key = { it.path }) { item ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onOpenFile(
                                                item.file,
                                                list.map { it.file },
                                            )
                                        }
                                        .padding(
                                            horizontal = 16.dp,
                                            vertical = 10.dp,
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    FileThumb(item.file)
                                    Spacer(Modifier.size(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            item.name,
                                            style = MaterialTheme
                                                .typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "Opened " +
                                                Format.date(item.openedAt),
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        Text(
                                            item.path,
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = {
                                        RecentFavorites.removeRecent(
                                            context, item.path
                                        )
                                        refreshKey++
                                    }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription =
                                                "Remove from recent",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                RecentTab.FAVORITES -> {
                    val list = favorites
                    when {
                        list == null -> LoadingBox()
                        list.isEmpty() -> EmptyBox(
                            icon = { Icons.Filled.StarBorder },
                            title = "No favorite folders",
                            subtitle = "Star a folder from its menu " +
                                "or the folder screen's star button.",
                        )
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(list, key = { it.absolutePath }) { dir ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenDir(dir) }
                                        .padding(
                                            horizontal = 16.dp,
                                            vertical = 10.dp,
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(46.dp),
                                        tint = MaterialTheme
                                            .colorScheme.primary,
                                    )
                                    Spacer(Modifier.size(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            dir.name.ifEmpty {
                                                dir.absolutePath
                                            },
                                            style = MaterialTheme
                                                .typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            dir.absolutePath,
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = {
                                        RecentFavorites
                                            .removeFavoriteFolder(
                                                context, dir.absolutePath
                                            )
                                        refreshKey++
                                        scope.launch {
                                            snackbar.showSnackbar(
                                                "Removed from " +
                                                    "Favorite folders"
                                            )
                                        }
                                    }) {
                                        Icon(
                                            Icons.Filled.Star,
                                            contentDescription =
                                                "Remove favorite folder",
                                            tint = MaterialTheme
                                                .colorScheme.primary,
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

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = {
                Text(
                    "Clear recent files?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    "The recent-files list will be cleared. " +
                        "Your files are not deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    RecentFavorites.clearRecent(context)
                    refreshKey++
                }) {
                    Icon(
                        Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Clear list")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun LoadingBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun EmptyBox(
    icon: () -> androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Icon(
                icon(),
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
