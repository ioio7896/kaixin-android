package com.example.offlineime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Offline voice dictation panel: centered hero waveform when listening, compact status bar, draft
 * banner, and controls.
 */
internal class VoicePanelView : LinearLayout {
    companion object {
        private fun setKeyEnabled(button: KeyButton, enabled: Boolean) {
            button.setEnabled(enabled)
            button.setAlpha((if (enabled) 1f else 0.45f))
        }

        private fun blendColor(from: Int, to: Int, ratio: Float): Int {
            val a: Int =
                Math.round(
                    ((((from ushr 24)) and 0xff)) * (1f - ratio) +
                        ((((to ushr 24)) and 0xff)) * ratio
                )
            val r: Int =
                Math.round(
                    ((((from ushr 16)) and 0xff)) * (1f - ratio) +
                        ((((to ushr 16)) and 0xff)) * ratio
                )
            val g: Int =
                Math.round(
                    ((((from ushr 8)) and 0xff)) * (1f - ratio) + ((((to ushr 8)) and 0xff)) * ratio
                )
            val b: Int = Math.round(((from and 0xff)) * (1f - ratio) + ((to and 0xff)) * ratio)
            return (((((a shl 24)) or ((r shl 16))) or ((g shl 8))) or b)
        }
    }

    /** Lightweight 7-bar audio level visualizer with optional pulsing halo ring. */
    class WaveformView : View {
        companion object {
            private const val BAR_COUNT: Int = 7
            private val WEIGHTS: FloatArray =
                floatArrayOf(0.42f, 0.72f, 0.94f, 1.0f, 0.90f, 0.68f, 0.45f)
        }

        private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val barRect: RectF = RectF()
        private val heights = FloatArray(BAR_COUNT)
        private var activeColor: Int = 0xff2f6fed.toInt()
        private var idleColor: Int = 0x55888888
        private var active: Boolean = false
        private var heroMode: Boolean = false
        private var smoothedLevel: Float = 0f
        private var tick: Int = 0

        constructor(context: Context) : super(context) {
            paint.setStyle(Paint.Style.FILL)
        }

        fun setHeroMode(hero: Boolean) {
            heroMode = hero
            invalidate()
        }

        fun configure(activeColor: Int, idleColor: Int) {
            this.activeColor = activeColor
            this.idleColor = idleColor
            invalidate()
        }

        fun setLevel(level: Float, listening: Boolean) {
            this.active = listening
            tick++
            val clamped: Float = (if (listening) Math.max(0f, Math.min(1f, level)) else 0f)
            smoothedLevel = smoothedLevel * 0.65f + clamped * 0.35f
            for (i in 0 until BAR_COUNT) {
                val ripple: Float =
                    (if (listening) 0.82f + 0.18f * (Math.sin(tick * 0.65 + i * 0.95)).toFloat()
                    else 1f)
                val target: Float =
                    (if (listening) Math.max(0.16f, clamped * WEIGHTS[i] * ripple) else 0.16f)
                heights[i] = heights[i] * 0.45f + target * 0.55f
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val width: Int = getWidth()
            val height: Int = getHeight()
            if (width <= 0 || height <= 0) return
            var drawW: Float = width.toFloat()
            var drawH: Float = height.toFloat()
            if (heroMode) {
                val cx: Float = width * 0.5f
                val cy: Float = height * 0.5f
                val maxR: Float = Math.min(width, height) * 0.48f
                val pulse: Float = (if (active) (0.76f + 0.24f * smoothedLevel) else 0.68f)
                paint.setColor(
                    KeyboardTheme.withAlpha(
                        (if (active) activeColor else idleColor),
                        (if (active) 0x1e else 0x12),
                    )
                )
                canvas.drawCircle(cx, cy, maxR * pulse, paint)
                paint.setColor(
                    KeyboardTheme.withAlpha(
                        (if (active) activeColor else idleColor),
                        (if (active) 0x2e else 0x1a),
                    )
                )
                canvas.drawCircle(cx, cy, maxR * (0.64f + 0.16f * smoothedLevel), paint)
                drawW = Math.min(width * 0.62f, maxR * 1.15f)
                drawH = Math.min(height * 0.48f, maxR * 0.88f)
            }
            paint.setColor((if (active) activeColor else idleColor))
            val gap: Float = Math.max(2f, drawW * 0.065f)
            val barWidth: Float = Math.max(2.5f, (drawW - gap * (BAR_COUNT - 1)) / BAR_COUNT)
            val radius: Float = barWidth * 0.5f
            val maxBarHeight: Float = drawH * 0.88f
            val minBarHeight: Float = Math.max(barWidth, drawH * 0.20f)
            val centerY: Float = height * 0.5f
            val totalW: Float = barWidth * BAR_COUNT + gap * (BAR_COUNT - 1)
            var left: Float = (width - totalW) * 0.5f
            for (i in 0 until BAR_COUNT) {
                val h: Float = minBarHeight + (maxBarHeight - minBarHeight) * heights[i]
                barRect.set(left, centerY - h * 0.5f, left + barWidth, centerY + h * 0.5f)
                canvas.drawRoundRect(barRect, radius, radius, paint)
                left += barWidth + gap
            }
        }
    }

