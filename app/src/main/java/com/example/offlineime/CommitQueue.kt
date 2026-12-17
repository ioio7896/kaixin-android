package com.example.offlineime

import java.util.ArrayDeque

/** Main-thread barrier. Replay the waiting commit before later touches, stopping at the next lookup. */
internal class CommitQueue {
    private class Pending(val key: String, val action: Runnable)
    private var pending: Pending? = null
    private val following = ArrayDeque<Runnable>()

    fun reset() {
        pending = null
        following.clear()
    }

    fun waiting() = pending != null
    fun waitingFor(key: String) = pending?.key == key

    fun defer(key: String, action: Runnable) {
        if (waitingFor(key)) {
            following.addLast(action)
        } else {
            // Replacing a stale lookup must also discard touches bound to its composition.
            if (pending != null) reset()
            pending = Pending(key, action)
        }
    }

    fun enqueue(current: String, inFlight: String, touch: Runnable): Boolean {
        if (current != inFlight || !waitingFor(current)) {
            reset()
            return false
        }
        following.addLast(touch)
        return true
    }

    fun resume(key: String, refresh: Runnable) {
        val ready = pending?.takeIf { it.key == key } ?: return
        pending = null
        ready.action.run()
        refresh.run()
        while (pending == null && following.isNotEmpty()) following.removeFirst().run()
    }
}
