package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences

internal enum class UserStore(val prefs: String, val key: String, private val revisionKey: String) {
    WORDS(PinyinDictionary.WORDS_PREFS, PinyinDictionary.WORDS_KEY, "user_words_revision"),
    CONTEXT(PinyinDictionary.CONTEXT_PREFS, PinyinDictionary.CONTEXT_KEY, "context_revision");

    fun revision(settings: SharedPreferences) = settings.getLong(revisionKey, 0)

    fun invalidate(context: Context) {
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val next = maxOf(System.currentTimeMillis(), revision(settings) + 1)
        settings.edit().putLong(revisionKey, next).apply()
    }

    fun read(context: Context): ByteArray? {
        val result = SecureLocalStore.readBytesResult(context, prefs, key)
        if (!result.succeeded()) {
            SecureLocalStore.markUnreadable(prefs)
            return null
        }
        SecureLocalStore.markReadable(prefs)
        return result.value
    }
}

/** Settings edits and the final snapshot revision checks share this monitor. */
internal object ManagedWords {
    private fun read(context: Context) = UserStore.WORDS.read(context)
        ?: error("本地数据读取失败，原数据已保留。请重新打开页面重试")

    fun list(context: Context): List<Array<String>> {
        val raw = read(context)
        if (raw.isEmpty()) return emptyList()
        val rows = NativeEngine.wordStoreRows(raw) ?: error("本地词库格式无效，原数据已保留")
        return rows.mapNotNull { line ->
            val row = line.split('\t')
            val flags = row.getOrNull(5)?.toIntOrNull() ?: error("本地词库格式无效，原数据已保留")
            if (flags and EngineContract.WORD_PENDING != 0) null // Unconfirmed words stay in storage.
            else arrayOf(row[1], row[2].replace(' ', '\''), if (flags and EngineContract.WORD_PINNED != 0) "固定" else "学习")
        }.sortedWith(compareBy({ it[0] }, { it[1] }))
    }

    @Synchronized
    fun edit(context: Context, word: String, replacement: String?): Boolean {
        val store = UserStore.WORDS
        val text = NativeEngine.editWordStore(read(context), word, replacement) ?: return false
        if (!SecureLocalStore.write(context, store.prefs, store.key, text)) return false
        store.invalidate(context)
        return true
    }

    @Synchronized
    fun clear(context: Context, store: UserStore): Boolean {
        if (!SecureLocalStore.clear(context, store.prefs, store.key)) return false
        store.invalidate(context)
        return true
    }
}
