package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.widget.TextView

/** 候选栏与展开候选页的字体显示设置，键盘与设置预览共用同一套解析逻辑。 */
internal class CandidateTextStyle {
    companion object {
        const val MIN_FONT_SP: Int = 12
        const val MAX_FONT_SP: Int = 28
        const val DEFAULT_FONT_SP: Int = 17
        const val MIN_BAR_HEIGHT_DP: Int = 40
        const val MAX_BAR_HEIGHT_DP: Int = 72
        const val DEFAULT_BAR_HEIGHT_DP: Int = 48
        const val KEY_BAR_FONT: String = "candidate_font_size"
        const val KEY_BAR_HEIGHT: String = "candidate_bar_height"
        const val KEY_PAGE_FOLLOW: String = "candidate_page_font_follow"
        const val KEY_PAGE_FONT: String = "candidate_page_font_size"
        const val KEY_PAGE_STYLE_FOLLOW: String = "candidate_page_style_follow"
        const val KEY_PAGE_FAMILY: String = "candidate_page_font_family"
        const val KEY_PAGE_WEIGHT: String = "candidate_page_font_weight"
        const val KEY_PAGE_FIRST_STYLE: String = "candidate_page_first_style"
        const val KEY_PAGE_FOLLOW_SCALE: String = "candidate_page_follow_font_scale"
        const val KEY_FAMILY: String = "candidate_font_family"
        const val KEY_WEIGHT: String = "candidate_font_weight"
        const val KEY_FIRST_STYLE: String = "candidate_first_style"
        const val KEY_SPACING: String = "candidate_spacing"
        const val KEY_BAR_NUMBERS: String = "candidate_bar_numbers"
        const val KEY_PAGE_NUMBERS: String = "candidate_page_numbers"
        const val KEY_FOLLOW_SCALE: String = "candidate_follow_font_scale"
        const val KEY_PAGE_ELLIPSIZE: String = "candidate_page_ellipsize"
        const val KEY_PAGE_DENSITY: String = "expanded_candidate_density"
        /** 恢复“候选显示”默认值时需要清除的全部键。 */
        @JvmField
        val KEYS: Array<String> =
            arrayOf<String>(
                KEY_BAR_FONT,
                KEY_BAR_HEIGHT,
                KEY_PAGE_FOLLOW,
                KEY_PAGE_FONT,
                KEY_FAMILY,
                KEY_WEIGHT,
                KEY_FIRST_STYLE,
                KEY_SPACING,
                KEY_BAR_NUMBERS,
                KEY_PAGE_NUMBERS,
                KEY_FOLLOW_SCALE,
                KEY_PAGE_ELLIPSIZE,
                KEY_PAGE_DENSITY,
                KEY_PAGE_STYLE_FOLLOW,
                KEY_PAGE_FAMILY,
                KEY_PAGE_WEIGHT,
                KEY_PAGE_FIRST_STYLE,
                KEY_PAGE_FOLLOW_SCALE,
            )
        @JvmField
        val FAMILY_VALUES: Array<String> = arrayOf<String>("system", "serif", "mono", "condensed")
        @JvmField val WEIGHT_VALUES: Array<String> = arrayOf<String>("300", "400", "500", "700")
        @JvmField
        val FIRST_VALUES: Array<String> = arrayOf<String>("accent_bold", "accent", "bold", "plain")
        @JvmField
        val SPACING_VALUES: Array<String> = arrayOf<String>("compact", "standard", "loose")
        @JvmField val ELLIPSIZE_VALUES: Array<String> = arrayOf<String>("end", "middle")
        @JvmField
        val DENSITY_VALUES: Array<String> = arrayOf<String>("compact", "standard", "comfortable")
        const val NUMBER_SCALE: Float = 0.62f

        @JvmStatic fun affects(key: String): Boolean = KEYS.contains(key)

        @JvmStatic
        fun read(preferences: SharedPreferences): CandidateTextStyle =
            fromValues(preferences.getAll())

        @JvmStatic
        fun fromValues(values: Map<String, *>): CandidateTextStyle = CandidateTextStyle(values)

        private fun face(family: String, weight: Int): Typeface {
            val name: String = familyName(family)
            val base: Typeface = Typeface.create(name, Typeface.NORMAL)
            if (Build.VERSION.SDK_INT >= 28) return Typeface.create(base, weight, false)
            if (weight >= 700) return Typeface.create(base, Typeface.BOLD)
            if ("sans-serif" == name) {
                if (weight >= 500) return Typeface.create("sans-serif-medium", Typeface.NORMAL)
                if (weight <= 300) return Typeface.create("sans-serif-light", Typeface.NORMAL)
            }
            return base
        }

        private fun familyName(family: String): String {
            when (family) {
                "serif" -> return "serif"
                "mono" -> return "monospace"
                "condensed" -> return "sans-serif-condensed"
                else -> return "sans-serif"
            }
        }

        private fun clamp(value: Int, minimum: Int, maximum: Int): Int =
            Math.max(minimum, Math.min(maximum, value))
    }

    @JvmField val barFontSp: Int
    @JvmField val pageFontSp: Int
    @JvmField val barHeightDp: Int
    @JvmField val barPaddingDp: Int
    @JvmField val barNumbers: Boolean
    @JvmField val pageNumbers: Boolean
    @JvmField val pageEllipsize: TextUtils.TruncateAt
    @JvmField val pageMinCellDp: Int
    @JvmField val pagePaddingDp: Int
    private val barFont: Font
    private val pageFont: Font

