package com.example.offlineime
/** Offline, categorized symbols for the dedicated symbol picker. */
internal object SymbolCatalog {
    @JvmField
    val CATEGORIES: Array<String> =
        arrayOf<String>(
            "常用",
            "最近",
            "中文",
            "英文",
            "括号",
            "数学",
            "序号",
            "箭头",
            "货币",
            "单位",
            "特殊",
            "希腊",
            "音乐",
        )

    /** Pair only opening symbols. Each closing symbol occupies one UTF-16 code unit. */
    @JvmStatic
    fun pair(opening: String, chineseKeyboard: Boolean): String? {
        return when (opening) {
            "(" -> {
                (if (chineseKeyboard) "（）" else "()")
            }
            "[" -> {
                (if (chineseKeyboard) "【】" else "[]")
            }
            "{" -> {
                (if (chineseKeyboard) "｛｝" else "{}")
            }
            "\"" -> {
                (if (chineseKeyboard) "“”" else "\"\"")
            }
            "'" -> {
                "''"
            }
            "（" -> {
                "（）"
            }
            "［" -> {
                "［］"
            }
            "｛" -> {
                "｛｝"
            }
            "【" -> {
                "【】"
            }
            "〔" -> {
                "〔〕"
            }
            "〖" -> {
                "〖〗"
            }
            "〈" -> {
                "〈〉"
            }
            "《" -> {
                "《》"
            }
            "「" -> {
                "「」"
            }
            "『" -> {
                "『』"
            }
            "“" -> {
                "“”"
            }
            "‘" -> {
                "‘’"
            }
            "〝" -> {
                "〝〞"
            }
            "﹙" -> {
                "﹙﹚"
            }
            "﹛" -> {
                "﹛﹜"
            }
            "﹝" -> {
                "﹝﹞"
            }
            "﹃" -> {
                "﹃﹄"
            }
            "﹁" -> {
                "﹁﹂"
            }
            "⟨" -> {
                "⟨⟩"
            }
            "⌈" -> {
                "⌈⌉"
            }
            "⌊" -> {
                "⌊⌋"
            }
            "⦃" -> {
                "⦃⦄"
            }
            "⦅" -> {
                "⦅⦆"
            }
            "⦇" -> {
                "⦇⦈"
            }
            else -> {
                null
            }
        }
    }

