package com.example.offlineime

import android.view.inputmethod.InputConnection
import com.example.offlineime.OfflineImeService.Mode
import com.example.offlineime.PinyinPathEditor.Segment

/** The raw spelling, path locks and touch alternatives share the same UTF-16 offsets. */
internal class ComposingSessionController {
    private val buffer = StringBuilder()
    @JvmField val pathEditor = PinyinPathEditor()
    @JvmField val shuangpin = ShuangpinInput()
    @JvmField val touchCorrection = TouchCorrectionModel()
    @JvmField var cursor = 0
    @JvmField var hostHasComposingText = false
    @JvmField var lockedPinyinPath = ""
    @JvmField var pendingTouch: TouchCorrectionModel.Sample? = null

    private var segmentsCacheKey = ""
    private var segmentsCache: List<Segment> = emptyList()

    fun raw() = buffer.toString()
    fun length() = buffer.length
    fun isEmpty() = buffer.isEmpty()
    fun clampedCursor() = cursor.coerceIn(0, length())
    fun matches(text: String) = text.contentEquals(buffer)
    fun substring(start: Int, end: Int) = buffer.substring(start, end)
    fun replaceInput(text: String) {
        clearAll()
        appendLiteral(text)
    }

    fun appendLiteral(text: String) {
        buffer.append(text)
        cursor = length()
        clearSegmentsCache()
    }

    fun clearSegmentsCache() {
        segmentsCacheKey = ""
        segmentsCache = emptyList()
    }

    fun clearInputOnly() {
        buffer.clear()
        touchCorrection.clear()
        shuangpin.clear()
        lockedPinyinPath = ""
        clearSegmentsCache()
    }

    fun clearAll() {
        clearInputOnly()
        pathEditor.clear()
        cursor = 0
    }

    fun resetForSchemeChange(connection: InputConnection?) {
        if (connection != null && hostHasComposingText) {
            connection.setComposingText("", 1)
            connection.finishComposingText()
        }
        hostHasComposingText = false
        clearAll()
    }

    fun syncHostComposing(connection: InputConnection?, suppressHostComposing: Boolean) {
        if (connection == null) return
        connection.beginBatchEdit()
        try {
            if (suppressHostComposing || isEmpty()) {
                if (hostHasComposingText) connection.commitText("", 1)
                connection.finishComposingText()
                hostHasComposingText = false
            } else {
                hostHasComposingText = connection.setComposingText(raw(), 1)
            }
        } finally {
            connection.endBatchEdit()
        }
    }

    private fun paths(input: String, doublePinyin: Boolean, nine: Boolean, dictionary: PinyinDictionary?): List<List<String>> {
        val paths = if (doublePinyin) shuangpin.paths(input).map { it.readings }
            else dictionary?.paths(input, nine) ?: return emptyList()
        return PinyinDisplayOrder.paths(paths)
    }

    fun pathQuery(mode: Mode, doublePinyin: Boolean): PinyinPathEditor.Query? {
        if (doublePinyin) {
            shuangpin.sync(raw())
            return null
        }
        if (!mode.isPhonetic()) {
            pathEditor.clear()
            return null
        }
        val nine = mode == Mode.NINE
        val input = raw()
        pathEditor.sync(input, nine)
        return if (pathEditor.hasLocks() || '\'' in input) pathEditor.query(input, nine) else null
    }

    fun pinyinSegments(
        mode: Mode, doublePinyin: Boolean, sensitive: Boolean, session: CandidateSession,
        currentKey: String, dictionary: PinyinDictionary?
    ): List<Segment> {
        if (sensitive) return emptyList()
        val reading = session.candidateResults.firstOrNull()?.pronunciation.orEmpty()
        val input = raw()
        if (doublePinyin) return shuangpin.segments(input, reading)
        if (!mode.isPhonetic()) return emptyList()
        val constraint = pathQuery(mode, false)?.key.orEmpty()
        val resultKey = session.candidateResultKey
        val current = resultKey == currentKey
        val key = "$mode:$input:$constraint:$resultKey:" + session.candidateCompleteKey + ":$current:$reading"
        if (key == segmentsCacheKey) return segmentsCache
        val nine = mode == Mode.NINE
        segmentsCache = pathEditor.segments(input, nine) { fragment ->
            val choices = paths(fragment, false, nine, dictionary)
            if (!current || fragment != input || !pronunciation.matches(reading)) return@segments choices
            val preferred = reading.split(separators)
            if (preferred.all(PinyinPathEditor::isCompleteReading)) listOf(preferred) + choices else choices
        }
        segmentsCacheKey = key
        return segmentsCache
    }

