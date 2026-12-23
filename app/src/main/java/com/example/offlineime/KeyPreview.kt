package com.example.offlineime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.PopupWindow
import android.widget.TextView

/** One touch-transparent floating key preview bubble per IME window. */
internal class KeyPreview {
    companion object {
        private val LEFT: Int = Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
    }

    private val handler: Handler = Handler(Looper.getMainLooper())
    private val hide: Runnable = Runnable { dismiss() }
    private val popup: PopupWindow
    private val glyph: TextView
    private val bubble: BubbleDrawable
    private val displayFrame: Rect = Rect()
    private val anchorPosition = IntArray(2)
    private var anchor: KeyButton? = null
    private var owner: Any? = null
    private var theme: KeyboardTheme? = null
    private var text: String = ""
    private var accented: Boolean = false
    private var lastX: Int = 0
    private var lastY: Int = 0
    private var lastWidth: Int = 0
    private var lastHeight: Int = 0

    /** Soft floating bubble with subtle shadow and smooth bottom teardrop pointer. */
    private class BubbleDrawable : Drawable {
        private val fillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path: Path = Path()
        private val cardRect: RectF = RectF()
        private val density: Float
        private var fillColor: Int = Color.WHITE
        private var strokeColor: Int = Color.TRANSPARENT
        private var shadowColor: Int = 0x24000000
        private var cornerRadius: Float = 0f
        private var strokeWidth: Float = 0f
        private var showTail: Boolean = true

        constructor(density: Float) {
            this.density = density
            fillPaint.setStyle(Paint.Style.FILL)
            strokePaint.setStyle(Paint.Style.STROKE)
            shadowPaint.setStyle(Paint.Style.FILL)
        }

