package com.example.offlineime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import kotlin.math.roundToInt

/** Per-key layout cache. Paint and measurement scratch space are shared on the UI thread. */
internal class KeyFace(private val key: KeyButton, private val hintColor: Int) {
    private val density = key.resources.displayMetrics.density
    private fun px(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, key.resources.displayMetrics)
    private val font = key.palette.font
    private val width get() = key.width
    private val height get() = key.height
    private var resource = 0
    private var drawable: Drawable? = null
    private var tinted = false
    private var tint = 0
    val hasIcon get() = resource != 0
    var caption = ""

    private var cachedMain: String? = null
    private var cachedHint = ""
    private var mainSize = 0f
    private var mainX = 0f
    private var mainY = 0f
    private var mainAlign = Paint.Align.CENTER
    private var hintSize = 0f
    private var hintX = 0f
    private var hintY = 0f

    fun invalidate() { cachedMain = null }

    private fun needsLayout(main: String, hint: String = ""): Boolean {
        if (cachedMain == main && cachedHint == hint) return false
        cachedMain = main
        cachedHint = hint
        hintSize = 0f
        mainAlign = Paint.Align.CENTER
        return true
    }

    fun icon(id: Int, text: String) {
        caption = text
        if (resource == id) return
        resource = id
        drawable = null
        tinted = false
        invalidate()
    }

    fun fitText(label: String, preferred: Float, w: Int, h: Int) {
        var target = preferred
        val available = maxOf(key.dp(12), w - key.paddingLeft - key.paddingRight - key.dp(6))
        val vertical = maxOf(key.dp(10), h - key.paddingTop - key.paddingBottom - key.dp(4))
        primary.set(key.paint)
        primary.textSize = px(target)
        val measuredHeight = primary.heightPx(metrics)
        if (measuredHeight > vertical) target = maxOf(10f, target * vertical / measuredHeight)
        primary.textSize = px(target)
        val measured = primary.measureText(label)
        if (measured > available && measured > 0) target = maxOf(10f, target * available / measured)
        if (target > 0) key.setTextSize(TypedValue.COMPLEX_UNIT_SP, target)
    }

    fun drawIcon(canvas: Canvas) {
        val enter = resource == R.drawable.ic_key_enter
        val action = enter && caption.isNotEmpty() && caption != "换行" && caption != "回车"
        val color = key.currentTextColor
        captionPaint.typeface = if (action) key.palette.actionTypeface else key.palette.keyTypeface()
        if (action) {
            if (needsLayout(caption)) {
                captionPaint.textSize = px((font - 4).coerceIn(13f, 16f))
                captionPaint.fitWidth(caption, maxOf(key.dp(24), width - key.dp(10)))
                captionPaint.fitHeight(height - key.dp(6))
                center(captionPaint)
            }
        } else {
            val icon = drawable ?: key.context.getDrawable(resource)?.mutate()?.also {
                drawable = it
                invalidate()
            } ?: return
            if (!tinted || tint != color) {
                icon.setTint(color)
                tint = color
                tinted = true
            }
            if (needsLayout(caption)) layoutIcon(icon, enter)
            icon.draw(canvas)
        }
        if (mainSize > 0f) {
            captionPaint.color = color
            captionPaint.textSize = mainSize
            canvas.drawText(caption, mainX, mainY, captionPaint)
        }
    }

    private fun layoutIcon(icon: Drawable, enter: Boolean) {
        var iconSize = key.dp(if (enter) 22 else 21).toFloat()
        var sp = if (enter || caption.isEmpty()) 0f else maxOf(10f, font - 6)
        val maxWidth = maxOf(key.dp(24), width - key.dp(8))
        if (sp > 0) {
            captionPaint.textSize = px(sp)
            while (sp > 10 && captionPaint.measureText(caption) > maxWidth) {
                sp -= 1f
                captionPaint.textSize = px(sp)
            }
        }
        var textHeight = if (sp > 0) captionPaint.heightPx(metrics) else 0f
        var gap = if (sp > 0) key.dp(2).toFloat() else 0f
        var groupHeight = iconSize + gap + textHeight
        val available = maxOf(key.dp(16), height - key.dp(6))
        if (groupHeight > available && groupHeight > 0) {
            val factor = available / groupHeight
            iconSize *= factor
            gap *= factor
            if (sp > 0) {
                sp *= factor
                captionPaint.textSize = px(sp)
                textHeight = captionPaint.heightPx(metrics)
            }
            groupHeight = iconSize + gap + textHeight
        }
        val left = (width - iconSize) / 2f
        val top = (height - groupHeight) / 2f
        icon.setBounds(left.roundToInt(), top.roundToInt(), (left + iconSize).roundToInt(), (top + iconSize).roundToInt())
        mainSize = px(sp)
        mainX = width / 2f
        mainY = top + iconSize + gap - metrics.ascent
    }

