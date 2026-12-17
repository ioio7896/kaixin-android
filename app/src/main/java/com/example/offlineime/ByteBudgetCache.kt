package com.example.offlineime

import java.lang.ref.WeakReference
import java.util.ArrayList
import java.util.LinkedHashMap
import java.util.function.BiPredicate

/** Access-ordered cache bounded by retained bytes as well as entry count. */
internal class ByteBudgetCache<V> {
    companion object {
        // Lock order: global accounting, then one cache. Reads never take accounting.
        private val LOCK: Any = Any()
        private val caches: ArrayList<WeakReference<ByteBudgetCache<*>>> = ArrayList()
        private var totalBudget: Int = 24 * 1024 * 1024

        @JvmStatic
        fun configure(context: android.content.Context) {
            val manager: android.app.ActivityManager? =
                (context.getSystemService(android.content.Context.ACTIVITY_SERVICE)
                    as? android.app.ActivityManager)
            if (manager == null) return
            synchronized(LOCK) {
                val mib: Int =
                    (if (manager.isLowRamDevice()) 8
                    else Math.max(8, Math.min(24, manager.getMemoryClass() / 8)))
                totalBudget = mib * 1024 * 1024
                trimAllLocked(totalBudget)
            }
        }

        @JvmStatic
        fun trimMemory(severe: Boolean) {
            synchronized(LOCK) { trimAllLocked((if (severe) 0 else totalBudget / 2)) }
        }

        private fun trimAllLocked(target: Int) {
            var total: Int = 0
            for (i in caches.size - 1 downTo 0) {
                val cache: ByteBudgetCache<*>? = caches[i].get()
                if (cache == null) caches.removeAt(i) else total += cache.bytes
            }
            while (total > target) {
                var victim: ByteBudgetCache<*>? = null
                for (reference in caches) {
                    val cache: ByteBudgetCache<*>? = reference.get()
                    if (
                        cache != null &&
                            cache.bytes > 0 &&
                            (victim == null ||
                                cache.retention < victim.retention ||
                                cache.retention == victim.retention && cache.bytes > victim.bytes)
                    )
                        victim = cache
                }
                if (victim == null) break
                synchronized(victim.cacheLock) { victim.evictOldest() }
                // Clears can run concurrently without accounting; recompute rather than
                // decrementing a stale snapshot (including the zero-budget trim case).
                total = 0
                for (reference in caches) {
                    val cache: ByteBudgetCache<*>? = reference.get()
                    if (cache != null) total += cache.bytes
                }
            }
        }

        @JvmStatic
        fun entries(entries: List<PinyinDictionary.Entry>): Int {
            var size: Int = 32 + entries.size * 8
            for (entry in entries) {
                size +=
                    160 +
                        (entry.word.length +
                            entry.pronunciation.length +
                            entry.queryText.length +
                            entry.inputVersion.length) * 2
                if (entry.originalWord != entry.word) size += 40 + entry.originalWord.length * 2
                for (segment in entry.wordSegments) size += 40 + segment.length * 2
            }
            return size
        }

        @JvmStatic
        fun paths(paths: List<List<String>>): Int {
            var size: Int = 32
            for (path in paths) {
                size += 32 + path.size * 8
                for (token in path) size += 40 + token.length * 2
            }
            return size
        }
    }

    fun interface Weight<V> {
        fun bytes(value: V): Int
    }

    private class Item<T>(@JvmField val value: T, @JvmField val cost: Int)

    private val values: LinkedHashMap<String, Item<V>> = LinkedHashMap(64, 0.75f, true)
    private val weight: Weight<V>
    private val budget: Int
    private val maxEntries: Int
    private val cacheLock: Any = Any()
    @Volatile private var bytes: Int = 0
    private val retention: Int
    private var revision: Long = 0L

    constructor(
        budget: Int,
        maxEntries: Int,
        weight: Weight<V>,
    ) : this(budget, maxEntries, weight, 1) {}

    constructor(budget: Int, maxEntries: Int, weight: Weight<V>, retention: Int) {
        this.budget = budget
        this.maxEntries = maxEntries
        this.weight = weight
        this.retention = retention
        synchronized(LOCK) { caches.add(WeakReference(this)) }
    }

    fun get(key: String): V? {
        synchronized(cacheLock) {
            val item: Item<V>? = values[key]
            return item?.value
        }
    }

    fun revision(): Long {
        synchronized(cacheLock) {
            return revision
        }
    }

    fun put(key: String, value: V) {
        putIfUnchanged(key, value, -1)
    }

    fun putIfUnchanged(key: String, value: V, expectedRevision: Long) {
        val cost: Int = cost(key, value)
        synchronized(LOCK) {
            synchronized(cacheLock) {
                if (expectedRevision >= 0 && expectedRevision != revision) return
                val old: Item<V>? = values.remove(key)
                if (old != null) bytes -= old.cost
                if (cost > budget || cost > totalBudget) return
                values.put(key, Item(value, cost))
                bytes += cost
                while (bytes > budget || values.size > maxEntries) evictOldest()
            }
            trimAllLocked(totalBudget)
        }
    }

    fun removeIf(predicate: BiPredicate<String, V>) {
        synchronized(cacheLock) {
            revision++
            val iterator = values.entries.iterator()
            while (iterator.hasNext()) {
                val entry: Map.Entry<String, Item<V>> = iterator.next()
                if (predicate.test(entry.key, entry.value.value)) {
                    bytes -= entry.value.cost
                    iterator.remove()
                }
            }
        }
    }

    fun clear() {
        synchronized(cacheLock) {
            values.clear()
            bytes = 0
            revision++
        }
    }

    fun evictAll() {
        clear()
    }

    private fun evictOldest() {
        val iterator = values.values.iterator()
        if (iterator.hasNext()) {
            bytes -= iterator.next().cost
            iterator.remove()
        }
    }

    private fun cost(key: String, value: V): Int = 80 + key.length * 2 + weight.bytes(value)
}
