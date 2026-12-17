package com.example.offlineime

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import java.util.ArrayDeque
import java.util.ArrayList

/** Full flow geometry, bounded live cells. No dependency on an OEM layout manager. */
internal class RecycledCandidateLayout : ViewGroup {
    companion object {
        private fun isCommonBmpHan(word: String): Boolean {
            if (word.length != 1) return false
            val c: Char = word[0]
            return (c >= '\u4E00' && c <= '\u9FFF') || (c >= '\u3400' && c <= '\u4DBF')
        }
    }

    fun interface Binder {
        fun bind(view: TextView, position: Int)
    }

    private val words: List<String>
    private val binder: Binder?
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val firstPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var singleHanWidth: Float = -1f
    private var singleHanFirstWidth: Float = -1f
    private var numberedDigitWidth: Float = -1f
    private var numberedSpaceWidth: Float = -1f
    private val bounds: ArrayList<Rect> = ArrayList()
    private val rowStarts: ArrayList<Int> = ArrayList()
    private val attached: SparseArray<TextView> = SparseArray()
    private val pool: ArrayDeque<TextView> = ArrayDeque()
    private val minimumWidth: Int
    private val cellHeight: Int
    private val horizontalPadding: Int
    private val gap: Int
    private val numbered: Boolean
    private var geometryWidth: Int = -1
    private var totalHeight: Int = 0
    private var viewportTop: Int = 0
    private var viewportHeight: Int = 0
    private var rows: Int = 0

    fun focusedWord(): String {
        for (i in 0 until attached.size()) if (attached.valueAt(i).isAccessibilityFocused())
            return words[attached.keyAt(i)]
        return ""
    }

    fun wordTop(word: String): Int {
        val position: Int = words.indexOf(word)
        if (position < 0 || bounds.isEmpty()) return -1
        return bounds[position].top
    }

    constructor(
        context: Context
    ) : this(
        context,
        emptyList(),
        17 * context.resources.displayMetrics.scaledDensity,
        null,
        null,
        false,
        Math.round(48 * context.resources.displayMetrics.density),
        Math.round(48 * context.resources.displayMetrics.density),
        0,
        null,
    ) {}