    fun drawPunctuation(canvas: Canvas, label: String) {
        primary.typeface = key.typeface
        if (needsLayout(label)) {
            primary.textSize = px(minOf(font, 21f))
            opticalCenter(label)
        }
        drawPrimary(canvas, label)
    }

    fun drawLabels(canvas: Canvas, main: String, hint: String, stacked: Boolean) {
        primary.typeface = key.typeface
        if (needsLayout(main, hint)) {
            if (stacked) layoutStack(main, hint) else layoutLetter(main, hint)
        }
        drawPrimary(canvas, main)
        if (hintSize > 0 && hint.isNotEmpty()) {
            secondary.textAlign = if (stacked) Paint.Align.CENTER else Paint.Align.RIGHT
            secondary.color = hintColor
            secondary.textSize = hintSize
            canvas.drawText(hint, hintX, hintY, secondary)
        }
    }

    private fun drawPrimary(canvas: Canvas, main: String) {
        primary.textAlign = mainAlign
        primary.color = key.currentTextColor
        primary.textSize = mainSize
        canvas.drawText(main, mainX, mainY, primary)
    }

    private fun layoutLetter(main: String, hint: String) {
        // Keep the primary baseline independent of the optional corner hint.
        primary.textSize = px(font)
        primary.fitWidth(main, width - key.dp(4) * 2)
        primary.fitHeight(height - key.dp(10))
        if (KeyButton.isOpticalPunctuation(main)) opticalCenter(main) else center(primary)
        if (hint.isNotEmpty()) {
            hintSize = px(if (key.palette.tablet) 12f else 10f)
            secondary.textSize = hintSize
            secondary.getFontMetrics(hintMetrics)
            hintX = width - 4.5f * density
            hintY = 3.5f * density - hintMetrics.ascent
        }
    }

    private fun layoutStack(main: String, hint: String) {
        primary.textSize = px(if (main.length >= 3) minOf(font * .88f, 17f) else font)
        secondary.textSize = px((font * .50f).coerceIn(9f, 10.5f))
        val availableWidth = maxOf(1, width - key.dp(6) * 2)
        val widest = maxOf(primary.measureText(main), if (hint.isEmpty()) 0f else secondary.measureText(hint))
        if (widest > availableWidth) {
            val factor = availableWidth / widest
            primary.textSize *= factor
            secondary.textSize *= factor
        }
        val available = maxOf(1, height - key.dp(12))
        if (hint.isEmpty()) {
            primary.fitHeight(available)
            center(primary)
            return
        }
        var mainHeight = primary.heightPx(metrics)
        var hintHeight = secondary.heightPx(hintMetrics)
        var gap = 2.5f * density
        var groupHeight = hintHeight + gap + mainHeight
        if (groupHeight > available) {
            val factor = available / groupHeight
            primary.textSize *= factor
            secondary.textSize *= factor
            gap *= factor
            mainHeight = primary.heightPx(metrics)
            hintHeight = secondary.heightPx(hintMetrics)
            groupHeight = hintHeight + gap + mainHeight
        }
        val top = (height - groupHeight) / 2f
        mainSize = primary.textSize
        mainX = width / 2f
        mainY = top + hintHeight + gap - metrics.ascent
        hintSize = secondary.textSize
        hintX = width / 2f
        hintY = top - hintMetrics.ascent
    }

    private fun center(paint: Paint) {
        mainSize = paint.textSize
        mainX = width / 2f
        mainY = (height - metrics.ascent - metrics.descent) / 2f
    }

    private fun opticalCenter(main: String) {
        mainSize = primary.textSize
        mainAlign = Paint.Align.LEFT
        primary.textAlign = mainAlign
        primary.getTextBounds(main, 0, main.length, bounds)
        mainX = (width - bounds.width()) / 2f - bounds.left
        mainY = (height + bounds.height()) / 2f - bounds.bottom
    }

    private fun Paint.fitWidth(text: String, available: Int) {
        val limit = maxOf(1, available)
        val measured = measureText(text)
        if (measured > limit) textSize = textSize * limit / measured
    }

    private fun Paint.fitHeight(available: Int) {
        val limit = maxOf(1, available)
        val measured = heightPx(metrics)
        if (measured > limit) {
            textSize = textSize * limit / measured
            getFontMetrics(metrics)
        }
    }

    private fun Paint.heightPx(result: Paint.FontMetrics): Float {
        getFontMetrics(result)
        return result.descent - result.ascent
    }

    private companion object {
        val primary = Paint(Paint.ANTI_ALIAS_FLAG)
        val secondary = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF }
        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        val metrics = Paint.FontMetrics()
        val hintMetrics = Paint.FontMetrics()
        val bounds = Rect()
    }
}
