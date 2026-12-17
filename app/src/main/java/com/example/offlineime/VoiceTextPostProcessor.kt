package com.example.offlineime
/**
 * Offline Chinese ASR post-processor: spoken punctuation, clause/sentence punctuation, and inverse
 * text normalization. All text handling lives in the Rust engine; this class only marshals
 * arguments across the JNI boundary.
 */
internal object VoiceTextPostProcessor {
    @JvmStatic
    fun insertClauseCommas(raw: String?, pauseOffsets: List<Int?>?, autoPunct: Boolean): String {
        if (
            !autoPunct ||
                raw == null ||
                raw.isEmpty() ||
                pauseOffsets == null ||
                pauseOffsets.isEmpty()
        ) {
            return (raw ?: "")
        }
        val offsets = IntArray(pauseOffsets.size) { pauseOffsets[it] ?: -1 }
        val result: String? = NativeEngine.voiceInsertCommas(raw, offsets, autoPunct)
        return result ?: raw
    }

    @JvmStatic
    fun process(text: String?, spokenPunctuation: Boolean, smartNumbers: Boolean): String {
        if (text == null || text.isEmpty()) return ""
        val result: String? = NativeEngine.voiceProcess(text, spokenPunctuation, smartNumbers)
        return result ?: text
    }

    @JvmStatic
    fun finishSentence(text: StringBuilder?, autoPunctuation: Boolean) {
        if (!autoPunctuation || text == null || text.length == 0) return
        val result: String? = NativeEngine.voiceFinishSentence(text.toString(), autoPunctuation)
        if (result == null) return
        text.setLength(0)
        text.append(result)
    }

    @JvmStatic
    fun normalizeNumbers(input: String?): String {
        if (input == null || input.length < 2) return (input ?: "")
        val result: String? = NativeEngine.voiceNormalizeNumbers(input)
        return result ?: input
    }
}
