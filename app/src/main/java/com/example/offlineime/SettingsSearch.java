package com.example.offlineime;

import java.util.Locale;
import static com.example.offlineime.SettingsSections.*;

final class SettingsSearch {
    interface Result { void add(SettingsSections section,String title,String key,int tab); }
    static void find(SettingsActivity host,String query,Result out){
        for(SettingsSections section:SettingsSections.values()){
            if(section==SETUP||section==PAD&&!KeyboardPlacement.pad(host))continue;
            String title=host.getString(section.title);
            if((title+host.getString(section.summary)).contains(query))out.add(section,title,"",-1);
        }
        Result match=(section,title,key,tab)->{
            String[] parts=title.split(" ",2);
            if(title.toLowerCase(Locale.ROOT).contains(query))out.add(section,parts[0],key,tab);
        };
        if(KeyboardPlacement.pad(host)){
            match.add(PAD,"平板布局 Pad 横屏 竖屏 分屏 居中 预设","tablet_preset_"+KeyboardPlacement.profile(host),-1);
            match.add(PAD,"平板键帽 字体 大小 间距 配色","pad_font",-1);
            match.add(PAD,"PC功能键 Ctrl Alt Esc Del 数字行","pad_functions",-1);
            match.add(PAD,"分离键盘 双手 右Shift","pad_right_shift",-1);
            match.add(PAD,"空格触控板 光标 灵敏度","pad_trackpad",-1);
            match.add(PAD,"外接键盘 蓝牙 迷你候选栏","hw_keyboard_hide_soft",-1);
            match.add(PAD,"工具栏预设 办公 聊天 专业","pad_tools",-1);
            match.add(PAD,"多列剪贴板 快捷短语","pad_columns",-1);
        }
        match.add(APPEARANCE,"主题 皮肤 配色 颜色 深色 浅色 夜间 跟随系统 收藏 品牌","theme",0);
        match.add(APPEARANCE,"自定义配色 调色盘 色值 HEX 文字颜色 字母功能键","custom_colors",0);
        match.add(APPEARANCE,"键帽 圆角 间距 大小 按压 阴影 厚度 透明 动画 玻璃","key_radius",1);
        match.add(APPEARANCE,"背景 壁纸 相册 模糊 亮度 透明度","custom_bg",2);
        match.add(APPEARANCE,"键盘字体 字号 大小 粗细","key_font",3);
        match.add(LAYOUT,"键盘高度 大小 尺寸 宽度","key_height",-1);
        match.add(LAYOUT,"单手模式 单手键盘","one_hand_side",-1);
        match.add(FEEDBACK,"按键音 音效 声音 音量","audio_enabled",-1);
        match.add(FEEDBACK,"振动 震动 触感 反馈","vibration_enabled",-1);
        match.add(CLIPBOARD,"剪贴板记录 剪切板 复制 粘贴 后台 静默","clipboard_mode",-1);
        match.add(DICTIONARY,"自定义词库 添加 管理 学习词","words",-1);
        match.add(CANDIDATE,"候选字体 字号 大小","candidate_font_size",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_key_height_landscape),"key_height_landscape",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_one_hand_width),"one_hand_width",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_split_keyboard),"split_keyboard",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_split_gap),"split_gap",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_split_center_panel),"split_center_panel",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_tablet_pc_layout),"tablet_pc_layout",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_tablet_width_mode),"tablet_width_mode",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_tablet_edge_margin),"tablet_edge_margin",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_floating),"floating",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_floating_width),"floating_width_"+KeyboardPlacement.axis(host),-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_floating_height),"floating_height_"+KeyboardPlacement.axis(host),-1);
        match.add(FEEDBACK,host.getString(R.string.settings_pref_key_preview),"key_preview",-1);
        match.add(FEEDBACK,host.getString(R.string.settings_pref_haptic_strength),"haptic_strength",-1);
        match.add(FEEDBACK,host.getString(R.string.settings_pref_sound_volume),"sound_volume",-1);
        match.add(APPEARANCE,host.getString(R.string.settings_pref_key_weight),"key_weight",3);
        match.add(INPUT,host.getString(R.string.settings_pref_output_script),"output_script",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_mixed_english),"mixed_english",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_paired_punctuation),"paired_punctuation",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_gesture_hints),"gesture_hints",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_pinyin_scheme),"pinyin_scheme",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_nine_key_swipe_numbers),"nine_key_swipe_numbers",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_nine_key_labels),"nine_key_labels",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_nine_short_words),"nine_short_words",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_nine_word_completion),"nine_word_completion",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_full_pinyin),"full_pinyin",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_short_pinyin),"short_pinyin",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_mixed_pinyin),"mixed_pinyin",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_double_initials),"double_initials",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_next_word_prediction),"next_word_prediction",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_emoji_candidates),"emoji_candidates",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_emoji_legacy_markers),"emoji_legacy_markers",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_basic_context),"basic_context",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_sentence_prediction),"sentence_prediction",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_nine_sentence_prediction),"nine_sentence_prediction",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_spelling_correction),"spelling_correction",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_touch_correction),"touch_correction",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_fuzzy_pinyin),"fuzzy_pinyin",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_handwriting_delay),"handwriting_delay",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_handwriting_continuous),"handwriting_continuous",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_handwriting_line_delay),"handwriting_line_delay",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_handwriting_stylus_only),"handwriting_stylus_only",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_hw_keyboard_enabled),"hw_keyboard_enabled",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_auto_commit),"auto_commit",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_space_behavior),"space_behavior",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_candidate_count),"candidate_count",-1);
        match.add(INPUT,host.getString(R.string.settings_pref_editor_undo_commit),"editor_undo_commit",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_default_layout),"default_layout",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_toolbar),"toolbar",-1);
        match.add(LAYOUT,"英文布局 QWERTY QWERTZ","key_english_layout",-1);
        match.add(LAYOUT,"底部抬高 边距 留白","key_lift",-1);
        match.add(LAYOUT,"左右边距 留白","key_inset",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_show_mode),"show_mode",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_show_composing),"show_composing",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_qwerty_number_row),"qwerty_number_row",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_qwerty_bottom_punctuation),"qwerty_bottom_punctuation",-1);
        match.add(LAYOUT,host.getString(R.string.settings_pref_qwerty_swipe_symbols),"qwerty_swipe_symbols",-1);
        match.add(DICTIONARY,host.getString(R.string.settings_pref_learn_words),"learn_words",-1);
        match.add(DICTIONARY,host.getString(R.string.settings_pref_learn_long_press),"learn_long_press",-1);
        match.add(DICTIONARY,host.getString(R.string.settings_pref_blocked_words),"blocked_words",-1);
        match.add(PRIVACY,host.getString(R.string.settings_pref_privacy_mode),"privacy_mode",-1);
        match.add(PRIVACY,host.getString(R.string.settings_pref_sensitive_filter),"sensitive_filter",-1);
        match.add(PRIVACY,host.getString(R.string.settings_pref_performance_logging),"performance_logging",-1);
        match.add(CLIPBOARD,host.getString(R.string.settings_pref_clipboard_enabled),"clipboard_enabled",-1);
        match.add(CLIPBOARD,host.getString(R.string.settings_pref_clipboard_limit),"clipboard_limit",-1);
        match.add(CLIPBOARD,host.getString(R.string.settings_pref_clipboard_retention_days),"clipboard_retention_days",-1);
    }
}
