package com.example.offlineime

import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.widget.ScrollView
import android.widget.TextView
import java.util.ArrayList

/** Owns expanded candidate scrolling, recycling and immutable click snapshots. */
internal class CandidatePanel : ScrollView {
    companion object {
        @JvmStatic
        fun createGrid(
            context: Context,
            labels: List<String>,
            style: CandidateTextStyle,
            binder: RecycledCandidateLayout.Binder,
        ): RecycledCandidateLayout {
            val density: Float = context.resources.displayMetrics.density
            return RecycledCandidateLayout(
                context,
                labels,
                style.textPx(context, true),
                style.typeface(false, true),
                style.typeface(true, true),
                style.pageNumbers,
                Math.round(style.pageMinCellDp * density),
                style.pageCellHeightPx(context),
                Math.round(style.pagePaddingDp * density),
                binder,
            )
        }
    }

    interface Host {
        /** {@code position} 为候选序号（从 0 开始），空状态提示传 -1。 */
        fun style(view: TextView, word: String, position: Int)

        fun select(entry: PinyinDictionary.Entry)

        fun touching(active: Boolean)
    }

    private var host: Host? = null
    private var grid: RecycledCandidateLayout? = null

    fun focusedWord(): String = grid?.focusedWord().orEmpty()

    fun scrollToWord(word: String) {
        val grid = grid ?: return
        if (word.isEmpty()) return
        val top: Int = grid.wordTop(word)
        if (top < 0) return
        grid.viewport(top, getHeight())
        scrollTo(0, top)
    }

    constructor(context: Context) : super(context) {
        setFillViewport(true)
        setVerticalScrollBarEnabled(true)
        setScrollbarFadingEnabled(false)
        setScrollBarStyle(SCROLLBARS_INSIDE_OVERLAY)
        setPadding(dp(2), dp(3), dp(2), dp(3))
    }

    constructor(
        context: Context,
        entries: List<PinyinDictionary.Entry>,
        order: List<Int>,
        style: CandidateTextStyle,
        host: Host,
    ) : this(context) {
        this.host = host
        val snapshot: MutableList<PinyinDictionary.Entry> = ArrayList()
        val labels: MutableList<String> = ArrayList()
        for (index in order) {
            snapshot.add(entries[index])
            labels.add(entries[index].word)
        }
        if (labels.isEmpty()) {
            val empty = TextView(context)
            empty.setText("没有候选词")
            empty.setGravity(Gravity.CENTER)
            host.style(empty, "没有候选词", -1)
            addView(empty, LayoutParams(-1, Math.max(dp(72), style.pageCellHeightPx(context))))
        } else {
            grid =
                createGrid(
                    context,
                    labels,
                    style,
                    { view, position ->
                        val entry: PinyinDictionary.Entry = snapshot[position]
                        view.setSelected(false)
                        view.setPressed(false)
                        view.setActivated(false)
                        host.style(view, entry.word, position)
                        view.setFocusable(true)
                        val description: String =
                            (if (entry.emojiSuggestion)
                                "表情 " + (EmojiCatalog.peek()?.description(entry.word) ?: entry.word)
                            else ((if (position == 0) "首选候选词 " else "候选词 ")) + entry.word)
                        view.setContentDescription(
                            (if (style.pageNumbers) (position + 1).toString() + "，" + description
                            else description)
                        )
                        view.setOnClickListener({ v -> host.select(entry) })
                        view.setLongClickable(false)
                    },
                )
            addView(grid, LayoutParams(-1, -2))
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldL: Int, oldT: Int) {
        super.onScrollChanged(l, t, oldL, oldT)
        val grid = grid
        if (grid != null) {
            grid.viewport(t, getHeight())
            if (
                t > oldT &&
                    t + 2 * getHeight() >= grid.getHeight() &&
                    getContext() is OfflineImeService
            ) {
                ((getContext() as OfflineImeService)).requestAllCandidates()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        grid?.viewport(getScrollY(), h)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action: Int = event.actionMasked
        val host = host
        if (host != null && action == MotionEvent.ACTION_DOWN) host.touching(true)
        try {
            return super.dispatchTouchEvent(event)
        } finally {
            if (
                host != null &&
                    (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            )
                post({ host.touching(false) })
        }
    }

    private fun dp(value: Int): Int = Math.round(value * getResources().displayMetrics.density)
}
