package com.example.offlineime

import android.icu.text.BreakIterator
import java.util.Locale

/** Small, dependency-free Unicode grapheme helper for safe backspace behavior. */
internal object GraphemeUtils {
    @JvmStatic
    fun previousClusterStart(text: CharSequence?, end: Int): Int {
        if (text == null || end <= 0) return 0
        val iterator: BreakIterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text.toString())
        val result: Int = iterator.preceding(Math.min(end, text.length))
        return (if (result == BreakIterator.DONE) 0 else result)
    }

    @JvmStatic
    fun move(text: CharSequence?, from: Int, steps: Int): Int {
        val value: String = (if (text == null) "" else text.toString())
        var position: Int = Math.max(0, Math.min(value.length, from))
        val iterator: BreakIterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(value)
        for (i in 0 until Math.min(32, Math.abs(steps))) {
            val next: Int =
                (if (steps < 0) iterator.preceding(position) else iterator.following(position))
            if (next == BreakIterator.DONE) return (if (steps < 0) 0 else value.length)
            position = next
        }
        return position
    }

    @JvmStatic
    fun previousWordStart(text: CharSequence?): Int {
        if (text == null || text.length == 0) return 0
        val value: String = text.toString()
        val end: Int = value.length
        var at: Int = end
        while (at > 0 && Character.isWhitespace(value.codePointBefore(at))) at =
            previousClusterStart(value, at)
        val lowerBound: Int = move(value, end, -16)
        if (at == 0) return lowerBound
        val words: BreakIterator = BreakIterator.getWordInstance(Locale.CHINESE)
        words.setText(value)
        val start: Int = words.preceding(at)
        return Math.max(lowerBound, (if (start == BreakIterator.DONE) 0 else start))
    }
}
