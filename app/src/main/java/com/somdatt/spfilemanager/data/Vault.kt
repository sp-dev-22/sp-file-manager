package com.somdatt.spfilemanager.data

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/** One file/folder inside the hidden vault. */
data class VaultItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val addedAt: Long,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val itemDir: File,
) {
    /** Payload keeps its original name/extension so viewers just work. */
    val payload: File get() = File(itemDir, name)
}

/**
 * Hidden vault — hide-only by the user's decision (no encryption).
 *
 * Files live in app-private internal storage (`filesDir/vault`), so
 * they are invisible to the file list, categories, search, cleaner
 * and other apps, and Android's sandbox keeps other apps out. They
 * are NOT encrypted: anyone with the unlocked phone + the vault PIN /
 * fingerprint, or with root/adb backup access, could read them. That
 * trade-off (safe + fast, no password-loss data destruction) is the
 * user's explicit choice.
 *
 * Each item is a sub-folder with meta.json + payload under its
 * original name. Moving in copies to internal storage and deletes the
 * original only after the copy succeeds; moving out restores to the
 * original folder (recreated if needed, never overwriting).
 */
object Vault {

    private fun vaultDir(context: Context): File =
        File(context.applicationContext.filesDir, "vault")

    fun list(context: Context): List<VaultItem> {
        val dir = vaultDir(context)
        val children = try {
            dir.listFiles()
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val items = mutableListOf<VaultItem>()
        for (itemDir in children) {
            if (!itemDir.isDirectory) continue
            val item = readItem(itemDir) ?: continue
            if (item.payload.exists()) items.add(item)
        }
        return items.sortedByDescending { it.addedAt }
    }

    private fun readItem(itemDir: File): VaultItem? {
        return try {
            val metaFile = File(itemDir, "meta.json")
            if (!metaFile.isFile) return null
            val meta = JSONObject(metaFile.readText(Charsets.UTF_8))
            VaultItem(
                id = itemDir.name,
                name = meta.optString("name").ifEmpty { return null },
                originalPath = meta.optString("originalPath"),
                addedAt = meta.optLong("addedAt", 0L),
                sizeBytes = meta.optLong("sizeBytes", 0L),
                isDirectory = meta.optBoolean("isDirectory", false),
                itemDir = itemDir,
            )
        } catch (e: Exception) {
            null
        }
    }

    fun totalSize(items: List<VaultItem>): Long =
        items.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    /** Move [files] into the vault. Originals deleted only after copy. */
    fun moveIn(
        context: Context,
        files: List<File>,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        var ok = 0
        var fail = 0
        onProgress?.invoke(OpProgress("Moving to Vault", 0, files.size, 0, ""))
        files.forEachIndexed { index, file ->
            val moved = try {
                if (!file.exists()) {
                    false
                } else {
                    val id = System.currentTimeMillis().toString() + "-" +
                        UUID.randomUUID().toString().take(8)
                    val itemDir = File(vaultDir(context), id)
                    if (!itemDir.mkdirs() && !itemDir.isDirectory) {
                        false
                    } else {
                        val meta = JSONObject()
                            .put("name", file.name)
                            .put("originalPath", file.absolutePath)
                            .put("addedAt", System.currentTimeMillis())
                            .put("sizeBytes", FileOps.treeSize(file))
                            .put("isDirectory", file.isDirectory)
                        File(itemDir, "meta.json")
                            .writeText(meta.toString(), Charsets.UTF_8)
                        if (FileOps.moveToExact(
                                file, File(itemDir, file.name)
                            )
                        ) {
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
                    "Moving to Vault",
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
                fail == 0 -> "Moved $ok item(s) to Vault ✓"
                ok == 0 -> "Could not move to Vault"
                else -> "Moved $ok item(s), $fail failed"
            },
        )
    }

    /**
     * Move [item] back out to its original folder (recreated if gone).
     * Name conflicts get a " (1)" suffix — never a silent overwrite.
     */
    fun moveOut(item: VaultItem): OpResult {
        return try {
            val parent = File(item.originalPath).parentFile
                ?: return OpResult(0, 1, "Original folder is unknown")
            if (!parent.exists()) parent.mkdirs()
            if (!parent.isDirectory) {
                return OpResult(0, 1, "Original folder could not be created")
            }
            val target = FileOps.uniqueTarget(parent, item.name)
            if (!FileOps.moveToExact(item.payload, target)) {
                return OpResult(0, 1, "Move out failed — check permission")
            }
            FileOps.deleteRecursive(item.itemDir)
            Scanner.invalidateCaches()
            if (target.name != item.name) {
                OpResult(
                    1, 0,
                    "Moved out as \"${target.name}\" " +
                        "(a file with the old name already exists) ✓",
                )
            } else {
                OpResult(1, 0, "Moved \"${item.name}\" out of Vault ✓")
            }
        } catch (e: Exception) {
            OpResult(0, 1, "Move out failed — check permission")
        }
    }

    /** Permanently delete one vault item. Irreversible. */
    fun deleteForever(item: VaultItem): Boolean =
        FileOps.deleteRecursive(item.itemDir)

    // -- Backup / export + restore / import (v1.0.5) --------------------------
    //
    // Format: a plain .zip holding manifest.json + items/<id>/meta.json
    // + items/<id>/<payload name> (folders recursively). The backup is
    // NOT encrypted (vault is hide-only by the user's decision) — the
    // UI warns before export. It exists so vault files survive an
    // uninstall/update: export before updating, import after.

    private const val BACKUP_MANIFEST = "manifest.json"
    private const val BACKUP_FORMAT = "sp-file-manager-vault-backup"
    private const val MAX_BACKUP_ENTRIES = 50_000

    /**
     * Write the whole vault as a backup zip to [output] (from the
     * system file picker's CreateDocument). Caller must have unlocked
     * the vault first. Streamed; progress counts items.
     */
    fun exportBackup(
        context: Context,
        output: OutputStream,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        val items = list(context)
        return try {
            var done = 0
            fun emit(name: String, finished: Boolean = false) {
                onProgress?.invoke(
                    OpProgress(
                        "Exporting Vault backup",
                        done,
                        items.size,
                        if (finished) 100
                        else if (items.isEmpty()) 0
                        else (done * 100 / items.size).coerceIn(0, 99),
                        name,
                    )
                )
            }
            emit("")
            ZipOutputStream(output.buffered()).use { zip ->
                val manifestItems = JSONArray()
                for (item in items) {
                    manifestItems.put(
                        JSONObject()
                            .put("id", item.id)
                            .put("name", item.name)
                            .put("originalPath", item.originalPath)
                            .put("addedAt", item.addedAt)
                            .put("sizeBytes", item.sizeBytes)
                            .put("isDirectory", item.isDirectory)
                    )
                }
                val manifest = JSONObject()
                    .put("format", BACKUP_FORMAT)
                    .put("version", 1)
                    .put("exportedAt", System.currentTimeMillis())
                    .put("items", manifestItems)
                zip.putNextEntry(ZipEntry(BACKUP_MANIFEST))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for (item in items) {
                    emit(item.name)
                    // meta.json rides along so restore keeps the
                    // original name/path/date exactly.
                    val metaFile = File(item.itemDir, "meta.json")
                    if (metaFile.isFile) {
                        zip.putNextEntry(
                            ZipEntry("items/${item.id}/meta.json")
                        )
                        metaFile.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    addToZip(zip, item.payload, "items/${item.id}/${item.name}")
                    done++
                    emit(item.name)
                }
            }
            emit("", finished = true)
            OpResult(
                items.size, 0,
                "Vault backup exported (${items.size} item(s)) ✓ — " +
                    "it is NOT encrypted, store it safely",
            )
        } catch (e: Exception) {
            OpResult(0, 1, "Vault backup export failed")
        }
    }

    private fun addToZip(zip: ZipOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry("$entryName/"))
            zip.closeEntry()
            val children = file.listFiles() ?: emptyArray()
            for (child in children) {
                addToZip(zip, child, "$entryName/${child.name}")
            }
        } else {
            zip.putNextEntry(ZipEntry(entryName))
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    zip.write(buffer, 0, read)
                }
            }
            zip.closeEntry()
        }
    }

    /**
     * Restore a backup zip from [input] (OpenDocument picker) into
     * the vault. Caller must have unlocked the vault first.
     * Extracts to a temp folder with zip-slip protection, validates
     * the manifest, then moves each item in under a fresh id.
     * Conflicts: an item whose name+originalPath already exists in
     * the vault is imported under a " (1)" name — never overwrites.
     */
    fun importBackup(
        context: Context,
        input: InputStream,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        val tempDir = File(
            context.applicationContext.cacheDir,
            "vault-import-" + System.currentTimeMillis(),
        )
        return try {
            tempDir.mkdirs()
            val tempCanonical = tempDir.canonicalPath
            var processed = 0
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    processed++
                    if (processed > MAX_BACKUP_ENTRIES) {
                        return OpResult(
                            0, 1,
                            "Backup has too many files — not imported",
                        )
                    }
                    val entryName = entry.name.replace('\\', '/')
                    val outFile = File(tempDir, entryName)
                    val outCanonical = try {
                        outFile.canonicalPath
                    } catch (e: Exception) {
                        zip.closeEntry()
                        continue
                    }
                    if (outCanonical != tempCanonical &&
                        !outCanonical.startsWith("$tempCanonical/")
                    ) {
                        // Zip-slip attempt: skip the entry.
                        zip.closeEntry()
                        continue
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = zip.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val manifestFile = File(tempDir, BACKUP_MANIFEST)
            if (!manifestFile.isFile) {
                return OpResult(
                    0, 1,
                    "This is not an SP File Manager vault backup",
                )
            }
            val manifest = JSONObject(
                manifestFile.readText(Charsets.UTF_8)
            )
            if (manifest.optString("format") != BACKUP_FORMAT) {
                return OpResult(
                    0, 1,
                    "This is not an SP File Manager vault backup",
                )
            }
            val manifestItems = manifest.optJSONArray("items")
                ?: JSONArray()
            val existing = list(context)
            var ok = 0
            var fail = 0
            var renamed = 0
            for (i in 0 until manifestItems.length()) {
                val obj = manifestItems.optJSONObject(i) ?: continue
                val backupId = obj.optString("id")
                var name = obj.optString("name")
                val originalPath = obj.optString("originalPath")
                if (backupId.isEmpty() || name.isEmpty() ||
                    name.contains('/') || name == "." || name == ".."
                ) {
                    fail++
                    continue
                }
                val payload = File(tempDir, "items/$backupId/$name")
                if (!payload.exists()) {
                    fail++
                    continue
                }
                // Conflict: same name from the same original path
                // already in the vault → import renamed, never
                // overwrite the existing item.
                if (existing.any {
                        it.name == name &&
                            it.originalPath == originalPath
                    }
                ) {
                    val base = name.substringBeforeLast('.', name)
                    val ext = name.substringAfterLast('.', "")
                    var n = 1
                    var candidate: String
                    do {
                        candidate = if (ext.isEmpty()) {
                            "$base ($n)"
                        } else {
                            "$base ($n).$ext"
                        }
                        n++
                    } while (existing.any { it.name == candidate })
                    name = candidate
                    renamed++
                }
                val newId = System.currentTimeMillis().toString() + "-" +
                    UUID.randomUUID().toString().take(8)
                val itemDir = File(vaultDir(context), newId)
                val moved = try {
                    if (!itemDir.mkdirs() && !itemDir.isDirectory) {
                        false
                    } else {
                        val meta = JSONObject()
                            .put("name", name)
                            .put("originalPath", originalPath)
                            .put(
                                "addedAt",
                                obj.optLong(
                                    "addedAt",
                                    System.currentTimeMillis(),
                                ),
                            )
                            .put(
                                "sizeBytes",
                                FileOps.treeSize(payload),
                            )
                            .put(
                                "isDirectory",
                                obj.optBoolean(
                                    "isDirectory",
                                    payload.isDirectory,
                                ),
                            )
                        File(itemDir, "meta.json")
                            .writeText(meta.toString(), Charsets.UTF_8)
                        FileOps.moveToExact(payload, File(itemDir, name))
                    }
                } catch (e: Exception) {
                    false
                }
                if (moved) {
                    ok++
                } else {
                    FileOps.deleteRecursive(itemDir)
                    fail++
                }
                onProgress?.invoke(
                    OpProgress(
                        "Importing Vault backup",
                        ok + fail,
                        manifestItems.length(),
                        if (manifestItems.length() == 0) 100
                        else ((ok + fail) * 100 /
                            manifestItems.length()).coerceIn(0, 100),
                        name,
                    )
                )
            }
            when {
                ok == 0 && fail == 0 ->
                    OpResult(0, 0, "Backup was empty — nothing imported")
                fail == 0 -> OpResult(
                    ok, 0,
                    "Imported $ok item(s) into Vault ✓" +
                        if (renamed > 0) {
                            " ($renamed renamed to avoid overwrite)"
                        } else {
                            ""
                        },
                )
                else -> OpResult(
                    ok, fail,
                    "Imported $ok item(s), $fail failed",
                )
            }
        } catch (e: Exception) {
            OpResult(0, 1, "Vault backup import failed — file may be damaged")
        } finally {
            FileOps.deleteRecursive(tempDir)
        }
    }
}
