package com.example.offlineime

import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import com.example.offlineime.EditorUndo.Snapshot
import java.util.ArrayDeque
import java.util.function.LongSupplier
import kotlin.math.abs

/** Main-thread editor operations. Coalesced selection callbacks can skip intermediate targets. */
internal class SelectionEditController {
    internal class SelectionTargets(start: Int, end: Int) {
        private val pending = ArrayDeque<Long>()
        private var confirmed = pair(start, end)

        fun expect(start: Int, end: Int) {
            if (pending.size == 32) pending.removeFirst()
            pending.addLast(pair(start, end))
        }

        fun accept(start: Int, end: Int): Boolean {
            val target = pair(start, end)
            if (target !in pending) return target == confirmed
            do {
                val next = pending.removeFirst()
            } while (next != target)
            confirmed = target
            return true
        }

        private fun pair(start: Int, end: Int) = (start.toLong() shl 32) or (end.toLong() and 0xffffffffL)
    }

    private class DeleteRun {
        var started = false
        var selectionDeleted = false
        var before: Snapshot? = null
        var latest: Snapshot? = null
        var selection: SelectionTargets? = null

        fun begin(snapshot: Snapshot?) {
            started = true
            before = snapshot
            latest = snapshot
            selection = snapshot?.let { SelectionTargets(it.offset + it.start, it.offset + it.end) }
        }
    }

    private class CaretWindow(
        val text: String, val offset: Int, var start: Int, var end: Int, val reachesEnd: Boolean
    ) {
        val selection = SelectionTargets(start, end)
        fun covers(caret: Int, delta: Int): Boolean {
            val margin = abs(delta) * 4
            return (offset == 0 || caret - offset > margin) &&
                (reachesEnd || offset + text.length - caret > margin)
        }
    }

    private val undo = EditorUndo()
    private var lastRun: DeleteRun? = null
    private var dispatching: DeleteRun? = null
    private var window: CaretWindow? = null
    private var anchor = -1
    private var extent = -1
    var isSelectionMode = false
        private set

    fun clearTransientState() {
        lastRun = null
        window = null
    }

    fun clearAll() {
        clearUndo()
        clearTransientState()
    }

    fun clearUndo() = undo.clear()

    fun resetSelectionMode() {
        isSelectionMode = false
        anchor = -1
        extent = -1
    }

    fun onKeyBegin(key: String) {
        if (dispatching == null) lastRun = null
        if (!key.startsWith("移动光标:") && key != "←" && key != "→" && key != "选择") window = null
    }

    fun onUpdateSelection(start: Int, end: Int) {
        val run = lastRun
        if (run?.latest != null && run.selection?.accept(start, end) == false) lastRun = null
        if (window?.selection?.accept(start, end) == false) {
            window = null
            anchor = -1
            extent = -1
        }
    }

    fun beginDeleteRun(generationProvider: LongSupplier, onBackspace: Runnable): KeyButton.DeleteAction {
        val run = DeleteRun()
        val generation = generationProvider.asLong
        return KeyButton.DeleteAction { first ->
            if (generationProvider.asLong != generation || (!first && lastRun !== run)) return@DeleteAction
            lastRun = run
            dispatching = run
            try {
                onBackspace.run()
            } finally {
                dispatching = null
            }
        }
    }

    fun deleteFromEditor(
        connection: InputConnection?, remember: Boolean, hasSelection: Boolean, generation: Long,
        clearHost: Runnable, afterDelete: Runnable
    ) {
        if (connection == null) return
        val run = dispatching ?: DeleteRun()
        val first = !run.started
        if (first) connection.beginBatchEdit()
        try {
            if (first) {
                connection.finishComposingText()
                clearHost.run()
                run.begin(if (remember) EditorUndo.read(connection) else null)
            }
            val current = if (remember) run.latest else null
            if (current != null && current.start != current.end) {
                if (connection.commitText("", 1)) {
                    val next = current.replace(minOf(current.start, current.end), maxOf(current.start, current.end), "")
                    recordDelete(run, next, generation)
                }
                resetSelectionMode()
                return
            }
            if (current == null && (first || (!run.selectionDeleted && hasSelection)) &&
                !connection.getSelectedText(0).isNullOrEmpty() && connection.commitText("", 1)) {
                run.selectionDeleted = true
                resetSelectionMode()
                return
            }
            if (current != null && current.start > 0) {
                val start = previousDeleteStart(current.text.subSequence(0, current.start), false)
                if (connection.deleteSurroundingText(current.start - start, 0)) {
                    recordDelete(run, current.replace(start, current.start, ""), generation)
                } else {
                    run.latest = null
                    deleteBeforeCursor(connection, false)
                }
            } else if (current == null || current.offset != 0) {
                run.latest = null
                deleteBeforeCursor(connection, false)
            }
        } finally {
            if (first) connection.endBatchEdit()
        }
        afterDelete.run()
    }

