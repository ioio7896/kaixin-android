package com.example.offlineime

import android.view.View.MeasureSpec
import com.example.offlineime.FloatingDrag.Control
import com.example.offlineime.FloatingDrag.Finish
import org.junit.Assert.*
import org.junit.Test

class KeyboardBehaviorTest {
    private fun bottom(english: Boolean, editor: String = "text", qwerty: Boolean = true,
                       split: Boolean = false, left: Boolean = false, punctuation: Boolean = true) =
        BottomRow.layout(english, true, editor, qwerty, split, left, false, punctuation)

    private fun weight(row: List<BottomRow.Cell>) = row.filterIsInstance<BottomRow.Key>().sumOf { it.weight.toDouble() }

    @Test fun bottomRowAnchorsRemainAligned() {
        for (english in listOf(true, false)) {
            val split = bottom(english, split = true)
            val center = split.indexOf(BottomRow.SplitGap)
            assertEquals(5.5, weight(split.take(center)), .0001)
            assertEquals(5.5, weight(split.drop(center + 1)), .0001)
            for (punctuation in listOf(false, true)) {
                val keys = bottom(english, punctuation = punctuation).filterIsInstance<BottomRow.Key>()
                assertEquals(100.0, weight(keys), .0001)
                assertEquals(listOf("中英", "回车"), keys.takeLast(2).map { it.action })
                assertEquals(if (punctuation) 25.5 else 28.0, weight(keys.takeLast(2)), .0001)
            }
        }
    }

    @Test fun shortcutsAndSwipeMappingsAreEditorSpecific() {
        for ((editor, expected) in mapOf("email" to "@", "uri" to "/", "text" to ",")) {
            val keys = bottom(true, editor).filterIsInstance<BottomRow.Key>()
            assertEquals(expected, keys[2].action)
            assertEquals(if (editor == "text") "?" else null, keys[5].swipe)
        }
        val chinese = bottom(false).filterIsInstance<BottomRow.Key>()
        assertEquals(listOf("、", "？"), chinese.mapNotNull { it.swipe })
        val left = bottom(false, qwerty = false, left = true, punctuation = false)
        assertEquals(listOf("回车", "中英", "空格", "123", "符号"), left.filterIsInstance<BottomRow.Key>().map { it.action })
    }

    @Test fun rowsUseTheirOwnCapsAndRespectParentConstraints() {
        assertEquals(300, TypingRows.LETTERS.limitPx(1f))
        assertEquals(378, TypingRows.NUMBER_AND_LETTERS.limitPx(1f))
        assertEquals(386, TypingRows.TABLET.limitPx(1f))
        assertEquals(576, TypingRows.GRID.limitPx(2f))
        assertEquals(768, TypingRows.NUMERIC.limitPx(2f))
        assertEquals(520, KeyboardSizing.typingHeight(600, 50, 400, true, 2f))
        assertEquals(440, KeyboardSizing.typingHeight(400, 40, 800, false, 2f))
        assertEquals(700, KeyboardSizing.measure(350, MeasureSpec.AT_MOST, 700, true))
        assertEquals(350, KeyboardSizing.measure(350, MeasureSpec.AT_MOST, 700, false))
        assertEquals(400, KeyboardSizing.measure(450, MeasureSpec.EXACTLY, 400, false))
        assertEquals(450, KeyboardSizing.measure(450, MeasureSpec.UNSPECIFIED, 0, false))
    }

    @Test fun dragThresholdAndReleaseDoNotMoveTwice() {
        val drag = FloatingDrag(Control.HANDLE, 6)
        drag.start(20f, 20f)
        assertFalse(drag.move(20f, 26f))
        assertTrue(drag.move(20f, 30f))
        assertEquals(10f, drag.dy, 0f)
        assertTrue(drag.move(23f, 36f))
        assertEquals(6f, drag.dy, 0f)
        assertEquals(Finish.SAVE_DOWN, drag.finish(36f, false))
        assertFalse(drag.move(23f, 37f))
        assertEquals(Finish.NONE, drag.finish(36f, false))
        assertTrue(FloatingDrag.shouldDock(true, 6))
        assertFalse(FloatingDrag.shouldDock(true, 7))
        assertFalse(FloatingDrag.shouldDock(false, 0))
    }

    @Test fun cancelNeverClicksOrDocksAndResizeAccumulatesSmallSteps() {
        val drag = FloatingDrag(Control.HANDLE, 6)
        drag.start(0f, 0f)
        assertEquals(Finish.NONE, drag.finish(0f, true))
        drag.start(0f, 0f)
        assertEquals(Finish.CLICK, drag.finish(0f, false))
        drag.start(0f, 0f)
        drag.move(0f, 10f)
        assertEquals(Finish.SAVE, drag.finish(10f, true))
        val resize = FloatingDrag(Control.RESIZE, 8)
        resize.start(0f, 0f)
        assertFalse(resize.move(7f, 7f))
        assertTrue(resize.move(8f, 7f))
        assertEquals(8f, resize.dx, 0f)
        assertFalse(resize.move(10f, 9f))
        assertTrue(resize.move(16f, 10f))
        assertEquals(8f, resize.dx, 0f)
        assertEquals(Finish.SAVE, resize.finish(10f, false))
    }
}