        fun configure(
            fillColor: Int,
            strokeColor: Int,
            strokeWidth: Float,
            shadowColor: Int,
            cornerRadius: Float,
            showTail: Boolean,
        ) {
            this.fillColor = fillColor
            this.strokeColor = strokeColor
            this.strokeWidth = strokeWidth
            this.shadowColor = shadowColor
            this.cornerRadius = cornerRadius
            this.showTail = showTail
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            val b: Rect = getBounds()
            if (b.width() <= 0 || b.height() <= 0) return
            val padX: Float = 3f * density
            val padTop: Float = 2f * density
            val tailH: Float = (if (showTail) 6f * density else 0f)
            val padBottom: Float = 4f * density
            val left: Float = b.left + padX
            val top: Float = b.top + padTop
            val right: Float = b.right - padX
            val bottom: Float = b.bottom - padBottom - tailH
            val r: Float = Math.min(cornerRadius, Math.min(right - left, bottom - top) * 0.45f)
            val cx: Float = (left + right) * 0.5f
            val neckHalf: Float = Math.min((right - left) * 0.22f, 9f * density)
            path.rewind()
            if (showTail && bottom > top + r * 2f) {
                val c = .31f * r
                path.moveTo(left + r, top)
                path.lineTo(right - r, top)
                path.cubicTo(right - c, top, right, top + c, right, top + r)
                path.lineTo(right, bottom - r)
                path.cubicTo(right, bottom - c, right - c, bottom, right - r, bottom)
                path.lineTo(cx + neckHalf, bottom)
                path.quadTo(cx + neckHalf * 0.45f, bottom + tailH * 0.15f, cx, bottom + tailH)
                path.quadTo(cx - neckHalf * 0.45f, bottom + tailH * 0.15f, cx - neckHalf, bottom)
                path.lineTo(left + r, bottom)
                path.cubicTo(left + c, bottom, left, bottom - c, left, bottom - r)
                path.lineTo(left, top + r)
                path.cubicTo(left, top + c, left + c, top, left + r, top)
                path.close()
            } else {
                cardRect.set(left, top, right, bottom)
                path.addRoundRect(cardRect, r, r, Path.Direction.CW)
            }
            val save: Int = canvas.save()
            canvas.translate(0f, 2f * density)
            shadowPaint.setColor(KeyboardTheme.withAlpha(shadowColor, Color.alpha(shadowColor) / 3))
            shadowPaint.setStrokeWidth(4f * density)
            shadowPaint.setStyle(Paint.Style.FILL_AND_STROKE)
            canvas.drawPath(path, shadowPaint)
            shadowPaint.setColor(shadowColor)
            shadowPaint.setStyle(Paint.Style.FILL)
            canvas.drawPath(path, shadowPaint)
            canvas.restoreToCount(save)
            fillPaint.setColor(fillColor)
            canvas.drawPath(path, fillPaint)
            if (strokeWidth > 0f && Color.alpha(strokeColor) > 0) {
                strokePaint.setColor(strokeColor)
                strokePaint.setStrokeWidth(strokeWidth)
                canvas.drawPath(path, strokePaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.setAlpha(alpha)
            invalidateSelf()
        }

        override fun setColorFilter(filter: ColorFilter?) {
            fillPaint.setColorFilter(filter)
            invalidateSelf()
        }

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    constructor(context: Context) {
        val density: Float = context.resources.displayMetrics.density
        bubble = BubbleDrawable(density)
        glyph = TextView(context)
        glyph.setGravity(Gravity.CENTER)
        glyph.setSingleLine(true)
        glyph.setIncludeFontPadding(false)
        glyph.setPadding(0, 0, 0, Math.round(7f * density))
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        glyph.setBackground(bubble)
        popup = PopupWindow(glyph, 0, 0, false)
        popup.setTouchable(false)
        popup.setAnimationStyle(0)
        popup.setAttachedInDecor(false)
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED)
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        popup.setOnDismissListener({
            handler.removeCallbacks(hide)
            anchor = null
            owner = null
        })
    }

    fun show(key: KeyButton, press: Any, value: String, palette: KeyboardTheme) {
        if (!key.isShown() || key.windowToken == null || value.isEmpty()) return
        handler.removeCallbacks(hide)
        if (theme != palette || accented) {
            theme = palette
            accented = false
            applyPalette(false)
        }
        position(key, value, false, 0f, 0f)
        if (popup.isShowing()) {
            anchor = key
            owner = press
        }
    }

    fun follow(key: KeyButton, press: Any, value: String, x: Float, y: Float) {
        if (anchor == key && owner === press) {
            if (!accented && theme != null) {
                accented = true
                applyPalette(true)
            }
            position(key, value, true, x, y)
        }
    }

    private fun applyPalette(swipeAccent: Boolean) {
        val theme = theme ?: return
        val density: Float = glyph.resources.displayMetrics.density
        val fill: Int =
            (if (theme.isDark) CandidateHeaderView.blendColor(theme.key, 0xffffffff.toInt(), 0.08f)
            else theme.key)
        val border: Int = (if (swipeAccent) theme.accent else theme.keyBorder)
        val strokePx: Float = ((if (swipeAccent) 1.4f else 0.75f)) * density
        val shadow: Int = (if (theme.isDark) 0x48000000 else 0x1e0f172a)
        bubble.configure(
            fill,
            border,
            strokePx,
            shadow,
            dp(Math.max(12f, theme.radius + 4f)).toFloat(),
            !swipeAccent,
        )
        glyph.setPadding(0, 0, 0, Math.round(((if (swipeAccent) 3f else 8f)) * density))
        glyph.setTypeface(theme.keyTypeface())
        glyph.setTextColor(
            KeyboardTheme.readableText((if (swipeAccent) theme.accent else theme.text), fill)
        )
    }

    fun release(key: KeyButton, press: Any, delayed: Boolean) {
        if (anchor != key || owner !== press) return
        if (delayed) handler.postDelayed(hide, KeyButton.RELEASE_DELAY_MS) else dismiss()
    }

    fun cancel(key: KeyButton) {
        if (anchor == key) dismiss()
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        anchor = null
        owner = null
        if (popup.isShowing()) popup.dismiss()
    }

    private fun position(key: KeyButton, value: String, follow: Boolean, x: Float, y: Float) {
        key.getWindowVisibleDisplayFrame(displayFrame)
        key.getLocationOnScreen(anchorPosition)
        val inset: Int = dp(6f)
        val height: Int = dp((if (follow) 52f else 58f))
        if (displayFrame.width() <= 2 * inset || displayFrame.height() < height + 2 * inset) {
            dismiss()
            return
        }
        val width: Int =
            Math.min(
                displayFrame.width() - 2 * inset,
                Math.min(dp(96f), Math.max(dp(58f), key.getWidth() + dp(16f))),
            )
        var left: Int =
            Math.round(anchorPosition[0] + ((if (follow) x else key.getWidth() / 2f)) - width / 2f)
        var top: Int =
            Math.round(anchorPosition[1] + ((if (follow) y - dp(10f) else 0f)) - height + dp(2f))
        left =
            Math.max(displayFrame.left + inset, Math.min(left, displayFrame.right - inset - width))
        top =
            Math.max(displayFrame.top + inset, Math.min(top, displayFrame.bottom - inset - height))
        val offsetX: Int = left - anchorPosition[0]
        val offsetY: Int = top - anchorPosition[1] - key.getHeight()
        if (text != value || lastWidth != width) {
            text = value
            val length: Int = value.codePointCount(0, value.length)
            glyph.setTextSize((if (length >= 4) 17f else (if (length >= 3) 20f else 28f)))
            glyph.setText(value)
        }
        try {
            if (!popup.isShowing()) {
                popup.setWidth(width)
                popup.setHeight(height)
                popup.showAsDropDown(key, offsetX, offsetY, LEFT)
            } else if (
                anchor != key ||
                    offsetX != lastX ||
                    offsetY != lastY ||
                    width != lastWidth ||
                    height != lastHeight
            ) {
                popup.update(key, offsetX, offsetY, width, height)
            }
        } catch (unavailableWindow: WindowManager.BadTokenException) {
            dismiss()
        } catch (unavailableWindow: IllegalStateException) {
            dismiss()
        }
        lastX = offsetX
        lastY = offsetY
        lastWidth = width
        lastHeight = height
    }

    private fun dp(size: Float): Int = Math.round(size * glyph.resources.displayMetrics.density)
}
