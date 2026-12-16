package com.somdatt.spfilemanager.data

import android.content.Context
import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * WhatsApp Cleaner (v1.1.0), integrated from the standalone
 * SP WhatsApp Cleaner v1.0.0 that the user phone-tested on
 * 2026-12-15, with the corrections his screenshots revealed:
 *
 *  - The `Backups/` folder is NOT chat backups. It holds encrypted
 *    extras (stickers, themes/wallpapers, chat settings) such as
 *    `.webp.crypt14` files, so it is labelled "App Data Backups"
 *    and its files are never pre-selected for deletion.
 *  - Real chat backups are `Databases/msgstore*.db.crypt14`.
 *    "Old Chat Backups" lists only the dated msgstore backups
 *    older than the newest one; the newest is always kept.
 *  - Folders the standalone app lumped into "Other Media" now
 *    have their own categories: Video Notes, Sticker Packs,
 *    Backup Excluded Stickers, Wallpapers, Shared Cache
 *    (`.Shared` / `.Links`) and Thumbnails (`.Thumbs`).
 *
 * Safety rules (same as the standalone app):
 *  - Only known WhatsApp folders are entered.
 *  - Android/data and Android/obb are never touched.
 *  - The Recycle Bin folder and vault paths are never scanned.
 *  - Scanning only lists files; nothing is ever deleted here.
 *    Deletion is done by the UI through the existing Recycle Bin,
 *    after list + selection + confirmation. No auto-delete.
 */
enum class WaCategory(val label: String, val folderNames: List<String>) {
    IMAGES(
        "Images",
        listOf("WhatsApp Images", "WhatsApp Business Images"),
    ),
    VIDEOS(
        "Videos",
        listOf("WhatsApp Video", "WhatsApp Business Video"),
    ),
    VIDEO_NOTES(
        "Video Notes",
        listOf("WhatsApp Video Notes", "WhatsApp Business Video Notes"),
    ),
    AUDIO(
        "Audio",
        listOf("WhatsApp Audio", "WhatsApp Business Audio"),
    ),
    VOICE_NOTES(
        "Voice Notes",
        listOf("WhatsApp Voice Notes", "WhatsApp Business Voice Notes"),
    ),
    DOCUMENTS(
        "Documents",
        listOf("WhatsApp Documents", "WhatsApp Business Documents"),
    ),
    GIFS(
        "GIFs",
        listOf("WhatsApp Animated Gifs", "WhatsApp Business Animated Gifs"),
    ),
    STICKERS(
        "Stickers",
        listOf("WhatsApp Stickers", "WhatsApp Business Stickers"),
    ),
    STICKER_PACKS(
        "Sticker Packs",
        listOf("WhatsApp Sticker Packs", "WhatsApp Business Sticker Packs"),
    ),
    BACKUP_EXCLUDED_STICKERS(
        "Backup Excluded Stickers",
        listOf(
            "WhatsApp Backup Excluded Stickers",
            "WhatsApp Business Backup Excluded Stickers",
        ),
    ),
    PROFILE_PHOTOS(
        "Profile Photos",
        listOf("WhatsApp Profile Photos", "WhatsApp Business Profile Photos"),
    ),
    STATUS_CACHE("Status Cache", listOf(".Statuses")),
    WALLPAPERS("Wallpapers", listOf("WallPaper", "WallPapers", "Wallpaper")),
    SHARED_CACHE("Shared Cache", listOf(".Shared", ".Links")),
    THUMBNAILS("Thumbnails", listOf(".Thumbs", ".thumbnails")),
    APP_DATA_BACKUPS("App Data Backups", listOf("Backups")),
    DATABASES("Databases", listOf("Databases")),
    OTHER("Other Media", emptyList());

    companion object {
        private val byFolder: Map<String, WaCategory> = buildMap {
            for (cat in WaCategory.entries) {
                for (name in cat.folderNames) {
                    put(name.lowercase(Locale.ROOT), cat)
                }
            }
        }

        fun forFolderName(name: String): WaCategory? =
            byFolder[name.lowercase(Locale.ROOT)]
    }
}