    fun focusedPinyinSegment(segments: List<Segment>): Segment? =
        segments.firstOrNull { it.start == pathEditor.focus() }
            ?: segments.firstOrNull { !it.locked } ?: segments.lastOrNull()

    fun advancePinyinSelection(selectedStart: Int, selectedEnd: Int) {
        val next = skipSeparators(selectedEnd)
        pathEditor.focus(if (next < length()) next else selectedStart)
    }

    fun activePinyinPath(doublePinyin: Boolean, segments: List<Segment>) =
        if (!doublePinyin && !pathEditor.hasLocks()) lockedPinyinPath.replace('\'', '·')
        else segments.joinToString("·") { it.reading }

    fun selectedPinyinPath(mode: Mode, doublePinyin: Boolean, sensitive: Boolean, segments: List<Segment>): String {
        if (sensitive || isEmpty() || !mode.isPhonetic()) return ""
        if (doublePinyin) return segments.filter { it.locked }.joinToString("·") { it.reading }
        return pathQuery(mode, false)?.parts?.filter { it.locked }?.joinToString("·") { it.text }.orEmpty()
    }

    fun currentPinyinPath(mode: Mode, doublePinyin: Boolean, sensitive: Boolean, segments: List<Segment>): String {
        if (sensitive || isEmpty()) return ""
        if (mode == Mode.STROKE) return buildString(buffer.length) {
            for (code in buffer) append(when (code) {
                in '1'..'5' -> "一丨丿丶乛"[code - '1']
                '?' -> '？'
                else -> code
            })
        }
        if (!mode.isPhonetic()) return ""
        val display = segments.mapNotNull {
            displayReading(it, doublePinyin, mode == Mode.NINE).takeIf(displayable::matches)
        }.joinToString("·")
        // Never use unresolved nine-key digits as a pronunciation.
        return if (display.isEmpty() && mode == Mode.PINYIN) raw().replace('\'', '·') else display
    }

    fun displayReading(segment: Segment, doublePinyin: Boolean, nine: Boolean): String {
        if (doublePinyin) return segment.reading
        if (segment.prefix) {
            val entered = PinyinPathEditor.enteredReadings(buffer.substring(segment.start, segment.end), nine, segment.reading)
            if (entered.isNotEmpty()) return entered.joinToString("/")
        }
        return segment.reading.take(segment.typedLetters)
    }

    fun readingSelected(segment: Segment?, reading: String, doublePinyin: Boolean): Boolean {
        if (segment == null) return false
        if (doublePinyin) return shuangpin.selected(segment.start, reading)
        return segment.locked && if (segment.prefix) reading.startsWith(segment.reading) else reading == segment.reading
    }

    fun syllableChoices(
        segment: Segment?, doublePinyin: Boolean, nine: Boolean, sensitive: Boolean, dictionary: PinyinDictionary?
    ): List<String> {
        if (dictionary == null || segment == null || sensitive) return emptyList()
        val spelling = buffer.substring(segment.start, segment.end)
        if (doublePinyin) return ShuangpinInput.choices(spelling).sortedWith(PinyinDisplayOrder.READINGS)
        val readings = dictionary.syllableChoices(spelling, nine).toMutableList()
        val current = if (nine) PinyinDictionary.toT9(segment.reading) else segment.reading
        if (segment.locked && current == spelling && segment.reading !in readings) readings.add(segment.reading)
        readings.sortWith(PinyinDisplayOrder.READINGS)
        return readings
    }

    fun ninePinyinChoiceSegments(focus: Segment?, doublePinyin: Boolean, dictionary: PinyinDictionary?): List<Segment> =
        pathEditor.alternativeSegments(raw(), true, focus) { paths(it, doublePinyin, true, dictionary) }

    fun isPathLocked(mode: Mode, doublePinyin: Boolean): Boolean {
        if (doublePinyin) return shuangpin.signature(raw()).isNotEmpty()
        pathQuery(mode, false)
        return pathEditor.hasLocks()
    }

