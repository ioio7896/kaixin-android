package com.example.offlineime

import android.content.SharedPreferences
import java.util.ArrayList
import java.util.Collections
import org.json.JSONArray
import org.json.JSONException

/**
 * Storage for emoji history, ordered favorites, custom entries and preferred skin-tone variants.
 */
internal object EmojiPreferences {
    private const val RECENT: String = "recent_v2"
    private const val FAVORITES: String = "favorites_v2"
    private const val CUSTOM: String = "custom_v1"
    private const val MAX_RECENT: Int = 32
    private const val MAX_CUSTOM: Int = 60
    @Volatile private var cachedRecentRaw: String? = null
    @Volatile private var cachedRecentList: List<String> = emptyList()

    @JvmStatic
    fun recent(prefs: SharedPreferences): List<String> {
        val raw: String? = prefs.getString(RECENT, null)
        if (raw != null) {
            if (raw == cachedRecentRaw) return ArrayList(cachedRecentList)
            val parsed: List<String>? = parseJsonArray(raw)
            if (parsed != null) {
                cachedRecentList = Collections.unmodifiableList(parsed)
                cachedRecentRaw = raw
                return ArrayList(parsed)
            }
        }
        val legacy = prefs.getString("recent", "").orEmpty()
        return (if (legacy.isEmpty()) ArrayList() else ArrayList(legacy.split('|')))
    }

    @JvmStatic
    fun recentView(prefs: SharedPreferences): List<String> {
        val raw: String? = prefs.getString(RECENT, null)
        if (raw != null) {
            if (raw == cachedRecentRaw) return cachedRecentList
            val parsed: List<String>? = parseJsonArray(raw)
            if (parsed != null) {
                val unmodifiable: List<String> = Collections.unmodifiableList(parsed)
                cachedRecentList = unmodifiable
                cachedRecentRaw = raw
                return unmodifiable
            }
        }
        val legacy = prefs.getString("recent", "").orEmpty()
        return (if (legacy.isEmpty()) emptyList()
        else Collections.unmodifiableList(legacy.split('|')))
    }

    @JvmStatic
    fun remember(prefs: SharedPreferences, glyph: String) {
        remember(prefs, null, glyph)
    }

    @JvmStatic
    fun remember(prefs: SharedPreferences, catalog: EmojiCatalog?, glyph: String?) {
        if (glyph == null || glyph.isEmpty()) return
        val normalized: String = baseOf(catalog, glyph)
        val values: MutableList<String> = recent(prefs).toMutableList()
        values.removeIf({ item -> (item == glyph) || (baseOf(catalog, item) == normalized) })
        values.add(0, normalized)
        val trimmed: List<String> = ArrayList(values.subList(0, Math.min(MAX_RECENT, values.size)))
        val encoded: String = JSONArray(trimmed).toString()
        cachedRecentList = Collections.unmodifiableList(trimmed)
        cachedRecentRaw = encoded
        prefs.edit().putString(RECENT, encoded).apply()
    }

    @JvmStatic
    fun removeRecent(prefs: SharedPreferences, catalog: EmojiCatalog?, glyph: String?) {
        if (glyph == null || glyph.isEmpty()) return
        val base: String = baseOf(catalog, glyph)
        val values: MutableList<String> = recent(prefs).toMutableList()
        val removed: Boolean =
            values.removeIf({ item -> (item == glyph) || (baseOf(catalog, item) == base) })
        if (removed) {
            val encoded: String = JSONArray(values).toString()
            cachedRecentList = Collections.unmodifiableList(ArrayList(values))
            cachedRecentRaw = encoded
            prefs.edit().putString(RECENT, encoded).apply()
        }
    }

    @JvmStatic
    fun favorites(prefs: SharedPreferences): List<String> {
        var values: MutableList<String>? = read(prefs, FAVORITES)
        if (values != null) return values
        values = ArrayList()
        for (entry in prefs.getAll().entries) {
            if (entry.key.startsWith("favorite_") && (true == entry.value))
                values.add(entry.key.substring(9))
        }
        Collections.sort(values)
        return values
    }

    @JvmStatic
    fun toggleFavorite(prefs: SharedPreferences, glyph: String) {
        val values: MutableList<String> = favorites(prefs).toMutableList()
        if (!values.remove(glyph)) values.add(glyph)
        writeFavorites(prefs, values)
    }