    fun deleteWordFromEditor(
        connection: InputConnection?, remember: Boolean, generation: Long, clearHost: Runnable, afterDelete: Runnable
    ) {
        if (connection == null) return
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            clearHost.run()
            val selected = !connection.getSelectedText(0).isNullOrEmpty()
            val before = if (remember) EditorUndo.read(connection) else null
            if (selected) connection.commitText("", 1) else deleteBeforeCursor(connection, true)
            if (before != null) recordCommitUndo(before, connection, generation)
            if (selected) resetSelectionMode() else afterDelete.run()
        } finally {
            connection.endBatchEdit()
        }
    }

    fun recordCandidateCommitUndo(
        before: Snapshot, connection: InputConnection, word: String, replaced: String?, generation: Long
    ) = undo.record(before, before.afterCommit(word, replaced) ?: EditorUndo.read(connection), generation)

    fun recordCommitUndo(before: Snapshot, connection: InputConnection, generation: Long) =
        undo.record(before, EditorUndo.read(connection), generation)

    fun applyUndo(connection: InputConnection?, generation: Long, redo: Boolean) = undo.apply(connection, generation, redo)

    fun moveCaretBy(connection: InputConnection?, delta: Int, remember: Boolean, sessionStart: Int, sessionEnd: Int) {
        if (connection == null || delta == 0) return
        if (!remember) window = null
        val steps = delta.coerceIn(-20, 20)
        val start = window?.start ?: sessionStart
        val end = window?.end ?: sessionEnd
        val caret = when {
            isSelectionMode && extent >= 0 -> extent
            steps < 0 -> minOf(start, end)
            else -> maxOf(start, end)
        }
        if (window?.covers(caret, steps) != true) window = readWindow(connection, start, end, remember)
        val current = window
        if (current == null) {
            val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(abs(steps)) { sendModified(connection, code, if (isSelectionMode) KeyEvent.META_SHIFT_ON else 0) }
            return
        }
        val position = GraphemeUtils.move(current.text, caret - current.offset, steps) + current.offset
        if (isSelectionMode) {
            if (anchor < 0) anchor = if (caret == start) end else start
            if (setSelection(connection, minOf(anchor, position), maxOf(anchor, position))) extent = position
        } else setSelection(connection, position, position)
    }

    fun toggleSelectionMode(connection: InputConnection?, sessionStart: Int, sessionEnd: Int): Boolean? {
        if (connection == null) return null
        val start = window?.start ?: sessionStart
        val end = window?.end ?: sessionEnd
        if (start < 0 || end < 0) return null
        if (isSelectionMode) {
            resetSelectionMode()
            val caret = maxOf(start, end)
            setSelection(connection, caret, caret)
        } else {
            isSelectionMode = true
            anchor = start
            extent = end
        }
        return isSelectionMode
    }

    fun sendKey(connection: InputConnection?, code: Int) {
        connection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        connection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun modifiedKey(connection: InputConnection?, code: Int) {
        if (connection != null) sendModified(connection, code, KeyEvent.META_CTRL_ON)
    }

    private fun sendModified(connection: InputConnection, code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        connection.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    fun contextAction(connection: InputConnection?, actionId: Int, fallbackKey: Int, clearHost: Runnable) {
        if (connection == null) return
        connection.finishComposingText()
        clearHost.run()
        if (!connection.performContextMenuAction(actionId)) modifiedKey(connection, fallbackKey)
        when (actionId) {
            android.R.id.cut, android.R.id.paste, android.R.id.selectAll -> resetSelectionMode()
        }
    }

    private fun recordDelete(run: DeleteRun, result: Snapshot, generation: Long) {
        run.latest = result
        run.selection?.expect(result.offset + result.start, result.offset + result.end)
        undo.record(run.before, result, generation)
    }

    private fun deleteBeforeCursor(connection: InputConnection, word: Boolean) {
        val before = connection.getTextBeforeCursor(256, 0)
        if (!before.isNullOrEmpty()) connection.deleteSurroundingText(before.length - previousDeleteStart(before, word), 0)
        else if (!connection.deleteSurroundingTextInCodePoints(1, 0)) sendKey(connection, KeyEvent.KEYCODE_DEL)
    }

    private fun previousDeleteStart(before: CharSequence, word: Boolean): Int {
        val token = WeChatEmojiCatalog.trailingTokenLength(before)
        return when {
            token > 0 -> before.length - token
            word -> GraphemeUtils.previousWordStart(before)
            else -> GraphemeUtils.previousClusterStart(before, before.length)
        }
    }

    private fun readWindow(connection: InputConnection, start: Int, end: Int, remember: Boolean): CaretWindow? {
        if (!remember || start < 0 || end < 0 || abs(end - start) > CONTEXT) return null
        val from = minOf(start, end)
        val to = maxOf(start, end)
        if (Build.VERSION.SDK_INT >= 31) {
            val context = connection.getSurroundingText(CONTEXT, CONTEXT, 0) ?: return null
            val text = context.text.toString()
            val left = minOf(context.selectionStart, context.selectionEnd)
            val right = maxOf(context.selectionStart, context.selectionEnd)
            val offset = if (context.offset < 0) from - left else context.offset
            if (left < 0 || right > text.length || offset < 0 || offset + left != from || offset + right != to) return null
            return CaretWindow(text, offset, start, end, text.length - right < CONTEXT)
        }
        val before = connection.getTextBeforeCursor(CONTEXT, 0) ?: return null
        val after = connection.getTextAfterCursor(CONTEXT, 0) ?: return null
        val selected = if (from == to) "" else connection.getSelectedText(0) ?: return null
        if (selected.length != to - from || before.length > from) return null
        return CaretWindow(before.toString() + selected + after, from - before.length, start, end, after.length < CONTEXT)
    }

    private fun setSelection(connection: InputConnection, start: Int, end: Int): Boolean {
        val current = window
        if (current != null && current.start == start && current.end == end) return true
        if (!connection.setSelection(start, end)) {
            window = null
            return false
        }
        current?.let {
            it.start = start
            it.end = end
            it.selection.expect(start, end)
        }
        return true
    }

    private companion object { const val CONTEXT = 128 }
}
