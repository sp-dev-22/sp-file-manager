package com.somdatt.spfilemanager.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.somdatt.spfilemanager.MainActivity
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * System Alert Notifications (v1.2.0).
 *
 * No background polling and no battery drain: checks run only when
 * the app opens or right after a Cleaner / WhatsApp Cleaner scan the
 * user started. Every alert type is throttled to at most once a day,
 * and the whole system can be turned off in Settings
 * ([AppPrefs.systemAlertsEnabled], ON by default).
 *
 * Alerts:
 *  - low internal storage (under 1 GB free or under 10% free)
 *  - Recycle Bin getting large (over 500 MB) or holding items older
 *    than 25 days (they auto-clean at 30 days)
 *  - WhatsApp data over 500 MB after a WhatsApp Cleaner scan
 *  - cleaner suggestion after a Cleaner scan finds over 500 MB of
 *    large files / over 200 MB of duplicate waste
 *  - app update available (GitHub latest release, checked at most
 *    once a day on app open, fails silently when offline)
 *
 * Tapping an alert opens the relevant screen. English text only.
 */
object SystemAlerts {

    private const val CHANNEL_ID = "sp_system_alerts"
    private const val THROTTLE_MS = 24L * 60 * 60 * 1000
    private const val MB = 1024L * 1024L

    private const val ID_LOW_STORAGE = 4101
    private const val ID_TRASH = 4102
    private const val ID_WHATSAPP = 4103
    private const val ID_CLEANER = 4104
    private const val ID_UPDATE = 4105

    /** Screen keys understood by MainActivity's alert-tap handling. */
    const val SCREEN_HOME = "home"
    const val SCREEN_CLEANER = "cleaner"
    const val SCREEN_WHATSAPP = "whatsapp"
    const val SCREEN_TRASH = "trash"

    private fun enabled(context: Context): Boolean =
        AppPrefs.systemAlertsEnabled(context)

