package com.somdatt.spfilemanager.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Types
// ---------------------------------------------------------------------------

enum class CategoryKind(val title: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    DOWNLOADS("Downloads"),
    LARGE("Large Files"),
}

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, PDF, TEXT, APK, ARCHIVE, OTHER }

/**
 * Immutable metadata snapshot of one file/folder. Lists hold these instead
 * of [File] so rendering a row never stats the filesystem again: name, size,
 * modified time and kind are captured exactly once when the entry is built.
 */
data class FileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val kind: FileKind,
) {
    val file: File get() = File(path)

    companion object {
        /**
         * Capture metadata from [file] with ONE stat
         * (BasicFileAttributes gives directory/size/modified together;
         * size is 0 for folders). Falls back to File getters if the
         * attributes cannot be read.
         */
        fun fromFile(file: File): FileEntry {
            var isDir = false
            var size = 0L
            var modified = 0L
            try {
                val attrs = Files.readAttributes(
                    file.toPath(), BasicFileAttributes::class.java
                )
                isDir = attrs.isDirectory
                size = if (isDir) 0L else attrs.size().coerceAtLeast(0L)
                modified = attrs.lastModifiedTime().toMillis()
            } catch (e: Exception) {
                isDir = try { file.isDirectory } catch (ignored: Exception) { false }
                size = if (isDir) 0L else try {
                    file.length().coerceAtLeast(0L)
                } catch (ignored: Exception) {
                    0L
                }
                modified = try { file.lastModified() } catch (ignored: Exception) { 0L }
            }
            return FileEntry(
                name = file.name,
                path = file.absolutePath,
                isDirectory = isDir,
                size = size,
                lastModified = modified,
                kind = if (isDir) FileKind.FOLDER else FileTypes.kindFromName(file.name),
            )
        }
    }
}

fun File.toEntry(): FileEntry = FileEntry.fromFile(this)

/**
 * Progress of a copy/move/delete operation.
 * [current] = top-level items completed so far, [total] = top-level items.
 * [percent] is byte-based for copy/move (count-based for delete), monotonic,
 * and reaches 100 only when the operation has fully finished.
 */
data class OpProgress(
    val verb: String,
    val current: Int,
    val total: Int,
    val percent: Int,
    val currentName: String,
)

object FileTypes {
    val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
    val videoExt = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv")
    val audioExt = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr", "mid", "midi")
    val textExt = setOf(
        "txt", "md", "log", "csv", "json", "xml", "html", "htm", "ini", "cfg", "conf",
        "kt", "java", "py", "js", "css", "sh", "properties", "yaml", "yml", "srt"
    )
    val docExt = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "rtf", "epub")
    val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "xz", "bz2")

    fun ext(file: File): String = file.extension.lowercase(Locale.ROOT)

    fun extFromName(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** Kind from the name only — no filesystem access. */
    fun kindFromName(name: String): FileKind = when (extFromName(name)) {
        in imageExt -> FileKind.IMAGE
        in videoExt -> FileKind.VIDEO
        in audioExt -> FileKind.AUDIO
        "pdf" -> FileKind.PDF
        in textExt -> FileKind.TEXT
        "apk" -> FileKind.APK
        in archiveExt -> FileKind.ARCHIVE
        else -> FileKind.OTHER
    }

    fun kind(file: File): FileKind =
        if (file.isDirectory) FileKind.FOLDER else kindFromName(file.name)

    fun mime(file: File): String {
        val e = ext(file)
        if (e == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(e) ?: "*/*"
    }
}

// ---------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------

object Format {
    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var i = -1
        while (value >= 1024 && i < units.size - 1) {
            value /= 1024
            i++
        }
        return String.format(Locale.US, "%.1f %s", value, units[i])
    }

    private val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
    fun date(millis: Long): String =
        if (millis <= 0) "—" else dateFmt.format(Date(millis))

    fun duration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}

// ---------------------------------------------------------------------------
// Storage volumes
// ---------------------------------------------------------------------------

data class VolumeInfo(
    val root: File,
    val label: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
)

object Storage {
    fun primaryRoot(): File = Environment.getExternalStorageDirectory()

    // Volume discovery (StorageManager + StatFs + canonicalPath) is not
    // free, so it is cached briefly and always called off the UI thread.
    // File operations invalidate the cache so free space stays honest.
    @Volatile
    private var cachedVolumes: Pair<Long, List<VolumeInfo>>? = null

    fun volumesCached(context: Context): List<VolumeInfo> {
        val now = System.currentTimeMillis()
        cachedVolumes?.let { (at, volumes) ->
            if (now - at < 30_000L) return volumes
        }
        val fresh = volumes(context)
        cachedVolumes = now to fresh
        return fresh
    }

    fun invalidateCache() {
        cachedVolumes = null
    }

