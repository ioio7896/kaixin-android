package com.example.offlineime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import java.util.function.BiConsumer
import java.util.function.Consumer

/**
 * Recycles visible grid rows with precomputed cell models, press feedback, subtle skin-tone corner
 * indicators, and lightweight section headers.
 */
internal class EmojiGridAdapter : BaseAdapter {
    companion object {
        private const val VIEW_TYPE_TILES: Int = 0
        private const val VIEW_TYPE_SECTION: Int = 1

        private fun blendAlpha(color: Int, alpha: Float): Int {
            val a: Int = Math.max(0, Math.min(255, Math.round(255f * alpha)))
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }
    }

    private val context: Context
    private val theme: KeyboardTheme
    private val commit: Consumer<String>
    private val menu: BiConsumer<View, String>
    private var rows: List<Row> = emptyList()
    private var size = EmojiSize.MEDIUM
    private var sortable = emptySet<String>()
    var onReorder: ((String, String) -> Unit)? = null

    private class Move(val owner: EmojiGridAdapter, val source: String)

    private val density: Float
    private val pressedColor: Int
    private val indicatorColor: Int
    private val tileClickListener: View.OnClickListener
    private val tileLongClickListener: View.OnLongClickListener

    class Cell(
        @JvmField val rawGlyph: String,
        @JvmField val output: String,
        @JvmField val description: String,
        @JvmField val hasTones: Boolean,
    )

    class Row {
        @JvmField val sectionTitle: String?
        @JvmField val cells: List<Cell>
        @JvmField val columns: Int
        @JvmField val height: Int
        @JvmField val wide: Boolean

        constructor(sectionTitle: String) {
            this.sectionTitle = sectionTitle
            this.cells = emptyList()
            this.columns = 1
            this.height = 28
            this.wide = false
        }

        constructor(cells: List<Cell>, columns: Int, height: Int, wide: Boolean) {
            this.sectionTitle = null
            this.cells = cells.orEmpty()
            this.columns = columns
            this.height = height
            this.wide = wide
        }

        fun isSection(): Boolean = sectionTitle != null
    }

    constructor(
        context: Context,
        theme: KeyboardTheme,
        commit: Consumer<String>,
        menu: BiConsumer<View, String>,
    ) {
        this.context = context
        this.theme = theme
        this.commit = commit
        this.menu = menu
        this.density = context.resources.displayMetrics.density
        this.pressedColor = blendAlpha(theme.accent, 0.20f)
        this.indicatorColor = blendAlpha(theme.text, 0.36f)
        this.tileClickListener =
            View.OnClickListener { view ->
                val tag: Any? = view.getTag()
                if (tag is Cell) this.commit.accept(tag.output)
            }
        this.tileLongClickListener =
            View.OnLongClickListener longPress@{ view ->
                val tag: Any? = view.getTag()
                if (tag is Cell) {
                    if (
                        tag.rawGlyph in sortable &&
                            view.startDragAndDrop(
                                null,
                                View.DragShadowBuilder(view),
                                Move(this, tag.rawGlyph),
                                0,
                            )
                    )
                        return@longPress true
                    this.menu.accept(view, tag.rawGlyph)
                    return@longPress true
                }
                return@longPress false
            }
    }

    fun display(content: List<Row>, scale: EmojiSize, draggable: Set<String>) {
        rows = content
        size = scale
        sortable = draggable
        notifyDataSetChanged()
    }

