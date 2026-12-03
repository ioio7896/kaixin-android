package com.example.offlineime;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** Shared slot definitions for the keyboard and its settings. Empty slots are hidden. */
final class ToolbarConfig {
    static final String[] LABELS = {"不显示", "表情", "剪贴板", "键盘布局", "手写", "语音", "文本编辑", "快捷短语", "日期时间", "设置", "符号", "人名候选"};
    static final String[] VALUES = {"", "😊", "剪贴板", "键盘布局", "手写", "语音", "工具", "快捷短语", "日期时间", "设置", "符号", "人名模式"};
    /** Curated 5-icon default bar keeps breathing room; slots 6-7 stay available in settings. */
    static final String[] DEFAULTS = {"😊", "剪贴板", "键盘布局", "语音", "工具", "", ""};

    static void migrateFormerDefaults(SharedPreferences preferences) {
        if (!preferences.getBoolean("toolbar_quick_phrase_date_migrated", false)) {
            boolean formerDefaults = "😊".equals(preferences.getString("toolbar_item_0", "😊"))
                    && "剪贴板".equals(preferences.getString("toolbar_item_1", "剪贴板"))
                    && "键盘布局".equals(preferences.getString("toolbar_item_2", "键盘布局"))
                    && "工具".equals(preferences.getString("toolbar_item_3", "工具"))
                    && preferences.getString("toolbar_item_4", "").isEmpty()
                    && preferences.getString("toolbar_item_5", "").isEmpty()
                    && preferences.getString("toolbar_item_6", "").isEmpty();
            SharedPreferences.Editor edit = preferences.edit()
                    .putBoolean("toolbar_quick_phrase_date_migrated", true)
                    .putBoolean("toolbar_voice_migrated", true);
            if (formerDefaults) {
                edit.putString("toolbar_item_3", "语音")
                        .putString("toolbar_item_4", "工具");
            }
            edit.apply();
        }
        if (!preferences.getBoolean("toolbar_voice_migrated", false)) {
            boolean oldDefaults = preferences.contains("toolbar_item_5")
                    && preferences.getString("toolbar_item_5", "").isEmpty()
                    && "😊".equals(preferences.getString("toolbar_item_0", "😊"))
                    && "剪贴板".equals(preferences.getString("toolbar_item_1", "剪贴板"))
                    && "键盘布局".equals(preferences.getString("toolbar_item_2", "键盘布局"))
                    && "工具".equals(preferences.getString("toolbar_item_3", "工具"))
                    && "快捷短语".equals(preferences.getString("toolbar_item_4", "快捷短语"))
                    && "日期时间".equals(preferences.getString("toolbar_item_6", "日期时间"));
            SharedPreferences.Editor edit = preferences.edit().putBoolean("toolbar_voice_migrated", true);
            if (oldDefaults) edit.putString("toolbar_item_5", "语音");
            edit.apply();
        }
    }

    static String normalize(String value, int slot) {
        if ("9键".equals(value) || "ABC".equals(value) || "符".equals(value) || "字".equals(value))
            return "键盘布局";
        // Replace the former default word-creation slot without reviving it elsewhere.
        if ("造词".equals(value)) return slot == 4 ? "工具" : "";
        for (String allowed : VALUES) if (allowed.equals(value)) return allowed;
        return DEFAULTS[slot];
    }

    static List<String> actions(SharedPreferences settings) {
        List<String> actions = new ArrayList<>(DEFAULTS.length);
        for (int i = 0; i < DEFAULTS.length; i++) {
            String action = normalize(settings.getString("toolbar_item_" + i, DEFAULTS[i]), i);
            if (!action.isEmpty() && !actions.contains(action)) actions.add(action);
        }
        return actions;
    }

    static int icon(String action) {
        switch (action) {
            case "收起键盘": return R.drawable.ic_toolbar_hide;
            case "快捷短语": return R.drawable.ic_toolbar_phrases;
            case "日期时间": return R.drawable.ic_toolbar_calendar;
            case "设置": return R.drawable.ic_toolbar_settings;
            case "符号": return R.drawable.ic_toolbar_symbols;
            case "😊": return R.drawable.ic_toolbar_emoji;
            case "剪贴板": return R.drawable.ic_toolbar_clipboard;
            case "手写": return R.drawable.ic_toolbar_handwriting;
            case "语音": return R.drawable.ic_toolbar_voice;
            case "9键": return R.drawable.ic_toolbar_nine;
            case "字":
            case "ABC":
            case "符":
            case "人名模式":
            case "键盘布局": return R.drawable.ic_toolbar_keyboard;
            case "工具": return R.drawable.ic_toolbar_edit;
            default: return R.drawable.ic_toolbar_tools;
        }
    }

    private ToolbarConfig() {}
}
