package com.somdatt.spfilemanager.data

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** One recently opened file (file-level, not player Recently Played). */
data class RecentFile(
    val path: String,
    val openedAt: Long,
) {
    val file: File get() = File(path)
    val name: String get() = file.name
}

/**
 * Recent files + Favorite folders (v1.0.5).
 *
 * Distinct from SP Player's Favorites / Recently Played (media only,
 * in PlayerStore): these are file-manager level — every file opened
 * through the app, and starred folders for quick jumping.
 *
 * Stored as small JSON arrays in the same SharedPreferences file as
 * AppPrefs. Capped, de-duplicated, newest first. Stale entries
 * (deleted/moved files) are pruned when the list is read for display
 * — call [recentFiles]/[favoriteFolders] off the UI thread.
 */
object RecentFavorites {

    private const val PREFS = "sp_file_manager"
    private const val MAX_RECENT = 50
    private const val MAX_FAVORITE_FOLDERS = 50

    private fun prefs(context: Context) =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // -- Recent files --------------------------------------------------------

    /** Record [file] as just opened. Cheap; safe to call on open. */
    fun recordOpened(context: Context, file: File) {
        try {
            val path = file.absolutePath
            val kept = readRecentRaw(context)
                .filter { it.path != path }
                .take(MAX_RECENT - 1)
            val array = JSONArray()
            array.put(
                JSONObject()
                    .put("path", path)
                    .put("openedAt", System.currentTimeMillis())
            )
            kept.forEach {
                array.put(
                    JSONObject()
                        .put("path", it.path)
                        .put("openedAt", it.openedAt)
                )
            }
            prefs(context).edit()
                .putString("recent_files", array.toString())
                .apply()
        } catch (e: Exception) {
            // Recent list is a convenience; never block opening a file.
        }
    }

    private fun readRecentRaw(context: Context): List<RecentFile> {
        return try {
            val raw = prefs(context).getString("recent_files", null)
                ?: return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val path = obj.optString("path")
                    if (path.isNotEmpty()) {
                        add(RecentFile(path, obj.optLong("openedAt", 0L)))
                    }
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Recent files that still exist, newest first. Stale entries are
     * pruned from storage as a side effect. Call off the UI thread
     * (existence checks stat the filesystem).
     */
    fun recentFiles(context: Context): List<RecentFile> {
        val all = readRecentRaw(context)
        val alive = all.filter { it.file.isFile }
        if (alive.size != all.size) {
            val array = JSONArray()
            alive.forEach {
                array.put(
                    JSONObject()
                        .put("path", it.path)
                        .put("openedAt", it.openedAt)
                )
            }
            prefs(context).edit()
                .putString("recent_files", array.toString())
                .apply()
        }
        return alive
    }

    fun removeRecent(context: Context, path: String) {
        val kept = readRecentRaw(context).filter { it.path != path }
        val array = JSONArray()
        kept.forEach {
            array.put(
                JSONObject()
                    .put("path", it.path)
                    .put("openedAt", it.openedAt)
            )
        }
        prefs(context).edit()
            .putString("recent_files", array.toString())
            .apply()
    }

    fun clearRecent(context: Context) {
        prefs(context).edit().remove("recent_files").apply()
    }

    // -- Favorite folders ------------------------------------------------------

    private fun readFavoritePathsRaw(context: Context): List<String> {
        return try {
            val raw = prefs(context).getString("favorite_folders", null)
                ?: return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val path = array.optString(i)
                    if (path.isNotEmpty() && path !in this) add(path)
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeFavoritePaths(context: Context, paths: List<String>) {
        val array = JSONArray()
        paths.take(MAX_FAVORITE_FOLDERS).forEach { array.put(it) }
        prefs(context).edit()
            .putString("favorite_folders", array.toString())
            .apply()
    }

    fun isFavoriteFolder(context: Context, dir: File): Boolean =
        dir.absolutePath in readFavoritePathsRaw(context)

    /** Star/unstar [dir]. Returns true if it is now a favorite. */
    fun toggleFavoriteFolder(context: Context, dir: File): Boolean {
        val path = dir.absolutePath
        val current = readFavoritePathsRaw(context)
        return if (path in current) {
            writeFavoritePaths(context, current - path)
            false
        } else {
            // Newest favorite first.
            writeFavoritePaths(context, listOf(path) + current)
            true
        }
    }

    fun removeFavoriteFolder(context: Context, path: String) {
        writeFavoritePaths(
            context,
            readFavoritePathsRaw(context) - path,
        )
    }

    /**
     * Favorite folders that still exist. Stale entries are pruned.
     * Call off the UI thread.
     */
    fun favoriteFolders(context: Context): List<File> {
        val all = readFavoritePathsRaw(context)
        val alive = all.filter { File(it).isDirectory }
        if (alive.size != all.size) writeFavoritePaths(context, alive)
        return alive.map { File(it) }
    }
}
