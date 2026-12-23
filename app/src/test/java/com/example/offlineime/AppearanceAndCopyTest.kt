package com.example.offlineime

import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceAndCopyTest {
    @Test fun keyStylesSurvivePreferenceReload() {
        for (style in listOf("floating", "ceramic", "glass", "mechanical", "sculpted", "soft_flat", "borderless")) {
            assertEquals(style, KeyboardTheme.normalizeKeyStyle(style))
        }
        assertEquals("floating", KeyboardTheme.SKINS.first().preferredStyle)
    }

    @Test fun uniqueSkinsAndReadablePairs() {
        val skins = KeyboardTheme.SKINS
        assertEquals(skins.size, skins.map { it.id }.distinct().size)
        for (skin in skins.take(8)) for (colors in listOf(skin.light,skin.dark)) {
            for (surface in colors.take(3)) {
                val ink = KeyboardTheme.readableText(colors[4],surface)
                org.junit.Assert.assertTrue(KeyboardTheme.contrast(ink,surface) >= 4.5)
            }
        }
        assertEquals(0xff3864d9.toInt(),skins.first().light[3])
        assertEquals(0xff141518.toInt(),skins.first().dark[0])
    }

    @Test fun oneCopyPreservesOrderAndPin() {
        val pinned = ClipboardHistoryStore.Entry("a", 1L, true, 4L)
        val rows = ClipboardHistoryStore.mergeCopy(listOf(pinned), listOf("b", "a", "b"), true, 9L)
        assertEquals(listOf("b", "a"), rows.map { it.text })
        assertEquals(listOf(9L, 9L), rows.map { it.timestamp })
        assertEquals(true, rows.last().pinned)
        assertEquals(4L, rows.last().rank)
        assertEquals(listOf(pinned), ClipboardHistoryStore.mergeCopy(listOf(pinned), listOf("a"), false, 9L))
    }
}
