package com.example.offlineime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.widget.TextView
import java.util.function.Consumer

/** Observes touch snapshots while TextView retains click, long-click and cancellation handling. */
internal class TouchTrackingTextView : TextView {
    private var touchObserver: Consumer<MotionEvent>? = null
    private var opticalCentering: Boolean = false
    private val opticalBounds: Rect = Rect()
    private val opticalPaint: Paint = Paint()

    constructor(context: Context) : super(context) {}

    fun setTouchObserver(observer: Consumer<MotionEvent>) {
        touchObserver = observer
    }

    fun setOpticalCentering(enabled: Boolean) {
        if (opticalCentering != enabled) {
            opticalCentering = enabled
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (opticalCentering) {
            val seq: CharSequence? = getText()
            if (seq != null && KeyButton.isOpticalPunctuation(seq.toString())) {
                val text: String = seq.toString()
                opticalPaint.set(getPaint())
                opticalPaint.setColor(getCurrentTextColor())
                opticalPaint.setTextAlign(Paint.Align.LEFT)
                opticalPaint.getTextBounds(text, 0, text.length, opticalBounds)
                if (!opticalBounds.isEmpty()) {
                    // A centered single-line TextView can scroll its text layout horizontally.
                    // Draw in the visible part of that canvas, including its vertical scroll.
                    val x: Float = getScrollX() + getWidth() / 2f - opticalBounds.exactCenterX()
                    val y: Float = getScrollY() + getHeight() / 2f - opticalBounds.exactCenterY()
                    canvas.drawText(text, x, y, opticalPaint)
                    return
                }
            }
        }
        super.onDraw(canvas)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (isEnabled() && onFilterTouchEventForSecurity(event) && touchObserver != null)
            touchObserver?.accept(event)
        return super.dispatchTouchEvent(event)
    }

    /** Shared entry point for ordinary taps, custom drag handles and accessibility actions. */
    override fun performClick(): Boolean = super.performClick()
}
