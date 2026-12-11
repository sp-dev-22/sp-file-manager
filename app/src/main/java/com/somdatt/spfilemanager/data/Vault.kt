package com.somdatt.spfilemanager.data

import android.content.Context
import java.io.File
import java.util.UUID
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
}
