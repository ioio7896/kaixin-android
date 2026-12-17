package com.example.offlineime

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.roundToInt

/** Only the current touch owner may run delayed work. A new editor or a detached button cancels it. */
internal class PanelGestures(private val callback: KeyboardView.Callback) {
    private val voice = Voice()
    private val delete = RepeatDelete()

    fun bindVoice(view: View) = voice.bind(view)
    fun bindDelete(view: View) = delete.bind(view)
    fun voiceActive() = voice.triggered

    fun cancel() {
        voice.reset()
        delete.reset()
    }

    private abstract class Hold(private val delay: Long) : View.OnTouchListener, View.OnAttachStateChangeListener, Runnable {
        private var owner: View? = null
        var triggered = false
            private set

        fun bind(view: View) = view.setOnTouchListener(this)

        fun reset() {
            val view = owner ?: return
            owner = null
            onReset()
            triggered = false
            view.removeCallbacks(this)
            view.removeOnAttachStateChangeListener(this)
            view.isPressed = false
        }

        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            if (owner === v) reset()
        }

        override fun run() {
            val view = owner ?: return
            val first = !triggered
            triggered = true
            trigger(view, first)
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                reset()
                owner = v
                v.addOnAttachStateChangeListener(this)
                v.isPressed = true
                start(v, event)
                v.postDelayed(this, delay)
                return true
            }
            if (owner !== v) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> move(v, event)
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                    val held = triggered
                    reset()
                    finish(v, event, held)
                }
            }
            return true
        }

        fun repeatIfActive(view: View) {
            if (owner === view) view.postDelayed(this, 55L)
        }

        open fun onReset() = Unit
        abstract fun start(view: View, event: MotionEvent)
        abstract fun trigger(view: View, first: Boolean)
        open fun move(view: View, event: MotionEvent) = Unit
        abstract fun finish(view: View, event: MotionEvent, held: Boolean)
    }

    private class RepeatDelete : Hold(ViewConfiguration.getLongPressTimeout().toLong()) {
        private var action: KeyButton.DeleteAction? = null

        override fun onReset() {
            action = null
        }

        override fun start(view: View, event: MotionEvent) {
            action = (view.context as OfflineImeService).beginDeleteRun()
        }

        override fun trigger(view: View, first: Boolean) {
            action?.delete(first)
            repeatIfActive(view)
        }

        override fun finish(view: View, event: MotionEvent, held: Boolean) {
            if (!held && event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
        }
    }

    private inner class Voice : Hold(320L) {
        private var downX = 0f
        private var downY = 0f
        private var slop = 0
        private var cancelDistance = 0
        private var cancelHint = false

        override fun start(view: View, event: MotionEvent) {
            downX = event.rawX
            downY = event.rawY
            slop = ViewConfiguration.get(view.context).scaledTouchSlop
            cancelDistance = (48 * view.resources.displayMetrics.density).roundToInt()
            cancelHint = false
        }

        override fun trigger(view: View, first: Boolean) {
            KeyFeedback.get(view.context).press(view)
            callback.onKey("语音按住开始")
        }

        override fun move(view: View, event: MotionEvent) {
            val dy = downY - event.rawY
            if (!triggered) {
                val dx = downX - event.rawX
                if (dx * dx + dy * dy > slop * slop) view.removeCallbacks(this)
            } else if (cancelHint != (dy > cancelDistance)) {
                cancelHint = dy > cancelDistance
                callback.onKey(if (cancelHint) "语音按住取消提示" else "语音按住恢复提示")
            }
        }

        override fun finish(view: View, event: MotionEvent, held: Boolean) {
            val released = event.actionMasked == MotionEvent.ACTION_UP
            if (held) {
                if (released) KeyFeedback.get(view.context).press(view)
                callback.onKey(if (!released || cancelHint) "语音取消" else "语音完成")
            } else if (released && event.x in 0f..view.width.toFloat() && event.y in 0f..view.height.toFloat()) {
                view.performClick()
            }
        }
    }
}
