package com.somdatt.spfilemanager

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.somdatt.spfilemanager.data.CategoryKind
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.Storage
import com.somdatt.spfilemanager.ui.AudioPlayerScreen
import com.somdatt.spfilemanager.ui.CleanerScreen
import com.somdatt.spfilemanager.ui.ClipboardState
import com.somdatt.spfilemanager.ui.FileListScreen
import com.somdatt.spfilemanager.ui.HomeScreen
import com.somdatt.spfilemanager.ui.ImageViewerScreen
import com.somdatt.spfilemanager.ui.PdfViewerScreen
import com.somdatt.spfilemanager.ui.TextViewerScreen
import com.somdatt.spfilemanager.ui.VideoPlayerScreen
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpFileManagerTheme {
                SpFileManagerApp()
            }
        }
    }
}

@Composable
private fun SpFileManagerTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val colorScheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = Color(0xFF5EEAD4),
            secondary = Color(0xFFFBBF24),
        )
        else -> lightColorScheme(
            primary = Color(0xFF0E7490),
            secondary = Color(0xFFD97706),
        )
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

private sealed interface Dest {
    data object Home : Dest
    data class Browse(val dir: File) : Dest
    data class Category(val kind: CategoryKind) : Dest
    data object CleanerDest : Dest
    data class ImageView(val files: List<File>, val index: Int) : Dest
    data class VideoView(val file: File) : Dest
    data class AudioView(val files: List<File>, val index: Int) : Dest
    data class PdfView(val file: File) : Dest
    data class TextView(val file: File) : Dest
}

