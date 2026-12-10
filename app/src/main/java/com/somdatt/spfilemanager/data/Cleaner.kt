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
     * (If a/b/c are all empty, only "a" is listed — deleting it removes
     * the chain in one go.) The storage root itself and the Android tree
     * are never listed.
     *
     * Single-pass: one DFS computes every subtree's stats exactly once
     * (the old code re-walked subtrees at every level). Hidden and
     * protected subtrees are not entered and count as content, so a
     * folder holding only hidden files is never offered for deletion.
     * Symlink loops are entered once; caps/cancellation report partial.
     */
    fun scanEmptyFoldersOutcome(
        roots: List<File>,
        shouldContinue: () -> Boolean = { true },
        onProgress: ((Int) -> Unit)? = null,
    ): ScanOutcome<EmptyFolder> {
        val emptyDirs = mutableListOf<EmptyFolder>()
        val seenDirs = HashSet<String>()
        var visited = 0
        var partial = false

        // Returns (fileCount, folderCount) for dir's subtree, dir included
        // in folderCount. Collects every empty dir; topmost filtering
        // happens once at the end.
        fun process(dir: File, depth: Int): Pair<Int, Int> {
            if (partial) return 1 to 1 // pretend content: stop offering
            val canonical = try {
                dir.canonicalPath
            } catch (e: Exception) {
                dir.absolutePath
            }
            if (!seenDirs.add(canonical)) return 1 to 1 // symlink loop
            val children = try {
                dir.listFiles()
            } catch (e: Exception) {
                null
            } ?: return 1 to 1 // unreadable: treat as not empty
            var files = 0
            var folders = 1
            for (child in children) {
                visited++
                if (visited > Scanner.MAX_SCAN_VISITED) {
                    partial = true
                    return 1 to folders
                }
                if (visited % 256 == 0 && !shouldContinue()) {
                    partial = true
                    return 1 to folders
                }
                if (onProgress != null && visited % 500 == 0) {
                    onProgress(visited)
                }
                val entry = FileEntry.fromFile(child)
                if (!entry.isDirectory) {
                    files++
                    continue
                }
                if (Scanner.isProtectedDir(child) ||
                    child.name.startsWith(".") ||
                    depth >= 32
                ) {
                    // Not entered; counts as content so the parent is
                    // never listed as empty.
                    files++
                    folders++
                    continue
                }
                val (subFiles, subFolders) = process(child, depth + 1)
                files += subFiles
                folders += subFolders
            }
            if (files == 0) {
                emptyDirs.add(EmptyFolder(dir, folders - 1))
            }
            return files to folders
        }

        for (root in roots) {
            if (!root.isDirectory) continue
            val children = try {
                root.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (partial) break
                val entry = FileEntry.fromFile(child)
                if (!entry.isDirectory) continue
                if (Scanner.isProtectedDir(child)) continue
                if (child.name == "Android") continue // never the Android tree
                if (child.name.startsWith(".")) continue
                process(child, 1)
            }
        }
        // Keep only topmost empty folders (no empty ancestor in the list).
        val emptyPaths = emptyDirs.mapTo(HashSet()) { it.dir.absolutePath }
        val topmost = emptyDirs.filter { candidate ->
            var parent = candidate.dir.parentFile
            var hasEmptyAncestor = false
            while (parent != null) {
                if (parent.absolutePath in emptyPaths) {
                    hasEmptyAncestor = true
                    break
                }
                parent = parent.parentFile
            }
            !hasEmptyAncestor
        }
        return ScanOutcome(
            topmost.sortedBy { it.dir.absolutePath.lowercase() },
            partial = partial,
            visited = visited,
        )
    }

    fun scanEmptyFolders(
        roots: List<File>,
        onProgress: ((Int) -> Unit)? = null,
    ): List<EmptyFolder> = scanEmptyFoldersOutcome(roots, onProgress = onProgress).items

    // -- Duplicates ----------------------------------------------------------

    /**
     * Group by exact size first, then SHA-256 hash only the same-size
     * candidates (fast + low RAM). Zero-byte files are ignored. Sizes
     * come from the walk entries — no second stat pass. Cancellable;
     * caps/cancellation report partial.
     */
    fun scanDuplicatesOutcome(
        roots: List<File>,
        shouldContinue: () -> Boolean = { true },
        onProgress: ((Int) -> Unit)? = null,
    ): ScanOutcome<DuplicateGroup> {
        val walked = Scanner.walkEntries(
            roots,
            limit = Scanner.MAX_SCAN_VISITED,
            shouldContinue = shouldContinue,
            onProgress = onProgress,
        ) { entry -> entry.size > 0 }
        var partial = walked.partial

        val bySize = walked.items.groupBy { it.size }
            .filterValues { it.size > 1 }
        val groups = mutableListOf<DuplicateGroup>()
        var hashed = 0
        for ((size, sameSize) in bySize) {
            if (!shouldContinue()) {
                partial = true
                break
            }
            val byHash = mutableMapOf<String, MutableList<File>>()
            for (entry in sameSize) {
                if (!shouldContinue()) {
                    partial = true
                    break
                }
                val hash = sha256(entry.file) ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(entry.file)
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
        return ScanOutcome(
            groups.sortedByDescending { it.wastedBytes },
            partial = partial,
            visited = walked.visited,
        )
    }

    fun scanDuplicates(
        roots: List<File>,
        onProgress: ((Int) -> Unit)? = null,
    ): List<DuplicateGroup> =
        scanDuplicatesOutcome(roots, onProgress = onProgress).items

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
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        // Plan first so progress knows the total before deleting starts.
        val plan = mutableListOf<File>()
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
            plan.addAll(toDelete)
        }

        var ok = 0
        var fail = 0
        var completed = 0
        var lastPercent = -1
        var lastCurrent = -1
        fun emit(currentName: String, finished: Boolean = false) {
            val callback = onProgress ?: return
            val rawPercent = when {
                finished -> 100
                plan.isNotEmpty() -> completed * 100 / plan.size
                else -> 0
            }
            val percent = maxOf(
                lastPercent,
                rawPercent.coerceIn(0, if (finished) 100 else 99),
            )
            if (!finished && percent == lastPercent && completed == lastCurrent) return
            lastPercent = percent
            lastCurrent = completed
            callback(OpProgress("Deleting", completed, plan.size, percent, currentName))
        }
        emit(plan.firstOrNull()?.name ?: "")
        for (file in plan) {
            if (FileOps.deleteRecursive(file)) ok++ else fail++
            completed++
            emit(file.name)
        }
        emit(plan.lastOrNull()?.name ?: "", finished = true)

        val base = when {
            ok == 0 && fail == 0 -> "No duplicates deleted"
            fail == 0 -> "Deleted $ok duplicate(s) ✓"
            ok == 0 -> "Delete failed — check permission"
            else -> "Deleted $ok duplicate(s), $fail failed"
        }
        val msg = if (keptForSafety > 0) {
            "$base (1 copy of each group kept for safety)"
        } else base
        return OpResult(ok, fail, msg)
    }

    /** Delete plain files/folders with progress (delegates to [FileOps]). */
    fun deleteFiles(
        files: List<File>,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult = FileOps.delete(files, onProgress)

    // -- Large files ---------------------------------------------------------

    fun scanLargeFilesOutcome(
        roots: List<File>,
        shouldContinue: () -> Boolean = { true },
        onProgress: ((Int) -> Unit)? = null,
    ): ScanOutcome<File> {
        // Sizes come from the walk entries — sorting never stats again.
        val walked = Scanner.walkEntries(
            roots,
            limit = Scanner.MAX_SCAN_VISITED,
            shouldContinue = shouldContinue,
            onProgress = onProgress,
        ) { entry -> entry.size >= Scanner.LARGE_FILE_MIN_BYTES }
        val sorted = walked.items.sortedByDescending { it.size }
        return ScanOutcome(
            sorted.take(300).map { it.file },
            partial = walked.partial || sorted.size > 300,
            visited = walked.visited,
        )
    }

    fun scanLargeFiles(
        roots: List<File>,
        onProgress: ((Int) -> Unit)? = null,
    ): List<File> = scanLargeFilesOutcome(roots, onProgress = onProgress).items
}
