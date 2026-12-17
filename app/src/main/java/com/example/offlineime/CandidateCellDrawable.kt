package com.example.offlineime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Subtle dividers, rounded press highlights, and primary-candidate emphasis for candidate cells.
 */
internal class CandidateCellDrawable : Drawable {
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect: RectF = RectF()
    private val dividerColor: Int
    private val pressedColor: Int
    private val highlightColor: Int
    private val indicatorColor: Int
    private val grid: Boolean
    private val emphasized: Boolean
    private val density: Float
    private var pressed: Boolean = false

    constructor(
        dividerColor: Int,
        pressedColor: Int,
        grid: Boolean,
        density: Float,
    ) : this(
        dividerColor,
        pressedColor,
        Color.TRANSPARENT,
        Color.TRANSPARENT,
        false,
        grid,
        density,
    ) {}

    constructor(
        dividerColor: Int,
        pressedColor: Int,
        highlightColor: Int,
        indicatorColor: Int,
        emphasized: Boolean,
        grid: Boolean,
        density: Float,
    ) {
        this.dividerColor = dividerColor
        this.pressedColor = pressedColor
        this.highlightColor = highlightColor
        this.indicatorColor = indicatorColor
        this.emphasized = emphasized
        this.grid = grid
        this.density = density
    }

    override fun draw(canvas: Canvas) {
        val bounds: Rect = getBounds()
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        if (pressed) {
            paint.setStyle(Paint.Style.FILL)
            paint.setColor(pressedColor)
            val padX: Float = ((if (grid) 2f else 3f)) * density
            val padY: Float = ((if (grid) 2f else 5f)) * density
            rect.set(
                bounds.left + padX,
                bounds.top + padY,
                bounds.right - padX,
                bounds.bottom - padY,
            )
            canvas.drawRoundRect(rect, 9f * density, 9f * density, paint)
        } else if (emphasized && Color.alpha(highlightColor) > 0) {
            paint.setStyle(Paint.Style.FILL)
            paint.setColor(highlightColor)
            val padX: Float = ((if (grid) 2f else 3f)) * density
            val padY: Float = ((if (grid) 2f else 6f)) * density
            rect.set(
                bounds.left + padX,
                bounds.top + padY,
                bounds.right - padX,
                bounds.bottom - padY,
            )
            canvas.drawRoundRect(rect, 9f * density, 9f * density, paint)
            if (!grid && Color.alpha(indicatorColor) > 0) {
                val barWidth: Float = Math.min(rect.width() * 0.45f, 18f * density)
                val barHeight: Float = 2f * density
                val cx: Float = rect.centerX()
                val barBottom: Float = bounds.bottom - 3f * density
                paint.setColor(indicatorColor)
                rect.set(
                    cx - barWidth * 0.5f,
                    barBottom - barHeight,
                    cx + barWidth * 0.5f,
                    barBottom,
                )
                canvas.drawRoundRect(rect, barHeight * 0.5f, barHeight * 0.5f, paint)
            }
        }
        paint.setStyle(Paint.Style.STROKE)
        paint.setColor(dividerColor)
        paint.setStrokeWidth(Math.max(1f, 0.75f * density))
        val inset: Float = ((if (grid) 6f else 14f)) * density
        val right: Float = bounds.right - paint.getStrokeWidth() / 2f
        canvas.drawLine(right, bounds.top + inset, right, bounds.bottom - inset, paint)
        if (grid) {
            val bottom: Float = bounds.bottom - paint.getStrokeWidth() / 2f
            canvas.drawLine(
                bounds.left + 6f * density,
                bottom,
                bounds.right - 6f * density,
                bottom,
                paint,
            )
        }
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(states: IntArray): Boolean {
        var next: Boolean = false
        for (state in states) if (state == android.R.attr.state_pressed) {
            next = true
            break
        }
        if (next == pressed) return false
        pressed = next
        invalidateSelf()
        return true
    }

    override fun setAlpha(alpha: Int) {
        paint.setAlpha(alpha)
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.setColorFilter(filter)
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
