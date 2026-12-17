package com.example.offlineime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.function.BiConsumer

/** Cursor navigation and text editing control panel. */
internal class EditorPanelView : LinearLayout {
    companion object {
        private fun editorIcon(label: String): Int {
            when (label) {
                "↑" -> return R.drawable.ic_edit_up
                "↓" -> return R.drawable.ic_edit_down
                "←" -> return R.drawable.ic_edit_left
                "→" -> return R.drawable.ic_edit_right
                "选择" -> return R.drawable.ic_edit_select
                "全选" -> return R.drawable.ic_edit_select_all
                "粘贴" -> return R.drawable.ic_edit_paste
                "复制" -> return R.drawable.ic_edit_copy
                "剪切" -> return R.drawable.ic_edit_cut
                "退格" -> return R.drawable.ic_edit_backspace
                "撤销" -> return R.drawable.ic_edit_undo
                "重做" -> return R.drawable.ic_edit_redo
                else -> return R.drawable.ic_edit_more
            }
        }

        private fun editorDirectionDescription(label: String): String {
            when (label) {
                "↑" -> return "光标上移"
                "↓" -> return "光标下移"
                "←" -> return "光标左移，长按连续移动"
                else -> return "光标右移，长按连续移动"
            }
        }
    }

    private val theme: KeyboardTheme
    private val callback: KeyboardView.Callback
    private val menuPresenter: BiConsumer<View, RoundedCardPopup>
    private val styleRevision: Long
    private var selectButton: KeyButton? = null
    private var copyButton: KeyButton? = null
    private var cutButton: KeyButton? = null

    constructor(
        context: Context
    ) : this(
        context,
        KeyboardTheme.from(context, KeyboardTheme.resolveDark(context)),
        KeyboardView.requireService(context),
        { anchor, menu -> menu.show(anchor) },
        -1L,
    ) {}

    constructor(
        context: Context,
        theme: KeyboardTheme,
        callback: KeyboardView.Callback,
        menuPresenter: BiConsumer<View, RoundedCardPopup>,
        styleRevision: Long,
    ) : super(context) {
        this.theme = theme
        this.callback = callback
        this.menuPresenter = menuPresenter
        this.styleRevision = styleRevision
        setOrientation(HORIZONTAL)
        val directions = LinearLayout(context)
        directions.setOrientation(VERTICAL)
        directions.setPadding(dp(5), dp(5), dp(5), dp(5))
        val dpadBg = GradientDrawable()
        dpadBg.setColor(KeyboardTheme.withAlpha(theme.function, (if (theme.isDark) 0xa0 else 0x80)))
        dpadBg.setCornerRadius(dp(16).toFloat())
        dpadBg.setStroke(Math.max(1, dp(1)), theme.keyBorder)
        directions.setBackground(dpadBg)
        directions.setContentDescription("方向键控制区")
        addEditorRow(directions, arrayOf<String>("", "↑", ""))
        addEditorRow(directions, arrayOf<String>("←", "光标", "→"))
        addEditorRow(directions, arrayOf<String>("", "↓", ""))
        val directionGap = 2
        val directionPad = DirectionPad(context, directions, dp(3 * (54 + 2 * directionGap) + 10))
        addView(directionPad, LayoutParams(0, -1, 0.42f))
        val actions = LinearLayout(context)
        actions.setOrientation(VERTICAL)
        actions.setContentDescription("文本编辑操作区")
        addEditorRow(actions, arrayOf<String>("选择", "全选", "粘贴"))
        addEditorRow(actions, arrayOf<String>("复制", "剪切", "退格"))
        addEditorRow(actions, arrayOf<String>("撤销", "重做", "更多"))
        val actionsParams = LayoutParams(0, -1, 0.58f)
        actionsParams.leftMargin = dp(UiTokens.SPACE_SM)
        addView(actions, actionsParams)
    }

    fun styleRevision(): Long = styleRevision

    fun updateActionStates(selecting: Boolean, hasSelection: Boolean) {
        val selectButton = selectButton ?: return
        if (selectButton.isSelected() != selecting) {
            AccessibilitySupport.selected(selectButton, selecting)
            if (selecting) selectButton.setEmphasized() else selectButton.clearEmphasized()
        }
        selectButton.setContentDescription((if (selecting) "选择模式已开启，点击退出" else "开启选择模式"))
        val copyButton = copyButton
        if (copyButton != null) {
            copyButton.setEnabled(hasSelection)
            copyButton.setAlpha((if (hasSelection) 1f else 0.45f))
        }
        val cutButton = cutButton
        if (cutButton != null) {
            cutButton.setEnabled(hasSelection)
            cutButton.setAlpha((if (hasSelection) 1f else 0.45f))
        }
    }

