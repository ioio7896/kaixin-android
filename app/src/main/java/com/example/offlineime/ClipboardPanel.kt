package com.example.offlineime

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Clipboard presentation only; storage and permission policy stay in the service. */
internal class ClipboardPanel : LinearLayout {
    companion object {
        private const val HEADER_HEIGHT_DP: Int = 42

        private fun blendColor(base: Int, overlay: Int, amount: Float): Int {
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

        private fun getIntPreference(
            prefs: android.content.SharedPreferences,
            key: String,
            fallback: Int,
        ): Int {
            try {
                return prefs.getInt(key, fallback)
            } catch (ignored: ClassCastException) {
                val value: String? = prefs.getString(key, null)
                if (value != null)
                    try {
                        return Integer.parseInt(value)
                    } catch (ignoredNumber: NumberFormatException) {}
                return fallback
            }
        }
    }

    private val callback: KeyboardView.Callback
    private val theme: KeyboardTheme
    private val dark: Boolean
    private val renderSettings: android.content.SharedPreferences
    private val menus: java.util.function.BiConsumer<View, RoundedCardPopup>
    private val expandedState: java.util.function.BooleanSupplier
    private val toggleExpanded: Runnable
    private var expandButton: android.widget.ImageButton? = null
    private var contentScroll: ScrollView? = null
    private var historyList: android.widget.ListView? = null
    private var firstRow: Int = 0
    private var firstTop: Int = 0
    private var historyContext: String = ""

    private fun addClipTools(selecting: Boolean, count: Int) {
        val scroll = HorizontalScrollView(getContext())
        scroll.setHorizontalScrollBarEnabled(false)
        val tools = LinearLayout(getContext())
        if (selecting) {
            for (order in arrayOf<String>("选择", "时间")) {
                val button = TextView(getContext())
                button.setText(getContext().getString(R.string.clipboard_merge_order, order))
                button.setTextSize(13f)
                button.setTextColor(theme.accent)
                button.setGravity(Gravity.CENTER)
                button.setPadding(dp(12), 0, dp(12), 0)
                button.setOnClickListener({ v ->
                    val menu: RoundedCardPopup =
                        RoundedCardPopup.keyboard(getContext(), "选择分隔符", theme)
                    for (sep in arrayOf<String>("换行", "空格", "逗号", "无间隔", "自定义")) menu.item(
                        sep,
                        null,
                        null,
                        false,
                        false,
                        { callback.onKey("剪贴工具:合并" + order + sep) },
                    )
                    menus.accept(v, menu)
                })
                tools.addView(button, LayoutParams(-2, dp(36)))
            }
        } else {
            val service: OfflineImeService = (getContext() as OfflineImeService)
            addPanelTextAction(tools, (if (service.clipPaused()) "恢复记录" else "暂停记录"), "剪贴工具:暂停0")
            if (!service.clipPaused())
                tools
                    .getChildAt(0)
                    .setOnClickListener({ v ->
                        val menu: RoundedCardPopup =
                            RoundedCardPopup.keyboard(getContext(), "暂停记录", theme)
                        for (minutes in intArrayOf(5, 30, -1)) menu.item(
                            (if (minutes < 0) "至下次解锁" else minutes.toString() + " 分钟"),
                            null,
                            null,
                            false,
                            false,
                            { callback.onKey("剪贴工具:暂停" + minutes) },
                        )
                        menus.accept(v, menu)
                    })
            addPanelTextAction(
                tools,
                (if (renderSettings.getBoolean("clipboard_continuous", false)) "连续 ✓" else "连续粘贴"),
                "剪贴工具:连续",
            )
            addPanelTextAction(tools, "顺序粘贴", "剪贴工具:顺序", count > 0)
            addPanelTextAction(tools, "倒序粘贴", "剪贴工具:倒序", count > 0)
            addPanelTextAction(tools, "清除最近一小时", "剪贴工具:一小时")
            val stats = TextView(getContext())
            stats.setText(getContext().getString(R.string.clipboard_stats, count))
            stats.setTextSize(12f)
            stats.setTextColor(theme.text)
            stats.setGravity(Gravity.CENTER)
            stats.setPadding(dp(8), 0, dp(8), 0)
            tools.addView(stats, LayoutParams(-2, dp(36)))
        }
        scroll.addView(tools)
        addView(scroll, LayoutParams(-1, dp(36)))
    }

    private var lastScrollContext: String = ""
    private var styleRevision: Long = -1L

    fun styleRevision(): Long = styleRevision

    fun setStyleRevision(revision: Long) {
        styleRevision = revision
    }

    constructor(
        context: Context
    ) : this(
        context,
        KeyboardView.requireService(context),
        KeyboardTheme.from(context, false),
        KeyboardTheme.resolveDark(context),
        { anchor, menu -> menu.show(anchor) },
        { false },
        {},
    ) {}

    constructor(
        context: Context,
        callback: KeyboardView.Callback,
        theme: KeyboardTheme,
        dark: Boolean,
        menus: java.util.function.BiConsumer<View, RoundedCardPopup>,
    ) : this(context, callback, theme, dark, menus, { false }, {}) {}

    constructor(
        context: Context,
        callback: KeyboardView.Callback,
        theme: KeyboardTheme,
        dark: Boolean,
        menus: java.util.function.BiConsumer<View, RoundedCardPopup>,
        expandedState: java.util.function.BooleanSupplier,
        toggleExpanded: Runnable,
    ) : super(context) {
        setOrientation(VERTICAL)
        this.callback = callback
        this.theme = theme
        this.dark = dark
        this.menus = menus
        this.expandedState = expandedState
        this.toggleExpanded = toggleExpanded
        renderSettings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    fun showClipboardHistory(
        values: List<ClipboardHistoryStore.Entry>?,
        filter: String,
        query: String?,
        confirmingClear: Boolean,
        undoAvailable: Boolean,
        multiSelect: Boolean,
        selected: Set<String>,
    ) {
        historyList
            ?.takeIf { it.childCount > 0 }
            ?.let { historyList ->
                firstRow = historyList.getFirstVisiblePosition()
                firstTop = historyList.getChildAt(0).getTop()
            }
        val scrollContext: String = "history:" + filter + ":" + ((query ?: ""))
        val savedScrollY: Int =
            (if (contentScroll != null && (scrollContext == lastScrollContext))
                (contentScroll?.scrollY ?: 0)
            else 0)
        lastScrollContext = scrollContext
        removeAllViews()
        expandButton = null
        contentScroll = null
        val empty: Boolean = values == null || values.isEmpty()
        val searching: Boolean = query != null && query.isNotEmpty()
        val twoCol: Boolean = isTwoColumnEnabled()
        val header: LinearLayout = clipboardControlHeader()
        if (searching && !multiSelect && !undoAvailable && !confirmingClear) {
            addInlineSearchChip(header, query)
        } else {
            addClipboardFilters(header, filter)
            if (!multiSelect)
                addClipboardIcon(header, R.drawable.ic_panel_search, "搜索", "搜索剪贴板", true, 32, 7)
        }
        // Clear applies to the entire history, even if the active filter has no results.
        val hasHistory: Boolean = ((getContext() as OfflineImeService)).hasClipboardHistory()
        if (multiSelect) {
            addPanelTextAction(
                header,
                "删除(" + selected.size + ")",
                "删除所选剪贴板",
                selected.isNotEmpty(),
            )
            addPanelTextAction(header, "完成", "退出剪贴板多选")
        } else if (undoAvailable) addPanelTextAction(header, "撤销删除", "撤销清空剪贴板")
        else if (confirmingClear) {
            addPanelTextAction(header, "确定清空", "确认清空剪贴板")
            addPanelTextAction(header, "取消", "取消清空剪贴板")
        } else {
            if (canTwoColumn()) {
                addColumnToggle(
                    header,
                    twoCol,
                    {
                        showClipboardHistory(
                            values,
                            filter,
                            query,
                            confirmingClear,
                            undoAvailable,
                            multiSelect,
                            selected,
                        )
                    },
                )
            }
            if (!searching) {
                addPanelTextAction(header, "多选", "剪贴板多选", hasHistory && !empty)
                addClipboardIcon(
                    header,
                    R.drawable.ic_panel_clear,
                    "清空",
                    "清空剪贴板",
                    hasHistory,
                    32,
                    7,
                )
            }
        }
        addExpandToggle(header)
        addView(header, LayoutParams(-1, dp(HEADER_HEIGHT_DP)))
        addClipTools(multiSelect, (if (values == null) 0 else values.size))
        if (historyContext != scrollContext) {
            firstRow = 0
            firstTop = 0
        }
        historyContext = scrollContext
        historyList = null
        val list = LinearLayout(getContext())
        list.setOrientation(VERTICAL)
        if (empty) {
            list.setGravity(Gravity.CENTER)
            val title: String =
                (if (searching) "没有匹配的剪贴板内容"
                else
                    (if ("pinned" == filter) "暂无固定内容"
                    else (if ("recent" == filter) "暂无最近内容" else "暂无剪贴板内容")))
            val hint: String =
                (if (searching) "试试其他关键词，或清除搜索"
                else (if ("pinned" == filter) "长按内容卡片，可固定常用文字" else "复制文字后，打开剪贴板即可查看"))
            addClipboardEmptyState(list, title, hint)
            addView(list, LayoutParams(-1, 0, 1f))
            return
        }
        val historyList = android.widget.ListView(getContext()).also { this.historyList = it }
        historyList.setDivider(null)
        historyList.setPadding(dp(6), dp(2), dp(6), dp(4))
        val columns = if (twoCol) gridColumns() else 1
        historyList.setAdapter(
            object : android.widget.BaseAdapter() {
                override fun getCount(): Int = (values.size + columns - 1) / columns

                override fun getItem(i: Int): Any = values[i * columns]

                override fun getItemId(i: Int): Long = i.toLong()

                override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                    val pair: LinearLayout =
                        (if (recycled == null) LinearLayout(getContext())
                        else (recycled as LinearLayout))
                    pair.removeAllViews()
                    for (col in 0 until columns) {
                        val i: Int = position * columns + col
                        val cell = LinearLayout(getContext())
                        cell.setOrientation(VERTICAL)
                        if (i < values.size) {
                            val e: ClipboardHistoryStore.Entry = values[i]
                            addClipboardRow(
                                cell,
                                e,
                                i,
                                multiSelect,
                                selected.contains(e.text),
                                twoCol,
                            )
                        }
                        val params = LayoutParams(0, -2, 1f)
                        if (twoCol)
                            params.setMargins(
                                (if (col > 0) dp(3) else 0),
                                0,
                                (if (col < columns - 1) dp(3) else 0),
                                0,
                            )
                        pair.addView(cell, params)
                    }
                    return pair
                }
            }
        )
        addView(historyList, LayoutParams(-1, 0, 1f))
        historyList.setSelectionFromTop(firstRow, firstTop)
        if (scrollContext != lastAnimated) {
            historyList.setAlpha(0.6f)
            historyList.animate().alpha(1f).setDuration(110).start()
            lastAnimated = scrollContext
        }
    }

    private var lastAnimated: String = ""

    fun showQuickPhrases(phrases: List<QuickPhraseStore.Entry>?, status: String) {
        val scrollContext = "phrases"
        val savedScrollY: Int =
            (if (contentScroll != null && (scrollContext == lastScrollContext))
                (contentScroll?.scrollY ?: 0)
            else 0)
        lastScrollContext = scrollContext
        removeAllViews()
        expandButton = null
        contentScroll = null
        val twoCol: Boolean = isTwoColumnEnabled()
        val header: LinearLayout = clipboardHeader("快捷短语")
        if (canTwoColumn()) addColumnToggle(header, twoCol, { showQuickPhrases(phrases, status) })
        addExpandToggle(header)
        addView(header, LayoutParams(-1, dp(HEADER_HEIGHT_DP)))
        val scroll = ScrollView(getContext())
        scroll.setFillViewport(true)
        scroll.setVerticalScrollBarEnabled(true)
        val list = LinearLayout(getContext())
        list.setOrientation(VERTICAL)
        list.setPadding(dp(6), dp(2), dp(6), dp(4))
        if (phrases == null || phrases.isEmpty()) {
            list.setGravity(Gravity.CENTER)
            addClipboardEmptyState(
                list,
                (if (status.isEmpty()) "暂无快捷短语" else status),
                "请在设置首页的“快捷短语”中添加；点按短语输入，长按可编辑或删除",
                R.drawable.ic_toolbar_phrases,
            )
        } else {
            if (!twoCol) {
                for (phrase in phrases) addQuickPhraseRow(list, phrase, false)
            } else {
                val columns = gridColumns()
                for (i in phrases.indices step columns) {
                    val row = LinearLayout(context)
                    row.isBaselineAligned = false
                    repeat(columns) { col ->
                        val cell = LinearLayout(context)
                        cell.orientation = VERTICAL
                        if (i + col < phrases.size) addQuickPhraseRow(cell, phrases[i + col], true)
                        row.addView(cell, LayoutParams(0,-2,1f).apply { setMargins(dp(3),0,dp(3),0) })
                    }
                    list.addView(row, LayoutParams(-1,-2))
                }
            }
        }
        scroll.addView(list, android.widget.FrameLayout.LayoutParams(-1, -2))
        contentScroll = scroll
        addView(scroll, LayoutParams(-1, 0, 1f))
        if (savedScrollY > 0) {
            val restoreY: Int = savedScrollY
            scroll.post({ scroll.scrollTo(0, restoreY) })
        }
    }

    private fun gridColumns(): Int {
        val width = KeyboardPlacement.width(context, renderSettings)
        val requested = SettingsRepository.integer(renderSettings,"pad_columns",0)
        return if (requested < 2 || width < 600) PadRules.columns(width)
            else minOf(requested, PadRules.columns(width))
    }

    private fun canTwoColumn(): Boolean =
        KeyboardPlacement.width(getContext(), renderSettings) >= 320

    private fun isTwoColumnEnabled(): Boolean {
        val width: Int = KeyboardPlacement.width(getContext(), renderSettings)
        if (width < 320) return false
        return renderSettings.getBoolean("clipboard_two_column", width >= 600)
    }

    private fun addInlineSearchChip(header: LinearLayout, query: String) {
        val chip = LinearLayout(getContext())
        chip.setOrientation(HORIZONTAL)
        chip.setGravity(Gravity.CENTER_VERTICAL)
        val chipBg: GradientDrawable = roundRect(theme.keySurface, 16)
        chipBg.setStroke(Math.max(1, dp(1)), theme.keyBorder)
        chip.setBackground(chipBg)
        val searchIcon = android.widget.ImageView(getContext())
        searchIcon.setImageResource(R.drawable.ic_panel_search)
        searchIcon.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
        searchIcon.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN)
        searchIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        val searchIconLp = LayoutParams(dp(16), dp(16))
        searchIconLp.setMargins(dp(8), 0, dp(2), 0)
        chip.addView(searchIcon, searchIconLp)
        val text = TextView(getContext())
        text.setText(query)
        text.setTextSize(13f)
        text.setTextColor(theme.text)
        text.setSingleLine(true)
        text.setEllipsize(android.text.TextUtils.TruncateAt.END)
        text.setGravity(Gravity.CENTER_VERTICAL)
        text.setPadding(dp(4), 0, dp(4), 0)
        text.setContentDescription("搜索剪贴板，当前：" + query)
        text.setOnClickListener({ v -> callback.onKey("搜索剪贴板") })
        chip.addView(text, LayoutParams(0, -1, 1f))
        val clear = android.widget.ImageView(getContext())
        clear.setImageResource(R.drawable.ic_panel_close)
        clear.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
        clear.setPadding(dp(7), dp(7), dp(7), dp(7))
        clear.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN)
        clear.setContentDescription("清除剪贴板搜索")
        clear.setOnClickListener({ v -> callback.onKey("清除剪贴板搜索") })
        chip.addView(clear, LayoutParams(dp(30), -1))
        val lp = LayoutParams(0, dp(32), 1f)
        lp.setMargins(dp(2), 0, dp(4), 0)
        header.addView(chip, lp)
    }

    private fun addColumnToggle(row: LinearLayout, twoCol: Boolean, rerender: Runnable) {
        val toggle = TextView(getContext())
        toggle.setText((if (twoCol) "单列" else "网格"))
        toggle.setTextSize(11f)
        toggle.setTextColor(
            (if (twoCol) theme.accent else blendColor(theme.text, theme.background, 0.2f))
        )
        toggle.setGravity(Gravity.CENTER)
        toggle.setSingleLine(true)
        toggle.setPadding(dp(5), 0, dp(5), 0)
        toggle.setBackground(panelButtonBackground(twoCol))
        toggle.setContentDescription((if (twoCol) "切换为单列列表" else "切换为多列网格"))
        toggle.setOnClickListener({ v ->
            renderSettings.edit().putBoolean("clipboard_two_column", !twoCol).apply()
            rerender.run()
        })
        val lp = LayoutParams(-2, dp(32))
        lp.setMargins(dp(1), 0, dp(1), 0)
        row.addView(toggle, lp)
    }

    private fun addExpandToggle(row: LinearLayout) {
        val button = android.widget.ImageButton(getContext())
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
        button.setPadding(dp(7), dp(7), dp(7), dp(7))
        button.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN)
        button.setOnClickListener({ v ->
            toggleExpanded.run()
            updateExpandButton()
        })
        expandButton = button
        updateExpandButton()
        row.addView(button, LayoutParams(dp(34), dp(36)))
    }

    private fun updateExpandButton() {
        val expandButton = expandButton ?: return
        val expanded: Boolean = expandedState.getAsBoolean()
        expandButton.setImageResource(
            (if (expanded) R.drawable.ic_panel_collapse else R.drawable.ic_panel_expand)
        )
        expandButton.setBackground(panelButtonBackground(expanded))
        expandButton.setContentDescription((if (expanded) "恢复默认面板高度" else "展开面板高度"))
    }

    private fun addClipboardFilters(header: LinearLayout, selected: String) {
        val scroll = HorizontalScrollView(getContext())
        scroll.setHorizontalScrollBarEnabled(false)
        scroll.setHorizontalFadingEdgeEnabled(true)
        scroll.setFadingEdgeLength(dp(12))
        val filters = LinearLayout(getContext())
        filters.setGravity(Gravity.CENTER_VERTICAL)
        addClipboardFilter(filters, "全部", "all", selected)
        addClipboardFilter(filters, "固定", "pinned", selected)
        addClipboardFilter(filters, "最近", "recent", selected)
        if (renderSettings.getBoolean("clipboard_categories", true))
            for (label in
                arrayOf<String>("文本", "链接", "电话", "邮箱", "数字", "地址", "长文本")) addClipboardFilter(
                filters,
                label,
                label,
                selected,
            )
        scroll.addView(filters, android.widget.FrameLayout.LayoutParams(-2, -1))
        scroll.post({
            for (i in 0 until filters.childCount) {
                val tab: View = filters.getChildAt(i)
                if ((selected == tab.getTag()))
                    scroll.scrollTo(Math.max(0, tab.getLeft() - dp(28)), 0)
            }
        })
        header.addView(scroll, LayoutParams(0, -1, 1f))
    }

    private fun clipboardHeader(): LinearLayout = clipboardHeader("剪贴板")

    private fun clipboardHeader(titleText: String): LinearLayout {
        val header: LinearLayout = clipboardControlHeader()
        val title = TextView(getContext())
        title.setText(titleText)
        title.setTextSize(15f)
        title.setTextColor(theme.text)
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        title.setPadding(dp(4), 0, 0, 0)
        header.addView(title, LayoutParams(0, -2, 1f))
        return header
    }

    private fun clipboardControlHeader(): LinearLayout {
        val header = LinearLayout(getContext())
        header.setGravity(Gravity.CENTER_VERTICAL)
        header.setPadding(dp(2), 0, dp(4), 0)
        val back = android.widget.ImageButton(getContext())
        back.setImageResource(R.drawable.ic_panel_back)
        back.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
        back.setPadding(dp(7), dp(7), dp(7), dp(7))
        back.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN)
        back.setContentDescription("返回键盘")
        back.setBackground(panelButtonBackground(false))
        back.setOnClickListener({ v -> callback.onKey("返回") })
        header.addView(back, LayoutParams(dp(34), dp(36)))
        return header
    }

    private fun addClipboardIcon(
        row: LinearLayout,
        drawable: Int,
        label: String,
        action: String,
        enabled: Boolean,
    ): android.widget.ImageButton = addClipboardIcon(row, drawable, label, action, enabled, 34, 8)

    private fun addClipboardIcon(
        row: LinearLayout,
        drawable: Int,
        label: String,
        action: String,
        enabled: Boolean,
        sizeDp: Int,
        padDp: Int,
    ): android.widget.ImageButton {
        val button = android.widget.ImageButton(getContext())
        button.setImageResource(drawable)
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
        button.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
        button.setColorFilter(theme.text, android.graphics.PorterDuff.Mode.SRC_IN)
        button.setBackground(panelButtonBackground(false))
        button.setContentDescription(label)
        button.setTooltipText(label)
        button.setEnabled(enabled)
        button.setAlpha((if (enabled) 1f else 0.35f))
        button.setOnClickListener({ v -> callback.onKey(action) })
        row.addView(button, LayoutParams(dp(sizeDp), dp(36)))
        return button
    }

    private fun panelButtonBackground(
        selected: Boolean
    ): android.graphics.drawable.StateListDrawable {
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), roundRect(theme.function, 10))
        states.addState(
            intArrayOf(),
            roundRect(
                (if (selected) blendColor(theme.key, theme.accent, (if (dark) 0.24f else 0.12f))
                else Color.TRANSPARENT),
                10,
            ),
        )
        return states
    }

    private fun addPanelTextAction(row: LinearLayout, label: String, action: String) {
        addPanelTextAction(row, label, action, true)
    }

    private fun addPanelTextAction(
        row: LinearLayout,
        label: String,
        action: String,
        enabled: Boolean,
    ) {
        val button = TextView(getContext())
        button.setText(label)
        button.setTextSize(12f)
        button.setTextColor(theme.accent)
        button.setGravity(Gravity.CENTER)
        button.setSingleLine(true)
        button.setPadding(dp(6), 0, dp(6), 0)
        button.setBackground(panelButtonBackground(false))
        button.setContentDescription(label)
        button.setEnabled(enabled)
        button.setAlpha((if (enabled) 1f else 0.35f))
        button.setOnClickListener({ v -> callback.onKey(action) })
        row.addView(button, LayoutParams(-2, dp(36)))
    }

    private fun addClipboardFilter(
        row: LinearLayout,
        label: String,
        value: String,
        active: String,
    ) {
        val tab = TextView(getContext())
        tab.setTag(value)
        val selected: Boolean = (value == active)
        tab.setText(label)
        tab.setTextSize(13f)
        tab.setTextColor(
            (if (selected) theme.accent else blendColor(theme.text, theme.background, 0.25f))
        )
        tab.setGravity(Gravity.CENTER)
        tab.setSelected(selected)
        tab.setBackground(panelButtonBackground(selected))
        tab.setContentDescription(label)
        tab.setOnClickListener({ v -> callback.onKey("剪贴板筛选:" + value) })
        val params = LayoutParams(dp(42), dp(30))
        params.setMargins(0, 0, dp(2), 0)
        row.addView(tab, params)
    }

    private fun addClipboardEmptyState(parent: LinearLayout, title: String, hint: String) {
        addClipboardEmptyState(parent, title, hint, R.drawable.ic_toolbar_clipboard)
    }

    private fun addClipboardEmptyState(
        parent: LinearLayout,
        title: String,
        hint: String,
        iconResource: Int,
    ) {
        val icon = android.widget.ImageView(getContext())
        icon.setImageResource(iconResource)
        icon.setColorFilter(blendColor(theme.text, theme.background, 0.60f))
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        parent.addView(icon, LayoutParams(dp(32), dp(32)))
        val message = TextView(getContext())
        message.setText(title)
        message.setTextSize(14f)
        message.setTextColor(theme.text)
        message.setGravity(Gravity.CENTER)
        val messageParams = LayoutParams(-1, -2)
        messageParams.setMargins(0, dp(8), 0, dp(4))
        parent.addView(message, messageParams)
        val detail = TextView(getContext())
        detail.setText(hint)
        detail.setTextSize(11f)
        detail.setTextColor(blendColor(theme.text, theme.background, 0.35f))
        detail.setGravity(Gravity.CENTER)
        parent.addView(detail, LayoutParams(-1, -2))
    }

    fun showClipboardEnablePrompt() {
        removeAllViews()
        expandButton = null
        val header: LinearLayout = clipboardHeader()
        addExpandToggle(header)
        addView(header, LayoutParams(-1, dp(HEADER_HEIGHT_DP)))
        val scroll = ScrollView(getContext())
        scroll.setFillViewport(true)
        val explanation = LinearLayout(getContext())
        explanation.setOrientation(VERTICAL)
        explanation.setGravity(Gravity.CENTER)
        explanation.setPadding(dp(16), dp(8), dp(16), dp(8))
        addClipboardEmptyState(explanation, "剪贴板历史已关闭", "开启后，打开面板时可将当前复制的文字保存到历史")
        val privacy = TextView(getContext())
        val limit: Int = getIntPreference(renderSettings, "clipboard_limit", 50)
        val days: Int = getIntPreference(renderSettings, "clipboard_retention_days", 7)
        val retention: String =
            (if (days == -1) "1 小时"
            else
                (if (days == 0) getContext().getString(R.string.clipboard_retention_forever)
                else getContext().getString(R.string.clipboard_retention_days, days)))
        privacy.setText(
            getContext().getString(R.string.clipboard_privacy_summary, limit, retention)
        )
        privacy.setTextSize(11f)
        privacy.setTextColor(blendColor(theme.text, theme.background, 0.25f))
        privacy.setGravity(Gravity.CENTER)
        val detailParams = LayoutParams(-1, -2)
        detailParams.setMargins(0, dp(10), 0, 0)
        explanation.addView(privacy, detailParams)
        scroll.addView(explanation, android.widget.FrameLayout.LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(getContext())
        actions.setGravity(Gravity.CENTER)
        addPanelTextAction(actions, "开启剪贴板历史", "启用剪贴板历史")
        addPanelTextAction(actions, "暂不开启", "暂不开启剪贴板")
        addView(actions, LayoutParams(-1, dp(40)))
    }

    private fun addClipboardRow(
        list: LinearLayout,
        entry: ClipboardHistoryStore.Entry,
        index: Int,
        multiSelect: Boolean,
        selected: Boolean,
        compact: Boolean,
    ) {
        val card = LinearLayout(getContext())
        card.setOrientation(HORIZONTAL)
        card.setGravity(Gravity.CENTER_VERTICAL)
        card.setPadding(dp((if (compact) 10 else 12)), dp(7), dp(2), dp(7))
        val rowColor: Int = theme.keySurface
        val cardBackground: GradientDrawable =
            roundRect(
                (if (selected) blendColor(theme.key, theme.accent, (if (dark) 0.30f else 0.14f))
                else rowColor),
                12,
            )
        cardBackground.setStroke(
            (if (selected) dp(2) else Math.max(1, dp(1))),
            (if (selected) theme.accent else theme.keyBorder),
        )
        card.setBackground(cardBackground)
        val preview = LinearLayout(getContext())
        preview.setOrientation(VERTICAL)
        val content = TextView(getContext())
        content.setText(entry.text.substring(0, Math.min(256, entry.text.length)))
        content.setTextSize((if (compact) 13f else 14f))
        content.setTextColor(theme.text)
        content.setMaxLines(2)
        content.setEllipsize(android.text.TextUtils.TruncateAt.END)
        val metaRow = LinearLayout(getContext())
        metaRow.setOrientation(HORIZONTAL)
        metaRow.setGravity(Gravity.CENTER_VERTICAL)
        if (entry.pinned) {
            val pin = android.widget.ImageView(getContext())
            pin.setImageResource(R.drawable.ic_panel_pin)
            pin.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE)
            pin.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN)
            pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
            val pinLp = LayoutParams(dp(12), dp(12))
            pinLp.rightMargin = dp(4)
            metaRow.addView(pin, pinLp)
        }
        val metadata = TextView(getContext())
        val time: String = clipboardTime(entry.timestamp)
        if (compact) {
            metadata.setText(
                (if (entry.pinned)
                    getContext().getString(R.string.clipboard_entry_pinned_time, time)
                else time)
            )
        } else {
            val retention: Int = getIntPreference(renderSettings, "clipboard_retention_days", 7)
            val expiry: String =
                (if (entry.pinned) getContext().getString(R.string.clipboard_expiry_pinned)
                else
                    (if (retention == -1) "保留 1 小时"
                    else
                        (if (retention == 0)
                            getContext().getString(R.string.clipboard_expiry_forever)
                        else
                            getContext()
                                .getString(
                                    R.string.clipboard_expiry_days,
                                    Math.max(
                                        1,
                                        (Math.ceil(
                                                (entry.timestamp + retention * 86400000L -
                                                    System.currentTimeMillis()) / 86400000.0
                                            ))
                                            .toInt(),
                                    ),
                                ))))
            metadata.setText(
                getContext()
                    .getString(
                        R.string.clipboard_entry_metadata,
                        time,
                        expiry,
                        entry.text.codePointCount(0, entry.text.length),
                    )
            )
        }
        if (!renderSettings.getBoolean("clipboard_time", true)) metadata.setVisibility(GONE)
        metadata.setTextSize((if (compact) 10f else 10.5f))
        metadata.setSingleLine(true)
        metadata.setEllipsize(android.text.TextUtils.TruncateAt.END)
        metadata.setTextColor(blendColor(theme.text, theme.key, 0.36f))
        metaRow.addView(metadata, LayoutParams(0, -2, 1f))
        preview.addView(content, LayoutParams(-1, -2))
        val metadataParams = LayoutParams(-1, -2)
        metadataParams.setMargins(0, dp(3), 0, 0)
        preview.addView(metaRow, metadataParams)
        card.addView(preview, LayoutParams(0, -2, 1f))
        card.setContentDescription(
            ((if (multiSelect) ((if (selected) "已选择：" else "选择：")) else "粘贴剪贴板内容：")) +
                entry.text +
                ((if (entry.pinned) "，已固定" else ""))
        )
        card.setOnClickListener({ v ->
            callback.onKey((if (multiSelect) "选择剪贴板:" + entry.text else "粘贴历史" + entry.text))
        })
        card.setOnLongClickListener(
            holdEntry@{ v ->
                if (multiSelect) callback.onKey("选择剪贴板:" + entry.text)
                else showClipboardItemMenu(card, entry)
                return@holdEntry true
            }
        )
        if (!multiSelect) {
            val more: android.widget.ImageButton =
                addClipboardIcon(
                    card,
                    R.drawable.ic_panel_more,
                    "剪贴板内容操作：" + entry.text,
                    "",
                    true,
                    (if (compact) 28 else 34),
                    (if (compact) 6 else 8),
                )
            more.setOnClickListener({ v -> showClipboardItemMenu(more, entry) })
            more.setTooltipText("固定或删除")
        }
        val params = LayoutParams(-1, -2)
        params.setMargins(0, dp(2), 0, dp(2))
        list.addView(card, params)
    }

    private fun showClipboardItemMenu(anchor: View, entry: ClipboardHistoryStore.Entry) {
        val menu: RoundedCardPopup = RoundedCardPopup.keyboard(getContext(), "剪贴板操作", theme)
        menu.item(
            (if (entry.pinned) "取消固定" else "固定"),
            (if (entry.pinned) null else "保留这条剪贴板内容"),
            null,
            false,
            false,
            { callback.onKey("固定:" + entry.text) },
        )
        menu.item(
            "查看完整内容",
            "长文本可滚动查看",
            null,
            false,
            false,
            {
                val preview: RoundedCardPopup =
                    RoundedCardPopup.keyboard(getContext(), "剪贴板内容", theme)
                val scroll = ScrollView(getContext())
                val text = TextView(getContext())
                text.setText(entry.text)
                text.setTextSize(16f)
                text.setTextColor(theme.text)
                text.setPadding(dp(12), dp(12), dp(12), dp(12))
                scroll.addView(text)
                scroll.setLayoutParams(LinearLayout.LayoutParams(-1, dp(240)))
                preview.content(scroll)
                preview.item(
                    "粘贴",
                    null,
                    null,
                    false,
                    false,
                    { callback.onKey("粘贴历史" + entry.text) },
                )
                menus.accept(anchor, preview)
            },
        )
        if (entry.pinned)
            menu.item(
                "移到固定区首位",
                null,
                null,
                false,
                false,
                { callback.onKey("剪贴工具:置顶:" + entry.text) },
            )
        val labels: Array<String> =
            arrayOf<String>("编辑", "复制到系统剪贴板", "添加到快捷短语", "提取数字粘贴", "去除换行粘贴", "修剪首尾空格粘贴")
        val actions: Array<String> = arrayOf<String>("编辑", "复制", "短语", "数字", "单行", "修剪")
        for (i in 0 until labels.size) {
            val command: String = "剪贴工具:" + actions[i] + ":" + entry.text
            menu.item(labels[i], null, null, false, false, { callback.onKey(command) })
        }
        menu
            .divider()
            .item("删除", null, null, false, true, { callback.onKey("删除剪贴板:" + entry.text) })
        menus.accept(anchor, menu)
    }

    private fun addQuickPhraseRow(
        list: LinearLayout,
        phrase: QuickPhraseStore.Entry,
        compact: Boolean,
    ) {
        val card = LinearLayout(getContext())
        card.setOrientation(HORIZONTAL)
        card.setGravity(Gravity.CENTER_VERTICAL)
        card.setPadding(dp((if (compact) 10 else 12)), dp(8), dp(2), dp(8))
        val phraseBg: GradientDrawable = roundRect(theme.keySurface, 12)
        phraseBg.setStroke(Math.max(1, dp(1)), theme.keyBorder)
        card.setBackground(phraseBg)
        val content = TextView(getContext())
        content.setText(phrase.text)
        content.setTextSize((if (compact) 13f else 14f))
        content.setTextColor(theme.text)
        content.setMaxLines(2)
        content.setEllipsize(android.text.TextUtils.TruncateAt.END)
        card.addView(content, LayoutParams(0, -2, 1f))
        card.setContentDescription("输入快捷短语：" + phrase.text)
        card.setOnClickListener({ v -> callback.onKey("输入快捷短语:" + phrase.id) })
        card.setOnLongClickListener(
            holdPhrase@{ v ->
                showQuickPhraseMenu(card, phrase)
                return@holdPhrase true
            }
        )
        val more: android.widget.ImageButton =
            addClipboardIcon(
                card,
                R.drawable.ic_panel_more,
                "快捷短语操作：" + phrase.text,
                "",
                true,
                (if (compact) 28 else 34),
                (if (compact) 6 else 8),
            )
        more.setOnClickListener({ v -> showQuickPhraseMenu(more, phrase) })
        more.setTooltipText("编辑或删除")
        val params = LayoutParams(-1, -2)
        params.setMargins(0, dp(2), 0, dp(2))
        list.addView(card, params)
    }

    private fun showQuickPhraseMenu(anchor: View, phrase: QuickPhraseStore.Entry) {
        val menu: RoundedCardPopup = RoundedCardPopup.keyboard(getContext(), "快捷短语", theme)
        menu.item("编辑", null, null, false, false, { callback.onKey("编辑快捷短语:" + phrase.id) })
        menu.item(
            "查看完整内容",
            null,
            null,
            false,
            false,
            {
                val preview: RoundedCardPopup =
                    RoundedCardPopup.keyboard(getContext(), "快捷短语", theme)
                val scroll = ScrollView(getContext())
                val text = TextView(getContext())
                text.setText(phrase.text)
                text.setTextSize(16f)
                text.setTextColor(theme.text)
                text.setPadding(dp(12), dp(12), dp(12), dp(12))
                scroll.addView(text)
                scroll.setLayoutParams(LayoutParams(-1, dp(240)))
                preview.content(scroll)
                preview.item(
                    "输入",
                    null,
                    null,
                    false,
                    false,
                    { callback.onKey("输入快捷短语:" + phrase.id) },
                )
                menus.accept(anchor, preview)
            },
        )
        menu
            .divider()
            .item(
                "删除",
                null,
                null,
                false,
                true,
                {
                    val confirm: RoundedCardPopup =
                        RoundedCardPopup.keyboard(getContext(), "删除快捷短语？", theme)
                    confirm.item(
                        "确认删除",
                        null,
                        null,
                        false,
                        true,
                        { callback.onKey("删除快捷短语:" + phrase.id) },
                    )
                    menus.accept(anchor, confirm)
                },
            )
        menus.accept(anchor, menu)
    }

    private fun clipboardTime(timestamp: Long): String {
        val age: Long = Math.max(0, System.currentTimeMillis() - timestamp)
        if (age < 60_000L) return "刚刚"
        if (age < 60L * 60_000L) return (age / 60_000L).toString() + " 分钟前"
        if (age < 24L * 60 * 60_000L) return (age / (60L * 60_000L)).toString() + " 小时前"
        return java.text
            .SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
            .format(java.util.Date(timestamp))
    }

    private fun roundRect(color: Int, radius: Int): GradientDrawable {
        val background = GradientDrawable()
        background.setColor(color)
        background.setCornerRadius(dp(radius).toFloat())
        return background
    }

    private fun dp(value: Int): Int = Math.round(value * getResources().displayMetrics.density)
}
