package com.example.offlineime;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Offline search across Unicode names, keywords, aliases, kaomoji, combos,
 * decorations, custom entries and optional WeChat markers.
 *
 * Catalog indexing, matching and ranking live in the Rust engine. Java supplies
 * the catalog rows once per {@link EmojiCatalog} instance and passes the small
 * usage/favourite state with each query.
 */
final class EmojiSearch {
    private static boolean indexBuilt;
    private static boolean unavailable;

    private EmojiSearch() { }

    static List<String> find(EmojiCatalog catalog, String query) {
        return find(catalog, null, query, false);
    }

    static List<String> find(EmojiCatalog catalog, SharedPreferences prefs, String query, boolean includeWeChat) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.isEmpty() || catalog == null || unavailable) return new ArrayList<>();
        try {
            ensureIndex(catalog);
            List<String> favorites = prefs == null ? java.util.Collections.emptyList() : EmojiPreferences.favorites(prefs);
            List<String> recent = prefs == null ? java.util.Collections.emptyList() : EmojiPreferences.recent(prefs);
            List<String> custom = prefs == null ? java.util.Collections.emptyList() : EmojiPreferences.customEntries(prefs);
            String[] values = NativeEngine.emojiSearch(normalized,
                    favorites.toArray(new String[0]),
                    recent.toArray(new String[0]),
                    custom.toArray(new String[0]),
                    includeWeChat);
            return values == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(values));
        } catch (LinkageError | RuntimeException error) {
            unavailable = true;
            return new ArrayList<>();
        }
    }

    private static synchronized void ensureIndex(EmojiCatalog catalog) {
        if (indexBuilt) return;
        ArrayList<String> items = new ArrayList<>();
        for (EmojiCatalog.Item item : catalog.items()) {
            String searchable = item.searchable == null ? "" : item.searchable;
            items.add(item.glyph + '\t' + item.name + '\t' + searchable + '\t' + item.base
                    + '\t' + (EmojiCatalog.visible(item.glyph) ? '1' : '0'));
        }
        ArrayList<String> texts = new ArrayList<>();
        addTextRows(texts, catalog.kaomojiEntries());
        addTextRows(texts, catalog.comboEntries());
        addTextRows(texts, catalog.decorationEntries());
        ArrayList<String> wechat = new ArrayList<>();
        for (Map.Entry<String, String> entry : WeChatEmojiCatalog.entries().entrySet()) {
            wechat.add(entry.getKey() + '\t' + entry.getValue());
        }
        if (NativeEngine.emojiIndexBuild(items.toArray(new String[0]),
                texts.toArray(new String[0]), wechat.toArray(new String[0]))) {
            indexBuilt = true;
            catalog.releaseSearchableText();
        }
    }

    private static void addTextRows(List<String> rows, EmojiCatalog.TextEntry[] entries) {
        for (EmojiCatalog.TextEntry entry : entries) {
            rows.add(entry.glyph + '\t' + entry.description + '\t' + entry.searchable);
        }
    }
}