    /** {@code textPx} 与 {@code typeface} 必须和单元格实际字体一致，避免加粗或序号导致截断。 */
    constructor(
        context: Context,
        words: List<String>,
        textPx: Float,
        typeface: android.graphics.Typeface?,
        firstTypeface: android.graphics.Typeface?,
        numbered: Boolean,
        minimumWidth: Int,
        cellHeight: Int,
        padding: Int,
        binder: Binder?,
    ) : super(context) {
        this.words = ArrayList(words)
        this.binder = binder
        this.minimumWidth = minimumWidth
        this.cellHeight = cellHeight
        this.horizontalPadding = padding
        this.numbered = numbered
        gap = 0
        paint.setTextSize(textPx)
        if (typeface != null) paint.setTypeface(typeface)
        firstPaint.setTextSize(textPx)
        firstPaint.setTypeface((if (firstTypeface != null) firstTypeface else paint.getTypeface()))
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES)
        setClipChildren(false)
    }

    fun viewport(top: Int, height: Int) {
        var top = top
        var height = height
        top = Math.max(0, top)
        height = Math.max(cellHeight, height)
        if (top != viewportTop || height != viewportHeight) {
            viewportTop = top
            viewportHeight = height
            requestLayout()
        }
    }

    private fun measureCandidateWidth(index: Int, word: String, measure: Paint): Float {
        var textWidth: Float
        if (isCommonBmpHan(word)) {
            if (index == 0) {
                if (singleHanFirstWidth < 0f) singleHanFirstWidth = measure.measureText("中")
                textWidth = singleHanFirstWidth
            } else {
                if (singleHanWidth < 0f) singleHanWidth = measure.measureText("中")
                textWidth = singleHanWidth
            }
        } else {
            textWidth = measure.measureText(word)
        }
        if (numbered) {
            if (numberedDigitWidth < 0f) {
                numberedDigitWidth = paint.measureText("8")
                numberedSpaceWidth = paint.measureText(" ")
            }
            val num: Int = index + 1
            val digits: Int =
                (if (num < 10) 1 else (if (num < 100) 2 else (if (num < 1000) 3 else 4)))
            textWidth +=
                (digits * numberedDigitWidth + numberedSpaceWidth) * CandidateTextStyle.NUMBER_SCALE
        }
        return textWidth
    }

    private fun geometry(width: Int) {
        if (geometryWidth == width) return
        geometryWidth = width
        bounds.clear()
        rowStarts.clear()
        rows = 0
        if (words.isNotEmpty()) rowStarts.add(0)
        var left: Int = 0
        var top: Int = 0
        var first: Int = 0
        for (i in 0 until words.size) {
            val measure: Paint = (if (i == 0) firstPaint else paint)
            val textWidth: Float = measureCandidateWidth(i, words[i], measure)
            val desired: Int =
                Math.max(
                    minimumWidth,
                    (Math.ceil(textWidth.toDouble())).toInt() + horizontalPadding * 2,
                )
            val cellWidth: Int = Math.min(width, desired)
            if (left > 0 && left + cellWidth > width) {
                fillRow(first, i, width - (left - gap))
                first = i
                left = 0
                top += cellHeight + gap
                rows++
                rowStarts.add(i)
            }
            bounds.add(Rect(left, top, left + cellWidth, top + cellHeight))
            left += cellWidth + gap
        }
        if (words.isNotEmpty()) rows++
        totalHeight = (if (words.isEmpty()) cellHeight else top + cellHeight)
    }

    private fun fillRow(first: Int, end: Int, spare: Int) {
        val count: Int = end - first
        var offset: Int = 0
        for (i in first until end) {
            val rect: Rect = bounds[i]
            var extra: Int =
                Math.max(0, spare) / count +
                    ((if (i - first < Math.max(0, spare) % count) 1 else 0))
            extra = Math.min(extra, Math.round(32 * getResources().displayMetrics.density))
            rect.offset(offset, 0)
            rect.right += extra
            offset += extra
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val started: Long = ImePerformanceMonitor.start()
        val width: Int = Math.max(1, MeasureSpec.getSize(widthSpec))
        geometry(width)
        val visibleHeight: Int =
            (if (viewportHeight > 0) viewportHeight
            else getResources().displayMetrics.heightPixels / 2)
        val fromY: Int = Math.max(0, viewportTop - cellHeight * 2)
        val toY: Int = viewportTop + visibleHeight + cellHeight * 2
        for (i in attached.size() - 1 downTo 0) {
            val position: Int = attached.keyAt(i)
            val view: TextView = attached.valueAt(i)
            val rect: Rect = bounds[position]
            if (
                (rect.bottom < fromY || rect.top > toY) &&
                    !view.isAccessibilityFocused() &&
                    !view.hasFocus() &&
                    !view.isPressed()
            ) {
                removeViewInLayout(view)
                attached.removeAt(i)
                if (pool.size < 48) pool.addLast(view)
            }
        }
        val firstRow: Int =
            Math.min(
                rows,
                Math.max(0, (fromY - cellHeight + cellHeight + gap - 1) / (cellHeight + gap)),
            )
        val endRow: Int = Math.min(rows, toY / (cellHeight + gap) + 1)
        val firstPosition: Int = (if (firstRow < rows) rowStarts[firstRow] else words.size)
        val endPosition: Int = (if (endRow < rows) rowStarts[endRow] else words.size)
        for (position in firstPosition until endPosition) {
            val rect: Rect = bounds[position]
            if (rect.bottom < fromY || rect.top > toY) continue
            var view: TextView? = attached[position]
            if (view == null) {
                view = pool.pollFirst()
                if (view == null) {
                    view = TextView(getContext())
                    view.setId(View.generateViewId())
                }
                if (binder == null) view.setText(words[position]) else binder.bind(view, position)
                attached.put(position, view)
                addViewInLayout(view, -1, LayoutParams(rect.width(), cellHeight), true)
            }
        }
        for (i in 0 until attached.size()) {
            val view: TextView = attached.valueAt(i)
            val rect: Rect = bounds[attached.keyAt(i)]
            view.measure(
                MeasureSpec.makeMeasureSpec(rect.width(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(totalHeight, heightSpec))
        ImePerformanceMonitor.stage(
            getContext(),
            "candidate_measure",
            started,
            attached.size(),
            false,
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var previousId: Int = View.NO_ID
        for (i in 0 until attached.size()) {
            val rect: Rect = bounds[attached.keyAt(i)]
            val view: TextView = attached.valueAt(i)
            view.setAccessibilityTraversalAfter(previousId)
            previousId = view.getId()
            view.layout(rect.left, rect.top, rect.right, rect.bottom)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(rows, -1, false))
    }

    override fun generateDefaultLayoutParams(): LayoutParams = LayoutParams(-2, -2)
}
