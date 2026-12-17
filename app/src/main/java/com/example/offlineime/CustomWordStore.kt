package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import java.util.ArrayList
import java.util.Collections
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.ExecutorService
import org.json.JSONArray
import org.json.JSONObject

/** Explicit user words are independent of automatic learning and device input codes. */
internal object CustomWordStore {
    @JvmField val IO: ExecutorService = PersonalDataIO.EXECUTOR
    private const val PREFS: String = "custom_words_v1"
    private const val KEY: String = "offline_ime_custom_words"
    private val LOCK: Any = Any()
    private var cachedRevision: Long = Long.MIN_VALUE
    private var cache: Map<String, Word> = emptyMap()

    class Word(
        @JvmField val text: String,
        readings: List<String>,
        aliases: List<String>,
        @JvmField val category: String,
        @JvmField val pinned: Boolean,
        @JvmField val createdAt: Long,
    ) {
        // Keep validated values independent of the editable lists passed by the manager.
        @JvmField val readings: List<String> = Collections.unmodifiableList(ArrayList(readings))
        @JvmField val aliases: List<String> = Collections.unmodifiableList(ArrayList(aliases))

        fun json(): JSONObject {
            return JSONObject()
                .put("word", text)
                .put("readings", JSONArray(readings))
                .put("aliases", JSONArray(aliases))
                .put("category", category)
                .put("pinned", pinned)
                .put("createdAt", createdAt)
        }
    }

    class Change(
        @JvmField val word: String,
        @JvmField val before: Word?,
        @JvmField val after: Word?,
        error: String?,
    ) {
        @JvmField val error = error ?: "词库操作失败，请重试"
        @JvmField var renamedFrom = ""
        @JvmField var renamedBefore: Word? = null

        fun succeeded(): Boolean = error.isEmpty()
    }

