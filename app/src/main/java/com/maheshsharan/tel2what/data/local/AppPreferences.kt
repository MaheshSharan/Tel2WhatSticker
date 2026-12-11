package com.maheshsharan.tel2what.data.local

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

/**
 * Persists user workflow preferences and update check metadata.
 */
class AppPreferences(context: Context) {

    companion object {
        const val PREFS_NAME = "tel2what_prefs"
        private const val KEY_DEFAULT_AUTHOR = "default_author"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PREFER_UNEXPORTED = "prefer_unexported_selection"
        private const val KEY_DEFAULT_FIRST_30 = "default_convert_first_30"
        private const val KEY_UPDATE_LAST_CHECK = "update_last_check_ms"
        private const val KEY_UPDATE_ETAG = "update_etag"
        private const val KEY_UPDATE_CACHED_JSON = "update_cached_json"
        private const val KEY_UPDATE_SKIPPED = "update_skipped_version"

        const val THEME_SYSTEM = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        const val THEME_LIGHT = AppCompatDelegate.MODE_NIGHT_NO
        const val THEME_DARK = AppCompatDelegate.MODE_NIGHT_YES
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var defaultAuthor: String
        get() = prefs.getString(KEY_DEFAULT_AUTHOR, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_DEFAULT_AUTHOR, value.trim()) }

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)
        set(value) {
            prefs.edit { putInt(KEY_THEME_MODE, value) }
            AppCompatDelegate.setDefaultNightMode(value)
        }

    var preferUnexportedSelection: Boolean
        get() = prefs.getBoolean(KEY_PREFER_UNEXPORTED, true)
        set(value) = prefs.edit { putBoolean(KEY_PREFER_UNEXPORTED, value) }

    var defaultConvertFirst30: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_FIRST_30, false)
        set(value) = prefs.edit { putBoolean(KEY_DEFAULT_FIRST_30, value) }

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_CHECK, 0L)
        set(value) = prefs.edit { putLong(KEY_UPDATE_LAST_CHECK, value) }

    var updateEtag: String?
        get() = prefs.getString(KEY_UPDATE_ETAG, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_ETAG, value) }

    var cachedReleaseJson: String?
        get() = prefs.getString(KEY_UPDATE_CACHED_JSON, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_CACHED_JSON, value) }

    var skippedUpdateVersion: String?
        get() = prefs.getString(KEY_UPDATE_SKIPPED, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_SKIPPED, value) }

    fun applyTheme() {
        AppCompatDelegate.setDefaultNightMode(themeMode)
    }
}
