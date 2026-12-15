package com.somdatt.spfilemanager.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom

/** How the hidden vault is opened (chosen by the user in Settings). */
enum class VaultTrigger(val label: String) {
    LONG_PRESS_TITLE("Long-press the app title"),
    TRIPLE_TAP_TITLE("Triple-tap the app title"),
    STORAGE_TAPS("Tap the storage bar 5 times"),
    SECRET_WORD("Type a secret word in search"),
}

/**
 * App-wide preferences for v1.0.4 features: hidden files, recycle bin
 * and the hidden vault. One small SharedPreferences file, no new
 * dependency. The vault PIN is never stored in plain text — only a
 * salted SHA-256 hash (the vault itself is hide-only in app-private
 * storage, not encrypted, by the user's decision).
 */
object AppPrefs {

    private const val PREFS = "sp_file_manager"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // -- Hidden dot-files ----------------------------------------------------

    /** Dot-files/dot-folders are hidden by default. */
    fun showHidden(context: Context): Boolean =
        prefs(context).getBoolean("show_hidden", false)

    fun setShowHidden(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean("show_hidden", show).apply()
    }

    // -- Recycle bin -----------------------------------------------------------

    /** Delete moves to the recycle bin unless the user turns it off. */
    fun recycleBinEnabled(context: Context): Boolean =
        prefs(context).getBoolean("recycle_bin", true)

    fun setRecycleBinEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("recycle_bin", enabled).apply()
    }

    // -- List display: Small Cards + saved sort/filter (v1.1.0) --------------

    /** Compact ("small card") rows in file / WhatsApp lists. */
    fun smallCards(context: Context): Boolean =
        prefs(context).getBoolean("small_cards", false)

    fun setSmallCards(context: Context, small: Boolean) {
        prefs(context).edit().putBoolean("small_cards", small).apply()
    }

    /** Saved file-list sort: field name (NAME/DATE/SIZE) + direction. */
    fun fileSortField(context: Context): String =
        prefs(context).getString("file_sort_field", "NAME") ?: "NAME"

    fun fileSortAscending(context: Context): Boolean =
        prefs(context).getBoolean("file_sort_ascending", true)

    fun setFileSort(context: Context, field: String, ascending: Boolean) {
        prefs(context).edit()
            .putString("file_sort_field", field)
            .putBoolean("file_sort_ascending", ascending)
            .apply()
    }

    /** Saved WhatsApp Cleaner sort: SIZE / DATE / NAME. */
    fun whatsAppSort(context: Context): String =
        prefs(context).getString("wa_sort", "SIZE") ?: "SIZE"

    fun setWhatsAppSort(context: Context, sort: String) {
        prefs(context).edit().putString("wa_sort", sort).apply()
    }

    /** Saved WhatsApp Cleaner filter: ALL / SENT / RECEIVED. */
    fun whatsAppFilter(context: Context): String =
        prefs(context).getString("wa_filter", "ALL") ?: "ALL"

    fun setWhatsAppFilter(context: Context, filter: String) {
        prefs(context).edit().putString("wa_filter", filter).apply()
    }

    // -- System Alert Notifications (v1.2.0) ----------------------------------

    /** System alerts (low storage, big Recycle Bin / WhatsApp data,
     *  cleaner suggestions, app update). ON by default, easy to turn
     *  off in Settings; each alert type is throttled to once a day. */
    fun systemAlertsEnabled(context: Context): Boolean =
        prefs(context).getBoolean("system_alerts", true)

    fun setSystemAlertsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("system_alerts", enabled).apply()
    }

    /** Last time an alert of [type] was shown (epoch millis, 0 = never). */
    fun lastAlertAt(context: Context, type: String): Long =
        prefs(context).getLong("alert_last_$type", 0L)

    fun setLastAlertAt(context: Context, type: String, at: Long) {
        prefs(context).edit().putLong("alert_last_$type", at).apply()
    }

    // -- Vault -----------------------------------------------------------------

    fun vaultTrigger(context: Context): VaultTrigger {
        val name = prefs(context).getString(
            "vault_trigger", VaultTrigger.LONG_PRESS_TITLE.name
        )
        return VaultTrigger.entries.firstOrNull { it.name == name }
            ?: VaultTrigger.LONG_PRESS_TITLE
    }

    fun setVaultTrigger(context: Context, trigger: VaultTrigger) {
        prefs(context).edit().putString("vault_trigger", trigger.name).apply()
    }

    fun vaultSecretWord(context: Context): String =
        prefs(context).getString("vault_secret_word", "") ?: ""

    fun setVaultSecretWord(context: Context, word: String) {
        prefs(context).edit()
            .putString("vault_secret_word", word.trim()).apply()
    }

    fun hasVaultPin(context: Context): Boolean =
        !prefs(context).getString("vault_pin_hash", null).isNullOrEmpty()

    fun setVaultPin(context: Context, pin: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        prefs(context).edit()
            .putString("vault_pin_salt", salt)
            .putString("vault_pin_hash", hashPin(salt, pin))
            .apply()
    }

    fun checkVaultPin(context: Context, pin: String): Boolean {
        val salt = prefs(context).getString("vault_pin_salt", null)
            ?: return false
        val expected = prefs(context).getString("vault_pin_hash", null)
            ?: return false
        return MessageDigest.isEqual(
            hashPin(salt, pin).toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
    }

    private fun hashPin(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
