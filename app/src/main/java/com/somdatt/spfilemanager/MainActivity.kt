package com.somdatt.spfilemanager

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.somdatt.spfilemanager.data.AppPrefs
import com.somdatt.spfilemanager.data.CategoryKind
import com.somdatt.spfilemanager.data.FileKind
import com.somdatt.spfilemanager.data.FileOps
import com.somdatt.spfilemanager.data.FileTypes
import com.somdatt.spfilemanager.data.RecentFavorites
import com.somdatt.spfilemanager.data.Scanner
import com.somdatt.spfilemanager.data.SystemAlerts
import com.somdatt.spfilemanager.data.Storage
import com.somdatt.spfilemanager.ui.AppManagerScreen
import com.somdatt.spfilemanager.ui.AudioPlayerScreen
import com.somdatt.spfilemanager.ui.DualPaneScreen
import com.somdatt.spfilemanager.ui.RecentFavoritesScreen
import com.somdatt.spfilemanager.ui.CleanerScreen
import com.somdatt.spfilemanager.ui.ClipboardState
import com.somdatt.spfilemanager.ui.FileListScreen
import com.somdatt.spfilemanager.ui.HomeScreen
import com.somdatt.spfilemanager.ui.PlayerLibraryScreen
import com.somdatt.spfilemanager.ui.ImageViewerScreen
import com.somdatt.spfilemanager.ui.PdfViewerScreen
import com.somdatt.spfilemanager.ui.TextViewerScreen
import com.somdatt.spfilemanager.ui.TrashScreen
import com.somdatt.spfilemanager.ui.WhatsAppCleanerScreen
import com.somdatt.spfilemanager.ui.VaultAuthDialog
import com.somdatt.spfilemanager.ui.VaultScreen
import com.somdatt.spfilemanager.ui.VideoPlayerScreen
import com.somdatt.spfilemanager.service.AudioService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /**
     * Home / PiP button while a video is playing: shrink into
     * picture-in-picture instead of pausing. The video screen keeps
     * [pipAutoEnter] and the aspect ratio up to date; it is cleared
     * when the player closes, so leaving from any other screen behaves
     * normally.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Only shrink into PiP where the phone actually has PiP and
        // the user has not blocked it in system settings. On phones
        // without PiP (e.g. Android Go devices) this is a no-op and
        // the video screen does not even show a PiP button.
        if (!pipAutoEnter || !isPipSupported(this) || !isPipAllowed(this)) {
            return
        }
        try {
            val value = (pipAspectWidth.toFloat() /
                pipAspectHeight.coerceAtLeast(1).toFloat())
                .coerceIn(0.42f, 2.38f)
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational((value * 100).toInt(), 100))
                    .build()
            )
        } catch (e: Exception) {
            // PiP unsupported/disabled on this phone: normal backgrounding.
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPip.value = isInPictureInPictureMode
    }

    companion object {
        /** Set by the video player while a video is playing. */
        @Volatile
        var pipAutoEnter: Boolean = false

        @Volatile
        var pipAspectWidth: Int = 16

        @Volatile
        var pipAspectHeight: Int = 9

        private val _isInPip = MutableStateFlow(false)

        /** True while the activity is in picture-in-picture mode. */
        val isInPip: StateFlow<Boolean> = _isInPip

        /** True only on phones that actually have picture-in-picture. */
        fun isPipSupported(context: Context): Boolean =
            Build.VERSION.SDK_INT >= 26 &&
                context.packageManager.hasSystemFeature(
                    PackageManager.FEATURE_PICTURE_IN_PICTURE
                )

        /**
         * True when PiP access for this app is allowed. PiP is a
         * special-access setting, not a runtime permission: there is
         * no dialog to request, the user toggles it in system
         * Settings → Apps → SP File Manager → Picture-in-picture.
         */
        fun isPipAllowed(context: Context): Boolean {
            if (!isPipSupported(context)) return false
            return try {
                val appOps = context.getSystemService(AppOpsManager::class.java)
                    ?: return false
                val mode = if (Build.VERSION.SDK_INT >= 29) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                        android.os.Process.myUid(),
                        context.packageName,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                        android.os.Process.myUid(),
                        context.packageName,
                    )
                }
                mode == AppOpsManager.MODE_ALLOWED
            } catch (e: Exception) {
                false
            }
        }

        // -- Notification tap → open the right player --------------------
        //
        // AudioService's notification carries these extras. The full
        // playlist is read back from AudioService state (same process
        // while the foreground service lives); the path extra alone is
        // enough to reopen the right file if that state is gone.

        const val EXTRA_OPEN_PLAYER = "open_player"
        const val EXTRA_OPEN_PLAYER_IS_VIDEO = "open_player_is_video"
        const val EXTRA_OPEN_PLAYER_PATH = "open_player_path"

        /** One notification-tap navigation request. [id] makes every
         *  tap distinct so repeat taps still navigate. */
        data class PlayerOpenRequest(
            val id: Long,
            val isVideo: Boolean,
            val paths: List<String>,
            val index: Int,
        )

        private val _playerOpenRequest =
            MutableStateFlow<PlayerOpenRequest?>(null)
        val playerOpenRequest: StateFlow<PlayerOpenRequest?> =
            _playerOpenRequest

        // -- System Alert notification tap -> open the right screen ----
        const val EXTRA_OPEN_SCREEN = "open_screen"

        data class OpenScreenRequest(val id: Long, val screen: String)

        private val _openScreenRequest =
            MutableStateFlow<OpenScreenRequest?>(null)
        val openScreenRequest: StateFlow<OpenScreenRequest?> =
            _openScreenRequest

        fun consumeOpenScreenRequest(id: Long) {
            if (_openScreenRequest.value?.id == id) {
                _openScreenRequest.value = null
            }
        }

        private fun handleOpenScreenIntent(intent: Intent?) {
            val screen = intent?.getStringExtra(EXTRA_OPEN_SCREEN)
                ?.takeIf { it.isNotEmpty() } ?: return
            _openScreenRequest.value = OpenScreenRequest(
                id = System.nanoTime(),
                screen = screen,
            )
        }

        fun consumePlayerOpenRequest(id: Long) {
            if (_playerOpenRequest.value?.id == id) {
                _playerOpenRequest.value = null
            }
        }

        private fun handlePlayerOpenIntent(intent: Intent?) {
            if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) {
                return
            }
            val path = intent.getStringExtra(EXTRA_OPEN_PLAYER_PATH)
                ?.takeIf { it.isNotEmpty() } ?: return
            val isVideo =
                intent.getBooleanExtra(EXTRA_OPEN_PLAYER_IS_VIDEO, false)
            val serviceState = AudioService.state.value
            val paths: List<String>
            val index: Int
            if (serviceState.currentPath == path &&
                serviceState.playlist.isNotEmpty()
            ) {
                paths = serviceState.playlist
                index = serviceState.index.coerceIn(paths.indices)
            } else {
                paths = listOf(path)
                index = 0
            }
            _playerOpenRequest.value = PlayerOpenRequest(
                id = System.nanoTime(),
                isVideo = isVideo,
                paths = paths,
                index = index,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePlayerOpenIntent(intent)
        handleOpenScreenIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Notification tap that cold-started the app.
        handlePlayerOpenIntent(intent)
        handleOpenScreenIntent(intent)
        // Edge-to-edge: screens consume system-bar insets via Scaffold
        // (safeDrawing) + navigationBarsPadding on bottom bars, so
        // nothing overlaps the Android navigation bar.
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
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SpTypography,
        content = content,
    )
}

