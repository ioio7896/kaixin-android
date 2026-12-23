package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.ArrayList
import java.util.Collections
import java.util.Comparator
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/** Accessed exclusively on PersonalDataIO. Only changed rows are encrypted again. */
internal class ClipboardHistoryStore {
    companion object {
        fun mergeCopy(rows: List<Entry>, batch: List<String>, promote: Boolean, time: Long): List<Entry> {
            val existing = rows.associateBy { it.text }
            val changed = batch.filterTo(linkedSetOf()) { promote || it !in existing }
            val updated = changed.map { text ->
                val old = existing[text]
                Entry(text, time, old?.pinned == true, if (old?.pinned == true) old.rank else time)
            }
            return updated + rows.filterNot { it.text in changed }
        }

        private const val PREFS: String = "clipboard_history"
        private const val KEY_ALIAS: String = "offline_ime_clipboard"
        private const val ROW_KEY: String = "offline_ime_clipboard_rows"
        private const val DB: String = "clipboard.db"
        private const val DEFAULT_RECENT_LIMIT: Int = 50
        private const val DEFAULT_MAX_AGE_DAYS: Int = 7
        const val MAX_TEXT_CHARS: Int = 32768
        private val MAX_TEXT_BYTES: Int = 96 * 1024
        private val MAX_TOTAL_BYTES: Int = 5 * 1024 * 1024
        private const val MAX_PINNED: Int = 100
        // The service owns the store. Settings may borrow it without extending its lifetime.
        @Volatile private var active = java.lang.ref.WeakReference<ClipboardHistoryStore>(null)

        @JvmStatic
        fun clearFromSettings(context: Context) {
            val current = active.get()
            val owned = current == null
            val store = current ?: ClipboardHistoryStore(context)
            try {
                store.clear()
            } finally {
                if (owned) store.close()
            }
        }

        @JvmStatic
        fun flushBeforeGlobalClear() {
            val store = active.get()
            if (store != null) {
                store.suspended = true
                store.close()
                active = java.lang.ref.WeakReference(store)
            }
        }

        @JvmStatic
        fun deleteDatabase(context: Context): Boolean {
            val removed: Boolean =
                !context.getDatabasePath(DB).exists() || context.deleteDatabase(DB)
            return removed && SecureLocalStore.clear(context, "clipboard_rows", ROW_KEY)
        }

        @JvmStatic
        fun canStore(text: String?): Boolean {
            return text != null &&
                !text.trim().isEmpty() &&
                text.length <= MAX_TEXT_CHARS &&
                text.toByteArray(java.nio.charset.StandardCharsets.UTF_8).size <= MAX_TEXT_BYTES
        }

        /** Pure retention policy used by storage and deterministic JVM regression tests. */
        @JvmStatic
        fun applyPolicy(
            entries: List<Entry?>?,
            recentLimit: Int,
            maxAgeDays: Int,
            now: Long,
        ): List<Entry> {
            val limit: Int = Math.max(0, recentLimit)
            val cutoff: Long =
                (if (maxAgeDays == -1) now - 3600000L
                else
                    (if (maxAgeDays <= 0) Long.MIN_VALUE
                    else now - maxAgeDays * 24L * 60 * 60 * 1000))
            val pinned: ArrayList<Entry> = ArrayList()
            val recent: ArrayList<Entry> = ArrayList()
            if (entries != null)
                for (entry in entries) {
                    if (
                        entry == null ||
                            entry.bytes > MAX_TEXT_BYTES ||
                            entry.text.length > MAX_TEXT_CHARS ||
                            entry.text.trim().isEmpty()
                    )
                        continue
                    if (entry.pinned) pinned.add(entry)
                    else if (entry.timestamp >= cutoff) recent.add(entry)
                }
            val newestFirst: Comparator<Entry> = Comparator { left, right ->
                java.lang.Long.compare(right.timestamp, left.timestamp)
            }
            Collections.sort(pinned, { a, b -> java.lang.Long.compare(b.rank, a.rank) })
            Collections.sort(recent, newestFirst)
            if (pinned.size > MAX_PINNED) pinned.subList(MAX_PINNED, pinned.size).clear()
            if (recent.size > limit) recent.subList(limit, recent.size).clear()
            val kept: ArrayList<Entry> = ArrayList()
            var bytes: Int = 0
            for (entry in pinned) {
                val size: Int = entry.bytes
                if (bytes + size <= MAX_TOTAL_BYTES) {
                    kept.add(entry)
                    bytes += size
                }
            }
            for (entry in recent) {
                val size: Int = entry.bytes
                if (bytes + size <= MAX_TOTAL_BYTES) {
                    kept.add(entry)
                    bytes += size
                }
            }
            return kept
        }

        @JvmStatic
        fun id(text: String): String {
            try {
                val digest: ByteArray =
                    MessageDigest.getInstance("SHA-256")
                        .digest(text.toByteArray(java.nio.charset.StandardCharsets.UTF_8))
                val result = StringBuilder(digest.size * 2)
                for (b in digest) result.append(
                    String.format(java.util.Locale.ROOT, "%02x", (b.toInt() and 0xff))
                )
                return result.toString()
            } catch (impossible: Exception) {
                throw IllegalStateException(impossible)
            }
        }
    }

