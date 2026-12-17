package com.example.offlineime

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.example.offlineime.OfflineImeService.Mode
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class EditorCommitterTest {
    private val editor = EditorSession()
    private val composing = ComposingSessionController()
    private val events = mutableListOf<String>()
    private val committer = EditorCommitter(editor, SelectionEditController(), composing) { events.add("clear") }

    // Fail if a sensitive commit tries to read surrounding text or takes a second snapshot.
    private fun connection(write: () -> Boolean): InputConnection = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        when (method.name) {
            "beginBatchEdit", "endBatchEdit" -> events.add(method.name)
            "commitText" -> {
                events.add("write=" + args[0])
                write()
            }
            else -> error("Unexpected editor call: " + method.name)
        }
    } as InputConnection

    @Test fun rejectedNineKeyCommitRestoresBothSelectionEndpoints() {
        editor.selectionStart = 3
        editor.selectionEnd = 8
        composing.hostHasComposingText = true
        committer.candidate(connection { false }, "中国", true, false) { fail("Rejected word learned") }
        assertEquals(3, editor.selectionStart)
        assertEquals(8, editor.selectionEnd)
        assertFalse(committer.candidateInProgress)
        assertTrue(composing.hostHasComposingText)
        assertEquals(listOf("beginBatchEdit", "write=中国", "endBatchEdit"), events)
    }

    @Test fun successfulCommitAdvancesByUtf16UnitsInsideBatch() {
        editor.selectionStart = 1
        composing.hostHasComposingText = true
        committer.candidate(connection { true }, "𠀀中", true, false) {
            assertTrue(committer.candidateInProgress)
            assertFalse(composing.hostHasComposingText)
            events.add("learn")
        }
        assertEquals(4, editor.selectionEnd)
        assertFalse(committer.candidateInProgress)
        assertEquals(listOf("beginBatchEdit", "write=𠀀中", "learn", "endBatchEdit"), events)
    }

    @Test fun failedWriterDoesNotLeakBatchOrCandidateFlag() {
        editor.selectionStart = 6
        assertThrows(IllegalStateException::class.java) {
            committer.candidate(connection { error("editor disconnected") }, "文", true, false) { fail() }
        }
        assertEquals("endBatchEdit", events.last())
        assertEquals(6, editor.selectionStart)
        assertFalse(committer.candidateInProgress)
    }

    @Test fun editorSwitchDuringCommitDoesNotLearnInNextField() {
        committer.candidate(connection {
            editor.generation++
            editor.selectionStart = 9
            true
        }, "词", true, false) { fail() }
        assertEquals(9, editor.selectionStart)
        assertEquals("endBatchEdit", events.last())
    }

    @Test fun disabledUndoAvoidsReadsAndNonHanClearsContext() {
        assertFalse(committer.commit(null, "未提交", true, false))
        assertTrue(committer.commit(connection { true }, "测试😀", false, false))
        assertEquals(listOf("write=测试😀", "clear"), events)
    }

    @Test fun enterLabelAndActionRespectHostAndComposition() {
        val send = EditorInfo.IME_ACTION_SEND
        assertEquals("发送", EditorCommitter.label(send, false))
        assertEquals("确认", EditorCommitter.label(send, true))
        val noAction = send or EditorInfo.IME_FLAG_NO_ENTER_ACTION
        assertEquals("换行", EditorCommitter.label(noAction, false))
        assertEquals(EditorInfo.IME_ACTION_NONE, EditorCommitter.action(noAction))
        assertEquals(EditorInfo.IME_ACTION_NONE, EditorCommitter.action(EditorInfo.IME_ACTION_UNSPECIFIED))
    }

    @Test fun punctuationHonorsLayoutPrivacyAndPicker() {
        fun value(key: String, picker: Boolean = false, mode: Mode = Mode.PINYIN, pairs: Boolean = true) =
            EditorCommitter.punctuation(key, picker, mode, Mode.ENGLISH, pairs)
        assertEquals("？", value("?").text)
        assertEquals("?", value("?", picker = true).text)
        assertEquals("（）", value("(").text)
        assertEquals("()", value("(", mode = Mode.SYMBOLS).text)
        assertFalse(value("(", pairs = false).paired)
        assertFalse(value("'").paired)
        assertTrue(value("'", picker = true).paired)
    }

    @Test fun replayStopsAtNextPendingFrameAndStaleFramesAreIgnored() {
        val queue = CommitQueue()
        queue.defer("a") { events.add("first") }
        queue.defer("a") { queue.defer("b") { events.add("second") } }
        assertTrue(queue.enqueue("a", "a") { events.add("last") })
        queue.resume("b") { fail() }
        queue.resume("a") { events.add("refresh") }
        assertEquals(listOf("first", "refresh"), events)
        assertTrue(queue.waitingFor("b"))
        queue.resume("b") { events.add("refresh") }
        assertEquals(listOf("first", "refresh", "second", "refresh", "last"), events)
        assertFalse(queue.waiting())
    }

    @Test fun resetOrChangedQueryDropsAllOlderTouches() {
        val queue = CommitQueue()
        queue.defer("a") { fail() }
        queue.enqueue("a", "a") { fail() }
        queue.reset()
        queue.resume("a") { fail() }
        queue.defer("b") { fail() }
        assertFalse(queue.enqueue("b", "c") { fail() })
        queue.defer("c") { events.add("new") }
        queue.resume("c") {}
        assertEquals(listOf("new"), events)
    }
}
