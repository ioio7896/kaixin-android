package com.example.offlineime

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/** Builds the "词库管理", "隐私安全", "剪贴板", and "关于" settings sections. */
internal class SettingsDataPages(private val host: SettingsActivity) {
    fun buildDictionarySection(content: LinearLayout) {
        host.addSubheading(content, host.getString(R.string.settings_dictionary_learning))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_learn_words),
            "learn_words",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_learn_long_press),
            "learn_long_press",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_blocked_words),
            "blocked_words",
            true,
        )
        // 自定义词编辑器属于词库管理，紧跟在词库开关之后。
        host.addSubheading(content, host.getString(R.string.settings_dictionary_custom_words))
        addCustomWordControls(content)
    }

    fun buildPrivacySection(content: LinearLayout) {
        val preferences: SharedPreferences = host.preferences()
        val palette: UiTokens.Palette = host.palette()
        host.addSubheading(content, host.getString(R.string.legal_section_title))
        SettingsLegalDocuments.addLinks(host, content)
        host.addSubheading(content, host.getString(R.string.settings_privacy_protection))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_privacy_mode),
            host.getString(R.string.settings_pref_privacy_mode_detail),
            "privacy_mode",
            false,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_sensitive_filter),
            host.getString(R.string.settings_pref_sensitive_filter_detail),
            "sensitive_filter",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_performance_logging),
            host.getString(R.string.settings_pref_performance_logging_detail),
            "performance_logging",
            false,
        )
        host.addSubheading(content, host.getString(R.string.settings_privacy_reset))
        val clearAll = Button(host)
        clearAll.setTag("action-danger")
        clearAll.setText("清除全部本地数据")
        clearAll.setOnClickListener({ v ->
            val dialog: AlertDialog =
                AlertDialog.Builder(host)
                    .setTitle("确认清除？")
                    .setMessage("主动保存的词、用户词库、上下文学习、拼音路径偏好、屏蔽词、表情记录、快捷短语和剪贴板历史将被删除。键盘外观设置会保留。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton(
                        "清除",
                        { popup, which ->
                            clearAll.setEnabled(false)
                            PersonalDataIO.EXECUTOR.execute({
                                val cleared: Boolean = clearLocalPersonalData()
                                host.runOnUiThread(
                                    updateSummary@{
                                        if (host.isFinishing() || host.isDestroyed())
                                            return@updateSummary
                                        clearAll.setEnabled(true)
                                        Toast.makeText(
                                                host,
                                                (if (cleared) "本地学习数据和历史已清除" else "部分数据未能清除，请重试"),
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                    }
                                )
                            })
                        },
                    )
                    .create()
            RoundedCardPopup.showDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(palette.danger)
        })
        content.addView(clearAll, LinearLayout.LayoutParams(-1, host.dp(48)))
        val reset = Button(host)
        reset.setTag("action-secondary")
        reset.setText(R.string.settings_reset_all)
        reset.setOnClickListener({ v ->
            RoundedCardPopup.showDialog(
                AlertDialog.Builder(host)
                    .setTitle(R.string.settings_reset_all_title)
                    .setNegativeButton("取消", null)
                    .setPositiveButton(
                        "恢复",
                        { d, w ->
                            preferences.edit().clear().apply()
                            host
                                .getSharedPreferences("keyboard_state", Context.MODE_PRIVATE)
                                .edit()
                                .clear()
                                .apply()
                            KeyboardLayoutPolicy.clearAppMemory(host)
                            host.scheduleRecreate()
                        },
                    )
                    .create()
            )
        })
        content.addView(reset, LinearLayout.LayoutParams(-1, host.dp(48)))
    }

    fun buildClipboardSection(content: LinearLayout) {
        host.addSubheading(content, host.getString(R.string.settings_clipboard_history))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_clipboard_enabled),
            "clipboard_enabled",
            true,
        )
        val prefs: android.content.SharedPreferences = host.getSharedPreferences("settings", 0)
        host.rows.addChoice(
            content,
            "记录模式",
            "clipboard_mode",
            arrayOf<String>("静默后台记录", "仅键盘显示时", "仅打开面板时"),
            arrayOf<String>("background", "foreground", "manual"),
            (if (prefs.getBoolean(SettingsRepository.CLIPBOARD_AUTO_CAPTURE, true)) "background"
            else "manual"),
        )
        host.rows.addSwitch(content, "候选栏快捷粘贴", "clipboard_quick", true)
        host.rows.addChoice(
            content,
            "快捷粘贴显示时间",
            "clipboard_seconds",
            arrayOf<String>("15 秒", "30 秒", "60 秒", "2 分钟"),
            arrayOf<String>("15", "30", "60", "120"),
            "60",
        )
        host.rows.addSwitch(content, "连续粘贴", "粘贴后保持面板打开", "clipboard_continuous", false)
        host.rows.addSwitch(content, "重复内容移至顶部", "clipboard_promote", true)
        host.rows.addSwitch(content, "智能分类", "clipboard_categories", true)
        host.rows.addSwitch(content, "显示复制时间", "clipboard_time", true)
        host.rows.addSwitch(content, "锁屏暂停记录", "clipboard_lock", true)
        host.rows.addSwitch(content, "过滤敏感信息", "sensitive_filter", true)
        host.rows.addSwitch(content, "同时过滤电话号码", "需开启敏感信息过滤", "clipboard_phone", false)
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_clipboard_limit),
            "clipboard_limit",
            host.resources.getStringArray(R.array.settings_pref_clipboard_limit_options),
            arrayOf<String>("10", "20", "30", "50", "100", "200", "500"),
            "50",
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_clipboard_retention_days),
            "clipboard_retention_days",
            host.resources.getStringArray(R.array.settings_pref_clipboard_retention_days_options),
            arrayOf<String>("-1", "1", "3", "7", "15", "30", "0"),
            "7",
        )
        host.addSubheading(content, host.getString(R.string.settings_clipboard_description))
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_clipboard_history),
            host.getString(R.string.settings_help_clipboard_history_detail),
        )
    }

    fun buildAboutSection(content: LinearLayout) {
        val palette: UiTokens.Palette = host.palette()
        host.addSubheading(content, host.getString(R.string.settings_about_version))
        val about: TextView =
            host.text(
                host.getString(R.string.about_version_text, BuildConfig.VERSION_NAME),
                14,
                palette.textSecondary,
            )
        content.addView(about, LinearLayout.LayoutParams(-1, -2))
        val licenses = Button(host)
        licenses.setText("词库与表情来源")
        licenses.setOnClickListener({ v -> showLexiconLicenses() })
        content.addView(licenses, LinearLayout.LayoutParams(-1, host.dp(48)))
        host.addSubheading(content, host.getString(R.string.legal_section_title))
        SettingsLegalDocuments.addLinks(host, content)
    }

    private fun addCustomWordControls(parent: LinearLayout) {
        val hint: TextView = host.text("可在这里添加和管理自定义词，保存后供输入时使用。", 14, host.palette().textSecondary)
        parent.addView(hint, LinearLayout.LayoutParams(-1, -2))
        for (title in arrayOf<String>("添加自定义词", "管理自定义词与学习词", "导入、导出与备份词库")) {
            val button = Button(host)
            button.setText(title)
            button.setOnClickListener({ v ->
                host.startActivity(
                    Intent(host, CustomWordManagerActivity::class.java)
                        .putExtra("add", ("添加自定义词" == title))
                        .putExtra("backup", title.startsWith("导入"))
                )
            })
            parent.addView(button, LinearLayout.LayoutParams(-1, host.dp(48)))
        }
        val clearContext = Button(host)
        clearContext.setText("清除联想记录")
        clearContext.setOnClickListener({ v ->
            CustomWordStore.IO.execute({
                val cleared: Boolean = PinyinDictionary.clearStoredContext(host)
                host.runOnUiThread({
                    if (!host.isFinishing() && !host.isDestroyed()) {
                        Toast.makeText(
                                host,
                                (if (cleared) "联想记录已清除" else "清除失败，请重试"),
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    }
                })
            })
        })
        parent.addView(clearContext, LinearLayout.LayoutParams(-1, host.dp(48)))
    }

    private fun clearLocalPersonalData(): Boolean {
        PersonalDataIO.beginClear()
        ClipboardHistoryStore.flushBeforeGlobalClear()
        var cleared: Boolean = PinyinDictionary.clearStoredUserWords(host)
        cleared = cleared and CustomWordStore.clear(host)
        cleared = cleared and PinyinDictionary.clearStoredContext(host)
        cleared = cleared and ClipboardHistoryStore.deleteDatabase(host)
        cleared =
            cleared and SecureLocalStore.clear(host, "clipboard_history", "offline_ime_clipboard")
        cleared =
            cleared and
                host
                    .getSharedPreferences("clipboard_capture_state", Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
        cleared =
            cleared and SecureLocalStore.clear(host, "quick_phrases", "offline_ime_quick_phrases")
        for (preferencesName in
            arrayOf<String>(
                "blocked_words",
                "pinyin_path_usage",
                "emoji",
                "symbol_recent",
                "gesture_tips",
            )) {
            cleared =
                cleared and
                    host
                        .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
                        .edit()
                        .clear()
                        .commit()
        }
        cleared = cleared and KeyboardLayoutPolicy.clearAppMemory(host)
        QuickPhraseRepository.onDataCleared()
        host.sendBroadcast(
            Intent(UserDataEvents.LOCAL_DATA_CLEARED).setPackage(host.getPackageName()),
            UserDataEvents.INTERNAL_PERMISSION,
        )
        return cleared
    }

    private fun showLexiconLicenses() {
        val notice: String =
            "内置词库来源\n" +
                "中文基础候选、生活词和扩展词来自项目 lexicon 中各文件头部所列来源；部分词条为项目整理。\n" +
                "英文词频词库基于 wordfreq 3.1.1（Apache License 2.0），由项目筛选并加入少量常用技术词。\n\n" +
                readBundledText("life-expansion.md") +
                "\n\n" +
                "Apache 许可摘要\n" +
                readBundledText("en/LICENSE.wordfreq.md") +
                "\n\n来源说明\n" +
                readBundledText("en/README.md") +
                "\n\n" +
                readBundledText("windows-category-import-notice.md") +
                "\n\n" +
                readBundledText("lexicon-corrections/NOTICE.md") +
                "\n\n分类词库语料许可\n" +
                readBundledText("category-LICENSE.jieba.md") +
                "\n\n拼音生成许可\n" +
                readBundledText("category-LICENSE.pypinyin.md") +
                "\n\n单字读音数据许可\n" +
                readBundledText("lexicon-notices/LICENSE.pinyin-data.md") +
                "\n中文词库各数据源的再分发条件须以对应来源和许可为准。公开发布前请核实全部词库的授权，并随应用提供适用的完整许可文本。" +
                "\n\nEmoji 目录及注释\n" +
                readBundledText("emoji/NOTICE.txt") +
                "\nUnicode 数据许可\n" +
                readBundledText("emoji/LICENSE.txt") +
                "\n\n简繁转换数据\n" +
                readBundledText("opencc/NOTICE.txt") +
                "\n许可文本\n" +
                readBundledText("opencc/LICENSE.txt") +
                "\n\n笔画输入数据\n" +
                readBundledText("stroke/NOTICE.txt")
        val content: TextView = host.text(notice, 14, host.palette().textPrimary)
        content.setTextIsSelectable(true)
        content.setGravity(Gravity.TOP)
        content.setPadding(host.dp(18), host.dp(14), host.dp(18), host.dp(14))
        val scroll = ScrollView(host)
        scroll.setFillViewport(false)
        scroll.addView(content, android.widget.FrameLayout.LayoutParams(-1, -2))
        RoundedCardPopup.showDialog(
            AlertDialog.Builder(host)
                .setTitle("词库与表情来源")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .create()
        )
    }

    private fun readBundledText(path: String): String {
        try {
            host.getAssets().open(path).use { stream ->
                ByteArrayOutputStream().use { output ->
                    val buffer = ByteArray(4096)
                    stream.copyTo(output)
                    return output.toString(StandardCharsets.UTF_8.name())
                }
            }
        } catch (error: Exception) {
            return "无法读取随包文件：" + path
        }
    }
}
