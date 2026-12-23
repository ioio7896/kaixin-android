package com.example.offlineime

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Draws the same key faces in the IME and the settings preview. */
internal class KeyCapDrawable(private val theme: KeyboardTheme, private val density: Float) : Drawable() {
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
    private val floating = theme.keyStyle == KeyboardTheme.STYLE_FLOAT
    private val ceramic = theme.keyStyle == KeyboardTheme.STYLE_CERAMIC
    private val glass = theme.keyStyle == KeyboardTheme.STYLE_GLASS
    private val mechanical = theme.keyStyle == KeyboardTheme.STYLE_MECHANICAL
    private val shape = Path()
    private var glaze: Shader? = null
    private var glazeColor = 0
    private var glazeHeight = 0f

    private fun drawSurface(canvas: Canvas, r: Float) {
        if (!floating && !ceramic || r == 0f) {
            canvas.drawRoundRect(face, r, r, paint)
            return
        }
        // Extended cubic corners ease the straight sides into the curve.
        val l = face.left
        val t = face.top
        val b = face.bottom
        val x = face.right
        val d = minOf(r * 1.36f, face.width()/2, face.height()/2)
        val c = d * .31f
        shape.rewind()
        shape.moveTo(l+d,t)
        shape.lineTo(x-d,t)
        shape.cubicTo(x-c,t,x,t+c,x,t+d)
        shape.lineTo(x,b-d)
        shape.cubicTo(x,b-c,x-c,b,x-d,b)
        shape.lineTo(l+d,b)
        shape.cubicTo(l+c,b,l,b-c,l,b-d)
        shape.lineTo(l,t+d)
        shape.cubicTo(l,t+c,l+c,t,l+d,t)
        shape.close()
        canvas.drawPath(shape,paint)
    }

    init {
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
            theme.pressOverride ?: if (theme.skinId == "cloud" && !functionKey && !theme.hasCustomLetterColor && !theme.isBorderless())
                (if (theme.isDark) 0xff484e5b.toInt() else 0xffdce5fc.toInt())
            else KeyboardTheme.mix(
                (if (functionKey) theme.function else theme.key),
                theme.accent,
                (if (theme.isDark) 0.30 else 0.18),
            )
        val border: Int =
            (if (theme.isSculpted() || theme.isSoftFlat() && theme.hasCustomBackground)
                theme.keyBorder
            else Color.TRANSPARENT)
        setStyle(
            if (glass) KeyboardTheme.withAlpha(normal, if (theme.hasCustomBackground) 176 else 209) else normal,
            pressed,
            if (mechanical) KeyboardTheme.mix(normal, Color.BLACK, .32) else theme.keyShadow,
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
            if (glass) KeyboardTheme.withAlpha(normal, if (theme.hasCustomBackground) 176 else 209) else normal,
            pressed,
            if (mechanical) KeyboardTheme.mix(normal, Color.BLACK, .32) else theme.keyShadow,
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
        borderColor = if (glass) 0x66ffffff else border
        highlightColor = highlight
        ringColor = ring
        this.ringWidth = ringWidth
        invalidateSelf()
    }

    fun faceOffset(pressed: Boolean): Float =
        lipHeight(getBounds().height()) * ((if (pressed) 0.85f * theme.motion.coerceAtMost(1f) - .5f else -.5f))

    private fun lipHeight(height: Int): Float =
        minOf(height * .2f, theme.depth * density * when {
            floating -> .7f
            ceramic -> 1f
            mechanical -> 3f
            theme.isSculpted() -> 1.5f
            else -> 0f
        })

    override fun draw(canvas: Canvas) {
        val bounds: Rect = getBounds()
        if (bounds.isEmpty()) return
        val lip: Float = lipHeight(bounds.height())
        val shift: Float = (if (pressed) lip * 0.85f * theme.motion.coerceAtMost(1f) else 0f)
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
                Math.min(radiusDp * (if (mechanical) .48f else if (ceramic) 1.3f else 1f) * density, Math.min(face.width(), face.height()) * limit),
            )
        paint.setStyle(Paint.Style.FILL)
        if (lip > 0f && !pressed) {
            setColor(KeyboardTheme.withAlpha(lipColor, (theme.shadow * (if (floating) 260 else 510)).toInt().coerceIn(0,255)))
            face.offset(0f, lip)
            drawSurface(canvas, radius)
            face.offset(0f, -lip)
        }
        setColor(if (pressed) pressedColor else normalColor)
        paint.alpha = (paint.alpha * theme.opacity).toInt()
        if (ceramic && !pressed && face.height() > 0f) {
            if (glaze == null || glazeColor != normalColor || glazeHeight != face.height()) {
                glazeColor = normalColor
                glazeHeight = face.height()
                glaze = LinearGradient(0f,face.top,0f,face.bottom,
                    KeyboardTheme.mix(normalColor, Color.WHITE, .09),
                    KeyboardTheme.mix(normalColor, Color.BLACK, .055), Shader.TileMode.CLAMP)
            }
            paint.shader = glaze
        }
        if (paint.alpha > 0) drawSurface(canvas, radius)
        paint.shader = null
        paint.setStyle(Paint.Style.STROKE)
        val strokeWidth: Float = (if (ringWidth > 0f) ringWidth else Math.max(1f, 0.55f * density))
        setColor((if (ringWidth > 0f) ringColor else if (theme.border > 0f && !theme.isBorderless()) KeyboardTheme.withAlpha(theme.text, (255 * theme.border).toInt()) else borderColor))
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
        if (!floating && lip > 0f && !pressed && face.width() > 2f * inset && Color.alpha(highlightColor) > 0) {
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
