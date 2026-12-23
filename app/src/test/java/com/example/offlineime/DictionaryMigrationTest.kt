package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class DictionaryMigrationTest {
    private fun open() = NativeEngine.openFile(requireNotNull(System.getProperty("kaixin.dictionary")))
        .also { assertNotEquals(0L, it) }

    @Test fun lockedSpansFollowEditsAndKeepRawSeparators() {
        val editor = PinyinPathEditor()
        val input = "ni'hao"
        assertTrue(editor.select(input, false, 3, 6, "hao"))
        assertFalse(editor.select(input, false, 0, 2, "hao"))
        assertEquals("~0,2,ni\u001f=3,6,hao", editor.query(input, false).encoded())
        editor.replace(input, 0, 3, "", false)
        assertEquals("=0,3,hao", editor.query("hao", false).encoded())
        assertTrue(editor.unlockForBackspace(3))
        assertFalse(editor.hasLocks())
        assertEquals(listOf("lve"), PinyinPathEditor.enteredReadings("lue", false, ""))
    }

    @Test fun nineKeyPrefixGrowsThenResetsWhenLayoutChanges() {
        val editor = PinyinPathEditor()
        assertTrue(editor.select("9", true, 0, 1, "z"))
        editor.replace("9", 1, 1, "4", true)
        val query = editor.query("94", true)
        assertEquals("94", query.databaseInput)
        assertTrue(query.encoded().startsWith("^0,2,z"))
        editor.sync("zh", false)
        assertFalse(editor.hasLocks())
    }

    @Test fun doublePinyinSelectionSurvivesPrefixConsumption() {
        val input = ShuangpinInput()
        val raw = "ni'hc"
        assertFalse(input.select(raw, 1, 3, "ni"))
        assertFalse(input.select(raw, 3, 5, "ni"))
        assertTrue(input.select(raw, 3, 5, "hao"))
        assertEquals(listOf(0, 3), input.segments(raw, "ni hao").map { it.start })
        input.consumePrefix(raw, 3)
        assertEquals("=0,2,hao", input.constraint("hc"))
        assertTrue(input.selected(0, "hao"))
        assertEquals("", input.signature("he"))
        assertTrue(NativeEngine.decodeShuangpin("ni", "0=hao;", IntArray(2)).isEmpty())
        assertNull(NativeEngine.decodeShuangpin("ni", "", IntArray(1)))
    }

    @Test fun longShuangpinRetainsConstraintWhenDisplayIsCapped() {
        val input = ShuangpinInput()
        val keys = "ni".repeat(EngineContract.SHUANGPIN_DISPLAY_KEYS / 2)
        assertEquals(keys.length / 2, input.segments(keys, "").size)
        assertTrue(input.segments(keys + "v", "").isEmpty())
        assertTrue(input.constraint(keys + "v").endsWith(",zh"))
    }

    @Test fun optionsSeparateNineKeySettingsAndFuzzyPairs() {
        val options = DictionaryOptions.read { key, fallback ->
            when (key) {
                "fuzzy_pinyin", "fuzzy_n_l", "privacy_mode" -> true
                "nine_short_words" -> false
                else -> fallback
            }
        }
        val alpha = options.flags(Mode.PINYIN, false, false)
        val nine = options.flags(Mode.NINE, true, true)
        assertTrue(options.privacy)
        assertTrue(alpha and EngineContract.FLAG_SHORT != 0)
        assertEquals(0, nine and (EngineContract.FLAG_SHORT or EngineContract.FLAG_SENTENCE))
        assertTrue(nine and EngineContract.FLAG_NAMES != 0)
        assertTrue(nine and EngineContract.FLAG_CREATION != 0)
        assertEquals(1 shl 3, alpha ushr EngineContract.FUZZY_SHIFT)
    }

    @Test fun singleCharacterPolicyFlagsAreIsolatedToPinyin() {
        val mask = EngineContract.FLAG_SINGLE_FREE or EngineContract.FLAG_SINGLE_SMART
        for ((mode, expected) in listOf(
            null to 0, "exact" to 0, "obsolete" to 0,
            "smart" to EngineContract.FLAG_SINGLE_SMART, "free" to EngineContract.FLAG_SINGLE_FREE
        )) {
            val options = DictionaryOptions.read(mode) { _, fallback -> fallback }
            assertEquals(expected, options.flags(Mode.PINYIN, false, false) and mask)
            assertEquals(0, options.flags(Mode.NINE, false, false) and mask)
            assertEquals(0, options.flags(Mode.ENGLISH, false, false) and mask)
            assertEquals(0, options.flags(Mode.PINYIN, true, false) and mask)
        }
    }

    @Test fun realQueriesRejectMalformedConstraintsAndStopAfterClose() {
        var opened = 0
        val dictionary = PinyinDictionary(null) {
            opened++
            open()
        }
        fun lookup(constraint: String) = dictionary.lookup(Mode.PINYIN, "nihao", constraint, null, null,
            dictionary.flags(Mode.PINYIN, false, false), 24, null, null).entries
        assertTrue(lookup("").isEmpty())
        dictionary.use {
            it.load(null)
            it.load(null)
            assertTrue(it.isLoaded())
            assertEquals(1, opened)
            assertEquals("你好", lookup("=0,2,ni\u001f~2,5,hao").first().word)
            assertTrue(lookup("~0,6,nihao").isEmpty())
            assertTrue(lookup("~0,5,nihei").isEmpty())
            assertTrue(it.paths("64426", true).contains(listOf("ni", "hao")))
            assertEquals("後臺", PinyinDictionary.convertHanNative("后台", true))
        }
        dictionary.close()
        assertTrue(lookup("").isEmpty())
        assertNull(PinyinDictionary.convertHanNative("后台", true))
    }

    @Test fun closingOldDictionaryDoesNotInvalidateNewDictionary() {
        PinyinDictionary(null) { open() }.use { first ->
            first.load(null)
            PinyinDictionary(null) { open() }.use { second ->
                second.load(null)
                first.close()
                assertEquals("後臺", PinyinDictionary.convertHanNative("后台", true))
            }
        }
    }

    @Test fun closedDictionaryRejectsAHandleThatFinishesOpeningLater() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val loader = Executors.newSingleThreadExecutor()
        val dictionary = PinyinDictionary(null) {
            started.countDown()
            assertTrue(resume.await(5, TimeUnit.SECONDS))
            open()
        }
        try {
            val result = loader.submit { dictionary.load(null) }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            dictionary.close()
            resume.countDown()
            result.get(5, TimeUnit.SECONDS)
            assertTrue(dictionary.isLoaded())
            assertTrue(dictionary.paths("ni", false).isEmpty())
            assertNull(PinyinDictionary.convertHanNative("后台", true))
        } finally {
            resume.countDown()
            loader.shutdownNow()
            dictionary.close()
        }
    }

    @Test fun layoutRoundTripsIncludeHintsAndOffsets() {
        assertEquals("hk",DoubleLayout.ziran.encode("hao"))
        assertEquals("vd",DoubleLayout.ziran.encode("zhuang"))
        assertEquals("ai",DoubleLayout.ziran.encode("ai"))
        for (scheme in listOf(DoubleLayout.xiaohe, DoubleLayout.ziran, DoubleLayout(DoubleLayout.alphabet.reversed()))) {
            val input = ShuangpinInput().apply { layout = scheme }
            for (s in NativeEngine.standard()) {
                val keys = scheme.encode(s)
                if (keys.isEmpty()) continue
                assertTrue(s, scheme.hint(keys).isNotEmpty())
                assertTrue(s, s in scheme.choices(keys))
                val raw = "n'" + keys
                assertTrue(s,input.select(raw,2,4,s))
                assertEquals(s,input.segments(raw,"").last().reading)
                assertTrue(input.constraint(raw).endsWith("=2,4,$s"))
            }
        }
    }

    @Test fun doubleFallbackUsesActualDictionaryAndOriginalOffsets() {
        val handle = open()
        try {
            for ((raw,search) in listOf(
                "nih" to DoubleSearch(DoubleLayout.xiaohe,true,false,null),
                "nic" to DoubleSearch(DoubleLayout.xiaohe,false,true,null),
                "nihx" to DoubleSearch(DoubleLayout.xiaohe,false,false,intArrayOf(3,'c'.code,1))
            )) {
                val result = search.augment(raw,LookupResult(emptyList(),false),24) { constraint ->
                    CandidateCodec.decode(NativeEngine.query(handle,0,raw,constraint,"","",0,12,null,"",0L),raw.length)
                }
                assertTrue("$raw ${result.entries.map { it.word }}",result.entries.any { it.word == "你好" && it.consumedLength == raw.length })
            }
        } finally { NativeEngine.close(handle) }
    }

    @Test fun everyEncodableStandardSyllableCanBeSelectedAndDecoded() {
        for (syllable in NativeEngine.standard()) {
            val code = ShuangpinInput.encode(syllable)
            if (code.isEmpty()) continue
            assertTrue(syllable, syllable in ShuangpinInput.choices(code))
            val input = ShuangpinInput()
            assertTrue(syllable, input.select(code, 0, 2, syllable))
            assertEquals(syllable, input.paths(code).single().query)
            val digits = PinyinDictionary.toT9(syllable)
            assertTrue(syllable, syllable in PinyinPathEditor.enteredReadings(digits, true, ""))
        }
    }

    @Test fun contextOnlyUpdateDoesNotReserializeWords() {
        val handle = open()
        try {
            val revisions = NativeEngine.importUserBinary(handle, byteArrayOf(), byteArrayOf())
            NativeEngine.learnContext(handle, "今天", "天气", "很好")
            val snapshot = requireNotNull(UserSnapshot.decode(
                NativeEngine.snapshotUserBinary(handle, revisions[0], revisions[1])
            ))
            assertTrue(snapshot.words.isEmpty())
            assertEquals(revisions[0], snapshot.wordsVersion)
            assertNotEquals(revisions[1], snapshot.contextVersion)
            assertTrue(snapshot.context.isNotEmpty())
            assertNull(NativeEngine.snapshotUserBinary(handle, revisions[0], snapshot.contextVersion))
        } finally {
            NativeEngine.close(handle)
        }
    }

    @Test fun snapshotRejectsPartialExtraAndOversizedSections() {
        val bytes = ByteBuffer.allocate(EngineContract.SNAPSHOT_HEADER_BYTES + 3).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(1).putLong(2).putInt(1).put(7).putInt(2).put(8).put(9).array()
        val snapshot = requireNotNull(UserSnapshot.decode(bytes))
        assertArrayEquals(byteArrayOf(7), snapshot.words)
        assertArrayEquals(byteArrayOf(8, 9), snapshot.context)
        for (size in bytes.indices) assertNull(UserSnapshot.decode(bytes.copyOf(size)))
        assertNull(UserSnapshot.decode(bytes + 0.toByte()))
        for (offset in listOf(16, 21)) for (size in listOf(-1, Int.MAX_VALUE)) {
            val broken = ByteBuffer.wrap(bytes.clone()).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, size)
            assertNull(UserSnapshot.decode(broken.array()))
        }
    }

    @Test fun binaryStoreRoundTripPreservesReadingsCountsAndFlags() {
        val handle = open()
        try {
            val rows = "W\t行\txing\t12\t100\t1\nW\t行\thang\t3\t90\t0\nW\tok\tok\t4\t50\t2\n"
            val versions = NativeEngine.importUserBinary(handle, rows.toByteArray(), byteArrayOf())
            assertNull(NativeEngine.snapshotUserBinary(handle, versions[0], versions[1]))
            val bytes = NativeEngine.snapshotUserBinary(handle, -1, versions[1])
            val snapshot = requireNotNull(UserSnapshot.decode(bytes))
            assertEquals(versions[0], snapshot.wordsVersion)
            assertTrue(snapshot.context.isEmpty())
            val original = NativeEngine.wordStoreRows(snapshot.words).sorted()
            assertEquals(rows.trimEnd().lines().sorted(), original)
            val edited = NativeEngine.editWordStore(snapshot.words, "行", "型")
            assertEquals(original.map { it.replace("行", "型") }.sorted(), edited.trimEnd().lines().sorted())
            assertEquals("W\tok\tok\t4\t50\t2\n", NativeEngine.editWordStore(edited.toByteArray(), "型", null))
            assertNull(NativeEngine.editWordStore(snapshot.words.dropLast(1).toByteArray(), "行", null))
        } finally {
            NativeEngine.close(handle)
        }
    }
}
