package com.example.offlineime

/** Keep selected segments local until the user confirms the assembled word. */
internal class WordCreationSession {
    class Part(@JvmField val word: String, @JvmField val reading: String, @JvmField val raw: String)

    @JvmField val parts = ArrayList<Part>()
    class Lock(@JvmField val start: Int, @JvmField val end: Int, @JvmField val reading: String)
    @JvmField val remainingLocks = ArrayList<Lock>()
    @JvmField var active = false
    @JvmField var saving = false
    @JvmField var editing = -1
    @JvmField var remaining = ""
    @JvmField var strokePrefix = ""
    @JvmField var revision = 0L

    fun start() {
        clear()
        active = true
    }

    fun clear() {
        active = false
        saving = false
        parts.clear()
        remainingLocks.clear()
        editing = -1
        remaining = ""
        strokePrefix = ""
        revision++
    }

    fun add(word: String, pronunciation: String, raw: String): Boolean {
        val reading = try {
            CustomWordStore.reading(pronunciation, word)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val part = Part(word, reading, raw)
        if (editing >= 0) {
            parts[editing] = part
            editing = -1
        } else parts.add(part)
        strokePrefix = ""
        revision++
        return true
    }

    fun word() = parts.joinToString("") { it.word }
    fun reading() = parts.joinToString("'") { it.reading }

    fun label(input: String) = when {
        saving -> "造词 · 正在保存…"
        editing >= 0 -> "造词 · 正在修改「${parts[editing].word}」 · 点击查看"
        parts.isEmpty() -> "造词 · 输入拼音后逐字选择 · 点击查看"
        input.isEmpty() -> "造词 · ${word()} · 完成 ›"
        else -> "造词 · ${word()} · 继续选字 ›"
    }
}
