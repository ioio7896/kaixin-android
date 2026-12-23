package com.example.offlineime;

import android.content.Context;

/** Section names are stable saved-state identifiers. Labels are user-facing resources. */
enum SettingsSections {
    SETUP(R.string.settings_setup, 0, 0, 0),
    APPEARANCE(R.string.settings_appearance, R.string.settings_appearance_summary, R.drawable.ic_toolbar_keyboard, 0xff7958d7),
    PAD(R.string.pad_title,R.string.pad_summary,R.drawable.ic_settings_home_layout,0xff3864d9),
    FEEDBACK(R.string.settings_feedback, R.string.settings_feedback_summary, R.drawable.ic_toolbar_voice, 0xff3864d9),
    CANDIDATE(R.string.settings_candidate, R.string.settings_candidate_summary, R.drawable.ic_settings_text, 0xff1474db),
    INPUT(R.string.settings_input, R.string.settings_input_summary, R.drawable.ic_settings_home_bolt, 0xff208944),
    LAYOUT(R.string.settings_layout, R.string.settings_layout_summary, R.drawable.ic_settings_home_layout, 0xffc66a0b),
    DICTIONARY(R.string.settings_dictionary, R.string.settings_dictionary_summary, R.drawable.ic_settings_dictionary, 0xff8c52c7),
    PRIVACY(R.string.settings_privacy, R.string.settings_privacy_summary, R.drawable.ic_settings_shield, 0xffc74456),
    CLIPBOARD(R.string.settings_clipboard, R.string.settings_clipboard_summary, R.drawable.ic_toolbar_clipboard, 0xff1479c5),
    QUICK_PHRASES(R.string.settings_phrases, R.string.settings_phrases_summary, R.drawable.ic_toolbar_phrases, 0xff258142),
    ABOUT(R.string.settings_about, R.string.settings_about_summary, R.drawable.ic_settings_info, 0xff677080);

    final int title;
    final int summary;
    final int icon;
    final int iosIconColor;

    SettingsSections(int title, int summary, int icon, int iosIconColor) {
        this.title = title;
        this.summary = summary;
        this.icon = icon;
        this.iosIconColor = iosIconColor;
    }

    static SettingsSections restore(Context context, String id, String legacyTitle) {
        for (SettingsSections section : values()) {
            if (section.name().equals(id)
                    || (id == null && context.getString(section.title).equals(legacyTitle))) return section;
        }
        return null;
    }

    /** “外观反馈”恢复默认时清除的键。 */
    static final String[] APPEARANCE_KEYS = {
            KeyboardTheme.PREF_SKIN, "dark", "appearance_mode", KeyboardTheme.PREF_KEY_STYLE, "key_weight",
            KeyboardTheme.PREF_LETTER_COLOR, KeyboardTheme.PREF_FUNCTION_COLOR,
            KeyboardBackgroundStore.PREF_ENABLED, KeyboardBackgroundStore.PREF_DIM, KeyboardBackgroundStore.PREF_REVISION,
            "high_contrast", "key_font", "key_radius", "key_gap", "custom_colors", "auto_dark", "auto_text",
            "tone_0","tone_1","tone_2","tone_3","tone_4","tone_5","tone_6",
            "cap_shadow","cap_depth","cap_border","cap_opacity","cap_motion","wall_blur","wall_opacity"
    };

    /** “输入体验”恢复默认时清除的键。 */
    static final String[] INPUT_KEYS = {
            "output_script", "mixed_english", "paired_punctuation", "gesture_hints",
            "pinyin_scheme", DictionaryOptions.PREF_SINGLE_MODE, "nine_key_swipe_numbers", "nine_key_labels", "nine_short_words",
            "nine_word_completion", "full_pinyin", "short_pinyin", "mixed_pinyin", "double_initials",
            "next_word_prediction", "emoji_candidates", "emoji_legacy_markers", "basic_context",
            "sentence_prediction", "nine_sentence_prediction", "spelling_correction", "touch_correction",
            "fuzzy_pinyin", "fuzzy_zh_z", "fuzzy_ch_c", "fuzzy_sh_s", "fuzzy_n_l", "fuzzy_h_f",
            "fuzzy_an_ang", "fuzzy_en_eng", "fuzzy_in_ing", "fuzzy_ian_iang", "handwriting_delay",
            "handwriting_continuous", "handwriting_line_delay", "handwriting_stylus_only",
            VoiceSettings.PREF_PAUSE_SENSITIVITY, VoiceSettings.PREF_AUTO_PUNCTUATION,
            VoiceSettings.PREF_SPOKEN_PUNCTUATION, VoiceSettings.PREF_ITN_NUMBERS,
            VoiceSettings.PREF_COMMIT_MODE, VoiceSettings.PREF_SILENCE_TIMEOUT,
            VoiceSettings.PREF_CUSTOM_HOTWORDS,
            "hw_keyboard_enabled", KeyboardPlacement.PREF_HARDWARE_COMPACT, "auto_commit", "space_behavior",
            "candidate_count", "editor_undo_commit"
    };

    /** “键盘布局”显示选项恢复默认时清除的键（工具栏入口另有独立的恢复按钮）。 */
    static final String[] LAYOUT_KEYS = {"one_hand", "one_hand_side", "one_hand_width",
            "split_keyboard", "split_gap", "split_center_panel", "floating", "floating_width", "floating_height",
            "tablet_preset_portrait", "tablet_preset_landscape",
            "tablet_pc_layout", "tablet_width_mode", "tablet_edge_margin",
            "tablet_preset_window","floating_x_window","floating_y_window","floating_width_window","floating_height_window",
            "floating_width_portrait", "floating_width_landscape", "floating_height_portrait", "floating_height_landscape",
            "floating_x_portrait", "floating_x_landscape", "floating_y_portrait", "floating_y_landscape",
            "key_height_landscape", "key_height", "keyboard_height", "key_english_layout", "key_lift", "key_inset", "qwerty_bottom_punctuation", "qwerty_swipe_symbols", "default_layout", "qwerty_number_row", "toolbar", "show_mode", "show_composing"};

    String[] resetKeys() {
        switch (this) {
            case PAD: return PadSettings.KEYS;
            case FEEDBACK: return new String[]{"sound_type","audio_enabled","vibration_enabled","key_preview","haptic_strength","sound_volume","sound","haptic"};
            case APPEARANCE: return APPEARANCE_KEYS;
            case CANDIDATE: return CandidateTextStyle.KEYS;
            case INPUT: return INPUT_KEYS;
            case LAYOUT: return LAYOUT_KEYS;
            case DICTIONARY: return new String[]{"learn_words", "learn_long_press", "blocked_words"};
            case CLIPBOARD:
                return new String[]{"clipboard_enabled", SettingsRepository.CLIPBOARD_AUTO_CAPTURE,
                        "clipboard_limit", "clipboard_retention_days", "clipboard_mode", "clipboard_quick", "clipboard_seconds", "clipboard_continuous", "clipboard_promote", "clipboard_categories", "clipboard_time", "clipboard_lock", "clipboard_phone"};
            case PRIVACY: return new String[]{"privacy_mode", "sensitive_filter", "performance_logging"};
            default: return new String[0];
        }
    }
}
