package com.somdatt.spfilemanager.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Repeat behaviour shared by the video and audio players. */
enum class RepeatMode { OFF, ONE, ALL }

/** Video resize modes (see Players.kt for how each one is laid out). */
enum class AspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill / Crop"),
    STRETCH("Stretch"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
}

/** One saved playback position, for resume + the Continue list. */
data class ResumeEntry(
    val path: String,
    val positionMs: Int,
    val durationMs: Int,
    val updatedAt: Long,
    val isVideo: Boolean,
) {
    val name: String get() = File(path).name
    val fraction: Float
        get() = if (durationMs > 0) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

/** A user-created playlist (audio and/or video file paths, in order). */
data class CustomPlaylist(
    val id: String,
    val name: String,
    val paths: List<String>,
)

/**
 * All SP Player persistence in one place: settings, resume positions,
 * Continue list, Favorites, Recently Played, custom playlists and the
 * Play Next / Add to Queue holding queue.
 *
 * Storage is a single SharedPreferences file with small JSON documents
 * (org.json is part of Android — no new dependency, no Room). Lists are
 * capped so the file stays tiny on low-RAM phones. Every read tolerates
 * corrupt/missing data by falling back to defaults.
 */
object PlayerStore {

    private const val PREFS = "sp_player"
    private const val MAX_RESUME = 60
    private const val MAX_RECENT = 50
    private const val MAX_FAVORITES = 200
    private const val MAX_QUEUE = 100

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // -- Settings ------------------------------------------------------------

    /** Double-tap / skip-button seek step: 5, 10, 15 or 30 seconds. */
    fun seekSeconds(context: Context): Int =
        prefs(context).getInt("seek_seconds", 10).let {
            if (it in intArrayOf(5, 10, 15, 30)) it else 10
        }

    fun setSeekSeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt("seek_seconds", seconds).apply()
    }

    /** When on, the video player stays locked in landscape. */
    fun orientationLock(context: Context): Boolean =
        prefs(context).getBoolean("orientation_lock", false)

    fun setOrientationLock(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("orientation_lock", on).apply()
    }

    /** Remembered video brightness 0.01–1.0 (default 0.5). */
    fun brightness(context: Context): Float =
        prefs(context).getFloat("brightness", 0.5f).coerceIn(0.01f, 1f)

    fun setBrightness(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat("brightness", value.coerceIn(0.01f, 1f)).apply()
    }

    fun videoSpeed(context: Context): Float =
        prefs(context).getFloat("video_speed", 1f).coerceIn(0.25f, 3f)

    fun setVideoSpeed(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat("video_speed", value.coerceIn(0.25f, 3f)).apply()
    }

    fun audioSpeed(context: Context): Float =
        prefs(context).getFloat("audio_speed", 1f).coerceIn(0.25f, 3f)

    fun setAudioSpeed(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat("audio_speed", value.coerceIn(0.25f, 3f)).apply()
    }

    /** Volume boost in decibels, 0–12 (applied via LoudnessEnhancer). */
    fun volumeBoostDb(context: Context): Int =
        prefs(context).getInt("volume_boost_db", 0).coerceIn(0, 12)

    fun setVolumeBoostDb(context: Context, db: Int) {
        prefs(context).edit().putInt("volume_boost_db", db.coerceIn(0, 12)).apply()
    }

    /**
     * Extra-low player volume, 0–100% (default 100 = unchanged).
     * This scales the player's own output (MediaPlayer.setVolume), so
     * it goes below Android's lowest system volume step — the inverse
     * of Volume Boost. Shared by the audio player, the video player
     * and background/audio-only playback.
     */
    fun playerVolumePercent(context: Context): Int =
        prefs(context).getInt("player_volume_percent", 100).coerceIn(0, 100)

    fun setPlayerVolumePercent(context: Context, percent: Int) {
        prefs(context).edit()
            .putInt("player_volume_percent", percent.coerceIn(0, 100)).apply()
    }

    /**
     * Amplitude gain for [playerVolumePercent]. A square taper gives
     * fine control near the bottom (50% ≈ quarter amplitude, 10% ≈
     * 1% amplitude) instead of everything happening in the last
     * few percent of a linear slider.
     */
    fun playerVolumeGain(percent: Int): Float {
        val fraction = percent.coerceIn(0, 100) / 100f
        return fraction * fraction
    }

    fun repeatMode(context: Context): RepeatMode = try {
        RepeatMode.valueOf(prefs(context).getString("repeat_mode", "OFF") ?: "OFF")
    } catch (e: Exception) {
        RepeatMode.OFF
    }

    fun setRepeatMode(context: Context, mode: RepeatMode) {
        prefs(context).edit().putString("repeat_mode", mode.name).apply()
    }

    fun shuffle(context: Context): Boolean =
        prefs(context).getBoolean("shuffle", false)

    fun setShuffle(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("shuffle", on).apply()
    }

    fun aspectMode(context: Context): AspectMode = try {
        AspectMode.valueOf(prefs(context).getString("aspect_mode", "FIT") ?: "FIT")
    } catch (e: Exception) {
        AspectMode.FIT
    }

    fun setAspectMode(context: Context, mode: AspectMode) {
        prefs(context).edit().putString("aspect_mode", mode.name).apply()
    }

    // -- Resume positions / Continue list -------------------------------------

    private fun readResumeMap(context: Context): LinkedHashMap<String, ResumeEntry> {
        val map = LinkedHashMap<String, ResumeEntry>()
        try {
            val raw = prefs(context).getString("resume", null) ?: return map
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val path = o.optString("p")
                if (path.isEmpty()) continue
                map[path] = ResumeEntry(
                    path = path,
                    positionMs = o.optInt("pos"),
                    durationMs = o.optInt("dur"),
                    updatedAt = o.optLong("at"),
                    isVideo = o.optBoolean("v"),
                )
            }
        } catch (e: Exception) {
            // Corrupt data: start clean rather than crash.
        }
        return map
    }

    private fun writeResumeMap(context: Context, map: Map<String, ResumeEntry>) {
        try {
            val array = JSONArray()
            map.values.sortedByDescending { it.updatedAt }
                .take(MAX_RESUME)
                .forEach { e ->
                    array.put(
                        JSONObject()
                            .put("p", e.path)
                            .put("pos", e.positionMs)
                            .put("dur", e.durationMs)
                            .put("at", e.updatedAt)
                            .put("v", e.isVideo)
                    )
                }
            prefs(context).edit().putString("resume", array.toString()).apply()
        } catch (e: Exception) {
            // Saving a position must never crash playback.
        }
    }

    /**
     * Save where playback stopped. Positions in the first 5 seconds or
     * within 10 seconds of the end clear the entry instead (nothing
     * meaningful to resume), which also keeps finished files out of the
     * Continue list.
     */
    fun saveResume(
        context: Context,
        path: String,
        positionMs: Int,
        durationMs: Int,
        isVideo: Boolean,
    ) {
        if (path.isEmpty()) return
        val nearEnd = durationMs > 0 && positionMs >= durationMs - 10_000
        if (positionMs < 5_000 || nearEnd) {
            clearResume(context, path)
            return
        }
        val map = readResumeMap(context)
        map[path] = ResumeEntry(
            path = path,
            positionMs = positionMs,
            durationMs = durationMs,
            updatedAt = System.currentTimeMillis(),
            isVideo = isVideo,
        )
        writeResumeMap(context, map)
    }

    fun resumeFor(context: Context, path: String): ResumeEntry? =
        readResumeMap(context)[path]

    fun clearResume(context: Context, path: String) {
        val map = readResumeMap(context)
        if (map.remove(path) != null) writeResumeMap(context, map)
    }

    /** Continue Watching/Listening, newest first, files that still exist. */
    fun continueList(context: Context): List<ResumeEntry> =
        readResumeMap(context).values
            .sortedByDescending { it.updatedAt }
            .filter { File(it.path).isFile }

    // -- Favorites -------------------------------------------------------------

    private fun readStringList(context: Context, key: String): MutableList<String> {
        val list = mutableListOf<String>()
        try {
            val raw = prefs(context).getString(key, null) ?: return list
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotEmpty()) list.add(value)
            }
        } catch (e: Exception) {
            // Corrupt data: start clean.
        }
        return list
    }

    private fun writeStringList(context: Context, key: String, list: List<String>) {
        try {
            val array = JSONArray()
            list.forEach { array.put(it) }
            prefs(context).edit().putString(key, array.toString()).apply()
        } catch (e: Exception) {
            // Never crash over bookkeeping.
        }
    }

    fun favorites(context: Context): List<String> =
        readStringList(context, "favorites").filter { File(it).isFile }

    fun isFavorite(context: Context, path: String): Boolean =
        readStringList(context, "favorites").contains(path)

    /** Returns the new state: true = now a favorite. */
    fun toggleFavorite(context: Context, path: String): Boolean {
        val list = readStringList(context, "favorites")
        val nowFavorite = if (list.contains(path)) {
            list.remove(path)
            false
        } else {
            list.add(0, path)
            true
        }
        writeStringList(context, "favorites", list.take(MAX_FAVORITES))
        return nowFavorite
    }

    // -- Recently played ---------------------------------------------------------

    fun addRecent(context: Context, path: String) {
        if (path.isEmpty()) return
        val list = readStringList(context, "recent")
        list.remove(path)
        list.add(0, path)
        writeStringList(context, "recent", list.take(MAX_RECENT))
    }

    fun recent(context: Context): List<String> =
        readStringList(context, "recent").filter { File(it).isFile }

    fun clearRecent(context: Context) {
        writeStringList(context, "recent", emptyList())
    }

    // -- Custom playlists ----------------------------------------------------------

    fun playlists(context: Context): List<CustomPlaylist> {
        val result = mutableListOf<CustomPlaylist>()
        try {
            val raw = prefs(context).getString("playlists", null) ?: return result
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val pathsArray = o.optJSONArray("paths") ?: JSONArray()
                val paths = mutableListOf<String>()
                for (j in 0 until pathsArray.length()) {
                    val p = pathsArray.optString(j)
                    if (p.isNotEmpty()) paths.add(p)
                }
                result.add(
                    CustomPlaylist(
                        id = o.optString("id"),
                        name = o.optString("name", "Playlist"),
                        paths = paths,
                    )
                )
            }
        } catch (e: Exception) {
            // Corrupt data: start clean.
        }
        return result.filter { it.id.isNotEmpty() }
    }

    private fun writePlaylists(context: Context, playlists: List<CustomPlaylist>) {
        try {
            val array = JSONArray()
            playlists.forEach { pl ->
                val paths = JSONArray()
                pl.paths.forEach { paths.put(it) }
                array.put(
                    JSONObject()
                        .put("id", pl.id)
                        .put("name", pl.name)
                        .put("paths", paths)
                )
            }
            prefs(context).edit().putString("playlists", array.toString()).apply()
        } catch (e: Exception) {
            // Never crash over bookkeeping.
        }
    }

    fun createPlaylist(context: Context, name: String): CustomPlaylist {
        val playlist = CustomPlaylist(
            id = "pl_${System.currentTimeMillis()}",
            name = name.trim().ifEmpty { "Playlist" },
            paths = emptyList(),
        )
        writePlaylists(context, playlists(context) + playlist)
        return playlist
    }

    fun deletePlaylist(context: Context, id: String) {
        writePlaylists(context, playlists(context).filter { it.id != id })
    }

    /** Adds [path] if not already present. Returns true if it was added. */
    fun addToPlaylist(context: Context, id: String, path: String): Boolean {
        var added = false
        val updated = playlists(context).map { pl ->
            if (pl.id == id && path !in pl.paths) {
                added = true
                pl.copy(paths = pl.paths + path)
            } else {
                pl
            }
        }
        if (added) writePlaylists(context, updated)
        return added
    }

    fun removeFromPlaylist(context: Context, id: String, path: String) {
        val updated = playlists(context).map { pl ->
            if (pl.id == id) pl.copy(paths = pl.paths - path) else pl
        }
        writePlaylists(context, updated)
    }

    // -- Play Next / Add to Queue holding queue ----------------------------------
    //
    // When no matching player is running, queued files wait here. The next
    // time a player of the same kind starts, it takes its queued files
    // (in order, Play Next items first) and plays them after the current
    // file. When the audio service is already playing the same kind, the
    // file list inserts directly into the live playlist instead and this
    // holding queue is not used.

    fun queue(context: Context): List<String> = readStringList(context, "queue")

    fun enqueue(context: Context, path: String, playNext: Boolean) {
        val list = readStringList(context, "queue")
        list.remove(path)
        if (playNext) list.add(0, path) else list.add(path)
        writeStringList(context, "queue", list.take(MAX_QUEUE))
    }

    /** Put unplayed queue items back at the front, keeping their order. */
    fun requeueFront(context: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        val rest = readStringList(context, "queue").filter { it !in paths }
        writeStringList(context, "queue", (paths + rest).take(MAX_QUEUE))
    }

    /**
     * Take (and remove) every queued file of [kind] that still exists.
     * Files of the other kind stay queued for their own player.
     */
    fun consumeQueue(context: Context, kind: FileKind): List<String> {
        val all = readStringList(context, "queue")
        val taken = all.filter {
            FileTypes.kindFromName(File(it).name) == kind && File(it).isFile
        }
        if (taken.isNotEmpty()) {
            writeStringList(context, "queue", all - taken.toSet())
        }
        return taken
    }
}
