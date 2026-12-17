package com.example.offlineime

import android.content.Context
import com.example.offlineime.PinyinDictionary.Entry

/** No Java-side stroke index. The bundled Rust dictionary owns all lookup data. */
internal object StrokeInputDictionary {
    @JvmStatic fun get(@Suppress("UNUSED_PARAMETER") context: Context) = this

    @JvmStatic fun isConcreteStrokeSequence(value: String?) =
        !value.isNullOrEmpty() && value.all { it in '1'..'5' }

    @JvmStatic fun isValidStrokeSequence(value: String?) =
        !value.isNullOrEmpty() && value.all { it in '1'..'5' || it == '?' }

    fun suggest(context: Context, strokes: String?, limit: Int): List<Entry> {
        if (!isValidStrokeSequence(strokes)) return emptyList()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        return suggest(strokes, prefs.getString("output_script", "simplified") == "traditional", limit)
    }

    fun suggest(strokes: String?, traditional: Boolean, limit: Int): List<Entry> {
        if (strokes == null || !isValidStrokeSequence(strokes) || limit <= 0) return emptyList()
        return PinyinDictionary.suggestStrokeNative(strokes, traditional, limit).orEmpty()
    }

    fun suggestCharacters(context: Context, strokes: String?, limit: Int) =
        suggest(context, strokes, limit).map { it.word }
}
