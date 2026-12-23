package com.example.offlineime

import android.content.Context
import android.util.SparseArray
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Toast
import java.util.function.IntConsumer
import java.util.function.Supplier
import kotlin.math.abs

/** One state per pointer. Rendering and accessibility stay on the native button. */
internal class KeyGestures(private val key: KeyButton) {
    private enum class State { DOWN, SWIPE_UP, HELD, TRACKPAD, FINISHED }

    private inner class Touch(val id: Int, val x: Float, val y: Float, val time: Long) : Runnable {
        var state = State.DOWN
        var rows = 0
        var steps = 0
        var repeats = 0
        var press: OrderedKeyInput.Press? = null
        var delete: KeyButton.DeleteAction? = null
        var repeating = false
        val pressed get() = state == State.DOWN || state == State.SWIPE_UP || state == State.HELD
        override fun run() = hold(this)
    }

    private val touches = SparseArray<Touch>()
    private val feedback = KeyFeedback.get(key.context)
    private val order = (key.context as? OfflineImeService)?.keyInputOrder() ?: OrderedKeyInput()
    private val slop = ViewConfiguration.get(key.context).scaledTouchSlop
    private var preview: KeyPreview? = null
    private var releasePending = false
    private val restore = Runnable {
        releasePending = false
        updatePressed()
    }

    var tap: KeyButton.TouchAction? = null
    var alternate: Runnable? = null
    var holdOnly = false
    var swipeLeft: Runnable? = null
    var swipeRight: Runnable? = null
    var trackpadVertical: IntConsumer? = null
    var sensitivity = 12
    var trackpadMove: IntConsumer? = null
    var trackpadSelection: Runnable? = null
    var repeat = false
    var delete: Supplier<KeyButton.DeleteAction>? = null
    var previewEnabled = false

