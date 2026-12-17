package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode

/** Immutable snapshot so a query never mixes flags from two preference revisions. */
internal class DictionaryOptions private constructor(
    private val alpha: Int, private val nine: Int, private val singleMode: Int, val privacy: Boolean
) {
    val basicContext get() = alpha and EngineContract.FLAG_BASIC_CONTEXT != 0
    val doubleInitials get() = alpha and EngineContract.FLAG_DOUBLE_INITIALS != 0

    fun flags(mode: Mode, creating: Boolean, names: Boolean): Int {
        var flags = if (mode == Mode.NINE) nine else alpha
        if (mode == Mode.PINYIN && !creating) flags = flags or singleMode
        if (names) flags = flags or EngineContract.FLAG_NAMES
        if (creating) flags = flags or EngineContract.FLAG_CREATION
        return flags
    }

    companion object {
        private val fuzzyPairs = listOf("zh_z", "ch_c", "sh_s", "n_l", "h_f", "an_ang", "en_eng", "in_ing", "ian_iang")

        const val PREF_SINGLE_MODE = "full_pinyin_single_mode"
        const val EXACT = "exact"
        const val SMART = "smart"
        const val FREE = "free"

        fun read(singleMode: String? = EXACT, preference: (String, Boolean) -> Boolean): DictionaryOptions {
            var common = 0
            if (preference("full_pinyin", true)) common = common or EngineContract.FLAG_FULL
            if (preference("double_initials", true)) common = common or EngineContract.FLAG_DOUBLE_INITIALS
            if (preference("mixed_english", true)) common = common or EngineContract.FLAG_MIXED_ENGLISH
            if (preference("basic_context", true)) common = common or EngineContract.FLAG_BASIC_CONTEXT
            if (preference("fuzzy_pinyin", false)) {
                common = common or EngineContract.FLAG_FUZZY
                fuzzyPairs.forEachIndexed { index, pair ->
                    if (preference("fuzzy_$pair", false)) common = common or (1 shl (EngineContract.FUZZY_SHIFT + index))
                }
            }
            var alpha = common
            var nine = common
            if (preference("short_pinyin", true)) {
                alpha = alpha or EngineContract.FLAG_SHORT
                if (preference("nine_short_words", true)) nine = nine or EngineContract.FLAG_SHORT
            }
            if (preference("sentence_prediction", true)) alpha = alpha or EngineContract.FLAG_SENTENCE
            if (preference("nine_word_completion", false)) nine = nine or EngineContract.FLAG_NINE_COMPLETION
            if (preference("nine_sentence_prediction", false)) nine = nine or EngineContract.FLAG_SENTENCE
            val singleFlag = when (singleMode) {
                SMART -> EngineContract.FLAG_SINGLE_SMART
                FREE -> EngineContract.FLAG_SINGLE_FREE
                else -> 0
            }
            return DictionaryOptions(alpha, nine, singleFlag, preference("privacy_mode", false))
        }
    }
}
