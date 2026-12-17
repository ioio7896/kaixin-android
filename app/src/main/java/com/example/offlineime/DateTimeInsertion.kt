package com.example.offlineime

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats the device's current local time when the user selects an item. */
internal object DateTimeInsertion {
    @JvmField
    val FORMATS: Array<String> = arrayOf<String>("date", "cn_date", "time", "date_time", "weekday")

    @JvmStatic
    fun label(id: String): String {
        when (id) {
            "date" -> return "日期"
            "cn_date" -> return "中文日期"
            "time" -> return "时间"
            "date_time" -> return "日期和时间"
            "weekday" -> return "日期、星期和时间"
            else -> return ""
        }
    }

    @JvmStatic
    fun format(id: String): String? {
        var pattern: String
        when (id) {
            "date" -> {
                pattern = "yyyy-MM-dd"
            }
            "cn_date" -> {
                pattern = "yyyy年M月d日"
            }
            "time" -> {
                pattern = "HH:mm"
            }
            "date_time" -> {
                pattern = "yyyy-MM-dd HH:mm"
            }
            "weekday" -> {
                pattern = "yyyy年M月d日 EEEE HH:mm"
            }
            else -> return null
        }
        return ZonedDateTime.now().format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA))
    }
}
