package com.example.offlineime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.roundToInt

/** Scroll anchors live as long as the keyboard. Do not retain queries, glyphs or views. */
internal class EmojiPanelState {
    data class Anchor(val row: Int, val top: Int)

    val anchors = mutableMapOf<String, Anchor>()
    var category = "最近"
}

// Built only by KeyboardView with a live IME session. This view is never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
internal class EmojiPanelView(
    private val service: OfflineImeService,
    private val theme: KeyboardTheme,
    private val state: EmojiPanelState,
    private val legacy: Boolean,
    private val key: Consumer<String>,
    private val popup: BiConsumer<View, RoundedCardPopup>,
) : LinearLayout(service) {
    private val prefs = service.getSharedPreferences("emoji", Context.MODE_PRIVATE)
    private val layouts = EmojiLayouts(service.applicationContext, prefs)
    private val request = EmojiWork.Request()
    private val rail = ScrollView(context)
    private val tabs = linkedMapOf<String, TextView>()
    private val chips = HorizontalScrollView(context)
    private val list = ListView(context)
    private val message = TextView(context)
    private var catalog: EmojiCatalog? = null
    private val grid = EmojiGridAdapter(context, theme, { key.accept("表情:" + it) }, ::preview)
    private var scale =
        EmojiSize.entries.firstOrNull { it.name == prefs.getString("size", null) }
            ?: EmojiSize.MEDIUM
    private var toneRevision = 0L
    private var sorting = false
    private var rendered: String? = null
    private var loadedWidth = 0
    private var disposed = false
    private var markers = false
    private var query = ""
    private val category
        get() = if (markers) EmojiLayouts.MARKERS else state.category

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    init {
        orientation = HORIZONTAL
        rail.isVerticalScrollBarEnabled = false
        val column =
            LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(dp(2), dp(2), dp(2), dp(4))
            }
        for (name in EmojiCatalog.CATEGORIES) {
            val label = EmojiCatalog.categoryLabel(name)
            val tab =
                TextView(context).apply {
                    text = label
                    textSize = if (label == name) 12f else 20f
                    gravity = Gravity.CENTER
                    isSingleLine = true
                    contentDescription = name
                    setOnClickListener { key.accept("表情分类:" + name) }
                }
            column.addView(tab, LayoutParams(-1, dp(36)))
            tabs[name] = tab
        }
        rail.addView(column, FrameLayout.LayoutParams(-1, -2))
        addView(rail, LayoutParams(dp(50), -1))
        val right = LinearLayout(context).apply { orientation = VERTICAL }
        chips.isHorizontalScrollBarEnabled = false
        right.addView(chips, LayoutParams(-1, dp(36)))
        val body = FrameLayout(context)
        list.divider = null
        list.setSelector(android.R.color.transparent)
        list.itemsCanFocus = true
        list.isVerticalScrollBarEnabled = true
        list.adapter = grid
        body.addView(list, FrameLayout.LayoutParams(-1, -1))
        message.gravity = Gravity.CENTER
        message.setTextColor(theme.text)
        message.textSize = 14f
        message.visibility = GONE
        body.addView(message, FrameLayout.LayoutParams(-1, -1))
        right.addView(body, LayoutParams(-1, 0, 1f))
        addView(right, LayoutParams(0, -1, 1f))
        body.addOnLayoutChangeListener { _, left, _, rightEdge, _, _, _, _, _ ->
            val width = ((rightEdge - left) / resources.displayMetrics.density).roundToInt()
            if (width > 0 && width != loadedWidth) {
                remember()
                loadedWidth = width
                load()
            }
        }
        grid.onReorder = { source, target ->
            if (sorting && service.mayRememberEdit() && source != target) {
                EmojiPreferences.reorder(prefs, source, target)
                refresh(false)
            }
        }
    }

    fun show(selected: String, search: String, useMarkers: Boolean) {
        remember()
        state.category = selected
        markers = useMarkers
        query = if (markers) "" else search
        sorting = false
        rail.visibility = if (markers) GONE else VISIBLE
        for ((name, tab) in tabs) {
            val active = query.isEmpty() && name == selected
            AccessibilitySupport.selected(tab, active)
            tab.setTextColor(if (active) theme.accent else theme.text)
            tab.background = if (active) pill(true) else null
            if (active)
                tab.post {
                    if (tab.isSelected && !disposed) {
                        val y = rail.scrollY
                        if (tab.top < y || tab.bottom > y + rail.height)
                            rail.scrollTo(0, (tab.top - dp(36)).coerceAtLeast(0))
                    }
                }
        }
        updateChips()
        load()
    }

    fun refresh(toneChanged: Boolean) {
        remember()
        if (toneChanged) toneRevision++
        updateChips()
        load()
    }

    fun dispose() {
        remember()
        disposed = true
        request.cancel()
    }

    override fun onDetachedFromWindow() {
        remember()
        request.cancel()
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (loadedWidth > 0 && rendered == null) load()
    }

    private fun remember() {
        val name = rendered ?: return
        if (name.isNotEmpty() && list.childCount > 0)
            state.anchors[name] =
                EmojiPanelState.Anchor(list.firstVisiblePosition, list.getChildAt(0).top)
    }

    private fun load() {
        if (disposed || loadedWidth <= 0) return
        val search = query
        val name = if (search.isEmpty()) category else ""
        val pageKey = EmojiLayouts.Key(category, loadedWidth, scale, toneRevision)
        val anchor = state.anchors[name]
        rendered = null
        list.visibility = INVISIBLE
        message.setOnClickListener(null)
        message.isClickable = false
        message.text = "正在加载…"
        message.visibility = VISIBLE
        request.submit({ layouts.load(pageKey, search, legacy) }) { page ->
            if (page == null) {
                message.text = "加载失败，点此重试"
                message.setOnClickListener { load() }
                return@submit
            }
            catalog = page.catalog
            val draggable = if (sorting) EmojiPreferences.favorites(prefs).toSet() else emptySet()
            grid.display(page.rows, scale, draggable)
            rendered = name
            if (page.rows.isEmpty()) {
                message.text = if (search.isNotEmpty()) "没有找到表情" else "长按表情可收藏或选择肤色"
            } else {
                message.visibility = GONE
                list.visibility = VISIBLE
                list.setSelectionFromTop(
                    (anchor?.row ?: 0).coerceIn(page.rows.indices),
                    anchor?.top ?: 0,
                )
            }
        }
    }

    private fun pill(active: Boolean) =
        GradientDrawable().apply {
            setColor(if (active) KeyboardTheme.mix(theme.key, theme.accent, .17) else theme.key)
            cornerRadius = dp(12).toFloat()
        }

    private fun updateChips() {
        chips.removeAllViews()
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fun chip(label: String, active: Boolean, action: () -> Unit) {
            val button =
                TextView(context).apply {
                    text = label
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setPadding(dp(10), 0, dp(10), 0)
                    setTextColor(if (active) theme.accent else theme.text)
                    background = pill(active)
                    setOnClickListener { action() }
                }
            row.addView(button, LayoutParams(-2, dp(30)).apply { marginStart = dp(4) })
        }
        if (query.isNotEmpty()) {
            for (tag in EmojiCatalog.SEARCH_HOT_TAGS) chip(tag, query == tag) {
                key.accept("快捷搜索表情:" + tag)
            }
        } else if (service.mayRememberEdit()) {
            if (category == "收藏" && EmojiPreferences.favorites(prefs).size > 1) {
                chip(if (sorting) "完成排序" else "拖动排序", sorting) {
                    sorting = !sorting
                    refresh(false)
                }
                if (sorting)
                    row.addView(
                        TextView(context).apply {
                            text = "长按并拖到目标位置"
                            setTextColor(theme.text)
                            textSize = 12f
                            setPadding(dp(8), 0, dp(8), 0)
                        }
                    )
            }
            if (!sorting && (category == "收藏" || category == "颜文字"))
                chip("＋ 自定义", true) { key.accept("添加自定义表情") }
        }
        if (query.isEmpty() && category == "颜文字") {
            EmojiCatalog.kaomojiGroups().forEach { group ->
                chip(group, false) {
                    if (rendered == "颜文字") {
                        val rowIndex =
                            (0 until grid.count).firstOrNull {
                                (grid.getItem(it) as EmojiGridAdapter.Row).sectionTitle == group
                            }
                        if (rowIndex != null) list.setSelectionFromTop(rowIndex, 0)
                    }
                }
            }
        }
        chips.visibility = if (row.childCount == 0) GONE else VISIBLE
        chips.addView(row, FrameLayout.LayoutParams(-2, -1))
        chips.scrollTo(0, 0)
    }

    fun chooseSize(anchor: View) {
        val menu = RoundedCardPopup.keyboard(context, "表情大小", theme)
        for (size in EmojiSize.entries) {
            menu.item(size.label, null, null, scale == size, false) {
                if (scale != size) {
                    scale = size
                    prefs.edit().putString("size", size.name).apply()
                    refresh(false)
                }
            }
        }
        popup.accept(anchor, menu)
    }

    private fun preview(anchor: View, glyph: String) {
        val data = catalog ?: return
        val menu = RoundedCardPopup.keyboard(context, data.description(glyph), theme)
        val preferred = EmojiPreferences.preferred(prefs, data, glyph)
        val preview =
            TextView(context).apply {
                text = preferred
                setTextColor(theme.text)
                textSize = if (EmojiCatalog.isWideTile(glyph)) 22f else 44f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(10))
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        menu.content(preview)
        for (tone in data.skinTones(glyph)) {
            menu.item(tone, data.description(tone), null, tone == preferred, false) {
                key.accept("表情肤色:" + tone)
            }
        }
        if (service.mayRememberEdit()) {
            fun item(title: String, action: String, destructive: Boolean = false) {
                menu.item(title, null, null, false, destructive) { key.accept(action) }
            }
            if (EmojiPreferences.isCustomEntry(prefs, glyph)) {
                item("删除自定义表情", "删除自定义表情:" + glyph, true)
            } else {
                val favorites = EmojiPreferences.favorites(prefs)
                val index = favorites.indexOf(glyph)
                item(if (index < 0) "收藏" else "取消收藏", "收藏表情:" + glyph)
                if (category == "收藏" && query.isEmpty() && index >= 0) {
                    if (index > 0) item("向前移动", "表情前移:" + glyph)
                    if (index < favorites.lastIndex) item("向后移动", "表情后移:" + glyph)
                }
            }
            if (
                category == "最近" &&
                    query.isEmpty() &&
                    EmojiPreferences.recent(prefs).any { data.base(it) == data.base(glyph) }
            )
                item("从最近移除", "移除最近表情:" + glyph)
            if (category in listOf("收藏", "颜文字", "组合")) item("添加自定义表情", "添加自定义表情")
        }
        popup.accept(anchor, menu)
    }
}