    private class Font {
        @JvmField val followScale: Boolean
        @JvmField val accentFirst: Boolean
        @JvmField val regular: Typeface
        @JvmField val first: Typeface

        constructor(
            values: Map<String, *>,
            familyKey: String,
            weightKey: String,
            firstKey: String,
            scaleKey: String,
        ) {
            val family: String = SettingsRepository.string(values, familyKey, "system")
            val weight: Int = clamp(SettingsRepository.integer(values, weightKey, 400), 100, 900)
            val emphasis: String = SettingsRepository.string(values, firstKey, "accent_bold")
            followScale = SettingsRepository.bool(values, scaleKey, true)
            accentFirst = ("accent_bold" == emphasis) || ("accent" == emphasis)
            val boldFirst: Boolean = ("accent_bold" == emphasis) || ("bold" == emphasis)
            regular = face(family, weight)
            first = (if (boldFirst) face(family, clamp(weight + 200, 700, 900)) else regular)
        }

        fun unit(): Int =
            (if (followScale) TypedValue.COMPLEX_UNIT_SP else TypedValue.COMPLEX_UNIT_DIP)
    }

    private constructor(values: Map<String, *>) {
        barFontSp =
            clamp(
                SettingsRepository.integer(values, KEY_BAR_FONT, DEFAULT_FONT_SP),
                MIN_FONT_SP,
                MAX_FONT_SP,
            )
        pageFontSp =
            (if (SettingsRepository.bool(values, KEY_PAGE_FOLLOW, true)) barFontSp
            else
                clamp(
                    SettingsRepository.integer(values, KEY_PAGE_FONT, DEFAULT_FONT_SP),
                    MIN_FONT_SP,
                    MAX_FONT_SP,
                ))
        barHeightDp =
            clamp(
                SettingsRepository.integer(values, KEY_BAR_HEIGHT, DEFAULT_BAR_HEIGHT_DP),
                MIN_BAR_HEIGHT_DP,
                MAX_BAR_HEIGHT_DP,
            )
        val spacing: String = SettingsRepository.string(values, KEY_SPACING, "standard")
        barPaddingDp = (if ("compact" == spacing) 8 else (if ("loose" == spacing) 18 else 12))
        barNumbers = SettingsRepository.bool(values, KEY_BAR_NUMBERS, false)
        pageNumbers = SettingsRepository.bool(values, KEY_PAGE_NUMBERS, false)
        pageEllipsize =
            (if (("middle" == SettingsRepository.string(values, KEY_PAGE_ELLIPSIZE, "end")))
                TextUtils.TruncateAt.MIDDLE
            else TextUtils.TruncateAt.END)
        val pageDensity: String = SettingsRepository.string(values, KEY_PAGE_DENSITY, "standard")
        pageMinCellDp = (if ("comfortable" == pageDensity) 56 else 48)
        pagePaddingDp =
            (if ("compact" == pageDensity) 5 else (if ("comfortable" == pageDensity) 10 else 8))
        barFont = Font(values, KEY_FAMILY, KEY_WEIGHT, KEY_FIRST_STYLE, KEY_FOLLOW_SCALE)
        pageFont =
            (if (SettingsRepository.bool(values, KEY_PAGE_STYLE_FOLLOW, true)) barFont
            else
                Font(
                    values,
                    KEY_PAGE_FAMILY,
                    KEY_PAGE_WEIGHT,
                    KEY_PAGE_FIRST_STYLE,
                    KEY_PAGE_FOLLOW_SCALE,
                ))
    }

    fun typeface(first: Boolean, expanded: Boolean): Typeface {
        val font: Font = (if (expanded) pageFont else barFont)
        return (if (first) font.first else font.regular)
    }

    fun accentFirst(expanded: Boolean): Boolean =
        ((if (expanded) pageFont else barFont)).accentFirst

    private fun effectiveSize(context: Context, expanded: Boolean): Float {
        if (expanded) return pageFontSp.toFloat()
        if (!KeyboardPlacement.pad(context)) return barFontSp.toFloat()
        val p = SettingsRepository.preferences(context)
        return SettingsRepository.integer(p,"pad_candidate_font", if(p.contains(KEY_BAR_FONT)) barFontSp else 21).toFloat()
    }

    fun applyTextSize(view: TextView, expanded: Boolean) {
        val font: Font = (if (expanded) pageFont else barFont)
        view.setTextSize(font.unit(), effectiveSize(view.context,expanded))
    }

    fun textPx(context: Context, expanded: Boolean): Float {
        val font: Font = (if (expanded) pageFont else barFont)
        return TypedValue.applyDimension(
            font.unit(),
            effectiveSize(context,expanded),
            context.resources.displayMetrics,
        )
    }

    fun barHeight(context: Context): Int {
        val density: Float = context.resources.displayMetrics.density
        val textDp: Int = (kotlin.math.ceil(textPx(context, false) * 1.4f / density)).toInt() + 12
        return Math.max(barHeightDp, textDp)
    }

    fun pageCellHeightPx(context: Context): Int {
        val density: Float = context.resources.displayMetrics.density
        return Math.max(
            Math.round(pageMinCellDp * density),
            (kotlin.math.ceil(textPx(context, true) * 1.4f + 8 * density)).toInt(),
        )
    }
}
