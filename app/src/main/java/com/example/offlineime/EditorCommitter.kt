package com.example.offlineime

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.example.offlineime.OfflineImeService.Mode

/** Keep editor writes, cursor adjustment and undo snapshots on the same InputConnection. */
internal class EditorCommitter(
    private val editor: EditorSession,
    private val edits: SelectionEditController,
    private val composing: ComposingSessionController,
    private val clearWordContext: Runnable
) {
    var candidateInProgress = false
        private set

    fun commit(connection: InputConnection?, text: CharSequence?, remember: Boolean, paired: Boolean): Boolean {
        if (connection == null || text.isNullOrEmpty()) return false
        edits.clearTransientState()
        val generation = editor.generation
        val before = if (remember && !candidateInProgress && text.length > 1) EditorUndo.read(connection) else null
        if (!connection.commitText(text.toString(), 1)) {
            edits.clearUndo()
            return false
        }
        if (generation != editor.generation) return false
        if (paired) {
            val caret = before?.let { it.offset + minOf(it.start, it.end) + text.length - 1 } ?: -1
            if (caret < 0 || !connection.setSelection(caret, caret)) edits.sendKey(connection, KeyEvent.KEYCODE_DPAD_LEFT)
        }
        if (!allHan(text)) clearWordContext.run()
        if (before != null) edits.recordCommitUndo(before, connection, generation)
        composing.hostHasComposingText = false
        return true
    }

    fun candidate(connection: InputConnection?, word: String, nine: Boolean, remember: Boolean, afterWrite: Runnable) {
        if (connection == null || word.isEmpty()) return
        val generation = editor.generation
        val before = if (remember) EditorUndo.read(connection) else null
        val replaced = if (composing.hostHasComposingText) composing.raw() else null
        val start = editor.selectionStart
        val end = editor.selectionEnd
        val advance = nine && start >= 0
        var written = false
        candidateInProgress = true
        try {
            connection.beginBatchEdit()
            try {
                if (advance) {
                    editor.selectionStart = start + word.length
                    editor.selectionEnd = editor.selectionStart
                }
                written = commit(connection, word, remember = false, paired = false)
                if (written) afterWrite.run()
            } finally {
                if (!written && advance && editor.generation == generation) {
                    editor.selectionStart = start
                    editor.selectionEnd = end
                }
                connection.endBatchEdit()
            }
        } finally {
            candidateInProgress = false
        }
        if (written && before != null && composing.isEmpty() && generation == editor.generation) {
            edits.recordCandidateCommitUndo(before, connection, word, replaced, generation)
        }
    }

    private fun options() = editor.info?.imeOptions ?: EditorInfo.IME_ACTION_NONE

    fun actionLabel() = label(options(), !composing.isEmpty())

    fun enter(connection: InputConnection?) {
        if (connection == null) return
        val action = action(options())
        if (action == EditorInfo.IME_ACTION_NONE) edits.sendKey(connection, KeyEvent.KEYCODE_ENTER)
        else if (!connection.performEditorAction(action)) connection.commitText("\n", 1)
    }

    class Punctuation(@JvmField val text: String, @JvmField val paired: Boolean)

    companion object {
        fun action(options: Int): Int {
            if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EditorInfo.IME_ACTION_NONE
            val action = options and EditorInfo.IME_MASK_ACTION
            return if (action == EditorInfo.IME_ACTION_UNSPECIFIED) EditorInfo.IME_ACTION_NONE else action
        }

        fun label(options: Int, composing: Boolean) = if (composing) "确认" else when (action(options)) {
            EditorInfo.IME_ACTION_GO -> "前往"
            EditorInfo.IME_ACTION_SEARCH -> "搜索"
            EditorInfo.IME_ACTION_SEND -> "发送"
            EditorInfo.IME_ACTION_NEXT -> "下一项"
            EditorInfo.IME_ACTION_DONE -> "完成"
            EditorInfo.IME_ACTION_PREVIOUS -> "上一项"
            else -> "换行"
        }

        @JvmStatic fun punctuation(
            key: String, picker: Boolean, mode: Mode, beforeSymbols: Mode, allowPairs: Boolean
        ): Punctuation {
            val value = if (!picker && mode == Mode.PINYIN) when (key) {
                "?" -> "？"
                "!" -> "！"
                else -> key
            } else key
            if (allowPairs && (picker || value != "'")) {
                val language = if (mode == Mode.SYMBOLS) beforeSymbols else mode
                SymbolCatalog.pair(value, !picker && language != Mode.ENGLISH)?.let { return Punctuation(it, true) }
            }
            return Punctuation(value, false)
        }

        @JvmStatic fun allHan(text: CharSequence?): Boolean {
            if (text.isNullOrEmpty()) return false
            var index = 0
            while (index < text.length) {
                val point = Character.codePointAt(text, index)
                if (Character.UnicodeScript.of(point) != Character.UnicodeScript.HAN) return false
                index += Character.charCount(point)
            }
            return true
        }
    }
}
