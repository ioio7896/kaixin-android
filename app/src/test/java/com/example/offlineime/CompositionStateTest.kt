package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import com.example.offlineime.PinyinPathEditor.Segment
import org.junit.Assert.*
import org.junit.Test

class CompositionStateTest {
    private val input = ComposingSessionController()

    @Test fun normalizesSpellingAndEnforcesTheWholeInsertionLimit() {
        assertEquals("nv'lv'vv", ComposingSessionController.normalizePinyinKey("NÜ’’lu:'''üV!"))
        assertFalse(input.insertPinyin("'"))
        assertTrue(input.insertPinyin("a".repeat(191)))
        assertFalse(input.insertPinyin("zh"))
        assertEquals(191, input.clampedCursor())
        assertTrue(input.insertPinyin("u:"))
        assertEquals(192, input.length())
        assertFalse(input.insertPinyin("i"))
    }

    @Test fun separatorsDoNotDuplicateOnEitherSideOfTheCursor() {
        input.insertPinyin("nihao")
        input.cursor = 2
        assertTrue(input.insertPinyinSeparator(Mode.PINYIN, false))
        assertFalse(input.insertPinyin("'"))
        input.cursor = 2
        assertFalse(input.insertPinyin("'"))
        assertEquals("ni'hao", input.raw())
        input.consumePrefix(2, Mode.PINYIN, false)
        assertEquals("hao", input.raw())
        assertEquals(3, input.cursor)
        assertFalse(input.insertPinyinSeparator(Mode.PINYIN, true))
    }

    @Test fun deletingASyllableMovesTheCursorAndPreservesTheTail() {
        input.insertPinyin("nihaoma")
        input.cursor = 5
        val syllable = Segment(2, 5, "hao", 3, false)
        assertTrue(input.deleteSyllable(Mode.PINYIN, false, listOf(syllable), null))
        assertEquals("nima", input.raw())
        assertEquals(2, input.cursor)
        input.cursor = 0
        assertFalse(input.deleteSyllable(Mode.PINYIN, false, emptyList(), null))
    }

    @Test fun nineKeyUnlockPrecedesDeletionAndUnresolvedDigitsStayLocal() {
        input.insertNineDigit("64426")
        assertTrue(input.pathEditor.select(input.raw(), true, 0, 2, "ni"))
        assertTrue(input.isPathLocked(Mode.NINE, false))
        assertTrue(input.unlockNinePathOnBackspace())
        assertFalse(input.unlockNinePathOnBackspace())
        assertEquals("64426", input.raw())
        assertEquals("", input.currentPinyinPath(Mode.NINE, false, false, emptyList()))
        assertEquals("ni426", input.nineKeyEnterText(listOf(Segment(0, 2, "ni", 2, false))))
    }

    @Test fun sensitiveEditorsHideReadingsAndStrokes() {
        input.replaceInput("12345?")
        assertEquals("一丨丿丶乛？", input.currentPinyinPath(Mode.STROKE, false, false, emptyList()))
        assertEquals("", input.currentPinyinPath(Mode.STROKE, false, true, emptyList()))
        input.replaceInput("ni'hao")
        val first = Segment(0, 2, "ni", 2, true)
        val next = Segment(3, 6, "hao", 3, false)
        input.advancePinyinSelection(0, 2)
        assertSame(next, input.focusedPinyinSegment(listOf(first, next)))
        assertEquals("ni·hao", input.currentPinyinPath(Mode.PINYIN, false, false, listOf(first, next)))
        assertEquals("", input.currentPinyinPath(Mode.PINYIN, false, true, listOf(first, next)))
    }

    @Test fun alternativesFollowRawOffsetsAcrossPartialCommitAndDraftReset() {
        input.insertPinyin("ni")
        input.pendingTouch = TouchCorrectionModel.Sample('h', listOf(TouchCorrectionModel.Alternative('j', .5f)))
        input.insertPinyin("haoma")
        input.pendingTouch = null
        assertArrayEquals(intArrayOf(2, 'j'.code, 310), input.touchCorrection.alternatives(input.raw()))
        input.consumePrefix(2, Mode.PINYIN, false)
        assertArrayEquals(intArrayOf(0, 'j'.code, 310), input.touchCorrection.alternatives(input.raw()))
        assertEquals("0:j8,;", input.touchCorrection.signature())
        input.replaceInput("haoma")
        assertNull(input.touchCorrection.alternatives(input.raw()))
        assertTrue(input.touchCorrection.signature().isEmpty())
    }
}