    fun volumes(context: Context): List<VolumeInfo> {
        val result = mutableListOf<VolumeInfo>()
        val seen = mutableSetOf<String>()
        fun add(root: File?, label: String, primary: Boolean, removable: Boolean) {
            if (root == null) return
            val path = try { root.canonicalPath } catch (e: Exception) { root.absolutePath }
            if (!seen.add(path)) return
            var total = 0L
            var free = 0L
            try {
                val stat = StatFs(path)
                total = stat.totalBytes
                free = stat.availableBytes
            } catch (e: Exception) {
                // Volume may be unmounted; still list it with zero sizes.
            }
            result.add(VolumeInfo(File(path), label, primary, removable, total, free))
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val sm = context.getSystemService(StorageManager::class.java)
                sm?.storageVolumes?.forEach { vol ->
                    val dir = try { vol.directory } catch (e: Exception) { null }
                    val label = try {
                        vol.getDescription(context)
                    } catch (e: Exception) {
                        null
                    } ?: if (vol.isPrimary) "Internal Storage" else "SD Card"
                    add(dir, label, vol.isPrimary, vol.isRemovable)
                }
            } catch (e: Exception) {
                // Fall through to the legacy path below.
            }
        }
        if (result.isEmpty()) {
            add(primaryRoot(), "Internal Storage", true, false)
            // Removable volumes on old Android: derive root from app-specific dirs.
            try {
                context.getExternalFilesDirs(null).forEach { dir ->
                    if (dir == null) return@forEach
                    val path = dir.absolutePath
                    val marker = "/Android/data/"
                    val idx = path.indexOf(marker)
                    if (idx > 0) {
                        val rootPath = path.substring(0, idx)
                        if (rootPath != primaryRoot().absolutePath) {
                            add(File(rootPath), "SD Card", false, true)
                        }
                    }
                }
            } catch (e: Exception) {
                // Internal storage alone is fine.
            }
        }
        return result.sortedByDescending { it.isPrimary }
    }

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true
}

// ---------------------------------------------------------------------------
// Listing / scanning
//
// Scan rules (v1.0.2 upgrade). Normal browsing is never filtered: opening
// a folder lists exactly its direct children, hidden files included.
// The skips below apply only to aggregation scans (categories, cleaner,
// search):
//  - Android/data and Android/obb are never entered (other apps' data),
//    unless the user explicitly browses there folder by folder.
//  - Hidden dot-folders/dot-files are skipped in category + cleaner
//    scans (search inside a folder the user opened still finds them).
//  - Media category walk-fallback respects .nomedia folders; the
//    MediaStore path already excludes them because Android does not
//    index .nomedia media.
//  - Symlink loops cannot hang a scan: each canonical directory is
//    entered at most once per scan.
//  - Depth and visited/result caps bound every scan; hitting a cap (or
//    cancellation) is reported as partial instead of silently pretending
//    the result is complete.
//  - Unreadable directories are skipped silently.
//  - Every scan takes a shouldContinue check so leaving the screen or
//    starting a new scan actually stops the work.
// ---------------------------------------------------------------------------

/** Scan result plus honesty flags: [partial] = a cap/cancel cut it short. */
data class ScanOutcome<T>(
    val items: List<T>,
    val partial: Boolean = false,
    val visited: Int = 0,
)

/**
 * Cooperative scan cancellation (v1.3.0 fix).
 *
 * The Cancel button must set [cancelled] on the running scan's
 * token instead of cancelling the coroutine job: cancelling the
 * job made withContext throw CancellationException and discarded
 * the partial result, so the completion code that clears the
 * "Scanning…" state never ran and the UI stayed stuck. With a
 * token, the scan loop polls shouldContinue, returns its partial
 * result normally, and the UI updates cleanly.
 */
class ScanCancelToken {
    @Volatile
    var cancelled: Boolean = false
}

/** One-pass category count + total size for the Home tiles. */
data class CategorySummary(
    val kind: CategoryKind,
    val count: Int,
    val totalBytes: Long,
)

/** On-demand folder totals for the Details dialog (single walk). */
data class FolderStats(
    val fileCount: Int,
    val folderCount: Int,
    val totalBytes: Long,
    val partial: Boolean,
)

object Scanner {
    /** Cap so a huge storage never makes a category list unusable on low RAM. */
    const val MAX_CATEGORY_RESULTS = 2000
    const val MAX_SCAN_VISITED = 80_000
    const val LARGE_FILE_MIN_BYTES = 10L * 1024 * 1024
    private const val MAX_WALK_DEPTH = 24

    // Small bounded caches. Keys include the folder's lastModified where
    // that is a meaningful invalidation signal; file operations and the
    // explicit Refresh button invalidate/bypass them.
    private val listDirCache =
        LinkedHashMap<String, Pair<Long, List<FileEntry>>>()
    private val folderStatsCache =
        LinkedHashMap<String, Pair<Long, FolderStats>>()
    private val categoryCache =
        HashMap<CategoryKind, Pair<Long, ScanOutcome<FileEntry>>>()
    @Volatile
    private var summariesCache: Pair<Long, List<CategorySummary>>? = null

    /** Drop every cached scan/calculation (after copy/move/delete/rename). */
    fun invalidateCaches() {
        synchronized(listDirCache) { listDirCache.clear() }
        synchronized(folderStatsCache) { folderStatsCache.clear() }
        synchronized(categoryCache) { categoryCache.clear() }
        summariesCache = null
        Storage.invalidateCache()
    }

