package com.example.offlineime

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Lifecycle-bound settings page with asynchronous persistence and visible recovery errors. */
internal class QuickPhraseSettingsPage : AutoCloseable {
    private val activity: Activity
    private val palette: UiTokens.Palette
    private val repository: QuickPhraseRepository
    private val list: LinearLayout
    private val observer: Runnable = Runnable { render() }
    private var closed: Boolean = false

    constructor(activity: Activity, list: LinearLayout, palette: UiTokens.Palette) {
        this.activity = activity
        this.list = list
        this.palette = palette
        repository = QuickPhraseRepository.get(activity)
        repository.observe(observer)
        render()
    }

    fun refresh() {
        repository.reload()
        render()
    }

    private fun alive(): Boolean = !closed && !activity.isFinishing() && !activity.isDestroyed()

    private fun render() {
        if (!alive()) return
        list.removeAllViews()
        val status: String = repository.status()
        if (status.isNotEmpty()) {
            val message: TextView = text(status, 13, palette.danger)
            val statusParams = LinearLayout.LayoutParams(-1, -2)
            statusParams.bottomMargin = dp(12f)
            list.addView(message, statusParams)
        }
        val entries: List<QuickPhraseStore.Entry> = repository.list()
        if (entries.isEmpty()) {
            val heading: TextView = text("还没有快捷短语", 17, palette.textPrimary)
            heading.setTypeface(
                android.graphics.Typeface.create(
                    "sans-serif-medium",
                    android.graphics.Typeface.NORMAL,
                )
            )
            list.addView(heading, LinearLayout.LayoutParams(-1, -2))
            val description: TextView = text("保存常用地址或回复，在键盘上快速插入。", 13, palette.textSecondary)
            description.setLineSpacing(dp(3f).toFloat(), 1f)
            val descriptionParams = LinearLayout.LayoutParams(-1, -2)
            descriptionParams.topMargin = dp(6f)
            list.addView(description, descriptionParams)
            val add: Button = actionButton("添加快捷短语", true, false)
            add.setOnClickListener({ v -> showEditor(null) })
            val addParams = LinearLayout.LayoutParams(-1, dp(48f))
            addParams.topMargin = dp(18f)
            list.addView(add, addParams)
            return
        }
        var add: Button = actionButton("添加快捷短语", true, false)
        add.setOnClickListener({ v -> showEditor(null) })
        list.addView(add, LinearLayout.LayoutParams(-1, dp(48f)))
        val count: TextView = text("已保存 " + entries.size + " 条", 13, palette.textSecondary)
        val countParams = LinearLayout.LayoutParams(-1, -2)
        countParams.topMargin = dp(16f)
        countParams.bottomMargin = dp(4f)
        list.addView(count, countParams)
        for (index in 0 until entries.size) {
            val phrase: QuickPhraseStore.Entry = entries[index]
            if (index > 0) {
                val divider = View(activity)
                divider.setBackgroundColor(palette.divider)
                list.addView(divider, LinearLayout.LayoutParams(-1, Math.max(1, dp(1f))))
            }
            val row = LinearLayout(activity)
            row.setOrientation(LinearLayout.VERTICAL)
            row.setPadding(0, dp(10f), 0, dp(4f))
            row.setOnClickListener({ v -> showDetails(phrase) })
            row.setContentDescription("查看完整快捷短语：" + phrase.text)
            val preview: TextView = text(phrase.text, 15, palette.textPrimary)
            preview.setMaxLines(3)
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END)
            preview.setPadding(0, dp(4f), 0, dp(4f))
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
            row.addView(preview, LinearLayout.LayoutParams(-1, -2))
            val actions = LinearLayout(activity)
            actions.setGravity(Gravity.END)
            val edit: Button = actionButton("编辑", false, false)
            edit.setContentDescription("编辑快捷短语：" + phrase.text)
            edit.setOnClickListener({ v -> showEditor(phrase) })
            actions.addView(edit, LinearLayout.LayoutParams(dp(64f), dp(48f)))
            val delete: Button = actionButton("删除", false, true)
            delete.setContentDescription("删除快捷短语：" + phrase.text)
            delete.setOnClickListener({ v -> confirmDelete(phrase) })
            actions.addView(delete, LinearLayout.LayoutParams(dp(64f), dp(48f)))
            row.addView(actions, LinearLayout.LayoutParams(-1, -2))
            list.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun actionButton(label: String, primary: Boolean, danger: Boolean): Button {
        val button = Button(activity)
        button.setText(label)
        if (primary) {
            SettingsUi.styleActionButton(button, activity, palette, true, false)
        } else {
            val dark: Boolean = UiTokens.isDark(activity)
            val tone: Int = (if (danger) palette.danger else palette.accent)
            val fill: Int = (if (danger) palette.dangerSoft else palette.accentSoft)
            button.setAllCaps(false)
            button.setTextSize(13f)
            button.setTypeface(
                android.graphics.Typeface.create(
                    "sans-serif-medium",
                    android.graphics.Typeface.NORMAL,
                )
            )
            button.setTextColor(tone)
            button.setGravity(Gravity.CENTER)
            button.setPadding(dp(10f), 0, dp(10f), 0)
            button.setBackground(
                SettingsUi.insetCapsule(
                    activity,
                    fill,
                    KeyboardTheme.withAlpha(tone, (if (dark) 0x38 else 0x22)),
                    KeyboardTheme.withAlpha(tone, (if (dark) 0x44 else 0x26)),
                    0.75f,
                    3,
                    7,
                )
            )
            button.setBackgroundTintList(null)
            button.setStateListAnimator(null)
            button.setElevation(0f)
        }
        return button
    }

    private fun showDetails(phrase: QuickPhraseStore.Entry) {
        val scroll = ScrollView(activity)
        val full: TextView = text(phrase.text, 16, palette.textPrimary)
        full.setTextIsSelectable(true)
        full.setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
        scroll.addView(full)
        RoundedCardPopup.showDialog(
            AlertDialog.Builder(activity)
                .setTitle("快捷短语")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .create()
        )
    }

    private fun confirmDelete(phrase: QuickPhraseStore.Entry) {
        val dialog: AlertDialog =
            AlertDialog.Builder(activity)
                .setTitle("删除快捷短语？")
                .setMessage(phrase.text)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", null)
                .create()
        RoundedCardPopup.showDialog(dialog)
        val button: Button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        button.setTextColor(palette.danger)
        button.setOnClickListener({ v ->
            button.setEnabled(false)
            repository.remove(
                phrase.id,
                afterRemoval@{ error ->
                    if (!alive() || !dialog.isShowing()) return@afterRemoval
                    button.setEnabled(true)
                    if (error.isEmpty()) dialog.dismiss()
                    Toast.makeText(
                            activity,
                            (if (error.isEmpty()) "快捷短语已删除" else error),
                            Toast.LENGTH_LONG,
                        )
                        .show()
                },
            )
        })
    }

    fun showEditor(phrase: QuickPhraseStore.Entry?) {
        val input = EditText(activity)
        input.setHint("输入常用文字")
        input.setMinLines(3)
        input.setMaxLines(6)
        input.setInputType(
            ((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE) or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        )
        input.setFilters(
            arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(1000))
        )
        if (phrase != null) {
            input.setText(phrase.text)
            input.setSelection(input.length())
        }
        val frame = LinearLayout(activity)
        frame.setPadding(dp(20f), dp(4f), dp(20f), dp(4f))
        frame.addView(input, LinearLayout.LayoutParams(-1, -2))
        val dialog: AlertDialog =
            AlertDialog.Builder(activity)
                .setTitle((if (phrase == null) "添加快捷短语" else "编辑快捷短语"))
                .setView(frame)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create()
        RoundedCardPopup.showDialog(dialog)
        val button: Button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        button.setOnClickListener({ v ->
            val value: String = input.getText().toString()
            button.setEnabled(false)
            repository.save(
                phrase?.id,
                value,
                afterSave@{ error ->
                    if (!alive() || !dialog.isShowing()) return@afterSave
                    button.setEnabled(true)
                    if (error.isNotEmpty()) {
                        input.setError(error)
                        return@afterSave
                    }
                    dialog.dismiss()
                    Toast.makeText(
                            activity,
                            (if (phrase == null) "快捷短语已添加" else "快捷短语已更新"),
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                },
            )
        })
    }

    private fun text(value: String, size: Int, color: Int): TextView {
        val view = TextView(activity)
        view.setText(value)
        view.setTextSize(size.toFloat())
        view.setTextColor(color)
        return view
    }

    private fun dp(value: Float): Int =
        Math.round(value * activity.resources.displayMetrics.density)

    override fun close() {
        closed = true
        repository.removeObserver(observer)
    }
}
