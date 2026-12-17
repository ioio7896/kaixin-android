package com.example.offlineime

/** Numeric editor actions and symbol rails. Rendering remains in KeyboardView. */
internal class NumericLayout private constructor(
    @JvmField val secondAction: String,
    @JvmField val thirdAction: String,
    @JvmField val bottomLeft: String,
    @JvmField val bottomRight: String,
    @JvmField val symbols: Array<String>,
    @JvmField val phone: Boolean = false
) {
    companion object {
        @JvmStatic fun forEditor(kind: String): NumericLayout = when (kind) {
            "phone" -> NumericLayout("符号", "返回", "*", "#",
                arrayOf("+", "-", "*", "#", "(", ")", ",", ";"), phone = true)
            "date" -> NumericLayout("符号", "-", "返回", "/",
                arrayOf("/", "-", ".", "符号", ":", "年", "月", "日"))
            "time" -> NumericLayout("符号", "", "返回", ":",
                arrayOf(":", ".", "/", "符号", "-", "时", "分"))
            "datetime" -> NumericLayout("/", "-", "返回", ":",
                arrayOf("/", "-", ":", "符号", ".", "年", "月", "日"))
            else -> {
                val signed = kind.startsWith("signed")
                val numeric = signed || kind == "number" || kind == "decimal"
                NumericLayout(
                    if (signed) "-" else "符号",
                    when { signed -> "符号"; numeric -> ""; else -> "空格" },
                    "返回",
                    if (numeric && "decimal" !in kind) "" else ".",
                    arrayOf("+", "-", "%", "/", "×", "÷", "=", "(", ")", ":", "@", "#")
                )
            }
        }
    }
}
