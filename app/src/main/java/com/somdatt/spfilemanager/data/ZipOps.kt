package com.somdatt.spfilemanager.data

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One entry inside a .zip, for the contents preview. */
data class ZipEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
)

/**
 * ZIP compress / extract with framework java.util.zip only.
 *
 * Safety rules:
 *  - Everything is streamed in 64 KB chunks; large files never load
 *    into RAM.
 *  - Extraction is zip-slip safe: every entry's canonical path must
 *    stay inside the destination folder, or the entry is skipped.
 *  - Extraction NEVER silently overwrites: a conflicting file is
 *    extracted under a " (1)" name and counted in the result.
 *  - Compress never overwrites an existing .zip (unique name).
 *  - Both operations report OpProgress counts/percent and honour a
 *    cancel flag between entries/chunks; a cancelled compress deletes
 *    the half-written archive.
 */
object ZipOps {

    private const val MAX_PREVIEW_ENTRIES = 500
    private const val MAX_EXTRACT_ENTRIES = 50_000

    fun isZip(file: File): Boolean =
        file.extension.equals("zip", ignoreCase = true)

    /** Contents preview (capped), or null if the file is not a readable zip. */
    fun preview(file: File): List<ZipEntryInfo>? {
        return try {
            ZipFile(file).use { zip ->
                val entries = mutableListOf<ZipEntryInfo>()
                val enumeration = zip.entries()
                while (enumeration.hasMoreElements() &&
                    entries.size < MAX_PREVIEW_ENTRIES
                ) {
                    val entry = enumeration.nextElement()
                    entries.add(
                        ZipEntryInfo(
                            name = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory,
                        )
                    )
                }
                entries
            }
        } catch (e: Exception) {
            null
        }
    }

    fun entryCount(file: File): Int = try {
        ZipFile(file).use { it.size() }
    } catch (e: Exception) {
        0
    }

