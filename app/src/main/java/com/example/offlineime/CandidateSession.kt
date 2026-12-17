package com.example.offlineime

import com.example.offlineime.OfflineImeService.Mode
import com.example.offlineime.PinyinDictionary.Entry

/** Main-thread selection state. Workers only publish via the service main handler. */
internal class CandidateSession : AutoCloseable {
    @JvmField var queries: CandidateQueryCoordinator? = null
    @JvmField @Volatile var candidateResultKey = ""
    @JvmField @Volatile var candidatePendingKey = ""
    @JvmField @Volatile var candidateCompleteKey = ""
    @JvmField @Volatile var candidateSelectableKey = ""
    @JvmField @Volatile var candidateResults: List<Entry> = emptyList()
    @JvmField var measuredCandidateKey = ""
    @JvmField var measuredCandidateAt = 0L
    @JvmField var measuredCandidateDrawn = false

    class Frame(
        @JvmField val mode: Mode,
        @JvmField val input: String,
        @JvmField val entries: List<Entry>,
        @JvmField val complete: Boolean
    ) {
        private val expiresAt = entries.fold(Long.MAX_VALUE) { earliest, entry ->
            minOf(earliest, entry.newWordPriorityUntil.positiveExpiry(), entry.recentWordPriorityUntil.positiveExpiry())
        }

        private fun Long.positiveExpiry() = if (this > 0) this else Long.MAX_VALUE
        fun fresh(now: Long) = now < expiresAt
    }

    private val candidateCache = ByteBudgetCache<Frame>(4 * 1024 * 1024, 512, { frame ->
        48 + frame.input.length * 2 + ByteBudgetCache.entries(frame.entries)
    }, 0)

    fun cached(key: String, preview: Boolean, page: Boolean, now: Long): Frame? {
        val frame = candidateCache.get(key)
            ?: (if (preview || page) candidateCache.get("$key:page") else null)
            ?: (if (preview) candidateCache.get("$key:preview") else null)
        return frame?.takeIf { it.fresh(now) }
    }

    fun clearCache() = candidateCache.evictAll()

    fun store(key: String, frame: Frame) = candidateCache.put(key, frame)

    fun invalidateLanguage(english: Boolean) {
        candidateCache.removeIf { _, frame ->
            frame.mode == Mode.PINYIN || frame.mode == (if (english) Mode.ENGLISH else Mode.NINE)
        }
    }

    fun select(key: String, entries: List<Entry>, complete: Boolean) {
        candidateResults = entries
        candidateResultKey = key
        candidateSelectableKey = key
        candidateCompleteKey = if (complete) key else ""
        if (complete) candidatePendingKey = ""
    }

    fun prepare(key: String): Boolean {
        val upgrading = key == candidateSelectableKey && key == candidateResultKey
        if (!upgrading) {
            candidateResults = emptyList()
            candidateResultKey = ""
            candidateSelectableKey = ""
        }
        candidateCompleteKey = ""
        return upgrading
    }

    fun cancel() { queries?.cancel() }

    fun invalidate() {
        candidateCache.evictAll()
        cancel()
        candidateResultKey = ""
        candidatePendingKey = ""
        candidateCompleteKey = ""
        candidateSelectableKey = ""
        candidateResults = emptyList()
    }

    override fun close() { queries?.close() }
}
