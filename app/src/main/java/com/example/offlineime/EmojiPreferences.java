package com.example.offlineime;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Storage for emoji history, ordered favorites, custom entries and preferred skin-tone variants. */
final class EmojiPreferences {
    private static final String RECENT = "recent_v2";
    private static final String FAVORITES = "favorites_v2";
    private static final String CUSTOM = "custom_v1";
    private static final int MAX_RECENT = 32;
    private static final int MAX_CUSTOM = 60;
    private static volatile String cachedRecentRaw;
    private static volatile List<String> cachedRecentList = Collections.emptyList();

    private EmojiPreferences() { }

    static List<String> recent(SharedPreferences prefs) {
        String raw = prefs.getString(RECENT, null);
        if (raw != null) {
            if (raw.equals(cachedRecentRaw)) return new ArrayList<>(cachedRecentList);
            List<String> parsed = parseJsonArray(raw);
            if (parsed != null) {
                cachedRecentList = Collections.unmodifiableList(parsed);
                cachedRecentRaw = raw;
                return new ArrayList<>(parsed);
            }
        }
        String legacy = prefs.getString("recent", "");
        return legacy.isEmpty() ? new ArrayList<>() : new ArrayList<>(java.util.Arrays.asList(legacy.split("\\|")));
    }

    static List<String> recentView(SharedPreferences prefs) {
        String raw = prefs.getString(RECENT, null);
        if (raw != null) {
            if (raw.equals(cachedRecentRaw)) return cachedRecentList;
            List<String> parsed = parseJsonArray(raw);
            if (parsed != null) {
                List<String> unmodifiable = Collections.unmodifiableList(parsed);
                cachedRecentList = unmodifiable;
                cachedRecentRaw = raw;
                return unmodifiable;
            }
        }
        String legacy = prefs.getString("recent", "");
        return legacy.isEmpty() ? Collections.emptyList()
                : Collections.unmodifiableList(java.util.Arrays.asList(legacy.split("\\|")));
    }

    static void remember(SharedPreferences prefs, String glyph) {
        remember(prefs, null, glyph);
    }

    static void remember(SharedPreferences prefs, EmojiCatalog catalog, String glyph) {
        if (glyph == null || glyph.isEmpty()) return;
        String normalized = baseOf(catalog, glyph);
        List<String> values = recent(prefs);
        values.removeIf(item -> item.equals(glyph) || baseOf(catalog, item).equals(normalized));
        values.add(0, normalized);
        List<String> trimmed = new ArrayList<>(values.subList(0, Math.min(MAX_RECENT, values.size())));
        String encoded = new JSONArray(trimmed).toString();
        cachedRecentList = Collections.unmodifiableList(trimmed);
        cachedRecentRaw = encoded;
        prefs.edit().putString(RECENT, encoded).apply();
    }

    static void removeRecent(SharedPreferences prefs, EmojiCatalog catalog, String glyph) {
        if (glyph == null || glyph.isEmpty()) return;
        String base = baseOf(catalog, glyph);
        List<String> values = recent(prefs);
        boolean removed = values.removeIf(item -> item.equals(glyph) || baseOf(catalog, item).equals(base));
        if (removed) {
            String encoded = new JSONArray(values).toString();
            cachedRecentList = Collections.unmodifiableList(new ArrayList<>(values));
            cachedRecentRaw = encoded;
            prefs.edit().putString(RECENT, encoded).apply();
        }
    }

    static List<String> favorites(SharedPreferences prefs) {
        List<String> values = read(prefs, FAVORITES);
        if (values != null) return values;
        values = new ArrayList<>();
        for (var entry : prefs.getAll().entrySet()) {
            if (entry.getKey().startsWith("favorite_") && Boolean.TRUE.equals(entry.getValue()))
                values.add(entry.getKey().substring(9));
        }
        Collections.sort(values);
        return values;
    }

    static void toggleFavorite(SharedPreferences prefs, String glyph) {
        List<String> values = favorites(prefs);
        if (!values.remove(glyph)) values.add(glyph);
        writeFavorites(prefs, values);
    }

    static void moveFavorite(SharedPreferences prefs, String glyph, int direction) {
        List<String> values = favorites(prefs);
        int old = values.indexOf(glyph);
        int next = old + direction;
        if (old < 0 || next < 0 || next >= values.size()) return;
        Collections.swap(values, old, next);
        writeFavorites(prefs, values);
    }

    private static void writeFavorites(SharedPreferences prefs, List<String> values) {
        SharedPreferences.Editor editor = prefs.edit().putString(FAVORITES, new JSONArray(values).toString());
        if (!prefs.contains(FAVORITES)) {
            for (String key : prefs.getAll().keySet()) if (key.startsWith("favorite_")) editor.remove(key);
        }
        editor.apply();
    }

    static List<String> customEntries(SharedPreferences prefs) {
        List<String> values = read(prefs, CUSTOM);
        return values == null ? new ArrayList<>() : values;
    }

    static boolean isCustomEntry(SharedPreferences prefs, String value) {
        return value != null && !value.isEmpty() && customEntries(prefs).contains(value);
    }

    static boolean addCustomEntry(SharedPreferences prefs, String raw) {
        if (raw == null) return false;
        String value = raw.trim();
        if (value.isEmpty() || value.length() > 36 || EmojiCatalog.isSectionHeader(value)) return false;
        List<String> values = customEntries(prefs);
        values.remove(value);
        values.add(0, value);
        if (values.size() > MAX_CUSTOM) values = new ArrayList<>(values.subList(0, MAX_CUSTOM));
        prefs.edit().putString(CUSTOM, new JSONArray(values).toString()).apply();
        return true;
    }

    static void removeCustomEntry(SharedPreferences prefs, String value) {
        if (value == null || value.isEmpty()) return;
        List<String> values = customEntries(prefs);
        if (values.remove(value)) {
            prefs.edit().putString(CUSTOM, new JSONArray(values).toString()).apply();
        }
    }

    static String baseOf(EmojiCatalog catalog, String glyph) {
        return catalog != null ? catalog.base(glyph) : EmojiCatalog.stripSkinTone(glyph);
    }

    static String preferred(SharedPreferences prefs, EmojiCatalog catalog, String glyph) {
        if (catalog != null && !catalog.hasToneChoices(glyph)) return glyph;
        String base = baseOf(catalog, glyph);
        String variant = prefs.getString(toneKey(base), null);
        if (variant == null || variant.equals(base)) return base;
        return baseOf(catalog, variant).equals(base) && EmojiCatalog.visible(variant) ? variant : base;
    }

    static void saveTone(SharedPreferences prefs, EmojiCatalog catalog, String variant) {
        String base = baseOf(catalog, variant);
        SharedPreferences.Editor editor = prefs.edit();
        if (base.equals(variant)) editor.remove(toneKey(base));
        else editor.putString(toneKey(base), variant);
        editor.apply();
    }

    private static String toneKey(String glyph) { return "tone_" + EmojiCatalog.key(glyph); }

    private static List<String> read(SharedPreferences prefs, String key) {
        return parseJsonArray(prefs.getString(key, null));
    }

    private static List<String> parseJsonArray(String json) {
        if (json == null) return null;
        try {
            JSONArray array = new JSONArray(json);
            List<String> values = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                String value = array.getString(i);
                if (!value.isEmpty()) values.add(value);
            }
            return values;
        } catch (JSONException ignored) {
            return null;
        }
    }
}
