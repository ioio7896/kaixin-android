package com.example.offlineime

import com.example.offlineime.PinyinPathEditor.Segment
import java.util.TreeMap

/** Xiaohe keyboard session. Rust owns the key map, valid alternatives and raw offsets. */
internal class ShuangpinInput {
    class Path(@JvmField val query: String) {
        @JvmField val readings = if (query.isEmpty()) emptyList() else query.split('\'')
    }

    private class Decoded(val constraint: String, val paths: List<Path>, val spans: IntArray)

    private val locks = TreeMap<Int, String>()
    private var raw = ""
    private var revision = 0L
    private var cached: Decoded? = null

    fun revision() = revision

    private fun changed() {
        revision++
        cached = null
    }

    fun unlock(start: Int) {
        if (locks.remove(start) != null) changed()
    }

    fun clear() {
        if (raw.isNotEmpty() || locks.isNotEmpty()) changed()
        raw = ""
        locks.clear()
        cached = null
    }

    fun sync(value: String) {
        if (raw == value) return
        var stable = 0
        while (stable < minOf(raw.length, value.length) && raw[stable] == value[stable]) stable++
        // A lock needs both keys intact. A changed pair invalidates its successors too.
        locks.tailMap(stable - 1).clear()
        raw = value
        changed()
    }

    fun consumePrefix(value: String, consumed: Int) {
        sync(value)
        val end = consumed.coerceIn(0, value.length)
        val remaining = locks.tailMap(end).mapKeys { it.key - end }
        locks.clear()
        locks.putAll(remaining)
        raw = value.substring(end)
        changed()
    }

    fun signature(input: String): String {
        sync(input)
        return buildString {
            for ((start, reading) in locks) append(start).append('=').append(reading).append(';')
        }
    }

    fun select(input: String, start: Int, end: Int, reading: String): Boolean {
        sync(input)
        if (start < 0 || end > input.length || end - start != 2) return false
        val boundary = input.lastIndexOf('\'', start - 1) + 1
        if ((start - boundary) % 2 != 0 || encode(reading) != input.substring(start, end)) return false
        locks[start] = reading
        changed()
        return true
    }

    fun selected(start: Int, reading: String) = locks[start] == reading

    private fun decode(input: String): Decoded {
        sync(input)
        cached?.let { return it }
        val spans = IntArray(if (input.length <= EngineContract.SHUANGPIN_DISPLAY_KEYS) input.length * 2 else 0)
        val rows = NativeEngine.decodeShuangpin(layout.translate(input, true), signature(input), spans).orEmpty()
        val paths = if (rows.size in 2..(EngineContract.SHUANGPIN_DISPLAY_PATHS + 1)) {
            rows.drop(1).map(::Path).filter { path ->
                path.readings.size <= spans.size / 2 && path.readings.indices.all { index ->
                    val start = spans[index * 2]
                    val end = spans[index * 2 + 1]
                    start >= 0 && end <= input.length && end - start in 1..2 &&
                        (index == 0 || start >= spans[index * 2 - 1])
                }
            }
        } else emptyList()
        return Decoded(rows.firstOrNull().orEmpty(), paths, spans).also { cached = it }
    }

    fun paths(input: String) = decode(input).paths
    fun constraint(input: String) = decode(input).constraint

    fun segments(input: String, preferred: String): List<Segment> {
        val decoded = decode(input)
        val path = decoded.paths.firstOrNull { it.query.replace('\'', ' ') == preferred }
            ?: decoded.paths.firstOrNull() ?: return emptyList()
        return path.readings.mapIndexed { index, reading ->
            val start = decoded.spans[index * 2]
            val end = decoded.spans[index * 2 + 1]
            Segment(start, end, reading, reading.length, locks.containsKey(start), end - start < 2)
        }
    }

    companion object {
        fun encode(s: String) = DoubleLayout.xiaohe.encode(s)
        fun choices(keys: String) = DoubleLayout.xiaohe.choices(keys)
    }

    fun display(input: String, preferred: String, style: String): CharSequence {
        val out = android.text.SpannableStringBuilder()
        val segments = segments(input, preferred.replace('·',' '))
        var start = 0
        var index = 0
        while (start < input.length) {
            if (input[start] == '\'') { start++; continue }
            val end = if (start+1 < input.length && input[start+1] in 'a'..'z') start+2 else start+1
            val code = input.substring(start,end)
            val reading = segments.getOrNull(index++)?.reading ?: choices(code).firstOrNull()
            if (out.isNotEmpty()) out.append(" · ")
            val at = out.length
            out.append(when {
                reading == null || style == "keys" -> code
                style == "both" -> "$reading($code)"
                else -> reading
            })
            if (reading == null) out.setSpan(android.text.style.ForegroundColorSpan(0xffed5151.toInt()),at,out.length,33)
            if (reading == null || code.length == 1) out.setSpan(android.text.style.UnderlineSpan(),at,out.length,33)
            start = end
        }
        return out
    }

    var layout = DoubleLayout.xiaohe
        set(value) {
            if (field.order != value.order || field.natural != value.natural) clear()
            field = value
        }
    fun encode(s: String) = layout.encode(s)
    fun choices(keys: String) = layout.choices(keys)
}
