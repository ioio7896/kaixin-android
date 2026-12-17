package com.example.offlineime

import android.content.Context

/**
 * Longest-match Simplified-to-Traditional conversion.
 *
 * <p>The conversion data lives in the memory-mapped Rust dictionary, so this class is a thin native
 * entry point with no Java-side map or asset loading. A null native result means the engine is
 * unavailable; callers get the input text back unchanged rather than a second implementation.
 */
internal class HanConverter {
    companion object {
        @Volatile private var instance: HanConverter? = null

        @JvmStatic
        fun get(context: Context): HanConverter {
            val ready: HanConverter? = instance
            if (ready != null) return ready
            synchronized(HanConverter::class.java) {
                if (instance == null) instance = HanConverter()
                return requireNotNull(instance)
            }
        }
    }

    private constructor() {}

    fun toTraditional(text: String?): String? {
        if (text == null || text.isEmpty()) return text
        val nativeResult: String? = PinyinDictionary.convertHanNative(text, true)
        return nativeResult ?: text
    }

    /** Returns replacements in input order, with null for words that stay the same. */
    fun toTraditionalBatch(words: Array<String>): Array<String?> = convertBatch(words, true)

    /** Returns simplified replacements in input order, with null for words that stay the same. */
    fun toSimplifiedBatch(words: Array<String>): Array<String?> = convertBatch(words, false)

    private fun convertBatch(words: Array<String>, traditional: Boolean): Array<String?> {
        QueryWork.check()
        val converted: Array<String?>? = PinyinDictionary.convertHanBatchNative(words, traditional)
        QueryWork.check()
        if (converted != null && converted.size == words.size) return converted
        return arrayOfNulls<String>(words.size)
    }

    fun toSimplified(text: String?): String? {
        if (text == null || text.isEmpty()) return text
        val nativeResult: String? = PinyinDictionary.convertHanNative(text, false)
        return nativeResult ?: text
    }
}
