package com.example.offlineime

import org.junit.Assert.*
import org.junit.Test

/** Exercise the actual JNI exports, not a Java mock or a separate test implementation. */
class NativeEngineIntegrationTest {
    private inline fun withDictionary(test: (Long) -> Unit) {
        val handle = NativeEngine.openFile(requireNotNull(System.getProperty("kaixin.dictionary")))
        assertNotEquals(0L, handle)
        try {
            test(handle)
        } finally {
            NativeEngine.close(handle)
        }
    }

    private fun query(handle: Long, raw: String, mode: Int, limit: Int, generation: Long): ByteArray? {
        val flags = NativeEngine.FLAG_FULL or NativeEngine.FLAG_SHORT or NativeEngine.FLAG_DOUBLE_INITIALS or
            NativeEngine.FLAG_BASIC_CONTEXT or NativeEngine.FLAG_MIXED_ENGLISH
        return NativeEngine.query(handle, mode, raw, "", "", "", flags, limit, null, "", generation)
    }

    @Test fun pinyinAndNineKeySurviveJniRoundTrip() = withDictionary { handle ->
        for ((raw, mode) in listOf("nihao" to NativeEngine.MODE_PINYIN, "64426" to NativeEngine.MODE_NINE)) {
            val generation = NativeEngine.cancelQueries(handle)
            for (limit in listOf(24, 72, 256)) {
                val result = CandidateCodec.decode(query(handle, raw, mode, limit, generation), raw.length)
                val first = result.entries.first()
                assertEquals("你好", first.word)
                assertEquals(raw.length, first.consumedLength)
                assertTrue(first.pronunciation.isNotEmpty())
                assertTrue(result.entries.size <= limit)
            }
        }
    }

    @Test fun completeSyllablesMatchOnlyTheirOwnSingleCharacters() = withDictionary { handle ->
        val gen = NativeEngine.cancelQueries(handle)
        val options = DictionaryOptions.read { _, fallback -> fallback }
        val flags = options.flags(OfflineImeService.Mode.PINYIN, false, false)
        var checked = 0
        for (raw in NativeEngine.standard()) {
            val data = NativeEngine.query(handle, NativeEngine.MODE_PINYIN, raw, "", "", "",
                flags, 1024, null, "", gen)
            val singles = CandidateCodec.decode(data, raw.length).entries.filter { it.codePointLength == 1 }
            for (row in singles) {
                assertEquals("$raw -> ${row.word}", raw, row.pronunciation)
                assertEquals(raw.length, row.consumedLength)
                checked++
            }
            val smart = NativeEngine.query(handle, NativeEngine.MODE_PINYIN, raw, "", "", "",
                flags or EngineContract.FLAG_SINGLE_SMART, 1024, null, "", gen)
            val ordered = CandidateCodec.decode(smart, raw.length).entries.filter { it.codePointLength == 1 }
            assertEquals("Smart mode changed exact results for $raw",
                singles.map { it.word }, ordered.takeWhile { it.pronunciation == raw }.map { it.word })
        }
        assertTrue(checked > 1000)
        println("Checked $checked single characters for ${NativeEngine.standard().size} syllables")
    }

    @Test fun singleCharacterModesRespectPinsShortcutsAndIncompleteInput() = withDictionary { handle ->
        val generation = NativeEngine.cancelQueries(handle)
        fun lookup(raw: String, policy: String? = null, limit: Int = 1024, constraint: String = ""): List<PinyinDictionary.Entry> {
            val options = DictionaryOptions.read(policy) { _, fallback -> fallback }
            val flags = options.flags(OfflineImeService.Mode.PINYIN, false, false)
            val data = NativeEngine.query(handle, NativeEngine.MODE_PINYIN, raw, constraint, "", "",
                flags, limit, null, "", generation)
            return CandidateCodec.decode(data, raw.length).entries
        }
        NativeEngine.setCustomWords(handle, arrayOf("年", "nian", "", "1"))
        for (limit in listOf(24, 72, 256, 1024)) {
            val exact = lookup("ni", limit = limit).filter { it.codePointLength == 1 }
            assertTrue(exact.any { it.word == "你" })
            assertTrue(exact.all { it.pronunciation == "ni" && it.consumedLength == 2 })
            val smart = lookup("ni", DictionaryOptions.SMART, limit).filter { it.codePointLength == 1 }
            assertTrue(smart.isNotEmpty())
            assertTrue(smart.dropWhile { it.pronunciation == "ni" }.none { it.pronunciation == "ni" })
            assertTrue(lookup("ni", DictionaryOptions.FREE, limit).any { it.word == "年" })
        }
        assertTrue(lookup("ni", DictionaryOptions.SMART).any { it.word == "年" })
        assertFalse(lookup("ni", "unknown").any { it.word == "年" })
        assertTrue(lookup("n").any { it.word == "你" })
        assertTrue(lookup("nia").any { it.word == "年" })
        assertTrue(lookup("nian").any { it.word == "年" })
        assertTrue(lookup("nh").any { it.word == "你好" })
        assertTrue(lookup("niha").any { it.word == "你好" })
        assertTrue(lookup("nihao").any { it.word == "你好" })
        assertTrue(lookup("xian").any { it.word == "西安" })
        assertTrue(lookup("lue").any { it.word == "略" && it.pronunciation == "lve" })
        assertTrue(lookup("ni", constraint = "=0,2,ni").any { it.word == "你" })
    }

    @Test fun cancelledTicketCannotReturnResults() = withDictionary { handle ->
        val old = NativeEngine.cancelQueries(handle)
        val current = NativeEngine.cancelQueries(handle)
        assertNull(query(handle, "ni", NativeEngine.MODE_PINYIN, 24, old))
        assertNotNull(query(handle, "ni", NativeEngine.MODE_PINYIN, 24, current))
    }

    @Test fun strokeAndConversionUseBundledData() = withDictionary { handle ->
        val generation = NativeEngine.cancelQueries(handle)
        val rows = NativeEngine.suggestStroke(handle, "1", false, 24, generation)
        assertTrue(CandidateCodec.decodeStrokes(rows, "1").isNotEmpty())
        val converted = NativeEngine.convertHanBatch(handle, arrayOf("后台", "头发"), true, generation)
        assertArrayEquals(arrayOf("後臺", "頭髮"), converted)
    }

    @Test fun measureQueryTransferAndDecodeTogether() = withDictionary { handle ->
        val generation = NativeEngine.cancelQueries(handle)
        for (limit in listOf(24, 72, 256, 1024)) {
            val samples = LongArray(50)
            var count = 0
            var size = 0
            repeat(samples.size + 5) { index ->
                val start = System.nanoTime()
                val frame = requireNotNull(query(handle, "shi", NativeEngine.MODE_PINYIN, limit, generation))
                val result = CandidateCodec.decode(frame, 3)
                val duration = System.nanoTime() - start
                if (index >= 5) samples[index - 5] = duration
                count = result.entries.size
                size = frame.size
                assertTrue(count in 1..limit)
            }
            samples.sort()
            println("limit=$limit rows=$count bytes=$size medianNs=" + samples[24] + " p95Ns=" + samples[47])
        }
    }
}
