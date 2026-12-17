package com.example.offlineime

import android.content.SharedPreferences
import java.util.ArrayList

/** Shared slot definitions for the keyboard and its settings. Empty slots are hidden. */
internal object ToolbarConfig {
    @JvmField
    val LABELS: Array<String> =
        arrayOf<String>(
            "不显示",
            "表情",
            "剪贴板",
            "键盘布局",
            "手写",
            "语音",
            "文本编辑",
            "快捷短语",
            "日期时间",
            "设置",
            "符号",
            "人名候选",
        )
    @JvmField
    val VALUES: Array<String> =
        arrayOf<String>(
            "",
            "😊",
            "剪贴板",
            "键盘布局",
            "手写",
            "语音",
            "工具",
            "快捷短语",
            "日期时间",
            "设置",
            "符号",
            "人名模式",
        )
    /** Curated 5-icon default bar keeps breathing room; slots 6-7 stay available in settings. */
    @JvmField val DEFAULTS: Array<String> = arrayOf<String>("😊", "剪贴板", "键盘布局", "语音", "工具", "", "")

    @JvmStatic
    fun migrateFormerDefaults(preferences: SharedPreferences) {
        if (!preferences.getBoolean("toolbar_quick_phrase_date_migrated", false)) {
            val formerDefaults: Boolean =
                ("😊" == preferences.getString("toolbar_item_0", "😊")) &&
                    ("剪贴板" == preferences.getString("toolbar_item_1", "剪贴板")) &&
                    ("键盘布局" == preferences.getString("toolbar_item_2", "键盘布局")) &&
                    ("工具" == preferences.getString("toolbar_item_3", "工具")) &&
                    preferences.getString("toolbar_item_4", "").isNullOrEmpty() &&
                    preferences.getString("toolbar_item_5", "").isNullOrEmpty() &&
                    preferences.getString("toolbar_item_6", "").isNullOrEmpty()
            val edit: SharedPreferences.Editor =
                preferences
                    .edit()
                    .putBoolean("toolbar_quick_phrase_date_migrated", true)
                    .putBoolean("toolbar_voice_migrated", true)
            if (formerDefaults) {
                edit.putString("toolbar_item_3", "语音").putString("toolbar_item_4", "工具")
            }
            edit.apply()
        }
        if (!preferences.getBoolean("toolbar_voice_migrated", false)) {
            val oldDefaults: Boolean =
                preferences.contains("toolbar_item_5") &&
                    preferences.getString("toolbar_item_5", "").isNullOrEmpty() &&
                    ("😊" == preferences.getString("toolbar_item_0", "😊")) &&
                    ("剪贴板" == preferences.getString("toolbar_item_1", "剪贴板")) &&
                    ("键盘布局" == preferences.getString("toolbar_item_2", "键盘布局")) &&
                    ("工具" == preferences.getString("toolbar_item_3", "工具")) &&
                    ("快捷短语" == preferences.getString("toolbar_item_4", "快捷短语")) &&
                    ("日期时间" == preferences.getString("toolbar_item_6", "日期时间"))
            val edit: SharedPreferences.Editor =
                preferences.edit().putBoolean("toolbar_voice_migrated", true)
            if (oldDefaults) edit.putString("toolbar_item_5", "语音")
            edit.apply()
        }
    }

    @JvmStatic
    fun normalize(value: String?, slot: Int): String {
        if (("9键" == value) || ("ABC" == value) || ("符" == value) || ("字" == value)) return "键盘布局"
        // Replace the former default word-creation slot without reviving it elsewhere.
        if ("造词" == value) return (if (slot == 4) "工具" else "")
        for (allowed in VALUES) if (allowed == value) return allowed
        return DEFAULTS[slot]
    }

    @JvmStatic
    fun actions(settings: SharedPreferences): List<String> {
        val actions: MutableList<String> = ArrayList(DEFAULTS.size)
        for (i in 0 until DEFAULTS.size) {
            val action: String = normalize(settings.getString("toolbar_item_" + i, DEFAULTS[i]), i)
            if (action.isNotEmpty() && !actions.contains(action)) actions.add(action)
        }
        return actions
    }

    @JvmStatic
    fun icon(action: String): Int {
        when (action) {
            "收起键盘" -> return R.drawable.ic_toolbar_hide
            "快捷短语" -> return R.drawable.ic_toolbar_phrases
            "日期时间" -> return R.drawable.ic_toolbar_calendar
            "设置" -> return R.drawable.ic_toolbar_settings
            "符号" -> return R.drawable.ic_toolbar_symbols
            "😊" -> return R.drawable.ic_toolbar_emoji
            "剪贴板" -> return R.drawable.ic_toolbar_clipboard
            "手写" -> return R.drawable.ic_toolbar_handwriting
            "语音" -> return R.drawable.ic_toolbar_voice
            "9键" -> return R.drawable.ic_toolbar_nine
            "字",
            "ABC",
            "符",
            "人名模式",
            "键盘布局" -> return R.drawable.ic_toolbar_keyboard
            "工具" -> return R.drawable.ic_toolbar_edit
            else -> return R.drawable.ic_toolbar_tools
        }
    }
}
