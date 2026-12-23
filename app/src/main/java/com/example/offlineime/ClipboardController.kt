package com.example.offlineime

import android.content.Context
import java.util.ArrayList
import java.util.Collections
import java.util.function.Consumer

/** Owns clipboard storage lifecycle; the input service reads only immutable snapshots. */
internal class ClipboardController : AutoCloseable {
    private val store: ClipboardHistoryStore
    private val changed: Runnable
    private val failed: Consumer<String>
    @Volatile private var snapshot: List<ClipboardHistoryStore.Entry> = emptyList()
    @Volatile private var closed: Boolean = false
    private var generation: Long = 0L
    private var loading: Boolean = false
    private var loaded: Boolean = false
    private val expire: Runnable = Runnable { retryLoad() }

    constructor(context: Context, changed: Runnable, failed: Consumer<String>) {
        store = ClipboardHistoryStore(context)
        this.changed = changed
        this.failed = failed
    }

    fun listEntries(): List<ClipboardHistoryStore.Entry> {
        ensureLoaded()
        return snapshot
    }

    @Synchronized
    private fun ensureLoaded() {
        if (closed || loading || loaded) return
        loading = true
        submit({}, null)
    }

    fun capture(texts: List<String>, stamp: Long, event: Boolean, accepted: Runnable) {
        val added: BooleanArray = booleanArrayOf(false)
        submit(
            {
                for (i in 0..2) {
                    try {
                        added[0] = store.captureBatch(texts, stamp, event)
                        break
                    } catch (error: RuntimeException) {
                        if (i == 2) throw error
                        android.os.SystemClock.sleep((30L shl i))
                    }
                }
            },
            { if (added[0]) accepted.run() },
        )
    }

    fun edit(text: String, replacement: String, move: Boolean) {
        submit({ store.edit(text, replacement, move) }, null)
    }

    fun removeWithUndo(
        texts: Collection<String>,
        done: Consumer<List<ClipboardHistoryStore.Entry>>,
    ) {
        val keys: HashSet<String> = HashSet(texts)
        val removed: MutableList<ClipboardHistoryStore.Entry> = ArrayList()
        submit(
            {
                for (e in store.snapshot()) if (keys.contains(e.text)) removed.add(e)
                store.removeAll(keys)
            },
            { done.accept(removed) },
        )
    }

    fun add(text: String) {
        submit({ store.add(text) }, null)
    }

    fun addIfAbsent(text: String) {
        submit({ store.addIfAbsent(text) }, null)
    }

    fun remove(text: String) {
        submit({ store.remove(text) }, null)
    }

    fun togglePinned(text: String) {
        submit({ store.togglePinned(text) }, null)
    }

    fun removeAll(values: Collection<String>) {
        val copy: List<String> = ArrayList(values)
        submit({ store.removeAll(copy) }, null)
    }

    fun restore(entries: List<ClipboardHistoryStore.Entry>) {
        val copy: List<ClipboardHistoryStore.Entry> = ArrayList(entries)
        submit({ store.restore(copy) }, null)
    }

    fun clearWithUndo(completed: Consumer<List<ClipboardHistoryStore.Entry>>) {
        val before: MutableList<ClipboardHistoryStore.Entry> = ArrayList()
        submit(
            {
                before.addAll(store.snapshot())
                store.clear()
            },
            { completed.accept(before) },
        )
    }

    private fun submit(operation: Runnable, completed: Runnable?) {
        val request: Long
        val epoch: Long = PersonalDataIO.generation()
        synchronized(this) {
            if (closed) return
            request = generation
        }
        PersonalDataIO.EXECUTOR.execute(
            performWrite@{
                synchronized(this) {
                    // Accepted edits finish before the queued close. Only deletion invalidates
                    // persistence.
                    if (epoch != PersonalDataIO.generation()) {
                        loading = false
                        return@performWrite
                    }
                }
                try {
                    operation.run()
                    val result: List<ClipboardHistoryStore.Entry> =
                        Collections.unmodifiableList(ArrayList(store.listEntries()))
                    PersonalDataIO.MAIN.post(
                        deliverSnapshot@{
                            synchronized(this) {
                                if (
                                    closed ||
                                        request != generation ||
                                        epoch != PersonalDataIO.generation()
                                )
                                    return@deliverSnapshot
                                snapshot = result
                                loaded = true
                                loading = false
                            }
                            PersonalDataIO.MAIN.removeCallbacks(expire)
                            val delay: Long = store.nextExpiration(result)
                            if (delay > 0) PersonalDataIO.MAIN.postDelayed(expire, delay)
                            completed?.run()
                            changed.run()
                        }
                    )
                } catch (error: RuntimeException) {
                    PersonalDataIO.MAIN.post(
                        reportFailure@{
                            synchronized(this) {
                                if (
                                    closed ||
                                        request != generation ||
                                        epoch != PersonalDataIO.generation()
                                )
                                    return@reportFailure
                                loading = false
                                loaded = true
                            }
                            failed.accept("剪贴板操作失败，原数据已保留；可重新打开面板重试")
                        }
                    )
                }
            }
        )
    }

    fun releaseMemory() {
        PersonalDataIO.MAIN.removeCallbacks(expire)
        synchronized(this) {
            generation++
            loading = false
            loaded = false
            snapshot = emptyList()
        }
        PersonalDataIO.EXECUTOR.execute(store::releaseMemory)
    }

    fun retryLoad() {
        synchronized(this) { loaded = false }
        ensureLoaded()
    }

    fun resumeAfterGlobalClear() {
        PersonalDataIO.MAIN.removeCallbacks(expire)
        synchronized(this) {
            generation++
            loaded = false
            loading = false
            snapshot = emptyList()
        }
        PersonalDataIO.EXECUTOR.execute(store::resumeAfterGlobalClear)
        changed.run()
    }

    override fun close() {
        PersonalDataIO.MAIN.removeCallbacks(expire)
        synchronized(this) {
            closed = true
            generation++
            snapshot = emptyList()
        }
        // No Future.get or disk work on the lifecycle callback; pending persistence finishes in
        // order.
        PersonalDataIO.EXECUTOR.execute({
            try {
                store.close()
            } catch (error: RuntimeException) {
                android.util.Log.e(
                    "OfflineImeClipboard",
                    "clipboard close failed: " + error.javaClass.simpleName,
                )
            }
        })
    }
}
