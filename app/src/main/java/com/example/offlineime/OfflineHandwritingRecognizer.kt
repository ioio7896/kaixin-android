package com.example.offlineime

import android.content.Context
import java.util.ArrayList
import java.util.Collections

/** Offline candidate fusion: neural top-k first, templates and stroke index as supplements. */
internal object OfflineHandwritingRecognizer {
    class Point(@JvmField val x: Float, @JvmField val y: Float)

    private const val SAMPLE_COUNT: Int = 16
    const val MAX_STROKES: Int = 64
    private const val MAX_SCORE: Double = 0.48
    private const val ALTERNATIVE_MARGIN: Double = 0.12

    /** Lazily initialized only when the native Rust stroke analyzer is unavailable. */
    private object FallbackTemplates {
        @JvmField val VALUES: List<Template> = createTemplates()
    }

    @JvmStatic
    fun recognize(context: Context, strokes: List<List<Point>>): List<String> =
        recognize(context, strokes, emptyList())

    private class NativeStrokeAnalysis(
        @JvmField val strokeSeq: String,
        @JvmField val templateMatches: List<String>,
    )

    private fun analyzeNative(strokes: List<List<Point>>): NativeStrokeAnalysis? {
        val strokeCount: Int = strokes.size
        var totalPoints: Int = 0
        for (stroke in strokes) {
            if (stroke == null || stroke.isEmpty()) return null
            totalPoints += stroke.size
        }
        if (totalPoints == 0) return null
        val coords = FloatArray(totalPoints * 2)
        val lens = IntArray(strokeCount)
        var out: Int = 0
        for (s in 0 until strokeCount) {
            val stroke = strokes[s]
            lens[s] = stroke.size
            for (p in 0 until stroke.size) {
                val pt: Point? = stroke[p]
                if (pt == null || !pt.x.isFinite() || !pt.y.isFinite()) return null
                coords[out++] = pt.x
                coords[out++] = pt.y
            }
        }
        var encoded: ByteArray?
        try {
            encoded = NativeEngine.analyzeStrokes(coords, lens)
        } catch (ignored: LinkageError) {
            return null
        }
        if (encoded == null || encoded.size < 8) return null
        val buf: java.nio.ByteBuffer =
            java.nio.ByteBuffer.wrap(encoded).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val seqLen: Int = buf.getInt()
        if (seqLen < 0 || buf.remaining() < seqLen + 4) return null
        val seq: String =
            (if (seqLen == 0) ""
            else String(encoded, buf.position(), seqLen, java.nio.charset.StandardCharsets.UTF_8))
        buf.position(buf.position() + seqLen)
        val tmplCount: Int = buf.getInt()
        val matches: ArrayList<String> = ArrayList(Math.max(0, tmplCount))
        for (i in 0 until tmplCount) {
            if (buf.remaining() < 4) break
            val len: Int = buf.getInt()
            if (len < 0 || buf.remaining() < len) break
            matches.add(
                String(encoded, buf.position(), len, java.nio.charset.StandardCharsets.UTF_8)
            )
            buf.position(buf.position() + len)
        }
        return NativeStrokeAnalysis(seq, matches)
    }

