package com.somdatt.spfilemanager.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/** One installed app, metadata captured once off the UI thread. */
data class InstalledApp(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystem: Boolean,
    val isLaunchable: Boolean,
    /** Base APK + split APKs total. App data/cache are NOT included:
     *  reading those needs Usage Access, which we deliberately do
     *  not request. The UI labels this "APK size". */
    val apkSizeBytes: Long,
    val splitCount: Int,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val sourceDir: String,
    val splitSourceDirs: List<String>,
)

/**
 * App manager data layer (v1.0.5).
 *
 * Permission choice: QUERY_ALL_PACKAGES (declared in the manifest,
 * no runtime dialog). A <queries> MAIN/LAUNCHER declaration would
 * only reveal launchable apps, which makes the System/User filter
 * and APK extraction incomplete — the whole point of an app
 * manager. Distribution is via GitHub Releases, not Play, so the
 * Play policy restriction on this permission does not apply; it is
 * still the only broad permission added, and the list is loaded
 * only when the Apps screen opens (launch time unaffected).
 */
object AppManager {

    /**
     * All installed apps, sorted by label. Call off the UI thread:
     * getInstalledPackages + label loading + APK stat per app.
     * Icons are NOT loaded here — see [iconBitmap], per visible row.
     */
    fun loadApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val packages = try {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        } catch (e: Exception) {
            return emptyList()
        }
        val apps = ArrayList<InstalledApp>(packages.size)
        for (pkg in packages) {
            val info = pkg.applicationInfo ?: continue
            try {
                val label = pm.getApplicationLabel(info).toString()
                    .ifEmpty { pkg.packageName }
                val sourceDir = info.sourceDir ?: continue
                val splits = info.splitSourceDirs?.toList() ?: emptyList()
                var size = File(sourceDir).length().coerceAtLeast(0L)
                for (split in splits) {
                    size += File(split).length().coerceAtLeast(0L)
                }
                val versionCode = if (Build.VERSION.SDK_INT >= 28) {
                    pkg.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkg.versionCode.toLong()
                }
                apps.add(
                    InstalledApp(
                        label = label,
                        packageName = pkg.packageName,
                        versionName = pkg.versionName ?: "",
                        versionCode = versionCode,
                        isSystem = (info.flags and
                            ApplicationInfo.FLAG_SYSTEM) != 0,
                        isLaunchable =
                            pm.getLaunchIntentForPackage(
                                pkg.packageName
                            ) != null,
                        apkSizeBytes = size,
                        splitCount = splits.size,
                        firstInstallTime = pkg.firstInstallTime,
                        lastUpdateTime = pkg.lastUpdateTime,
                        sourceDir = sourceDir,
                        splitSourceDirs = splits,
                    )
                )
            } catch (e: Exception) {
                // One broken package must not kill the whole list.
                continue
            }
        }
        return apps.sortedBy { it.label.lowercase() }
    }

    // -- Icons (bounded cache, drawn at small size) ---------------------------

    private val iconCache = LruCache<String, Bitmap>(96)

    /**
     * App icon as a small bitmap, cached. Adaptive icons and legacy
     * bitmap icons both draw through Canvas. Call off the UI thread
     * for the first load of each package.
     */
    fun iconBitmap(context: Context, packageName: String): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val drawable: Drawable = context.packageManager
                .getApplicationIcon(packageName)
            val sizePx = 96
            val bitmap = Bitmap.createBitmap(
                sizePx, sizePx, Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            iconCache.put(packageName, bitmap)
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    // -- Actions ---------------------------------------------------------------

    fun openApp(context: Context, app: InstalledApp): Boolean {
        return try {
            val intent = context.packageManager
                .getLaunchIntentForPackage(app.packageName)
                ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openAppInfo(context: Context, app: InstalledApp): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${app.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** System uninstall confirmation for [app]. */
    fun uninstallIntent(app: InstalledApp): Intent =
        Intent(
            Intent.ACTION_DELETE,
            Uri.parse("package:${app.packageName}"),
        )

    /**
     * Extract the app's APK into [destDir] (created if needed).
     *
     * Single-APK apps: copied as "Label-version.apk".
     * Split-APK apps: base + splits are zipped into
     * "Label-version.apks" (the .apks bundle format split
     * installers understand; a plain base.apk alone would not
     * install). The result message says which happened.
     * Never overwrites: unique name. Streamed, with progress.
     */
    fun extractApk(
        app: InstalledApp,
        destDir: File,
        onProgress: ((OpProgress) -> Unit)? = null,
    ): OpResult {
        return try {
            if (!destDir.exists()) destDir.mkdirs()
            if (!destDir.isDirectory) {
                return OpResult(0, 1, "Extract folder could not be created")
            }
            val safeLabel = app.label
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                .trim().ifEmpty { app.packageName }
            val versionSuffix = if (app.versionName.isNotEmpty()) {
                "-${app.versionName}"
            } else {
                ""
            }
            val totalBytes = app.apkSizeBytes.coerceAtLeast(1L)
            var doneBytes = 0L
            fun emit(name: String, finished: Boolean = false) {
                val percent = if (finished) {
                    100
                } else {
                    (doneBytes * 100 / totalBytes).toInt()
                        .coerceIn(0, 99)
                }
                onProgress?.invoke(
                    OpProgress("Extracting APK", 0, 1, percent, name)
                )
            }
            emit(app.label)
            if (app.splitSourceDirs.isEmpty()) {
                val target = FileOps.uniqueTarget(
                    destDir, "$safeLabel$versionSuffix.apk"
                )
                File(app.sourceDir).inputStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            doneBytes += read
                            emit(target.name)
                        }
                    }
                }
                emit(target.name, finished = true)
                Scanner.invalidateCaches()
                OpResult(
                    1, 0,
                    "Extracted \"${target.name}\" to " +
                        "${destDir.name} (${Format.size(target.length())}) ✓",
                )
            } else {
                val target = FileOps.uniqueTarget(
                    destDir, "$safeLabel$versionSuffix.apks"
                )
                val parts = listOf(app.sourceDir) + app.splitSourceDirs
                ZipOutputStream(target.outputStream().buffered())
                    .use { zip ->
                        for (part in parts) {
                            val partFile = File(part)
                            zip.putNextEntry(ZipEntry(partFile.name))
                            partFile.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    zip.write(buffer, 0, read)
                                    doneBytes += read
                                    emit(partFile.name)
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                emit(target.name, finished = true)
                Scanner.invalidateCaches()
                OpResult(
                    1, 0,
                    "Extracted \"${target.name}\" to ${destDir.name} " +
                        "(base + ${app.splitCount} split APK(s) in " +
                        "one .apks bundle) ✓",
                )
            }
        } catch (e: Exception) {
            OpResult(0, 1, "APK extract failed — check permission/space")
        }
    }

    /**
     * Export an apps list as pretty-printed JSON (v1.0.6).
     *
     * The caller chooses the exact list (current filtered/search/sorted
     * list or every installed app) and the destination through the
     * system file picker. Metadata only — no APK files are included.
     * Dates are exported both as epoch milliseconds and ISO-8601 text
     * so the file is easy to use in scripts and easy to read by eye.
     */
    fun exportAppsJson(
        apps: List<InstalledApp>,
        listName: String,
        output: OutputStream,
    ): OpResult {
        return try {
            val exportedAt = System.currentTimeMillis()
            val appsJson = JSONArray()
            for (app in apps) {
                appsJson.put(
                    JSONObject()
                        .put("name", app.label)
                        .put("packageName", app.packageName)
                        .put("versionName", app.versionName)
                        .put("versionCode", app.versionCode)
                        .put("type", if (app.isSystem) "system" else "user")
                        .put("isSystem", app.isSystem)
                        .put("isLaunchable", app.isLaunchable)
                        .put("apkSizeBytes", app.apkSizeBytes)
                        .put("apkSize", Format.size(app.apkSizeBytes))
                        .put("splitCount", app.splitCount)
                        .put("firstInstallTime", app.firstInstallTime)
                        .put(
                            "firstInstallDate",
                            Instant.ofEpochMilli(app.firstInstallTime)
                                .toString(),
                        )
                        .put("lastUpdateTime", app.lastUpdateTime)
                        .put(
                            "lastUpdateDate",
                            Instant.ofEpochMilli(app.lastUpdateTime)
                                .toString(),
                        )
                        .put("sourceDir", app.sourceDir)
                        .put(
                            "splitSourceDirs",
                            JSONArray(app.splitSourceDirs),
                        )
                )
            }
            val root = JSONObject()
                .put("app", "SP File Manager")
                .put("exportType", "apps-list")
                .put("list", listName)
                .put("exportedAt", exportedAt)
                .put(
                    "exportedDate",
                    Instant.ofEpochMilli(exportedAt).toString(),
                )
                .put("count", apps.size)
                .put("apps", appsJson)
            output.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(root.toString(2))
                writer.newLine()
            }
            OpResult(
                apps.size, 0,
                "Exported ${apps.size} app(s) to JSON ✓",
            )
        } catch (e: Exception) {
            OpResult(0, 1, "Apps JSON export failed")
        }
    }
}