    private val waveformView: WaveformView
    private val heroWaveformView: WaveformView
    private val heroContainer: LinearLayout
    private val heroHintView: TextView
    private val statusView: TextView
    private val quickSendButton: TextView
    private val timerView: TextView
    private val draftBanner: LinearLayout
    private val draftTextView: TextView
    private val previewView: TextView
    private val scrollView: ScrollView
    private val clearButton: KeyButton
    private val backspaceButton: KeyButton
    private val pauseButton: KeyButton
    private val finishButton: KeyButton
    private val styleRevision: Long
    private val normalTextColor: Int
    private val hintTextColor: Int

    constructor(
        context: Context
    ) : this(
        context,
        KeyboardTheme.from(context, KeyboardTheme.resolveDark(context)),
        KeyboardView.requireService(context),
        -1L,
        0,
        2,
        2,
    ) {}

    constructor(
        context: Context,
        theme: KeyboardTheme,
        callback: KeyboardView.Callback,
        styleRevision: Long,
        bottomHeightPx: Int,
        horizontalGapDp: Int,
        verticalGapDp: Int,
    ) : super(context) {
        this.styleRevision = styleRevision
        this.normalTextColor = theme.text
        this.hintTextColor = blendColor(theme.text, theme.background, 0.45f)
        setOrientation(VERTICAL)
        val body = LinearLayout(context)
        body.setOrientation(VERTICAL)
        body.setPadding(dp(12), dp(4), dp(12), dp(4))
        // Top status header: compact waveform + status text + optional send pill + recording timer.
        val header = LinearLayout(context)
        header.setOrientation(HORIZONTAL)
        header.setGravity(Gravity.CENTER_VERTICAL)
        waveformView = WaveformView(context)
        waveformView.configure(if (theme.isDark) 0xffff8089.toInt() else 0xffc93649.toInt(), blendColor(theme.text, theme.background, 0.65f))
        val waveParams = LayoutParams(dp(40), dp(20))
        waveParams.rightMargin = dp(8)
        header.addView(waveformView, waveParams)
        statusView = TextView(context)
        statusView.setTextColor(theme.accent)
        statusView.setTextSize(13f)
        statusView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        statusView.setSingleLine(true)
        statusView.setEllipsize(TextUtils.TruncateAt.END)
        statusView.setGravity(Gravity.CENTER_VERTICAL)
        header.addView(statusView, LayoutParams(0, -2, 1f))
        quickSendButton = TextView(context)
        quickSendButton.setTextColor(theme.accentForeground)
        quickSendButton.setTextSize(12f)
        quickSendButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        quickSendButton.setPadding(dp(10), dp(4), dp(10), dp(4))
        quickSendButton.setBackground(pillDrawable(theme.accent, 14))
        quickSendButton.setOnClickListener({ v -> callback.onKey("语音完成并发送") })
        quickSendButton.setVisibility(GONE)
        val sendParams = LayoutParams(-2, -2)
        sendParams.leftMargin = dp(6)
        header.addView(quickSendButton, sendParams)
        timerView = TextView(context)
        timerView.setTextColor(hintTextColor)
        timerView.setTextSize(12f)
        timerView.setTypeface(Typeface.MONOSPACE)
        timerView.setGravity((Gravity.END or Gravity.CENTER_VERTICAL))
        timerView.setText(context.getString(R.string.voice_timer, 0, 0))
        val timerParams = LayoutParams(-2, -2)
        timerParams.leftMargin = dp(8)
        header.addView(timerView, timerParams)
        body.addView(header, LayoutParams(-1, dp(32)))
        // Optional in-memory draft recovery banner when prior dictation was interrupted.
        draftBanner = LinearLayout(context)
        draftBanner.setOrientation(HORIZONTAL)
        draftBanner.setGravity(Gravity.CENTER_VERTICAL)
        draftBanner.setPadding(dp(10), dp(5), dp(6), dp(5))
        draftBanner.setBackground(
            pillDrawable(
                blendColor(theme.function, theme.accent, (if (theme.isDark) 0.20f else 0.10f)),
                10,
            )
        )
        draftBanner.setVisibility(GONE)
        draftTextView = TextView(context)
        draftTextView.setTextColor(theme.text)
        draftTextView.setTextSize(12f)
        draftTextView.setSingleLine(true)
        draftTextView.setEllipsize(TextUtils.TruncateAt.END)
        draftBanner.addView(draftTextView, LayoutParams(0, -2, 1f))
        val restoreBtn = TextView(context)
        restoreBtn.setText("恢复")
        restoreBtn.setTextColor(theme.accent)
        restoreBtn.setTextSize(12f)
        restoreBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        restoreBtn.setPadding(dp(10), dp(4), dp(10), dp(4))
        restoreBtn.setContentDescription("恢复上次未上屏语音草稿")
        restoreBtn.setOnClickListener({ v -> callback.onKey("语音恢复草稿") })
        draftBanner.addView(restoreBtn, LayoutParams(-2, -2))
        val dismissBtn = ImageView(context)
        dismissBtn.setImageResource(R.drawable.ic_panel_close)
        dismissBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE)
        dismissBtn.setColorFilter(hintTextColor)
        dismissBtn.setPadding(dp(8), dp(8), dp(8), dp(8))
        dismissBtn.setContentDescription("清除未上屏语音草稿")
        dismissBtn.setOnClickListener({ v -> callback.onKey("语音清除草稿") })
        draftBanner.addView(dismissBtn, LayoutParams(dp(36), dp(36)))
        val draftParams = LayoutParams(-1, -2)
        draftParams.bottomMargin = dp(4)
        body.addView(draftBanner, draftParams)
        val stage = FrameLayout(context)
        scrollView = ScrollView(context)
        scrollView.setFillViewport(true)
        previewView = TextView(context)
        previewView.setTextColor(theme.text)
        previewView.setTextSize(18f)
        previewView.setLineSpacing(dp(3).toFloat(), 1f)
        previewView.setPadding(dp(6), dp(6), dp(6), dp(6))
        previewView.setContentDescription("语音识别文字预览")
        scrollView.addView(previewView, android.widget.FrameLayout.LayoutParams(-1, -2))
        stage.addView(scrollView, FrameLayout.LayoutParams(-1, -1))
        heroContainer = LinearLayout(context)
        heroContainer.setOrientation(VERTICAL)
        heroContainer.setGravity(Gravity.CENTER)
        heroWaveformView = WaveformView(context)
        heroWaveformView.setHeroMode(true)
        heroWaveformView.configure(theme.accent, blendColor(theme.text, theme.background, 0.62f))
        heroContainer.addView(heroWaveformView, LayoutParams(dp(92), dp(58)))
        heroHintView = TextView(context)
        heroHintView.setTextColor(hintTextColor)
        heroHintView.setTextSize(13.5f)
        heroHintView.setGravity(Gravity.CENTER)
        val hintParams = LayoutParams(-2, -2)
        hintParams.topMargin = dp(6)
        heroContainer.addView(heroHintView, hintParams)
        stage.addView(heroContainer, FrameLayout.LayoutParams(-1, -1))
        body.addView(stage, LayoutParams(-1, 0, 1f))
        addView(body, LayoutParams(-1, 0, 1f))
        val buttons = KeyTouchRow(context)
        addActionKey(buttons, "取消", "语音取消", 1f, theme, callback, horizontalGapDp, verticalGapDp)
        clearButton =
            addActionKey(buttons, "清空", "语音清空", 1f, theme, callback, horizontalGapDp, verticalGapDp)
        backspaceButton =
            addActionKey(buttons, "⌫", "语音退格", 1f, theme, callback, horizontalGapDp, verticalGapDp)
        backspaceButton.setContentDescription("删除语音识别末尾文字")
        pauseButton =
            addActionKey(buttons, "暂停", "语音暂停", 1f, theme, callback, horizontalGapDp, verticalGapDp)
        finishButton =
            addActionKey(
                buttons,
                "完成",
                "语音完成",
                1.35f,
                theme,
                callback,
                horizontalGapDp,
                verticalGapDp,
            )
        finishButton.setEmphasized()
        addView(buttons, LayoutParams(-1, (if (bottomHeightPx > 0) bottomHeightPx else dp(50))))
    }