    @JvmStatic
    fun recognize(
        context: Context,
        strokes: List<List<Point>>?,
        neuralCandidates: List<String>,
    ): List<String> {
        if (strokes == null || strokes.isEmpty() || strokes.size > MAX_STROKES) return emptyList()
        val raw: ArrayList<String> = ArrayList(24)
        for (value in neuralCandidates) addUnique(raw, value)
        val nativeAnalysis: NativeStrokeAnalysis? = analyzeNative(strokes)
        var strokeSequence: String
        if (nativeAnalysis != null) {
            for (value in nativeAnalysis.templateMatches) addUnique(raw, value)
            strokeSequence = nativeAnalysis.strokeSeq
        } else {
            for (value in recognize(strokes)) addUnique(raw, value)
            val sequence = StringBuilder(strokes.size)
            for (stroke in strokes) {
                if (Thread.currentThread().isInterrupted()) return emptyList()
                sequence.append(classifyStroke(resample(stroke, SAMPLE_COUNT)))
            }
            strokeSequence = sequence.toString()
        }
        for (value in
            StrokeInputDictionary.get(context).suggestCharacters(context, strokeSequence, 16)) {
            if (Thread.currentThread().isInterrupted()) return emptyList()
            addUnique(raw, value)
            if (raw.size >= 24) break
        }
        if (raw.isEmpty()) return emptyList()
        val traditional: Boolean =
            ("traditional" ==
                context
                    .getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getString("output_script", "simplified"))
        val inputs: Array<String> = raw.toTypedArray()
        val converter: HanConverter = HanConverter.get(context)
        val converted: Array<String?>? =
            (if (traditional) converter.toTraditionalBatch(inputs)
            else converter.toSimplifiedBatch(inputs))
        val result: ArrayList<String> = ArrayList(Math.min(20, inputs.size))
        for (i in inputs.indices) {
            if (result.size >= 20) break
            val displayed: String? =
                (if (converted != null && converted[i] != null) converted[i] else inputs[i])
            if (displayed != null && displayed.isNotEmpty() && !result.contains(displayed))
                result.add(displayed)
        }
        return result
    }

    private fun addUnique(target: MutableList<String>, value: String?) {
        if (value != null && value.isNotEmpty() && target.size < 24 && !target.contains(value)) {
            target.add(value)
        }
    }

    @JvmStatic
    fun recognize(strokes: List<List<Point>>?): List<String> {
        if (strokes == null || strokes.isEmpty() || strokes.size > MAX_STROKES) {
            return emptyList()
        }
        val normalized: List<List<Point>>? = normalize(strokes)
        if (normalized == null) return emptyList()
        val matches: ArrayList<ScoredTemplate> = ArrayList()
        for (template in FallbackTemplates.VALUES) {
            if (Thread.currentThread().isInterrupted()) return emptyList()
            if (template.strokes.size != normalized.size) continue
            matches.add(ScoredTemplate(template.value, score(normalized, template.strokes)))
        }
        if (matches.isEmpty()) return emptyList()
        matches.sortBy { it.score }
        val best: Double = matches[0].score
        if (best > MAX_SCORE) return emptyList()
        val result: ArrayList<String> = ArrayList()
        for (match in matches) {
            if (
                match.score > MAX_SCORE ||
                    match.score > best + ALTERNATIVE_MARGIN ||
                    result.size == 5
            )
                break
            if (!result.contains(match.value)) result.add(match.value)
        }
        return result
    }

    /** Classify one trajectory as horizontal, vertical, left-fall, dot/right-fall, or turn. */
    private fun classifyStroke(stroke: List<Point>?): Char {
        if (stroke == null || stroke.size < 2) return '4'
        val first: Point = stroke[0]
        val last: Point = stroke[stroke.size - 1]
        val dx: Float = last.x - first.x
        val dy: Float = last.y - first.y
        var pathLength: Double = 0.0
        var strongestTurn: Double = 0.0
        var previousAngle: Double = Double.NaN
        for (i in 1 until stroke.size) {
            val before: Point = stroke[i - 1]
            val after: Point = stroke[i]
            val segment: Double = distance(before, after)
            if (segment < 0.5) continue
            pathLength += segment
            val angle: Double =
                Math.atan2((after.y - before.y).toDouble(), (after.x - before.x).toDouble())
            if (!previousAngle.isNaN()) {
                var change: Double = Math.abs(angle - previousAngle)
                change = Math.min(change, Math.PI * 2 - change)
                strongestTurn = Math.max(strongestTurn, change)
            }
            previousAngle = angle
        }
        val direct: Double = Math.hypot(dx.toDouble(), dy.toDouble())
        if (strongestTurn > 0.85 || pathLength > Math.max(8.0, direct * 1.35)) return '5'
        if (Math.abs(dx) > Math.abs(dy) * 1.45) return '1'
        if (Math.abs(dy) > Math.abs(dx) * 1.65) return '2'
        if (dx < 0 && dy > 0) return '3'
        if (dy >= 0) return '4'
        return '5'
    }