    /** True (and records the time) when [type] may alert again. */
    private fun throttleOk(context: Context, type: String): Boolean {
        val now = System.currentTimeMillis()
        if (now - AppPrefs.lastAlertAt(context, type) < THROTTLE_MS) {
            return false
        }
        AppPrefs.setLastAlertAt(context, type, now)
        return true
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "System alerts",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description =
                        "Low storage, Recycle Bin, WhatsApp data, " +
                            "cleaner suggestions and app updates"
                }
            )
        }
    }

    private fun notify(
        context: Context,
        id: Int,
        title: String,
        text: String,
        screen: String? = null,
        url: String? = null,
    ) {
        if (!enabled(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        ensureChannel(context)
        val intent = if (url != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_SCREEN, screen ?: SCREEN_HOME)
            }
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(id, notification)
        } catch (e: Exception) {
            // Notifications blocked by the user/system: stay silent.
        }
    }

    /**
     * Checks that run once when the app opens. Call off the UI thread:
     * storage/trash reads plus one small, throttled network request
     * for the update check.
     */
    fun checkOnAppOpen(context: Context) {
        if (!enabled(context)) return
        try {
            checkLowStorage(context)
        } catch (e: Exception) {
            // Never let an alert check break app opening.
        }
        try {
            checkTrash(context)
        } catch (e: Exception) {
        }
        try {
            checkUpdate(context)
        } catch (e: Exception) {
        }
    }

    private fun checkLowStorage(context: Context) {
        val primary = Storage.volumesCached(context)
            .firstOrNull { it.isPrimary } ?: return
        if (primary.totalBytes <= 0) return
        val freeFraction =
            primary.freeBytes.toFloat() / primary.totalBytes.toFloat()
        if (primary.freeBytes >= 1024 * MB && freeFraction >= 0.10f) return
        if (!throttleOk(context, "low_storage")) return
        notify(
            context,
            ID_LOW_STORAGE,
            "Storage almost full",
            "Only ${Format.size(primary.freeBytes)} free on " +
                "Internal Storage. Open the Cleaner to free up space.",
            screen = SCREEN_CLEANER,
        )
    }

    private fun checkTrash(context: Context) {
        val roots = Storage.volumesCached(context).map { it.root }
        val items = Trash.list(roots)
        if (items.isEmpty()) return
        val total = items.sumOf { it.sizeBytes }
        val oldest = items.minOf { it.deletedAt }
        val ageDays = (System.currentTimeMillis() - oldest) /
            (24L * 60 * 60 * 1000)
        if (total < 500 * MB && ageDays < 25) return
        if (!throttleOk(context, "trash")) return
        val text = if (total >= 500 * MB) {
            "Recycle Bin is using ${Format.size(total)} " +
                "(${items.size} items). Empty it to free space."
        } else {
            "Recycle Bin items are $ageDays days old and will be " +
                "auto-cleaned at 30 days. Restore anything you " +
                "still need."
        }
        notify(
            context, ID_TRASH, "Recycle Bin reminder", text,
            screen = SCREEN_TRASH,
        )
    }

    /** After a WhatsApp Cleaner scan the user started. */
    fun afterWhatsAppScan(context: Context, totalBytes: Long) {
        if (!enabled(context) || totalBytes < 500 * MB) return
        if (!throttleOk(context, "whatsapp")) return
        notify(
            context,
            ID_WHATSAPP,
            "WhatsApp data is large",
            "WhatsApp is using ${Format.size(totalBytes)}. " +
                "Open WhatsApp Cleaner to review large and old files.",
            screen = SCREEN_WHATSAPP,
        )
    }

    /** After a Cleaner scan the user started. */
    fun afterCleanerScan(
        context: Context,
        largeFilesBytes: Long,
        duplicateWasteBytes: Long,
    ) {
        if (!enabled(context)) return
        val text = when {
            largeFilesBytes >= 500 * MB ->
                "Large files are using ${Format.size(largeFilesBytes)}. " +
                    "Review them in the Cleaner."
            duplicateWasteBytes >= 200 * MB ->
                "Duplicate copies waste " +
                    "${Format.size(duplicateWasteBytes)}. " +
                    "Review them in the Cleaner."
            else -> return
        }
        if (!throttleOk(context, "cleaner")) return
        notify(
            context, ID_CLEANER, "Cleaner suggestion", text,
            screen = SCREEN_CLEANER,
        )
    }

    /**
     * Update check against the GitHub latest release. At most once a
     * day, short timeouts, silent on any failure (offline, rate
     * limit, parse error). Only the release tag is read; no user
     * data is sent.
     */
    private fun checkUpdate(context: Context) {
        if (!throttleOk(context, "update_check")) return
        val connection = URL(
            "https://api.github.com/repos/sp-dev-22/" +
                "sp-file-manager/releases/latest"
        ).openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "SP-File-Manager")
        try {
            if (connection.responseCode != 200) return
            val body = connection.inputStream.bufferedReader()
                .use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val url = json.optString("html_url").trim()
            if (tag.isEmpty() || url.isEmpty()) return
            val current = try {
                context.packageManager
                    .getPackageInfo(context.packageName, 0).versionName
                    ?: return
            } catch (e: Exception) {
                return
            }
            if (!isNewer(tag.removePrefix("v"), current)) return
            if (!throttleOk(context, "update")) return
            notify(
                context,
                ID_UPDATE,
                "Update available: $tag",
                "SP File Manager $tag is available " +
                    "(you have v$current). Tap to open the release page.",
                url = url,
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Numeric dotted-version compare: is [candidate] newer than [current]? */
    private fun isNewer(candidate: String, current: String): Boolean {
        fun parts(version: String): List<Int> = version
            .split(".")
            .map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Android 13+ needs the runtime permission for alerts to show. */
    fun needsNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 && enabled(context) &&
            context.checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
}
