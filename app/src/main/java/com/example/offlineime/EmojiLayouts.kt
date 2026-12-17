package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import com.example.offlineime.EmojiGridAdapter.Cell
import com.example.offlineime.EmojiGridAdapter.Row

internal enum class EmojiSize(
    val label: String,
    val width: Int,
    val wideWidth: Int,
    val text: Float,
    val wideText: Float,
) {
    SMALL("小", 36, 108, 20f, 13f),
    MEDIUM("中", 42, 135, 23f, 15f),
    LARGE("大", 52, 165, 29f, 18f);

    fun columns(space: Int, wide: Boolean) =
        (space / if (wide) wideWidth else width).coerceIn(1, if (wide) 5 else 16)
}

/** Owned by a single panel. Only accessed on the emoji worker. */
internal class EmojiLayouts(private val app: Context, private val prefs: SharedPreferences) {
    data class Key(
        val category: String,
        val width: Int,
        val size: EmojiSize,
        val toneRevision: Long,
    )

    data class Page(val catalog: EmojiCatalog, val rows: List<Row>)

    private val pages =
        object : LinkedHashMap<Key, Page>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Page>?) = size > 6
        }

    fun load(key: Key, query: String, legacy: Boolean): Page {
        val category = key.category
        val reusable = query.isEmpty() && category != "最近" && category != "收藏"
        if (reusable)
            pages[key]?.let {
                return it
            }
        val catalog = EmojiCatalog.load(app)
        val values =
            when {
                category == MARKERS -> WeChatEmojiCatalog.values().asList()
                query.isNotEmpty() -> {
                    val simplified =
                        if (
                            query.codePoints().anyMatch {
                                Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN
                            }
                        )
                            HanConverter.get(app).toSimplified(query) ?: query
                        else query
                    EmojiSearch.find(catalog, prefs, simplified, legacy)
                }
                category == "最近" -> recent(catalog, legacy)
                category == "收藏" -> favorites(legacy)
                else -> catalog.values(category)
            }
        val page = Page(catalog, rows(values, key, catalog))
        if (reusable) pages[key] = page
        return page
    }

    private fun recent(catalog: EmojiCatalog, legacy: Boolean): List<String> {
        val custom = EmojiPreferences.customEntries(prefs).toSet()
        val history =
            EmojiPreferences.recent(prefs)
                .asSequence()
                .filter {
                    (legacy || !WeChatEmojiCatalog.contains(it)) &&
                        (it in custom || EmojiCatalog.visible(it))
                }
                .map { catalog.base(it) }
                .distinct()
                .toList()
        return buildList {
            if (history.isNotEmpty()) {
                add(EmojiCatalog.SECTION_PREFIX + "最近使用")
                addAll(history)
            }
            if (history.size < 24) {
                val defaults =
                    catalog.values("最近").filterNot { it in history }.take(30 - history.size)
                if (defaults.isNotEmpty()) {
                    add(EmojiCatalog.SECTION_PREFIX + "默认推荐")
                    addAll(defaults)
                }
            }
        }
    }

    private fun favorites(legacy: Boolean): List<String> = buildList {
        val custom = EmojiPreferences.customEntries(prefs)
        if (custom.isNotEmpty()) {
            add(EmojiCatalog.SECTION_PREFIX + "自定义")
            addAll(custom)
        }
        val pinned =
            EmojiPreferences.favorites(prefs).filter {
                it !in custom &&
                    (legacy || !WeChatEmojiCatalog.contains(it)) &&
                    EmojiCatalog.visible(it)
            }
        if (pinned.isNotEmpty()) {
            add(EmojiCatalog.SECTION_PREFIX + "收藏表情")
            addAll(pinned)
        }
    }

    private fun rows(values: List<String>, key: Key, catalog: EmojiCatalog): List<Row> = buildList {
        var i = 0
        while (i < values.size) {
            val first = values[i]
            if (EmojiCatalog.isSectionHeader(first)) {
                add(Row(EmojiCatalog.sectionTitle(first)))
                i++
                continue
            }
            val wide = EmojiCatalog.isWideTile(first)
            val columns = key.size.columns(key.width, wide)
            val cells = ArrayList<Cell>(columns)
            while (i < values.size && cells.size < columns) {
                val glyph = values[i]
                if (EmojiCatalog.isSectionHeader(glyph) || EmojiCatalog.isWideTile(glyph) != wide)
                    break
                val output = EmojiPreferences.preferred(prefs, catalog, glyph)
                cells.add(
                    Cell(glyph, output, catalog.description(output), catalog.hasToneChoices(glyph))
                )
                i++
            }
            val height =
                if (wide) key.size.width.coerceAtLeast(44)
                else (key.width / columns).coerceIn(key.size.width, key.size.width + 6)
            add(Row(cells, columns, height, wide))
        }
    }

    companion object {
        const val MARKERS = "黄脸标记"
    }
}
