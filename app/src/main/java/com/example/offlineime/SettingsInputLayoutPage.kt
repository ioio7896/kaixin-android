package com.example.offlineime

import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.HashSet
import java.util.Locale

/** Builds the "输入体验" and "键盘布局" settings sections. */
internal class SettingsInputLayoutPage(private val host: SettingsActivity) {
    fun buildInputSection(content: LinearLayout) {
        host.addSubheading(content, host.getString(R.string.settings_input_language_scheme))
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_output_script),
            "output_script",
            host.resources.getStringArray(R.array.settings_pref_output_script_options),
            arrayOf<String>("simplified", "traditional"),
        )
        host.rows.addSegmentedChoice(
            content,
            host.getString(R.string.settings_pref_layout_memory_mode),
            KeyboardLayoutPolicy.PREF_LAYOUT_MEMORY_MODE,
            host.resources.getStringArray(R.array.settings_pref_layout_memory_mode_options),
            arrayOf<String>(
                KeyboardLayoutPolicy.MEMORY_PER_APP,
                KeyboardLayoutPolicy.MEMORY_GLOBAL,
                KeyboardLayoutPolicy.MEMORY_FIXED,
            ),
            KeyboardLayoutPolicy.MEMORY_PER_APP,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_auto_detect_keyboard),
            host.getString(R.string.settings_pref_auto_detect_keyboard_detail),
            KeyboardLayoutPolicy.PREF_AUTO_DETECT_KEYBOARD,
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_uri_default_english),
            host.getString(R.string.settings_pref_uri_default_english_detail),
            KeyboardLayoutPolicy.PREF_URI_DEFAULT_ENGLISH,
            false,
        )
        addClearAppLayoutMemoryRow(content)
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_mixed_english),
            "mixed_english",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_paired_punctuation),
            "paired_punctuation",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_gesture_hints),
            "gesture_hints",
            true,
        )
        host.rows.addSegmentedChoice(
            content,
            host.getString(R.string.settings_pref_pinyin_scheme),
            "pinyin_scheme",
            host.resources.getStringArray(R.array.settings_pref_pinyin_scheme_options),
            arrayOf<String>("full", "xiaohe"),
            "full",
        )
        content.addView(android.widget.Button(host).apply {
            text = "双拼设置与练习"
            setOnClickListener { DoubleSettings(host).show() }
        })
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_single_mode),
            DictionaryOptions.PREF_SINGLE_MODE,
            host.resources.getStringArray(R.array.settings_pref_single_mode_options),
            arrayOf(DictionaryOptions.EXACT, DictionaryOptions.SMART, DictionaryOptions.FREE),
            DictionaryOptions.EXACT,
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_single_mode),
            host.getString(R.string.settings_help_single_mode_detail),
        )
        host.addSubheading(content, host.getString(R.string.settings_input_nine_key))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_nine_key_swipe_numbers),
            "nine_key_swipe_numbers",
            true,
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_nine_key_labels),
            "nine_key_labels",
            host.resources.getStringArray(R.array.settings_pref_nine_key_labels_options),
            arrayOf<String>("letters_numbers", "letters"),
            "letters_numbers",
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_nine_swipe),
            host.getString(R.string.settings_help_nine_swipe_detail),
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_nine_short_words),
            "nine_short_words",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_nine_word_completion),
            "nine_word_completion",
            false,
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_nine_completion),
            host.getString(R.string.settings_help_nine_completion_detail),
        )
        host.addSubheading(content, host.getString(R.string.settings_input_pinyin))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_full_pinyin),
            "full_pinyin",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_short_pinyin),
            "short_pinyin",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_mixed_pinyin),
            "mixed_pinyin",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_double_initials),
            "double_initials",
            true,
        )
        host.addSubheading(content, host.getString(R.string.settings_input_prediction))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_next_word_prediction),
            "next_word_prediction",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_emoji_candidates),
            "emoji_candidates",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_emoji_legacy_markers),
            "emoji_legacy_markers",
            false,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_basic_context),
            "basic_context",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_sentence_prediction),
            "sentence_prediction",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_nine_sentence_prediction),
            "nine_sentence_prediction",
            false,
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_sentence_prediction),
            host.getString(R.string.settings_help_sentence_prediction_detail),
        )
        host.addSubheading(content, host.getString(R.string.settings_input_correction))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_spelling_correction),
            "spelling_correction",
            false,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_touch_correction),
            "touch_correction",
            true,
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_spelling_correction),
            host.getString(R.string.settings_help_spelling_correction_detail),
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_fuzzy_pinyin),
            "fuzzy_pinyin",
            false,
        )
        for (pair in
            arrayOf<Array<String>>(
                arrayOf<String>("zh", "z"),
                arrayOf<String>("ch", "c"),
                arrayOf<String>("sh", "s"),
                arrayOf<String>("n", "l"),
                arrayOf<String>("h", "f"),
                arrayOf<String>("an", "ang"),
                arrayOf<String>("en", "eng"),
                arrayOf<String>("in", "ing"),
                arrayOf<String>("ian", "iang"),
            )) {
            host.rows.addSwitch(
                content,
                "模糊音 " + pair[0] + " / " + pair[1],
                "fuzzy_" + pair[0] + "_" + pair[1],
                false,
            )
        }
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_fuzzy_pinyin),
            host.getString(R.string.settings_help_fuzzy_pinyin_detail),
        )
        host.addSubheading(content, host.getString(R.string.settings_input_handwriting))
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_handwriting_delay),
            "handwriting_delay",
            host.resources.getStringArray(R.array.settings_pref_handwriting_delay_options),
            arrayOf<String>("250", "400", "650", "900"),
            "400",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_handwriting_continuous),
            "handwriting_continuous",
            false,
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_handwriting_line_delay),
            "handwriting_line_delay",
            host.resources.getStringArray(R.array.settings_pref_handwriting_line_delay_options),
            arrayOf<String>("650", "900", "1300", "1800"),
            "900",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_handwriting_stylus_only),
            "handwriting_stylus_only",
            false,
        )
        host.addSubheading(content, host.getString(R.string.settings_input_voice))
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_voice_pause_sensitivity),
            VoiceSettings.PREF_PAUSE_SENSITIVITY,
            host.resources.getStringArray(R.array.settings_pref_voice_pause_sensitivity_options),
            arrayOf<String>("fast", "standard", "slow"),
            "standard",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_voice_auto_punctuation),
            VoiceSettings.PREF_AUTO_PUNCTUATION,
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_voice_spoken_punctuation),
            VoiceSettings.PREF_SPOKEN_PUNCTUATION,
            false,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_voice_itn_numbers),
            VoiceSettings.PREF_ITN_NUMBERS,
            true,
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_voice_commit_mode),
            VoiceSettings.PREF_COMMIT_MODE,
            host.resources.getStringArray(R.array.settings_pref_voice_commit_mode_options),
            arrayOf<String>("confirm", "segment"),
            "confirm",
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_voice_silence_timeout),
            VoiceSettings.PREF_SILENCE_TIMEOUT,
            host.resources.getStringArray(R.array.settings_pref_voice_silence_timeout_options),
            arrayOf<String>("0", "6", "10"),
            "10",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_voice_custom_hotwords),
            VoiceSettings.PREF_CUSTOM_HOTWORDS,
            true,
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.settings_help_voice_input),
            host.getString(R.string.settings_help_voice_input_detail),
        )
        host.addSubheading(content, host.getString(R.string.settings_input_hardware_keyboard))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_hw_keyboard_enabled),
            "hw_keyboard_enabled",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_hw_keyboard_hide_soft),
            KeyboardPlacement.PREF_HARDWARE_COMPACT,
            KeyboardPlacement.pad(host),
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_auto_commit),
            "auto_commit",
            false,
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_space_behavior),
            "space_behavior",
            host.resources.getStringArray(R.array.settings_pref_space_behavior_options),
            arrayOf<String>("select", "space"),
        )
        host.rows.addChoice(
            content,
            host.getString(R.string.settings_pref_candidate_count),
            "candidate_count",
            host.resources.getStringArray(R.array.settings_pref_candidate_count_options),
            arrayOf<String>("6", "9", "12", "15"),
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_editor_undo_commit),
            host.getString(R.string.settings_pref_editor_undo_commit_detail),
            "editor_undo_commit",
            false,
        )
    }

    fun buildLayoutSection(content: LinearLayout) {
        host.addSubheading(content,"基础布局")
        host.rows.addChoice(content, "英文布局", "key_english_layout", arrayOf("QWERTY","QWERTZ"),arrayOf("qwerty","qwertz"),"qwerty")
        host.rows.addSegmentedChoice(
            content,
            host.getString(R.string.settings_pref_default_layout),
            "default_layout",
            host.resources.getStringArray(R.array.settings_pref_default_layout_options),
            arrayOf<String>("qwerty", "nine"),
            "qwerty",
        )

        SettingsAppearancePage(host).buildPlacement(content)
        host.addSubheading(content, host.getString(R.string.settings_layout_display))
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_toolbar),
            "toolbar",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_show_mode),
            "show_mode",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_show_composing),
            "show_composing",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_qwerty_number_row),
            "qwerty_number_row",
            false,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_qwerty_bottom_punctuation),
            "qwerty_bottom_punctuation",
            true,
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.settings_pref_qwerty_swipe_symbols),
            "qwerty_swipe_symbols",
            true,
        )
        host.addSubheading(content, host.getString(R.string.settings_layout_toolbar))
        addToolbarCustomization(content)
    }

    /** 工具栏项目可分别选择功能，模式切换统一放在“键盘布局”按钮中。 */
    private fun addToolbarCustomization(parent: LinearLayout) {
        val preferences: SharedPreferences = host.preferences()
        val palette: UiTokens.Palette = host.palette()
        ToolbarConfig.migrateFormerDefaults(preferences)
        val hint: TextView = host.text("工具栏入口（最多 7 个，从左到右）", 15, palette.textSecondary)
        hint.setPadding(
            host.dp(SettingsUi.CARD_INSET),
            host.dp(10),
            host.dp(SettingsUi.CARD_INSET),
            host.dp(2),
        )
        parent.addView(hint, LinearLayout.LayoutParams(-1, -2))
        val labels: Array<String> = ToolbarConfig.LABELS
        val values: Array<String> = ToolbarConfig.VALUES
        val defaults: Array<String> = ToolbarConfig.DEFAULTS
        // Keep the first occurrence of a legacy duplicate and clear its later slots.
        val used: HashSet<String> = HashSet()
        val cleanup: SharedPreferences.Editor = preferences.edit()
        for (i in 0 until defaults.size) {
            val key: String = "toolbar_item_" + i
            val stored: String = preferences.getString(key, defaults[i]) ?: defaults[i]
            var action: String = ToolbarConfig.normalize(stored, i)
            if (action.isNotEmpty() && !used.add(action)) action = ""
            if (action != stored) cleanup.putString(key, action)
        }
        cleanup.apply()
        for (i in 0 until defaults.size) {
            val slot: Int = i
            val choiceButton: TextView =
                host.rows.createChoiceButton(
                    "工具栏第" + (i + 1) + "项",
                    "toolbar_item_" + i,
                    defaults[i],
                    labels,
                    values,
                    chooseAction@{ choice ->
                        if (!toolbarChoiceAvailable(slot, choice)) {
                            Toast.makeText(host, "该功能已添加，请先将原位置设为不显示", Toast.LENGTH_SHORT).show()
                            return@chooseAction false
                        }
                        return@chooseAction true
                    },
                    { choice -> toolbarChoiceAvailable(slot, choice) },
                )
            val line = LinearLayout(host)
            line.setGravity(Gravity.CENTER_VERTICAL)
            line.setPadding(host.dp(SettingsUi.CARD_INSET), 0, host.dp(SettingsUi.CARD_INSET), 0)
            line.setTag("setting-choice")
            line.setBackgroundColor(Color.TRANSPARENT)
            val slotLabel: TextView =
                host.text(String.format(Locale.ROOT, "%02d", i + 1), 14, palette.textSecondary)
            slotLabel.setGravity(Gravity.CENTER)
            line.addView(slotLabel, LinearLayout.LayoutParams(host.dp(42), -2))
            choiceButton.setSingleLine(false)
            choiceButton.setFocusable(false)
            line.setMinimumHeight(host.dp(54))
            line.setFocusable(true)
            line.addView(choiceButton, LinearLayout.LayoutParams(0, -2, 1f))
            line.setOnClickListener({ v -> choiceButton.performClick() })
            line.setContentDescription("工具栏第" + (i + 1) + "项，" + choiceButton.getText())
            choiceButton.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
            val params = LinearLayout.LayoutParams(-1, -2)
            params.setMargins(0, host.dp(2), 0, host.dp(2))
            parent.addView(line, params)
        }
        val note: TextView =
            host.text(
                "每项可选择功能或“不显示”，相同功能只保留一个入口，最右侧固定为收起键盘。通过“键盘布局”切换模式；修改后重新唤起键盘生效。",
                13,
                palette.textSecondary,
            )
        note.setPadding(
            host.dp(SettingsUi.CARD_INSET),
            host.dp(4),
            host.dp(SettingsUi.CARD_INSET),
            host.dp(8),
        )
        parent.addView(note, LinearLayout.LayoutParams(-1, -2))
    }

    private fun addClearAppLayoutMemoryRow(parent: LinearLayout) {
        val palette: UiTokens.Palette = host.palette()
        val row = LinearLayout(host)
        row.setTag("setting-choice")
        row.setOrientation(LinearLayout.VERTICAL)
        row.setGravity(Gravity.CENTER_VERTICAL)
        row.setPadding(
            host.dp(SettingsUi.CARD_INSET),
            host.dp(10),
            host.dp(SettingsUi.CARD_INSET),
            host.dp(10),
        )
        row.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT))
        val title: TextView =
            host.text(
                host.getString(R.string.settings_pref_clear_app_layout_memory),
                UiTokens.BODY_SP,
                palette.textPrimary,
            )
        val summary: TextView = host.text("", UiTokens.CAPTION_SP, palette.textSecondary)
        val summaryParams = LinearLayout.LayoutParams(-1, -2)
        summaryParams.topMargin = host.dp(3)
        row.addView(title, LinearLayout.LayoutParams(-1, -2))
        row.addView(summary, summaryParams)
        val refreshSummary: Runnable = Runnable {
            val count: Int = KeyboardLayoutPolicy.rememberedAppCount(host)
            val detail: String =
                (if (count > 0)
                    host.getString(R.string.settings_pref_clear_app_layout_memory_count, count)
                else host.getString(R.string.settings_pref_clear_app_layout_memory_empty))
            summary.setText(detail)
            row.setContentDescription(
                host.getString(R.string.settings_label_summary, title.getText(), detail)
            )
        }
        refreshSummary.run()
        host.bindPalette(
            row,
            {
                title.setTextColor(palette.textPrimary)
                summary.setTextColor(palette.textSecondary)
                row.setBackground(
                    host.pressableRoundRect(
                        Color.TRANSPARENT,
                        palette.surfaceMuted,
                        SettingsUi.CONTROL_RADIUS,
                    )
                )
            },
        )
        row.setFocusable(true)
        row.setOnClickListener(
            selectRow@{ v ->
                if (KeyboardLayoutPolicy.rememberedAppCount(host) <= 0) {
                    Toast.makeText(
                            host,
                            R.string.settings_pref_clear_app_layout_memory_empty,
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                    return@selectRow
                }
                val dialog: AlertDialog =
                    AlertDialog.Builder(host)
                        .setTitle(R.string.settings_pref_clear_app_layout_memory)
                        .setMessage(R.string.settings_pref_clear_app_layout_memory_confirm)
                        .setNegativeButton("取消", null)
                        .setPositiveButton(
                            "清除",
                            { popup, which ->
                                KeyboardLayoutPolicy.clearAppMemory(host)
                                refreshSummary.run()
                                Toast.makeText(
                                        host,
                                        R.string.settings_pref_clear_app_layout_memory_done,
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                        )
                        .create()
                RoundedCardPopup.showDialog(dialog)
            }
        )
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun toolbarChoiceAvailable(slot: Int, choice: String): Boolean {
        if (choice.isEmpty()) return true
        val preferences: SharedPreferences = host.preferences()
        val defaults: Array<String> = ToolbarConfig.DEFAULTS
        for (other in 0 until defaults.size) {
            if (
                other != slot &&
                    (choice ==
                        ToolbarConfig.normalize(
                            preferences.getString("toolbar_item_" + other, defaults[other]),
                            other,
                        ))
            ) {
                return false
            }
        }
        return true
    }
}
