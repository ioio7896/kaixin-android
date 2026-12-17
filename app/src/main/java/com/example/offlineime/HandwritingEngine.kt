package com.example.offlineime

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.ArrayList
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Consumer

/** Both bundled models live and close on the same worker; all results stay in memory. */
internal class HandwritingEngine : AutoCloseable {
    companion object {
        private const val SINGLE_FAST_PATH_CONFIDENCE: Float = 0.90f
        private const val IDLE_RELEASE_DELAY_MS: Long = 60_000L
        private const val QUICK_RELEASE_DELAY_MS: Long = 20_000L
        private val MAIN: Handler = Handler(Looper.getMainLooper())
        private val POOL_GENERATION: AtomicLong = AtomicLong()
        private val WORKER: ExecutorService =
            Executors.newSingleThreadExecutor(
                createWorker@{ r ->
                    val t = Thread(r, "offline-handwriting-worker")
                    t.setDaemon(true)
                    return@createWorker t
                }
            )
        private var activeUsers: Int = 0
        // Owned exclusively by WORKER.
        private var pooledEngine: HandwritingEngine? = null
        private val IDLE_RELEASE_TASK: Runnable = Runnable { releasePooledIfIdle() }

        @JvmStatic
        fun retainAndPrepare(context: Context): Future<*> {
            activeUsers++
            MAIN.removeCallbacks(IDLE_RELEASE_TASK)
            POOL_GENERATION.incrementAndGet()
            val app: Context = context.applicationContext
            return WORKER.submit({
                Thread.interrupted()
                acquirePooled().prepare(app)
            })
        }

        @JvmStatic
        fun submitRecognize(
            context: Context,
            strokes: List<List<OfflineHandwritingRecognizer.Point>>,
            continuous: Boolean,
            boundaries: List<Int>,
            onResult: Consumer<Result>,
        ): Future<*> {
            val app: Context = context.applicationContext
            return WORKER.submit({
                Thread.interrupted()
                val recognized: Result =
                    acquirePooled().recognize(app, strokes, continuous, boundaries)
                if (!Thread.currentThread().isInterrupted()) onResult.accept(recognized)
            })
        }

        @JvmStatic
        fun releaseUser() {
            if (activeUsers > 0) activeUsers--
            if (activeUsers == 0) schedulePoolRelease(IDLE_RELEASE_DELAY_MS)
        }

        @JvmStatic
        fun scheduleQuickRelease() {
            if (activeUsers == 0) schedulePoolRelease(QUICK_RELEASE_DELAY_MS)
        }

        @JvmStatic
        fun trimMemory() {
            MAIN.removeCallbacks(IDLE_RELEASE_TASK)
            if (activeUsers == 0) releasePooledIfIdle()
        }

        private fun schedulePoolRelease(delayMs: Long) {
            MAIN.removeCallbacks(IDLE_RELEASE_TASK)
            MAIN.postDelayed(IDLE_RELEASE_TASK, delayMs)
        }

        private fun releasePooledIfIdle() {
            val generation: Long = POOL_GENERATION.get()
            WORKER.execute({
                Thread.interrupted()
                if (POOL_GENERATION.get() == generation && pooledEngine != null) {
                    pooledEngine?.close()
                    pooledEngine = null
                }
            })
        }

        private fun acquirePooled(): HandwritingEngine {
            if (pooledEngine == null) pooledEngine = HandwritingEngine()
            return requireNotNull(pooledEngine)
        }

        @JvmStatic
        fun combine(parts: List<Segment>, edits: Map<Int, String>): List<String> {
            var combinations: ArrayList<Combination> = ArrayList()
            combinations.add(Combination("", 0))
            for (segment in parts) {
                val replacement: String? = edits[segment.end]
                val part: List<String> =
                    (if (replacement == null) segment.candidates
                    else Collections.singletonList(replacement))
                if (part.isEmpty()) return emptyList()
                val next: ArrayList<Combination> = ArrayList()
                for (rank in 0 until Math.min(4, part.size)) {
                    for (prefix in combinations) next.add(
                        Combination(prefix.text + part[rank], prefix.rank + rank)
                    )
                }
                next.sortWith({ a, b -> java.lang.Integer.compare(a.rank, b.rank) })
                combinations = ArrayList(next.subList(0, Math.min(12, next.size)))
            }
            val values: ArrayList<String> = ArrayList()
            for (candidate in combinations) if (
                candidate.text.isNotEmpty() && !values.contains(candidate.text)
            )
                values.add(candidate.text)
            return values
        }

        private fun convert(context: Context, values: List<String>): List<String> {
            if (values.isEmpty()) return emptyList()
            val traditional: Boolean =
                ("traditional" ==
                    context
                        .getSharedPreferences("settings", Context.MODE_PRIVATE)
                        .getString("output_script", "simplified"))
            val inputs: Array<String> = values.toTypedArray()
            val converter: HanConverter = HanConverter.get(context)
            val converted: Array<String?>? =
                (if (traditional) converter.toTraditionalBatch(inputs)
                else converter.toSimplifiedBatch(inputs))
            val result: ArrayList<String> = ArrayList(values.size)
            for (i in 0 until inputs.size) {
                val text: String? =
                    (if (converted != null && converted[i] != null) converted[i] else inputs[i])
                if (text != null && text.isNotEmpty() && !result.contains(text)) result.add(text)
            }
            return result
        }
    }

