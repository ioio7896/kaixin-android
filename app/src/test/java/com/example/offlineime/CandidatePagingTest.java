package com.example.offlineime;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CandidatePagingTest {
    private static PinyinDictionary.Entry entry(String word, int length) {
        PinyinDictionary.Entry e = new PinyinDictionary.Entry(word, 0).withInput(length, "shi");
        e.inputVersion = "same";
        return e;
    }

    @Test public void supplementPreservesVisibleOrderWithFreshObjects() {
        var first = List.of(entry("是", 3), entry("时", 3));
        var more = List.of(entry("事", 3), entry("时", 3), entry("是", 3));
        var stable = CandidatePaging.stabilize(first, more, 2);
        assertEquals(List.of(more.get(2), more.get(1), more.get(0)), stable);
        assertSame(more, CandidatePaging.stabilize(more, more, 2));
        assertEquals("事", more.get(0).word);
    }

    @Test public void neverRestoresRemovedOrStaleChoices() {
        var first = List.of(entry("是", 3));
        var absent = List.of(entry("时", 3));
        assertSame(absent, CandidatePaging.stabilize(first, absent, 6));
        var incoming = List.of(entry("事", 3), entry("是", 3));
        first.get(0).inputVersion = "different";
        assertSame(incoming, CandidatePaging.stabilize(first, incoming, 6));
        first.get(0).inputVersion = "same";
        first.get(0).pronunciation = "si";
        assertSame(incoming, CandidatePaging.stabilize(first, incoming, 6));
    }

    @Test public void fullMatchesAndNewPinsKeepPriority() {
        var first = List.of(entry("是", 3));
        var full = List.of(entry("世界", 6), entry("是", 3));
        assertSame(full, CandidatePaging.stabilize(first, full, 6));
        var pin = new PinyinDictionary.Entry("事", 1, PinyinDictionary.TIER_USER, true);
        pin.inputVersion = "same";
        var pinned = List.of(pin, entry("是", 3));
        assertSame(pinned, CandidatePaging.stabilize(first, pinned, 6));
    }
}
