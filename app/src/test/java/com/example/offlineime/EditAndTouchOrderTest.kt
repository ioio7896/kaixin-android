package com.example.offlineime

import com.example.offlineime.EditorUndo.Snapshot
import org.junit.Assert.*
import org.junit.Test

class EditAndTouchOrderTest {
    @Test fun repeatedDeleteCannotCrossEditorsOrAnotherKey() {
        var generation = 5L
        var deletes = 0
        val edits = SelectionEditController()
        val run = edits.beginDeleteRun({ generation }) {
            edits.onKeyBegin("⌫")
            deletes++
        }
        run.delete(true)
        run.delete(false)
        edits.onKeyBegin("n")
        run.delete(false)
        assertEquals(2, deletes)
        generation++
        run.delete(true)
        assertEquals(2, deletes)
    }

    @Test fun coalescedCaretEventsRejectSupersededPositions() {
        val targets = SelectionEditController.SelectionTargets(7, 7)
        targets.expect(7, 6)
        targets.expect(7, 5)
        assertTrue(targets.accept(7, 7))
        assertTrue(targets.accept(7, 5))
        assertFalse(targets.accept(7, 6))
        assertFalse(targets.accept(5, 7))
        for (i in 1..40) targets.expect(i, i)
        assertFalse(targets.accept(8, 8))
        assertTrue(targets.accept(9, 9))
        assertTrue(targets.accept(40, 40))
    }

    @Test fun composingSpanAndReversedSelectionAreReplacedAtTheirOriginalOffsets() {
        val before = Snapshot("我ni好", 12, 3, 3)
        assertTrue(Snapshot("我你好", 12, 2, 2).matches(before.afterCommit("你", "ni")))
        assertNull(before.afterCommit("你", "hao"))
        val selection = Snapshot("abc", 8, 3, 1)
        assertTrue(Snapshot("a😀", 8, 3, 3).matches(selection.afterCommit("😀", null)))
        assertNull(selection.afterCommit("😀", "bc"))
    }

    @Test fun upEventsInReverseOrderStillCommitInDownOrder() {
        val events = mutableListOf<String>()
        val input = OrderedKeyInput()
        input.setOnIdle { events.add("idle") }
        val first = input.begin()
        val second = input.begin()
        input.finish(second) { events.add("i") }
        assertTrue(events.isEmpty())
        input.finish(first) { events.add("n") }
        input.finish(second) { fail() }
        assertEquals(listOf("n", "i", "idle"), events)
        assertFalse(input.hasPending())
    }

    @Test fun earlyTapCannotFireAgainWhenFingerLifts() {
        val input = OrderedKeyInput()
        var taps = 0
        val first = input.begin()
        input.armEarly(first) { taps++ }
        val second = input.begin()
        assertEquals(1, taps)
        input.finish(first) { fail() }
        input.armEarly(second) { fail() }
        input.disarmEarly(second)
        val third = input.begin()
        input.finish(third) { fail() }
        input.cancelAll()
        input.finish(second) { fail() }
        assertEquals(1, taps)
        assertFalse(input.hasPending())
    }

    @Test fun changingLayoutDuringAnEarlyTapDiscardsTheNewPress() {
        val input = OrderedKeyInput()
        input.armEarly(input.begin()) { input.cancelAll() }
        val next = input.begin()
        assertTrue(next.discarded)
        input.finish(next) { fail() }
        assertFalse(input.hasPending())
    }
}
