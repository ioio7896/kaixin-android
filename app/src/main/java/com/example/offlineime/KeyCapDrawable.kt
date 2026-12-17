package com.example.offlineime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Draws the same key faces in the IME and the settings preview. */
internal class KeyCapDrawable : Drawable {
    private val theme: KeyboardTheme
    private val density: Float
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val face: RectF = RectF()
    private val outline: RectF = RectF()
    private var radiusDp: Float = 0f
    private var normalColor: Int = 0
    private var pressedColor: Int = 0
    private var lipColor: Int = 0
    private var borderColor: Int = 0
    private var highlightColor: Int = 0
    private var ringColor: Int = 0
    private var ringWidth: Float = 0f
    private var alpha: Int = 255
    private var pressed: Boolean = false

    constructor(theme: KeyboardTheme, density: Float) {
        this.theme = theme
        this.density = density
        radiusDp = theme.radius
        paint.setStrokeCap(Paint.Cap.ROUND)
    }

    fun setRadius(radiusDp: Float) {
        this.radiusDp = radiusDp
        invalidateSelf()
    }

    fun setNormalStyle(functionKey: Boolean, spaceKey: Boolean) {
        var normal: Int = (if (functionKey) theme.functionSurface else theme.keySurface)
        if (theme.isBorderless()) {
            if (!functionKey && theme.hasCustomLetterColor) {
                normal =
                    KeyboardTheme.withAlpha(
                        theme.key,
                        (if (theme.hasCustomBackground) 0xc8 else 0xdc),
                    )
            } else if (functionKey && theme.hasCustomFunctionColor) {
                normal =
                    KeyboardTheme.withAlpha(
                        theme.function,
                        (if (theme.hasCustomBackground) 0xc0 else 0xdc),
                    )
            } else {
                normal =
                    (if (spaceKey || functionKey)
                        KeyboardTheme.withAlpha(theme.function, (if (spaceKey) 0x80 else 0x58))
                    else Color.TRANSPARENT)
            }
        }
        val pressed: Int =
            KeyboardTheme.mix(
                (if (functionKey) theme.function else theme.key),
                theme.accent,
                (if (theme.isDark) 0.30 else 0.18),
            )
        val border: Int =
            (if (theme.isSculpted() || theme.isSoftFlat() && theme.hasCustomBackground)
                theme.keyBorder
            else Color.TRANSPARENT)
        setStyle(
            normal,
            pressed,
            theme.keyShadow,
            border,
            theme.keyHighlight,
            Color.TRANSPARENT,
            0f,
        )
    }

    fun setAccentStyle() {
        setStyle(
            theme.accent,
            theme.accentPressed,
            theme.accentShadow,
            Color.TRANSPARENT,
            0x26ffffff,
            Color.TRANSPARENT,
            0f,
        )
    }

    fun setSelectedStyle(normal: Int, pressed: Int, locked: Boolean) {
        setStyle(
            normal,
            pressed,
            theme.keyShadow,
            theme.keyBorder,
            Color.TRANSPARENT,
            theme.accent,
            (if (locked) 1.5f * density else 0f),
        )
    }

    private fun setStyle(
        normal: Int,
        pressed: Int,
        lip: Int,
        border: Int,
        highlight: Int,
        ring: Int,
        ringWidth: Float,
    ) {
        normalColor = normal
        pressedColor = pressed
        lipColor = lip
        borderColor = border
        highlightColor = highlight
        ringColor = ring
        this.ringWidth = ringWidth
        invalidateSelf()
    }

    fun faceOffset(pressed: Boolean): Float =
        lipHeight(getBounds().height()) * ((if (pressed) 0.35f else -0.5f))

    private fun lipHeight(height: Int): Float =
        (if (theme.isSculpted()) Math.min(1.5f * density, height * 0.20f) else 0f)

    override fun draw(canvas: Canvas) {
        val bounds: Rect = getBounds()
        if (bounds.isEmpty()) return
        val lip: Float = lipHeight(bounds.height())
        val shift: Float = (if (pressed) lip * 0.85f else 0f)
        face.set(
            bounds.left.toFloat(),
            bounds.top + shift,
            bounds.right.toFloat(),
            bounds.bottom - lip + shift,
        )
        val limit: Float = (if (theme.isSoftFlat()) 0.34f else 0.28f)
        val radius: Float =
            Math.max(
                0f,
                Math.min(radiusDp * density, Math.min(face.width(), face.height()) * limit),
            )
        paint.setStyle(Paint.Style.FILL)
        if (lip > 0f && !pressed) {
            // Keep the underside out of the translucent face so wallpaper can show through it.
            val save: Int = canvas.save()
            canvas.clipRect(
                bounds.left.toFloat(),
                face.bottom,
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
            )
            setColor(lipColor)
            canvas.drawRoundRect(
                bounds.left.toFloat(),
                bounds.top + lip,
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
                radius,
                radius,
                paint,
            )
            canvas.restoreToCount(save)
        }
        setColor((if (pressed) pressedColor else normalColor))
        if (paint.getAlpha() > 0) canvas.drawRoundRect(face, radius, radius, paint)
        paint.setStyle(Paint.Style.STROKE)
        val strokeWidth: Float = (if (ringWidth > 0f) ringWidth else Math.max(1f, 0.55f * density))
        setColor((if (ringWidth > 0f) ringColor else borderColor))
        if (paint.getAlpha() > 0 && face.width() > strokeWidth && face.height() > strokeWidth) {
            val half: Float = strokeWidth * 0.5f
            outline.set(face)
            outline.inset(half, half)
            paint.setStrokeWidth(strokeWidth)
            canvas.drawRoundRect(
                outline,
                Math.max(0f, radius - half),
                Math.max(0f, radius - half),
                paint,
            )
        }
        val inset: Float = radius + density
        if (lip > 0f && !pressed && face.width() > 2f * inset && Color.alpha(highlightColor) > 0) {
            setColor(highlightColor)
            paint.setStrokeWidth(Math.max(1f, 0.65f * density))
            val y: Float = face.top + Math.max(1f, density)
            canvas.drawLine(face.left + inset, y, face.right - inset, y, paint)
        }
    }

    private fun setColor(color: Int) {
        paint.setColor(color)
        paint.setAlpha(Color.alpha(color) * alpha / 255)
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(states: IntArray): Boolean {
        var next: Boolean = false
        for (state in states) {
            if (state == android.R.attr.state_pressed) {
                next = true
                break
            }
        }
        if (next == pressed) return false
        pressed = next
        invalidateSelf()
        return true
    }

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.setColorFilter(filter)
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
