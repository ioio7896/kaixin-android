package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.inputmethod.EditorInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Resolves initial keyboard mode and persists user-chosen layouts.
 *
 * Priority order (Scheme A - per-app + dual TEXT/URI slot memory):
 * 1. Hard constraints (numeric/phone/datetime/password/own-word-code) when auto-detect is enabled.
 * 2. Per-app manual memory keyed by (packageName, TEXT|URI) when memory mode is per_app.
 * 3. Soft auto-detection (email, and URI when uri_default_english is enabled).
 * 4. Global last-used layout or configured default_layout.
 */
final class KeyboardLayoutPolicy {
    static final String PREF_LAYOUT_MEMORY_MODE = "layout_memory_mode";
    static final String MEMORY_PER_APP = "per_app";
    static final String MEMORY_GLOBAL = "global";
    static final String MEMORY_FIXED = "fixed";

    static final String PREF_AUTO_DETECT_KEYBOARD = "auto_detect_keyboard";
    static final String PREF_URI_DEFAULT_ENGLISH = "uri_default_english";

    static final String KEYBOARD_STATE_PREFERENCES = "keyboard_state";
    static final String LAST_KEYBOARD_MODE = "last_keyboard_mode";
    static final String LAST_CHINESE_MODE = "last_chinese_mode";
    static final String BEFORE_NUMERIC_MODE = "before_numeric_mode";

    static final String APP_MEMORY_PREFERENCES = "app_layout_memory";
    private static final String APP_MEMORY_ENTRIES = "entries";
    private static final String APP_MEMORY_REVISION = "revision";
    private static final int MAX_APP_ENTRIES = 100;

    enum MemorySlot { TEXT, URI }

    static final class Resolution {
        final OfflineImeService.Mode mode;
        final boolean disableEnglishWordMode;
        final boolean hardForced;

        Resolution(OfflineImeService.Mode mode, boolean disableEnglishWordMode, boolean hardForced) {
            this.mode = mode;
            this.disableEnglishWordMode = disableEnglishWordMode;
            this.hardForced = hardForced;
        }
    }

    private final LinkedHashMap<String, OfflineImeService.Mode> appMemory = new LinkedHashMap<>(32, 0.75f, true);
    private long loadedRevision = -1L;

    Resolution resolveInitialMode(Context context, EditorInfo info, String layoutKind,
                                  boolean numeric, boolean textPassword, boolean ownWordCode) {
        if (ownWordCode) {
            return new Resolution(OfflineImeService.Mode.ENGLISH, true, true);
        }
        SharedPreferences settings = SettingsRepository.preferences(context);
        boolean autoDetect = settings.getBoolean(PREF_AUTO_DETECT_KEYBOARD, true);
        String memoryMode = normalizeMemoryMode(settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP));
        boolean uriDefaultEnglish = settings.getBoolean(PREF_URI_DEFAULT_ENGLISH, false);

        // Layer 1: Hard constraints (numeric / phone / datetime / password).
        if (autoDetect) {
            if (numeric) {
                return new Resolution(OfflineImeService.Mode.SYMBOLS, false, true);
            }
            if (textPassword) {
                return new Resolution(OfflineImeService.Mode.ENGLISH, true, true);
            }
        }

        boolean isEmail = "email".equals(layoutKind);
        boolean isUri = "uri".equals(layoutKind);

        // Layer 2: Per-app dual-slot memory (TEXT / URI).
        if (MEMORY_PER_APP.equals(memoryMode) && !isEmail) {
            String pkg = eligiblePackageName(context, info);
            if (pkg != null) {
                ensureLoaded(context);
                MemorySlot slot = slotFor(layoutKind);
                OfflineImeService.Mode remembered = appMemory.get(memoryKey(pkg, slot));
                if (remembered == null && isUri && !uriDefaultEnglish) {
                    // When URI does not default to English and has no dedicated URI override yet,
                    // reuse the app's remembered TEXT layout for consistent in-app experience.
                    remembered = appMemory.get(memoryKey(pkg, MemorySlot.TEXT));
                }
                if (remembered != null) {
                    return new Resolution(remembered, false, false);
                }
            }
        }

