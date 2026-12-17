package com.example.offlineime

import java.util.ArrayList
import java.util.Locale
import java.util.regex.Pattern

internal object ClipboardRules {
    @JvmStatic
    fun canCapture(stamp: Long, event: Boolean, last: Long, after: Long): Boolean {
        if (stamp <= 0) return event || after == 0L
        return stamp > last && stamp > after
    }

    private val SECRET: Pattern =
        Pattern.compile(
            "(?i)(?:验证码|动态码|校验码|一次性密码|\\botp\\b|one[- ]?time code|verification code|安全码|密码|pass(?:word|code))[^\\r\\n]{0,16}[a-z0-9]{4,}" +
                "|[0-9]{4,8}\\s*(?:是您的验证码|is your (?:verification )?code)" +
                "|[?&#](?:access_token|token|api_key|secret|password|auth|session|refresh_token)=[^\\s&]+" +
                "|https?://[^\\s/:]+:[^\\s/@]+@|(?<!\\d)\\d{6}(?:19|20)\\d{9}[\\dx](?!\\d)"
        )
    private val CARD: Pattern = Pattern.compile("(?<!\\d)(?:[0-9][ -]?){12,18}[0-9](?!\\d)")
    private val PHONE: Pattern =
        Pattern.compile("(?:\\+?86[- ]?)?1[3-9]\\d{9}|0\\d{2,3}[- ]?\\d{7,8}")
    private val LINK: Pattern = Pattern.compile("(?i)^(?:https?://|www\\.)\\S+")
    private val EMAIL: Pattern = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")
    private val ADDRESS: Pattern = Pattern.compile("(?:省|市|区|县|镇|街道|路).{1,60}(?:街|路|巷|号|栋|室|村|小区)")

    @JvmStatic
    fun sensitive(value: String, phones: Boolean): Boolean {
        if (SECRET.matcher(value).find() || phones && PHONE.matcher(value).find()) return true
        val m: java.util.regex.Matcher = CARD.matcher(value)
        while (m.find()) {
            val digits: String = m.group().replace(" ", "").replace("-", "")
            var sum: Int = 0
            var twice: Boolean = false
            for (i in digits.length - 1 downTo 0) {
                var d: Int = digits[i] - '0'
                if (twice) d *= 2
                sum += (if (d > 9) d - 9 else d)
                twice = !twice
            }
            if (sum % 10 == 0) return true
        }
        return false
    }

    @JvmStatic fun hasPhone(value: String): Boolean = PHONE.matcher(value).find()

    @JvmStatic
    fun category(value: String): String {
        val s: String = value.trim()
        if (LINK.matcher(s).matches()) return "链接"
        if (PHONE.matcher(s).matches()) return "电话"
        if (EMAIL.matcher(s).matches()) return "邮箱"
        if (s.matches(Regex("[0-9]+"))) return "数字"
        if (ADDRESS.matcher(s).find()) return "地址"
        return "文本"
    }

    @JvmStatic
    fun filter(
        rows: List<ClipboardHistoryStore.Entry>,
        filter: String,
        query: String,
        protect: Boolean,
        phone: Boolean,
    ): List<ClipboardHistoryStore.Entry> {
        val result: MutableList<ClipboardHistoryStore.Entry> = ArrayList()
        val q: String = query.trim().lowercase(Locale.ROOT)
        for (e in rows) {
            if (protect && e.sensitive(phone)) continue
            if (q.isNotEmpty() && !e.text.lowercase(Locale.ROOT).contains(q)) continue
            when (filter) {
                "all" -> {}
                "recent" -> {
                    if (e.pinned) continue
                }
                "pinned" -> {
                    if (!e.pinned) continue
                }
                "长文本" -> {
                    if (e.text.length < 200) continue
                }
                else -> {
                    if (!(e.category() == filter)) continue
                }
            }
            result.add(e)
        }
        return result
    }
}
