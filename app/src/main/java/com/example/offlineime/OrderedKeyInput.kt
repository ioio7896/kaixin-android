package com.example.offlineime

import java.util.ArrayDeque

/** Resolve gestures in landing order, even when fingers lift in the opposite order. */
internal class OrderedKeyInput {
    class Press {
        var ready = false
        var discarded = false
        var action: Runnable? = null
        var earlyAction: Runnable? = null
    }

    private val pending = ArrayDeque<Press>()
    private var draining = false
    private var idle: Runnable? = null

    fun setOnIdle(action: Runnable?) { idle = action }
    fun hasPending() = pending.isNotEmpty()

    fun begin(): Press {
        val press = Press()
        pending.addLast(press)
        // A second finger confirms an unmoved tap. Do not dispatch callbacks while iterating.
        var resolved = false
        for (earlier in pending) {
            if (earlier === press) break
            if (!earlier.ready && earlier.earlyAction != null) {
                earlier.action = earlier.earlyAction
                earlier.earlyAction = null
                earlier.ready = true
                resolved = true
            }
        }
        if (resolved) drain()
        return press
    }

    fun armEarly(press: Press, action: Runnable) {
        if (!press.ready && !press.discarded) press.earlyAction = action
    }

    fun disarmEarly(press: Press?) { press?.earlyAction = null }

    fun finish(press: Press?, action: Runnable?) {
        if (press == null || press.ready || press.discarded) return
        press.action = action
        press.earlyAction = null
        press.ready = true
        drain()
    }

    private fun drain() {
        if (draining) return
        draining = true
        try {
            while (pending.peekFirst()?.ready == true) {
                val next = pending.removeFirst()
                if (!next.discarded) next.action?.run()
            }
        } finally {
            draining = false
            if (pending.isEmpty()) idle?.run()
        }
    }

    fun cancelAll() {
        for (press in pending) {
            press.discarded = true
            press.action = null
            press.earlyAction = null
        }
        pending.clear()
    }
}
