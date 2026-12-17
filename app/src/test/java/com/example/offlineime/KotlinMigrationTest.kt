package com.example.offlineime

import org.junit.Assert.*
import org.junit.Test

class KotlinMigrationTest {
    @Test fun candidateLookupAllowsAnUnloadedEmojiCatalog() {
        EmojiCatalog.releaseMemory()
        assertNull(EmojiCatalog.peek())
    }

    @Test fun invalidationRejectsLateCandidates() {
        val cache = ByteBudgetCache<String>(4096, 3, { it.length * 2 })
        cache.put("ni", "你")
        val ticket = cache.revision()
        cache.clear()
        cache.putIfUnchanged("ni", "旧", ticket)
        assertNull(cache.get("ni"))
        cache.putIfUnchanged("ni", "新", cache.revision())
        assertEquals("新", cache.get("ni"))
    }

    @Test fun candidateCacheEvictsByAccessAndByteBudget() {
        val cache = ByteBudgetCache<String>(200, 3, { it.length * 2 })
        cache.put("a", "甲")
        cache.put("b", "乙")
        assertEquals("甲", cache.get("a"))
        cache.put("c", "丙")
        assertNull(cache.get("b"))
        assertEquals("甲", cache.get("a"))
        cache.removeIf { _, value -> value == "甲" }
        assertNull(cache.get("a"))
        assertEquals("丙", cache.get("c"))
    }

    @Test fun wordDraftOwnsItsReadingsAndAliases() {
        val readings = mutableListOf("ni'hao")
        val aliases = mutableListOf("nh")
        val word = CustomWordStore.Word("你好", readings, aliases, "普通词", true, 5)
        readings.clear()
        aliases.add("64426")
        assertEquals(listOf("ni'hao"), word.readings)
        assertEquals(listOf("nh"), word.aliases)
        assertFalse(CustomWordStore.Change("你好", word, null, null).succeeded())
        assertTrue(CustomWordStore.Change("你好", word, null, "").succeeded())
    }

    @Test fun symbolicPairsRespectKeyboardMode() {
        assertEquals("（）", SymbolCatalog.pair("(", true))
        assertEquals("()", SymbolCatalog.pair("(", false))
        assertNull(SymbolCatalog.pair(")", true))
        assertTrue("。" in SymbolCatalog.values("中文"))
    }

    @Test fun emojiSuffixChecksRemainBoundedForShortInput() {
        assertEquals(0, WeChatEmojiCatalog.trailingTokenLength("]"))
        assertEquals(0, WeChatEmojiCatalog.trailingTokenLength("[]"))
        for (token in WeChatEmojiCatalog.values()) {
            assertEquals(token, token.length, WeChatEmojiCatalog.trailingTokenLength("😀$token"))
            assertEquals(0, WeChatEmojiCatalog.trailingTokenLength(token + "a"))
        }
    }

    @Test fun handwritingRejectsUnsupportedAndEmptyLabels() {
        assertTrue(CtcHandwritingDecoder.isAllowedLabel("好"))
        assertTrue(CtcHandwritingDecoder.isAllowedLabel("A1。"))
        assertFalse(CtcHandwritingDecoder.isAllowedLabel("😀"))
        assertFalse(CtcHandwritingDecoder.isAllowedLabel(""))
        assertFalse(CtcHandwritingDecoder.isAllowedLabel(null))
    }

    @Test fun voicePostProcessingKeepsMissingOffsetsAndDisabledPunctuation() {
        val text = "今天下午开会"
        assertEquals(text, VoiceTextPostProcessor.insertClauseCommas(text, listOf(2), false))
        assertEquals(NativeEngine.voiceInsertCommas(text, intArrayOf(-1, 2), true),
            VoiceTextPostProcessor.insertClauseCommas(text, listOf(null, 2), true))
        val sentence = StringBuilder(text)
        VoiceTextPostProcessor.finishSentence(sentence, true)
        assertEquals(NativeEngine.voiceFinishSentence(text, true), sentence.toString())
    }
}