    private fun normalize(strokes: List<List<Point>>): List<List<Point>>? {
        var minX: Float = Float.POSITIVE_INFINITY
        var minY: Float = Float.POSITIVE_INFINITY
        var maxX: Float = Float.NEGATIVE_INFINITY
        var maxY: Float = Float.NEGATIVE_INFINITY
        var pointCount: Int = 0
        for (stroke in strokes) {
            if (stroke == null || stroke.isEmpty()) return null
            for (point in stroke) {
                if (point == null || !point.x.isFinite() || !point.y.isFinite()) return null
                minX = Math.min(minX, point.x)
                minY = Math.min(minY, point.y)
                maxX = Math.max(maxX, point.x)
                maxY = Math.max(maxY, point.y)
                pointCount++
            }
        }
        if (pointCount == 0) return null
        val width: Float = maxX - minX
        val height: Float = maxY - minY
        val side: Float = Math.max(Math.max(width, height), 1f)
        val xOffset: Float = (100f - width * 100f / side) / 2f
        val yOffset: Float = (100f - height * 100f / side) / 2f
        val result: ArrayList<List<Point>> = ArrayList(strokes.size)
        for (stroke in strokes) {
            val scaled: ArrayList<Point> = ArrayList(stroke.size)
            for (point in stroke) {
                scaled.add(
                    Point(
                        xOffset + (point.x - minX) * 100f / side,
                        yOffset + (point.y - minY) * 100f / side,
                    )
                )
            }
            result.add(resample(scaled, SAMPLE_COUNT))
        }
        return result
    }

    private fun resample(points: List<Point>, count: Int): List<Point> {
        if (points.size == 1) {
            val repeated: ArrayList<Point> = ArrayList(count)
            for (i in 0 until count) repeated.add(points[0])
            return repeated
        }
        var total: Double = 0.0
        for (i in 1 until points.size) total += distance(points[i - 1], points[i])
        if (total < 0.001) {
            val repeated: ArrayList<Point> = ArrayList(count)
            for (i in 0 until count) repeated.add(points[0])
            return repeated
        }
        val result: ArrayList<Point> = ArrayList(count)
        var segment: Int = 1
        var traversed: Double = 0.0
        for (sample in 0 until count) {
            val target: Double = total * sample / (count - 1)
            while (
                segment < points.size - 1 &&
                    traversed + distance(points[segment - 1], points[segment]) < target
            ) {
                traversed += distance(points[segment - 1], points[segment])
                segment++
            }
            val start: Point = points[segment - 1]
            val end: Point = points[segment]
            val segmentLength: Double = distance(start, end)
            val fraction: Float =
                (if (segmentLength < 0.001) 0f
                else (((target - traversed) / segmentLength).coerceIn(0.0, 1.0)).toFloat())
            result.add(
                Point(
                    start.x + (end.x - start.x) * fraction,
                    start.y + (end.y - start.y) * fraction,
                )
            )
        }
        return result
    }

    private fun score(input: List<List<Point>>, template: List<List<Point>>): Double {
        var sum: Double = 0.0
        var count: Int = 0
        for (stroke in 0 until input.size) {
            val actual: List<Point> = input[stroke]
            val expected: List<Point> = template[stroke]
            for (i in 0 until SAMPLE_COUNT) {
                sum += squaredDistance(actual[i], expected[i])
                count++
            }
        }
        return Math.sqrt(sum / Math.max(1, count)) / 100
    }

    private fun distance(first: Point, second: Point): Double =
        Math.sqrt(squaredDistance(first, second))

