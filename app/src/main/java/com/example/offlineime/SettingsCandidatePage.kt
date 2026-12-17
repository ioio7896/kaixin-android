package com.example.offlineime

import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.HashMap

/** Candidate-strip and expanded-page controls with samples drawn like the live IME. */
internal class SettingsCandidatePage {
    private val host: SettingsActivity
    private lateinit var barPreview: FrameLayout
    private lateinit var pagePreview: FrameLayout
    private lateinit var pageSizeControls: LinearLayout
    private lateinit var pageStyleControls: LinearLayout

    constructor(host: SettingsActivity) {
        this.host = host
    }

    fun build(content: LinearLayout) {
        host.addSubheading(content, host.getString(R.string.candidate_bar_heading))
        barPreview = addPreview(content, R.string.candidate_bar_preview)
        fontSize(content, CandidateTextStyle.KEY_BAR_FONT)
        host.rows.addNumber(
            content,
            host.getString(R.string.candidate_bar_height),
            CandidateTextStyle.KEY_BAR_HEIGHT,
            CandidateTextStyle.MIN_BAR_HEIGHT_DP,
            CandidateTextStyle.MAX_BAR_HEIGHT_DP,
            CandidateTextStyle.DEFAULT_BAR_HEIGHT_DP,
            2,
            " dp",
        )
        fontControls(content, false)
        choice(
            content,
            R.string.candidate_spacing,
            CandidateTextStyle.KEY_SPACING,
            R.array.candidate_spacing_options,
            CandidateTextStyle.SPACING_VALUES,
            "standard",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.candidate_numbers),
            CandidateTextStyle.KEY_BAR_NUMBERS,
            false,
        )
        host.addSubheading(content, host.getString(R.string.candidate_page_heading))
        pagePreview = addPreview(content, R.string.candidate_page_preview)
        host.rows.addSwitch(
            content,
            host.getString(R.string.candidate_page_size_follow),
            CandidateTextStyle.KEY_PAGE_FOLLOW,
            true,
        )
        pageSizeControls = addConditionalGroup(content)
        fontSize(pageSizeControls, CandidateTextStyle.KEY_PAGE_FONT)
        host.rows.addSwitch(
            content,
            host.getString(R.string.candidate_page_style_follow),
            host.getString(R.string.candidate_page_style_follow_summary),
            CandidateTextStyle.KEY_PAGE_STYLE_FOLLOW,
            true,
        )
        pageStyleControls = addConditionalGroup(content)
        fontControls(pageStyleControls, true)
        host.rows.addSwitch(
            content,
            host.getString(R.string.candidate_numbers),
            CandidateTextStyle.KEY_PAGE_NUMBERS,
            false,
        )
        choice(
            content,
            R.string.candidate_density,
            CandidateTextStyle.KEY_PAGE_DENSITY,
            R.array.candidate_spacing_options,
            CandidateTextStyle.DENSITY_VALUES,
            "standard",
        )
        choice(
            content,
            R.string.candidate_ellipsize,
            CandidateTextStyle.KEY_PAGE_ELLIPSIZE,
            R.array.candidate_ellipsize_options,
            CandidateTextStyle.ELLIPSIZE_VALUES,
            "end",
        )
        host.rows.addExpandableHelp(
            content,
            host.getString(R.string.candidate_font_help_title),
            host.getString(R.string.candidate_font_help_detail),
        )
        refreshPreview(null, 0)
    }

    private fun fontSize(content: LinearLayout, key: String) {
        host.rows.addNumber(
            content,
            host.getString(R.string.candidate_font_size),
            key,
            CandidateTextStyle.MIN_FONT_SP,
            CandidateTextStyle.MAX_FONT_SP,
            CandidateTextStyle.DEFAULT_FONT_SP,
            1,
            " sp",
        )
    }

    private fun fontControls(content: LinearLayout, expanded: Boolean) {
        choice(
            content,
            R.string.candidate_font_family,
            (if (expanded) CandidateTextStyle.KEY_PAGE_FAMILY else CandidateTextStyle.KEY_FAMILY),
            R.array.candidate_font_families,
            CandidateTextStyle.FAMILY_VALUES,
            "system",
        )
        choice(
            content,
            R.string.candidate_font_weight,
            (if (expanded) CandidateTextStyle.KEY_PAGE_WEIGHT else CandidateTextStyle.KEY_WEIGHT),
            R.array.candidate_font_weights,
            CandidateTextStyle.WEIGHT_VALUES,
            "400",
        )
        choice(
            content,
            R.string.candidate_first_style,
            (if (expanded) CandidateTextStyle.KEY_PAGE_FIRST_STYLE
            else CandidateTextStyle.KEY_FIRST_STYLE),
            R.array.candidate_first_styles,
            CandidateTextStyle.FIRST_VALUES,
            "accent_bold",
        )
        host.rows.addSwitch(
            content,
            host.getString(R.string.candidate_follow_font_scale),
            (if (expanded) CandidateTextStyle.KEY_PAGE_FOLLOW_SCALE
            else CandidateTextStyle.KEY_FOLLOW_SCALE),
            true,
        )
    }

    private fun choice(
        content: LinearLayout,
        label: Int,
        key: String,
        labels: Int,
        values: Array<String>,
        fallback: String,
    ) {
        host.rows.addChoice(
            content,
            host.getString(label),
            key,
            host.resources.getStringArray(labels),
            values,
            fallback,
        )
    }

    private fun addPreview(content: LinearLayout, label: Int): FrameLayout {
        val preview = FrameLayout(host)
        preview.setContentDescription(host.getString(label))
        preview.setImportantForAccessibility(FrameLayout.IMPORTANT_FOR_ACCESSIBILITY_YES)
        val params = LinearLayout.LayoutParams(-1, -2)
        params.setMargins(
            host.dp(SettingsUi.CARD_INSET),
            host.dp(8),
            host.dp(SettingsUi.CARD_INSET),
            host.dp(8),
        )
        content.addView(preview, params)
        return preview
    }

    private fun addConditionalGroup(content: LinearLayout): LinearLayout {
        val group = LinearLayout(host)
        group.setOrientation(LinearLayout.VERTICAL)
        content.addView(group, LinearLayout.LayoutParams(-1, -2))
        return group
    }

    fun refreshPreview(key: String?, value: Int) {
        if (key != null && !CandidateTextStyle.affects(key)) return
        val values: MutableMap<String, Any> = HashMap(host.preferences().getAll())
        if (key != null) values.put(key, value)
        pageSizeControls.setVisibility(
            (if (SettingsRepository.bool(values, CandidateTextStyle.KEY_PAGE_FOLLOW, true))
                LinearLayout.GONE
            else LinearLayout.VISIBLE)
        )
        pageStyleControls.setVisibility(
            (if (SettingsRepository.bool(values, CandidateTextStyle.KEY_PAGE_STYLE_FOLLOW, true))
                LinearLayout.GONE
            else LinearLayout.VISIBLE)
        )
        val style: CandidateTextStyle = CandidateTextStyle.fromValues(values)
        val theme: KeyboardTheme = KeyboardTheme.from(host, false)
        val samples: List<String> =
            host.resources.getStringArray(R.array.candidate_preview_words).asList()
        val strip = HorizontalScrollView(host)
        strip.setFillViewport(true)
        strip.setHorizontalScrollBarEnabled(false)
        val row = LinearLayout(host)
        val barHeight: Int = host.dp(style.barHeight(host))
        for (i in 0 until samples.size - 1) {
            val cell = TextView(host)
            CandidateHeaderView.applyCandidateStyle(
                cell,
                samples[i],
                i == 0,
                theme,
                style,
                (if (style.barNumbers) i + 1 else 0),
                false,
            )
            row.addView(cell, LinearLayout.LayoutParams(-2, barHeight))
        }
        strip.addView(row, FrameLayout.LayoutParams(-2, barHeight))
        updatePreview(barPreview, strip, theme.background)
        val grid: RecycledCandidateLayout =
            CandidatePanel.createGrid(
                host,
                samples,
                style,
                { cell, position ->
                    CandidateHeaderView.applyCandidateStyle(
                        cell,
                        samples[position],
                        position == 0,
                        theme,
                        style,
                        (if (style.pageNumbers) position + 1 else 0),
                        true,
                    )
                },
            )
        updatePreview(pagePreview, grid, theme.background)
    }

    private fun updatePreview(preview: FrameLayout, sample: android.view.View, background: Int) {
        preview.setBackground(host.roundRect(background, SettingsUi.CONTROL_RADIUS))
        preview.setClipToOutline(true)
        preview.removeAllViews()
        sample.setImportantForAccessibility(
            FrameLayout.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        )
        preview.addView(sample, FrameLayout.LayoutParams(-1, -2))
    }
}
