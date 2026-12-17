package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import java.util.ArrayList
import java.util.Collections
import java.util.Locale

/** Centralizes offline voice dictation preferences and in-memory hotword preparation. */
internal object VoiceSettings {
    const val PREF_PAUSE_SENSITIVITY: String = "voice_pause_sensitivity"
    const val PREF_AUTO_PUNCTUATION: String = "voice_auto_punctuation"
    const val PREF_SPOKEN_PUNCTUATION: String = "voice_spoken_punctuation"
    const val PREF_ITN_NUMBERS: String = "voice_itn_numbers"
    const val PREF_COMMIT_MODE: String = "voice_commit_mode"
    const val PREF_SILENCE_TIMEOUT: String = "voice_silence_timeout"
    const val PREF_CUSTOM_HOTWORDS: String = "voice_custom_hotwords"
    @JvmField
    val KEYS: Array<String> =
        arrayOf<String>(
            PREF_PAUSE_SENSITIVITY,
            PREF_AUTO_PUNCTUATION,
            PREF_SPOKEN_PUNCTUATION,
            PREF_ITN_NUMBERS,
            PREF_COMMIT_MODE,
            PREF_SILENCE_TIMEOUT,
            PREF_CUSTOM_HOTWORDS,
        )
    private const val MAX_HOTWORDS: Int = 200

    @JvmStatic
    fun pauseSeconds(prefs: SharedPreferences): Float {
        val mode = prefs.getString(PREF_PAUSE_SENSITIVITY, "standard").orEmpty()
        if ("fast" == mode) return 0.8f
        if ("slow" == mode) return 2.2f
        return 1.4f
    }

    @JvmStatic
    fun autoPunctuation(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_AUTO_PUNCTUATION, true)

    @JvmStatic
    fun spokenPunctuation(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_SPOKEN_PUNCTUATION, false)

    @JvmStatic
    fun smartNumbers(prefs: SharedPreferences): Boolean = prefs.getBoolean(PREF_ITN_NUMBERS, true)

    @JvmStatic
    fun segmentCommitMode(prefs: SharedPreferences): Boolean =
        ("segment" == prefs.getString(PREF_COMMIT_MODE, "confirm"))

    @JvmStatic
    fun silenceTimeoutSeconds(prefs: SharedPreferences): Int {
        val raw = prefs.getString(PREF_SILENCE_TIMEOUT, "10").orEmpty()
        if ("0" == raw) return 0
        if ("6" == raw) return 6
        return 10
    }

    @JvmStatic
    fun useCustomHotwords(prefs: SharedPreferences): Boolean =
        !prefs.getBoolean("privacy_mode", false) && prefs.getBoolean(PREF_CUSTOM_HOTWORDS, true)

    @JvmStatic
    fun loadConfig(
        context: Context,
        prefs: SharedPreferences,
        forceConfirmMode: Boolean,
    ): VoiceInputController.Config {
        val hotwords: String = (if (useCustomHotwords(prefs)) buildHotwordsText(context) else "")
        return VoiceInputController.Config(
            pauseSeconds(prefs),
            autoPunctuation(prefs),
            spokenPunctuation(prefs),
            smartNumbers(prefs),
            silenceTimeoutSeconds(prefs),
            !forceConfirmMode && segmentCommitMode(prefs),
            hotwords,
            1.5f,
        )
    }

    /** Formats custom user words as in-memory sherpa-ncnn hotword lines; never written to disk. */
    @JvmStatic
    fun buildHotwordsText(context: Context): String {
        var map: Map<String, CustomWordStore.Word>?
        try {
            map = CustomWordStore.load(context)
        } catch (ignored: RuntimeException) {
            return ""
        }
        if (map.isEmpty()) return ""
        val words: List<CustomWordStore.Word> = ArrayList(map.values)
        Collections.sort(
            words,
            compareWords@{ a, b ->
                if (a.pinned != b.pinned) return@compareWords (if (a.pinned) -1 else 1)
                return@compareWords java.lang.Long.compare(b.createdAt, a.createdAt)
            },
        )
        val out = StringBuilder()
        var count: Int = 0
        for (entry in words) {
            if (count >= MAX_HOTWORDS) break
            val formatted: String? =
                formatHotwordLine(entry.text, (if (entry.pinned) 2.0f else 1.5f))
            if (formatted == null) continue
            if (out.length > 0) out.append('\n')
            out.append(formatted)
            count++
        }
        return out.toString()
    }

    private fun formatHotwordLine(word: String?, score: Float): String? {
        if (word == null) return null
        val trimmed: String = word.trim()
        val len: Int = trimmed.length
        if (len < 2 || len > 12) return null
        val line = StringBuilder(len * 2 + 8)
        for (i in 0 until len) {
            val ch: Char = trimmed[i]
            if (ch >= '\u4e00' && ch <= '\u9fff') {
                if (line.length > 0) line.append(' ')
                line.append(ch)
            } else if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')) {
                if (line.length > 0) line.append(' ')
                line.append(Character.toUpperCase(ch))
            } else {
                return null
            }
        }
        if (line.length == 0) return null
        line.append(String.format(Locale.US, " :%.1f", score))
        return line.toString()
    }
}
