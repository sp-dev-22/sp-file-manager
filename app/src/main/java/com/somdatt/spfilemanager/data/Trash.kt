package com.somdatt.spfilemanager.data

import java.io.File
import java.util.UUID
import org.json.JSONObject

/** One item sitting in the recycle bin. */
data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val deletedAt: Long,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    /** Folder holding meta.json + the payload under its original name. */
    val itemDir: File,
) {
    val payload: File get() = File(itemDir, name)
    val originalParent: String
        get() = File(originalPath).parent ?: ""
}

/**
 * Recycle Bin.
 *
 * Storage design: a hidden `.SPFileManagerTrash` folder at the root of
 * the SAME volume the file was deleted from (internal storage or SD
 * card), one sub-folder per deleted item holding `meta.json` plus the
 * payload under its original name. Same-volume deletes are instant
 * renames and never copy gigabytes around; SD-card files stay on the
 * SD card. The dot-folder name keeps the bin out of categories,
 * search, cleaner and (unless "show hidden" is on) normal browsing.
 * Items older than 30 days are auto-cleaned when the bin is listed.
 */
object Trash {

    const val TRASH_DIR_NAME = ".SPFileManagerTrash"
    private const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    fun isTrashPath(path: String): Boolean =
        path.contains("/$TRASH_DIR_NAME/") ||
            path.endsWith("/$TRASH_DIR_NAME")

    /** Volume root for [file]: the longest matching root, else its parent chain top. */
    private fun volumeRootFor(file: File, roots: List<File>): File {
        val path = file.absolutePath
        return roots
            .filter { path == it.absolutePath ||
                path.startsWith(it.absolutePath.trimEnd('/') + "/") }
            .maxByOrNull { it.absolutePath.length }
            ?: file.parentFile
            ?: file
    }

    /**
     * Move [files] into the bin. Returns (moved, failed). Progress is
     * item-count based like delete, so the existing progress dialog
     * ("Moving to Recycle Bin… 9/10 | 90%") works unchanged.
     */
    fun moveToTrash(
        files: List<File>,
        roots: List<File>,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        var ok = 0
        var fail = 0
        onProgress?.invoke(
            OpProgress("Moving to Recycle Bin", 0, files.size, 0, "")
        )
        files.forEachIndexed { index, file ->
            val moved = try {
                if (!file.exists() || isTrashPath(file.absolutePath)) {
                    false
                } else {
                    val root = volumeRootFor(file, roots)
                    val id = System.currentTimeMillis().toString() + "-" +
                        UUID.randomUUID().toString().take(8)
                    val itemDir = File(File(root, TRASH_DIR_NAME), id)
                    if (!itemDir.mkdirs() && !itemDir.isDirectory) {
                        false
                    } else {
                        val size = FileOps.treeSize(file)
                        val meta = JSONObject()
                            .put("name", file.name)
                            .put("originalPath", file.absolutePath)
                            .put("deletedAt", System.currentTimeMillis())
                            .put("sizeBytes", size)
                            .put("isDirectory", file.isDirectory)
                        File(itemDir, "meta.json")
                            .writeText(meta.toString(), Charsets.UTF_8)
                        val payload = File(itemDir, file.name)
                        if (FileOps.moveToExact(file, payload)) {
                            true
                        } else {
                            FileOps.deleteRecursive(itemDir)
                            false
                        }
                    }
                }
            } catch (e: Exception) {
                false
            }
            if (moved) ok++ else fail++
            onProgress?.invoke(
                OpProgress(
                    "Moving to Recycle Bin",
                    index + 1,
                    files.size,
                    if (files.isEmpty()) 100
                    else (index + 1) * 100 / files.size,
                    file.name,
                )
            )
        }
        Scanner.invalidateCaches()
        return OpResult(
            ok, fail,
            when {
                fail == 0 -> "Moved $ok item(s) to Recycle Bin ✓"
                ok == 0 -> "Could not move to Recycle Bin"
                else -> "Moved $ok item(s), $fail failed"
            },
        )
    }

    /** All bin items across [roots], newest first. Auto-cleans >30 days. */
    fun list(roots: List<File>): List<TrashItem> {
        val items = mutableListOf<TrashItem>()
        val now = System.currentTimeMillis()
        for (root in roots) {
            val trashDir = File(root, TRASH_DIR_NAME)
            val children = try {
                trashDir.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (itemDir in children) {
                if (!itemDir.isDirectory) continue
                val item = readItem(itemDir) ?: continue
                if (now - item.deletedAt > MAX_AGE_MS) {
                    // Auto-clean: permanently delete expired items.
                    FileOps.deleteRecursive(itemDir)
                    continue
                }
                if (item.payload.exists()) items.add(item)
            }
        }
        return items.sortedByDescending { it.deletedAt }
    }

    private fun readItem(itemDir: File): TrashItem? {
        return try {
            val metaFile = File(itemDir, "meta.json")
            if (!metaFile.isFile) return null
            val meta = JSONObject(metaFile.readText(Charsets.UTF_8))
            TrashItem(
                id = itemDir.name,
                name = meta.optString("name").ifEmpty { return null },
                originalPath = meta.optString("originalPath"),
                deletedAt = meta.optLong("deletedAt", 0L),
                sizeBytes = meta.optLong("sizeBytes", 0L),
                isDirectory = meta.optBoolean("isDirectory", false),
                itemDir = itemDir,
            )
        } catch (e: Exception) {
            null
        }
    }

    fun totalSize(items: List<TrashItem>): Long =
        items.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    /**
     * Restore [item] to its original location. The parent folder is
     * recreated if it is gone; a name conflict NEVER overwrites — the
     * restored copy gets a " (1)" suffix and the result says so.
     */
    fun restore(item: TrashItem): OpResult {
        return try {
            val parent = File(item.originalPath).parentFile
                ?: return OpResult(0, 1, "Original folder is unknown")
            if (!parent.exists()) parent.mkdirs()
            if (!parent.isDirectory) {
                return OpResult(0, 1, "Original folder could not be created")
            }
            val target = FileOps.uniqueTarget(parent, item.name)
            if (!FileOps.moveToExact(item.payload, target)) {
                return OpResult(0, 1, "Restore failed — check permission")
            }
            FileOps.deleteRecursive(item.itemDir)
            Scanner.invalidateCaches()
            if (target.name != item.name) {
                OpResult(
                    1, 0,
                    "Restored as \"${target.name}\" " +
                        "(a file with the old name already exists) ✓",
                )
            } else {
                OpResult(1, 0, "Restored \"${item.name}\" ✓")
            }
        } catch (e: Exception) {
            OpResult(0, 1, "Restore failed — check permission")
        }
    }

    /** Permanently delete one bin item. Irreversible. */
    fun deleteForever(item: TrashItem): Boolean {
        val ok = FileOps.deleteRecursive(item.itemDir)
        if (ok) Scanner.invalidateCaches()
        return ok
    }

    /** Permanently delete everything in the bin. Irreversible. */
    fun emptyBin(roots: List<File>): OpResult {
        var ok = 0
        var fail = 0
        for (item in list(roots)) {
            if (FileOps.deleteRecursive(item.itemDir)) ok++ else fail++
        }
        Scanner.invalidateCaches()
        return OpResult(
            ok, fail,
            if (fail == 0) "Recycle Bin emptied ✓"
            else "Emptied $ok item(s), $fail failed",
        )
    }
}
