package com.example.offlineime

/** Key order, weights and swipe alternatives. Rendering stays in the native KeyTouchRow. */
internal object BottomRow {
    sealed interface Cell
    object SplitGap : Cell
    class Key(
        @JvmField val action: String,
        @JvmField val weight: Float,
        @JvmField val label: String = action,
        @JvmField val swipe: String? = null
    ) : Cell

    @JvmStatic fun layout(
        english: Boolean, wordMode: Boolean, editor: String, qwerty: Boolean,
        split: Boolean, leftGrid: Boolean, compact: Boolean, punctuation: Boolean
    ): List<Cell> = buildList {
        val shortcut = when {
            !english -> null
            editor == "email" -> "@"
            editor == "uri" -> "/"
            else -> null
        }
        val space = when {
            !english -> "空格"
            wordMode -> "Space"
            else -> "Space·字"
        }
        if (split) {
            // Each half occupies 5.5 units in both languages.
            if (english) {
                add(Key("符号", 1f))
                add(Key("123", .95f))
                add(Key(shortcut ?: ",", .8f))
                add(Key("英文输入模式", .9f, "字/词"))
                add(Key("空格", 1.85f, space))
            } else {
                add(Key("符号", 1.1f))
                add(Key("123", 1f))
                add(Key("，", .95f, swipe = "、"))
                add(Key("空格", 2.45f))
            }
            add(SplitGap)
            add(Key("空格", 2.15f, space))
            add(if (english) Key(".", .95f, swipe = "?") else Key("。", .95f, swipe = "？"))
            add(Key("中英", 1.15f, "中/英"))
            add(Key("回车", 1.25f))
        } else if (leftGrid) {
            add(Key("回车", 16f))
            add(Key("中英", 12f, "中/英"))
            add(Key("空格", 46f))
            add(Key("123", 14f))
            add(Key("符号", 12f))
        } else if (punctuation || shortcut != null) {
            add(Key("符号", 10.5f, "符"))
            add(Key("123", 10.5f))
            if (english) {
                add(Key(shortcut ?: ",", 8f))
                add(Key("英文输入模式", 9.5f, "字/词"))
                add(Key("空格", 26.5f, space))
                add(Key(".", 9.5f, swipe = if (shortcut == null) "?" else null))
            } else {
                add(Key("，", 9.5f, swipe = "、"))
                add(Key("空格", 34.5f))
                add(Key("。", 9.5f, swipe = "？"))
            }
            add(Key("中英", 11f, "中/英"))
            add(Key("回车", 14.5f))
        } else {
            add(Key("符号", 12f, if (compact) "符" else "符号"))
            add(Key("123", if (english || qwerty) 12f else 14f))
            if (english) add(Key("英文输入模式", 10f, "字/词"))
            add(Key("空格", if (english) 38f else if (qwerty) 48f else 46f, space))
            add(Key("中英", 12f, "中/英"))
            add(Key("回车", 16f))
        }
    }
}
