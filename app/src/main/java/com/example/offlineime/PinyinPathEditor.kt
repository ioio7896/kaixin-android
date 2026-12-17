package com.example.offlineime

import java.util.Collections

/** Raw spans are offsets into the unmodified composition, including apostrophes. */
internal class PinyinPathEditor {
    fun interface Paths { fun find(input: String): List<List<String>> }

    class Segment @JvmOverloads constructor(
        @JvmField val start: Int, @JvmField val end: Int, @JvmField val reading: String,
        @JvmField val typedLetters: Int, @JvmField val locked: Boolean, @JvmField val prefix: Boolean = false
    )

    class Part @JvmOverloads constructor(
        @JvmField val start: Int, @JvmField val end: Int, @JvmField val text: String,
        @JvmField val locked: Boolean, @JvmField val prefix: Boolean = false
    ) {
        val kind get() = when {
            !locked -> '~'
            prefix -> '^'
            else -> '='
        }
    }

    class Query(@JvmField val raw: String, @JvmField val numeric: Boolean, parts: List<Part>) {
        @JvmField val parts: List<Part> = Collections.unmodifiableList(ArrayList(parts))
        @JvmField val key = buildString {
            for (part in parts) append(part.kind).append(part.text).append('|')
        }
        @JvmField val databaseInput = parts.joinToString("'") { part ->
            val spelling = if (part.prefix) raw.substring(part.start, part.end) else part.text
            if (numeric && part.locked && spelling.all { it in 'a'..'z' }) PinyinDictionary.toT9(spelling) else spelling
        }

        /** The native parser receives the original offsets, even for a selected abbreviation. */
        fun encoded() = buildString {
            for (part in parts) {
                if (isNotEmpty()) append(NativeEngine.UNIT)
                append(part.kind).append(part.start).append(',').append(part.end).append(',').append(part.text)
            }
        }
    }

    private class Lock(var start: Int, var end: Int, val selected: String, val order: Long) {
        var reading = selected
        val selectedLength = end - start
        val prefix = !isCompleteReading(selected)

        // Only the initially selected span stays fixed while a prefix grows.
        fun resize(keys: String, nine: Boolean): Boolean {
            reading = if (keys.length <= selectedLength) selected else {
                enteredReadings(keys, nine, selected).reduceOrNull { a, b -> a.commonPrefixWith(b) } ?: return false
            }
            end = start + keys.length
            return true
        }
    }

    private val locks = ArrayList<Lock>()
    private var preferLatest = false
    private var snapshot = ""
    private var numeric = false
    private var focused = -1
    private var revision = 0L

    fun revision() = revision
    fun hasLocks() = locks.isNotEmpty()
    fun focus() = focused
    fun focus(start: Int) { focused = start }

    fun sync(raw: String, nine: Boolean) {
        if (raw == snapshot && nine == numeric) return
        resetLocks()
        snapshot = raw
        numeric = nine
        revision++
    }

    private fun resetLocks() {
        locks.clear()
        preferLatest = false
        focused = -1
    }

    fun clear() {
        if (hasLocks() || snapshot.isNotEmpty()) revision++
        resetLocks()
        snapshot = ""
    }

    fun automatic() {
        if (hasLocks()) revision++
        resetLocks()
    }

    fun unlock(start: Int) {
        if (locks.removeAll { it.start == start }) revision++
        if (!hasLocks()) preferLatest = false
        focused = start
    }

    fun unlockForBackspace(cursor: Int): Boolean {
        val target = if (preferLatest) locks.maxByOrNull { it.order }
            else locks.firstOrNull { cursor > it.start && cursor <= it.start + it.selectedLength }
        if (target == null) return false
        unlock(target.start)
        return true
    }

    fun replace(raw: String, start: Int, end: Int, inserted: String, nine: Boolean) {
        sync(raw, nine)
        val delta = inserted.length - (end - start)
        val iterator = locks.iterator()
        while (iterator.hasNext()) {
            val lock = iterator.next()
            if (lock.prefix && start == end && start == lock.end && inserted.isNotEmpty() &&
                lock.resize(raw.substring(lock.start, lock.end) + inserted, nine)) continue
            when {
                lock.end <= start -> continue
                lock.start >= end -> {
                    lock.start += delta
                    lock.end += delta
                }
                nine && lock.prefix && start >= lock.start + lock.selectedLength &&
                    lock.resize(raw.substring(lock.start, start), true) -> continue
                else -> iterator.remove()
            }
        }
        if (inserted.isNotEmpty() || !hasLocks()) preferLatest = false
        snapshot = raw.replaceRange(start, end, inserted)
        focused = -1
        revision++
    }

    fun select(raw: String, nine: Boolean, start: Int, end: Int, reading: String): Boolean {
        sync(raw, nine)
        if (start < 0 || end > raw.length || start >= end || !isEnteredReading(reading)) return false
        val typed = raw.substring(start, end)
        val spelling = if (nine) PinyinDictionary.toT9(reading) else reading
        if (!spelling.startsWith(typed) && (nine || alternate(reading) != typed)) return false
        locks.removeAll { it.start < end && it.end > start }
        locks.add(Lock(start, end, reading, revision))
        locks.sortBy { it.start }
        preferLatest = true
        focused = start
        revision++
        return true
    }

