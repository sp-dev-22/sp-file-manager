package com.somdatt.spfilemanager.data

import java.io.File
import java.security.MessageDigest

/**
 * Safe cleaner scans. Rules enforced here in code (not just UI):
 *  - Nothing is ever auto-deleted; scans only return lists.
 *  - Android/data and Android/obb are never entered.
 *  - Duplicate deletion always keeps at least one copy of every group,
 *    even if the caller passes every copy as "selected".
 */
object Cleaner {

    data class EmptyFolder(val dir: File, val subFolderCount: Int)

    data class DuplicateGroup(
        val hash: String,
        val sizeBytes: Long,
        val files: List<File>,
    ) {
        val wastedBytes: Long get() = sizeBytes * (files.size - 1)
    }

    // -- Empty folders -------------------------------------------------------

    /**
     * Topmost folders whose whole subtree contains no file at all.
     * (If a/b/c are all empty, only "a" is listed — deleting it removes the
     * chain in one go.) The storage root itself is never listed.
     */
    fun scanEmptyFolders(roots: List<File>, onProgress: ((Int) -> Unit)? = null): List<EmptyFolder> {
        val result = mutableListOf<EmptyFolder>()
        var visited = 0
        for (root in roots) {
            if (!root.isDirectory) continue
            val children = try {
                root.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (!child.isDirectory) continue
                if (Scanner.isProtectedDir(child)) continue
                if (child.name == "Android") continue // never offer the Android tree
                if (child.name.startsWith(".")) continue
                visited++
                if (onProgress != null && visited % 100 == 0) onProgress(visited)
                val stats = subtreeStats(child)
                if (stats.fileCount == 0) {
                    result.add(EmptyFolder(child, stats.folderCount - 1))
                } else {
                    collectEmpty(child, result, onProgress)
                }
            }
        }
        return result.sortedBy { it.dir.absolutePath.lowercase() }
    }

    private data class SubtreeStats(val fileCount: Int, val folderCount: Int)

    private fun subtreeStats(dir: File): SubtreeStats {
        var files = 0
        var folders = 1
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var guard = 0
        while (stack.isNotEmpty()) {
            if (++guard > Scanner.MAX_SCAN_VISITED) break
            val current = stack.removeLast()
            val children = try {
                current.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    if (Scanner.isProtectedDir(child)) {
                        files++ // protected content counts as "not empty"
                        continue
                    }
                    folders++
                    stack.addLast(child)
                } else {
                    files++
                }
            }
        }
        return SubtreeStats(files, folders)
    }

    private fun collectEmpty(
        dir: File,
        result: MutableList<EmptyFolder>,
        onProgress: ((Int) -> Unit)?,
    ) {
        val children = try {
            dir.listFiles()
        } catch (e: Exception) {
            null
        } ?: return
        for (child in children) {
            if (!child.isDirectory) continue
            if (Scanner.isProtectedDir(child)) continue
            if (child.name.startsWith(".")) continue
            val stats = subtreeStats(child)
            if (stats.fileCount == 0) {
                result.add(EmptyFolder(child, stats.folderCount - 1))
            } else {
                collectEmpty(child, result, onProgress)
            }
        }
    }

    // -- Duplicates ----------------------------------------------------------

    /**
     * Group by exact size first, then SHA-256 hash only the same-size
     * candidates (fast + low RAM). Zero-byte files are ignored.
     */
    fun scanDuplicates(
        roots: List<File>,
        onProgress: ((Int) -> Unit)? = null,
    ): List<DuplicateGroup> {
        val all = Scanner.walkFiles(
            roots,
            limit = Scanner.MAX_SCAN_VISITED,
            onProgress = onProgress,
        ) { it.length() > 0 }

        val bySize = all.groupBy { it.length() }.filterValues { it.size > 1 }
        val groups = mutableListOf<DuplicateGroup>()
        var hashed = 0
        for ((size, sameSize) in bySize) {
            val byHash = mutableMapOf<String, MutableList<File>>()
            for (file in sameSize) {
                val hash = sha256(file) ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(file)
                hashed++
                if (onProgress != null && hashed % 50 == 0) onProgress(hashed)
            }
            for ((hash, files) in byHash) {
                if (files.size > 1) {
                    groups.add(
                        DuplicateGroup(
                            hash = hash,
                            sizeBytes = size,
                            files = files.sortedBy { it.absolutePath.lowercase() },
                        )
                    )
                }
            }
        }
        return groups.sortedByDescending { it.wastedBytes }
    }

    private fun sha256(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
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

    /**
     * Delete [selected] duplicate copies. Safety: for every group at least
     * one existing copy is kept — if all copies were selected, the first
     * copy of that group is silently kept (and reported in the message).
     */
    fun deleteDuplicates(
        groups: List<DuplicateGroup>,
        selected: Set<String>,
    ): OpResult {
        var ok = 0
        var fail = 0
        var keptForSafety = 0
        for (group in groups) {
            val existing = group.files.filter { it.exists() }
            if (existing.size <= 1) continue
            var toDelete = existing.filter { it.absolutePath in selected }
            if (toDelete.size >= existing.size) {
                // Never delete every copy.
                toDelete = toDelete.drop(1)
                keptForSafety++
            }
            for (file in toDelete) {
                if (FileOps.deleteRecursive(file)) ok++ else fail++
            }
        }
        val base = when {
            fail == 0 -> "Deleted $ok duplicate(s) ✓"
            ok == 0 -> "Delete failed — permission check karo"
            else -> "Deleted $ok duplicate(s), $fail failed"
        }
        val msg = if (keptForSafety > 0) {
            "$base (har group ki 1 copy safety ke liye rakhi)"
        } else base
        return OpResult(ok, fail, msg)
    }

    // -- Large files ---------------------------------------------------------

    fun scanLargeFiles(roots: List<File>, onProgress: ((Int) -> Unit)? = null): List<File> {
        val all = Scanner.walkFiles(
            roots,
            limit = Scanner.MAX_SCAN_VISITED,
            onProgress = onProgress,
        ) { it.length() >= Scanner.LARGE_FILE_MIN_BYTES }
        return all.sortedByDescending { it.length() }.take(300)
    }
}