    fun styleRevision(): Long = styleRevision

    fun update(
        status: String,
        preview: String?,
        finishing: Boolean,
        paused: Boolean,
        audioLevel: Float,
        elapsedMs: Long,
        segmentCommitMode: Boolean,
        draftPreview: String?,
        quickSendLabel: String?,
    ) {
        setKeepScreenOn(!finishing && !paused)
        statusView.setText(status)
        updateAudio(audioLevel, elapsedMs, !finishing && !paused)
        val hasPreview: Boolean = preview != null && preview.isNotEmpty()
        val followTail: Boolean = !scrollView.canScrollVertically(1)
        val placeholder: String =
            getContext()
                .getString(
                    (if (segmentCommitMode) R.string.voice_placeholder_segment
                    else R.string.voice_placeholder_confirm)
                )
        if (hasPreview) {
            val enteringTranscript: Boolean = heroContainer.visibility == VISIBLE
            heroContainer.setVisibility(GONE)
            scrollView.setVisibility(VISIBLE)
            waveformView.setVisibility(VISIBLE)
            previewView.setTextColor(normalTextColor)
            previewView.setText(preview)
            if (enteringTranscript && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                waveformView.setAlpha(0f)
                waveformView.animate().alpha(1f).setDuration(140L).start()
            }
        } else {
            heroContainer.setVisibility(VISIBLE)
            scrollView.setVisibility(GONE)
            waveformView.animate().cancel()
            waveformView.setAlpha(1f)
            waveformView.setVisibility(GONE)
            heroHintView.setText(placeholder)
            previewView.setTextColor(hintTextColor)
            previewView.setText(placeholder)
        }
        if (hasPreview && followTail) {
            scrollView.post({ if (isAttachedToWindow()) scrollView.fullScroll(View.FOCUS_DOWN) })
        }
        val showDraft: Boolean =
            !hasPreview && !finishing && draftPreview != null && draftPreview.isNotEmpty()
        draftBanner.setVisibility((if (showDraft) VISIBLE else GONE))
        if (showDraft) {
            draftTextView.setText(getContext().getString(R.string.voice_draft_banner, draftPreview))
        }
        val showQuickSend: Boolean =
            hasPreview && !finishing && quickSendLabel != null && quickSendLabel.isNotEmpty()
        quickSendButton.setVisibility((if (showQuickSend) VISIBLE else GONE))
        if (showQuickSend) {
            quickSendButton.setText(
                getContext().getString(R.string.voice_finish_and_action, quickSendLabel)
            )
        }
        setKeyEnabled(clearButton, hasPreview && !finishing)
        setKeyEnabled(backspaceButton, hasPreview && !finishing)
        pauseButton.setText((if (paused) "继续" else "暂停"))
        pauseButton.setContentDescription((if (paused) "继续语音录音" else "暂停语音录音"))
        setKeyEnabled(pauseButton, !finishing)
        setKeyEnabled(finishButton, !finishing)
    }

