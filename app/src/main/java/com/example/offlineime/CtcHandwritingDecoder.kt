package com.example.offlineime

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayList
import java.util.LinkedHashSet

/**
 * Bounded CTC prefix beam search. Blank separates repeated characters such as 人人. The beam search
 * itself runs in the zero-allocation Rust decoder; Java only unpacks its result. When the native
 * library cannot be used the recogniser yields no candidates instead of falling back to a second
 * implementation.
 */
internal object CtcHandwritingDecoder {
    const val CHOICES: Int = 7
    const val MAX_CHARACTERS: Int = 12

    class Result(@JvmField val candidates: List<String>, @JvmField val confidence: Float)

    @JvmStatic
    fun decode(
        ids: IntArray,
        probabilities: FloatArray,
        steps: Int,
        labels: Array<String>,
        single: Boolean,
    ): Result {
        if (Thread.currentThread().isInterrupted()) return Result(emptyList(), 0f)
        val nativeResult: Result? = decodeNative(ids, probabilities, steps, labels, single)
        return (if (nativeResult == null) Result(emptyList(), 0f) else nativeResult)
    }

    private fun decodeNative(
        ids: IntArray,
        probabilities: FloatArray,
        steps: Int,
        labels: Array<String>,
        single: Boolean,
    ): Result? {
        var encoded: ByteArray?
        try {
            encoded = NativeEngine.decodeCtc(ids, probabilities, steps, single)
        } catch (ignored: LinkageError) {
            return null
        }
        if (encoded == null || encoded.size < 16) return null
        val buf: ByteBuffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN)
        var confidence: Float = buf.getFloat()
        val greedyCount: Int = buf.getInt()
        val lastEmitted: Int = buf.getInt()
        val seqCount: Int = buf.getInt()
        val texts: LinkedHashSet<String> = LinkedHashSet()
        val value = StringBuilder()
        for (s in 0 until seqCount) {
            if (!buf.hasRemaining()) break
            val len: Int = (buf.get().toInt() and 0xff)
            if (buf.remaining() < len * 4) break
            value.setLength(0)
            var valid: Boolean = true
            for (k in 0 until len) {
                val id: Int = buf.getInt()
                if (id <= 0 || id >= labels.size) {
                    valid = false
                    continue
                }
                value.append(labels[id])
            }
            if (!valid) continue
            val text: String = value.toString().trim()
            val count: Int = text.codePointCount(0, text.length)
            if (count == 0 || count > MAX_CHARACTERS || (single && count != 1)) continue
            texts.add(text)
            if (texts.size >= 12) break
        }
        if (
            single &&
                (greedyCount != 1 ||
                    lastEmitted >= labels.size ||
                    lastEmitted < 1 ||
                    texts.isEmpty() ||
                    !(texts.iterator().next() == labels[lastEmitted]))
        )
            confidence = 0f
        return Result(ArrayList(texts), confidence)
    }

    @JvmStatic
    fun isAllowedLabel(label: String?): Boolean {
        if (label == null || label.isEmpty()) return false
        var i: Int = 0
        while (i < label.length) {
            val cp: Int = label.codePointAt(i)
            i += Character.charCount(cp)
            if (
                !(Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN ||
                    Character.isLetterOrDigit(cp) ||
                    cp <= Char.MAX_VALUE.code && cp.toChar() in "，。！？、；：,.!?-· ")
            ) {
                return false
            }
        }
        return true
    }
}