    private val context: Context
    private val settings: SharedPreferences
    private var db: SQLiteDatabase? = null
    private var cache: List<Entry>? = null
    private val byText: HashMap<String, Entry> = HashMap()

    private fun publish(rows: List<Entry>?) {
        cache = rows
        byText.clear()
        if (rows != null) for (e in rows) byText.put(e.text, e)
    }

    private var suspended: Boolean = false
    private var checkpoint: Long = 0L
    private var fallback: String = ""

    class Entry {
        @JvmField val text: String
        @JvmField val key: String
        @JvmField val timestamp: Long
        @JvmField val rank: Long
        @JvmField val pinned: Boolean
        @JvmField val bytes: Int
        private var protectedText: Boolean? = null
        private var category: String? = null

        fun sensitive(phone: Boolean): Boolean {
            if (protectedText == null) protectedText = ClipboardRules.sensitive(text, false)
            return protectedText == true || phone && ClipboardRules.hasPhone(text)
        }

        fun category(): String {
            if (category == null) category = ClipboardRules.category(text)
            return requireNotNull(category)
        }

        constructor(text: String, time: Long, pinned: Boolean) : this(text, time, pinned, time) {}

        constructor(
            text: String,
            time: Long,
            pinned: Boolean,
            rank: Long,
        ) : this(text, time, pinned, rank, java.util.UUID.randomUUID().toString()) {}

        constructor(text: String, time: Long, pinned: Boolean, rank: Long, rowKey: String) {
            this.text = text
            this.timestamp = time
            this.pinned = pinned
            this.rank = rank
            bytes = text.toByteArray(UTF_8).size
            key = rowKey
        }
    }

    constructor(context: Context) {
        this.context = context.applicationContext
        settings = context.getSharedPreferences("settings", 0)
        active = java.lang.ref.WeakReference(this)
    }

    fun releaseMemory() {
        publish(null)
    }

    fun close() {
        db?.close()
        db = null
        publish(null)
        val reference = active
        if (reference.get() === this) reference.clear()
    }

    fun resumeAfterGlobalClear() {
        publish(null)
        suspended = false
    }

