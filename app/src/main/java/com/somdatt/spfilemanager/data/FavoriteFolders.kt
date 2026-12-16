package com.somdatt.spfilemanager.data

import android.content.Context
import java.io.File
import org.json.JSONArray

/**
 * Favorite (starred) folders (v1.0.5; the Recent files list that
 * shared this file was removed in v1.3.0).
 *
 * Distinct from SP Player's Favorites (media only, in PlayerStore):
 * these are file-manager level starred folders for quick jumping.
 *
 * Stored as a small JSON array in the same SharedPreferences file as
 * AppPrefs. Capped, de-duplicated, newest first. Stale entries
 * (deleted/moved folders) are pruned when the list is read for
 * display — call [favoriteFolders] off the UI thread.
 */
object FavoriteFolders {

    private const val PREFS = "sp_file_manager"
    private const val MAX_FAVORITE_FOLDERS = 50

    private fun prefs(context: Context) =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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
