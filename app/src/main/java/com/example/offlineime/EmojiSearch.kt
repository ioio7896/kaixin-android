package com.example.offlineime

import android.content.SharedPreferences
import java.util.ArrayList

/**
 * Offline search across Unicode names, keywords, aliases, kaomoji, combos, decorations, custom
 * entries and optional WeChat markers.
 *
 * Catalog indexing, matching and ranking live in the Rust engine. Kotlin supplies the catalog rows
 * on a dedicated worker and passes the small usage/favourite state with each query.
 */
internal object EmojiSearch {
    @Volatile private var indexBuilt = false

    fun ready() = indexBuilt

    fun find(
        catalog: EmojiCatalog,
        prefs: SharedPreferences,
        query: String,
        includeWeChat: Boolean,
    ): List<String> {
        val normalized = query.trim()
        if (normalized.isEmpty()) return emptyList()
        ensureIndex(catalog)
        val values =
            NativeEngine.emojiSearch(
                normalized,
                EmojiPreferences.favorites(prefs).toTypedArray(),
                EmojiPreferences.recent(prefs).toTypedArray(),
                EmojiPreferences.customEntries(prefs).toTypedArray(),
                includeWeChat,
            )
        if (values == null) {
            // JNI distinguishes an absent/failed index from a valid empty result.
            indexBuilt = false
            EmojiCatalog.releaseMemory()
            error("Emoji index unavailable")
        }
        return values.asList()
    }

    fun ensureIndex(catalog: EmojiCatalog) {
        if (indexBuilt) return
        val items: ArrayList<String> = ArrayList()
        for (item in catalog.items()) {
            val searchable = checkNotNull(item.searchable)
            items.add(
                item.glyph +
                    '\t' +
                    item.name +
                    '\t' +
                    searchable +
                    '\t' +
                    item.base +
                    '\t' +
                    ((if (EmojiCatalog.visible(item.glyph)) '1' else '0'))
            )
        }
        val texts: ArrayList<String> = ArrayList()
        addTextRows(texts, EmojiCatalog.kaomojiList())
        addTextRows(texts, catalog.comboEntries().asList())
        addTextRows(texts, catalog.decorationEntries().asList())
        val wechat: ArrayList<String> = ArrayList()
        for (entry in WeChatEmojiCatalog.entries().entries) {
            wechat.add(entry.key + '\t' + entry.value)
        }
        check(
            NativeEngine.emojiIndexBuild(
                items.toTypedArray(),
                texts.toTypedArray(),
                wechat.toTypedArray(),
            )
        )
        indexBuilt = true
        catalog.releaseSearchableText()
    }

    private fun addTextRows(rows: MutableList<String>, entries: List<EmojiCatalog.TextEntry>) {
        for (entry in entries) {
            rows.add(entry.glyph + '\t' + entry.description + '\t' + entry.searchable)
        }
    }
}