    /**
     * Compress [files] (files and/or folders, recursively) into
     * [destDir]/[zipName].zip. Returns the created archive in the
     * message. [isCancelled] is polled between chunks.
     */
    fun compress(
        files: List<File>,
        destDir: File,
        zipName: String,
        onProgress: ((OpProgress) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): OpResult {
        val cleanName = zipName.trim()
            .removeSuffix(".zip").removeSuffix(".ZIP")
            .replace('/', '_').ifEmpty { "Archive" }
        if (!destDir.exists()) destDir.mkdirs()
        val target = FileOps.uniqueTarget(destDir, "$cleanName.zip")
        val totalBytes = files.sumOf { FileOps.treeSize(it) }
        var doneBytes = 0L
        var doneItems = 0
        var failed = 0
        var cancelled = false

        fun emit(currentName: String, finished: Boolean = false) {
            val percent = when {
                finished -> 100
                totalBytes > 0 ->
                    (doneBytes * 100 / totalBytes).toInt().coerceIn(0, 99)
                files.isNotEmpty() ->
                    (doneItems * 100 / files.size).coerceIn(0, 99)
                else -> 0
            }
            onProgress?.invoke(
                OpProgress(
                    "Zipping", doneItems, files.size, percent, currentName
                )
            )
        }

        emit("")
        try {
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                val seenNames = HashSet<String>()
                fun addFile(file: File, entryName: String) {
                    if (cancelled) return
                    if (isCancelled()) {
                        cancelled = true
                        return
                    }
                    // Duplicate top-level names get a suffix inside
                    // the archive instead of a ZipException.
                    var name = entryName
                    var i = 1
                    while (!seenNames.add(name)) {
                        val base = entryName.substringBeforeLast('.', entryName)
                        val ext = entryName.substringAfterLast('.', "")
                        name = if (ext.isEmpty()) {
                            "$base ($i)"
                        } else {
                            "$base ($i).$ext"
                        }
                        i++
                    }
                    if (file.isDirectory) {
                        zip.putNextEntry(ZipEntry("$name/"))
                        zip.closeEntry()
                        val children = file.listFiles() ?: emptyArray()
                        for (child in children) {
                            addFile(child, "$name/${child.name}")
                            if (cancelled) return
                        }
                    } else {
                        emit(file.name)
                        zip.putNextEntry(ZipEntry(name))
                        file.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (isCancelled()) {
                                    cancelled = true
                                    break
                                }
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zip.write(buffer, 0, read)
                                doneBytes += read
                                emit(file.name)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                for (file in files) {
                    if (cancelled) break
                    try {
                        addFile(file, file.name)
                        if (!cancelled) doneItems++
                    } catch (e: Exception) {
                        failed++
                    }
                    emit(file.name)
                }
            }
        } catch (e: Exception) {
            failed++
        }

        if (cancelled) {
            // Never leave a half-written archive behind.
            try {
                target.delete()
            } catch (e: Exception) {
                // Nothing sensible to do; the name is unique anyway.
            }
            return OpResult(0, files.size, "Zipping cancelled")
        }
        emit(target.name, finished = true)
        Scanner.invalidateCaches()
        return if (failed == 0 && target.isFile) {
            OpResult(
                files.size, 0,
                "Created \"${target.name}\" " +
                    "(${Format.size(target.length())}) ✓",
            )
        } else {
            OpResult(
                doneItems, failed.coerceAtLeast(1),
                "Zipping finished with errors — check \"${target.name}\"",
            )
        }
    }

    /**
     * Extract [zipFile] into [destDir] (created if needed). Zip-slip
     * entries are skipped; conflicts are renamed, never overwritten.
     */
    fun extract(
        zipFile: File,
        destDir: File,
        onProgress: ((OpProgress) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): OpResult {
        if (!destDir.exists()) destDir.mkdirs()
        if (!destDir.isDirectory) {
            return OpResult(0, 1, "Extract folder could not be created")
        }
        val total = entryCount(zipFile)
        val destCanonical = try {
            destDir.canonicalPath
        } catch (e: Exception) {
            destDir.absolutePath
        }
        var extracted = 0
        var renamed = 0
        var skipped = 0
        var processed = 0
        var cancelled = false

        fun emit(currentName: String, finished: Boolean = false) {
            val percent = when {
                finished -> 100
                total > 0 -> (processed * 100 / total).coerceIn(0, 99)
                else -> 0
            }
            onProgress?.invoke(
                OpProgress(
                    "Extracting", processed, total, percent, currentName
                )
            )
        }

        emit("")
        try {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    if (isCancelled()) {
                        cancelled = true
                        break
                    }
                    val entry = zip.nextEntry ?: break
                    processed++
                    if (processed > MAX_EXTRACT_ENTRIES) {
                        skipped++
                        break
                    }
                    val entryName = entry.name.replace('\\', '/')
                    // Zip-slip guard: the resolved file must stay
                    // inside the destination folder.
                    val outFile = File(destDir, entryName)
                    val outCanonical = try {
                        outFile.canonicalPath
                    } catch (e: Exception) {
                        skipped++
                        zip.closeEntry()
                        continue
                    }
                    if (outCanonical != destCanonical &&
                        !outCanonical.startsWith("$destCanonical/")
                    ) {
                        skipped++
                        zip.closeEntry()
                        continue
                    }
                    emit(File(entryName).name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        val target = if (outFile.exists()) {
                            renamed++
                            FileOps.uniqueTarget(
                                outFile.parentFile ?: destDir, outFile.name
                            )
                        } else {
                            outFile
                        }
                        target.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (isCancelled()) {
                                    cancelled = true
                                    break
                                }
                                val read = zip.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                        if (entry.time > 0) {
                            target.setLastModified(entry.time)
                        }
                        if (!cancelled) extracted++
                    }
                    zip.closeEntry()
                    if (cancelled) break
                }
            }
        } catch (e: Exception) {
            if (extracted == 0) {
                return OpResult(
                    0, 1, "This ZIP could not be opened — it may be damaged"
                )
            }
            skipped++
        }

        Scanner.invalidateCaches()
        if (cancelled) {
            return OpResult(
                extracted, skipped,
                "Extracting cancelled — $extracted file(s) already extracted",
            )
        }
        emit("", finished = true)
        val notes = buildList {
            if (renamed > 0) add("$renamed renamed to avoid overwrite")
            if (skipped > 0) add("$skipped skipped")
        }
        return OpResult(
            extracted, skipped,
            "Extracted $extracted file(s) to \"${destDir.name}\"" +
                if (notes.isEmpty()) " ✓"
                else " (${notes.joinToString(", ")}) ✓",
        )
    }
}
