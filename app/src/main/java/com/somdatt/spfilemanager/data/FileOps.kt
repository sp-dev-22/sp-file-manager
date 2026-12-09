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

    fun kind(file: File): FileKind {
        if (file.isDirectory) return FileKind.FOLDER
        return when (ext(file)) {
            in imageExt -> FileKind.IMAGE
            in videoExt -> FileKind.VIDEO
            in audioExt -> FileKind.AUDIO
            "pdf" -> FileKind.PDF
            in textExt -> FileKind.TEXT
            "apk" -> FileKind.APK
            in archiveExt -> FileKind.ARCHIVE
            else -> FileKind.OTHER
        }
    }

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
     * Folder listing. Hidden-file filtering ka ek hi central point hai ye
     * (v1.1 Hide Files yahin se lagega); v1.0 me sab dikhta hai.
     */
    fun listDir(dir: File, showHidden: Boolean = true): List<File> {
        val all = try {
            dir.listFiles()?.toList()
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val children = if (showHidden) all
        else all.filter { !it.name.startsWith(".") }
        return children.sortedWith(
            compareByDescending<File> { it.isDirectory }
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
                    current.absolutePath !in roots.map { it.absolutePath }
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

    /** MediaStore query returning real paths; empty list on any failure. */
    private fun mediaStorePaths(
        context: Context,
        collection: Uri,
        selection: String? = null,
        selectionArgs: Array<String>? = null,
    ): List<File> {
        val files = mutableListOf<File>()
        try {
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                while (cursor.moveToNext() && files.size < MAX_CATEGORY_RESULTS) {
                    val path = cursor.getString(dataIdx) ?: continue
                    val f = File(path)
                    if (f.exists()) files.add(f)
                }
            }
        } catch (e: Exception) {
            // No permission / provider error: caller falls back to a walk.
        }
        return files
    }

    /**
     * Category contents. MediaStore first for image/video/audio/downloads
     * (fast, works with media permission alone); filesystem walk as fallback
     * and for documents/APK/large. Never throws.
     */
    fun category(context: Context, kind: CategoryKind, roots: List<File>): List<File> {
        val fromStore: List<File> = when (kind) {
            CategoryKind.IMAGES -> mediaStorePaths(
                context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.VIDEOS -> mediaStorePaths(
                context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.AUDIO -> mediaStorePaths(
                context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            )
            CategoryKind.DOWNLOADS ->
                if (Build.VERSION.SDK_INT >= 29) {
                    mediaStorePaths(context, MediaStore.Downloads.EXTERNAL_CONTENT_URI)
                } else emptyList()
            else -> emptyList()
        }
        if (fromStore.isNotEmpty()) return fromStore

        val walked = when (kind) {
            CategoryKind.IMAGES -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.imageExt }
            CategoryKind.VIDEOS -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.videoExt }
            CategoryKind.AUDIO -> walkFiles(roots) { FileTypes.ext(it) in FileTypes.audioExt }
            CategoryKind.DOCUMENTS -> walkFiles(roots) {
                FileTypes.ext(it) in FileTypes.docExt || FileTypes.ext(it) in FileTypes.textExt
            }
            CategoryKind.APK -> walkFiles(roots) { FileTypes.ext(it) == "apk" }
            CategoryKind.DOWNLOADS -> {
                val downloadDirs = roots.map { File(it, "Download") }.filter { it.isDirectory }
                if (downloadDirs.isEmpty()) emptyList()
                else walkFiles(downloadDirs) { true }
            }
            CategoryKind.LARGE -> walkFiles(roots, limit = MAX_SCAN_VISITED) {
                it.length() >= LARGE_FILE_MIN_BYTES
            }
        }
        return if (kind == CategoryKind.LARGE) {
            walked.sortedByDescending { it.length() }.take(300)
        } else {
            walked.sortedByDescending { it.lastModified() }.take(MAX_CATEGORY_RESULTS)
        }
    }

    /** Recursive name search under [root], bounded depth/results. */
    fun search(root: File, query: String): List<File> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val results = mutableListOf<File>()
        var visited = 0
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        while (stack.isNotEmpty()) {
            if (visited > MAX_SCAN_VISITED || results.size >= 500) break
            val (current, depth) = stack.removeLast()
            visited++
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (child.name.lowercase(Locale.ROOT).contains(q)) results.add(child)
                if (child.isDirectory && depth < 8 && !isProtectedDir(child)) {
                    stack.addLast(child to depth + 1)
                }
            }
        }
        return results.sortedWith(
            compareByDescending<File> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }
}

