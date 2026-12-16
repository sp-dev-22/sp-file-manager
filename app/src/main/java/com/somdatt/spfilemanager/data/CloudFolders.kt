package com.somdatt.spfilemanager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** One user-picked cloud folder (SAF tree URI + display name). */
data class CloudFolder(
    val uriString: String,
    val name: String,
) {
    val uri: Uri get() = Uri.parse(uriString)
}

/** One document inside a cloud folder, as the provider reports it. */
data class CloudEntry(
    val documentId: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val flags: Int,
    val uri: Uri,
) {
    val isDirectory: Boolean
        get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    val supportsRename: Boolean
        get() = flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0
    val supportsDelete: Boolean
        get() = flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0
}

/**
 * Cloud folders via the Android Storage Access Framework (v1.3.0
 * experiment).
 *
 * The user picks a folder in the system picker — Google Drive (the
 * Drive app acts as a documents provider) or any other storage app.
 * The app keeps a persistent read/write URI permission for exactly
 * that tree and nothing else: no OAuth, no API key, no Drive API,
 * and no access beyond what the user picked. Removing a folder
 * releases the permission.
 *
 * SAF documents have URIs, not file paths, so the path-based
 * features (Cleaner, WhatsApp Cleaner, Dual Pane) deliberately do
 * not operate on them. All provider calls can block on the network
 * — call everything here off the UI thread.
 */
object CloudFolders {

    private const val PREFS = "sp_file_manager"
    private const val KEY = "cloud_folders"

    private fun prefs(context: Context) =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<CloudFolder> {
        return try {
            val raw = prefs(context).getString(KEY, null)
                ?: return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri")
                    val name = obj.optString("name")
                    if (uri.isNotEmpty()) {
                        add(
                            CloudFolder(
                                uri,
                                name.ifEmpty { "Cloud folder" },
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun write(context: Context, folders: List<CloudFolder>) {
        val array = JSONArray()
        folders.forEach {
            array.put(
                JSONObject()
                    .put("uri", it.uriString)
                    .put("name", it.name)
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    /**
     * Take the persistent permission for a freshly picked [treeUri]
     * and remember it. Returns the saved folder, or null when the
     * provider refused persistent access. Call off the UI thread
     * (the display-name query can hit the network).
     */
    fun add(context: Context, treeUri: Uri): CloudFolder? {
        val resolver = context.contentResolver
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(treeUri, readWrite)
        } catch (e: SecurityException) {
            // Some providers grant read-only trees.
            try {
                resolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (e2: SecurityException) {
                return null
            }
        }
        val folder = CloudFolder(
            treeUri.toString(),
            displayName(context, treeUri) ?: "Cloud folder",
        )
        val current = list(context)
            .filter { it.uriString != folder.uriString }
        write(context, current + folder)
        return folder
    }

    /** Forget [folder] and release its persistent permission. */
    fun remove(context: Context, folder: CloudFolder) {
        write(
            context,
            list(context).filter { it.uriString != folder.uriString },
        )
        try {
            context.contentResolver.releasePersistableUriPermission(
                folder.uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            // Already released/revoked — nothing to do.
        }
    }

    /** Display name of the picked tree root, if the provider gives one. */
    fun displayName(context: Context, treeUri: Uri): String? {
        return try {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri, rootId,
            )
            context.contentResolver.query(
                rootUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    fun rootDocumentId(treeUri: Uri): String =
        DocumentsContract.getTreeDocumentId(treeUri)

    fun documentUri(treeUri: Uri, documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    /**
     * Children of [parentDocumentId] inside [treeUri], folders first.
     * Throws on provider/permission errors — the UI shows the message
     * instead of crashing. Call off the UI thread.
     */
    fun listChildren(
        context: Context,
        treeUri: Uri,
        parentDocumentId: String,
    ): List<CloudEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, parentDocumentId,
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
        val out = ArrayList<CloudEntry>()
        context.contentResolver.query(
            childrenUri, projection, null, null, null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID
            )
            val nameIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            val mimeIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val sizeIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_SIZE
            )
            val modifiedIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            val flagsIdx = cursor.getColumnIndex(
                DocumentsContract.Document.COLUMN_FLAGS
            )
            while (cursor.moveToNext()) {
                val documentId = if (idIdx >= 0) {
                    cursor.getString(idIdx)
                } else {
                    null
                } ?: continue
                val name = if (nameIdx >= 0) {
                    cursor.getString(nameIdx)
                } else {
                    null
                } ?: documentId
                out.add(
                    CloudEntry(
                        documentId = documentId,
                        name = name,
                        mimeType = if (mimeIdx >= 0) {
                            cursor.getString(mimeIdx) ?: ""
                        } else {
                            ""
                        },
                        size = if (sizeIdx >= 0 &&
                            !cursor.isNull(sizeIdx)
                        ) {
                            cursor.getLong(sizeIdx)
                        } else {
                            -1L
                        },
                        lastModified = if (modifiedIdx >= 0 &&
                            !cursor.isNull(modifiedIdx)
                        ) {
                            cursor.getLong(modifiedIdx)
                        } else {
                            0L
                        },
                        flags = if (flagsIdx >= 0 &&
                            !cursor.isNull(flagsIdx)
                        ) {
                            cursor.getInt(flagsIdx)
                        } else {
                            0
                        },
                        uri = documentUri(treeUri, documentId),
                    )
                )
            }
        }
        return out.sortedWith(
            compareByDescending<CloudEntry> { it.isDirectory }
                .thenBy { it.name.lowercase() }
        )
    }

    /** Create a sub-folder. Returns false when the provider refuses. */
    fun createFolder(
        context: Context,
        parentUri: Uri,
        name: String,
    ): Boolean {
        return try {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            ) != null
        } catch (e: Exception) {
            false
        }
    }

    /** Rename a document. Returns false when the provider refuses. */
    fun rename(context: Context, entry: CloudEntry, newName: String): Boolean {
        return try {
            DocumentsContract.renameDocument(
                context.contentResolver, entry.uri, newName,
            ) != null
        } catch (e: Exception) {
            false
        }
    }

    /** Delete a document. Returns false when the provider refuses. */
    fun delete(context: Context, entry: CloudEntry): Boolean {
        return try {
            DocumentsContract.deleteDocument(
                context.contentResolver, entry.uri,
            )
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Stream-copy [entry] into Download/SP Cloud Downloads on the
     * phone (never overwriting: conflicts get a " (1)" name).
     * [onProgress] receives bytes copied so far. Returns the saved
     * file, or null on failure. Call off the UI thread.
     */
    fun downloadToPhone(
        context: Context,
        entry: CloudEntry,
        onProgress: (Long) -> Unit,
    ): File? {
        val downloadDir = File(
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            ),
            "SP Cloud Downloads",
        )
        return try {
            if (!downloadDir.isDirectory && !downloadDir.mkdirs()) {
                return null
            }
            val target = uniqueFile(downloadDir, entry.name)
            val input = context.contentResolver.openInputStream(entry.uri)
                ?: return null
            input.use { stream ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        onProgress(copied)
                    }
                }
            }
            target
        } catch (e: Exception) {
            null
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        val safeName = name.replace('/', '_').ifEmpty { "download" }
        var candidate = File(dir, safeName)
        if (!candidate.exists()) return candidate
        val dot = safeName.lastIndexOf('.')
        val base = if (dot > 0) safeName.substring(0, dot) else safeName
        val ext = if (dot > 0) safeName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }
}
