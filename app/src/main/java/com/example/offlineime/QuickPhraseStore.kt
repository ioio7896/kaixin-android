package com.example.offlineime

import android.content.Context
import android.util.Log
import java.util.ArrayList
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** User-authored phrases, stored separately from expiring clipboard history. */
internal class QuickPhraseStore {
    companion object {
        private const val TAG: String = "OfflineImeQuickPhrases"
        private const val PREFS: String = "quick_phrases"
        private const val KEY_ALIAS: String = "offline_ime_quick_phrases"
        private const val MAX_PHRASES: Int = 100
        private const val MAX_LENGTH: Int = 1000
    }

    private val context: Context

    class Entry(@JvmField val id: String, @JvmField val text: String)

    constructor(context: Context) {
        this.context = context.applicationContext
    }

    @Synchronized
    fun list(): List<Entry> {
        val entries: ArrayList<Entry> = ArrayList()
        val raw: String = SecureLocalStore.read(context, PREFS, KEY_ALIAS)
        if (raw.isEmpty()) {
            SecureLocalStore.markReadable(PREFS)
            return entries
        }
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val value: JSONObject = array.getJSONObject(i)
                val id: String = value.getString("id")
                val text: String = value.getString("text")
                if (id.isEmpty() || text.trim().isEmpty())
                    throw IllegalStateException("invalid phrase")
                entries.add(Entry(id, text))
            }
        } catch (error: Exception) {
            SecureLocalStore.markUnreadable(PREFS)
            Log.e(TAG, "phrase parse failed: " + error.javaClass.simpleName)
            throw IllegalStateException("快捷短语读取失败，原数据已保留；请重新打开页面重试")
        }
        SecureLocalStore.markReadable(PREFS)
        return entries
    }

    @Synchronized
    fun find(id: String): Entry? {
        for (entry in list()) if (entry.id == id) return entry
        return null
    }

    @Synchronized
    fun save(id: String?, input: String?): Boolean {
        val text: String = (if (input == null) "" else input.trim())
        if (text.isEmpty()) throw IllegalArgumentException("短语不能为空")
        if (text.length > MAX_LENGTH) throw IllegalArgumentException("短语最多 1000 字符")
        val entries = list().toMutableList()
        var position: Int = -1
        for (i in 0 until entries.size) {
            val entry: Entry = entries[i]
            if (entry.id == id) position = i
            else if (entry.text == text) throw IllegalArgumentException("这条短语已经存在")
        }
        if (id != null && position < 0) throw IllegalArgumentException("短语已被删除")
        if (position < 0 && entries.size >= MAX_PHRASES)
            throw IllegalArgumentException("最多保存 100 条快捷短语")
        val updated =
            Entry((if (position < 0) UUID.randomUUID().toString() else requireNotNull(id)), text)
        if (position < 0) entries.add(0, updated) else entries.set(position, updated)
        return write(entries)
    }

    @Synchronized
    fun remove(id: String): Boolean {
        val entries = list().toMutableList()
        if (!entries.removeIf({ entry -> (entry.id == id) })) return false
        return write(entries)
    }

    private fun write(entries: List<Entry>): Boolean {
        val array = JSONArray()
        try {
            for (entry in entries) {
                val value = JSONObject()
                value.put("id", entry.id)
                value.put("text", entry.text)
                array.put(value)
            }
        } catch (error: Exception) {
            Log.e(TAG, "phrase encode failed: " + error.javaClass.simpleName)
            return false
        }
        return SecureLocalStore.write(context, PREFS, KEY_ALIAS, array.toString())
    }
}