    fun query(raw: String, nine: Boolean): Query {
        sync(raw, nine)
        val parts = ArrayList<Part>()
        var at = 0
        fun addRaw(end: Int) {
            while (at < end) {
                if (raw[at] == '\'') {
                    at++
                    continue
                }
                val separator = raw.indexOf('\'', at)
                val stop = if (separator < 0) end else minOf(end, separator)
                parts.add(Part(at, stop, raw.substring(at, stop), false))
                at = stop
            }
        }
        for (lock in locks) {
            addRaw(lock.start)
            parts.add(Part(lock.start, lock.end, lock.reading, true, lock.prefix))
            at = lock.end
        }
        addRaw(raw.length)
        return Query(raw, nine, parts)
    }

    fun segments(raw: String, nine: Boolean, provider: Paths): List<Segment> = buildList {
        for (part in query(raw, nine).parts) {
            if (part.locked) {
                add(Segment(part.start, part.end, part.text, part.end - part.start, true, part.prefix))
                continue
            }
            val aligned = provider.find(part.text).firstNotNullOfOrNull { align(part, nine, it) }
            if (aligned != null) addAll(aligned)
            else if (nine) enteredReadings(part.text, true, "").firstOrNull()?.let {
                add(Segment(part.start, part.end, it, part.text.length, false))
            }
        }
    }

    fun alternativeSegments(raw: String, nine: Boolean, focus: Segment?, provider: Paths): List<Segment> {
        if (focus == null) return emptyList()
        if (focus.locked) return listOf(focus)
        val choices = linkedMapOf((focus.end to focus.reading) to focus)
        val part = query(raw, nine).parts.firstOrNull { !it.locked && focus.start in it.start until it.end }
            ?: return listOf(focus)
        for (path in provider.find(part.text)) {
            val option = align(part, nine, path)?.firstOrNull { it.start == focus.start } ?: continue
            choices.putIfAbsent(option.end to option.reading, option)
        }
        // Supplement corpus paths without crossing the next explicit syllable boundary.
        for (end in focus.start + 1..minOf(part.end, focus.start + 6)) {
            val fragment = raw.substring(focus.start, end)
            for (reading in enteredReadings(fragment, nine, "")) {
                choices.getOrPut(end to reading) { Segment(focus.start, end, reading, fragment.length, false) }
            }
        }
        return choices.values.sortedWith(compareBy<Segment, String>(PinyinDisplayOrder.READINGS) { it.reading }
            .thenByDescending { it.end })
    }

    /** Try a full spelling before abbreviations. Memoise failed boundaries for ambiguous paths. */
    private fun align(part: Part, nine: Boolean, tokens: List<String>): List<Segment>? {
        val raw = part.text
        val result = ArrayList<Segment>()
        val visited = HashSet<Long>()
        fun match(at: Int, index: Int): Boolean {
            if (at == raw.length) return true
            if (index >= tokens.size || !visited.add((index.toLong() shl 32) or at.toLong())) return false
            val reading = tokens[index]
            if (!isEnteredReading(reading)) return false
            val spelling = if (nine) PinyinDictionary.toT9(reading) else reading
            fun take(length: Int): Boolean {
                val start = part.start + at
                result.add(Segment(start, start + length, reading, length, false))
                if (match(at + length, index + 1)) return true
                result.removeAt(result.lastIndex)
                return false
            }
            if ((raw.startsWith(spelling, at) || !nine && raw.startsWith(alternate(reading), at)) &&
                take(spelling.length)) return true
            val remaining = raw.length - at
            if (remaining < spelling.length && spelling.regionMatches(0, raw, at, remaining) && take(remaining)) return true
            if (raw[at] == spelling.first() && take(1)) return true
            return (reading.startsWith("zh") || reading.startsWith("ch") || reading.startsWith("sh")) &&
                raw.regionMatches(at, spelling, 0, 2) && take(2)
        }
        return if (match(0, 0)) result else null
    }

    companion object {
        private val syllables = NativeEngine.standard().toHashSet()
        private val entered = buildIndex()

        private fun buildIndex(): Map<String, List<String>> {
            val buckets = HashMap<String, MutableSet<String>>()
            for (syllable in syllables) {
                val digits = PinyinDictionary.toT9(syllable)
                for (length in 1..syllable.length) {
                    val prefix = syllable.take(length)
                    buckets.getOrPut("n:" + digits.take(length)) { hashSetOf() }.add(prefix)
                    buckets.getOrPut("p:$prefix") { hashSetOf() }.add(prefix)
                }
                val other = alternate(syllable)
                if (other != syllable) buckets.getOrPut("p:$other") { hashSetOf() }.add(syllable)
            }
            val order = compareBy<String> { !isCompleteReading(it) }.thenBy { it }
            return buckets.mapValues { it.value.sortedWith(order) }
        }

        private fun alternate(reading: String) = when (reading) {
            "lve" -> "lue"
            "nve" -> "nue"
            else -> reading
        }

        @JvmStatic fun isCompleteReading(reading: String?) = when (reading) {
            "lue" -> "lve"
            "nue" -> "nve"
            else -> reading
        } in syllables

        @JvmStatic fun isEnteredReading(reading: String?) = "p:$reading" in entered

        @JvmStatic fun enteredReadings(raw: String, numeric: Boolean, selectedPrefix: String): List<String> {
            val values = entered[(if (numeric) "n:" else "p:") + raw] ?: return emptyList()
            return values.filter { it.startsWith(selectedPrefix) }
        }
    }
}
