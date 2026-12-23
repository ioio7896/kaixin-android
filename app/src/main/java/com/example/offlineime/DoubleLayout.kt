package com.example.offlineime

/** Second-key permutation. The native codec retains ownership of all syllables and spans. */
internal class DoubleLayout(val order: String, val natural: Boolean = false) {
    init { require(order.toSet() == alphabet.toSet() && order.length == 26) }

    fun translate(input: String, reverse: Boolean = false): String {
        if (order == alphabet) return input
        val from = if (reverse) order else alphabet
        val to = if (reverse) alphabet else order
        val out = StringBuilder(input)
        var first = -1
        for ((i, c) in input.withIndex()) {
            if (c == '\'') first = -1
            else if (first < 0) first = i
            else {
                if (!(natural && input[first] in "aeo") && c in 'a'..'z') out[i] = to[from.indexOf(c)]
                first = -1
            }
        }
        return out.toString()
    }

    fun encode(s: String) = translate(NativeEngine.encodeShuangpin(s).orEmpty())
    fun choices(keys: String) = NativeEngine.shuangpinChoices(translate(keys,true)).orEmpty().asList()

    private val hints by lazy {
        val map = mutableMapOf<String, MutableSet<String>>()
        fun add(key: String, value: String) { map.getOrPut(key) { linkedSetOf() }.add(value.replace('v','ü')) }
        for (c in "uiv") add(c.toString(), choices(c.toString()).first())
        for (s in NativeEngine.standard()) {
            val code = encode(s)
            if (code.length != 2) continue
            val zero = s.first() in "aeo"
            val ending = if (zero) s else s.drop(if (s.take(2) in listOf("zh","sh","ch")) 2 else 1)
            add(code, ending)
            if (!zero) add(code.last().toString(), ending)
        }
        map.mapValues { it.value.joinToString("/") }
    }

    fun hint(key: String) = hints[key].orEmpty()

    companion object {
        const val alphabet = "abcdefghijklmnopqrstuvwxyz"
        val xiaohe = DoubleLayout(alphabet)
        val ziran = DoubleLayout(run {
            val keys = "qwertyuiopasdfghjklzxcvbnm"
            val targets = "qzertpuioxaslfghjydbwkvncm"
            alphabet.map { targets[keys.indexOf(it)] }.joinToString("")
        }, true)
        fun from(p: android.content.SharedPreferences) = when (p.getString("sp_layout","xiaohe")) {
            "natural" -> ziran
            "custom" -> runCatching { DoubleLayout(p.getString("sp_keys",alphabet)!!) }.getOrDefault(xiaohe)
            else -> xiaohe
        }
    }
}