    @JvmStatic
    fun moveFavorite(prefs: SharedPreferences, glyph: String, direction: Int) {
        val values: List<String> = favorites(prefs)
        val old: Int = values.indexOf(glyph)
        val next: Int = old + direction
        if (old < 0 || next < 0 || next >= values.size) return
        Collections.swap(values, old, next)
        writeFavorites(prefs, values)
    }

    fun reorder(prefs: SharedPreferences, source: String, target: String) {
        val entries = favorites(prefs).toMutableList()
        val position = entries.indexOf(target)
        if (position < 0 || source == target || !entries.remove(source)) return
        entries.add(position, source)
        writeFavorites(prefs, entries)
    }

    private fun writeFavorites(prefs: SharedPreferences, values: List<String>) {
        val editor: SharedPreferences.Editor =
            prefs.edit().putString(FAVORITES, JSONArray(values).toString())
        if (!prefs.contains(FAVORITES)) {
            for (key in prefs.getAll().keys) if (key.startsWith("favorite_")) editor.remove(key)
        }
        editor.apply()
    }

    @JvmStatic
    fun customEntries(prefs: SharedPreferences): List<String> {
        val values: List<String>? = read(prefs, CUSTOM)
        return (if (values == null) ArrayList() else values)
    }

    @JvmStatic
    fun isCustomEntry(prefs: SharedPreferences, value: String?): Boolean =
        value != null && value.isNotEmpty() && customEntries(prefs).contains(value)

    @JvmStatic
    fun addCustomEntry(prefs: SharedPreferences, raw: String?): Boolean {
        if (raw == null) return false
        val value: String = raw.trim()
        if (value.isEmpty() || value.length > 36 || EmojiCatalog.isSectionHeader(value))
            return false
        var values: MutableList<String> = customEntries(prefs).toMutableList()
        values.remove(value)
        values.add(0, value)
        if (values.size > MAX_CUSTOM) values = ArrayList(values.subList(0, MAX_CUSTOM))
        prefs.edit().putString(CUSTOM, JSONArray(values).toString()).apply()
        return true
    }

    @JvmStatic
    fun removeCustomEntry(prefs: SharedPreferences, value: String?) {
        if (value == null || value.isEmpty()) return
        val values: MutableList<String> = customEntries(prefs).toMutableList()
        if (values.remove(value)) {
            prefs.edit().putString(CUSTOM, JSONArray(values).toString()).apply()
        }
    }

    @JvmStatic
    fun baseOf(catalog: EmojiCatalog?, glyph: String): String =
        (if (catalog != null) catalog.base(glyph) else EmojiCatalog.stripSkinTone(glyph))

    @JvmStatic
    fun preferred(prefs: SharedPreferences, catalog: EmojiCatalog?, glyph: String): String {
        if (catalog != null && !catalog.hasToneChoices(glyph)) return glyph
        val base: String = baseOf(catalog, glyph)
        val variant: String? = prefs.getString(toneKey(base), null)
        if (variant == null || (variant == base)) return base
        return (if ((baseOf(catalog, variant) == base) && EmojiCatalog.visible(variant)) variant
        else base)
    }

    @JvmStatic
    fun saveTone(prefs: SharedPreferences, catalog: EmojiCatalog?, variant: String) {
        val base: String = baseOf(catalog, variant)
        val editor: SharedPreferences.Editor = prefs.edit()
        if (base == variant) editor.remove(toneKey(base))
        else editor.putString(toneKey(base), variant)
        editor.apply()
    }

    private fun toneKey(glyph: String): String = "tone_" + EmojiCatalog.key(glyph)

    private fun read(prefs: SharedPreferences, key: String): MutableList<String>? =
        parseJsonArray(prefs.getString(key, null))

    private fun parseJsonArray(json: String?): MutableList<String>? {
        if (json == null) return null
        try {
            val array = JSONArray(json)
            val values: MutableList<String> = ArrayList(array.length())
            for (i in 0 until array.length()) {
                val value: String = array.getString(i)
                if (value.isNotEmpty()) values.add(value)
            }
            return values
        } catch (ignored: JSONException) {
            return null
        }
    }
}