// ---------------------------------------------------------------------------
// File operations (all return a human-readable result; never throw)
// ---------------------------------------------------------------------------

data class OpResult(val success: Int, val failed: Int, val message: String)

object FileOps {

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

    private fun copyRecursive(src: File, destDir: File): Boolean {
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
                var ok = true
                src.listFiles()?.forEach { child ->
                    if (!copyRecursive(child, target)) ok = false
                }
                ok
            } else {
                src.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
                target.setLastModified(src.lastModified())
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    fun copy(files: List<File>, destDir: File): OpResult {
        var ok = 0
        var fail = 0
        files.forEach { if (copyRecursive(it, destDir)) ok++ else fail++ }
        return OpResult(ok, fail, resultMessage("Copied", ok, fail))
    }

    fun move(files: List<File>, destDir: File): OpResult {
        var ok = 0
        var fail = 0
        files.forEach { src ->
            val sameParent = src.parentFile?.absolutePath == destDir.absolutePath
            if (sameParent) {
                fail++
                return@forEach
            }
            val target = uniqueTarget(destDir, src.name)
            val renamed = try {
                src.renameTo(target)
            } catch (e: Exception) {
                false
            }
            if (renamed) {
                ok++
            } else if (copyRecursive(src, destDir) && deleteRecursive(src)) {
                ok++
            } else {
                fail++
            }
        }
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

    fun delete(files: List<File>): OpResult {
        var ok = 0
        var fail = 0
        files.forEach { if (deleteRecursive(it)) ok++ else fail++ }
        return OpResult(ok, fail, resultMessage("Deleted", ok, fail))
    }

    private fun resultMessage(verb: String, ok: Int, fail: Int): String = when {
        fail == 0 -> "$verb $ok item(s) ✓"
        ok == 0 -> "$verb failed — permission ya file lock check karo"
        else -> "$verb $ok item(s), $fail failed"
    }

    fun rename(file: File, newName: String): OpResult {
        val clean = newName.trim()
        if (clean.isEmpty() || clean.contains('/') || clean == "." || clean == "..") {
            return OpResult(0, 1, "Galat naam — '/' nahi chalega")
        }
        val parent = file.parentFile ?: return OpResult(0, 1, "Rename failed")
        val target = File(parent, clean)
        if (target.exists()) return OpResult(0, 1, "Is naam ki file pehle se hai")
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
            return OpResult(0, 1, "Galat naam — '/' nahi chalega")
        }
        val dir = File(parent, clean)
        if (dir.exists()) return OpResult(0, 1, "Is naam ka folder/file pehle se hai")
        val ok = try {
            dir.mkdirs()
        } catch (e: Exception) {
            false
        }
        return if (ok) OpResult(1, 0, "Folder ban gaya ✓") else OpResult(0, 1, "Folder nahi bana")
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
            context.startActivity(Intent.createChooser(intent, "Share karo"))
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

    private fun key(file: File, sizePx: Int): String =
        "${file.absolutePath}|${file.lastModified()}|$sizePx"

    /** Call on IO dispatcher. Returns null when no thumbnail is possible. */
    fun load(file: File, sizePx: Int = 160): Bitmap? {
        val k = key(file, sizePx)
        cache.get(k)?.let { return it }
        val bmp = try {
            when (FileTypes.kind(file)) {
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
