package com.example.offlineime

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import java.util.ArrayList

/** Packs short candidates tightly while giving phrases their natural width. */
internal class DenseCandidateLayout : ViewGroup {
    private val cells: MutableList<Rect> = ArrayList()
    private val gap: Int

    constructor(context: Context) : super(context) {
        gap = Math.round(2 * getResources().displayMetrics.density)
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        cells.add(indexOfChild(child), Rect())
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        // Geometry is recalculated for every child during the next measure pass.
        if (cells.isNotEmpty()) cells.removeAt(cells.size - 1)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        var width: Int = MeasureSpec.getSize(widthSpec)
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED)
            width = getResources().displayMetrics.widthPixels
        val available: Int = Math.max(1, width - getPaddingLeft() - getPaddingRight())
        var first: Int = -1
        var used: Int = 0
        var rowHeight: Int = 0
        var top: Int = getPaddingTop()
        for (i in 0 until getChildCount()) {
            val child: View = getChildAt(i)
            if (child.visibility == GONE) {
                cells[i].setEmpty()
                continue
            }
            val params: LayoutParams = child.layoutParams
            val childWidth: Int =
                (if (params.width >= 0) Math.min(available, params.width) else available)
            child.measure(
                MeasureSpec.makeMeasureSpec(
                    childWidth,
                    (if (params.width == LayoutParams.WRAP_CONTENT) MeasureSpec.AT_MOST
                    else MeasureSpec.EXACTLY),
                ),
                MeasureSpec.makeMeasureSpec(
                    Math.max(0, params.height),
                    (if (params.height >= 0) MeasureSpec.EXACTLY else MeasureSpec.UNSPECIFIED),
                ),
            )
            val cellWidth: Int = Math.min(available, child.getMeasuredWidth())
            if (first >= 0 && used + gap + cellWidth > available) {
                top += finishRow(first, i, used, rowHeight, available, top, true) + gap
                first = -1
                used = 0
                rowHeight = 0
            }
            if (first < 0) first = i else used += gap
            cells[i].set(0, 0, cellWidth, 0)
            used += cellWidth
            rowHeight = Math.max(rowHeight, child.getMeasuredHeight())
        }
        if (first >= 0)
            top += finishRow(first, getChildCount(), used, rowHeight, available, top, false)
        setMeasuredDimension(
            resolveSize(width, widthSpec),
            resolveSize(top + getPaddingBottom(), heightSpec),
        )
    }

    private fun finishRow(
        first: Int,
        end: Int,
        used: Int,
        height: Int,
        available: Int,
        top: Int,
        fill: Boolean,
    ): Int {
        var count: Int = 0
        for (i in first until end) if (getChildAt(i).visibility != GONE) count++
        val spare: Int = (if (fill) Math.max(0, available - used) else 0)
        var left: Int = getPaddingLeft()
        var position: Int = 0
        for (i in first until end) {
            val child: View = getChildAt(i)
            if (child.visibility == GONE) continue
            val bounds: Rect = cells[i]
            val width: Int =
                bounds.width() + spare / count + ((if (position < spare % count) 1 else 0))
            child.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
            )
            bounds.set(left, top, left + width, top + height)
            left += width + gap
            position++
        }
        return height
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (i in 0 until getChildCount()) {
            val child: View = getChildAt(i)
            if (child.visibility == GONE) continue
            val bounds: Rect = cells[i]
            child.layout(bounds.left, bounds.top, bounds.right, bounds.bottom)
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
}
