package com.example.offlineime;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Builds the "外观反馈" settings section and manages live skin/candidate previews. */
final class SettingsAppearancePage {
    private final SettingsActivity host;
    private LinearLayout skinRow;
    private TextView skinChoice;
    private LinearLayout letterColorRow, functionColorRow;
    private View letterColorSwatch, functionColorSwatch;
    private TextView letterColorValue, functionColorValue;
    private TextView customBgValue;
    private View customBgExtrasGroup;
    private KeyboardSkinPreview skinPreview;
    private KeyboardSkinPreview sizingPreview;
    private Runnable repaintKeyStyle;

    SettingsAppearancePage(SettingsActivity host) {
        this.host = host;
    }

    void build(LinearLayout content) {
        SharedPreferences preferences = host.preferences();
        addSkinControls(content);
        host.addSubheading(content, host.getString(R.string.settings_appearance_keyboard_style));
        host.rows.addSegmentedChoice(content, host.getString(R.string.settings_pref_appearance_mode), "appearance_mode",
                host.getResources().getStringArray(R.array.settings_pref_appearance_mode_options),
                new String[]{"system", "light", "dark"},
                () -> KeyboardTheme.appearanceMode(preferences));
        repaintKeyStyle = host.rows.addSegmentedChoice(content, host.getString(R.string.settings_pref_key_style), KeyboardTheme.PREF_KEY_STYLE,
                host.getResources().getStringArray(R.array.settings_pref_key_style_options),
                new String[]{KeyboardTheme.STYLE_SCULPTED, KeyboardTheme.STYLE_SOFT_FLAT, KeyboardTheme.STYLE_BORDERLESS},
                () -> KeyboardTheme.keyStyle(preferences, KeyboardTheme.selectedSkin(preferences)));
        addKeyZoneColorControls(content);
        addCustomBackgroundControls(content);
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_high_contrast), "high_contrast", false);
        host.rows.addChoice(content, host.getString(R.string.settings_pref_one_hand_side), "one_hand_side",
                host.getResources().getStringArray(R.array.settings_pref_one_hand_side_options),
                new String[]{"off", "left", "right"}, KeyboardPlacement.side(preferences));
        host.rows.addNumber(content, host.getString(R.string.settings_pref_one_hand_width), "one_hand_width", 70, 90, 80, 10, "%");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_split_keyboard), "split_keyboard", false);
        host.rows.addNumber(content, host.getString(R.string.settings_pref_split_gap), "split_gap", 1, 4, 2, 1, " 级");
        host.rows.addChoice(content, host.getString(R.string.settings_pref_split_center_panel), "split_center_panel",
                host.getResources().getStringArray(R.array.settings_pref_split_center_panel_options),
                new String[]{"empty", "numpad", "edit"}, "empty");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_tablet_pc_layout), "tablet_pc_layout", true);
        host.rows.addChoice(content, host.getString(R.string.settings_pref_tablet_width_mode), "tablet_width_mode",
                host.getResources().getStringArray(R.array.settings_pref_tablet_width_mode_options),
                new String[]{"compact", "standard", "full"}, "standard");
        host.rows.addNumber(content, host.getString(R.string.settings_pref_tablet_edge_margin), "tablet_edge_margin", 0, 32, 0, 4, " dp");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_floating), "floating", false);
        host.rows.addNumber(content, host.getString(R.string.settings_pref_floating_width), "floating_width", 280,
                Math.max(280, host.getResources().getConfiguration().screenWidthDp), 340, 10, " dp");
        host.rows.addNumber(content, host.getString(R.string.settings_pref_floating_height), "floating_height", 200, 560, 300, 10, " dp");
        host.addSubheading(content, host.getString(R.string.settings_appearance_sizing));
        addSizingControls(content);
        host.addSubheading(content, host.getString(R.string.settings_appearance_feedback));
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_key_preview),
                host.getString(R.string.settings_pref_key_preview_detail), "key_preview", true);
        host.rows.addChoice(content, host.getString(R.string.settings_pref_haptic_strength), "haptic_strength",
                host.getResources().getStringArray(R.array.settings_pref_haptic_strength_options),
                new String[]{"off", "light", "standard", "strong"}, "standard");
        host.rows.addChoice(content, host.getString(R.string.settings_pref_sound_volume), "sound_volume",
                host.getResources().getStringArray(R.array.settings_pref_sound_volume_options),
                new String[]{"off", "low", "medium", "high"}, "off");
        refreshPreview(null, 0);
    }

    void refreshPreview(String key, int value) {
        if (skinPreview == null) return;
        SharedPreferences preferences = host.preferences();
        KeyboardTheme.Skin selected = KeyboardTheme.selectedSkin(preferences);
        skinChoice.setText(host.getString(R.string.setting_choice_value, selected.label));
        skinRow.setContentDescription(host.getString(R.string.settings_label_value,
                host.getString(R.string.settings_appearance_skin), selected.label));
        if (repaintKeyStyle != null) repaintKeyStyle.run();
        updateKeyZoneColorUi();
        updateCustomBackgroundUi();
        skinPreview.refresh(key, value);
        if (sizingPreview != null) sizingPreview.refresh(key, value);
    }

    private void addSkinControls(LinearLayout parent) {
        UiTokens.Palette palette = host.palette();
        skinRow = new LinearLayout(host);
        skinRow.setGravity(Gravity.CENTER_VERTICAL);
        skinRow.setPadding(host.dp(SettingsUi.CARD_INSET), 0, host.dp(SettingsUi.CARD_INSET), 0);
        skinRow.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        skinRow.setTag("setting-choice");
        TextView label = host.text(host.getString(R.string.settings_appearance_skin), 15, palette.textPrimary);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        skinRow.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        skinChoice = host.text("", 14, palette.accent);
        skinChoice.setGravity(Gravity.CENTER);
        skinChoice.setSingleLine(true);
        skinChoice.setEllipsize(android.text.TextUtils.TruncateAt.END);
        skinChoice.setMaxWidth(host.dp(164));
        skinChoice.setMinimumHeight(host.dp(34));
        skinChoice.setPadding(host.dp(12), host.dp(6), host.dp(10), host.dp(6));
        host.bindPalette(skinChoice, () -> {
            boolean ios = SettingsSkin.isIos(host);
            boolean dark = UiTokens.isDark(host);
            UiTokens.Palette p = host.palette();
            skinChoice.setTextColor(ios ? p.textSecondary : p.accent);
            skinChoice.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            skinChoice.setBackground(SettingsUi.capsule(host, ios ? p.surfaceMuted : p.accentSoft,
                    ios ? p.divider : KeyboardTheme.withAlpha(p.accent, dark ? 0x3a : 0x22), 0.75f));
        });
        skinChoice.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        skinRow.addView(skinChoice, new LinearLayout.LayoutParams(-2, -2));
        skinRow.setOnClickListener(v -> showSkinPicker());
        skinRow.setFocusable(true);
        host.bindPalette(skinRow, () -> skinRow.setBackground(host.pressableRoundRect(
                Color.TRANSPARENT, host.palette().accentSoft, SettingsUi.CONTROL_RADIUS)));
        parent.addView(skinRow, new LinearLayout.LayoutParams(-1, -2));
        skinPreview = new KeyboardSkinPreview(host);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, host.dp(136));
        previewParams.setMargins(host.dp(SettingsUi.CARD_INSET), 0, host.dp(SettingsUi.CARD_INSET), 0);
        parent.addView(skinPreview, previewParams);
        TextView note = host.text(host.getString(R.string.settings_appearance_skin_summary), 13, palette.textSecondary);
        note.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10),
                host.dp(SettingsUi.CARD_INSET), host.dp(14));
        parent.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addCustomBackgroundControls(LinearLayout parent) {
        UiTokens.Palette palette = host.palette();
        LinearLayout pickRow = new LinearLayout(host);
        pickRow.setTag("setting-choice");
        pickRow.setGravity(Gravity.CENTER_VERTICAL);
        pickRow.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(10));
        pickRow.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        LinearLayout labels = new LinearLayout(host);
        labels.setTag("setting-choice");
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(host.text(host.getString(R.string.settings_pref_custom_bg), UiTokens.BODY_SP, palette.textPrimary),
                new LinearLayout.LayoutParams(-1, -2));
        TextView detail = host.text(host.getString(R.string.settings_pref_custom_bg_summary), UiTokens.CAPTION_SP, palette.textSecondary);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-1, -2);
        detailLp.topMargin = host.dp(3);
        labels.addView(detail, detailLp);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, -2, 1);
        labelsLp.rightMargin = host.dp(10);
        pickRow.addView(labels, labelsLp);

        customBgValue = host.text("", 14, palette.accent);
        customBgValue.setGravity(Gravity.CENTER);
        customBgValue.setSingleLine(true);
        customBgValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        customBgValue.setMinimumHeight(host.dp(34));
        customBgValue.setPadding(host.dp(12), host.dp(6), host.dp(10), host.dp(6));
        boolean ios = SettingsSkin.isIos(host);
        boolean dark = UiTokens.isDark(host);
        customBgValue.setTextColor(ios ? palette.textSecondary : palette.accent);
        customBgValue.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        customBgValue.setBackground(SettingsUi.capsule(host, ios ? palette.surfaceMuted : palette.accentSoft,
                ios ? palette.divider : KeyboardTheme.withAlpha(palette.accent, dark ? 0x3a : 0x22), 0.75f));
        customBgValue.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        pickRow.addView(customBgValue, new LinearLayout.LayoutParams(-2, -2));
        pickRow.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.surfaceMuted, SettingsUi.CONTROL_RADIUS));
        pickRow.setFocusable(true);
        pickRow.setOnClickListener(v -> host.launchCustomBackgroundPicker());
        parent.addView(pickRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout extras = new LinearLayout(host);
        extras.setOrientation(LinearLayout.VERTICAL);
        addGroupDivider(extras, palette.divider);
        host.rows.addNumber(extras, host.getString(R.string.settings_pref_custom_bg_dim),
                KeyboardBackgroundStore.PREF_DIM, 20, 85, KeyboardBackgroundStore.DEFAULT_DIM, 5, "%");
        addGroupDivider(extras, palette.divider);

        LinearLayout clearRow = new LinearLayout(host);
        clearRow.setTag("setting-choice");
        clearRow.setGravity(Gravity.CENTER_VERTICAL);
        clearRow.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(10));
        clearRow.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        TextView clearText = host.text(host.getString(R.string.settings_pref_custom_bg_clear), UiTokens.BODY_SP, palette.danger);
        clearRow.addView(clearText, new LinearLayout.LayoutParams(-1, -2));
        clearRow.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.dangerSoft, SettingsUi.CONTROL_RADIUS));
        clearRow.setFocusable(true);
        clearRow.setOnClickListener(v -> {
            KeyboardBackgroundStore.clear(host);
            Toast.makeText(host, R.string.settings_pref_custom_bg_cleared, Toast.LENGTH_SHORT).show();
            refreshPreview(null, 0);
        });
        extras.addView(clearRow, new LinearLayout.LayoutParams(-1, -2));
        customBgExtrasGroup = extras;
        parent.addView(extras, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addGroupDivider(LinearLayout parent, int color) {
        View divider = new View(host);
        divider.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, host.dp(1)));
        lp.setMargins(host.dp(SettingsUi.CARD_INSET), 0, host.dp(SettingsUi.CARD_INSET), 0);
        parent.addView(divider, lp);
    }

    private void updateCustomBackgroundUi() {
        if (customBgValue == null) return;
        boolean active = KeyboardBackgroundStore.isActive(host);
        int status = !active ? R.string.settings_pref_custom_bg_choose
                : host.preferences().getBoolean("high_contrast", false) ? R.string.settings_pref_custom_bg_paused
                : R.string.settings_pref_custom_bg_active;
        String message = host.getString(status);
        customBgValue.setText(host.getString(R.string.setting_choice_value, message));
        ((View) customBgValue.getParent()).setContentDescription(host.getString(R.string.settings_label_value,
                host.getString(R.string.settings_pref_custom_bg), message));
        if (customBgExtrasGroup != null) customBgExtrasGroup.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private void addKeyZoneColorControls(LinearLayout parent) {
        addKeyZoneColorRow(parent, host.getString(R.string.settings_pref_letter_color),
                KeyboardTheme.PREF_LETTER_COLOR, true);
        addKeyZoneColorRow(parent, host.getString(R.string.settings_pref_function_color),
                KeyboardTheme.PREF_FUNCTION_COLOR, false);
    }

    private void addKeyZoneColorRow(LinearLayout parent, String titleText, String prefKey, boolean letterZone) {
        UiTokens.Palette palette = host.palette();
        boolean ios = SettingsSkin.isIos(host);
        boolean dark = UiTokens.isDark(host);
        LinearLayout row = new LinearLayout(host);
        row.setTag("setting-choice");
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(8), host.dp(SettingsUi.CARD_INSET), host.dp(8));
        row.setMinimumHeight(host.dp(ios ? 52 : SettingsUi.ROW_MIN_HEIGHT));
        row.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.surfaceMuted, SettingsUi.CONTROL_RADIUS));
        row.setFocusable(true);

        TextView label = host.text(titleText, UiTokens.BODY_SP, palette.textPrimary);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout chip = new LinearLayout(host);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(host.dp(34));
        chip.setPadding(host.dp(10), host.dp(5), host.dp(10), host.dp(5));
        chip.setBackground(SettingsUi.capsule(host, ios ? palette.surfaceMuted : palette.accentSoft,
                ios ? palette.divider : KeyboardTheme.withAlpha(palette.accent, dark ? 0x3a : 0x22), 0.75f));
        chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        View swatch = new View(host);
        LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(host.dp(14), host.dp(14));
        swatchParams.setMarginEnd(host.dp(7));
        chip.addView(swatch, swatchParams);

        TextView value = host.text("", 14, ios ? palette.textSecondary : palette.accent);
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        chip.addView(value, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-2, -2);
        chipParams.setMarginStart(host.dp(8));
        row.addView(chip, chipParams);

        row.setOnClickListener(v -> showKeyZoneColorPicker(row, titleText, prefKey, letterZone));
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));

        if (letterZone) {
            letterColorRow = row;
            letterColorSwatch = swatch;
            letterColorValue = value;
        } else {
            functionColorRow = row;
            functionColorSwatch = swatch;
            functionColorValue = value;
        }
    }

    private void updateKeyZoneColorUi() {
        if (letterColorValue == null || functionColorValue == null) return;
        SharedPreferences preferences = host.preferences();
        KeyboardTheme activeTheme = KeyboardTheme.from(host, false);
        updateKeyZoneColorRow(letterColorRow, letterColorSwatch, letterColorValue,
                host.getString(R.string.settings_pref_letter_color),
                KeyboardTheme.selectedKeyColor(preferences, KeyboardTheme.PREF_LETTER_COLOR),
                activeTheme.key);
        updateKeyZoneColorRow(functionColorRow, functionColorSwatch, functionColorValue,
                host.getString(R.string.settings_pref_function_color),
                KeyboardTheme.selectedKeyColor(preferences, KeyboardTheme.PREF_FUNCTION_COLOR),
                activeTheme.function);
    }

    private void updateKeyZoneColorRow(LinearLayout row, View swatch, TextView value,
                                       String label, KeyboardTheme.KeyColorOption option, int effectiveColor) {
        UiTokens.Palette palette = host.palette();
        swatch.setBackground(SettingsUi.capsule(host, effectiveColor, palette.divider, 0.85f));
        value.setText(host.getString(R.string.setting_choice_value, option.label));
        row.setContentDescription(host.getString(R.string.settings_label_value, label, option.label));
    }

    private void showKeyZoneColorPicker(View anchor, String title, String prefKey, boolean letterZone) {
        SharedPreferences preferences = host.preferences();
        UiTokens.Palette palette = host.palette();
        boolean dark = KeyboardTheme.resolveDark(host);
        KeyboardTheme skinDefaults = KeyboardTheme.forSkinPreview(host,
                KeyboardTheme.selectedSkin(preferences), dark, null);
        String selectedId = KeyboardTheme.selectedKeyColor(preferences, prefKey).id;

        RoundedCardPopup menu = RoundedCardPopup.settings(host, title).width(340);
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int start = 0; start < KeyboardTheme.KEY_COLOR_OPTIONS.size(); start += 2) {
            LinearLayout row = new LinearLayout(host);
            row.setBaselineAligned(false);
            for (int col = 0; col < 2; col++) {
                int index = start + col;
                LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(0, -2, 1);
                cellParams.setMargins(host.dp(4), host.dp(4), host.dp(4), host.dp(4));
                if (index >= KeyboardTheme.KEY_COLOR_OPTIONS.size()) {
                    row.addView(new View(host), cellParams);
                    continue;
                }
                KeyboardTheme.KeyColorOption option = KeyboardTheme.KEY_COLOR_OPTIONS.get(index);
                boolean checked = option.id.equals(selectedId);
                int swatchColor = KeyboardTheme.KEY_COLOR_SKIN.equals(option.id)
                        ? (letterZone ? skinDefaults.key : skinDefaults.function)
                        : option.color(dark);

                LinearLayout pill = new LinearLayout(host);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                pill.setMinimumHeight(host.dp(UiTokens.MIN_TOUCH));
                pill.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(8));
                int fill = checked ? palette.accentSoft : palette.surfaceMuted;
                int stroke = checked ? palette.accent : palette.divider;
                pill.setBackground(SettingsUi.pressableCapsule(host, fill,
                        KeyboardTheme.withAlpha(palette.accent, dark ? 0x34 : 0x20),
                        stroke, checked ? 1.5f : 0.75f));

                View dot = new View(host);
                dot.setBackground(SettingsUi.capsule(host, swatchColor, palette.divider, 0.9f));
                LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(host.dp(20), host.dp(20));
                dotParams.setMarginEnd(host.dp(10));
                pill.addView(dot, dotParams);

                TextView name = host.text(option.label + (checked ? " ✓" : ""), 14,
                        checked ? palette.accent : palette.textPrimary);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setTypeface(android.graphics.Typeface.create(
                        checked ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
                name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                pill.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

                pill.setSelected(checked);
                pill.setFocusable(true);
                pill.setContentDescription(option.label + (checked ? "，已选择" : "，点击使用"));
                pill.setOnClickListener(v -> {
                    preferences.edit().putString(prefKey, option.id).apply();
                    menu.dismiss();
                });
                row.addView(pill, cellParams);
            }
            grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        menu.content(grid);
        host.showChoicePopup(anchor, menu);
    }

    private void showSkinPicker() {
        SharedPreferences preferences = host.preferences();
        UiTokens.Palette palette = host.palette();
        RoundedCardPopup menu = RoundedCardPopup.settings(host, host.getString(R.string.settings_appearance_skin)).width(360);
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        String selected = KeyboardTheme.selectedSkin(preferences).id;
        boolean dark = KeyboardTheme.resolveDark(host);
        for (int start = 0; start < KeyboardTheme.SKINS.size(); start += 2) {
            LinearLayout row = new LinearLayout(host);
            row.setBaselineAligned(false);
            for (int column = 0; column < 2; column++) {
                int index = start + column;
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, -2, 1);
                tileParams.setMargins(host.dp(3), host.dp(3), host.dp(3), host.dp(3));
                if (index >= KeyboardTheme.SKINS.size()) {
                    row.addView(new View(host), tileParams);
                    continue;
                }
                KeyboardTheme.Skin skin = KeyboardTheme.SKINS.get(index);
                boolean checked = skin.id.equals(selected);
                LinearLayout tile = new LinearLayout(host);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding(host.dp(4), host.dp(4), host.dp(4), host.dp(4));
                GradientDrawable border = host.roundRect(palette.surfaceMuted, UiTokens.RADIUS_CONTROL);
                border.setStroke(host.dp(checked ? 2 : 1), checked ? palette.accent : palette.divider);
                tile.setBackground(border);
                String previewStyle = !checked && skin.preferredStyle != null
                        ? skin.preferredStyle : KeyboardTheme.keyStyle(preferences, skin);
                KeyboardSkinPreview preview = new KeyboardSkinPreview(host,
                        KeyboardTheme.forSkinPreview(host, skin, dark, previewStyle));
                preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                tile.addView(preview, new LinearLayout.LayoutParams(-1, host.dp(88)));
                TextView name = host.text(skin.label + (checked ? "  ✓" : ""), 13,
                        checked ? palette.accent : palette.textPrimary);
                name.setGravity(Gravity.CENTER);
                name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                name.setPadding(0, host.dp(4), 0, skin.subtitle.isEmpty() ? host.dp(4) : 0);
                tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
                if (!skin.subtitle.isEmpty()) {
                    TextView sub = host.text(skin.subtitle, 10, palette.textSecondary);
                    sub.setGravity(Gravity.CENTER);
                    sub.setSingleLine(true);
                    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    sub.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    sub.setPadding(0, host.dp(1), 0, host.dp(3));
                    tile.addView(sub, new LinearLayout.LayoutParams(-1, -2));
                }
                tile.setSelected(checked);
                tile.setFocusable(true);
                tile.setMinimumHeight(host.dp(UiTokens.MIN_TOUCH));
                tile.setContentDescription(skin.label
                        + (skin.subtitle.isEmpty() ? "" : "，" + skin.subtitle)
                        + (checked ? "，已选择" : "，点击使用"));
                tile.setOnClickListener(v -> {
                    if (!checked) {
                        SharedPreferences.Editor editor = preferences.edit().putString(KeyboardTheme.PREF_SKIN, skin.id);
                        if (skin.preferredStyle != null) editor.remove(KeyboardTheme.PREF_KEY_STYLE);
                        editor.apply();
                    }
                    menu.dismiss();
                });
                row.addView(tile, tileParams);
            }
            grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        menu.content(grid);
        host.showChoicePopup(skinRow, menu);
    }

    private void addSizingControls(LinearLayout parent) {
        sizingPreview = new KeyboardSkinPreview(host);
        sizingPreview.setPreviewsHeight(true);
        LinearLayout.LayoutParams preview = new LinearLayout.LayoutParams(-1, -2);
        preview.setMargins(host.dp(SettingsUi.CARD_INSET), host.dp(8), host.dp(SettingsUi.CARD_INSET), host.dp(8));
        parent.addView(sizingPreview, preview);
        boolean tablet = host.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_height_landscape), "key_height_landscape", 180, 360, tablet ? 300 : 220, 10, " dp");
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_height), "key_height", KeyboardSizing.MIN_HEIGHT,
                KeyboardSizing.MAX_HEIGHT, tablet ? 320 : KeyboardSizing.DEFAULT_HEIGHT, 10, " dp");
        host.rows.addExpandableHelp(parent, host.getString(R.string.settings_help_keyboard_height),
                host.getString(R.string.settings_help_keyboard_height_detail));
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_font), "key_font", 14, 24, 20, 2, " sp");
        host.rows.addSegmentedChoice(parent, host.getString(R.string.settings_pref_key_weight), "key_weight",
                host.getResources().getStringArray(R.array.settings_pref_key_weight_options),
                new String[]{"400", "500", "600"}, String.valueOf(KeyboardTheme.DEFAULT_KEY_WEIGHT));
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_radius), "key_radius", 0, 16, KeyboardTheme.DEFAULT_RADIUS, 2, " dp");
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_gap), "key_gap", 0, 3, KeyboardTheme.DEFAULT_GAP, 1, " dp");
    }
}