    private fun addEditorRow(parent: LinearLayout, labels: Array<String>) {
        val row = KeyTouchRow(getContext())
        row.setGravity(Gravity.CENTER)
        for (label in labels) {
            if (label.isEmpty()) {
                row.addView(View(getContext()), LayoutParams(0, -1, 1f))
            } else if ("光标" == label) {
                val title = TextView(getContext())
                title.setText(label)
                title.setTextSize(11f)
                title.setTextColor(
                    CandidateHeaderView.blendColor(theme.text, theme.background, 0.4f)
                )
                title.setGravity(Gravity.CENTER)
                title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)
                row.addView(title, LayoutParams(0, -1, 1f))
            } else {
                val secondaryAction: Boolean =
                    ("退格" == label) || ("更多" == label) || ("撤销" == label) || ("重做" == label)
                val button = KeyButton(getContext(), label, secondaryAction, theme)
                val direction: Boolean =
                    ("↑" == label) || ("↓" == label) || ("←" == label) || ("→" == label)
                if (direction) button.setText("")
                button.setActionIcon(
                    editorIcon(label),
                    (if (direction) editorDirectionDescription(label) else label),
                )
                val action: String = (if ("退格" == label) "删除" else label)
                if ("更多" == label) button.setOnClickListener({ v -> showMoreMenu(button) })
                else button.setOnClickListener({ v -> callback.onKey(action) })
                if (("←" == label) || ("→" == label)) button.setRepeatAction()
                if ("选择" == label) {
                    selectButton = button
                } else if ("复制" == label) {
                    copyButton = button
                } else if ("剪切" == label) {
                    cutButton = button
                }
                val params = LayoutParams(0, -1, 1f)
                params.setMargins(dp(2), dp(2), dp(2), dp(2))
                row.addView(button, params)
            }
        }
        parent.addView(row, LayoutParams(-1, 0, 1f))
    }

    private fun showMoreMenu(anchor: View) {
        val menu: RoundedCardPopup = RoundedCardPopup.keyboard(getContext(), "更多文本操作", theme)
        menu.item("行首", "移动到开头", null, false, false, { callback.onKey("行首") })
        menu.item("行尾", "移动到结尾", null, false, false, { callback.onKey("行尾") })
        menu.item("删词", "删除光标前的一个词", null, false, false, { callback.onKey("⌫词") })
        menu.item("剪贴板", null, null, false, false, { callback.onKey("剪贴板") })
        val context: Context = getContext()
        if (context is OfflineImeService && ((context as OfflineImeService)).hasWordSaveActions()) {
            menu.item("词语操作", null, null, false, false, { callback.onKey("造词菜单") })
        }
        menu.divider().item("返回键盘", null, null, false, false, { callback.onKey("返回") })
        menuPresenter.accept(anchor, menu)
    }

    private fun dp(value: Int): Int =
        ((value * getResources().displayMetrics.density + 0.5f)).toInt()

    /** Keep the cross square and centered when height, rotation or insets change. */
    private class DirectionPad : FrameLayout {
        private val cross: View
        private val maximumSide: Int

        constructor(context: Context, cross: View, maximumSide: Int) : super(context) {
            this.cross = cross
            this.maximumSide = maximumSide
            addView(cross, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            var width: Int =
                (if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) maximumSide
                else MeasureSpec.getSize(widthMeasureSpec))
            var height: Int =
                (if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maximumSide
                else MeasureSpec.getSize(heightMeasureSpec))
            val side: Int =
                Math.max(
                    0,
                    Math.min(
                        maximumSide,
                        Math.min(
                            width - getPaddingLeft() - getPaddingRight(),
                            height - getPaddingTop() - getPaddingBottom(),
                        ),
                    ),
                )
            // Update the existing params during measurement without scheduling another layout.
            val params: FrameLayout.LayoutParams = (cross.layoutParams as FrameLayout.LayoutParams)
            params.width = side
            params.height = side
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}