    private fun seal(key: String, text: String): ByteArray {
        val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecureLocalStore.getOrCreateKey(ROW_KEY))
        cipher.updateAAD(key.toByteArray(UTF_8))
        val iv: ByteArray = cipher.getIV()
        val bytes: ByteArray = cipher.doFinal(text.toByteArray(UTF_8))
        return java.nio.ByteBuffer.allocate(iv.size + bytes.size).put(iv).put(bytes).array()
    }

    private fun open(key: String, data: ByteArray): String {
        val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecureLocalStore.existingKey(ROW_KEY),
            GCMParameterSpec(128, data, 0, 12),
        )
        cipher.updateAAD(key.toByteArray(UTF_8))
        return String(cipher.doFinal(data, 12, data.size - 12), UTF_8)
    }

    private fun load(): List<Entry> {
        if (suspended) throw IllegalStateException()
        cache?.let {
            return it
        }
        val db = db ?: context.openOrCreateDatabase(DB, 0, null).also { db = it }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS clips(k TEXT PRIMARY KEY, body BLOB, t INTEGER, pin INTEGER, r INTEGER)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS state(k INTEGER PRIMARY KEY, stamp INTEGER, fallback BLOB, cleaned INTEGER DEFAULT 0)"
        )
        val rows: ArrayList<Entry> = ArrayList()
        var migrated: Boolean
        var cleaned: Boolean
        try {
            db.rawQuery("SELECT stamp,fallback,cleaned FROM state", null).use { state ->
                db.rawQuery("SELECT k,body,t,pin,r FROM clips", null).use { cursor ->
                    migrated = state.moveToFirst()
                    cleaned = migrated && state.getInt(2) != 0
                    checkpoint =
                        (if (migrated) state.getLong(0)
                        else
                            context
                                .getSharedPreferences("clipboard_capture_state", 0)
                                .getLong("last_timestamp", 0))
                    fallback =
                        (if (migrated && !state.isNull(1)) open("fallback", state.getBlob(1))
                        else "")
                    while (cursor.moveToNext()) {
                        val k: String = cursor.getString(0)
                        rows.add(
                            Entry(
                                open(k, cursor.getBlob(1)),
                                cursor.getLong(2),
                                cursor.getInt(3) != 0,
                                cursor.getLong(4),
                                k,
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            throw IllegalStateException(e)
        }
        if (!migrated) {
            val old: SecureLocalStore.ReadResult =
                SecureLocalStore.readResult(context, PREFS, KEY_ALIAS)
            if (!old.succeeded()) throw IllegalStateException()
            try {
                if (old.value.isNotEmpty()) {
                    val data = JSONArray(old.value)
                    for (i in 0 until data.length()) {
                        val item: JSONObject = data.getJSONObject(i)
                        rows.add(
                            Entry(
                                item.getString("text"),
                                item.getLong("time"),
                                item.optBoolean("pinned"),
                            )
                        )
                    }
                } else {
                    val prefs: SharedPreferences = context.getSharedPreferences(PREFS, 0)
                    for (i in 0 until 500) {
                        val t = prefs.getString("item_" + i, null)
                        if (t != null && canStore(t))
                            rows.add(
                                Entry(
                                    t,
                                    prefs.getLong("time_" + i, System.currentTimeMillis()),
                                    prefs.getBoolean("fixed_" + t.hashCode(), false),
                                )
                            )
                    }
                }
            } catch (e: Exception) {
                throw IllegalStateException(e)
            }
            persist(normalize(rows), checkpoint, "")
        } else publish(rows)
        if (!cleaned) {
            if (!SecureLocalStore.clear(context, PREFS, KEY_ALIAS)) {
                publish(null)
                throw IllegalStateException()
            }
            db.execSQL("UPDATE state SET cleaned=1")
        }
        return requireNotNull(cache)
    }

    private fun persist(next: List<Entry>, stamp: Long, token: String) {
        if (suspended) throw IllegalStateException()
        val kept: HashSet<Entry> = HashSet(next)
        val prior: HashSet<Entry> = HashSet()
        cache?.let(prior::addAll)
        val db = checkNotNull(db)
        db.beginTransaction()
        try {
            for (old in prior) if (!kept.contains(old))
                db.delete("clips", "k=?", arrayOf<String>(old.key))
            for (e in next) if (!prior.contains(e))
                db.execSQL(
                    "INSERT INTO clips VALUES(?,?,?,?,?)",
                    arrayOf<Any>(
                        e.key,
                        seal(e.key, e.text),
                        e.timestamp,
                        (if (e.pinned) 1 else 0),
                        e.rank,
                    ),
                )
            db.execSQL("INSERT OR IGNORE INTO state(k) VALUES(1)")
            db.execSQL(
                "UPDATE state SET stamp=?,fallback=?",
                arrayOf<Any?>(stamp, (if (token.isEmpty()) null else seal("fallback", token))),
            )
            db.setTransactionSuccessful()
        } catch (error: Exception) {
            throw IllegalStateException(error)
        } finally {
            db.endTransaction()
        }
        checkpoint = stamp
        fallback = token
        publish(next)
    }

    private fun normalize(rows: List<Entry>): List<Entry> =
        applyPolicy(rows, recentLimit(), maxAgeDays(), System.currentTimeMillis())

    private fun save(rows: List<Entry>) {
        persist(normalize(rows), checkpoint, fallback)
    }

    fun listEntries(): List<Entry> {
        val original: List<Entry> = load()
        val valid: List<Entry> = normalize(original)
        if (original.size != valid.size) save(valid) else cache = valid
        return valid
    }

    fun snapshot(): List<Entry> = listEntries()

    private fun find(text: String): Entry? {
        load()
        return byText[text]
    }

    fun capture(text: String, stamp: Long, event: Boolean): Boolean =
        captureBatch(listOf(text), stamp, event)

    fun captureBatch(texts: List<String>, stamp: Long, event: Boolean): Boolean {
        val batch = texts.filter { canStore(it) }.distinct()
        if (batch.isEmpty()) return false
        val rows = load()
        val token = when {
            stamp != 0L -> ""
            batch.size == 1 -> id(batch.first())
            else -> id(batch.joinToString("") { "${it.length}:$it" })
        }
        if (if (stamp > 0) stamp <= checkpoint else token == fallback && !event) return false
        val promote = settings.getBoolean("clipboard_promote", true)
        val time = if (stamp > 0) stamp else System.currentTimeMillis()
        val merged = mergeCopy(rows, batch, promote, time)
        // Persist the whole copy before advancing the shared event checkpoint.
        persist(normalize(merged), maxOf(checkpoint, stamp), token)
        return batch.first() in byText
    }

    fun add(text: String) {
        if (canStore(text)) capture(text, 0, true)
    }

    fun addIfAbsent(text: String) {
        if (find(text) == null) add(text)
    }

    fun restore(entries: List<Entry>) {
        val rows: MutableList<Entry> = ArrayList(load())
        for (e in entries) if (find(e.text) == null) rows.add(e)
        save(rows)
    }

    fun togglePinned(text: String) {
        val e: Entry? = find(text)
        if (e == null) return
        val rows: MutableList<Entry> = ArrayList(load())
        if (!e.pinned && rows.stream().filter({ x -> x.pinned }).count() >= MAX_PINNED)
            throw IllegalStateException()
        rows.remove(e)
        rows.add(Entry(text, e.timestamp, !e.pinned, System.currentTimeMillis()))
        save(rows)
    }

    fun edit(text: String, replacement: String, move: Boolean) {
        val e: Entry? = find(text)
        if (
            e == null ||
                !canStore(replacement) ||
                (text != replacement && find(replacement) != null)
        )
            throw IllegalArgumentException()
        val rows: MutableList<Entry> = ArrayList(load())
        rows.remove(e)
        rows.add(
            Entry(
                replacement,
                e.timestamp,
                e.pinned,
                (if (move) System.currentTimeMillis() else e.rank),
            )
        )
        val valid: List<Entry> = normalize(rows)
        if (valid.stream().noneMatch({ item -> (item.text == replacement) }))
            throw IllegalStateException()
        persist(valid, checkpoint, fallback)
    }

    fun remove(text: String) {
        removeAll(Collections.singleton(text))
    }

    fun removeAll(texts: Collection<String>) {
        val rows: MutableList<Entry> = ArrayList(load())
        rows.removeIf({ e -> texts.contains(e.text) })
        save(rows)
    }

    fun clear() {
        load()
        save(emptyList())
    }

    fun nextExpiration(rows: List<Entry>): Long {
        val days: Int = maxAgeDays()
        if (days == 0) return 0
        val age: Long = (if (days == -1) 3600000L else days * 86400000L)
        for (i in rows.size - 1 downTo 0) {
            val e: Entry = rows[i]
            if (!e.pinned) return Math.max(1, e.timestamp + age + 1 - System.currentTimeMillis())
        }
        return 0
    }

    private fun recentLimit(): Int {
        val value =
            context
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("clipboard_limit", DEFAULT_RECENT_LIMIT.toString())
                .orEmpty()
        try {
            return Math.max(5, Math.min(500, Integer.parseInt(value)))
        } catch (ignored: NumberFormatException) {
            return DEFAULT_RECENT_LIMIT
        }
    }

    private fun maxAgeDays(): Int {
        val value =
            context
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("clipboard_retention_days", DEFAULT_MAX_AGE_DAYS.toString())
                .orEmpty()
        try {
            return Math.max(-1, Math.min(365, Integer.parseInt(value)))
        } catch (ignored: NumberFormatException) {
            return DEFAULT_MAX_AGE_DAYS
        }
    }
}
