package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import java.util.Locale
import java.util.function.Supplier
import com.example.offlineime.PinyinDictionary.Entry

internal class LookupResult(@JvmField val entries: List<Entry>, @JvmField val mayHaveMore: Boolean)

/** Snapshot of the editor input taken before dispatch to the candidate workers. */
internal class CandidateLookup(
    @JvmField val mode: Mode,
    @JvmField val raw: String,
    @JvmField val constraint: String,
    @JvmField val previous2: String,
    @JvmField val previous: String,
    @JvmField val flags: Int,
    @JvmField val creating: Boolean,
    @JvmField val unavailable: Boolean,
    @JvmField val nativeTraditional: Boolean,
    @JvmField val touches: IntArray?,
    val doubleSearch: DoubleSearch? = null
) {
    /** Fetch the current block list after the native call in case it changed during a query. */
    fun search(dictionary: PinyinDictionary, creationStrokes: String, limit: Int, traditional: Boolean,
               blockedWords: Supplier<Set<String>>): LookupResult {
        if ((unavailable && doubleSearch == null) || mode == Mode.SYMBOLS) return LookupResult(emptyList(), false)
        val primary = if (unavailable) LookupResult(emptyList(), false) else if (mode == Mode.STROKE) {
            LookupResult(StrokeInputDictionary.suggest(raw, traditional, limit), false)
        } else {
            dictionary.lookup(mode, raw, constraint, previous2, previous, flags, limit, touches,
                if (creating) creationStrokes else "")
        }
        val result = doubleSearch?.augment(raw, primary, limit) { alternative ->
            dictionary.lookup(mode, raw, alternative, previous2, previous, flags, minOf(12,limit), null, "")
        } ?: primary
        val visible = CandidatePresentation.visible(result.entries, blockedWords.get(), !creating && mode == Mode.NINE)
        return if (visible === result.entries) result else LookupResult(visible, result.mayHaveMore)
    }

    fun plan(preview: Boolean, page: Boolean, upgrading: Boolean): Plan {
        val full = when {
            preview -> 72
            page || mode == Mode.STROKE -> 256
            creating -> 512
            singleSyllable() -> 1024
            else -> 256
        }
        val first = if (creating || upgrading) full else minOf(24, full)
        // English and stroke searches already rank the entire result before truncation.
        return Plan(first, full, mode == Mode.ENGLISH || mode == Mode.STROKE, preview)
    }

    private fun singleSyllable(): Boolean {
        if (mode != Mode.PINYIN || raw.isEmpty()) return false
        if (constraint.isEmpty()) return PinyinPathEditor.isCompleteReading(raw.lowercase(Locale.ROOT))
        return NativeEngine.UNIT !in constraint && (constraint.startsWith('=') || constraint.startsWith('|'))
    }

    class Plan(val first: Int, val full: Int, val rankOnce: Boolean, val preview: Boolean) {
        val initialLimit get() = if (rankOnce) full else first
        fun needsMore(count: Int, truncated: Boolean) =
            full > first && (if (rankOnce) count > first else truncated)
        fun delay(hasVisibleEntries: Boolean) = if (preview && hasVisibleEntries) 100L else 0L
    }
}
