package com.example.offlineime

import android.content.SharedPreferences
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt

/** Track the last applied position separately from the origin used for tap and dock decisions. */
internal class FloatingDrag(private val control: Control, private val threshold: Int) {
    enum class Control { TOOLBAR, HANDLE, RESIZE }
    enum class Finish { NONE, CLICK, SAVE, SAVE_DOWN }

    private var tracking = false
    private var moved = false
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    var dx = 0f
        private set
    var dy = 0f
        private set

    fun start(x: Float, y: Float) {
        tracking = true
        moved = false
        lastX = x
        lastY = y
        startY = y
    }

    fun move(x: Float, y: Float): Boolean {
        if (!tracking) return false
        dx = x - lastX
        dy = y - lastY
        if (control == Control.RESIZE) {
            if (abs(dx) < threshold && abs(dy) < threshold) return false
        } else if (!moved && dx * dx + dy * dy <= threshold * threshold) return false
        moved = true
        lastX = x
        lastY = y
        return true
    }

    fun finish(y: Float, canceled: Boolean): Finish {
        if (!tracking) return Finish.NONE
        tracking = false
        return when {
            !moved -> if (canceled) Finish.NONE else Finish.CLICK
            !canceled && control == Control.HANDLE && y > startY -> Finish.SAVE_DOWN
            else -> Finish.SAVE
        }
    }

    companion object {
        @JvmStatic fun shouldDock(draggedDown: Boolean, bottomDp: Int) = draggedDown && bottomDp <= 6

        @JvmStatic fun bind(view: View, control: Control, settings: SharedPreferences) {
            val service = view.context as OfflineImeService
            val resize = control == Control.RESIZE
            val threshold = ((if (resize) 8 else 6) * view.resources.displayMetrics.density).roundToInt()
            val drag = FloatingDrag(control, threshold)
            // Rebuilding the IME for every resize delta detaches the active touch target.
            var widthDelta = 0f
            var heightDelta = 0f
            view.setOnTouchListener { v, event ->
                if (control == Control.TOOLBAR && !KeyboardPlacement.floating(service, settings)) {
                    return@setOnTouchListener false
                }
                if (KeyboardPlacement.pad(service) && settings.getBoolean("pad_lock",false)) {
                    if (event.actionMasked==MotionEvent.ACTION_UP) v.performClick()
                    return@setOnTouchListener true
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        widthDelta=0f
                        heightDelta=0f
                        drag.start(event.rawX,event.rawY)
                    }
                    MotionEvent.ACTION_MOVE -> if (drag.move(event.rawX, event.rawY)) {
                        if (resize) {
                            widthDelta+=drag.dx
                            heightDelta+=drag.dy
                            service.previewResize(widthDelta,heightDelta)
                        }
                        else service.moveFloatingKeyboard(drag.dx, drag.dy)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if(resize)service.previewResize(0f,0f)
                        when (val end = drag.finish(event.rawY, event.actionMasked == MotionEvent.ACTION_CANCEL)) {
                            Finish.NONE -> Unit
                            Finish.CLICK -> v.performClick()
                            Finish.SAVE, Finish.SAVE_DOWN -> {
                                if(resize && event.actionMasked==MotionEvent.ACTION_UP)
                                    service.resizeFloatingKeyboard(widthDelta,heightDelta)
                                service.finishFloatingDrag(resize, end == Finish.SAVE_DOWN)
                            }
                        }
                    }
                }
                true
            }
        }
    }
}