    /**
     * Direct children of [dir] only, as metadata snapshots (one stat per
     * child via BasicFileAttributes). Sorting uses the cached fields, so
     * no row ever stats the filesystem while rendering. Nested folders
     * are not touched until opened — this is the lazy-scan rule.
     */
    fun listDir(dir: File, showHidden: Boolean = true): List<FileEntry> {
        val all = try {
            dir.listFiles()
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val entries = ArrayList<FileEntry>(all.size)
        for (child in all) {
            if (!showHidden && child.name.startsWith(".")) continue
            entries.add(FileEntry.fromFile(child))
        }
        return entries.sortedWith(
            compareByDescending<FileEntry> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    /**
     * [listDir] with a small cache keyed by path + folder lastModified:
     * re-entering a folder that has not changed is instant and does not
     * re-stat every child. [forceRefresh] (the Refresh button) bypasses.
     */
    fun listDirCached(
        dir: File,
        forceRefresh: Boolean = false,
        showHidden: Boolean = false,
        shouldContinue: () -> Boolean = { true },
    ): ScanOutcome<FileEntry> {
        val cacheKey = dir.absolutePath +
            if (showHidden) "|hidden" else "|visible"
        val dirModified = try {
            dir.lastModified()
        } catch (e: Exception) {
            0L
        }
        if (!forceRefresh) {
            synchronized(listDirCache) {
                listDirCache[cacheKey]?.let { (at, entries) ->
                    if (at == dirModified) {
                        return ScanOutcome(entries, partial = false, visited = entries.size)
                    }
                }
            }
        }
        if (!shouldContinue()) return ScanOutcome(emptyList(), partial = true)
        val entries = listDir(dir, showHidden = showHidden)
        synchronized(listDirCache) {
            listDirCache[cacheKey] = dirModified to entries
            while (listDirCache.size > 24) {
                listDirCache.remove(listDirCache.keys.first())
            }
        }
        return ScanOutcome(entries, partial = false, visited = entries.size)
    }

    fun childCount(dir: File): Int = try {
        dir.list()?.size ?: 0
    } catch (e: Exception) {
        0
    }

    /**
     * Folder file/folder counts + total size in ONE walk, computed only
     * on demand (Details dialog), cached by path + folder lastModified.
     * Symlink loops are entered once; unreadable dirs are skipped; the
     * visited cap reports [FolderStats.partial] honestly.
     */
    fun folderStats(
        dir: File,
        shouldContinue: () -> Boolean = { true },
    ): FolderStats {
        val dirModified = try {
            dir.lastModified()
        } catch (e: Exception) {
            0L
        }
        synchronized(folderStatsCache) {
            folderStatsCache[dir.absolutePath]?.let { (at, stats) ->
                if (at == dirModified) return stats
            }
        }
        var files = 0
        var folders = 0
        var bytes = 0L
        var visited = 0
        var partial = false
        val seenDirs = HashSet<String>()
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED) {
                partial = true
                break
            }
            if (visited % 512 == 0 && !shouldContinue()) {
                partial = true
                break
            }
            val current = stack.removeLast()
            val canonical = try {
                current.canonicalPath
            } catch (e: Exception) {
                current.absolutePath
            }
            if (!seenDirs.add(canonical)) continue
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                visited++
                val entry = FileEntry.fromFile(child)
                if (entry.isDirectory) {
                    folders++
                    stack.addLast(child)
                } else {
                    files++
                    bytes += entry.size.coerceAtLeast(0L)
                }
            }
        }
        val stats = FolderStats(files, folders, bytes, partial)
        if (!partial) {
            synchronized(folderStatsCache) {
                folderStatsCache[dir.absolutePath] = dirModified to stats
                while (folderStatsCache.size > 32) {
                    folderStatsCache.remove(folderStatsCache.keys.first())
                }
            }
        }
        return stats
    }

    /** True for dirs the cleaner/category scans must never descend into. */
    fun isProtectedDir(file: File): Boolean {
        val name = file.name
        val parentName = file.parentFile?.name
        // Android/data and Android/obb hold other apps' private data.
        if ((name == "data" || name == "obb") && parentName == "Android") return true
        // Recycle Bin contents are deleted files: never aggregate them.
        if (name == Trash.TRASH_DIR_NAME) return true
        return false
    }

    private fun isProtectedPath(path: String): Boolean =
        path.contains("/Android/data/") || path.contains("/Android/obb/") ||
            Trash.isTrashPath(path)