    /** Fast-path audio meter and duration refresh without triggering a full keyboard re-layout. */
    fun updateAudio(audioLevel: Float, elapsedMs: Long, activeListening: Boolean) {
        setKeepScreenOn(activeListening)
        waveformView.setLevel(audioLevel, activeListening)
        heroWaveformView.setLevel(audioLevel, activeListening)
        val totalSec: Long = Math.max(0L, elapsedMs / 1000L)
        val mins: Int = (Math.min(99L, totalSec / 60L)).toInt()
        val secs: Int = ((totalSec % 60L)).toInt()
        timerView.setText(getContext().getString(R.string.voice_timer, mins, secs))
    }

    override fun onDetachedFromWindow() {
        setKeepScreenOn(false)
        super.onDetachedFromWindow()
    }

    private fun addActionKey(
        row: LinearLayout,
        label: String,
        action: String,
        weight: Float,
        theme: KeyboardTheme,
        callback: KeyboardView.Callback,
        horizontalGapDp: Int,
        verticalGapDp: Int,
    ): KeyButton {
        val button = KeyButton(getContext(), label, true, theme)
        button.setOnClickListener({ v -> callback.onKey(action) })
        val params = LayoutParams(0, -1, weight)
        params.setMargins(
            dp(horizontalGapDp),
            dp(verticalGapDp),
            dp(horizontalGapDp),
            dp(verticalGapDp),
        )
        row.addView(button, params)
        return button
    }

    private fun pillDrawable(color: Int, radiusDp: Int): GradientDrawable {
        val bg = GradientDrawable()
        bg.setColor(color)
        bg.setCornerRadius(dp(radiusDp).toFloat())
        return bg
    }

    private fun dp(value: Int): Int =
        ((value * getResources().displayMetrics.density + 0.5f)).toInt()
}
