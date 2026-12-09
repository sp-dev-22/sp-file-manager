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
    APK("APK Files"),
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
        /** Capture metadata from [file] once (size is 0 for folders). */
        fun fromFile(file: File): FileEntry {
            val isDir = file.isDirectory
            return FileEntry(
                name = file.name,
                path = file.absolutePath,
                isDirectory = isDir,
                size = if (isDir) 0L else file.length(),
                lastModified = file.lastModified(),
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
// ---------------------------------------------------------------------------

object Scanner {
    /** Cap so a huge storage never makes a category list unusable on low RAM. */
    const val MAX_CATEGORY_RESULTS = 2000
    const val MAX_SCAN_VISITED = 80_000
    const val LARGE_FILE_MIN_BYTES = 10L * 1024 * 1024

    /**
     * Direct children of [dir] only, as metadata snapshots. Sorting uses the
     * cached fields, so no row ever stats the filesystem while rendering.
     * This is also the single central hidden-file filter point (v1.1 Hide
     * Files will hook in here); v1.0 shows everything by default.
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

    fun childCount(dir: File): Int = try {
        dir.list()?.size ?: 0
    } catch (e: Exception) {
        0
    }

    /** True for dirs the cleaner/category scans must never descend into. */
    fun isProtectedDir(file: File): Boolean {
        val name = file.name
        val parentName = file.parentFile?.name
        // Android/data and Android/obb hold other apps' private data.
        if ((name == "data" || name == "obb") && parentName == "Android") return true
        return false
    }

    private fun isProtectedPath(path: String): Boolean =
        path.contains("/Android/data/") || path.contains("/Android/obb/")

    /**
     * Walk [roots] collecting files matching [predicate]. Protected dirs
     * (Android/data, Android/obb) and hidden dirs are skipped. Bounded by
     * [MAX_SCAN_VISITED] visited entries and [limit] results.
     */
    fun walkFiles(
        roots: List<File>,
        limit: Int = MAX_CATEGORY_RESULTS,
        skipHidden: Boolean = true,
        onProgress: ((Int) -> Unit)? = null,
        predicate: (File) -> Boolean,
    ): List<File> {
        val results = mutableListOf<File>()
        val rootPaths = roots.mapTo(HashSet()) { it.absolutePath }
        var visited = 0
        val stack = ArrayDeque<File>()
        roots.forEach { if (it.exists()) stack.addLast(it) }
        while (stack.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED || results.size >= limit) break
            val current = stack.removeLast()
            visited++
            if (onProgress != null && visited % 500 == 0) onProgress(visited)
            if (current.isDirectory) {
                if (isProtectedDir(current)) continue
                if (skipHidden && current.name.startsWith(".") &&
                    current.absolutePath !in rootPaths
                ) continue
                val children = try {
                    current.listFiles()
                } catch (e: Exception) {
                    null
                } ?: continue
                for (child in children) stack.addLast(child)
            } else if (current.isFile) {
                if (skipHidden && current.name.startsWith(".")) continue
                if (predicate(current)) results.add(current)
            }
        }
        return results
    }

    /**
     * MediaStore query built straight from the cursor — path, size, modified
     * time and display name come from the provider, so there is no
     * File.exists()/stat per row. Empty list on any failure.
     */
    private fun mediaStoreEntries(
        context: Context,
        collection: Uri,
        selection: String? = null,
        selectionArgs: Array<String>? = null,
        sortOrder: String = MediaStore.MediaColumns.DATE_MODIFIED + " DESC",
    ): List<FileEntry> {
        val entries = mutableListOf<FileEntry>()
        val seenPaths = HashSet<String>()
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
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (dataIdx < 0) return@use
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modifiedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                while (cursor.moveToNext() && entries.size < MAX_CATEGORY_RESULTS) {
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
        return entries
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
     * Category contents. MediaStore first for every kind (fast, works with
     * media permission alone); only when MediaStore returns nothing AND
     * all-files access is granted does it fall back to a bounded filesystem
     * walk. Never throws.
     */
    fun category(context: Context, kind: CategoryKind, roots: List<File>): List<FileEntry> {
        // Pre-API-29 there is no Downloads collection: direct children of
        // the Download folders only (no recursive walk).
        if (kind == CategoryKind.DOWNLOADS && Build.VERSION.SDK_INT < 29) {
            return roots
                .flatMap { listDir(File(it, "Download"), showHidden = false) }
                .filter { !it.isDirectory }
                .sortedByDescending { it.lastModified }
                .take(MAX_CATEGORY_RESULTS)
        }

        val filesUri = MediaStore.Files.getContentUri("external")
        val fromStore: List<FileEntry> = when (kind) {
            CategoryKind.IMAGES -> mediaStoreEntries(
                context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.VIDEOS -> mediaStoreEntries(
                context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.AUDIO -> mediaStoreEntries(
                context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.DOWNLOADS -> mediaStoreEntries(
                context, MediaStore.Downloads.EXTERNAL_CONTENT_URI
            )
            CategoryKind.DOCUMENTS -> {
                val (selection, args) = documentsSelection()
                mediaStoreEntries(context, filesUri, selection, args)
            }
            CategoryKind.APK -> mediaStoreEntries(
                context,
                filesUri,
                "${MediaStore.MediaColumns.DATA} LIKE ?",
                arrayOf("%.apk"),
            )
            CategoryKind.LARGE -> mediaStoreEntries(
                context,
                filesUri,
                "${MediaStore.MediaColumns.SIZE} >= ?",
                arrayOf(LARGE_FILE_MIN_BYTES.toString()),
                sortOrder = MediaStore.MediaColumns.SIZE + " DESC",
            )
        }
        if (fromStore.isNotEmpty()) {
            return if (kind == CategoryKind.LARGE) {
                fromStore.sortedByDescending { it.size }.take(300)
            } else {
                fromStore.take(MAX_CATEGORY_RESULTS)
            }
        }
        if (!Storage.hasAllFilesAccess()) return emptyList()

        // Bounded walk fallback (all-files access only).
        if (kind == CategoryKind.LARGE) {
            val sizes = HashMap<String, Long>()
            val walked = walkFiles(roots, limit = MAX_SCAN_VISITED) { file ->
                val length = file.length()
                if (length >= LARGE_FILE_MIN_BYTES) {
                    sizes[file.absolutePath] = length
                    true
                } else false
            }
            return walked
                .map { file ->
                    FileEntry(
                        name = file.name,
                        path = file.absolutePath,
                        isDirectory = false,
                        size = sizes[file.absolutePath] ?: 0L,
                        lastModified = file.lastModified(),
                        kind = FileTypes.kindFromName(file.name),
                    )
                }
                .sortedByDescending { it.size }
                .take(300)
        }
        val walked = when (kind) {
            CategoryKind.IMAGES -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.imageExt }
            CategoryKind.VIDEOS -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.videoExt }
            CategoryKind.AUDIO -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.audioExt }
            CategoryKind.DOCUMENTS -> walkFiles(roots) {
                val e = FileTypes.ext(it)
                e in FileTypes.docExt || e in FileTypes.textExt
            }
            CategoryKind.APK -> walkFiles(roots) { FileTypes.ext(it) == "apk" }
            CategoryKind.DOWNLOADS -> {
                val downloadDirs = roots.map { File(it, "Download") }.filter { it.isDirectory }
                if (downloadDirs.isEmpty()) emptyList()
                else walkFiles(downloadDirs) { true }
            }
            CategoryKind.LARGE -> emptyList() // handled above
        }
        return walked
            .map { FileEntry.fromFile(it) }
            .sortedByDescending { it.lastModified }
            .take(MAX_CATEGORY_RESULTS)
    }

    /**
     * Recursive name search under [root], bounded (depth 8, 500 results).
     * Direct-children matches come first, then deeper ones. Protected dirs
     * are never entered. On-demand only — call from a background dispatcher.
     */
    fun search(root: File, query: String): List<FileEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val found = mutableListOf<Pair<Int, FileEntry>>()
        var visited = 0
        // Breadth-first so shallower matches are found (and kept) first.
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.addLast(root to 0)
        while (queue.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED || found.size >= 500) break
            val (current, depth) = queue.removeFirst()
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (visited > MAX_SCAN_VISITED || found.size >= 500) break
                visited++
                val childDepth = depth + 1
                val isDir = child.isDirectory
                if (child.name.lowercase(Locale.ROOT).contains(q)) {
                    found.add(
                        childDepth to FileEntry(
                            name = child.name,
                            path = child.absolutePath,
                            isDirectory = isDir,
                            size = if (isDir) 0L else child.length(),
                            lastModified = child.lastModified(),
                            kind = if (isDir) FileKind.FOLDER
                            else FileTypes.kindFromName(child.name),
                        )
                    )
                }
                if (isDir && childDepth < 8 && !isProtectedDir(child)) {
                    queue.addLast(child to childDepth)
                }
            }
        }
        return found
            .sortedWith(
                compareBy<Pair<Int, FileEntry>> { it.first }
                    .thenByDescending { it.second.isDirectory }
                    .thenBy { it.second.name.lowercase(Locale.ROOT) }
            )
            .map { it.second }
    }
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
    private fun treeSize(file: File): Long {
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
                if (!seenDirs.add(current.absolutePath)) continue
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

    private fun uniqueTarget(dir: File, name: String): File {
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
            val full = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            if (full.width <= sizePx && full.height <= sizePx) full
            else Bitmap.createScaledBitmap(full, sizePx, sizePx, true)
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
