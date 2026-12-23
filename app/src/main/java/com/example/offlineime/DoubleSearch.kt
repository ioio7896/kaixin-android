package com.example.offlineime

import com.example.offlineime.PinyinDictionary.Entry

/** Alternative constraints always address the original raw key offsets. */
internal class DoubleSearch(
    private val layout: DoubleLayout,
    private val mix: Boolean,
    private val missing: Boolean,
    private val touches: IntArray?
) {
    fun alternatives(raw: String): List<String> {
        if (raw.length !in 3..16 || raw.any { it !in 'a'..'z' }) return emptyList()
        val plans = linkedSetOf<String>()
        val pairs = mutableMapOf<String,List<String>>()
        fun read(code: String) = pairs.getOrPut(code) { layout.choices(code) }
        fun plan(singles: Set<Int>, repair: List<String>? = null, replacement: String = raw) {
            val parts = mutableListOf<String>()
            var i = 0
            while (i < raw.length) {
                val single = i in singles
                val end = i + if (single) 1 else 2
                if (end > raw.length) return
                val readings = if (single && repair != null) repair else read(replacement.substring(i,end))
                if (readings.isEmpty()) return
                val kind = if (single && repair == null) '^' else '|'
                parts.add("$kind$i,$end,${readings.joinToString(",")}")
                i = end
            }
            plans.add(parts.joinToString(NativeEngine.UNIT.toString()))
        }
        if (mix) {
            // Prefer a complete double-pinyin prefix followed by abbreviated syllables.
            for (p in (raw.length-1)/2 downTo 0) plan((2*p until raw.length).toSet())
            for (p in raw.length%2 until raw.length step 2) plan((0 until p).toSet())
            if (raw.length % 2 == 1) for (i in raw.indices step 2) plan(setOf(i))
        }
        if (touches != null && raw.length % 2 == 0) {
            for (i in touches.indices.step(3).sortedBy { touches[it+2] }.take(4)) {
                val at = touches[i]
                plan(emptySet(), replacement = raw.replaceRange(at,at+1,touches[i+1].toChar().toString()))
            }
        }
        if (missing && raw.length % 2 == 1) {
            for (i in raw.indices step 2) {
                val key = raw[i]
                val readings = DoubleLayout.alphabet.flatMap { read("$key$it") + read("$it$key") }.distinct()
                plan(setOf(i),readings)
            }
        }
        return plans.take(16)
    }

    fun augment(raw: String, primary: LookupResult, limit: Int, query: (String) -> LookupResult): LookupResult {
        if (raw.length < 3) return primary
        val base = primary.entries
        val full = base.filter { it.consumedLength == raw.length }
        val strong = full.any { it.matchTier <= PinyinDictionary.TIER_EXACT_FULL }
        val added = mutableListOf<Entry>()
        if (!strong && (mix || missing || touches != null)) {
            for (encoded in alternatives(raw)) {
                val count = encoded.count { it == NativeEngine.UNIT } + 1
                added += query(encoded).entries.filter {
                    it.consumedLength == raw.length && it.codePointLength == count &&
                        it.matchTier != PinyinDictionary.TIER_COMPOSED
                }.take(2)
                if (added.size >= 6) break
            }
        }
        // Preserve the native leader and pinned choices. Promote complete phrases over fragments.
        val head = base.take(1) + base.filter { it.pinned }
        val ranked = (head + full.take(3) + added + base).distinctBy { it.word }
        return LookupResult(ranked.take(limit),primary.mayHaveMore || ranked.size > limit)
    }
}