/** Lightweight record: path/size/date/category only, no thumbnails. */
data class WaFile(
    val path: String,
    val size: Long,
    val modified: Long,
    val category: WaCategory,
    val sent: Boolean,
    val rootLabel: String,
) {
    val file: File get() = File(path)
    val name: String get() = path.substringAfterLast('/')

    /** Immediate source folder, shown in file rows. */
    val folderName: String
        get() = path.substringBeforeLast('/').substringAfterLast('/')
}

object WhatsAppCleaner {

    data class Root(val dir: File, val label: String)

    private val relativeRoots = listOf(
        "Android/media/com.whatsapp/WhatsApp" to "WhatsApp",
        "WhatsApp" to "WhatsApp (old folder)",
        "Android/media/com.whatsapp.w4b/WhatsApp Business" to
            "WhatsApp Business",
        "WhatsApp Business" to "WhatsApp Business (old folder)",
    )

    const val LARGE_MIN_BYTES = 10L * 1024 * 1024
    const val OLD_MIN_MS = 90L * 24 * 60 * 60 * 1000

    /** Internal storage plus any SD-card roots Android reports. */
    fun storageRoots(context: Context): List<File> {
        val roots = LinkedHashMap<String, File>()
        try {
            val internal = Environment.getExternalStorageDirectory()
            if (internal != null) roots[internal.absolutePath] = internal
        } catch (e: Exception) {
            // Internal storage alone is fine.
        }
        try {
            val dirs = context.getExternalFilesDirs(null)
            for (d in dirs) {
                if (d == null) continue
                val p = d.absolutePath
                val idx = p.indexOf("/Android/")
                if (idx > 0) {
                    val root = File(p.substring(0, idx))
                    roots[root.absolutePath] = root
                }
            }
        } catch (e: Exception) {
            // SD card is optional.
        }
        return roots.values.toList()
    }

    fun findRoots(context: Context): List<Root> {
        val found = LinkedHashMap<String, Root>()
        val internalPath = try {
            Environment.getExternalStorageDirectory()?.absolutePath
        } catch (e: Exception) {
            null
        }
        for (storage in storageRoots(context)) {
            for ((rel, label) in relativeRoots) {
                val dir = File(storage, rel)
                try {
                    if (dir.isDirectory) {
                        val key = try {
                            dir.canonicalPath
                        } catch (e: Exception) {
                            dir.absolutePath
                        }
                        if (!found.containsKey(key)) {
                            val where =
                                if (storage.absolutePath == internalPath) {
                                    label
                                } else {
                                    "$label (SD card)"
                                }
                            found[key] = Root(dir, where)
                        }
                    }
                } catch (e: Exception) {
                    // Skip anything we cannot stat.
                }
            }
        }
        return found.values.toList()
    }

    data class ScanResult(
        val files: List<WaFile>,
        val roots: List<Root>,
        val cancelled: Boolean,
    )

    fun scan(
        context: Context,
        shouldContinue: () -> Boolean,
        onProgress: (Int) -> Unit,
    ): ScanResult {
        val roots = findRoots(context)
        val out = ArrayList<WaFile>()
        var cancelled = false

        for (root in roots) {
            if (!shouldContinue()) {
                cancelled = true
                break
            }
            val mediaDir = File(root.dir, "Media")
            if (mediaDir.isDirectory) {
                for (child in safeList(mediaDir)) {
                    if (!shouldContinue()) {
                        cancelled = true
                        break
                    }
                    if (child.isDirectory) {
                        val cat = WaCategory.forFolderName(child.name)
                            ?: WaCategory.OTHER
                        walk(child, cat, root.label, out, shouldContinue, onProgress)
                    } else if (child.isFile && child.name != ".nomedia") {
                        out.add(toWaFile(child, WaCategory.OTHER, root.label))
                        if (out.size % 500 == 0) onProgress(out.size)
                    }
                }
            }
            // App Data Backups and Databases sit beside the Media folder.
            for (cat in listOf(WaCategory.APP_DATA_BACKUPS, WaCategory.DATABASES)) {
                for (folderName in cat.folderNames) {
                    val dir = File(root.dir, folderName)
                    if (dir.isDirectory) {
                        walk(dir, cat, root.label, out, shouldContinue, onProgress)
                    }
                }
            }
            // A few WhatsApp builds keep .Shared/.trash beside Media.
            for (name in listOf(".Shared", ".Links")) {
                val dir = File(root.dir, name)
                if (dir.isDirectory) {
                    walk(
                        dir, WaCategory.SHARED_CACHE, root.label, out,
                        shouldContinue, onProgress,
                    )
                }
            }
            if (cancelled) break
        }
        // Cancel may have landed inside the last walk, after the
        // loop checks above — report it honestly as cancelled.
        if (!shouldContinue()) cancelled = true
        return ScanResult(out, roots, cancelled)
    }