    /**
     * Walk [roots] collecting files matching [predicate] as metadata
     * snapshots (one stat per visited child; sizes are already in the
     * entry, so callers never stat again). Aggregation scan rules apply
     * (see the section comment): protected dirs, hidden entries,
     * optional .nomedia, symlink-loop guard, depth + visited + result
     * caps with a partial flag, and cancellation via [shouldContinue].
     */
    fun walkEntries(
        roots: List<File>,
        limit: Int = MAX_CATEGORY_RESULTS,
        skipHidden: Boolean = true,
        respectNomedia: Boolean = false,
        maxDepth: Int = MAX_WALK_DEPTH,
        shouldContinue: () -> Boolean = { true },
        onProgress: ((Int) -> Unit)? = null,
        predicate: (FileEntry) -> Boolean,
    ): ScanOutcome<FileEntry> {
        val results = mutableListOf<FileEntry>()
        val rootPaths = roots.mapTo(HashSet()) { it.absolutePath }
        val seenDirs = HashSet<String>()
        var visited = 0
        var partial = false
        // (dir, depth, isExplicitRoot)
        val stack = ArrayDeque<Triple<File, Int, Boolean>>()
        roots.forEach { root ->
            val isDir = try {
                root.isDirectory
            } catch (e: Exception) {
                false
            }
            if (isDir) stack.addLast(Triple(root, 0, true))
        }
        while (stack.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED || results.size >= limit) {
                partial = true
                break
            }
            if (visited % 256 == 0 && !shouldContinue()) {
                partial = true
                break
            }
            val (current, depth, isRoot) = stack.removeLast()
            val canonical = try {
                current.canonicalPath
            } catch (e: Exception) {
                current.absolutePath
            }
            if (!seenDirs.add(canonical)) continue // symlink loop / revisit
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue // unreadable dir: skip silently
            if (respectNomedia && !isRoot &&
                children.any { it.name == ".nomedia" }
            ) {
                continue
            }
            for (child in children) {
                visited++
                if (visited > MAX_SCAN_VISITED || results.size >= limit) {
                    partial = true
                    break
                }
                if (onProgress != null && visited % 500 == 0) {
                    onProgress(visited)
                }
                val entry = FileEntry.fromFile(child)
                if (entry.isDirectory) {
                    if (isProtectedDir(child)) continue
                    if (skipHidden && child.name.startsWith(".") &&
                        child.absolutePath !in rootPaths
                    ) continue
                    if (depth + 1 <= maxDepth) {
                        stack.addLast(Triple(child, depth + 1, false))
                    } else {
                        partial = true
                    }
                } else {
                    if (skipHidden && child.name.startsWith(".")) continue
                    if (predicate(entry)) results.add(entry)
                }
            }
        }
        return ScanOutcome(results, partial, visited)
    }

    /** File-based wrapper over [walkEntries] for existing callers. */
    fun walkFiles(
        roots: List<File>,
        limit: Int = MAX_CATEGORY_RESULTS,
        skipHidden: Boolean = true,
        onProgress: ((Int) -> Unit)? = null,
        predicate: (File) -> Boolean,
    ): List<File> = walkEntries(
        roots = roots,
        limit = limit,
        skipHidden = skipHidden,
        onProgress = onProgress,
    ) { entry -> predicate(entry.file) }.items.map { it.file }

    /**
     * MediaStore query built straight from the cursor — path, size,
     * modified time and display name come from the provider, so there is
     * no File.exists()/stat per row. Protected (Android/data, Android/obb)
     * and hidden-segment paths are excluded in the selection itself.
     * Empty outcome on any failure.
     */
    private fun mediaStoreEntries(
        context: Context,
        collection: Uri,
        selection: String? = null,
        selectionArgs: Array<String>? = null,
        sortOrder: String = MediaStore.MediaColumns.DATE_MODIFIED + " DESC",
        shouldContinue: () -> Boolean = { true },
    ): ScanOutcome<FileEntry> {
        val entries = mutableListOf<FileEntry>()
        val seenPaths = HashSet<String>()
        var partial = false
        val guardSelection =
            "${MediaStore.MediaColumns.DATA} NOT LIKE ? AND " +
                "${MediaStore.MediaColumns.DATA} NOT LIKE ? AND " +
                "${MediaStore.MediaColumns.DATA} NOT LIKE ?"
        val guardArgs = arrayOf(
            "%/Android/data/%", "%/Android/obb/%", "%/.%"
        )
        val fullSelection = if (selection.isNullOrEmpty()) {
            guardSelection
        } else {
            "($selection) AND $guardSelection"
        }
        val fullArgs = (selectionArgs ?: emptyArray()) + guardArgs
        try {
            val projection = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DISPLAY_NAME,
            )
            context.contentResolver.query(
                collection,
                projection,
                fullSelection,
                fullArgs,
                sortOrder
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (dataIdx < 0) return@use
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modifiedIdx =
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val nameIdx =
                    cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                var rows = 0
                while (cursor.moveToNext()) {
                    rows++
                    if (rows % 512 == 0 && !shouldContinue()) {
                        partial = true
                        break
                    }
                    if (entries.size >= MAX_CATEGORY_RESULTS) {
                        partial = true
                        break
                    }
                    val path = cursor.getString(dataIdx) ?: continue
                    if (path.isEmpty() || isProtectedPath(path)) continue
                    if (!seenPaths.add(path)) continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotEmpty() }
                        ?: path.substringAfterLast('/')
                    entries.add(
                        FileEntry(
                            name = name,
                            path = path,
                            isDirectory = false,
                            size = if (sizeIdx >= 0) {
                                cursor.getLong(sizeIdx).coerceAtLeast(0L)
                            } else 0L,
                            // DATE_MODIFIED is in seconds.
                            lastModified = if (modifiedIdx >= 0) {
                                cursor.getLong(modifiedIdx) * 1000L
                            } else 0L,
                            kind = FileTypes.kindFromName(name),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // No permission / provider error: caller may fall back to a walk.
        }
        return ScanOutcome(entries, partial, entries.size)
    }

    /** MIME types for the Documents category (documents + plain-text types). */
    private val documentMimeTypes = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text",
        "application/rtf",
        "text/rtf",
        "application/epub+zip",
        "text/plain",
        "text/markdown",
        "text/csv",
        "application/json",
        "text/xml",
        "application/xml",
        "text/html",
    )

    private fun documentsSelection(): Pair<String, Array<String>> {
        val extensions = (FileTypes.docExt + FileTypes.textExt).toList()
        val mimePlaceholders = documentMimeTypes.joinToString(",") { "?" }
        val likeClauses = extensions.joinToString(" OR ") {
            "${MediaStore.MediaColumns.DATA} LIKE ?"
        }
        val selection = "(${MediaStore.MediaColumns.MIME_TYPE} IN ($mimePlaceholders)" +
            " OR $likeClauses)"
        val args = documentMimeTypes + extensions.map { "%.$it" }.toTypedArray()
        return selection to args
    }

    /**
     * Category contents with a partial flag. MediaStore first for every
     * kind (fast, works with media permission alone, .nomedia already
     * respected by Android's indexer); only when MediaStore returns
     * nothing AND all-files access is granted does it fall back to a
     * bounded filesystem walk (media kinds respect .nomedia there too).
     * Results are cached for 30 s; [forceRefresh] bypasses. Never throws.
     */
    fun categoryOutcome(
        context: Context,
        kind: CategoryKind,
        roots: List<File>,
        forceRefresh: Boolean = false,
        shouldContinue: () -> Boolean = { true },
    ): ScanOutcome<FileEntry> {
        if (!forceRefresh) {
            synchronized(categoryCache) {
                categoryCache[kind]?.let { (at, outcome) ->
                    if (System.currentTimeMillis() - at < 30_000L) {
                        return outcome
                    }
                }
            }
        }
        val outcome = computeCategory(context, kind, roots, shouldContinue)
        if (!outcome.partial) {
            synchronized(categoryCache) {
                categoryCache[kind] = System.currentTimeMillis() to outcome
            }
        }
        return outcome
    }

    fun category(
        context: Context,
        kind: CategoryKind,
        roots: List<File>,
    ): List<FileEntry> = categoryOutcome(context, kind, roots).items

    private fun computeCategory(
        context: Context,
        kind: CategoryKind,
        roots: List<File>,
        shouldContinue: () -> Boolean,
    ): ScanOutcome<FileEntry> {
        // Pre-API-29 there is no Downloads collection: direct children of
        // the Download folders only (no recursive walk).
        if (kind == CategoryKind.DOWNLOADS && Build.VERSION.SDK_INT < 29) {
            val items = roots
                .flatMap { listDir(File(it, "Download"), showHidden = false) }
                .filter { !it.isDirectory }
                .sortedByDescending { it.lastModified }
                .take(MAX_CATEGORY_RESULTS)
            return ScanOutcome(items, partial = false, visited = items.size)
        }

        val filesUri = MediaStore.Files.getContentUri("external")
        val fromStore: ScanOutcome<FileEntry> = when (kind) {
            CategoryKind.IMAGES -> mediaStoreEntries(
                context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                shouldContinue = shouldContinue,
            )
            CategoryKind.VIDEOS -> mediaStoreEntries(
                context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                shouldContinue = shouldContinue,
            )
            CategoryKind.AUDIO -> mediaStoreEntries(
                context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                shouldContinue = shouldContinue,
            )
            CategoryKind.DOWNLOADS -> mediaStoreEntries(
                context, MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                shouldContinue = shouldContinue,
            )
            CategoryKind.DOCUMENTS -> {
                val (selection, args) = documentsSelection()
                mediaStoreEntries(
                    context, filesUri, selection, args,
                    shouldContinue = shouldContinue,
                )
            }
            CategoryKind.LARGE -> mediaStoreEntries(
                context,
                filesUri,
                "${MediaStore.MediaColumns.SIZE} >= ?",
                arrayOf(LARGE_FILE_MIN_BYTES.toString()),
                sortOrder = MediaStore.MediaColumns.SIZE + " DESC",
                shouldContinue = shouldContinue,
            )
        }
        if (fromStore.items.isNotEmpty()) {
            return if (kind == CategoryKind.LARGE) {
                ScanOutcome(
                    fromStore.items.sortedByDescending { it.size }.take(300),
                    partial = fromStore.partial || fromStore.items.size > 300,
                    visited = fromStore.visited,
                )
            } else {
                fromStore
            }
        }
        if (!Storage.hasAllFilesAccess()) {
            return ScanOutcome(emptyList(), partial = fromStore.partial)
        }

        // Bounded walk fallback (all-files access only).
        if (kind == CategoryKind.LARGE) {
            val walked = walkEntries(
                roots,
                limit = MAX_SCAN_VISITED,
                shouldContinue = shouldContinue,
            ) { entry -> entry.size >= LARGE_FILE_MIN_BYTES }
            val sorted = walked.items.sortedByDescending { it.size }
            return ScanOutcome(
                sorted.take(300),
                partial = walked.partial || sorted.size > 300,
                visited = walked.visited,
            )
        }
        val downloadDirs = roots.map { File(it, "Download") }
            .filter { it.isDirectory }
        val walked = when (kind) {
            CategoryKind.IMAGES -> walkEntries(
                roots, respectNomedia = true, shouldContinue = shouldContinue,
            ) { FileTypes.extFromName(it.name) in FileTypes.imageExt }
            CategoryKind.VIDEOS -> walkEntries(
                roots, respectNomedia = true, shouldContinue = shouldContinue,
            ) { FileTypes.extFromName(it.name) in FileTypes.videoExt }
            CategoryKind.AUDIO -> walkEntries(
                roots, respectNomedia = true, shouldContinue = shouldContinue,
            ) { FileTypes.extFromName(it.name) in FileTypes.audioExt }
            CategoryKind.DOCUMENTS -> walkEntries(
                roots, shouldContinue = shouldContinue,
            ) {
                val e = FileTypes.extFromName(it.name)
                e in FileTypes.docExt || e in FileTypes.textExt
            }
            CategoryKind.DOWNLOADS -> {
                if (downloadDirs.isEmpty()) {
                    ScanOutcome(emptyList())
                } else {
                    walkEntries(
                        downloadDirs, shouldContinue = shouldContinue,
                    ) { true }
                }
            }
            CategoryKind.LARGE -> ScanOutcome(emptyList()) // handled above
        }
        return ScanOutcome(
            walked.items.sortedByDescending { it.lastModified },
            partial = walked.partial,
            visited = walked.visited,
        )
    }

    /**
     * Home-tile category counts + total sizes in ONE MediaStore pass
     * (path + size columns only, classified by extension in memory).
     * Cached for 60 s, cancellable, row-capped. Counts are MediaStore's
     * view: protected/hidden/.nomedia content is excluded by the same
     * rules as the category lists. Empty on any failure — the tiles
     * simply show no numbers then.
     */
    fun categorySummaries(
        context: Context,
        shouldContinue: () -> Boolean = { true },
    ): List<CategorySummary> {
        summariesCache?.let { (at, summaries) ->
            if (System.currentTimeMillis() - at < 60_000L) return summaries
        }
        val counts = HashMap<CategoryKind, Int>()
        val sizes = HashMap<CategoryKind, Long>()
        fun add(kind: CategoryKind, size: Long) {
            counts[kind] = (counts[kind] ?: 0) + 1
            sizes[kind] = (sizes[kind] ?: 0L) + size.coerceAtLeast(0L)
        }
        var rows = 0
        try {
            val projection = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.SIZE,
            )
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                "${MediaStore.MediaColumns.DATA} NOT LIKE ? AND " +
                    "${MediaStore.MediaColumns.DATA} NOT LIKE ? AND " +
                    "${MediaStore.MediaColumns.DATA} NOT LIKE ?",
                arrayOf("%/Android/data/%", "%/Android/obb/%", "%/.%"),
                null,
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                if (dataIdx < 0) return@use
                while (cursor.moveToNext() && rows < 120_000) {
                    rows++
                    if (rows % 1024 == 0 && !shouldContinue()) break
                    val path = cursor.getString(dataIdx) ?: continue
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val name = path.substringAfterLast('/')
                    when (FileTypes.extFromName(name)) {
                        in FileTypes.imageExt -> add(CategoryKind.IMAGES, size)
                        in FileTypes.videoExt -> add(CategoryKind.VIDEOS, size)
                        in FileTypes.audioExt -> add(CategoryKind.AUDIO, size)
                        in FileTypes.docExt, in FileTypes.textExt ->
                            add(CategoryKind.DOCUMENTS, size)
                    }
                    if (path.contains("/Download/") ||
                        path.contains("/Downloads/")
                    ) {
                        add(CategoryKind.DOWNLOADS, size)
                    }
                }
            }
        } catch (e: Exception) {
            // No permission / provider error: tiles show no numbers.
        }
        val summaries = CategoryKind.entries.map { kind ->
            CategorySummary(kind, counts[kind] ?: 0, sizes[kind] ?: 0L)
        }
        if (rows > 0) {
            summariesCache = System.currentTimeMillis() to summaries
        }
        return summaries
    }

    /**
     * Recursive name search under [root], bounded (depth 8, 500 results,
     * visited cap), breadth-first so shallower matches come first.
     * Protected dirs are never entered and symlink loops are entered
     * once; hidden files ARE found (the user is searching a folder they
     * opened). Cancellable via [shouldContinue]; partial is reported.
     * On-demand only — call from a background dispatcher.
     */
    fun searchOutcome(
        root: File,
        query: String,
        showHidden: Boolean = false,
        shouldContinue: () -> Boolean = { true },
    ): ScanOutcome<FileEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return ScanOutcome(emptyList())
        val found = mutableListOf<Pair<Int, FileEntry>>()
        var visited = 0
        var partial = false
        val seenDirs = HashSet<String>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.addLast(root to 0)
        while (queue.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED || found.size >= 500) {
                partial = true
                break
            }
            if (!shouldContinue()) {
                partial = true
                break
            }
            val (current, depth) = queue.removeFirst()
            val canonical = try {
                current.canonicalPath
            } catch (e: Exception) {
                current.absolutePath
            }
            if (!seenDirs.add(canonical)) continue
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (visited > MAX_SCAN_VISITED || found.size >= 500) {
                    partial = true
                    break
                }
                // Recycle Bin is never searched; dot-files follow the
                // user's "Show hidden files" toggle.
                if (child.name == Trash.TRASH_DIR_NAME) continue
                if (!showHidden && child.name.startsWith(".")) continue
                visited++
                val childDepth = depth + 1
                val entry = FileEntry.fromFile(child)
                if (child.name.lowercase(Locale.ROOT).contains(q)) {
                    found.add(childDepth to entry)
                }
                if (entry.isDirectory && childDepth < 8 &&
                    !isProtectedDir(child)
                ) {
                    queue.addLast(child to childDepth)
                }
            }
        }
        val items = found
            .sortedWith(
                compareBy<Pair<Int, FileEntry>> { it.first }
                    .thenByDescending { it.second.isDirectory }
                    .thenBy { it.second.name.lowercase(Locale.ROOT) }
            )
            .map { it.second }
        return ScanOutcome(items, partial, visited)
    }

    fun search(root: File, query: String): List<FileEntry> =
        searchOutcome(root, query).items
}


