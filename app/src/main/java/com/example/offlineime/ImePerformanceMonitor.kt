package com.example.offlineime

import android.content.Context
import android.os.SystemClock
import android.util.Log

/** Optional timings only: no text, coordinates, editor identity or file logging. */
internal object ImePerformanceMonitor {
    private const val TAG: String = "OfflineImePerf"
    private const val WINDOW_SIZE: Int = 100
    private val METRICS: Array<String> =
        arrayOf<String>(
            "memory_candidates",
            "fast_candidates",
            "first_selectable",
            "first_visible",
            "full_query",
            "candidate_ready",
            "queue_wait",
            "lookup",
            "database_cursor",
            "sentence",
            "ranking",
            "personalization",
            "context_ranking",
            "ui_bind",
            "candidate_measure",
            "ui_draw",
            "input_view_ready",
        )
    private val samples: Array<Array<LongArray>> =
        Array(4) { Array(METRICS.size) { LongArray(WINDOW_SIZE) } }
    private val counts: Array<IntArray> = Array(4) { IntArray(METRICS.size) }
    @Volatile private var phase: Int = 0
    @Volatile private var loggingEnabled: Boolean? = null
    private var shown: Boolean = false
    private var inputStarted: Long = 0L
    private val candidateFrameCounts = IntArray(2)
    private val candidateTopChanges = IntArray(2)
    @Volatile private var lastCompletedCandidateFrame: CompletedCandidateFrame? = null

    private class CompletedCandidateFrame {
        @JvmField val inputHash: Int
        @JvmField val inputLength: Int
        @JvmField val atMs: Long

        constructor(input: String) {
            inputHash = input.hashCode()
            inputLength = input.length
            atMs = SystemClock.elapsedRealtime()
        }
    }

    @JvmStatic fun start(): Long = SystemClock.elapsedRealtimeNanos()

    /** Debug-only timing probe; it retains no typed text. */
    @JvmStatic
    fun candidateFrameCompleted(input: String) {
        if (BuildConfig.DEBUG) lastCompletedCandidateFrame = CompletedCandidateFrame(input)
    }

    @JvmStatic
    fun completedCandidateMs(input: String, sinceMs: Long): Long {
        val frame: CompletedCandidateFrame? = lastCompletedCandidateFrame
        return (if (
            frame != null &&
                frame.inputLength == input.length &&
                frame.inputHash == input.hashCode() &&
                frame.atMs >= sinceMs
        )
            frame.atMs - sinceMs
        else -1)
    }

    @JvmStatic
    @Synchronized
    fun inputStarted() {
        phase = (if (shown) 1 else 0)
        shown = true
        inputStarted = start()
    }

    @JvmStatic
    fun firstDraw(context: Context) {
        var started: Long
        synchronized(ImePerformanceMonitor::class.java) {
            started = inputStarted
            inputStarted = 0
        }
        if (started != 0L) stage(context, "input_view_ready", started, 0, false)
    }

    @JvmStatic
    fun query(context: Context, started: Long, count: Int, t9: Boolean) {
        stage(context, "full_query", started, count, t9)
    }

    @JvmStatic
    fun fastCandidates(context: Context, started: Long, count: Int, t9: Boolean) {
        stage(context, "fast_candidates", started, count, t9)
    }

    @JvmStatic
    fun candidateReady(context: Context, started: Long, count: Int, t9: Boolean) {
        stage(context, "candidate_ready", started, count, t9)
    }

    @JvmStatic
    fun refreshLoggingEnabled(context: Context?) {
        if (context == null) return
        loggingEnabled =
            context
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean("performance_logging", false)
    }

    private fun isLoggingEnabled(context: Context?): Boolean {
        val cached = loggingEnabled
        if (cached != null) return cached
        if (context == null) return false
        val value: Boolean =
            context
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean("performance_logging", false)
        loggingEnabled = value
        return value
    }

    @JvmStatic
    @Synchronized
    fun candidateTopChange(context: Context, changed: Boolean, t9: Boolean) {
        var changed = changed
        if (!isLoggingEnabled(context)) return
        var mode: Int = (if (t9) 1 else 0)
        candidateFrameCounts[mode]++
        if (changed) candidateTopChanges[mode]++
        if (candidateFrameCounts[mode] % WINDOW_SIZE == 0) {
            Log.d(
                TAG,
                "candidate_top_changes mode=" +
                    ((if (t9) "t9" else "alpha")) +
                    " changed=" +
                    candidateTopChanges[mode] +
                    " total=" +
                    candidateFrameCounts[mode],
            )
        }
    }

    @JvmStatic
    fun stage(context: Context, metric: String, started: Long, count: Int, t9: Boolean) {
        if (!isLoggingEnabled(context)) return
        duration(context, metric, Math.max(0L, start() - started), count, t9)
    }

    @JvmStatic
    fun duration(context: Context, metric: String, nanos: Long, count: Int, t9: Boolean) {
        if (!isLoggingEnabled(context)) return
        var elapsed: Long = Math.max(0, nanos / 1_000_000L)
        val currentPhase: Int = phase
        Log.d(
            TAG,
            metric +
                " phase=" +
                ((if (currentPhase == 0) "cold" else "warm")) +
                " mode=" +
                ((if (t9) "t9" else "alpha")) +
                " elapsed=" +
                elapsed +
                "ms candidates=" +
                count,
        )
        record(currentPhase * 2 + ((if (t9) 1 else 0)), metric, elapsed)
    }

    private fun budgetMs(metric: String): Int {
        if (metric.startsWith("ui_") || (metric == "candidate_measure")) return 8
        if (metric == "queue_wait") return 16
        if (
            (metric == "first_selectable") ||
                (metric == "first_visible") ||
                (metric == "memory_candidates") ||
                (metric == "fast_candidates")
        )
            return 50
        if (metric == "input_view_ready") return 200
        return 150
    }

    @Synchronized
    private fun record(phase: Int, metric: String, elapsed: Long) {
        var phase = phase
        var index: Int = -1
        for (i in 0 until METRICS.size) if (METRICS[i] == metric) {
            index = i
            break
        }
        if (index < 0) return
        val count: Int = counts[phase][index]++
        samples[phase][index][count % WINDOW_SIZE] = elapsed
        if ((count + 1) % WINDOW_SIZE != 0) return
        val sorted: LongArray = samples[phase][index].clone()
        java.util.Arrays.sort(sorted)
        val summary: String =
            metric +
                " phase=" +
                ((if (phase < 2) "cold" else "warm")) +
                " mode=" +
                ((if (phase % 2 == 1) "t9" else "alpha")) +
                " p50=" +
                sorted[49] +
                "ms p95=" +
                sorted[94] +
                "ms p99=" +
                sorted[98] +
                "ms"
        var budget: Int = budgetMs(metric)
        if (sorted[94] > budget || sorted[98] > budget * 2)
            Log.w(TAG, summary + " budget=" + budget + "ms")
        else Log.d(TAG, summary)
    }
}
