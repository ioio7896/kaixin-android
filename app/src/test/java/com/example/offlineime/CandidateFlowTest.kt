package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import com.example.offlineime.PinyinDictionary.Entry
import org.junit.Assert.*
import org.junit.Test

class CandidateFlowTest {
    private fun lookup(mode: Mode, creating: Boolean = false) =
        CandidateLookup(mode, "ni", "=ni", "", "", 0, creating, false, false, null)

    @Test fun queryPlanPreservesScreenAndSupplementLimits() {
        val preview = lookup(Mode.NINE).plan(true, false, false)
        assertEquals(24, preview.initialLimit)
        assertEquals(72, preview.full)
        assertTrue(preview.needsMore(2, true))
        assertFalse(preview.needsMore(24, false))
        assertEquals(100L, preview.delay(true))
        assertEquals(0L, preview.delay(false))
        assertEquals(72, lookup(Mode.NINE).plan(true, false, true).initialLimit)
        assertEquals(256, lookup(Mode.PINYIN).plan(false, true, false).full)
        assertEquals(1024, lookup(Mode.PINYIN).plan(false, false, false).full)
        assertEquals(512, lookup(Mode.PINYIN, true).plan(false, false, false).initialLimit)
        for (mode in listOf(Mode.ENGLISH, Mode.STROKE)) {
            val plan = lookup(mode).plan(false, false, false)
            assertEquals(256, plan.initialLimit)
            assertTrue(plan.needsMore(25, false))
            assertFalse(plan.needsMore(24, true))
        }
    }

    @Test fun inputChangeUnpublishesStaleResultsButUpgradeKeepsSelection() {
        val session = CandidateSession()
        session.candidatePendingKey = "a"
        val entries = listOf(Entry("啊", 100))
        session.select("a", entries, false)
        assertTrue(session.prepare("a"))
        assertSame(entries, session.candidateResults)
        assertEquals("a", session.candidatePendingKey)
        session.select("a", entries, true)
        assertEquals("", session.candidatePendingKey)
        assertEquals("a", session.candidateCompleteKey)
        assertFalse(session.prepare("ab"))
        assertTrue(session.candidateResults.isEmpty())
        assertEquals("", session.candidateSelectableKey)
    }

    @Test fun cacheUsesEarliestExpiryAndInvalidatesOnlyMatchingLanguages() {
        val session = CandidateSession()
        val entry = Entry("你好", 1).apply { newWordPriorityUntil = 20; recentWordPriorityUntil = 10 }
        val preview = CandidateSession.Frame(Mode.NINE, "64426", listOf(entry), false)
        session.store("a:preview", preview)
        assertSame(preview, session.cached("a", true, false, 9))
        assertNull(session.cached("a", true, false, 10))
        assertNull(session.cached("a", false, true, 9))
        session.store("b", CandidateSession.Frame(Mode.PINYIN, "nihao", listOf(entry), true))
        session.invalidateLanguage(true)
        assertNull(session.cached("b", true, false, 9))
        assertSame(preview, session.cached("a", true, false, 9))
        session.invalidateLanguage(false)
        assertNull(session.cached("a", true, false, 9))
    }

    @Test fun nineKeyFiltersDoNotMutateSharedListsOrDropAliases() {
        val alias = Entry("ABC", 1)
        val word = Entry("開心", 8, 10, false, 8, 10, "开心")
        val latin = Entry("abc", 3).withInput(3, "abc")
        val source = listOf(alias, word, latin)
        assertEquals(listOf(alias), CandidatePresentation.visible(source, setOf("开心"), true))
        assertEquals(listOf(alias, latin), CandidatePresentation.visible(source, setOf("開心"), false))
        assertEquals(3, source.size)
        assertTrue(CandidatePresentation.visible(emptyList(), emptySet(), true).isEmpty())
    }

    @Test fun batchingKeepsHanPositionsAndMixedCase() {
        val source = listOf(Entry("开", 4), Entry("hello", 5), Entry("心", 6))
        val display = CandidatePresentation.display(Mode.PINYIN, source, "Kai", true) {
            assertArrayEquals(arrayOf("开", "心"), it)
            arrayOf("開", "心")
        }
        assertEquals(listOf("開", "Hello", "心"), display.map { it.word })
        assertEquals("开", display[0].originalWord)
        assertEquals("HELLO", CandidatePresentation.display(Mode.ENGLISH, source, "H-E", false) { it }[1].word)
        assertTrue(CandidatePresentation.containsHan("🌟𠀀"))
        assertFalse(CandidatePresentation.containsHan("🌟"))
    }

    @Test fun displayPathsAreDeduplicatedAndLongestFirst() {
        val paths = listOf(listOf("xi", "an"), listOf("xian"), listOf("xi"), listOf("xian"))
        assertEquals(listOf(paths[1], paths[0], paths[2]), PinyinDisplayOrder.paths(paths))
    }
}