// ---------------------------------------------------------------------------
// File operations (all return a human-readable result; never throw)
// ---------------------------------------------------------------------------

data class OpResult(val success: Int, val failed: Int, val message: String)

object FileOps {

    /**
     * Monotonic, throttled progress emitter. Percent is byte-based when
     * [totalBytes] > 0, otherwise item-count based; it is capped at 99
     * until [finish] so 100 means the operation is really done. Callbacks
     * fire only when percent or the completed-item count changes.
     */
    private class ProgressTracker(
        private val verb: String,
        private val totalItems: Int,
        private val totalBytes: Long,
        private val onProgress: ((OpProgress) -> Unit)?,
    ) {
        private var completedItems = 0
        private var doneBytes = 0L
        private var lastPercent = -1
        private var lastCurrent = -1
        var currentName: String = ""

        fun start() = emit(force = true)

        fun addBytes(count: Long) {
            if (count <= 0) return
            doneBytes += count
            emit()
        }

        /** Mark one top-level item done, optionally crediting its bytes
         *  (used for instant rename-moves that copy no bytes). */
        fun completeItem(creditBytes: Long = 0L) {
            completedItems++
            if (creditBytes > 0) doneBytes += creditBytes
            emit()
        }

        fun finish() {
            completedItems = totalItems
            emit(force = true, finished = true)
        }

        private fun emit(force: Boolean = false, finished: Boolean = false) {
            val callback = onProgress ?: return
            val rawPercent = when {
                finished -> 100
                totalBytes > 0 -> (doneBytes * 100 / totalBytes).toInt()
                totalItems > 0 -> completedItems * 100 / totalItems
                else -> 0
            }
            val percent = maxOf(lastPercent, rawPercent.coerceIn(0, if (finished) 100 else 99))
            if (!force && percent == lastPercent && completedItems == lastCurrent) return
            lastPercent = percent
            lastCurrent = completedItems
            callback(OpProgress(verb, completedItems, totalItems, percent, currentName))
        }
    }