    fun dispatch(event: MotionEvent): Boolean {
        if (!key.isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                down(Touch(event.getPointerId(index), event.getX(index), event.getY(index), event.eventTime))
            }
            MotionEvent.ACTION_CANCEL -> cancel()
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                val touch = touches[event.getPointerId(i)] ?: continue
                move(touch, event.getX(i), event.getY(i), event.eventTime)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val touch = touches[event.getPointerId(index)] ?: return true
                move(touch, event.getX(index), event.getY(index), event.eventTime)
                val action = when {
                    touch.state == State.SWIPE_UP -> alternate
                    touch.state == State.DOWN && !repeat -> tapAction(touch)
                    else -> null
                }
                if (touches[touch.id] === touch) finish(touch, action, true)
            }
        }
        return true
    }

    private fun down(touch: Touch) {
        touches[touch.id]?.let { finish(it, null, false) }
        if (trackpadMove != null) {
            var twoFingers = false
            for (i in 0 until touches.size()) {
                val other = touches.valueAt(i)
                if (other.state == State.DOWN || other.state == State.TRACKPAD) {
                    beginTrackpad(other)
                    twoFingers = true
                }
            }
            if (twoFingers) {
                beginTrackpad(touch)
                trackpadSelection?.run()
            }
        }
        if (touch.state == State.DOWN) {
            val press = order.begin()
            if (press.discarded) return
            touch.press = press
        }
        key.removeCallbacks(restore)
        releasePending = false
        touches.put(touch.id, touch)
        updatePressed()
        if (touch.state == State.DOWN && previewEnabled && !key.deleteKey && trackpadMove == null) {
            val glyph = key.previewGlyph()
            if (glyph.isNotEmpty()) {
                preview = (key.context as? OfflineImeService)?.keyPreview()
                preview?.show(key, touch, glyph, key.palette)
            }
        }
        feedback.press(key)
        val press = touch.press
        if (press != null && !repeat) {
            order.armEarly(press) {
                if (touches[touch.id] !== touch || touch.state != State.DOWN) return@armEarly
                touch.state = State.FINISHED
                key.removeCallbacks(touch)
                release(touch, true)
                tapAction(touch)?.run()
            }
        }
        if (repeat) order.finish(press) {
            touch.repeating = true
            touch.delete = delete?.get()
            touch.delete?.delete(true) ?: key.performClick()
        }
        if (touches[touch.id] !== touch || touch.state != State.DOWN) return
        val timeout = when {
            repeat -> 360
            holdOnly -> maxOf(800, ViewConfiguration.getLongPressTimeout())
            trackpadMove != null || alternate != null || key.isLongClickable -> ViewConfiguration.getLongPressTimeout()
            else -> return
        }
        key.postDelayed(touch, timeout.toLong())
    }

    private fun tapAction(touch: Touch): Runnable? {
        val action = tap ?: return Runnable { key.performClick() }
        return action.action(touch.x, touch.y)
    }

    private fun follow(touch: Touch, x: Float, y: Float) {
        if (key.swipeHint.isNotEmpty()) preview?.follow(key, touch, key.swipeHint, x, y)
    }

    private fun move(touch: Touch, x: Float, y: Float, now: Long) {
        if (touch.state == State.SWIPE_UP) return follow(touch, x, y)
        val dx = x - touch.x
        val dy = y - touch.y
        if (dx * dx + dy * dy > slop * slop) {
            key.removeCallbacks(touch)
            order.disarmEarly(touch.press)
        }
        val tracking = touch.state == State.TRACKPAD
        if (touch.state != State.DOWN && !tracking) return
        val distance = abs(dx)
        when {
            trackpadVertical != null && (tracking || (distance>=key.dp(20) || abs(dy)>=key.dp(24)) && now-touch.time>=45) -> {
                beginTrackpad(touch)
                val steps=(dx/key.dp(sensitivity)).toInt()
                val rows=(dy/key.dp(sensitivity*2)).toInt()
                val change=steps-touch.steps
                val vertical=rows-touch.rows
                touch.steps=steps
                touch.rows=rows
                if(vertical!=0)trackpadVertical?.accept(vertical.coerceIn(-4,4))
                if(change!=0)trackpadMove?.accept(change)
            }
            trackpadMove != null && trackpadVertical==null && !tracking && -dy >= key.dp(24) && -dy > distance -> {
                beginTrackpad(touch)
                trackpadSelection?.run()
            }
            trackpadMove != null && (tracking || (distance >= key.dp(28) && now - touch.time >= 60)) &&
                distance >= abs(dy) * 2f -> {
                beginTrackpad(touch)
                val steps = (dx / key.dp(12)).toInt()
                val change = steps - touch.steps
                touch.steps = steps
                if (change != 0) trackpadMove?.accept(change)
            }
            tracking -> Unit
            alternate != null && !holdOnly && -dy >= key.dp(if (key.swipeHint.isEmpty()) 28 else 24) && -dy > distance -> {
                touch.state = State.SWIPE_UP
                key.removeCallbacks(touch)
                follow(touch, x, y)
            }
            swipeLeft != null && distance > key.dp(30) && distance > abs(dy) -> {
                touch.state = State.FINISHED
                release(touch, false)
                order.finish(touch.press, if (dx < 0) swipeLeft else swipeRight)
            }
            distance > maxOf(key.dp(32), key.width) || abs(dy) > maxOf(key.dp(32), key.height) -> {
                touch.state = State.FINISHED
                key.removeCallbacks(touch)
                release(touch, false)
                order.finish(touch.press, null)
            }
        }
        updatePressed()
    }

    private fun beginTrackpad(touch: Touch) {
        if (touch.state == State.TRACKPAD) return
        touch.state = State.TRACKPAD
        val context = key.context
        if (context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("gesture_hints", true)) {
            val tips = context.getSharedPreferences("gesture_tips", Context.MODE_PRIVATE)
            if (!tips.getBoolean("trackpad", false)) {
                tips.edit().putBoolean("trackpad", true).apply()
                Toast.makeText(context, if(trackpadVertical!=null)"四向滑动移动光标，双指切换选择" else "左右滑动移动光标，上滑切换选择；编辑面板也可使用方向键", Toast.LENGTH_LONG).show()
            }
        }
        key.removeCallbacks(touch)
        release(touch, false)
        order.finish(touch.press, null)
        touch.press = null
    }

    private fun hold(touch: Touch) {
        if (touches[touch.id] !== touch || touch.state != State.DOWN || !key.isAttachedToWindow) return
        when {
            repeat -> {
                if (touch.repeating) touch.delete?.delete(false) ?: key.performClick()
                if (touch.state == State.DOWN && touches[touch.id] === touch) {
                    touch.repeats++
                    key.postDelayed(touch, maxOf(42, 95 - touch.repeats * 4).toLong())
                }
            }
            trackpadMove != null -> {
                beginTrackpad(touch)
                updatePressed()
            }
            else -> {
                touch.state = State.HELD
                order.finish(touch.press, alternate ?: Runnable { key.performLongClick() })
            }
        }
    }

    private fun finish(touch: Touch, action: Runnable?, released: Boolean) {
        touches.remove(touch.id)
        key.removeCallbacks(touch)
        order.disarmEarly(touch.press)
        if (!released || touch.pressed) release(touch, released) else updatePressed()
        order.finish(touch.press, action)
    }

    private fun release(touch: Touch, released: Boolean) {
        val delay = released && !key.deleteKey
        preview?.release(key, touch, delay)
        if (delay && !hasPressedTouch() && key.isPressed && !releasePending) {
            releasePending = true
            key.postDelayed(restore, KeyButton.RELEASE_DELAY_MS)
        }
        updatePressed()
    }

    private fun hasPressedTouch(): Boolean {
        for (i in 0 until touches.size()) if (touches.valueAt(i).pressed) return true
        return false
    }

    private fun updatePressed() { key.isPressed = releasePending || hasPressedTouch() }

    fun cancel() {
        key.removeCallbacks(restore)
        releasePending = false
        preview?.cancel(key)
        while (touches.size() > 0) finish(touches.valueAt(0), null, false)
        key.isPressed = false
    }
}