    @JvmStatic
    fun values(category: String): Array<String> {
        var symbols: String
        when (category) {
            "中文" -> {
                symbols =
                    "， 。 、 ； ： ？ ！ ‘ ’ “ ” （ ） 【 】 《 》 〈 〉 「 」 『 』 〔 〕 … …… — —— · ～ ﹏ ． 〃 々 〆 〇 〝 〞 ﹅ 〖 〗 ﹃ ﹄ ﹁ ﹂"
            }
            "英文" -> {
                symbols =
                    ", . ; : ? ! ' \" ( ) [ ] { } < > / \\ | @ # \$ % ^ & * - _ + = ~ ` :‑ ;… ¡ ¿ ‽ ‼ ⁇ ⁉ • ‣ ※"
            }
            "括号" -> {
                symbols =
                    "（ ） [ ] { } 【 】 〔 〕 〖 〗 〈 〉 《 》 「 」 『 』 ﹙ ﹚ ﹛ ﹜ ﹝ ﹞ ⟨ ⟩ ⌈ ⌉ ⌊ ⌋ ⦃ ⦄ ⦅ ⦆ ⦇ ⦈"
            }
            "数学" -> {
                symbols =
                    "+ − × ÷ = ≠ ≈ ≡ < > ≤ ≥ ± ∓ ∞ √ ∛ ∜ ∑ ∏ ∫ ∬ ∂ ∇ ∆ ∈ ∉ ∋ ∅ ∪ ∩ ⊂ ⊃ ⊆ ⊇ ∧ ∨ ¬ ∀ ∃ ∄ ∴ ∵ ∝ ∠ ⊥ ∥ ∽ ≌ ≒ ≜ ≔ ⊕ ⊗ ⊙ ∙ · ‰ ‱ % ℃ ℉ π ½ ⅓ ¼ ¾ ² ³"
            }
            "序号" -> {
                symbols =
                    "① ② ③ ④ ⑤ ⑥ ⑦ ⑧ ⑨ ⑩ ⑪ ⑫ ⑬ ⑭ ⑮ ⑯ ⑰ ⑱ ⑲ ⑳ ❶ ❷ ❸ ❹ ❺ ❻ ❼ ❽ ❾ ❿ ⑴ ⑵ ⑶ ⑷ ⑸ Ⅰ Ⅱ Ⅲ Ⅳ Ⅴ Ⅵ Ⅶ Ⅷ Ⅸ Ⅹ ⅰ ⅱ ⅲ ⅳ ⅴ ㈠ ㈡ ㈢ ㈣ ㈤"
            }
            "箭头" -> {
                symbols =
                    "← ↑ → ↓ ↔ ↕ ↖ ↗ ↘ ↙ ⇐ ⇑ ⇒ ⇓ ⇔ ⇕ ↩ ↪ ↫ ↬ ↰ ↱ ↶ ↷ ↺ ↻ ⇄ ⇆ ⇋ ⇌ ➔ ➜ ➝ ➞ ➟ ➠ ➡ ➢ ➣ ➤ ➥ ➦ ➧ ➨ ➩ ➪ ➫ ➬ ➭ ➮ ➯ ➱ ➲ ➳ ➴ ➵ ➶ ➷ ➸ ➹ ➺ ➻ ➼ ➽ ➾"
            }
            "货币" -> {
                symbols =
                    "¥ ￥ \$ ＄ € £ ￡ ₩ ₫ ₹ ₽ ₿ ¢ ₵ ₡ ₢ ₣ ₤ ₦ ₲ ₴ ₸ ₺ ₼ ₽ ₾ ₪ ﷼ ؋ ฿ ₭ ₮ ₱ ₨ ₯ ₰ ₳ ₧ ₻"
            }
            "单位" -> {
                symbols =
                    "℃ ℉ ° ′ ″ % ‰ ‱ ㎡ ㎢ ㎠ ㎣ ㎤ ㎥ ㎦ ㎍ ㎎ ㎏ ㏄ ㏎ ㎜ ㎝ ㎞ ㍉ ㌢ ㍍ ㌔ ㎅ ㎆ ㎇ ㎐ ㎑ ㎒ ㎓ ㎃ ㎄ ㎈ ㎉ ㎗ ㎘ ㎩ ㎪ ㎫ ㎳ ㎲ ㎰"
            }
            "特殊" -> {
                symbols =
                    "★ ☆ ✦ ✧ ✩ ✪ ✫ ✬ ✭ ✮ ✯ ✰ ✱ ✲ ✳ ✴ ✵ ✶ ✷ ✸ ✹ ✺ ✻ ✼ ✽ ✾ ✿ ❀ ❁ ❂ ❃ ❄ ❅ ❆ ❇ ❈ ❉ ❊ ❋ ● ○ ◉ ◎ ◌ ◇ ◆ □ ■ ▣ ▤ ▲ △ ▼ ▽ ▶ ▷ ◀ ◁ ♠ ♣ ♥ ♦ ♡ ♢ ☀ ☁ ☂ ☃ ☄ ☎ ☏ ☑ ☒ ☘ ☕ ☮ ☯ ☺ ☻ ☹ ☠ ⚐ ⚑ ⚠ ⚡ ⚪ ⚫ ✓ ✔ ✕ ✖ ✗ ✘ © ® ™ ℗ § ¶ † ‡ ※ 〒"
            }
            "希腊" -> {
                symbols =
                    "Α Β Γ Δ Ε Ζ Η Θ Ι Κ Λ Μ Ν Ξ Ο Π Ρ Σ Τ Υ Φ Χ Ψ Ω α β γ δ ε ζ η θ ι κ λ μ ν ξ ο π ρ σ τ υ φ χ ψ ω ς ϑ ϕ ϖ ϰ"
            }
            "音乐" -> {
                symbols =
                    "♪ ♫ ♬ ♩ ♭ ♮ ♯ 𝄞 𝄢 𝄡 𝄫 𝄪 𝄽 𝄾 𝄿 𝅀 𝅁 𝅂 𝅃 𝅄 𝅅 𝅆 𝅇 𝅈 𝅉 𝅊 𝅋"
            }
            else -> {
                symbols =
                    "， 。 ？ ！ 、 ： ； … —— · ～ （ ） 【 】 《 》 “ ” ‘ ’ @ # ￥ % & * + - = / \\ _ ¥ \$ € £ ° ℃ ① ② ③ ④ ⑤ → ← ↑ ↓ ✓ ✔ × √ ★ ☆ ♥ ♡ ♪ ♫ ※ © ® ™"
            }
        }
        return symbols.split(' ').toTypedArray()
    }
}