    /** Total bytes of [file] (walking folders once). Part of the operation
     *  itself, so this cost is acceptable for honest byte progress. */
    fun treeSize(file: File): Long {
        if (!file.isDirectory) return file.length().coerceAtLeast(0L)
        var total = 0L
        var visited = 0
        val seenDirs = HashSet<String>()
        val stack = ArrayDeque<File>()
        stack.addLast(file)
        while (stack.isNotEmpty()) {
            if (++visited > 1_000_000) break
            val current = stack.removeLast()
            if (current.isDirectory) {
                val canonical = try {
                    current.canonicalPath
                } catch (e: Exception) {
                    current.absolutePath
                }
                if (!seenDirs.add(canonical)) continue
                val children = try {
                    current.listFiles()
                } catch (e: Exception) {
                    null
                } ?: continue
                for (child in children) stack.addLast(child)
            } else {
                total += current.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return candidate
    }

    private fun copyRecursive(src: File, destDir: File, tracker: ProgressTracker?): Boolean {
        // Never copy a folder into itself.
        val srcPath = src.absolutePath
        val destPath = destDir.absolutePath
        if (src.isDirectory && (destPath == srcPath || destPath.startsWith("$srcPath/"))) {
            return false
        }
        val target = uniqueTarget(destDir, src.name)
        return try {
            if (src.isDirectory) {
                if (!target.mkdirs() && !target.isDirectory) return false
                val children = src.listFiles() ?: return false
                var ok = true
                for (child in children) {
                    if (!copyRecursive(child, target, tracker)) ok = false
                }
                ok
            } else {
                tracker?.currentName = src.name
                src.inputStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            tracker?.addBytes(read.toLong())
                        }
                    }
                }
                target.setLastModified(src.lastModified())
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Copy [src] to the exact [target] path (file or folder tree).
     * Never overwrites: returns false if [target] already exists.
     * Streamed in 64 KB chunks, so large files never load into RAM.
     * Used by Recycle Bin / Vault cross-volume moves.
     */
    fun copyToExact(src: File, target: File): Boolean {
        if (target.exists()) return false
        return try {
            if (src.isDirectory) {
                if (!target.mkdirs() && !target.isDirectory) return false
                var ok = true
                for (child in src.listFiles() ?: emptyArray()) {
                    if (!copyToExact(child, File(target, child.name))) {
                        ok = false
                    }
                }
                ok
            } else {
                target.parentFile?.mkdirs()
                src.inputStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                target.setLastModified(src.lastModified())
                target.length() == src.length()
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Move [src] to the exact [target] path: instant rename on the
     * same volume, otherwise copy-then-delete (source is deleted only
     * after the copy succeeds). Never overwrites an existing target.
     */
    fun moveToExact(src: File, target: File): Boolean {
        if (target.exists()) return false
        target.parentFile?.mkdirs()
        val renamed = try {
            src.renameTo(target)
        } catch (e: Exception) {
            false
        }
        if (renamed) return true
        return copyToExact(src, target) && deleteRecursive(src)
    }

    fun copy(
        files: List<File>,
        destDir: File,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        onProgress?.invoke(OpProgress("Copying", 0, files.size, 0, ""))
        val tracker = onProgress?.let {
            ProgressTracker("Copying", files.size, files.sumOf { f -> treeSize(f) }, it)
        }
        tracker?.start()
        var ok = 0
        var fail = 0
        for (file in files) {
            tracker?.currentName = file.name
            if (copyRecursive(file, destDir, tracker)) ok++ else fail++
            tracker?.completeItem()
        }
        tracker?.finish()
        return OpResult(ok, fail, resultMessage("Copied", ok, fail))
    }

    fun move(
        files: List<File>,
        destDir: File,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        onProgress?.invoke(OpProgress("Moving", 0, files.size, 0, ""))
        val itemSizes = if (onProgress != null) files.map { treeSize(it) } else emptyList()
        val tracker = onProgress?.let {
            ProgressTracker("Moving", files.size, itemSizes.sum(), it)
        }
        tracker?.start()
        var ok = 0
        var fail = 0
        files.forEachIndexed { index, src ->
            tracker?.currentName = src.name
            val sameParent = src.parentFile?.absolutePath == destDir.absolutePath
            if (sameParent) {
                fail++
                tracker?.completeItem()
                return@forEachIndexed
            }
            val target = uniqueTarget(destDir, src.name)
            val renamed = try {
                src.renameTo(target)
            } catch (e: Exception) {
                false
            }
            when {
                renamed -> {
                    ok++
                    // Instant rename copies no bytes: credit the item size
                    // so byte percent still advances honestly per item.
                    tracker?.completeItem(itemSizes.getOrElse(index) { 0L })
                }
                copyRecursive(src, destDir, tracker) && deleteRecursive(src) -> {
                    ok++
                    tracker?.completeItem()
                }
                else -> {
                    fail++
                    tracker?.completeItem()
                }
            }
        }
        tracker?.finish()
        return OpResult(ok, fail, resultMessage("Moved", ok, fail))
    }

    fun deleteRecursive(file: File): Boolean {
        return try {
            if (file.isDirectory) {
                file.listFiles()?.forEach { deleteRecursive(it) }
            }
            !file.exists() || file.delete()
        } catch (e: Exception) {
            false
        }
    }

    fun delete(
        files: List<File>,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        val tracker = onProgress?.let {
            ProgressTracker("Deleting", files.size, 0L, it)
        }
        tracker?.start()
        var ok = 0
        var fail = 0
        for (file in files) {
            tracker?.currentName = file.name
            if (deleteRecursive(file)) ok++ else fail++
            tracker?.completeItem()
        }
        tracker?.finish()
        return OpResult(ok, fail, resultMessage("Deleted", ok, fail))
    }

    private fun resultMessage(verb: String, ok: Int, fail: Int): String = when {
        fail == 0 -> "$verb $ok item(s) ✓"
        ok == 0 -> "$verb failed — check permission or file lock"
        else -> "$verb $ok item(s), $fail failed"
    }

    fun rename(file: File, newName: String): OpResult {
        val clean = newName.trim()
        if (clean.isEmpty() || clean.contains('/') || clean == "." || clean == "..") {
            return OpResult(0, 1, "Invalid name — '/' is not allowed")
        }
        val parent = file.parentFile ?: return OpResult(0, 1, "Rename failed")
        val target = File(parent, clean)
        if (target.exists()) return OpResult(0, 1, "A file with this name already exists")
        val ok = try {
            file.renameTo(target)
        } catch (e: Exception) {
            false
        }
        return if (ok) OpResult(1, 0, "Renamed ✓") else OpResult(0, 1, "Rename failed")
    }

    fun newFolder(parent: File, name: String): OpResult {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/')) {
            return OpResult(0, 1, "Invalid name — '/' is not allowed")
        }
        val dir = File(parent, clean)
        if (dir.exists()) return OpResult(0, 1, "A folder/file with this name already exists")
        val ok = try {
            dir.mkdirs()
        } catch (e: Exception) {
            false
        }
        return if (ok) OpResult(1, 0, "Folder created ✓") else OpResult(0, 1, "Could not create folder")
    }

    // -- Intents ------------------------------------------------------------

    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    fun share(context: Context, files: List<File>) {
        try {
            val uris = ArrayList(files.filter { it.isFile }.map { uriFor(context, it) })
            if (uris.isEmpty()) return
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = FileTypes.mime(files.first { it.isFile })
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Share"))
        } catch (e: Exception) {
            // No app to share with; caller shows its own message if needed.
        }
    }

    fun openWith(context: Context, file: File): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriFor(context, file), FileTypes.mime(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open with"))
            true
        } catch (e: Exception) {
            false
        }
    }

    fun installApk(context: Context, file: File): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriFor(context, file), "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}

// ---------------------------------------------------------------------------
// Thumbnails (no Coil — bounded LruCache + downsampling, low-RAM friendly)
// ---------------------------------------------------------------------------

object Thumbnails {
    private val cache: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
            .coerceIn(4 * 1024, 32 * 1024)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    /** Call on IO dispatcher. Returns null when no thumbnail is possible. */
    fun load(file: File, sizePx: Int = 96): Bitmap? =
        loadInternal(file.absolutePath, file.lastModified(), FileTypes.kind(file), sizePx)

    /** Entry-based load: uses the cached metadata, no extra stat for the key. */
    fun load(entry: FileEntry, sizePx: Int = 96): Bitmap? =
        loadInternal(entry.path, entry.lastModified, entry.kind, sizePx)

    /**
     * WhatsApp Cleaner thumbnails (v1.1.0): many WhatsApp files have
     * no extension (hash-named shared/sticker blobs), so kind-from-name
     * cannot tell they are images. Try a sampled image decode first,
     * then a video thumbnail. Same bounded cache, same low-RAM rules;
     * returns null quickly for files that are neither.
     */
    fun loadAny(file: File, sizePx: Int = 96): Bitmap? {
        val modified = try { file.lastModified() } catch (e: Exception) { 0L }
        val k = "${file.absolutePath}|$modified|any$sizePx"
        cache.get(k)?.let { return it }
        val bmp = try {
            decodeSampled(file, sizePx) ?: videoThumb(file, sizePx)
        } catch (e: Exception) {
            null
        } ?: return null
        cache.put(k, bmp)
        return bmp
    }

    private fun loadInternal(
        path: String,
        lastModified: Long,
        kind: FileKind,
        sizePx: Int,
    ): Bitmap? {
        val k = "$path|$lastModified|$sizePx"
        cache.get(k)?.let { return it }
        val file = File(path)
        val bmp = try {
            when (kind) {
                FileKind.IMAGE -> decodeSampled(file, sizePx)
                FileKind.VIDEO -> videoThumb(file, sizePx)
                FileKind.AUDIO -> audioArt(file, sizePx)
                else -> null
            }
        } catch (e: Exception) {
            null
        } ?: return null
        cache.put(k, bmp)
        return bmp
    }

    fun decodeSampled(file: File, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx &&
            bounds.outHeight / (sample * 2) >= maxPx
        ) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun videoThumb(file: File, sizePx: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= 29) {
            try {
                ThumbnailUtils.createVideoThumbnail(file, Size(sizePx, sizePx), null)
            } catch (e: Exception) {
                null
            }
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(
                file.absolutePath,
                MediaStore.Video.Thumbnails.MINI_KIND
            )
        }
    }

    private fun audioArt(file: File, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val bytes = retriever.embeddedPicture ?: return null
            // Decode sampled: embedded art can be several megapixels and
            // decoding it full-size just to shrink it wastes RAM/time.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx &&
                bounds.outHeight / (sample * 2) >= sizePx
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun imageDimensions(file: File): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth > 0) "${bounds.outWidth} × ${bounds.outHeight}" else null
        } catch (e: Exception) {
            null
        }
    }
}
