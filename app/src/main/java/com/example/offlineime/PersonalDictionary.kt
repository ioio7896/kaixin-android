package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import com.example.offlineime.UserStore.CONTEXT
import com.example.offlineime.UserStore.WORDS
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Both variable-length fields must be valid before either encrypted store may change. */
internal class UserSnapshot private constructor(
    val wordsVersion: Long, val contextVersion: Long, val words: ByteArray, val context: ByteArray
) {
    companion object {
        fun decode(bytes: ByteArray): UserSnapshot? {
            if (bytes.size < EngineContract.SNAPSHOT_HEADER_BYTES) return null
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val wordsVersion = data.long
            val contextVersion = data.long
            val wordsSize = data.int
            if (wordsSize < 0 || wordsSize > data.remaining() - Int.SIZE_BYTES) return null
            val wordsStart = data.position()
            val contextSize = data.getInt(wordsStart + wordsSize)
            if (contextSize != data.remaining() - wordsSize - Int.SIZE_BYTES) return null
            val words = bytes.copyOfRange(wordsStart, wordsStart + wordsSize)
            return UserSnapshot(wordsVersion, contextVersion, words, bytes.copyOfRange(bytes.size - contextSize, bytes.size))
        }
    }
}

/** Store revisions come from settings. Saved versions come from Rust and track in-memory changes. */
internal class PersonalDictionary(
    private val context: Context,
    private val settings: SharedPreferences,
    private val lexicon: NativeLexicon,
    private val privacy: () -> Boolean
) {
    @Volatile private var closed = false
    @Volatile private var imported = false
    @Volatile private var wordsRevision = Long.MIN_VALUE
    @Volatile private var contextRevision = Long.MIN_VALUE
    @Volatile private var customRevision = Long.MIN_VALUE
    private var savedWords = 0L
    private var savedContext = 0L
    val ready get() = !closed && imported

    fun close() { closed = true }

    private fun current() = WORDS.revision(settings) == wordsRevision && CONTEXT.revision(settings) == contextRevision

    fun reload() {
        // Keep the query fast path independent of background disk writes.
        if (closed || (ready && current() && CustomWordStore.revision(context) == customRevision)) return
        reloadChanged()
    }

    @Synchronized
    private fun reloadChanged() {
        if (closed) return
        val words = WORDS.revision(settings)
        val history = CONTEXT.revision(settings)
        val custom = CustomWordStore.revision(context)
        if (words != wordsRevision || history != contextRevision) {
            // null keeps the current native store. Empty bytes reset it, including after an unreadable file.
            val wordBytes = if (words != wordsRevision) WORDS.read(context) ?: byteArrayOf() else null
            val contextBytes = if (history != contextRevision) CONTEXT.read(context) ?: byteArrayOf() else null
            val versions = lexicon.read { NativeEngine.importUserBinary(it, wordBytes, contextBytes) } ?: return
            if (versions.size != 2) return
            if (wordBytes != null) savedWords = versions[0]
            if (contextBytes != null) savedContext = versions[1]
            wordsRevision = words
            contextRevision = history
        }
        if (custom != customRevision) {
            val rows = customRows()
            lexicon.read { NativeEngine.setCustomWords(it, rows) } ?: return
            customRevision = custom
        }
        imported = true
    }

    private fun customRows(): Array<String> {
        val words = try {
            CustomWordStore.load(context).values
        } catch (_: IllegalStateException) {
            return emptyArray()
        }
        return buildList(words.size * 4) {
            for (word in words) {
                add(word.text)
                add(word.readings.joinToString(";"))
                add(word.aliases.joinToString(";"))
                add(if (word.pinned) "1" else "0")
            }
        }.toTypedArray()
    }

    /** Returns false when the action should be handled by the learned-word model. */
    fun updateCustomPreference(word: String, action: String): Boolean {
        if (action == "delete") return false
        val explicit = try {
            CustomWordStore.load(context)[word] ?: return false
        } catch (_: IllegalStateException) {
            return true
        }
        val changed = CustomWordStore.save(context, CustomWordStore.Word(
            explicit.text, explicit.readings, explicit.aliases, explicit.category, action == "pin", explicit.createdAt
        ))
        if (changed.succeeded()) reload()
        return true
    }

    @Synchronized
    fun persist() {
        if (closed || privacy()) return
        if (!current()) reloadChanged()
        if (!ready || !current()) return
        val bytes = lexicon.read { NativeEngine.snapshotUserBinary(it, savedWords, savedContext) } ?: return
        val snapshot = UserSnapshot.decode(bytes) ?: return
        synchronized(ManagedWords) {
            // A settings screen may have edited just one store while Rust was serializing.
            if (save(WORDS, wordsRevision, savedWords, snapshot.wordsVersion, snapshot.words)) {
                savedWords = snapshot.wordsVersion
            }
            if (save(CONTEXT, contextRevision, savedContext, snapshot.contextVersion, snapshot.context)) {
                savedContext = snapshot.contextVersion
            }
        }
    }

    private fun save(store: UserStore, revision: Long, saved: Long, version: Long, bytes: ByteArray): Boolean =
        saved != version && bytes.isNotEmpty() && !privacy() && store.revision(settings) == revision &&
            SecureLocalStore.writeSnapshot(context, store.prefs, store.key, bytes)

    @Synchronized
    fun discard() {
        imported = false
        wordsRevision = Long.MIN_VALUE
        contextRevision = Long.MIN_VALUE
        customRevision = Long.MIN_VALUE
        reloadChanged()
    }
}
