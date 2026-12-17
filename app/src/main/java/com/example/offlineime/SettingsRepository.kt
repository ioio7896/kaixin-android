package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences

/** Shared settings storage and compatibility readers for existing installations. */
internal object SettingsRepository {
    // A legacy switch was on by default. Only confirmation of the new prompt writes this key.
    const val CLIPBOARD_AUTO_CAPTURE: String = "clipboard_auto_capture_opt_in"

    @JvmStatic
    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    @JvmStatic
    fun integer(preferences: SharedPreferences, key: String, fallback: Int): Int {
        try {
            return preferences.getInt(key, fallback)
        } catch (legacy: ClassCastException) {
            return integer(preferences.getAll(), key, fallback)
        }
    }

    @JvmStatic
    fun integer(values: Map<String, *>, key: String, fallback: Int): Int {
        val stored: Any? = values[key]
        if (stored is Int) return (stored).toInt()
        if (stored is String) {
            try {
                return Integer.parseInt((stored as String))
            } catch (ignored: NumberFormatException) {}
        }
        return fallback
    }

    @JvmStatic
    fun bool(values: Map<String, *>, key: String, fallback: Boolean): Boolean {
        val stored: Any? = values[key]
        return (if (stored is Boolean) stored else fallback)
    }

    @JvmStatic
    fun string(values: Map<String, *>, key: String, fallback: String): String {
        val stored: Any? = values[key]
        return (if (stored is String) (stored as String) else fallback)
    }
}
