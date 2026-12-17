package com.example.offlineime

import com.example.offlineime.PinyinDictionary.Entry
import java.util.Collections

internal object CandidatePaging {
    @JvmStatic fun pageSize(requested: Int) = requested.coerceIn(1, 15)

    @JvmStatic fun pageCount(count: Int, size: Int) =
        1 + (count.coerceAtLeast(1) - 1) / pageSize(size)

    // Use fresh entries, including their learning metadata. A removed choice,
    // a new pin or a more complete match ends the stable prefix.
    @JvmStatic
    fun stabilize(previous: List<Entry>, incoming: List<Entry>, requested: Int): List<Entry> {
        val count = minOf(pageSize(requested), previous.size, incoming.size)
        if (count == 0 || previous[0].inputVersion != incoming[0].inputVersion) return incoming
        var reordered: ArrayList<Entry>? = null
        for (i in 0 until count) {
            val current = reordered ?: incoming
            val old = previous[i]
            if (old.sameChoice(current[i])) continue
            var j = i
            while (j < current.size && !old.sameChoice(current[j])) {
                val ahead = current[j]
                if (ahead.pinned || ahead.consumedLength > old.consumedLength) break
                j++
            }
            if (j == current.size || !old.sameChoice(current[j])) break
            if (reordered == null) reordered = ArrayList(incoming)
            reordered.add(i, reordered.removeAt(j))
        }
        return if (reordered == null) incoming else Collections.unmodifiableList(reordered)
    }

    private fun Entry.sameChoice(other: Entry) =
        consumedLength == other.consumedLength && emojiSuggestion == other.emojiSuggestion &&
            word == other.word && originalWord == other.originalWord && pronunciation == other.pronunciation
}