    private val dropListener =
        View.OnDragListener { view, event ->
            val move = event.localState as? Move ?: return@OnDragListener false
            if (move.owner !== this) return@OnDragListener false
            val target = (view.tag as? Cell)?.rawGlyph
            val valid = target != null && target in sortable && move.source in sortable
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> return@OnDragListener valid
                DragEvent.ACTION_DRAG_ENTERED -> if (valid) view.setBackgroundColor(pressedColor)
                DragEvent.ACTION_DRAG_EXITED,
                DragEvent.ACTION_DRAG_ENDED -> view.background = createPressableBackground()
                DragEvent.ACTION_DROP -> {
                    if (!valid) return@OnDragListener false
                    onReorder?.invoke(move.source, target)
                }
            }
            true
        }

    override fun getViewTypeCount(): Int = 2

    override fun getItemViewType(position: Int): Int =
        (if (rows[position].isSection()) VIEW_TYPE_SECTION else VIEW_TYPE_TILES)

    override fun isEnabled(position: Int): Boolean = !rows[position].isSection()

    override fun getCount(): Int = rows.size

    override fun getItem(position: Int): Any = rows[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
        val row: Row = rows[position]
        if (row.isSection()) {
            val header: TextView =
                (if (recycled is TextView) (recycled as TextView) else TextView(context))
            ensureRowHeight(header, dp(row.height))
            header.setGravity((Gravity.CENTER_VERTICAL or Gravity.START))
            header.setPadding(dp(8), dp(4), dp(8), dp(2))
            header.setTextSize(12f)
            header.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            header.setTextColor(blendAlpha(theme.text, 0.76f))
            header.setText(row.sectionTitle)
            return header
        }
        val line: LinearLayout =
            (if (recycled is LinearLayout) (recycled as LinearLayout) else LinearLayout(context))
        ensureRowHeight(line, dp(row.height))
        while (line.childCount < row.columns) {
            val tile = EmojiTileView(context, indicatorColor, density)
            tile.setGravity(Gravity.CENTER)
            tile.setMaxLines(2)
            tile.setBackground(createPressableBackground())
            tile.setOnClickListener(tileClickListener)
            tile.setOnLongClickListener(tileLongClickListener)
            tile.setOnDragListener(dropListener)
            line.addView(tile, LinearLayout.LayoutParams(0, -1, 1f))
        }
        while (line.childCount > row.columns) line.removeViewAt(line.childCount - 1)
        val textPad: Int = (if (row.wide) dp(3) else 0)
        val textSize = if (row.wide) size.wideText else size.text
        for (i in 0 until row.columns) {
            val tile: EmojiTileView = (line.getChildAt(i) as EmojiTileView)
            if (i >= row.cells.size) {
                tile.setTag(null)
                tile.setHasToneIndicator(false)
                tile.setVisibility(View.INVISIBLE)
                continue
            }
            val cell: Cell = row.cells[i]
            tile.setTag(cell)
            AccessibilitySupport.longClick(
                tile,
                if (cell.rawGlyph in sortable) "拖动调整收藏顺序" else "预览、收藏或选择肤色",
            )
            tile.setVisibility(View.VISIBLE)
            tile.setText(cell.output)
            tile.setTextSize(textSize)
            tile.setPadding(textPad, 0, textPad, 0)
            tile.setTextColor(theme.text)
            tile.setContentDescription(cell.description)
            tile.setHasToneIndicator(cell.hasTones)
        }
        return line
    }

    private fun ensureRowHeight(view: View, heightPx: Int) {
        val lp = view.layoutParams
        if (lp is AbsListView.LayoutParams) {
            if (lp.height != heightPx) {
                lp.height = heightPx
                view.setLayoutParams(lp)
            }
        } else {
            view.setLayoutParams(AbsListView.LayoutParams(-1, heightPx))
        }
    }

    private fun createPressableBackground(): StateListDrawable {
        val pressed = GradientDrawable()
        pressed.setColor(pressedColor)
        pressed.setCornerRadius(dp(8).toFloat())
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        return states
    }

    private fun dp(size: Int): Int = Math.round(size * density)

    /** Lightweight TextView that draws a tiny bottom-right corner triangle for skin-tone emojis. */
    private class EmojiTileView : TextView {
        private val indicatorPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val triangle: Path = Path()
        private val cornerSize: Float
        private val cornerInset: Float
        private var hasToneIndicator: Boolean = false

        constructor(context: Context, indicatorColor: Int, density: Float) : super(context) {
            indicatorPaint.setColor(indicatorColor)
            indicatorPaint.setStyle(Paint.Style.FILL)
            cornerSize = 4.5f * density
            cornerInset = 3.5f * density
        }

        fun setHasToneIndicator(show: Boolean) {
            if (hasToneIndicator != show) {
                hasToneIndicator = show
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!hasToneIndicator) return
            val right: Float = getWidth() - cornerInset
            val bottom: Float = getHeight() - cornerInset
            triangle.rewind()
            triangle.moveTo(right, bottom)
            triangle.lineTo(right - cornerSize, bottom)
            triangle.lineTo(right, bottom - cornerSize)
            triangle.close()
            canvas.drawPath(triangle, indicatorPaint)
        }
    }
}
