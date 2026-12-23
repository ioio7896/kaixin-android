package com.example.offlineime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import java.util.function.IntConsumer
import java.util.function.Supplier
import kotlin.math.roundToInt

/** Native key. Gesture ownership and cached custom drawing live in separate components. */
internal class KeyButton(
    context: Context, value: String?, private val functionKey: Boolean, internal val palette: KeyboardTheme
) : Button(context) {
    constructor(context: Context) : this(context, "", false, KeyboardTheme.from(context, false))

    fun interface TouchAction { fun action(x: Float, y: Float): Runnable? }
    fun interface DeleteAction { fun delete(first: Boolean) }

    private val label = value.orEmpty()
    private val spaceKey = label == "空格" || label.startsWith("Space")
    private val optical = isOpticalPunctuation(label)
    private val density = resources.displayMetrics.density
    private val stacked = label.indexOf('\n') in 1 until label.lastIndex
    private var secondary = if (stacked) label.substringBefore('\n') else ""
    private var main = if (stacked) label.substringAfter('\n') else label
    private var secondaryVisible = true
    private var displayedLetter: Char? = null
    private var input = '\u0000'
    private var side = 0
    private var shiftState = -1
    private val cap = KeyCapDrawable(palette, density)
    private val face = KeyFace(this, palette.keySecondaryForeground(functionKey, spaceKey))
    private val gestures = KeyGestures(this)
    internal var deleteKey = label == "⌫" || label == "退格" || label == "删除"
        private set
    internal var swipeHint = ""
        private set

    init {
        text = if (stacked || optical) "" else label
        setAllCaps(false)
        minHeight = 0
        minWidth = 0
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        typeface = palette.keyTypeface()
        textSize = when {
            spaceKey -> if (palette.tablet) 15f else 13f
            '\n' in label -> palette.font
            ' ' in label || label.length > 1 -> maxOf(11f, palette.font - 5f)
            else -> palette.font
        }
        clearEmphasized()
        background = cap
        elevation = 0f
        contentDescription = description()
        when (label) {
            "⇧" -> face.icon(R.drawable.ic_key_shift, "")
            "⌫" -> face.icon(R.drawable.ic_key_backspace, "")
            "回车" -> face.icon(R.drawable.ic_key_enter, "换行")
        }
        if (face.hasIcon) text = ""
        isFocusable = true
        stateListAnimator = null
    }

    internal fun dp(value: Int) = (value * density).roundToInt()
    internal fun previewGlyph() = if (face.hasIcon) "" else main
    fun setTouchAction(action: TouchAction?) { gestures.tap = action }
    fun setInputLetter(value: Char) { input = value }
    fun inputLetter() = input
    fun setSplitSide(value: Int) { side = value }
    fun splitSide() = side
    fun enableKeyPreview() { gestures.previewEnabled = true }

    fun setAlternateAction(action: Runnable) {
        gestures.alternate = action
        setOnLongClickListener {
            action.run()
            true
        }
        AccessibilitySupport.longClick(this, "输入副符号")
    }

    fun setLongPressOnlyAction(action: Runnable) {
        setAlternateAction(action)
        gestures.holdOnly = true
    }

    fun setSwipeUpSymbol(symbol: String, action: Runnable) {
        swipeHint = symbol
        setAlternateAction(action)
        gestures.holdOnly = false
        text = ""
        contentDescription = description() + "，上划或长按输入 " + symbol
        invalidate()
    }

    fun setSecondaryLabelVisible(visible: Boolean) {
        if (secondaryVisible == visible) return
        secondaryVisible = visible
        invalidate()
    }

    fun setRepeatDelete() {
        deleteKey = true
        setRepeatAction()
    }

    fun setRepeatDelete(action: Supplier<DeleteAction>) {
        setRepeatDelete()
        gestures.delete = action
    }

    fun setRepeatAction() { gestures.repeat = true }

    fun setHorizontalActions(left: Runnable?, right: Runnable?) {
        gestures.swipeLeft = left
        gestures.swipeRight = right
    }

    fun setTrackpadActions(move: IntConsumer, selection: Runnable) {
        if (palette.tablet && SettingsRepository.preferences(context).getBoolean("pad_trackpad",true)) {
            gestures.sensitivity=SettingsRepository.integer(SettingsRepository.preferences(context),"pad_step",12).coerceIn(6,24)
            gestures.trackpadVertical = IntConsumer { rows ->
                val service=context as? OfflineImeService
                repeat(kotlin.math.abs(rows)){service?.onKey(if(rows>0)"↓" else "↑")}
            }
        }
        gestures.trackpadMove = move
        gestures.trackpadSelection = selection
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(AccessibilityAction(R.id.accessibility_cursor_left, "光标左移"))
                info.addAction(AccessibilityAction(R.id.accessibility_cursor_right, "光标右移"))
                info.addAction(AccessibilityAction(R.id.accessibility_selection, "切换选择模式"))
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                when (action) {
                    R.id.accessibility_cursor_left -> move.accept(-1)
                    R.id.accessibility_cursor_right -> move.accept(1)
                    R.id.accessibility_selection -> selection.run()
                    else -> return super.performAccessibilityAction(host, action, args)
                }
                return true
            }
        }
        contentDescription = description() + if(gestures.trackpadVertical!=null)"，四向滑动移动光标，双指切换选择" else "，左右滑动移动光标，上滑或双指切换选择模式"
    }

    fun setActionIcon(resource: Int, description: String?) {
        face.icon(resource, text?.toString()?.takeIf { it.isNotEmpty() } ?: face.caption)
        text = ""
        if (!description.isNullOrEmpty()) contentDescription = description
        invalidate()
    }

    fun setActionCaption(caption: String) {
        if (caption == face.caption) return
        face.caption = caption
        contentDescription = caption
        invalidate()
    }

    fun setDoubleHint(value: String, dim: Boolean) {
        alpha = if (dim) 0.48f else 1f
        if (secondary == value) return
        secondary = value
        contentDescription = "$value $main".trim()
        invalidate()
    }

    fun setLetterUppercase(uppercase: Boolean) {
        val glyph = if (uppercase) label.last().uppercaseChar() else label.last()
        if (displayedLetter == glyph) return
        displayedLetter = glyph
        main = glyph.toString()
        if (!stacked && swipeHint.isEmpty()) text = main
        contentDescription = when {
            stacked -> "$secondary\n$main"
            swipeHint.isEmpty() -> main
            else -> "$main，上划或长按输入 $swipeHint"
        }
        invalidate()
    }

    private fun description() = when {
        label == "⇧" -> "大小写切换"
        label == "⌫" -> "退格删除"
        spaceKey -> "空格"
        else -> label.replace('\n', ' ')
    }

    fun setEmphasized() {
        cap.setAccentStyle()
        setTextColor(palette.accentTextColors)
    }

    fun clearEmphasized() {
        cap.setNormalStyle(functionKey, spaceKey)
        setTextColor(palette.keyForeground(functionKey, spaceKey))
    }

    fun setShiftState(uppercase: Boolean, locked: Boolean) {
        val next = (if (uppercase) 1 else 0) + (if (locked) 2 else 0)
        if (shiftState == next) return
        shiftState = next
        isSelected = locked
        contentDescription = when {
            locked -> "大写锁定，点击解除"
            uppercase -> "下一字母大写，双击锁定大写"
            else -> "大小写切换，双击锁定大写"
        }
        if (label == "⇧") face.icon(if (locked) R.drawable.ic_key_shift_locked else R.drawable.ic_key_shift, "")
        if (!uppercase) clearEmphasized() else selectedStyle(if (locked) .36 else .18, locked)
    }

    fun setCapsLockState(locked: Boolean) {
        val next = if (locked) 1 else 0
        if (shiftState == next) return
        shiftState = next
        isSelected = locked
        contentDescription = if (locked) "大写锁定已开启，点击关闭" else "大写锁定，点击开启"
        if (locked) selectedStyle(.34, true) else clearEmphasized()
    }

    private fun selectedStyle(amount: Double, locked: Boolean) {
        val surface = KeyboardTheme.mix(palette.function, palette.accent, amount)
        cap.setSelectedStyle(surface, KeyboardTheme.mix(surface, palette.accent, .20), locked)
        setTextColor(KeyboardTheme.readableText(palette.accent, surface))
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        val lip = cap.faceOffset(isPressed)
        if (lip != 0f) canvas.translate(0f, lip)
        super.onDraw(canvas)
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        when {
            face.hasIcon -> face.drawIcon(canvas)
            stacked || swipeHint.isNotEmpty() -> {
                val hint = if (!secondaryVisible) "" else if (stacked) secondary else swipeHint
                face.drawLabels(canvas, main, hint, stacked)
            }
            optical -> face.drawPunctuation(canvas, label)
        }
        canvas.restoreToCount(save)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        face.invalidate()
        if (w <= 0 || label.isEmpty() || face.hasIcon || optical || stacked || swipeHint.isNotEmpty()) return
        val target = when {
            spaceKey -> if (palette.tablet) 15f else 13f
            ' ' in label || label.length > 1 -> maxOf(11f, palette.font - 5)
            else -> palette.font
        }
        face.fitText(label, target, w, h)
    }

    override fun setPressed(pressed: Boolean) {
        if (isPressed == pressed) return
        super.setPressed(pressed)
        animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || (!pressed && deleteKey)) {
            scaleX = 1f
            scaleY = 1f
        } else if (pressed) {
            scaleX = 1f - .025f * palette.motion
            scaleY = 1f - .025f * palette.motion
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration((95 * palette.motion).toLong()).setInterpolator(releaseCurve).withEndAction(null).start()
        }
    }

    // KeyGestures.tapAction calls performClick through OrderedKeyInput. Calling it here too
    // would bypass landing order and commit a second character on release.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = gestures.dispatch(event)

    override fun performClick(): Boolean {
        val sound = isSoundEffectsEnabled
        isSoundEffectsEnabled = false
        return try { super.performClick() } finally { isSoundEffectsEnabled = sound }
    }

    fun cancelTouch() = gestures.cancel()

    override fun onDetachedFromWindow() {
        cancelTouch()
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        super.onDetachedFromWindow()
    }

    companion object {
        const val RELEASE_DELAY_MS = 33L
        private val releaseCurve = DecelerateInterpolator()
        @JvmStatic fun isOpticalPunctuation(text: String?) =
            text != null && text.length == 1 && text[0] in ",.，。、；：！？·…"
    }
}
