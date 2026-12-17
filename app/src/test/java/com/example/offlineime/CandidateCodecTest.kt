package com.example.offlineime

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CandidateCodecTest {
    private val fixture = requireNotNull(javaClass.getResourceAsStream("/candidates.bin")).use { it.readBytes() }

    @Test fun rustFramePreservesOriginalWordLearningAndSegments() {
        val decoded = CandidateCodec.decode(fixture, 6)
        assertTrue(decoded.mayHaveMore)
        assertEquals(2, decoded.entries.size)
        val first = decoded.entries.first()
        assertEquals("開心", first.word)
        assertEquals("开心", first.originalWord)
        assertEquals("kai'xin", first.pronunciation)
        assertEquals(6, first.consumedLength)
        assertEquals(99877, first.score)
        assertEquals(EngineContract.TIER_COMPOSED, first.matchTier)
        assertEquals(listOf("开", "心"), first.wordSegments)
        val last = decoded.entries.last()
        assertEquals("🌟", last.word)
        assertEquals(last.word, last.originalWord)
        assertEquals(1, last.codePointLength)
        assertEquals(-1000, last.score)
        assertTrue(last.pinned)
    }

    private fun rejected(bytes: ByteArray?) {
        val decoded = CandidateCodec.decode(bytes, 6)
        assertFalse(decoded.mayHaveMore)
        assertTrue(decoded.entries.isEmpty())
    }

    @Test fun everyTruncationRejectsWholeFrame() {
        rejected(null)
        for (size in fixture.indices) rejected(fixture.copyOf(size))
        rejected(fixture + byteArrayOf(0))
    }

    @Test fun invalidHeaderCountsTextAndSegmentsCannotPublish() {
        for (index in listOf(0, 1, 2, 3, 24)) {
            rejected(fixture.clone().apply { this[index] = -1 })
        }
        // Count, consumed length, first UTF-8 string length, segment count and segment length.
        for (offset in listOf(4, 8, 20, 51, 55)) {
            val corrupt = fixture.clone()
            val data = ByteBuffer.wrap(corrupt).order(ByteOrder.LITTLE_ENDIAN)
            data.putInt(offset, -1)
            rejected(corrupt)
            if (offset != 8) {
                data.putInt(offset, Int.MAX_VALUE)
                rejected(corrupt)
            }
        }
        assertEquals(2, CandidateCodec.decode(fixture, 2).entries.first().consumedLength)
    }

    @Test fun strokeRowsValidateCodePointsAndAlignment() {
        fun row(code: Int, exact: Int) = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(code).putInt(99).putInt(exact).array()
        val valid = row(0x20000, 1)
        val entry = CandidateCodec.decodeStrokes(valid, "12").single()
        assertEquals(0x20000, entry.word.codePointAt(0))
        assertEquals(2, entry.consumedLength)
        assertEquals(EngineContract.TIER_EXACT_FULL, entry.matchTier)
        for (bad in listOf(row(-1, 1), row(0xd800, 1), row(0x110000, 0), row(65, 3), byteArrayOf(1))) {
            assertTrue(CandidateCodec.decodeStrokes(valid + bad, "12").isEmpty())
        }
    }
}
