package com.example.offlineime

import org.junit.Assert.*
import org.junit.Test

class EmojiPanelTest {
    @Test fun kaomojiHaveUniqueTilesAndAreSearchable() {
        val groups = EmojiCatalog.kaomojiGroups()
        assertTrue(groups.containsAll(listOf("早安晚安", "拥抱安慰", "打工日常")))
        val entries = EmojiCatalog.kaomojiList()
        assertTrue(entries.size >= 143)
        assertEquals(entries.size, entries.distinctBy { it.glyph }.size)
        assertEquals(groups, entries.map { it.group }.distinct())
        for (item in entries) {
            assertTrue(EmojiCatalog.visible(item.glyph))
            assertTrue(EmojiCatalog.isWideTile(item.glyph))
            assertTrue(item.searchable.contains(item.group))
            assertTrue(item.description.isNotBlank())
        }
    }

    @Test fun narrowAndWidePanelsKeepAtLeastOneColumn() {
        for (size in EmojiSize.entries) {
            for (width in listOf(0, 1, 240, 360, 720, 2048)) {
                assertTrue(size.columns(width, true) >= 1)
                assertTrue(size.columns(width, true) <= size.columns(width, false))
            }
        }
        assertTrue(EmojiSize.SMALL.columns(340, false) > EmojiSize.LARGE.columns(340, false))
    }
}