    private fun safeList(dir: File): List<File> =
        try {
            dir.listFiles()?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

    /** Iterative walk (no deep recursion), symlink-loop safe. */
    private fun walk(
        start: File,
        category: WaCategory,
        rootLabel: String,
        out: MutableList<WaFile>,
        shouldContinue: () -> Boolean,
        onProgress: (Int) -> Unit,
    ) {
        val stack = ArrayDeque<Pair<File, WaCategory>>()
        val visitedDirs = HashSet<String>()
        stack.addLast(start to category)
        while (stack.isNotEmpty()) {
            if (!shouldContinue()) return
            val (dir, dirCategory) = stack.removeLast()
            val key = try {
                dir.canonicalPath
            } catch (e: Exception) {
                dir.absolutePath
            }
            if (!visitedDirs.add(key)) continue
            // Hard safety: never enter Android/data or Android/obb,
            // and never scan our own Recycle Bin.
            val lower = key.lowercase(Locale.ROOT)
            if (lower.contains("/android/data/") ||
                lower.endsWith("/android/data") ||
                lower.contains("/android/obb/") ||
                lower.endsWith("/android/obb") ||
                Trash.isTrashPath(key)
            ) {
                continue
            }

            for (child in safeList(dir)) {
                try {
                    when {
                        child.isDirectory -> {
                            if (child.name == Trash.TRASH_DIR_NAME) continue
                            // Known sub-folders get their own category
                            // even inside another category folder
                            // (e.g. .Shared/.Thumbs inside Images).
                            val sub = WaCategory.forFolderName(child.name)
                            val childCategory = when {
                                sub == WaCategory.SHARED_CACHE ||
                                    sub == WaCategory.THUMBNAILS ||
                                    sub == WaCategory.STATUS_CACHE -> sub
                                else -> dirCategory
                            }
                            stack.addLast(child to childCategory)
                        }
                        child.isFile -> {
                            if (child.name == ".nomedia") continue
                            out.add(toWaFile(child, dirCategory, rootLabel))
                            if (out.size % 500 == 0) onProgress(out.size)
                        }
                    }
                } catch (e: Exception) {
                    // Skip unreadable entries.
                }
            }
        }
    }

    private fun toWaFile(f: File, category: WaCategory, rootLabel: String): WaFile {
        val path = f.absolutePath
        val sent = path.split('/').any { it == "Sent" }
        return WaFile(
            path = path,
            size = try { f.length() } catch (e: Exception) { 0L },
            modified = try { f.lastModified() } catch (e: Exception) { 0L },
            category = category,
            sent = sent,
            rootLabel = rootLabel,
        )
    }

    // -- Tools ---------------------------------------------------------------

    fun largeFiles(files: List<WaFile>): List<WaFile> =
        files.filter { it.size > LARGE_MIN_BYTES }
            .sortedByDescending { it.size }

    fun oldFiles(files: List<WaFile>, now: Long = System.currentTimeMillis()): List<WaFile> =
        files.filter {
            it.modified > 0 && now - it.modified > OLD_MIN_MS &&
                it.category != WaCategory.DATABASES &&
                it.category != WaCategory.APP_DATA_BACKUPS
        }.sortedByDescending { it.size }

    /**
     * Real old chat backups: dated `msgstore-YYYY-MM-DD*.db.crypt*`
     * files in Databases, excluding the newest chat backup overall
     * (which is kept and never listed). Incremental backup files
     * (`msgstore-increment-*`) are part of the restore chain and are
     * deliberately not offered here.
     */
    fun oldChatBackups(files: List<WaFile>): List<WaFile> {
        val chatBackups = files.filter {
            it.category == WaCategory.DATABASES && isChatBackupName(it.name)
        }
        if (chatBackups.size <= 1) return emptyList()
        val newest = chatBackups.maxByOrNull { it.modified } ?: return emptyList()
        return chatBackups
            .filter { it.path != newest.path && isDatedChatBackupName(it.name) }
            .sortedByDescending { it.modified }
    }

    /** The newest chat backup (kept, shown in the tool description). */
    fun newestChatBackup(files: List<WaFile>): WaFile? =
        files.filter {
            it.category == WaCategory.DATABASES && isChatBackupName(it.name)
        }.maxByOrNull { it.modified }

    private fun isChatBackupName(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        return n.startsWith("msgstore") &&
            !n.startsWith("msgstore-increment") &&
            n.contains(".db.crypt")
    }

    private fun isDatedChatBackupName(name: String): Boolean =
        name.lowercase(Locale.ROOT).startsWith("msgstore-")

    // -- Duplicates ----------------------------------------------------------

    data class DuplicateGroup(
        val hash: String,
        val size: Long,
        val files: List<WaFile>,
    ) {
        val wasted: Long get() = size * (files.size - 1)
    }

    /**
     * Group by exact size first, then SHA-256 only same-size
     * candidates. Streams files in 64 KB chunks so RAM stays low
     * on a 2 GB phone. Databases / App Data Backups are excluded:
     * encrypted extras must never be treated as duplicate media.
     */
    fun findDuplicates(
        files: List<WaFile>,
        shouldContinue: () -> Boolean,
        onProgress: (done: Int, total: Int) -> Unit,
    ): List<DuplicateGroup> {
        val media = files.filter {
            it.category != WaCategory.DATABASES &&
                it.category != WaCategory.APP_DATA_BACKUPS
        }
        val bySize = media.filter { it.size > 0 }.groupBy { it.size }
            .filterValues { it.size > 1 }
        val candidates = bySize.values.flatten()
        val byHash = HashMap<String, MutableList<WaFile>>()
        var done = 0
        for (mf in candidates) {
            if (!shouldContinue()) break
            val hash = sha256(mf.file)
            if (hash != null) {
                byHash.getOrPut(hash) { mutableListOf() }.add(mf)
            }
            done++
            if (done % 20 == 0 || done == candidates.size) {
                onProgress(done, candidates.size)
            }
        }
        return byHash.entries
            .filter { it.value.size > 1 }
            .map { (hash, list) ->
                DuplicateGroup(
                    hash = hash,
                    size = list.first().size,
                    files = list.sortedByDescending { it.modified },
                )
            }
            .sortedByDescending { it.wasted }
    }

    private fun sha256(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            null
        }
    }

