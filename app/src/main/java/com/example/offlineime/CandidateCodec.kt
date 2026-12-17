package com.example.offlineime

import com.example.offlineime.PinyinDictionary.Entry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.util.Collections

/** Reject the whole frame on malformed native output. A partial list must never be selectable. */
internal object CandidateCodec {
    private const val HEADER_BYTES = 8
    private const val MIN_ROW_BYTES = 28 // 3 ints, 3 string lengths and the segment count
    private const val STROKE_BYTES = 12

    private fun empty() = LookupResult(emptyList(), false)

    @JvmStatic
    fun decode(bytes: ByteArray?, inputLength: Int): LookupResult {
        if (bytes == null || bytes.size < HEADER_BYTES || inputLength < 0) return empty()
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (data.get() != 'K'.code.toByte() || data.get() != 'X'.code.toByte() ||
            data.get().toInt() != EngineContract.CANDIDATE_VERSION) return empty()
        val flags = data.get().toInt()
        val count = data.int
        if (flags !in 0..1 || count !in 0..(data.remaining() / MIN_ROW_BYTES)) return empty()
        val entries = ArrayList<Entry>(minOf(256, count))
        try {
            repeat(count) { index ->
                if (index % 32 == 0) QueryWork.check()
                if (data.remaining() < MIN_ROW_BYTES) return empty()
                val consumed = data.int
                val tier = data.int
                val score = data.int
                if (consumed < 0) return empty()
                val word = data.text() ?: return empty()
                val original = data.text() ?: return empty()
                val reading = data.text() ?: return empty()
                if (word.isEmpty() || data.remaining() < 4) return empty()
                val segments = data.int
                if (segments !in 0..(data.remaining() / 4)) return empty()
                val entry = Entry(word, score, tier, tier == EngineContract.TIER_USER, score, tier, original.ifEmpty { word })
                entry.consumedLength = minOf(consumed, inputLength)
                entry.pronunciation = reading
                if (segments > 0) {
                    val parts = ArrayList<String>(minOf(segments, 16))
                    repeat(segments) { parts.add(data.text() ?: return empty()) }
                    entry.wordSegments = Collections.unmodifiableList(parts)
                }
                entries.add(entry)
            }
        } catch (_: CharacterCodingException) {
            return empty()
        }
        return if (data.hasRemaining()) empty() else LookupResult(entries, flags == 1)
    }

    private fun ByteBuffer.text(): String? {
        if (remaining() < 4) return null
        val size = int
        if (size !in 0..remaining()) return null
        if (size == 0) return ""
        val start = position()
        position(start + size)
        return array().decodeToString(start, start + size, throwOnInvalidSequence = true)
    }

    @JvmStatic
    fun decodeStrokes(bytes: ByteArray, strokes: String): List<Entry> {
        if (bytes.size % STROKE_BYTES != 0) return emptyList()
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val entries = ArrayList<Entry>(bytes.size / STROKE_BYTES)
        while (data.hasRemaining()) {
            if (entries.size % 32 == 0) QueryWork.check()
            val code = data.int
            val score = data.int
            val exact = data.int
            if (!Character.isValidCodePoint(code) || code in 0xd800..0xdfff || exact !in 0..1) return emptyList()
            val tier = if (exact == 1) EngineContract.TIER_EXACT_FULL else EngineContract.TIER_PREFIX
            entries.add(Entry(String(Character.toChars(code)), score, tier).withInput(strokes.length, strokes))
        }
        return entries
    }
}
