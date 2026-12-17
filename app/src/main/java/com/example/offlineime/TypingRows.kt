package com.example.offlineime

import android.view.View
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** One weighted child per letter row, or one composite child for an entire grid. */
internal enum class TypingRows(private val gridRows: Int, private vararg val weights: Float) {
    LETTERS(0, 1f, 1f, 1f),
    NUMBER_AND_LETTERS(0, .78f, 1f, 1f, 1f),
    TABLET(0, .86f, 1f, 1f, 1f),
    GRID(3, 1f),
    NUMERIC(4, 1f);

    private val weightSum = weights.sum()

    fun limitPx(density: Float): Int = if (gridRows > 0) (96 * density).roundToInt() * gridRows
        else ((100 * density).roundToInt() * weightSum).roundToInt()

    fun constrain(parent: LinearLayout, spacer: View?, target: Int) {
        if (spacer == null || spacer.parent !== parent) return
        val start = parent.indexOfChild(spacer) + 1
        val end = start + weights.size
        if (start < 1 || end > parent.childCount) return
        var fixed = parent.paddingTop + parent.paddingBottom
        for (index in 0 until parent.childCount) {
            if (index in start until end) continue
            val child = parent.getChildAt(index)
            if (child !== spacer && child.visibility != View.GONE) fixed += child.layoutParams.height.coerceAtLeast(0)
        }
        val density = parent.resources.displayMetrics.density
        val cap = limitPx(density)
        val overflow = target - fixed > cap
        spacer.visibility = if (overflow) View.VISIBLE else View.GONE
        val rowPx = (100 * density).roundToInt()
        for (i in weights.indices) {
            val params = parent.getChildAt(start + i).layoutParams as LinearLayout.LayoutParams
            params.height = when {
                !overflow -> 0
                gridRows > 0 -> cap
                else -> (rowPx * weights[i]).roundToInt()
            }
            params.weight = if (overflow) 0f else weights[i]
        }
    }
}
