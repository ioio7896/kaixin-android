package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import java.util.ArrayList
import java.util.Objects

/**
 * Fixed-height keyboard header shared by the horizontal candidate strip, icon toolbar, and expanded
 * title.
 */
internal class CandidateHeaderView : FrameLayout {
    companion object {
        private val POPUP_LEFT: Int =
            Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)

        /** Shared cell styling for both live candidate surfaces and their settings previews. */
        @JvmStatic
        fun applyCandidateStyle(
            item: TextView,
            word: String,
            first: Boolean,
            theme: KeyboardTheme,
            style: CandidateTextStyle,
            number: Int,
            expanded: Boolean,
        ) {
            val density: Float = item.resources.displayMetrics.density
            val length: Int = word.codePointCount(0, word.length)
            var paddingDp: Int = (if (expanded) style.pagePaddingDp else style.barPaddingDp)
            if (
                !expanded &&
                    (length == 2 || length == 3) &&
                    Character.isIdeographic(word.codePointAt(0))
            ) {
                paddingDp = Math.max(5, paddingDp - ((if (length == 2) 4 else 5)))
            }
            val padding: Int = Math.round(paddingDp * density)
            // Reset the bound on recycled cells. The expanded grid measures its own widths.
            val screen: Int = item.resources.displayMetrics.widthPixels
            item.setMaxWidth(
                (if (!expanded && length > 4) Math.max(Math.round(108 * density), screen * 2 / 5)
                else Integer.MAX_VALUE)
            )
            val marker: String = (if (number > 0) number.toString() + " " else "")
            val label = SpannableString(marker + word)
            if (marker.isNotEmpty()) {
                label.setSpan(
                    RelativeSizeSpan(CandidateTextStyle.NUMBER_SCALE),
                    0,
                    marker.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            item.setSingleLine(true)
            item.setText(label)
            style.applyTextSize(item, expanded)
            item.setTypeface(style.typeface(first, expanded))
            item.setIncludeFontPadding(false)
            val accent: Boolean = first && style.accentFirst(expanded)
            item.setTextColor(
                android.content.res.ColorStateList(
                    arrayOf<IntArray>(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
                    intArrayOf(
                        theme.candidateForeground(accent, true),
                        theme.candidateForeground(accent, false),
                    ),
                )
            )
            item.setGravity(Gravity.CENTER)
            val vertical: Int = (if (expanded) Math.round(2 * density) else 0)
            item.setPadding(padding, vertical, padding, vertical)
            item.setEllipsize(
                (if (expanded) style.pageEllipsize else android.text.TextUtils.TruncateAt.END)
            )
            item.setMinWidth((if (expanded) 0 else Math.round(34 * density)))
            item.setMinHeight(
                (if (expanded) 0 else Math.round(style.barHeight(item.getContext()) * density))
            )
            val divider: Int =
                KeyboardTheme.withAlpha(theme.text, (if (theme.isDark) 0x26 else 0x1a))
            val pressed: Int = theme.candidatePressedBackground
            val highlight: Int = (if (accent) theme.candidateHighlight else Color.TRANSPARENT)
            val indicator: Int =
                (if (accent) KeyboardTheme.withAlpha(theme.accent, 0xc8) else Color.TRANSPARENT)
            item.setBackground(
                CandidateCellDrawable(
                    divider,
                    pressed,
                    highlight,
                    indicator,
                    accent,
                    expanded,
                    density,
                )
            )
        }

        private fun sameCandidateWords(
            left: List<PinyinDictionary.Entry>?,
            right: List<PinyinDictionary.Entry>?,
        ): Boolean {
            if (left == right) return true
            if (left == null || right == null || left.size != right.size) return false
            for (i in 0 until left.size) {
                if (!Objects.equals(left[i].word, right[i].word)) return false
            }
            return true
        }

        @JvmStatic
        fun blendColor(base: Int, overlay: Int, amount: Float): Int {
            val alpha: Int = Math.round(255 * amount)
            val red: Int =
                ((((base shr 16)) and 0xff)) * (255 - alpha) / 255 +
                    ((((overlay shr 16)) and 0xff)) * alpha / 255
            val green: Int =
                ((((base shr 8)) and 0xff)) * (255 - alpha) / 255 +
                    ((((overlay shr 8)) and 0xff)) * alpha / 255
            val blue: Int =
                ((base and 0xff)) * (255 - alpha) / 255 + ((overlay and 0xff)) * alpha / 255
            return (((0xff000000.toInt() or ((red shl 16))) or ((green shl 8))) or blue)
        }
    }

    interface Host {
        fun callback(): KeyboardView.Callback

        fun theme(): KeyboardTheme

        fun settings(): SharedPreferences

        fun candidateStyle(): CandidateTextStyle

        fun candidateHeightDp(): Int

        fun candidateGapDp(): Int

        fun candidatePageSize(): Int

        fun isCandidateListShown(): Boolean

        fun requestPendingRefresh()
    }

    private class CandidateSlot {
        @JvmField val view: TextView
        @JvmField var entry: PinyinDictionary.Entry? = null
        @JvmField var pressedEntry: PinyinDictionary.Entry? = null
        @JvmField var candidateIndex: Int = -1
        @JvmField var selectable: Boolean = false
        @JvmField var word: String = ""
        @JvmField var description: String = ""
        @JvmField var styledWord: String = ""
        @JvmField var styledForeground: Int = 0
        @JvmField var styledText: Int = 0
        @JvmField var styledKey: Int = 0
        @JvmField var styledAccent: Int = 0
        @JvmField var styledFunction: Int = 0
        @JvmField var styledRadius: Int = 0
        @JvmField var styledFont: Int = 0
        @JvmField var styledHeight: Int = 0
        @JvmField var styledNumber: Int = 0
        @JvmField var styledRevision: Long = -1L
        @JvmField var gap: Int = -1
        @JvmField var styledFirst: Boolean = false
        @JvmField var hasStyle: Boolean = false

        constructor(view: TextView) {
            this.view = view
        }
    }

    private val host: Host?
    private val toolbarRow: LinearLayout
    private val candidateBar: LinearLayout
    private val candidateScroll: HorizontalScrollView
    private val candidates: LinearLayout
    private val expandCandidates: ImageView
    private val composingReading: TextView
    private val readingChipBackground: GradientDrawable = GradientDrawable()
    private val composingPopup: PopupWindow
    private val displayFrame: Rect = Rect()
    private val anchorPosition = IntArray(2)
    private val syncComposingOverlay: Runnable = Runnable { updateComposingOverlay() }
    private var expandedHeaderTitle: View? = null
    private var activeComposingReading: String = ""
    private var lastOverlayX: Int = 0
    private var lastOverlayY: Int = 0
    private var lastOverlayWidth: Int = 0
    private var lastOverlayHeight: Int = 0
    private val visibleCandidateIndexes: ArrayList<Int> = ArrayList(15)
    private val candidatePool: ArrayList<CandidateSlot> = ArrayList()
    private var nextCandidateStripIndex: Int = 0
    private var bindingCandidateStrip: Boolean = false
    private var candidateStripAppendPosted: Boolean = false
    private var candidateTouched: Boolean = false
    private var candidateRefreshPending: Boolean = false
    private var renderedCandidateInput: String = ""
    private var renderedCandidateWords: List<PinyinDictionary.Entry>? = emptyList()
    private var renderedCandidateMode: OfflineImeService.Mode? = null
    private var renderedCandidateReady: Boolean = false
    private var renderedCandidateStyleRevision: Long = -1L
    private var renderedCandidatePage: Int = -1
    private var renderedCandidateSurfaceKey: String = ""
    private var activeStyleRevision: Long = 0L
    private var candidatePageStart: Int = 0
    private var styledExpandThemeKey: Int = 0
    private var styledReadingThemeKey: Int = 0
    private var expandShowingClose: Boolean = false

    constructor(context: Context) : this(context, null) {}

    constructor(context: Context, host: Host?) : super(context) {
        this.host = host
        toolbarRow = LinearLayout(context)
        toolbarRow.setOrientation(LinearLayout.HORIZONTAL)
        toolbarRow.setGravity(Gravity.CENTER_VERTICAL)
        toolbarRow.setPadding(dp(8), 0, dp(8), 0)
        candidateBar = LinearLayout(context)
        candidateBar.setOrientation(LinearLayout.HORIZONTAL)
        candidateBar.setGravity(Gravity.CENTER_VERTICAL)
        candidateBar.setBaselineAligned(false)
        composingReading = TextView(context)
        composingReading.setGravity((Gravity.CENTER_VERTICAL or Gravity.START))
        composingReading.setTextSize(13f)
        composingReading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        composingReading.setSingleLine(true)
        composingReading.setIncludeFontPadding(false)
        composingReading.setEllipsize(android.text.TextUtils.TruncateAt.START)
        composingReading.setPadding(dp(11), dp(4), dp(11), dp(4))
        composingReading.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        readingChipBackground.setCornerRadius(dp(12).toFloat())
        composingReading.setBackground(readingChipBackground)
        composingPopup = PopupWindow(composingReading, 0, 0, false)
        composingPopup.setTouchable(false)
        composingPopup.setFocusable(false)
        composingPopup.setAnimationStyle(0)
        composingPopup.setAttachedInDecor(false)
        composingPopup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        composingPopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED)
        composingPopup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        if (Build.VERSION.SDK_INT >= 29) composingPopup.setIsLaidOutInScreen(true)
        addOnLayoutChangeListener({
            view,
            left,
            top,
            right,
            bottom,
            oldLeft,
            oldTop,
            oldRight,
            oldBottom ->
            if (activeComposingReading.isNotEmpty()) post(syncComposingOverlay)
        })
        candidateScroll =
            object : HorizontalScrollView(context) {
                override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
                    super.onScrollChanged(x, y, oldX, oldY)
                    if (x > oldX && getContext() is OfflineImeService) {
                        val service: OfflineImeService = (getContext() as OfflineImeService)
                        if (getChildCount() > 0 && x + 2 * getWidth() >= getChildAt(0).getWidth())
                            service.requestAllCandidates()
                        service.requestMoreCandidates()
                    }
                    scheduleCandidateStripAppend()
                }

                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    val action: Int = event.actionMasked
                    if (action == MotionEvent.ACTION_DOWN) candidateTouched = true
                    val handled: Boolean = super.dispatchTouchEvent(event)
                    if (
                        candidateTouched &&
                            (action == MotionEvent.ACTION_UP ||
                                action == MotionEvent.ACTION_CANCEL ||
                                action == MotionEvent.ACTION_DOWN && !handled)
                    ) {
                        candidateTouched = false
                        if (candidateRefreshPending && this@CandidateHeaderView.host != null)
                            post(this@CandidateHeaderView.host::requestPendingRefresh)
                        candidateRefreshPending = false
                    }
                    return handled
                }
            }
        candidateScroll.setHorizontalScrollBarEnabled(false)
        candidateScroll.setHorizontalFadingEdgeEnabled(true)
        candidateScroll.setFadingEdgeLength(dp(18))
        candidateScroll.setFillViewport(false)
        candidateScroll.addOnLayoutChangeListener({
            view,
            left,
            top,
            right,
            bottom,
            oldLeft,
            oldTop,
            oldRight,
            oldBottom ->
            scheduleCandidateStripAppend()
        })
        candidates = LinearLayout(context)
        candidates.setOrientation(LinearLayout.HORIZONTAL)
        candidates.addOnLayoutChangeListener({
            view,
            left,
            top,
            right,
            bottom,
            oldLeft,
            oldTop,
            oldRight,
            oldBottom ->
            scheduleCandidateStripAppend()
        })
        candidateScroll.addView(candidates, android.widget.FrameLayout.LayoutParams(-2, -1))
        candidateBar.addView(candidateScroll, LinearLayout.LayoutParams(0, -1, 1f))
        expandCandidates = ImageView(context)
        expandCandidates.setImageResource(R.drawable.ic_candidate_expand)
        expandCandidates.setScaleType(ImageView.ScaleType.CENTER_INSIDE)
        expandCandidates.setPadding(dp(11), dp(11), dp(11), dp(11))
        expandCandidates.setMinimumWidth(dp(UiTokens.MIN_TOUCH))
        expandCandidates.setContentDescription("展开候选词")
        expandCandidates.setOnClickListener(
            expand@{ view ->
                if (this.host == null) return@expand
                val cb: KeyboardView.Callback = this.host.callback()
                if (
                    renderedCandidateInput.isEmpty() &&
                        !renderedCandidateWords.isNullOrEmpty() &&
                        (renderedCandidateMode == OfflineImeService.Mode.PINYIN ||
                            renderedCandidateMode == OfflineImeService.Mode.NINE)
                ) {
                    cb.onDismissNextWordPrediction()
                } else {
                    cb.onCandidateExpand()
                }
            }
        )
        val expandParams = LinearLayout.LayoutParams(dp(44), dp(38))
        expandParams.rightMargin = dp(2)
        candidateBar.addView(expandCandidates, expandParams)
        val initialHeight: Int = dp((if (host == null) 48 else host.candidateHeightDp()))
        addView(candidateBar, LayoutParams(-1, initialHeight, Gravity.TOP))
        addView(toolbarRow, LayoutParams(-1, initialHeight, Gravity.TOP))
    }

    fun toolbarRow(): LinearLayout = toolbarRow

    fun isCandidateTouched(): Boolean = candidateTouched

    fun markCandidateRefreshPending() {
        candidateRefreshPending = true
    }

    fun renderedCandidateWords(): List<PinyinDictionary.Entry>? = renderedCandidateWords

    fun setToolbarVisibility(visibility: Int) {
        toolbarRow.setVisibility(visibility)
    }

    fun hideCandidateBar() {
        candidateBar.setVisibility(GONE)
        activeComposingReading = ""
        dismissComposingOverlay()
    }

    fun dismissComposingOverlay() {
        removeCallbacks(syncComposingOverlay)
        if (composingPopup.isShowing()) {
            try {
                composingPopup.dismiss()
            } catch (ignored: IllegalArgumentException) {}
        }
    }

    fun repositionComposingOverlay() {
        if (activeComposingReading.isNotEmpty()) post(syncComposingOverlay)
    }

    override fun onDetachedFromWindow() {
        dismissComposingOverlay()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) dismissComposingOverlay()
        else if (activeComposingReading.isNotEmpty()) post(syncComposingOverlay)
    }

    private fun updateComposingOverlay() {
        if (
            activeComposingReading.isEmpty() ||
                candidateBar.visibility != VISIBLE ||
                expandedHeaderTitle != null ||
                (host != null && host.isCandidateListShown()) ||
                !isAttachedToWindow() ||
                !isShown() ||
                getWindowToken() == null
        ) {
            dismissComposingOverlay()
            return
        }
        val hostWidth: Int = getWidth()
        val hostHeight: Int = getHeight()
        if (hostWidth <= 0 || hostHeight <= 0) {
            post(syncComposingOverlay)
            return
        }
        if (host != null && host.theme() != null) {
            val theme: KeyboardTheme = host.theme()
            val themeKey: Int =
                theme.background * 31 + theme.text * 17 + ((if (theme.isDark) 1 else 0))
            if (styledReadingThemeKey != themeKey) {
                styledReadingThemeKey = themeKey
                val fill: Int =
                    KeyboardTheme.withAlpha(theme.background, (if (theme.isDark) 0xba else 0xcc))
                val stroke: Int =
                    KeyboardTheme.withAlpha(theme.text, (if (theme.isDark) 0x2c else 0x1c))
                readingChipBackground.setColor(fill)
                readingChipBackground.setStroke(
                    Math.max(1, Math.round(0.75f * getResources().displayMetrics.density)),
                    stroke,
                )
                composingReading.setTextColor(
                    KeyboardTheme.readableText(theme.text, theme.background)
                )
            }
        }
        if (!android.text.TextUtils.equals(composingReading.getText(), activeComposingReading)) {
            composingReading.setText(activeComposingReading)
        }
        val maxWidth: Int = Math.max(dp(80), hostWidth - dp(16))
        composingReading.setMaxWidth(maxWidth)
        composingReading.measure(
            MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val width: Int = Math.max(dp(28), Math.min(maxWidth, composingReading.getMeasuredWidth()))
        val height: Int = Math.max(dp(26), composingReading.getMeasuredHeight())
        getWindowVisibleDisplayFrame(displayFrame)
        getLocationOnScreen(anchorPosition)
        var left: Int = anchorPosition[0] + dp(8)
        var top: Int = anchorPosition[1] - height - dp(4)
        if (displayFrame.width() > dp(16) && displayFrame.height() > height + dp(8)) {
            left =
                Math.max(
                    displayFrame.left + dp(4),
                    Math.min(left, displayFrame.right - dp(4) - width),
                )
            top = Math.max(displayFrame.top + dp(4), top)
        }
        val offsetX: Int = left - anchorPosition[0]
        val offsetY: Int = top - anchorPosition[1] - hostHeight
        try {
            if (!composingPopup.isShowing()) {
                composingPopup.setWidth(width)
                composingPopup.setHeight(height)
                composingPopup.showAsDropDown(this, offsetX, offsetY, POPUP_LEFT)
            } else if (
                offsetX != lastOverlayX ||
                    offsetY != lastOverlayY ||
                    width != lastOverlayWidth ||
                    height != lastOverlayHeight
            ) {
                composingPopup.update(this, offsetX, offsetY, width, height)
            }
            lastOverlayX = offsetX
            lastOverlayY = offsetY
            lastOverlayWidth = width
            lastOverlayHeight = height
        } catch (unavailableWindow: WindowManager.BadTokenException) {
            dismissComposingOverlay()
        } catch (unavailableWindow: IllegalStateException) {
            dismissComposingOverlay()
        }
    }

    fun applyHeight(heightPx: Int) {
        val candidateParams: LayoutParams? = (candidateBar.layoutParams as LayoutParams)
        if (candidateParams != null && candidateParams.height != heightPx) {
            candidateParams.height = heightPx
            candidateBar.setLayoutParams(candidateParams)
        }
        val toolbarParams: ViewGroup.LayoutParams? = toolbarRow.layoutParams
        if (toolbarParams != null && toolbarParams.height != heightPx) {
            toolbarParams.height = heightPx
            toolbarRow.setLayoutParams(toolbarParams)
        }
        val headerParams: ViewGroup.LayoutParams? = getLayoutParams()
        if (headerParams != null && headerParams.height != heightPx) {
            headerParams.height = heightPx
            setLayoutParams(headerParams)
        }
        expandedHeaderTitle?.let { expandedHeaderTitle ->
            val titleParams: LayoutParams? = (expandedHeaderTitle.layoutParams as LayoutParams)
            if (titleParams != null && titleParams.height != heightPx) {
                titleParams.height = heightPx
                expandedHeaderTitle.setLayoutParams(titleParams)
            }
        }
    }

    fun showExpandedTitle(
        mode: OfflineImeService.Mode,
        input: String,
        reading: String,
        count: Int,
        theme: KeyboardTheme,
        heightPx: Int,
    ) {
        dismissComposingOverlay()
        clearExpandedTitle()
        val titleRow = KeyTouchRow(getContext())
        titleRow.setGravity(Gravity.CENTER_VERTICAL)
        val heading = TextView(getContext())
        val title: String =
            (if (mode == OfflineImeService.Mode.ENGLISH) "English suggestions"
            else
                (if (mode == OfflineImeService.Mode.STROKE) "笔画候选"
                else (if (input.isEmpty() && count > 0) "下一词建议" else "中文候选词")))
        heading.setText(
            (if (reading.isEmpty()) title
            else getContext().getString(R.string.candidate_title_with_reading, title, reading))
        )
        heading.setSingleLine(true)
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END)
        heading.setTextSize(13.5f)
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        heading.setTextColor(theme.text)
        heading.setGravity(Gravity.CENTER_VERTICAL)
        heading.setPadding(dp(12), 0, dp(12), 0)
        heading.setContentDescription(heading.getText())
        titleRow.addView(heading, LinearLayout.LayoutParams(0, -1, 1f))
        val countLabel = TextView(getContext())
        countLabel.setText(getContext().getString(R.string.candidate_count, count))
        countLabel.setTextSize(12f)
        countLabel.setTextColor(theme.toolbarIcon)
        countLabel.setGravity(Gravity.CENTER)
        countLabel.setContentDescription("共" + count + "个候选词")
        titleRow.addView(countLabel, LinearLayout.LayoutParams(dp(64), -1))
        addView(titleRow, LayoutParams(-1, heightPx, Gravity.TOP))
        expandedHeaderTitle = titleRow
    }

    fun clearExpandedTitle() {
        if (expandedHeaderTitle != null) {
            removeView(expandedHeaderTitle)
            expandedHeaderTitle = null
        }
    }

    fun resetForRowsRemoved() {
        cancelCandidateTouch()
        dismissComposingOverlay()
        clearExpandedTitle()
        renderedCandidateWords = null
        renderedCandidateMode = null
        renderedCandidateSurfaceKey = ""
    }

    fun cancelCandidateTouch() {
        candidateTouched = false
        candidateRefreshPending = false
    }

    fun bindCandidates(
        mode: OfflineImeService.Mode,
        input: String,
        reading: String?,
        words: List<PinyinDictionary.Entry>,
        candidatePage: Int,
        candidateSurfaceReady: Boolean,
        candidateFirstFramePending: Boolean,
        styleRevision: Long,
        surfaceKey: String,
    ) {
        if (host == null) return
        val theme: KeyboardTheme = host.theme()
        activeComposingReading = (reading ?: "")
        val candidateInputChanged: Boolean = input != renderedCandidateInput
        val previousWords = renderedCandidateWords
        val displayWords: List<PinyinDictionary.Entry> =
            (if (
                !candidateSurfaceReady &&
                    words.isEmpty() &&
                    candidateFirstFramePending &&
                    input.isNotEmpty() &&
                    renderedCandidateInput.isNotEmpty() &&
                    mode == renderedCandidateMode &&
                    !previousWords.isNullOrEmpty()
            )
                previousWords
            else words)
        val candidateEntriesChanged: Boolean = displayWords !== previousWords
        val candidateSurfaceChanged: Boolean =
            !sameCandidateWords(displayWords, renderedCandidateWords) ||
                mode != renderedCandidateMode ||
                candidateInputChanged ||
                candidateSurfaceReady != renderedCandidateReady ||
                styleRevision != renderedCandidateStyleRevision ||
                candidatePage != renderedCandidatePage ||
                surfaceKey != renderedCandidateSurfaceKey
        val settledCandidateChange: Boolean =
            candidateSurfaceReady &&
                displayWords.isNotEmpty() &&
                (previousWords.isNullOrEmpty() ||
                    !(displayWords[0].word == previousWords[0].word)) &&
                candidatePage == renderedCandidatePage &&
                KeyFeedback.get(getContext()).quietFor(120) &&
                android.animation.ValueAnimator.areAnimatorsEnabled()
        renderedCandidateInput = input
        val typing: Boolean = input.isNotEmpty() || words.isNotEmpty()
        if (candidateSurfaceChanged) {
            bindingCandidateStrip = true
            val previousCount: Int = visibleCandidateIndexes.size
            visibleCandidateIndexes.clear()
            val pageSize: Int = host.candidatePageSize()
            val page: Int =
                Math.min(candidatePage, CandidatePaging.pageCount(displayWords.size, pageSize) - 1)
            nextCandidateStripIndex = page * pageSize
            candidatePageStart = nextCandidateStripIndex
            activeStyleRevision = styleRevision
            val visibleEstimate: Int =
                Math.max(
                    8,
                    Math.min(24, KeyboardPlacement.width(getContext(), host.settings()) / 42),
                )
            val initialCount: Int =
                (if (candidateInputChanged || candidatePage != renderedCandidatePage)
                    visibleEstimate
                else Math.max(visibleEstimate, previousCount))
            appendCandidateStripBatch(displayWords, mode, candidateSurfaceReady, initialCount)
            for (i in visibleCandidateIndexes.size until candidatePool.size) {
                val slot: CandidateSlot = candidatePool[i]
                slot.entry = null
                slot.pressedEntry = null
                slot.candidateIndex = -1
                slot.selectable = false
                if (slot.view.visibility != GONE) slot.view.setVisibility(GONE)
            }
            val expandThemeKey: Int = theme.toolbarIcon * 31 + theme.function * 17 + theme.accent
            if (styledExpandThemeKey != expandThemeKey) {
                styledExpandThemeKey = expandThemeKey
                expandCandidates.setColorFilter(theme.toolbarIcon, PorterDuff.Mode.SRC_IN)
                val pressedBg = GradientDrawable()
                pressedBg.setColor(
                    blendColor(theme.background, theme.accent, (if (theme.isDark) 0.22f else 0.10f))
                )
                pressedBg.setCornerRadius(dp(10).toFloat())
                val states = StateListDrawable()
                states.addState(intArrayOf(android.R.attr.state_pressed), pressedBg)
                expandCandidates.setBackground(states)
            }
            expandCandidates.setVisibility((if (typing) VISIBLE else GONE))
            expandCandidates.setEnabled(candidateSurfaceReady)
            val showingNextWordPrediction: Boolean =
                input.isEmpty() &&
                    displayWords.isNotEmpty() &&
                    (mode == OfflineImeService.Mode.PINYIN || mode == OfflineImeService.Mode.NINE)
            if (expandShowingClose != showingNextWordPrediction) {
                expandShowingClose = showingNextWordPrediction
                expandCandidates.setImageResource(
                    (if (showingNextWordPrediction) R.drawable.ic_panel_close
                    else R.drawable.ic_candidate_expand)
                )
            }
            expandCandidates.setContentDescription(
                (if (showingNextWordPrediction) "关闭下一词联想" else "展开候选词")
            )
            candidateBar.setVisibility((if (typing) VISIBLE else GONE))
            if (
                (candidateInputChanged || candidatePage != renderedCandidatePage) &&
                    candidateScroll.getScrollX() != 0
            ) {
                candidateScroll.scrollTo(0, 0)
            }
            candidateScroll.setVisibility(
                (if (visibleCandidateIndexes.isEmpty()) INVISIBLE else VISIBLE)
            )
            candidateScroll.animate().cancel()
            candidateScroll.setAlpha((if (settledCandidateChange) 0.88f else 1f))
            if (settledCandidateChange) {
                candidateScroll.animate().alpha(1f).setDuration(70).start()
            }
            renderedCandidateWords = displayWords
            renderedCandidateMode = mode
            renderedCandidateReady = candidateSurfaceReady
            renderedCandidateStyleRevision = styleRevision
            renderedCandidatePage = candidatePage
            renderedCandidateSurfaceKey = surfaceKey
            bindingCandidateStrip = false
            scheduleCandidateStripAppend()
        } else if (candidateEntriesChanged) {
            for (i in 0 until visibleCandidateIndexes.size) {
                val index: Int = visibleCandidateIndexes[i]
                candidatePool[i].entry = displayWords[index]
            }
            renderedCandidateWords = displayWords
            scheduleCandidateStripAppend()
        }
        updateComposingOverlay()
    }

    private fun createCandidateSlot(): CandidateSlot {
        val item = TouchTrackingTextView(getContext())
        val slot = CandidateSlot(item)
        item.setOnClickListener({ view ->
            if (host != null && slot.selectable && slot.candidateIndex >= 0) {
                host
                    .callback()
                    .onCandidateEntry(
                        (if (slot.pressedEntry == null) slot.entry else slot.pressedEntry)
                    )
            }
            slot.pressedEntry = null
        })
        item.setTouchObserver({ event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) slot.pressedEntry = slot.entry
            else if (event.actionMasked == MotionEvent.ACTION_CANCEL) slot.pressedEntry = null
        })
        item.setLongClickable(false)
        return slot
    }

    private fun appendCandidateStripBatch(
        words: List<PinyinDictionary.Entry>,
        mode: OfflineImeService.Mode,
        ready: Boolean,
        count: Int,
    ) {
        if (host == null) return
        val theme: KeyboardTheme = host.theme()
        val nextWordPrediction: Boolean =
            renderedCandidateInput.isEmpty() &&
                words.isNotEmpty() &&
                (mode == OfflineImeService.Mode.PINYIN || mode == OfflineImeService.Mode.NINE)
        val gap: Int = host.candidateGapDp()
        val numbers: Boolean = host.candidateStyle().barNumbers
        val end: Int = Math.min(words.size, nextCandidateStripIndex + count)
        while (nextCandidateStripIndex < end) {
            val index: Int = nextCandidateStripIndex++
            val slotIndex: Int = visibleCandidateIndexes.size
            visibleCandidateIndexes.add(index)
            var slot: CandidateSlot
            if (slotIndex < candidatePool.size) {
                slot = candidatePool[slotIndex]
            } else {
                slot = createCandidateSlot()
                candidatePool.add(slot)
            }
            var entry: PinyinDictionary.Entry = words[index]
            val word: String = entry.word
            val first: Boolean = index == 0
            val candidateType: String =
                (if (mode == OfflineImeService.Mode.ENGLISH) "英文联想词 "
                else (if (nextWordPrediction) "下一词建议 " else "候选词 "))
            slot.entry = entry
            slot.selectable = ready
            bindCandidateSlot(
                slot,
                index,
                word,
                (if (entry.emojiSuggestion) "表情 " + (EmojiCatalog.peek()?.description(word) ?: word)
                else ((if (first) "首选" else "")) + candidateType + word),
                first,
                theme,
                gap,
                (if (numbers) index - candidatePageStart + 1 else 0),
            )
            slot.view.setEnabled(ready)
        }
    }

    private fun scheduleCandidateStripAppend() {
        if (
            host == null ||
                bindingCandidateStrip ||
                candidateStripAppendPosted ||
                host.isCandidateListShown() ||
                nextCandidateStripIndex >= renderedCandidateWords.orEmpty().size
        )
            return
        candidateStripAppendPosted = true
        candidateScroll.post(
            appendBatch@{
                candidateStripAppendPosted = false
                val words = renderedCandidateWords ?: return@appendBatch
                val mode = renderedCandidateMode ?: return@appendBatch
                if (
                    bindingCandidateStrip ||
                        host.isCandidateListShown() ||
                        candidateScroll.visibility != VISIBLE ||
                        candidateScroll.getWidth() == 0 ||
                        nextCandidateStripIndex >= words.size
                )
                    return@appendBatch
                val content: View? = candidateScroll.getChildAt(0)
                if (
                    content == null ||
                        content.getWidth() -
                            candidateScroll.getScrollX() -
                            candidateScroll.getWidth() > dp(96)
                )
                    return@appendBatch
                appendCandidateStripBatch(words, mode, renderedCandidateReady, 8)
            }
        )
    }

    private fun bindCandidateSlot(
        slot: CandidateSlot,
        candidateIndex: Int,
        word: String,
        description: String,
        first: Boolean,
        theme: KeyboardTheme,
        gap: Int,
        number: Int,
    ) {
        var description = description
        slot.candidateIndex = candidateIndex
        slot.word = word
        if (number > 0) description = number.toString() + "，" + description
        if (description != slot.description) {
            slot.view.setContentDescription(description)
            slot.description = description
        }
        val host = host ?: return
        val style: CandidateTextStyle = host.candidateStyle()
        val fontSp: Int = style.barFontSp
        val heightDp: Int = host.candidateHeightDp()
        val foreground: Int = theme.text
        if (
            !slot.hasStyle ||
                word != slot.styledWord ||
                first != slot.styledFirst ||
                foreground != slot.styledForeground ||
                theme.text != slot.styledText ||
                theme.key != slot.styledKey ||
                theme.accent != slot.styledAccent ||
                theme.function != slot.styledFunction ||
                Math.round(theme.radius) != slot.styledRadius ||
                fontSp != slot.styledFont ||
                heightDp != slot.styledHeight ||
                number != slot.styledNumber ||
                activeStyleRevision != slot.styledRevision
        ) {
            applyCandidateStyle(slot.view, word, first, theme, style, number, false)
            slot.styledWord = word
            slot.styledFirst = first
            slot.styledForeground = foreground
            slot.styledText = theme.text
            slot.styledKey = theme.key
            slot.styledAccent = theme.accent
            slot.styledFunction = theme.function
            slot.styledRadius = Math.round(theme.radius)
            slot.styledFont = fontSp
            slot.styledHeight = heightDp
            slot.styledNumber = number
            slot.styledRevision = activeStyleRevision
            slot.hasStyle = true
        }
        if (slot.view.visibility != VISIBLE) slot.view.setVisibility(VISIBLE)
        if (slot.gap != gap) {
            val params = LinearLayout.LayoutParams(-2, -1)
            params.setMargins(0, 0, 0, 0)
            slot.view.setLayoutParams(params)
            slot.gap = gap
        }
        if (slot.view.getParent() == null) candidates.addView(slot.view)
    }

    private fun dp(value: Int): Int =
        ((value * getResources().displayMetrics.density + 0.5f)).toInt()
}
