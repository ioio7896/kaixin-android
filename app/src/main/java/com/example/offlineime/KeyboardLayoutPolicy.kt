package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.view.inputmethod.EditorInfo
import java.util.HashSet
import java.util.LinkedHashMap
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Resolves initial keyboard mode and persists user-chosen layouts.
 *
 * Priority order (Scheme A - per-app + dual TEXT/URI slot memory):
 * 1. Hard constraints (numeric/phone/datetime/password/own-word-code) when auto-detect is enabled.
 * 2. Per-app manual memory keyed by (packageName, TEXT|URI) when memory mode is per_app.
 * 3. Soft auto-detection (email, and URI when uri_default_english is enabled).
 * 4. Global last-used layout or configured default_layout.
 */
internal class KeyboardLayoutPolicy {
    companion object {
        const val PREF_LAYOUT_MEMORY_MODE: String = "layout_memory_mode"
        const val MEMORY_PER_APP: String = "per_app"
        const val MEMORY_GLOBAL: String = "global"
        const val MEMORY_FIXED: String = "fixed"
        const val PREF_AUTO_DETECT_KEYBOARD: String = "auto_detect_keyboard"
        const val PREF_URI_DEFAULT_ENGLISH: String = "uri_default_english"
        const val KEYBOARD_STATE_PREFERENCES: String = "keyboard_state"
        const val LAST_KEYBOARD_MODE: String = "last_keyboard_mode"
        const val LAST_CHINESE_MODE: String = "last_chinese_mode"
        const val BEFORE_NUMERIC_MODE: String = "before_numeric_mode"
        const val APP_MEMORY_PREFERENCES: String = "app_layout_memory"
        private const val APP_MEMORY_ENTRIES: String = "entries"
        private const val APP_MEMORY_REVISION: String = "revision"
        private const val MAX_APP_ENTRIES: Int = 100

        @JvmStatic
        fun defaultLayoutMode(settings: SharedPreferences): OfflineImeService.Mode {
            return (if (("nine" == settings.getString("default_layout", "qwerty")))
                OfflineImeService.Mode.NINE
            else OfflineImeService.Mode.PINYIN)
        }

        @JvmStatic
        fun slotFor(layoutKind: String): MemorySlot =
            (if ("uri" == layoutKind) MemorySlot.URI else MemorySlot.TEXT)

        @JvmStatic
        fun memoryKey(packageName: String, slot: MemorySlot): String =
            packageName + "|" + ((if (slot == MemorySlot.URI) "uri" else "text"))

        @JvmStatic
        fun isRememberableMode(mode: OfflineImeService.Mode): Boolean {
            return mode == OfflineImeService.Mode.PINYIN ||
                mode == OfflineImeService.Mode.NINE ||
                mode == OfflineImeService.Mode.STROKE ||
                mode == OfflineImeService.Mode.ENGLISH
        }

        @JvmStatic
        fun isChineseMode(mode: OfflineImeService.Mode): Boolean {
            return mode == OfflineImeService.Mode.PINYIN ||
                mode == OfflineImeService.Mode.NINE ||
                mode == OfflineImeService.Mode.STROKE
        }

        @JvmStatic
        fun rememberedAppCount(context: Context): Int {
            val prefs: SharedPreferences =
                context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE)
            val raw: String? = prefs.getString(APP_MEMORY_ENTRIES, "")
            if (raw == null || raw.isEmpty()) return 0
            val packages: HashSet<String> = HashSet()
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item: JSONObject? = array.optJSONObject(i)
                    if (item == null) continue
                    val key: String = item.optString("k", "")
                    val sep: Int = key.indexOf('|')
                    if (sep > 0) packages.add(key.substring(0, sep))
                }
            } catch (ignored: JSONException) {}
            return packages.size
        }

        @JvmStatic
        fun clearAppMemory(context: Context): Boolean {
            val prefs: SharedPreferences =
                context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE)
            val nextRevision: Long = prefs.getLong(APP_MEMORY_REVISION, 0L) + 1L
            return prefs
                .edit()
                .remove(APP_MEMORY_ENTRIES)
                .putLong(APP_MEMORY_REVISION, nextRevision)
                .commit()
        }

        private fun normalizeMemoryMode(value: String): String {
            if ((MEMORY_GLOBAL == value) || (MEMORY_FIXED == value)) return value
            return MEMORY_PER_APP
        }

        private fun eligiblePackageName(context: Context, info: EditorInfo?): String? {
            if (info == null || info.packageName == null) return null
            val pkg: String = info.packageName.trim()
            if (
                pkg.isEmpty() ||
                    (pkg == context.getPackageName()) ||
                    ("android" == pkg) ||
                    ("com.android.systemui" == pkg)
            ) {
                return null
            }
            return pkg
        }

        private fun savedMode(
            context: Context,
            key: String,
            fallback: OfflineImeService.Mode,
            allowEnglish: Boolean,
        ): OfflineImeService.Mode {
            val saved =
                context
                    .getSharedPreferences(KEYBOARD_STATE_PREFERENCES, Context.MODE_PRIVATE)
                    .getString(key, fallback.name)
                    .orEmpty()
            try {
                val restored: OfflineImeService.Mode = OfflineImeService.Mode.valueOf(saved)
                if (
                    isChineseMode(restored) ||
                        (allowEnglish && restored == OfflineImeService.Mode.ENGLISH)
                ) {
                    return restored
                }
            } catch (ignored: IllegalArgumentException) {}
            return fallback
        }
    }

    enum class MemorySlot {
        TEXT,
        URI,
    }

    class Resolution(
        @JvmField val mode: OfflineImeService.Mode,
        @JvmField val disableEnglishWordMode: Boolean,
        @JvmField val hardForced: Boolean,
    )

    private val appMemory: LinkedHashMap<String, OfflineImeService.Mode> =
        LinkedHashMap(32, 0.75f, true)
    private var loadedRevision: Long = -1L

    fun resolveInitialMode(
        context: Context,
        info: EditorInfo,
        layoutKind: String,
        numeric: Boolean,
        textPassword: Boolean,
        ownWordCode: Boolean,
    ): Resolution {
        if (ownWordCode) {
            return Resolution(OfflineImeService.Mode.ENGLISH, true, true)
        }
        val settings: SharedPreferences = SettingsRepository.preferences(context)
        val autoDetect: Boolean = settings.getBoolean(PREF_AUTO_DETECT_KEYBOARD, true)
        val memoryMode: String =
            normalizeMemoryMode(
                settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP) ?: MEMORY_PER_APP
            )
        val uriDefaultEnglish: Boolean = settings.getBoolean(PREF_URI_DEFAULT_ENGLISH, false)
        // Layer 1: Hard constraints (numeric / phone / datetime / password).
        if (autoDetect) {
            if (numeric) {
                return Resolution(OfflineImeService.Mode.SYMBOLS, false, true)
            }
            if (textPassword) {
                return Resolution(OfflineImeService.Mode.ENGLISH, true, true)
            }
        }
        val isEmail: Boolean = ("email" == layoutKind)
        val isUri: Boolean = ("uri" == layoutKind)
        // Layer 2: Per-app dual-slot memory (TEXT / URI).
        if ((MEMORY_PER_APP == memoryMode) && !isEmail) {
            val pkg: String? = eligiblePackageName(context, info)
            if (pkg != null) {
                ensureLoaded(context)
                val slot: MemorySlot = slotFor(layoutKind)
                var remembered: OfflineImeService.Mode? = appMemory[memoryKey(pkg, slot)]
                if (remembered == null && isUri && !uriDefaultEnglish) {
                    // When URI does not default to English and has no dedicated URI override yet,
                    // reuse the app's remembered TEXT layout for consistent in-app experience.
                    remembered = appMemory[memoryKey(pkg, MemorySlot.TEXT)]
                }
                if (remembered != null) {
                    return Resolution(remembered, false, false)
                }
            }
        }
        // Layer 3: Soft auto-detection.
        if (autoDetect) {
            if (isEmail) {
                return Resolution(OfflineImeService.Mode.ENGLISH, true, false)
            }
            if (isUri && uriDefaultEnglish) {
                return Resolution(OfflineImeService.Mode.ENGLISH, true, false)
            }
        }
        // Layer 4: Global memory or configured default layout.
        if (MEMORY_FIXED == memoryMode) {
            return Resolution(defaultLayoutMode(settings), false, false)
        }
        return Resolution(restoreGlobalMode(context, settings), false, false)
    }

    fun recordUserSelection(
        context: Context,
        session: EditorSession?,
        selected: OfflineImeService.Mode,
    ) {
        if (!isRememberableMode(selected)) return
        if (
            session == null ||
                session.sensitive ||
                session.numeric ||
                session.password ||
                session.forcedLayout ||
                ("email" == session.layout)
        ) {
            return
        }
        val settings: SharedPreferences = SettingsRepository.preferences(context)
        val memoryMode: String =
            normalizeMemoryMode(
                settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP) ?: MEMORY_PER_APP
            )
        val stateEditor: SharedPreferences.Editor =
            context.getSharedPreferences(KEYBOARD_STATE_PREFERENCES, Context.MODE_PRIVATE).edit()
        if (isChineseMode(selected)) {
            stateEditor.putString(LAST_CHINESE_MODE, selected.name)
        }
        if (MEMORY_FIXED != memoryMode) {
            stateEditor.putString(LAST_KEYBOARD_MODE, selected.name)
            stateEditor.putString(BEFORE_NUMERIC_MODE, selected.name)
        }
        stateEditor.apply()
        if ((MEMORY_PER_APP == memoryMode) && !settings.getBoolean("privacy_mode", false)) {
            val pkg: String? = eligiblePackageName(context, session.info)
            if (pkg != null) {
                ensureLoaded(context)
                val key: String = memoryKey(pkg, slotFor(session.layout))
                appMemory.put(key, selected)
                trimToLimit()
                persistAppMemory(context)
            }
        }
    }

    fun restoreGlobalMode(context: Context): OfflineImeService.Mode =
        restoreGlobalMode(context, SettingsRepository.preferences(context))

    fun restoreGlobalMode(context: Context, settings: SharedPreferences): OfflineImeService.Mode {
        val fallback: OfflineImeService.Mode = defaultLayoutMode(settings)
        return savedMode(context, LAST_KEYBOARD_MODE, fallback, true)
    }

    fun restoreLastChineseMode(context: Context): OfflineImeService.Mode {
        val settings: SharedPreferences = SettingsRepository.preferences(context)
        val fallback: OfflineImeService.Mode = defaultLayoutMode(settings)
        val restored: OfflineImeService.Mode =
            savedMode(context, LAST_CHINESE_MODE, fallback, false)
        return (if (isChineseMode(restored)) restored else fallback)
    }

    fun restoreBeforeNumericMode(context: Context): OfflineImeService.Mode {
        val settings: SharedPreferences = SettingsRepository.preferences(context)
        val memoryMode: String =
            normalizeMemoryMode(
                settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP) ?: MEMORY_PER_APP
            )
        var fallback: OfflineImeService.Mode =
            (if (MEMORY_FIXED == memoryMode) defaultLayoutMode(settings)
            else restoreGlobalMode(context, settings))
        if (!isRememberableMode(fallback)) fallback = restoreLastChineseMode(context)
        return savedMode(context, BEFORE_NUMERIC_MODE, fallback, true)
    }

    private fun ensureLoaded(context: Context) {
        val prefs: SharedPreferences =
            context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE)
        val revision: Long = prefs.getLong(APP_MEMORY_REVISION, 0L)
        if (loadedRevision == revision) return
        appMemory.clear()
        loadedRevision = revision
        val raw: String? = prefs.getString(APP_MEMORY_ENTRIES, "")
        if (raw == null || raw.isEmpty()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item: JSONObject? = array.optJSONObject(i)
                if (item == null) continue
                val key: String = item.optString("k", "")
                val modeName: String = item.optString("m", "")
                if (key.isEmpty() || modeName.isEmpty()) continue
                try {
                    val parsed: OfflineImeService.Mode = OfflineImeService.Mode.valueOf(modeName)
                    if (isRememberableMode(parsed)) appMemory.put(key, parsed)
                } catch (ignored: IllegalArgumentException) {}
            }
        } catch (ignored: JSONException) {}
        trimToLimit()
    }

    private fun trimToLimit() {
        while (appMemory.size > MAX_APP_ENTRIES) {
            val iterator = appMemory.keys.iterator()
            if (!iterator.hasNext()) break
            iterator.next()
            iterator.remove()
        }
    }

    private fun persistAppMemory(context: Context) {
        val array = JSONArray()
        for (entry in appMemory.entries) {
            val item = JSONObject()
            try {
                item.put("k", entry.key)
                item.put("m", entry.value.name)
                array.put(item)
            } catch (ignored: JSONException) {}
        }
        val prefs: SharedPreferences =
            context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE)
        val nextRevision: Long = prefs.getLong(APP_MEMORY_REVISION, 0L) + 1L
        loadedRevision = nextRevision
        prefs
            .edit()
            .putString(APP_MEMORY_ENTRIES, array.toString())
            .putLong(APP_MEMORY_REVISION, nextRevision)
            .apply()
    }
}