    private val extended: ExtendedHandwritingModel = ExtendedHandwritingModel()
    private val common: NeuralHandwritingModel = NeuralHandwritingModel()

    class Result {
        @JvmField val candidates: List<String>
        @JvmField val segments: List<Segment>
        @JvmField val status: String

        constructor(
            candidates: List<String>,
            status: String,
        ) : this(candidates, emptyList(), status) {}

        constructor(candidates: List<String>, segments: List<Segment>, status: String) {
            this.candidates = candidates
            this.segments = segments
            this.status = status
        }
    }

    class Segment(@JvmField val end: Int, @JvmField val candidates: List<String>)

    fun prepare(context: Context) {
        extended.prepare(context)
    }

    fun recognize(
        context: Context,
        strokes: List<List<OfflineHandwritingRecognizer.Point>>,
        continuous: Boolean,
        boundaries: List<Int>,
    ): Result {
        if (strokes.isEmpty()) return Result(emptyList(), "请书写后停笔")
        if (!continuous) return single(context, strokes)
        if (boundaries.isNotEmpty()) return separated(context, strokes, boundaries)
        val prediction: NeuralHandwritingModel.Prediction =
            extended.recognize(context, strokes, false)
        if (Thread.currentThread().isInterrupted()) return Result(emptyList(), "")
        val values: List<String> = convert(context, prediction.candidates)
        return Result(
            values,
            (if (!prediction.modelAvailable) "连写模型暂不可用，可用「分字」逐字识别"
            else
                (if (values.isEmpty()) "未识别到文字，请横向书写或用「分字」标记字界"
                else (if (prediction.confidence < 0.50f) "可点「改字」核对识别结果" else "点候选上屏，或逐字修改"))),
        )
    }

    private fun single(
        context: Context,
        strokes: List<List<OfflineHandwritingRecognizer.Point>>,
    ): Result {
        val wide: NeuralHandwritingModel.Prediction = extended.recognize(context, strokes, true)
        if (Thread.currentThread().isInterrupted()) return Result(emptyList(), "")
        val modelCandidates: ArrayList<String> =
            ArrayList(wide.candidates.subList(0, Math.min(8, wide.candidates.size)))
        if (wide.confidence >= SINGLE_FAST_PATH_CONFIDENCE && modelCandidates.size >= 4) {
            val primary: List<String> = convert(context, modelCandidates)
            if (primary.size >= 4) return Result(primary, "点选候选上屏")
        }
        val narrow: NeuralHandwritingModel.Prediction = common.recognize(context, strokes)
        if (Thread.currentThread().isInterrupted()) return Result(emptyList(), "")
        for (i in 0 until Math.min(4, narrow.candidates.size)) {
            val value: String = narrow.candidates[i]
            if (!modelCandidates.contains(value)) modelCandidates.add(value)
        }
        val candidates: List<String> =
            OfflineHandwritingRecognizer.recognize(context, strokes, modelCandidates)
        return Result(candidates, (if (candidates.isEmpty()) "未识别到文字，请补笔或重写" else "点选候选上屏"))
    }

    private fun separated(
        context: Context,
        strokes: List<List<OfflineHandwritingRecognizer.Point>>,
        boundaries: List<Int>,
    ): Result {
        val parts: ArrayList<Segment> = ArrayList()
        var start: Int = 0
        var missing: Int = 0
        val ends: ArrayList<Int> = ArrayList(boundaries)
        if (ends.isEmpty() || ends[ends.size - 1] < strokes.size) ends.add(strokes.size)
        for (end in ends) {
            if (end <= start || end > strokes.size) continue
            if (
                parts.size >= CtcHandwritingDecoder.MAX_CHARACTERS ||
                    Thread.currentThread().isInterrupted()
            )
                return Result(emptyList(), "最多连续书写 12 个字")
            val choices: MutableList<String> =
                ArrayList(single(context, strokes.subList(start, end)).candidates)
            choices.removeIf({ value -> value.codePointCount(0, value.length) != 1 })
            if (choices.isEmpty() && missing == 0) missing = parts.size + 1
            parts.add(Segment(end, choices))
            start = end
        }
        return Result(
            emptyList(),
            parts,
            (if (missing == 0) "点「改字」可逐字修改" else "第 " + missing + " 个字未识别，请补笔或撤销"),
        )
    }

    private class Combination(@JvmField val text: String, @JvmField val rank: Int)

    override fun close() {
        extended.close()
        common.close()
    }
}
