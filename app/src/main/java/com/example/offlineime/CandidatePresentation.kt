package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import com.example.offlineime.PinyinDictionary.Entry
import java.util.Locale
import java.util.function.UnaryOperator

/** Keep display transforms separate from native ranking and learning identities. */
internal object CandidatePresentation {
    @JvmStatic
    fun blocked(entry: Entry, words: Set<String>) = words.isNotEmpty() &&
        (entry.originalWord in words || (entry.originalWord != entry.word && entry.word in words))

    @JvmStatic
    fun containsHan(text: String?): Boolean {
        if (text == null) return false
        var offset = 0
        while (offset < text.length) {
            val code = text.codePointAt(offset)
            if (Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN) return true
            offset += Character.charCount(code)
        }
        return false
    }

    @JvmStatic
    fun predictions(entries: List<Entry>?, words: Set<String>) =
        entries.orEmpty().filter { containsHan(it.word) && !blocked(it, words) }

    // A nine-key alias with no pronunciation may expand to arbitrary saved text.
    // Return the original list on the common path, without mutating shared or empty lists.
    fun visible(entries: List<Entry>, words: Set<String>, nine: Boolean): List<Entry> {
        if (words.isEmpty() && !nine) return entries
        var filtered: ArrayList<Entry>? = null
        entries.forEachIndexed { index, entry ->
            if (blocked(entry, words) || (nine && entry.pronunciation.isNotEmpty() && !containsHan(entry.word))) {
                if (filtered == null) filtered = ArrayList(entries.subList(0, index))
            } else filtered?.add(entry)
        }
        return filtered ?: entries
    }

    @JvmStatic
    fun display(mode: Mode, entries: List<Entry>, raw: String?, traditional: Boolean,
                convert: UnaryOperator<Array<String>>): List<Entry> {
        val cased = if (mode == Mode.ENGLISH) englishCase(entries, raw.orEmpty()) else entries
        val mixed = mode == Mode.PINYIN && raw?.firstOrNull()?.isUpperCase() == true
        if (!traditional && !mixed) return cased
        val replacements = if (traditional) {
            val words = ArrayList<String>()
            for (entry in cased) {
                QueryWork.check()
                if (containsHan(entry.word)) words.add(entry.word)
            }
            if (words.isEmpty()) null else convert.apply(words.toTypedArray())
        } else null
        if (replacements == null && !mixed) return cased
        var index = 0
        return cased.map { entry ->
            QueryWork.check()
            val word = entry.word
            val display = when {
                replacements != null && containsHan(word) -> replacements.getOrNull(index++) ?: word
                mixed && word.isAsciiWord() -> word.substring(0, 1).uppercase(Locale.ROOT) + word.substring(1)
                else -> word
            }
            entry.withDisplayWord(display)
        }
    }

    private fun Char.asciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private fun String.isAsciiWord() = isNotEmpty() && first().asciiLetter() &&
        all { it.asciiLetter() || it == '\'' || it == '.' || it == '-' }

    private fun englishCase(entries: List<Entry>, raw: String): List<Entry> {
        if (entries.isEmpty() || raw.isEmpty()) return entries
        val letters = raw.filter { it.asciiLetter() }
        if (letters.isEmpty()) return entries
        val caps = letters.length > 1 && letters.all { it.isUpperCase() }
        val title = letters.first().isUpperCase() && letters.drop(1).all { it.isLowerCase() }
        return entries.map { entry ->
            val word = entry.word
            entry.withDisplayWord(when {
                caps -> word.uppercase(Locale.ROOT)
                title && word.isNotEmpty() ->
                    word.substring(0, 1).uppercase(Locale.ROOT) + word.substring(1).lowercase(Locale.ROOT)
                else -> word.lowercase(Locale.ROOT)
            })
        }
    }
}