@Composable
private fun SpFileManagerApp() {
    val context = LocalContext.current

    var stack by remember { mutableStateOf<List<Dest>>(listOf(Dest.Home)) }
    var clipboard by remember { mutableStateOf<ClipboardState?>(null) }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    var unknownFile by remember { mutableStateOf<File?>(null) }

    val volumes = remember(permissionRefresh) { Storage.volumes(context) }
    val roots = remember(volumes) { volumes.map { it.root } }
    val hasAllFiles = remember(permissionRefresh) {
        if (Build.VERSION.SDK_INT >= 30) {
            Storage.hasAllFilesAccess()
        } else {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { permissionRefresh++ }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionRefresh++ }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Audio notification ke liye; mana kare to bhi playback chalega. */ }

    fun push(dest: Dest) {
        stack = stack + dest
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    fun navigateToDir(dir: File) {
        val existing = stack.indexOfLast {
            it is Dest.Browse && it.dir.absolutePath == dir.absolutePath
        }
        stack = if (existing >= 0) {
            stack.take(existing + 1)
        } else {
            stack + Dest.Browse(dir)
        }
    }

    fun requestAllFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            try {
                settingsLauncher.launch(appIntent)
            } catch (e: Exception) {
                try {
                    settingsLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    )
                } catch (e2: Exception) {
                    try {
                        settingsLauncher.launch(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    } catch (e3: Exception) {
                        // Kuch nahi khula; Home par permission card rahega.
                    }
                }
            }
        } else {
            mediaPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                )
            )
        }
    }

    fun requestMedia() {
        val permissions = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        mediaPermissionLauncher.launch(permissions)
    }

    fun openFile(file: File, siblings: List<File>) {
        when (FileTypes.kind(file)) {
            FileKind.IMAGE -> {
                val images = siblings.filter { FileTypes.kind(it) == FileKind.IMAGE }
                    .ifEmpty { listOf(file) }
                push(Dest.ImageView(images, images.indexOf(file).coerceAtLeast(0)))
            }
            FileKind.VIDEO -> push(Dest.VideoView(file))
            FileKind.AUDIO -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val audios = siblings.filter { FileTypes.kind(it) == FileKind.AUDIO }
                    .ifEmpty { listOf(file) }
                push(Dest.AudioView(audios, audios.indexOf(file).coerceAtLeast(0)))
            }
            FileKind.PDF -> push(Dest.PdfView(file))
            FileKind.TEXT -> push(Dest.TextView(file))
            FileKind.APK, FileKind.ARCHIVE, FileKind.OTHER, FileKind.FOLDER ->
                unknownFile = file
        }
    }

    BackHandler(enabled = stack.size > 1) { pop() }

    when (val dest = stack.last()) {
        Dest.Home -> HomeScreen(
            volumes = volumes,
            hasAllFilesAccess = hasAllFiles,
            onRequestAllFiles = { requestAllFiles() },
            onRequestMedia = { requestMedia() },
            onOpenVolume = { navigateToDir(it) },
            onOpenCategory = { push(Dest.Category(it)) },
            onOpenCleaner = { push(Dest.CleanerDest) },
        )

        is Dest.Browse -> FileListScreen(
            title = dest.dir.name.ifEmpty { dest.dir.absolutePath },
            browseDir = dest.dir,
            breadcrumb = breadcrumbFor(dest.dir, roots),
            loadFiles = { Scanner.listDir(dest.dir) },
            clipboard = clipboard,
            onClipboardChange = { clipboard = it },
            onOpenDir = { navigateToDir(it) },
            onBreadcrumb = { navigateToDir(it) },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
            onBack = { pop() },
        )

        is Dest.Category -> FileListScreen(
            title = dest.kind.title,
            browseDir = null,
            breadcrumb = emptyList(),
            loadFiles = { Scanner.category(context, dest.kind, roots) },
            clipboard = clipboard,
            onClipboardChange = { clipboard = it },
            onOpenDir = { navigateToDir(it) },
            onBreadcrumb = { navigateToDir(it) },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
            onBack = { pop() },
        )

        Dest.CleanerDest -> CleanerScreen(
            roots = roots,
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
        )

        is Dest.ImageView -> ImageViewerScreen(
            files = dest.files,
            initialIndex = dest.index,
            onBack = { pop() },
        )

        is Dest.VideoView -> VideoPlayerScreen(
            file = dest.file,
            onBack = { pop() },
        )

        is Dest.AudioView -> AudioPlayerScreen(
            files = dest.files,
            initialIndex = dest.index,
            onBack = { pop() },
        )

        is Dest.PdfView -> PdfViewerScreen(
            file = dest.file,
            onBack = { pop() },
        )

        is Dest.TextView -> TextViewerScreen(
            file = dest.file,
            onBack = { pop() },
        )
    }

    unknownFile?.let { file ->
        val isApk = FileTypes.kind(file) == FileKind.APK
        AlertDialog(
            onDismissRequest = { unknownFile = null },
            title = { Text(file.name) },
            text = {
                Text(
                    if (isApk) {
                        "Ye ek APK file hai. Install karna hai, ya kisi aur app se kholna hai?"
                    } else {
                        "Is type ki file ke liye inbuilt viewer nahi hai. " +
                            "Kisi aur app se kholo ya share karo."
                    }
                )
            },
            confirmButton = {
                if (isApk) {
                    TextButton(onClick = {
                        unknownFile = null
                        FileOps.installApk(context, file)
                    }) { Text("Install karo") }
                } else {
                    TextButton(onClick = {
                        unknownFile = null
                        FileOps.openWith(context, file)
                    }) { Text("Open with") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    unknownFile = null
                    FileOps.share(context, listOf(file))
                }) { Text("Share") }
            },
        )
    }
}

/** Path segments from the storage root down to [dir], for the breadcrumb. */
private fun breadcrumbFor(dir: File, roots: List<File>): List<File> {
    val root = roots.firstOrNull { r ->
        dir.absolutePath == r.absolutePath ||
            dir.absolutePath.startsWith(r.absolutePath.trimEnd('/') + "/")
    }
    val segments = mutableListOf<File>()
    var current: File? = dir
    while (current != null) {
        segments.add(current)
        if (root != null && current.absolutePath == root.absolutePath) break
        if (root == null && segments.size >= 6) break
        current = current.parentFile
    }
    return segments.reversed()
}
