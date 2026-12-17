package com.example.offlineime

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** One bounded edit. Only replay it against exactly the same editor, text and selection. */
internal class EditorUndo {
    class Snapshot(val text: String, val offset: Int, val start: Int, val end: Int) {
        fun replace(from: Int, to: Int, replacement: String): Snapshot {
            val caret = from + replacement.length
            return Snapshot(text.replaceRange(from, to, replacement), offset, caret, caret)
        }

        fun afterCommit(replacement: String, composingText: String?): Snapshot? {
            val to = maxOf(start, end)
            val from = if (composingText == null) minOf(start, end) else {
                val at = to - composingText.length
                if (start != end || at < 0 || !text.startsWith(composingText, at)) return null
                at
            }
            return replace(from, to, replacement)
        }

        fun matches(other: Snapshot?) = other != null && offset == other.offset &&
            start == other.start && end == other.end && text == other.text
    }

    private class Edit(val before: Snapshot, val after: Snapshot, val session: Long, var undone: Boolean = false)
    private var edit: Edit? = null

    fun clear() { edit = null }

    fun record(before: Snapshot?, after: Snapshot?, generation: Long) {
        edit = if (before == null || after == null || before.offset != after.offset || before.text == after.text)
            null else Edit(before, after, generation)
    }

    fun apply(connection: InputConnection?, generation: Long, redo: Boolean): Boolean {
        val current = edit ?: return false
        if (connection == null || current.session != generation || redo != current.undone) return false
        val expected = if (redo) current.before else current.after
        val target = if (redo) current.after else current.before
        if (!expected.matches(read(connection))) {
            clear()
            return false
        }
        var prefix = 0
        while (prefix < minOf(expected.text.length, target.text.length) && expected.text[prefix] == target.text[prefix]) prefix++
        if (prefix > 0) prefix = GraphemeUtils.previousClusterStart(expected.text, prefix)
        connection.beginBatchEdit()
        try {
            connection.finishComposingText()
            if (!connection.setSelection(expected.offset + prefix, expected.offset + expected.text.length)) return false
            if (!connection.commitText(target.text.substring(prefix), 1)) return false
            connection.setSelection(target.offset + target.start, target.offset + target.end)
            current.undone = !redo
            return true
        } finally {
            connection.endBatchEdit()
        }
    }

    companion object {
        fun read(connection: InputConnection?): Snapshot? {
            if (connection == null) return null
            val request = ExtractedTextRequest().apply {
                hintMaxChars = 512
                hintMaxLines = 8
            }
            val value = connection.getExtractedText(request, 0) ?: return null
            val text = value.text ?: return null
            if (text.length > 4096 || value.partialStartOffset >= 0 || value.selectionStart !in 0..text.length ||
                value.selectionEnd !in 0..text.length) return null
            return Snapshot(text.toString(), value.startOffset, value.selectionStart, value.selectionEnd)
        }
    }
}