    // -- Save (rescue copies) ------------------------------------------------

    /**
     * Copy selected WhatsApp files into
     * `Download/SP WhatsApp Saved/<Category>/` so old photos/videos
     * whose chats are gone survive outside WhatsApp. Originals are
     * never moved or deleted; name conflicts get a " (1)" suffix.
     * Returns (savedCount, failedCount, folderPath).
     */
    fun saveCopies(
        files: List<WaFile>,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): Triple<Int, Int, String> {
        val base = File(
            Environment.getExternalStorageDirectory(),
            "Download/SP WhatsApp Saved",
        )
        var ok = 0
        var fail = 0
        onProgress?.invoke(OpProgress("Saving", 0, files.size, 0, ""))
        files.forEachIndexed { index, mf ->
            val destDir = File(base, mf.category.label)
            val done = try {
                if (!destDir.exists()) destDir.mkdirs()
                val target = FileOps.uniqueTarget(destDir, mf.name)
                FileOps.copyToExact(mf.file, target)
            } catch (e: Exception) {
                false
            }
            if (done) ok++ else fail++
            onProgress?.invoke(
                OpProgress(
                    "Saving",
                    index + 1,
                    files.size,
                    if (files.isEmpty()) 100
                    else (index + 1) * 100 / files.size,
                    mf.name,
                )
            )
        }
        Scanner.invalidateCaches()
        return Triple(ok, fail, base.absolutePath)
    }
}