    private fun squaredDistance(first: Point, second: Point): Double {
        val dx = (first.x - second.x).toDouble()
        val dy = (first.y - second.y).toDouble()
        return dx * dx + dy * dy
    }

    private fun createTemplates(): List<Template> {
        val values: ArrayList<Template> = ArrayList()
        add(values, "一", line(10f, 50f, 90f, 50f))
        add(values, "丨", line(50f, 10f, 50f, 90f))
        add(values, "丿", line(82f, 12f, 18f, 88f))
        add(values, "丶", line(62f, 16f, 38f, 72f))
        add(values, "乙", path(75f, 16f, 28f, 16f, 25f, 52f, 73f, 52f, 72f, 83f))
        add(values, "十", line(12f, 50f, 88f, 50f), line(50f, 12f, 50f, 88f))
        add(values, "二", line(12f, 35f, 88f, 35f), line(12f, 68f, 88f, 68f))
        add(values, "人", line(50f, 14f, 18f, 88f), line(50f, 14f, 84f, 88f))
        add(values, "八", line(45f, 38f, 16f, 82f), line(55f, 38f, 84f, 82f))
        add(
            values,
            "大",
            line(12f, 30f, 88f, 30f),
            line(50f, 30f, 16f, 88f),
            line(50f, 30f, 84f, 88f),
        )
        add(
            values,
            "小",
            line(50f, 10f, 50f, 90f),
            line(39f, 48f, 18f, 78f),
            line(61f, 48f, 82f, 78f),
        )
        add(
            values,
            "工",
            line(12f, 25f, 88f, 25f),
            line(50f, 25f, 50f, 80f),
            line(12f, 80f, 88f, 80f),
        )
        add(
            values,
            "土",
            line(12f, 28f, 88f, 28f),
            line(50f, 28f, 50f, 72f),
            line(12f, 80f, 88f, 80f),
        )
        add(
            values,
            "干",
            line(12f, 25f, 88f, 25f),
            line(12f, 50f, 88f, 50f),
            line(50f, 50f, 50f, 90f),
        )
        add(
            values,
            "口",
            line(20f, 12f, 20f, 82f),
            path(20f, 12f, 82f, 12f, 82f, 82f),
            line(20f, 82f, 82f, 82f),
        )
        add(
            values,
            "日",
            line(20f, 12f, 20f, 84f),
            path(20f, 12f, 80f, 12f, 80f, 84f),
            line(20f, 48f, 80f, 48f),
            line(20f, 84f, 80f, 84f),
        )
        add(
            values,
            "中",
            line(18f, 10f, 18f, 85f),
            path(18f, 28f, 82f, 28f, 82f, 72f),
            line(18f, 72f, 82f, 72f),
            line(50f, 10f, 50f, 90f),
        )
        add(
            values,
            "木",
            line(12f, 35f, 88f, 35f),
            line(50f, 12f, 50f, 88f),
            line(50f, 45f, 18f, 88f),
            line(50f, 45f, 84f, 88f),
        )
        return Collections.unmodifiableList(values)
    }

    private fun add(target: MutableList<Template>, value: String, vararg strokes: List<Point>) {
        val normalized: List<List<Point>>? = normalize(strokes.asList())
        if (normalized != null)
            target.add(Template(value, Collections.unmodifiableList(normalized)))
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float): List<Point> {
        val points: ArrayList<Point> = ArrayList(2)
        points.add(Point(x1, y1))
        points.add(Point(x2, y2))
        return points
    }

    private fun path(vararg coordinates: Float): List<Point> {
        val points: ArrayList<Point> = ArrayList(coordinates.size / 2)
        for (i in 0 until coordinates.lastIndex step 2) {
            points.add(Point(coordinates[i], coordinates[i + 1]))
        }
        return points
    }

    private class Template(@JvmField val value: String, @JvmField val strokes: List<List<Point>>)

    private class ScoredTemplate(@JvmField val value: String, @JvmField val score: Double)
}