/**
 * The one global type scale for the whole app (user asked for global UI
 * text). Every screen uses MaterialTheme.typography.* styles instead of
 * ad-hoc font sizes, so text stays consistent everywhere and still
 * respects the system font-scale setting.
 */
private val SpTypography = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold),
    displayMedium = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
    displaySmall = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

private sealed interface Dest {
    data object Home : Dest
    data class Browse(val dir: File) : Dest
    data class Category(val kind: CategoryKind) : Dest
    data object CleanerDest : Dest
    data object WhatsAppCleanerDest : Dest
    data class ImageView(val files: List<File>, val index: Int) : Dest
    data class VideoView(val files: List<File>, val index: Int) : Dest
    data object PlayerLibrary : Dest
    data class AudioView(val files: List<File>, val index: Int) : Dest
    data class PdfView(val file: File) : Dest
    data class TextView(val file: File) : Dest
    data object TrashDest : Dest
    data object VaultDest : Dest
    data object AppsDest : Dest
    data class RecentFavoritesDest(val favoritesTab: Boolean) : Dest
    data class DualPaneDest(val leftDir: File) : Dest
}

@Composable
private fun SpFileManagerApp() {
    val context = LocalContext.current

    var stack by remember { mutableStateOf<List<Dest>>(listOf(Dest.Home)) }
    var clipboard by remember { mutableStateOf<ClipboardState?>(null) }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    var unknownFile by remember { mutableStateOf<File?>(null) }
    var showHidden by remember {
        mutableStateOf(AppPrefs.showHidden(context))
    }
    var recycleBinEnabled by remember {
        mutableStateOf(AppPrefs.recycleBinEnabled(context))
    }
    var vaultAuthOpen by remember { mutableStateOf(false) }

    // Launch-time rule: the first frame must not wait on StorageManager /
    // StatFs / canonicalPath. Start from a cheap placeholder (primary
    // root, sizes unknown) and fill real values in from IO; Storage
    // caches them, so returning to Home does not re-query.
    var volumes by remember {
        mutableStateOf(
            listOf(
                com.somdatt.spfilemanager.data.VolumeInfo(
                    root = Storage.primaryRoot(),
                    label = "Internal Storage",
                    isPrimary = true,
                    isRemovable = false,
                    totalBytes = 0L,
                    freeBytes = 0L,
                )
            )
        )
    }
    LaunchedEffect(permissionRefresh) {
        volumes = withContext(Dispatchers.IO) {
            Storage.volumesCached(context)
        }
    }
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
    ) { /* For the audio notification; playback works even if denied. */ }

    fun push(dest: Dest) {
        stack = stack + dest
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    // Notification tap: open the audio or video player for the track
    // the service is playing. If that player is already on top it is
    // replaced (fresh playlist/index) instead of stacking a duplicate;
    // the video screen then takes over from background playback at
    // the exact position, and the audio screen simply shows the live
    // service state without restarting the track.
    val playerOpenRequest by MainActivity.playerOpenRequest.collectAsState()
    LaunchedEffect(playerOpenRequest?.id) {
        val request = playerOpenRequest ?: return@LaunchedEffect
        val files = request.paths.map { File(it) }
        if (files.isNotEmpty()) {
            val dest: Dest = if (request.isVideo) {
                Dest.VideoView(files, request.index.coerceIn(files.indices))
            } else {
                Dest.AudioView(files, request.index.coerceIn(files.indices))
            }
            val top = stack.lastOrNull()
            val samePlayerOnTop = (request.isVideo && top is Dest.VideoView) ||
                (!request.isVideo && top is Dest.AudioView)
            stack = if (samePlayerOnTop) {
                stack.dropLast(1) + dest
            } else {
                stack + dest
            }
        }
        MainActivity.consumePlayerOpenRequest(request.id)
    }

    // System Alert Notifications (v1.2.0): checks run once on app
    // open (low storage, Recycle Bin, throttled update check) — no
    // background polling. Android 13+ needs the notification
    // permission; Android 12 and below show alerts without it.
    LaunchedEffect(Unit) {
        if (SystemAlerts.needsNotificationPermission(context)) {
            notificationLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        withContext(Dispatchers.IO) {
            SystemAlerts.checkOnAppOpen(context)
        }
    }

    // System Alert tap: jump straight to the relevant screen.
    val openScreenRequest by MainActivity.openScreenRequest
        .collectAsState()
    LaunchedEffect(openScreenRequest?.id) {
        val request = openScreenRequest ?: return@LaunchedEffect
        stack = when (request.screen) {
            SystemAlerts.SCREEN_CLEANER ->
                listOf(Dest.Home, Dest.CleanerDest)
            SystemAlerts.SCREEN_WHATSAPP ->
                listOf(Dest.Home, Dest.WhatsAppCleanerDest)
            SystemAlerts.SCREEN_TRASH ->
                listOf(Dest.Home, Dest.TrashDest)
            else -> listOf(Dest.Home)
        }
        MainActivity.consumeOpenScreenRequest(request.id)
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
                        // Nothing opened; the permission card stays on Home.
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
        // File-level Recent list (v1.0.5); cheap prefs write, and
        // vault payloads are never recorded (private paths).
        if (!file.absolutePath.startsWith(
                File(context.filesDir, "vault").absolutePath
            )
        ) {
            RecentFavorites.recordOpened(context, file)
        }
        // Kind from the name only — opening a file must not stat siblings.
        when (FileTypes.kindFromName(file.name)) {
            FileKind.IMAGE -> {
                val images = siblings.filter {
                    FileTypes.kindFromName(it.name) == FileKind.IMAGE
                }
                    .ifEmpty { listOf(file) }
                push(Dest.ImageView(images, images.indexOf(file).coerceAtLeast(0)))
            }
            FileKind.VIDEO -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val videos = siblings.filter {
                    FileTypes.kindFromName(it.name) == FileKind.VIDEO
                }
                    .ifEmpty { listOf(file) }
                push(
                    Dest.VideoView(
                        videos,
                        videos.indexOf(file).coerceAtLeast(0)
                    )
                )
            }
            FileKind.AUDIO -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val audios = siblings.filter {
                    FileTypes.kindFromName(it.name) == FileKind.AUDIO
                }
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
            onOpenWhatsAppCleaner = { push(Dest.WhatsAppCleanerDest) },
            onOpenPlayerLibrary = { push(Dest.PlayerLibrary) },
            showHidden = showHidden,
            onShowHiddenChange = {
                showHidden = it
                AppPrefs.setShowHidden(context, it)
            },
            recycleBinEnabled = recycleBinEnabled,
            onRecycleBinChange = {
                recycleBinEnabled = it
                AppPrefs.setRecycleBinEnabled(context, it)
            },
            onOpenTrash = { push(Dest.TrashDest) },
            onVaultTrigger = { vaultAuthOpen = true },
            onOpenApps = { push(Dest.AppsDest) },
            onOpenRecentFavorites = { favorites ->
                push(Dest.RecentFavoritesDest(favorites))
            },
            onOpenDualPane = {
                push(Dest.DualPaneDest(Storage.primaryRoot()))
            },
        )

        is Dest.Browse -> FileListScreen(
            title = dest.dir.name.ifEmpty { dest.dir.absolutePath },
            browseDir = dest.dir,
            breadcrumb = breadcrumbFor(dest.dir, roots),
            loadFiles = { force ->
                val job = currentCoroutineContext()
                Scanner.listDirCached(
                    dest.dir,
                    forceRefresh = force,
                    showHidden = showHidden,
                    shouldContinue = { job.isActive },
                )
            },
            clipboard = clipboard,
            onClipboardChange = { clipboard = it },
            onOpenDir = { navigateToDir(it) },
            onBreadcrumb = { navigateToDir(it) },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
            onBack = { pop() },
            showHidden = showHidden,
            onToggleHidden = {
                showHidden = !showHidden
                AppPrefs.setShowHidden(context, showHidden)
            },
            roots = roots,
            onVaultTrigger = { vaultAuthOpen = true },
            onOpenDualPane = { dir -> push(Dest.DualPaneDest(dir)) },
        )

        is Dest.Category -> FileListScreen(
            title = dest.kind.title,
            browseDir = null,
            breadcrumb = emptyList(),
            loadFiles = { force ->
                val job = currentCoroutineContext()
                Scanner.categoryOutcome(
                    context, dest.kind, roots,
                    forceRefresh = force,
                    shouldContinue = { job.isActive },
                )
            },
            clipboard = clipboard,
            onClipboardChange = { clipboard = it },
            onOpenDir = { navigateToDir(it) },
            onBreadcrumb = { navigateToDir(it) },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
            onBack = { pop() },
            showHidden = showHidden,
            onToggleHidden = {
                showHidden = !showHidden
                AppPrefs.setShowHidden(context, showHidden)
            },
            roots = roots,
            onVaultTrigger = { vaultAuthOpen = true },
            onOpenDualPane = { dir -> push(Dest.DualPaneDest(dir)) },
        )

        Dest.CleanerDest -> CleanerScreen(
            roots = roots,
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
        )

        Dest.WhatsAppCleanerDest -> WhatsAppCleanerScreen(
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
            files = dest.files,
            initialIndex = dest.index,
            onBack = { pop() },
        )

        Dest.PlayerLibrary -> PlayerLibraryScreen(
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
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

        Dest.TrashDest -> TrashScreen(
            roots = roots,
            onBack = { pop() },
        )

        Dest.VaultDest -> VaultScreen(
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
        )

        Dest.AppsDest -> AppManagerScreen(
            onBack = { pop() },
        )

        is Dest.RecentFavoritesDest -> RecentFavoritesScreen(
            initialTabFavorites = dest.favoritesTab,
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
            onOpenDir = { navigateToDir(it) },
        )

        is Dest.DualPaneDest -> DualPaneScreen(
            initialLeft = dest.leftDir,
            initialRight = remember(dest.leftDir.absolutePath) {
                val download = File(Storage.primaryRoot(), "Download")
                if (download.isDirectory &&
                    download.absolutePath != dest.leftDir.absolutePath
                ) {
                    download
                } else {
                    Storage.primaryRoot()
                }
            },
            roots = roots,
            showHidden = showHidden,
            onBack = { pop() },
            onOpenFile = { file, siblings -> openFile(file, siblings) },
        )
    }

    if (vaultAuthOpen) {
        VaultAuthDialog(
            onUnlocked = {
                vaultAuthOpen = false
                if (stack.lastOrNull() !is Dest.VaultDest) {
                    push(Dest.VaultDest)
                }
            },
            onDismiss = { vaultAuthOpen = false },
        )
    }

    unknownFile?.let { file ->
        val isApk = FileTypes.kindFromName(file.name) == FileKind.APK
        AlertDialog(
            onDismissRequest = { unknownFile = null },
            title = {
                Text(file.name, style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Text(
                    if (isApk) {
                        "This is an APK file. Do you want to install it, " +
                            "or open it with another app?"
                    } else {
                        "There is no inbuilt viewer for this file type. " +
                            "Open it with another app or share it."
                    }
                )
            },
            confirmButton = {
                if (isApk) {
                    TextButton(onClick = {
                        unknownFile = null
                        FileOps.installApk(context, file)
                    }) {
                        Icon(
                            Icons.Filled.Android,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Install")
                    }
                } else {
                    TextButton(onClick = {
                        unknownFile = null
                        FileOps.openWith(context, file)
                    }) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Open with")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    unknownFile = null
                    FileOps.share(context, listOf(file))
                }) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Share")
                }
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