    @JvmStatic
    fun revision(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("revision", 0)

    @JvmStatic
    fun load(context: Context): Map<String, Word> {
        synchronized(LOCK) {
            val revision: Long =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("revision", 0)
            if (cachedRevision == revision) return cache
            val stored: SecureLocalStore.ReadResult =
                SecureLocalStore.readResult(context, PREFS, KEY)
            if (!stored.succeeded()) throw IllegalStateException("自定义词库解密失败，原数据已保留")
            val result: MutableMap<String, Word> = LinkedHashMap()
            if (stored.status == SecureLocalStore.ReadStatus.READY) {
                try {
                    val root = JSONObject(stored.value)
                    if (root.getInt("version") != 1)
                        throw IllegalArgumentException("unsupported version")
                    val words: JSONArray = root.getJSONArray("words")
                    for (i in 0 until words.length()) {
                        val word: Word = decode(words.getJSONObject(i))
                        result.put(word.text, word)
                    }
                } catch (invalid: Exception) {
                    SecureLocalStore.markUnreadable(PREFS)
                    // Never replace a damaged or future-format store with an empty file.
                    throw IllegalStateException("自定义词库读取失败，原数据已保留")
                }
            }
            SecureLocalStore.markReadable(PREFS)
            cache = Collections.unmodifiableMap(result)
            cachedRevision = revision
            return cache
        }
    }

    /** Canonical {@code syl'syl} reading of a typed or edited pronunciation (Rust engine rules). */
    @JvmStatic
    fun reading(value: String?, word: String?): String {
        val canonical: String? = NativeEngine.canonicalReading((value ?: ""), (word ?: ""))
        if (canonical == null || canonical.isEmpty())
            throw IllegalArgumentException("请填写完整拼音，音节用空格或 ' 分隔")
        if (canonical[0] == '!') throw IllegalArgumentException(canonical.substring(1))
        return canonical
    }

    @JvmStatic
    fun validate(
        text: String?,
        readings: String,
        aliases: String,
        category: String?,
        pinned: Boolean,
        createdAt: Long,
    ): Word {
        val word: String = (if (text == null) "" else text.trim())
        if (
            word.isEmpty() ||
                word.codePointCount(0, word.length) > 64 ||
                word.matches(Regex("(?s).*[\\t\\r\\n].*"))
        )
            throw IllegalArgumentException("词语不能为空，最多 64 个字，不能包含换行")
        val pronunciations: LinkedHashSet<String> = LinkedHashSet()
        for (value in readings.split(Regex("[,，;；]"))) if (!value.trim().isEmpty())
            pronunciations.add(reading(value, word))
        val codes: LinkedHashSet<String> = LinkedHashSet()
        for (value in aliases.split(Regex("[,，;；]"))) {
            val code: String =
                value.trim().lowercase(Locale.ROOT).replace('ü', 'v').replace("u:", "v")
            if (code.isEmpty()) continue
            if (!code.matches(Regex("[a-z]{1,64}|[2-9]{1,64}")))
                throw IllegalArgumentException("快捷别名只能包含英文字母或九键数字 2—9")
            codes.add(code)
        }
        if (pronunciations.isEmpty() && codes.isEmpty())
            throw IllegalArgumentException("请填写完整读音或快捷别名")
        if (pronunciations.size > 16 || codes.size > 16)
            throw IllegalArgumentException("读音与别名各最多 16 个")
        val label: String = (if (category == null) "普通词" else category.trim())
        if (label.length > 24) throw IllegalArgumentException("分类最多 24 个字")
        return Word(word, ArrayList(pronunciations), ArrayList(codes), label, pinned, createdAt)
    }

    @JvmStatic
    fun save(context: Context, requested: Word): Change {
        synchronized(LOCK) {
            if (
                context
                    .getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getBoolean("privacy_mode", false)
            )
                return Change(requested.text, null, null, "隐私模式下不保存词语")
            try {
                val all: MutableMap<String, Word> = LinkedHashMap(load(context))
                val before: Word? = all[requested.text]
                val after =
                    Word(
                        requested.text,
                        requested.readings,
                        requested.aliases,
                        requested.category,
                        requested.pinned,
                        (if (before == null) System.currentTimeMillis() else before.createdAt),
                    )
                all.put(after.text, after)
                if (all.size > 10000) throw IllegalArgumentException("自定义词库已达到 10000 条上限")
                if (!write(context, all)) return Change(after.text, before, null, "保存失败，请重试；原词条已保留")
                return Change(after.text, before, after, "")
            } catch (error: RuntimeException) {
                return Change(requested.text, null, null, error.message)
            }
        }
    }

    @JvmStatic
    fun merge(context: Context, requested: Word): Change {
        synchronized(LOCK) {
            try {
                val existing: Word? = load(context)[requested.text]
                if (existing == null) return save(context, requested)
                val readings: LinkedHashSet<String> = LinkedHashSet(existing.readings)
                val aliases: LinkedHashSet<String> = LinkedHashSet(existing.aliases)
                readings.addAll(requested.readings)
                aliases.addAll(requested.aliases)
                return save(
                    context,
                    validate(
                        requested.text,
                        readings.joinToString(","),
                        aliases.joinToString(","),
                        existing.category,
                        existing.pinned || requested.pinned,
                        existing.createdAt,
                    ),
                )
            } catch (error: RuntimeException) {
                return Change(requested.text, null, null, error.message)
            }
        }
    }

    @JvmStatic
    fun rename(context: Context, original: String, requested: Word): Change {
        synchronized(LOCK) {
            if (
                context
                    .getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getBoolean("privacy_mode", false)
            )
                return Change(requested.text, null, null, "隐私模式下不保存词语")
            try {
                val all: MutableMap<String, Word> = LinkedHashMap(load(context))
                val old = all.remove(original)
                val overwritten: Word? = all[requested.text]
                if (overwritten != null)
                    return Change(requested.text, null, null, "目标词语已存在，请先编辑或合并该词")
                all.put(requested.text, requested)
                if (!write(context, all)) return Change(requested.text, null, null, "保存失败，原词条已保留")
                val change = Change(requested.text, null, requested, "")
                change.renamedFrom = original
                change.renamedBefore = old
                return change
            } catch (error: RuntimeException) {
                return Change(requested.text, null, null, error.message)
            }
        }
    }

    @JvmStatic
    fun remove(context: Context, word: String): Change {
        synchronized(LOCK) {
            try {
                val all: MutableMap<String, Word> = LinkedHashMap(load(context))
                val before: Word? = all.remove(word)
                return (if (write(context, all)) Change(word, before, null, "")
                else Change(word, before, null, "删除失败，原词条已保留"))
            } catch (error: RuntimeException) {
                return Change(word, null, null, error.message)
            }
        }
    }

    @JvmStatic
    fun undo(context: Context, change: Change): Boolean {
        synchronized(LOCK) {
            val all: MutableMap<String, Word> = LinkedHashMap(load(context))
            if (!same(all[change.word], change.after)) return false
            if (change.renamedFrom.isNotEmpty() && all.containsKey(change.renamedFrom)) return false
            if (change.before == null) all.remove(change.word)
            else all.put(change.word, change.before)
            change.renamedBefore?.let { all[change.renamedFrom] = it }
            return write(context, all)
        }
    }

    @JvmStatic
    fun clear(context: Context): Boolean {
        synchronized(LOCK) {
            if (!SecureLocalStore.clear(context, PREFS, KEY)) return false
            cache = emptyMap()
            cachedRevision = Long.MIN_VALUE
            notifyChanged(context)
            return true
        }
    }

    @JvmStatic
    fun exportJson(context: Context): String {
        synchronized(LOCK) {
            return encode(load(context))
        }
    }

    @JvmStatic
    fun previewImport(json: String): List<Word> {
        try {
            val root = JSONObject(json)
            if (root.getInt("version") != 1) throw IllegalArgumentException("不支持的词库格式")
            val items: JSONArray = root.getJSONArray("words")
            if (items.length() > 10000) throw IllegalArgumentException("导入最多 10000 条")
            val words: MutableList<Word> = ArrayList()
            for (i in 0 until items.length()) words.add(decode(items.getJSONObject(i)))
            return words
        } catch (error: org.json.JSONException) {
            throw IllegalArgumentException("词库文件格式不正确")
        }
    }

    @JvmStatic
    fun importWords(context: Context, imported: List<Word>): Boolean =
        importWords(context, imported, false)

    @JvmStatic
    fun importWords(context: Context, imported: List<Word>, replaceDuplicates: Boolean): Boolean {
        synchronized(LOCK) {
            if (
                context
                    .getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getBoolean("privacy_mode", false)
            )
                throw IllegalStateException("隐私模式下不导入词语")
            val all: MutableMap<String, Word> = LinkedHashMap(load(context))
            for (word in imported) {
                val old: Word? = all[word.text]
                if (old == null || replaceDuplicates) all.put(word.text, word)
                else {
                    val readings: LinkedHashSet<String> = LinkedHashSet(old.readings)
                    val aliases: LinkedHashSet<String> = LinkedHashSet(old.aliases)
                    readings.addAll(word.readings)
                    aliases.addAll(word.aliases)
                    all.put(
                        word.text,
                        validate(
                            word.text,
                            readings.joinToString(","),
                            aliases.joinToString(","),
                            old.category,
                            old.pinned || word.pinned,
                            old.createdAt,
                        ),
                    )
                }
            }
            if (all.size > 10000) throw IllegalArgumentException("合并后超过 10000 条上限")
            return write(context, all)
        }
    }

    private fun decode(json: JSONObject): Word {
        return validate(
            json.getString("word"),
            join(json.getJSONArray("readings")),
            join(json.optJSONArray("aliases")),
            json.optString("category", "普通词"),
            json.optBoolean("pinned", false),
            json.optLong("createdAt", System.currentTimeMillis()),
        )
    }

    private fun join(values: JSONArray?): String {
        val result: MutableList<String> = ArrayList()
        if (values != null) for (i in 0 until values.length()) result.add(values.getString(i))
        return result.joinToString(",")
    }

    private fun same(first: Word?, second: Word?): Boolean {
        if (first == null || second == null) return first == second
        try {
            return (first.json().toString() == second.json().toString())
        } catch (ignored: org.json.JSONException) {
            return false
        }
    }

    private fun encode(all: Map<String, Word>): String {
        try {
            val words = JSONArray()
            for (word in all.values) words.put(word.json())
            return JSONObject().put("version", 1).put("words", words).toString()
        } catch (error: org.json.JSONException) {
            throw IllegalStateException("词库编码失败")
        }
    }

    private fun write(context: Context, all: Map<String, Word>): Boolean {
        val encoded: String = encode(all)
        if (!SecureLocalStore.write(context, PREFS, KEY, encoded)) return false
        val revision: Long = Math.max(System.currentTimeMillis(), cachedRevision + 1)
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong("revision", revision)
            .apply()
        cache = Collections.unmodifiableMap(LinkedHashMap(all))
        cachedRevision = revision
        notifyChanged(context)
        return true
    }

    private fun notifyChanged(context: Context) {
        val settings: SharedPreferences =
            context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val revision: Long =
            Math.max(System.currentTimeMillis(), settings.getLong("custom_words_revision", 0) + 1)
        settings.edit().putLong("custom_words_revision", revision).apply()
    }
}