    fun insertPinyin(key: String?): Boolean {
        val value = if (key == "'") key else normalizePinyinKey(key)
        return insert(value, false)
    }

    fun insertPinyinSeparator(mode: Mode, doublePinyin: Boolean) =
        !doublePinyin && insert("'", mode == Mode.NINE)

    fun insertNineDigit(key: String) = insert(key, true)

    private fun insert(value: String, nine: Boolean): Boolean {
        if (value.isEmpty() || value.length > MAX_LENGTH - length()) return false
        val at = clampedCursor()
        if (value.first() == '\'' && (at == 0 || buffer[at - 1] == '\'')) return false
        if (value.last() == '\'' && buffer.getOrNull(at) == '\'') return false
        val before = raw()
        if (!nine) touchCorrection.insert(before, at, value, pendingTouch)
        pathEditor.replace(before, at, at, value, nine)
        buffer.insert(at, value)
        cursor = at + value.length
        lockedPinyinPath = ""
        clearSegmentsCache()
        return true
    }

    fun unlockNinePathOnBackspace(): Boolean {
        pathEditor.sync(raw(), true)
        if (!pathEditor.unlockForBackspace(clampedCursor())) return false
        lockedPinyinPath = ""
        clearSegmentsCache()
        return true
    }

    fun nineKeyEnterText(segments: List<Segment>) = buildString(buffer.length) {
        var offset = 0
        for (segment in segments) {
            append(buffer, offset, segment.start)
            append(displayReading(segment, false, true).substringBefore('/'))
            offset = segment.end
        }
        append(buffer, offset, buffer.length)
    }.replace("'", "")

    fun deleteBackward(mode: Mode): Boolean {
        val end = if (mode.isPhonetic()) clampedCursor() else length()
        if (end == 0) return false
        remove(GraphemeUtils.previousClusterStart(buffer, end), end, mode == Mode.NINE)
        return true
    }

    fun deleteSegment(segment: Segment, nine: Boolean) = remove(segment.start, segment.end, nine)

    fun deleteSyllable(mode: Mode, doublePinyin: Boolean, segments: List<Segment>, dictionary: PinyinDictionary?): Boolean {
        val end = clampedCursor()
        if (end == 0) return false
        val nine = mode == Mode.NINE
        val start = segments.firstOrNull { it.start < end && it.end >= end }?.start
            ?: buffer.lastIndexOf('\'', (end - 2).coerceAtLeast(0)).takeIf { it >= 0 }
            ?: (end - (paths(buffer.substring(0, end), doublePinyin, nine, dictionary)
                .firstOrNull()?.lastOrNull()?.length ?: 1))
        remove(start.coerceAtLeast(0), end, nine)
        return true
    }

    fun consumePrefix(consumed: Int, mode: Mode, doublePinyin: Boolean) {
        val end = skipSeparators(consumed)
        if (doublePinyin) shuangpin.consumePrefix(raw(), end) else shuangpin.clear()
        remove(0, end, mode == Mode.NINE)
        cursor = length()
    }

    fun skipSeparators(from: Int): Int {
        var at = from.coerceIn(0, length())
        while (at < length() && buffer[at] == '\'') at++
        return at
    }

    private fun remove(start: Int, end: Int, nine: Boolean) {
        val before = raw()
        pathEditor.replace(before, start, end, "", nine)
        touchCorrection.delete(before, start, end)
        buffer.delete(start, end)
        cursor = start
        lockedPinyinPath = ""
        clearSegmentsCache()
    }

    private fun Mode.isPhonetic() = this == Mode.PINYIN || this == Mode.NINE

    companion object {
        private const val MAX_LENGTH = 192
        private val pronunciation = Regex("[a-z]+(?:[ ']+[a-z]+)*")
        private val separators = Regex("[ ']+")
        private val displayable = Regex("[a-z/]+")
        private val invalid = Regex("[^a-z']")
        private val duplicates = Regex("'{2,}")

        @JvmStatic fun normalizePinyinKey(input: String?) = input.orEmpty().lowercase()
            .replace("u:", "v").replace('ü', 'v').replace('’', '\'')
            .replace(invalid, "").replace(duplicates, "'").removePrefix("'")
    }
}