        // Layer 3: Soft auto-detection.
        if (autoDetect) {
            if (isEmail) {
                return new Resolution(OfflineImeService.Mode.ENGLISH, true, false);
            }
            if (isUri && uriDefaultEnglish) {
                return new Resolution(OfflineImeService.Mode.ENGLISH, true, false);
            }
        }

        // Layer 4: Global memory or configured default layout.
        if (MEMORY_FIXED.equals(memoryMode)) {
            return new Resolution(defaultLayoutMode(settings), false, false);
        }
        return new Resolution(restoreGlobalMode(context, settings), false, false);
    }

    void recordUserSelection(Context context, EditorSession session, OfflineImeService.Mode selected) {
        if (!isRememberableMode(selected)) return;
        if (session == null || session.sensitive || session.numeric || session.password
                || session.forcedLayout || "email".equals(session.layout)) {
            return;
        }
        SharedPreferences settings = SettingsRepository.preferences(context);
        String memoryMode = normalizeMemoryMode(settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP));

        SharedPreferences.Editor stateEditor = context.getSharedPreferences(
                KEYBOARD_STATE_PREFERENCES, Context.MODE_PRIVATE).edit();
        if (isChineseMode(selected)) {
            stateEditor.putString(LAST_CHINESE_MODE, selected.name());
        }
        if (!MEMORY_FIXED.equals(memoryMode)) {
            stateEditor.putString(LAST_KEYBOARD_MODE, selected.name());
            stateEditor.putString(BEFORE_NUMERIC_MODE, selected.name());
        }
        stateEditor.apply();

        if (MEMORY_PER_APP.equals(memoryMode) && !settings.getBoolean("privacy_mode", false)) {
            String pkg = eligiblePackageName(context, session.info);
            if (pkg != null) {
                ensureLoaded(context);
                String key = memoryKey(pkg, slotFor(session.layout));
                appMemory.put(key, selected);
                trimToLimit();
                persistAppMemory(context);
            }
        }
    }

    OfflineImeService.Mode restoreGlobalMode(Context context) {
        return restoreGlobalMode(context, SettingsRepository.preferences(context));
    }

    OfflineImeService.Mode restoreGlobalMode(Context context, SharedPreferences settings) {
        OfflineImeService.Mode fallback = defaultLayoutMode(settings);
        return savedMode(context, LAST_KEYBOARD_MODE, fallback, true);
    }

    OfflineImeService.Mode restoreLastChineseMode(Context context) {
        SharedPreferences settings = SettingsRepository.preferences(context);
        OfflineImeService.Mode fallback = defaultLayoutMode(settings);
        OfflineImeService.Mode restored = savedMode(context, LAST_CHINESE_MODE, fallback, false);
        return isChineseMode(restored) ? restored : fallback;
    }

    OfflineImeService.Mode restoreBeforeNumericMode(Context context) {
        SharedPreferences settings = SettingsRepository.preferences(context);
        String memoryMode = normalizeMemoryMode(settings.getString(PREF_LAYOUT_MEMORY_MODE, MEMORY_PER_APP));
        OfflineImeService.Mode fallback = MEMORY_FIXED.equals(memoryMode)
                ? defaultLayoutMode(settings) : restoreGlobalMode(context, settings);
        if (!isRememberableMode(fallback)) fallback = restoreLastChineseMode(context);
        return savedMode(context, BEFORE_NUMERIC_MODE, fallback, true);
    }

    static OfflineImeService.Mode defaultLayoutMode(SharedPreferences settings) {
        return "nine".equals(settings.getString("default_layout", "qwerty"))
                ? OfflineImeService.Mode.NINE : OfflineImeService.Mode.PINYIN;
    }

    static MemorySlot slotFor(String layoutKind) {
        return "uri".equals(layoutKind) ? MemorySlot.URI : MemorySlot.TEXT;
    }

    static String memoryKey(String packageName, MemorySlot slot) {
        return packageName + "|" + (slot == MemorySlot.URI ? "uri" : "text");
    }

    static boolean isRememberableMode(OfflineImeService.Mode mode) {
        return mode == OfflineImeService.Mode.PINYIN
                || mode == OfflineImeService.Mode.NINE
                || mode == OfflineImeService.Mode.STROKE
                || mode == OfflineImeService.Mode.ENGLISH;
    }

    static boolean isChineseMode(OfflineImeService.Mode mode) {
        return mode == OfflineImeService.Mode.PINYIN
                || mode == OfflineImeService.Mode.NINE
                || mode == OfflineImeService.Mode.STROKE;
    }

    static int rememberedAppCount(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE);
        String raw = prefs.getString(APP_MEMORY_ENTRIES, "");
        if (raw == null || raw.isEmpty()) return 0;
        HashSet<String> packages = new HashSet<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String key = item.optString("k", "");
                int sep = key.indexOf('|');
                if (sep > 0) packages.add(key.substring(0, sep));
            }
        } catch (JSONException ignored) { }
        return packages.size();
    }

    static boolean clearAppMemory(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE);
        long nextRevision = prefs.getLong(APP_MEMORY_REVISION, 0L) + 1L;
        return prefs.edit()
                .remove(APP_MEMORY_ENTRIES)
                .putLong(APP_MEMORY_REVISION, nextRevision)
                .commit();
    }

    private static String normalizeMemoryMode(String value) {
        if (MEMORY_GLOBAL.equals(value) || MEMORY_FIXED.equals(value)) return value;
        return MEMORY_PER_APP;
    }

    private static String eligiblePackageName(Context context, EditorInfo info) {
        if (info == null || info.packageName == null) return null;
        String pkg = info.packageName.trim();
        if (pkg.isEmpty() || pkg.equals(context.getPackageName())
                || "android".equals(pkg) || "com.android.systemui".equals(pkg)) {
            return null;
        }
        return pkg;
    }

    private static OfflineImeService.Mode savedMode(Context context, String key,
                                                    OfflineImeService.Mode fallback, boolean allowEnglish) {
        String saved = context.getSharedPreferences(KEYBOARD_STATE_PREFERENCES, Context.MODE_PRIVATE)
                .getString(key, fallback.name());
        try {
            OfflineImeService.Mode restored = OfflineImeService.Mode.valueOf(saved);
            if (isChineseMode(restored) || (allowEnglish && restored == OfflineImeService.Mode.ENGLISH)) {
                return restored;
            }
        } catch (IllegalArgumentException ignored) { }
        return fallback;
    }

    private void ensureLoaded(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE);
        long revision = prefs.getLong(APP_MEMORY_REVISION, 0L);
        if (loadedRevision == revision) return;
        appMemory.clear();
        loadedRevision = revision;
        String raw = prefs.getString(APP_MEMORY_ENTRIES, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String key = item.optString("k", "");
                String modeName = item.optString("m", "");
                if (key.isEmpty() || modeName.isEmpty()) continue;
                try {
                    OfflineImeService.Mode parsed = OfflineImeService.Mode.valueOf(modeName);
                    if (isRememberableMode(parsed)) appMemory.put(key, parsed);
                } catch (IllegalArgumentException ignored) { }
            }
        } catch (JSONException ignored) { }
        trimToLimit();
    }

    private void trimToLimit() {
        while (appMemory.size() > MAX_APP_ENTRIES) {
            Iterator<String> iterator = appMemory.keySet().iterator();
            if (!iterator.hasNext()) break;
            iterator.next();
            iterator.remove();
        }
    }

    private void persistAppMemory(Context context) {
        JSONArray array = new JSONArray();
        for (Map.Entry<String, OfflineImeService.Mode> entry : appMemory.entrySet()) {
            JSONObject item = new JSONObject();
            try {
                item.put("k", entry.getKey());
                item.put("m", entry.getValue().name());
                array.put(item);
            } catch (JSONException ignored) { }
        }
        SharedPreferences prefs = context.getSharedPreferences(APP_MEMORY_PREFERENCES, Context.MODE_PRIVATE);
        long nextRevision = prefs.getLong(APP_MEMORY_REVISION, 0L) + 1L;
        loadedRevision = nextRevision;
        prefs.edit()
                .putString(APP_MEMORY_ENTRIES, array.toString())
                .putLong(APP_MEMORY_REVISION, nextRevision)
                .apply();
    }
}
