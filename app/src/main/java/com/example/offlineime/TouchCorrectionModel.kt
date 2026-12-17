package com.example.offlineime

import kotlin.math.roundToInt

/** Ephemeral key alternatives only. Never store or log the original pointer coordinates. */
internal class TouchCorrectionModel {
    class Alternative(@JvmField val letter: Char, @JvmField val cost: Float)
    class Sample(@JvmField val letter: Char, alternatives: List<Alternative>) {
        val alternatives = alternatives.toList()
    }

    private val samples = ArrayList<Sample?>()
    private var raw = ""
    private var revision = 0L
    fun revision() = revision

    fun clear() {
        if (raw.isNotEmpty() || samples.isNotEmpty()) revision++
        raw = ""
        samples.clear()
    }

    fun signature() = buildString {
        samples.forEachIndexed { index, sample ->
            if (sample != null && sample.alternatives.isNotEmpty()) {
                append(index).append(':')
                for (alt in sample.alternatives) append(alt.letter).append((alt.cost * 16).roundToInt()).append(',')
                append(';')
            }
        }
    }

    fun sync(input: String) {
        if (raw == input) return
        samples.clear()
        repeat(input.length) { samples.add(null) }
        raw = input
        revision++
    }

    fun insert(before: String, cursor: Int, value: String, sample: Sample?) {
        sync(before)
        value.forEachIndexed { index, letter ->
            samples.add(cursor + index, sample?.takeIf { index == 0 && it.letter == letter })
        }
        raw = before.replaceRange(cursor, cursor, value)
        revision++
    }

    fun delete(before: String, start: Int, end: Int) {
        sync(before)
        samples.subList(start, end).clear()
        raw = before.removeRange(start, end)
        revision++
    }

    /** JNI triples of key position, neighboring letter and quantized touch cost. */
    fun alternatives(input: String): IntArray? {
        if (raw != input || input.length !in 4..32 || '\'' in input) return null
        val count = samples.sumOf { it?.alternatives?.size ?: 0 }
        if (count == 0) return null
        val result = IntArray(count * 3)
        var at = 0
        samples.forEachIndexed { index, sample ->
            if (sample != null) for (alt in sample.alternatives) {
                result[at++] = index
                result[at++] = alt.letter.code
                result[at++] = 180 + (alt.cost * 260).roundToInt()
            }
        }
        return result
    }
}
