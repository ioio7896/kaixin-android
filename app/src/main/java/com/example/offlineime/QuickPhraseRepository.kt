package com.example.offlineime

import android.content.Context
import java.util.ArrayList
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer

/** Shared immutable UI snapshot; decryption and mutations run only on PersonalDataIO. */
internal class QuickPhraseRepository {
    companion object {
        private var instance: QuickPhraseRepository? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): QuickPhraseRepository {
            if (instance == null) instance = QuickPhraseRepository(context.applicationContext)
            return requireNotNull(instance)
        }

        /** Invoked on the serial IO lane after an explicit global deletion. */
        @JvmStatic
        @Synchronized
        fun onDataCleared() {
            val instance = instance ?: return
            instance.readSnapshot()
            instance.notifyChanged()
        }
    }

    private val store: QuickPhraseStore
    private val listeners: CopyOnWriteArrayList<Runnable> = CopyOnWriteArrayList()
    @Volatile private var snapshot: List<QuickPhraseStore.Entry> = emptyList()
    @Volatile private var error: String = ""
    @Volatile private var loaded: Boolean = false
    private var loading: Boolean = false

    private constructor(context: Context) {
        store = QuickPhraseStore(context)
    }

    fun observe(listener: Runnable) {
        listeners.addIfAbsent(listener)
        reload()
    }

    fun removeObserver(listener: Runnable) {
        listeners.remove(listener)
    }

    fun list(): List<QuickPhraseStore.Entry> {
        if (!loaded) reload()
        return snapshot
    }

    fun status(): String = (if (error.isNotEmpty()) error else (if (loaded) "" else "正在读取快捷短语…"))

    fun find(id: String): QuickPhraseStore.Entry? {
        for (entry in snapshot) if (entry.id == id) return entry
        return null
    }

    @Synchronized
    fun reload() {
        if (loading) return
        loading = true
        PersonalDataIO.EXECUTOR.execute({
            readSnapshot()
            synchronized(this) { loading = false }
            notifyChanged()
        })
    }

    private fun readSnapshot() {
        try {
            snapshot = Collections.unmodifiableList(ArrayList(store.list()))
            error = ""
        } catch (failure: RuntimeException) {
            snapshot = emptyList()
            error = "快捷短语读取失败，原数据已保留；可重新打开页面重试"
        }
        loaded = true
    }

    fun save(id: String?, text: String, completed: Consumer<String>) {
        mutate({ store.save(id, text) }, completed)
    }

    fun remove(id: String, completed: Consumer<String>) {
        mutate({ store.remove(id) }, completed)
    }

    private fun mutate(operation: java.util.function.BooleanSupplier, completed: Consumer<String>) {
        val generation: Long = PersonalDataIO.generation()
        PersonalDataIO.EXECUTOR.execute({
            var message: String = ""
            try {
                if (generation != PersonalDataIO.generation()) message = "本地数据刚刚清除，请重试"
                else if (!operation.getAsBoolean()) message = "保存失败，请重试；原数据已保留"
            } catch (failure: RuntimeException) {
                message = failure.message ?: "操作失败，原数据已保留"
            }
            readSnapshot()
            notifyChanged()
            val result: String = message
            PersonalDataIO.MAIN.post({ completed.accept(result) })
        })
    }

    private fun notifyChanged() {
        PersonalDataIO.MAIN.post({ for (listener in listeners) listener.run() })
    }
}
