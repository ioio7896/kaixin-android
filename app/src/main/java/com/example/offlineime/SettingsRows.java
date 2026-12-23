package com.example.offlineime;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Arrays;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Shared interactive controls for the settings pages. */
final class SettingsRows {
    private final SettingsActivity host;
    private final SharedPreferences preferences;
    private final UiTokens.Palette palette;
    private final boolean ios;

    SettingsRows(SettingsActivity host) {
        this.host = host;
        preferences = host.preferences();
        palette = host.palette();
        ios = SettingsSkin.isIos(host);
    }

    void addSwitch(LinearLayout parent, String label, String key, boolean def) {
        addSwitch(parent, label, null, key, def);
    }

    void addSwitch(LinearLayout parent, String label, String summary, String key, boolean def) {
        addSwitch(parent, label, summary, key, def, 0);
    }

    void addSwitch(LinearLayout parent, String label, String summary, String key, boolean def,
                   int enablePrompt) {
        LinearLayout row = new LinearLayout(host);
        row.setTag("setting-choice");
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(10));
        row.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        if(summary!=null&&!summary.isEmpty())row.setMinimumHeight(host.dp(72));
        LinearLayout labels = new LinearLayout(host);
        labels.setTag("setting-choice");
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = host.text(label, UiTokens.BODY_SP, palette.textPrimary);
        labels.addView(title, new LinearLayout.LayoutParams(-1, -2));
        if (summary != null && !summary.isEmpty()) {
            TextView detail = host.text(summary, UiTokens.CAPTION_SP, palette.textSecondary);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
            detailParams.topMargin = host.dp(3);
            labels.addView(detail, detailParams);
        }
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelsParams.rightMargin = host.dp(12);
        row.addView(labels, labelsParams);
        Switch control = new Switch(host);
        control.setChecked(preferences.getBoolean(key, def));
        host.refreshWithRows(()->control.setChecked(preferences.getBoolean(key,def)));
        control.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        control.setClickable(false);
        control.setFocusable(false);
        control.setOnCheckedChangeListener((button, checked) ->
                control.setChecked(preferences.getBoolean(key, def)));
        SettingsUi.styleCapsuleSwitch(control, host, palette);
        row.addView(control, new LinearLayout.LayoutParams(-2, -2));
        row.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.surfaceMuted, SettingsUi.CONTROL_RADIUS));
        row.setContentDescription(summary == null ? label
                : host.getString(R.string.settings_label_summary, label, summary));
        row.setOnClickListener(v -> {
            boolean checked = !control.isChecked();
            Runnable apply = () -> {
                preferences.edit().putBoolean(key, checked).apply();
                control.setChecked(checked);
                row.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            };
            if ("clipboard_enabled".equals(key) && !checked) {
                RoundedCardPopup.showDialog(new AlertDialog.Builder(host)
                        .setTitle("关闭剪贴板历史")
                        .setMessage("是否保留已保存的记录？清除将包括固定内容，不能撤销。")
                        .setPositiveButton("关闭并保留",(d,w)->apply.run())
                        .setNeutralButton("关闭并清除",(d,w)->{
                            apply.run();
                            PersonalDataIO.EXECUTOR.execute(()->{
                                try {
                                    ClipboardHistoryStore.clearFromSettings(host);
                                    preferences.edit().putLong("clipboard_reset",System.currentTimeMillis()).apply();
                                } catch (RuntimeException error) {
                                    PersonalDataIO.MAIN.post(()->android.widget.Toast.makeText(host,"历史清除失败，请重试",android.widget.Toast.LENGTH_SHORT).show());
                                }
                            });
                        }).setNegativeButton("取消",null).create());
            } else if (checked && enablePrompt != 0) {
                RoundedCardPopup.showDialog(new AlertDialog.Builder(host)
                        .setTitle(label)
                        .setMessage(enablePrompt)
                        .setNegativeButton(R.string.optional_feature_not_now, null)
                        .setPositiveButton(R.string.optional_feature_enable, (dialog, which) -> apply.run())
                        .create());
            } else {
                apply.run();
            }
        });
        row.setFocusable(true);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(view, node);
                node.setClassName(Switch.class.getName());
                node.setCheckable(true);
                node.setChecked(control.isChecked());
            }
        });
        host.bindSetting(row, label,key,def);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    void addNumber(LinearLayout parent, String label, String key, int min, int max,
                   int fallback, int step, String unit) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setTag("setting-choice");
        row.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(6));

        LinearLayout heading = new LinearLayout(host);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = host.text(label, UiTokens.BODY_SP, palette.textPrimary);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = host.text("", UiTokens.CAPTION_SP, ios ? palette.textSecondary : palette.accent);
        value.setPaddingRelative(host.dp(8), 0, 0, 0);
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heading.addView(value, new LinearLayout.LayoutParams(-2, -2));
        row.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout adjustment = new LinearLayout(host);
        adjustment.setGravity(Gravity.CENTER_VERTICAL);
        TextView minus = stepButton("−", host.getString(R.string.settings_decrease, label));
        TextView plus = stepButton("+", host.getString(R.string.settings_increase, label));
        int touch = host.dp(UiTokens.MIN_TOUCH);
        SeekBar slider = new SeekBar(host);
        int[] current = {clamp(SettingsRepository.integer(preferences, key, fallback), min, max)};
        slider.setMax(max);
        slider.setMin(min);
        slider.setProgress(current[0]);
        slider.setKeyProgressIncrement(step);
        SettingsUi.styleSlider(slider, host, palette, ios);
        adjustment.addView(minus, new LinearLayout.LayoutParams(touch, touch));
        adjustment.addView(slider, new LinearLayout.LayoutParams(0, touch, 1));
        adjustment.addView(plus, new LinearLayout.LayoutParams(touch, touch));
        row.addView(adjustment, new LinearLayout.LayoutParams(-1, -2));
        host.bindSetting(row, label,key,fallback);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));

        IntConsumer display = number -> {
            current[0] = number;
            String formatted = host.getString(R.string.setting_numeric_value, number, unit);
            value.setText(formatted);
            slider.setContentDescription(host.getString(R.string.settings_label_value, label, formatted));
            minus.setEnabled(number > min);
            plus.setEnabled(number < max);
            minus.setAlpha(minus.isEnabled() ? 1f : 0.42f);
            plus.setAlpha(plus.isEnabled() ? 1f : 0.42f);
        };
        IntConsumer update = number -> {
            display.accept(number);
            host.previewNumber(key, number);
        };
        IntConsumer save = number -> {
            if (SettingsRepository.integer(preferences, key, fallback) != number)
                preferences.edit().putInt(key, number).apply();
        };
        IntConsumer stepTo = number -> {
            slider.setProgress(clamp(number, min, max));
            update.accept(slider.getProgress());
            save.accept(current[0]);
        };
        minus.setOnClickListener(v -> stepTo.accept(current[0] - step));
        plus.setOnClickListener(v -> stepTo.accept(current[0] + step));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;

            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }

            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int number = dragging && progress != max
                        ? clamp(min + Math.round((progress - min) / (float) step) * step, min, max)
                        : progress;
                if (current[0] == number) return;
                update.accept(number);
                if (!dragging) save.accept(number);
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                bar.setProgress(current[0]);
                save.accept(current[0]);
            }
        });
        display.accept(current[0]);
    }

    private TextView stepButton(String symbol, String description) {
        TextView button = host.text(symbol, UiTokens.TITLE_SP, palette.accent);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setContentDescription(description);
        int fill = ios ? palette.surfaceMuted : palette.accentSoft;
        int stroke = ios ? palette.divider
                : KeyboardTheme.withAlpha(palette.accent, UiTokens.isDark(host) ? 0x42 : 0x26);
        int ripple = KeyboardTheme.withAlpha(palette.accent, UiTokens.isDark(host) ? 0x38 : 0x22);
        button.setBackground(SettingsUi.insetCapsule(host, fill, ripple, stroke, 0.75f, 7, 7));
        button.setFocusable(true);
        return button;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    Runnable addSegmentedChoice(LinearLayout parent, String label, String key,
                                String[] labels, String[] values, String fallback) {
        return segments(parent, label, key, labels, values, () -> choice(key, fallback),fallback);
    }

    Runnable addSegmentedChoice(LinearLayout parent, String label, String key,
                                String[] labels, String[] values, Supplier<String> selection) {
        return segments(parent,label,key,labels,values,selection,values[0]);
    }

    private Runnable segments(LinearLayout parent,String label,String key,String[] labels,String[] values,
                              Supplier<String> selection,String fallback) {
        LinearLayout control = new LinearLayout(host);
        control.setOrientation(LinearLayout.VERTICAL);
        control.setTag("setting-choice");
        control.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(12),
                host.dp(SettingsUi.CARD_INSET), host.dp(12));
        TextView title = host.text(label, UiTokens.BODY_SP, palette.textPrimary);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = host.dp(10);
        control.addView(title, titleParams);
        LinearLayout segments = new LinearLayout(host);
        segments.setPadding(host.dp(3), host.dp(3), host.dp(3), host.dp(3));
        TextView[] options = new TextView[labels.length];
        Runnable repaint = () -> {
            title.setTextColor(palette.textPrimary);
            if (labels.length <= 4) segments.setBackground(SettingsUi.capsule(host, palette.surfaceMuted, palette.divider, 0.75f));
            String selected = selection.get();
            boolean dark = UiTokens.isDark(host);
            for (int i = 0; i < options.length; i++) {
                boolean active = values[i].equals(selected);
                options[i].setSelected(active);
                int selectedFill = ios ? palette.surface : palette.accent;
                options[i].setTextColor(active && !ios
                        ? SettingsUi.contrastingInk(selectedFill)
                        : active ? palette.textPrimary : palette.textSecondary);
                options[i].setTypeface(android.graphics.Typeface.create(
                        active ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
                if (active) {
                    int activeStroke = ios ? palette.divider : Color.TRANSPARENT;
                    options[i].setBackground(SettingsUi.capsule(host, selectedFill, activeStroke, ios ? 0.6f : 0f));
                } else {
                    int ripple = KeyboardTheme.withAlpha(palette.accent, dark ? 0x24 : 0x16);
                    options[i].setBackground(SettingsUi.pressableCapsule(
                            host, Color.TRANSPARENT, ripple, Color.TRANSPARENT, 0f));
                }
                options[i].setElevation(active && ios ? host.dp(1) : 0);
                options[i].setContentDescription(host.getString(R.string.settings_label_summary, label, labels[i]));
            }
        };
        segments.setBaselineAligned(false);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView option = host.text(labels[i], UiTokens.CAPTION_SP, palette.textPrimary);
            option.setGravity(Gravity.CENTER);
            option.setSingleLine(true);
            option.setEllipsize(android.text.TextUtils.TruncateAt.END);
            option.setPadding(host.dp(8), host.dp(4), host.dp(8), host.dp(4));
            option.setMinHeight(host.dp(42));
            option.setOnClickListener(v -> {
                preferences.edit().putString(key, values[index]).apply();
                repaint.run();
            });
            options[i] = option;
            if (labels.length <= 4) {
                segments.addView(option, new LinearLayout.LayoutParams(0, -1, 1));
            } else {
                segments.setOrientation(LinearLayout.VERTICAL);
                if (i % 3 == 0) segments.addView(new LinearLayout(host), new LinearLayout.LayoutParams(-1, -2));
                LinearLayout row = (LinearLayout) segments.getChildAt(i / 3);
                row.addView(option, new LinearLayout.LayoutParams(0, -2, 1));
            }
        }
        host.bindPalette(control, repaint);
        host.refreshWithRows(repaint);
        control.addView(segments, new LinearLayout.LayoutParams(-1, -2));
        host.bindSetting(control,label,key,fallback);
        parent.addView(control, new LinearLayout.LayoutParams(-1, -2));
        return repaint;
    }

    void addExpandableHelp(LinearLayout parent, String summary, String detail) {
        LinearLayout help = new LinearLayout(host);
        help.setOrientation(LinearLayout.VERTICAL);
        help.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(2),
                host.dp(SettingsUi.CARD_INSET), host.dp(10));
        LinearLayout heading = new LinearLayout(host);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinimumHeight(host.dp(52));
        TextView preview = host.text(summary, UiTokens.CAPTION_SP, palette.textSecondary);
        preview.setPadding(host.dp(2), host.dp(2), host.dp(2), host.dp(2));
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heading.addView(preview, new LinearLayout.LayoutParams(0, -2, 1));
        TextView action = host.text(host.getString(R.string.settings_help_expand), UiTokens.CAPTION_SP, palette.accent);
        action.setGravity(Gravity.CENTER);
        action.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        action.setPadding(host.dp(4), host.dp(4), host.dp(4), host.dp(4));
        heading.addView(action, new LinearLayout.LayoutParams(host.dp(80), -2));
        TextView explanation = host.text(detail, UiTokens.CAPTION_SP, palette.textSecondary);
        explanation.setPadding(host.dp(2), 0, host.dp(2), host.dp(6));
        explanation.setVisibility(View.GONE);
        help.addView(heading);
        help.addView(explanation);
        heading.setOnClickListener(v -> {
            boolean expanded = explanation.getVisibility() == View.VISIBLE;
            explanation.setVisibility(expanded ? View.GONE : View.VISIBLE);
            action.setText(expanded ? R.string.settings_help_expand : R.string.settings_help_collapse);
            heading.setContentDescription(host.getString(R.string.settings_label_summary, summary,
                    action.getText()));
        });
        heading.setContentDescription(host.getString(R.string.settings_label_summary, summary, action.getText()));
        heading.setFocusable(true);
        host.bindPalette(help, () -> {
            preview.setTextColor(palette.textSecondary);
            action.setTextColor(palette.accent);
            explanation.setTextColor(palette.textSecondary);
        });
        parent.addView(help, new LinearLayout.LayoutParams(-1, -2));
    }

    void addChoice(LinearLayout parent, String label, String key, String[] labels, String[] values) {
        addChoice(parent, label, key, labels, values, values[0]);
    }

    void addChoice(LinearLayout parent, String label, String key, String[] labels,
                   String[] values, String defaultValue) {
        if(values.length<=3 && java.util.Arrays.stream(labels).allMatch(s->s.length()<=4) &&
                !"sound_volume".equals(key) && !"haptic_strength".equals(key)){
            addSegmentedChoice(parent,label,key,labels,values,defaultValue);
            return;
        }
        LinearLayout row = new LinearLayout(host);
        row.setTag("setting-choice");
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(8),
                host.dp(SettingsUi.CARD_INSET), host.dp(8));
        row.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        host.bindPalette(row, () -> row.setBackground(host.pressableRoundRect(Color.TRANSPARENT,
                palette.surfaceMuted, SettingsUi.CONTROL_RADIUS)));
        TextView title = host.text(label, UiTokens.BODY_SP, palette.textPrimary);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = createChoiceButton(label, key, defaultValue, labels, values, ignored -> true);
        value.setGravity(Gravity.CENTER);
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setFocusable(false);
        value.setMinimumHeight(host.dp(34));
        value.setPadding(host.dp(12), host.dp(6), host.dp(10), host.dp(6));
        value.setMaxWidth(host.dp(164));
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.bindPalette(value, () -> {
            boolean dark = UiTokens.isDark(host);
            int chipFill = ios ? palette.surfaceMuted : palette.accentSoft;
            int chipStroke = ios ? palette.divider
                    : KeyboardTheme.withAlpha(palette.accent, dark ? 0x3a : 0x22);
            value.setTextColor(ios ? palette.textSecondary : palette.accent);
            value.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            value.setBackground(SettingsUi.capsule(host, chipFill, chipStroke, 0.75f));
        });
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.leftMargin = host.dp(8);
        row.addView(value, valueParams);
        row.setOnClickListener(v -> value.performClick());
        row.setFocusable(true);
        updateChoiceButton(value, label, key, defaultValue, labels, values);
        host.bindSetting(row, label,key,defaultValue);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    TextView createChoiceButton(String label, String key, String defaultValue,
                                String[] labels, String[] values,
                                java.util.function.Predicate<String> canSelect) {
        return createChoiceButton(label, key, defaultValue, labels, values, canSelect, ignored -> true);
    }

    TextView createChoiceButton(String label, String key, String defaultValue,
                                String[] labels, String[] values,
                                java.util.function.Predicate<String> canSelect,
                                java.util.function.Predicate<String> showOption) {
        TextView button = host.text("", 14, palette.accent);
        button.setPadding(host.dp(4), host.dp(8), host.dp(2), host.dp(8));
        button.setMinimumHeight(host.dp(48));
        host.bindPalette(button, () -> button.setTextColor(ios ? palette.textSecondary : palette.accent));
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        updateChoiceButton(button, label, key, defaultValue, labels, values);
        button.setOnClickListener(v -> {
            String selected = choice(key, defaultValue);
            if(values.length>=4){
                java.util.List<Integer> available=new java.util.ArrayList<>();
                java.util.List<String> titles=new java.util.ArrayList<>();
                for(int i=0;i<values.length;i++) if(showOption.test(values[i])){available.add(i);titles.add(labels[i]);}
                android.app.AlertDialog sheet=new android.app.AlertDialog.Builder(host).setTitle(label)
                        .setSingleChoiceItems(titles.toArray(new String[0]),available.indexOf(Arrays.asList(values).indexOf(selected)),(dialog,which)->{
                            int index=available.get(which);
                            if(!canSelect.test(values[index]))return;
                            preferences.edit().putString(key,values[index]).apply();
                            updateChoiceButton(button,label,key,defaultValue,labels,values);
                            dialog.dismiss();
                        }).setNegativeButton("取消",null).create();
                sheet.show();
                sheet.getWindow().setGravity(Gravity.BOTTOM);
                sheet.getWindow().setLayout(Math.min(host.dp(560),host.getResources().getDisplayMetrics().widthPixels),-2);
                return;
            }
            RoundedCardPopup menu = RoundedCardPopup.settings(host, label);
            for (int i = 0; i < values.length; i++) {
                if (!showOption.test(values[i])) continue;
                final int option = i;
                menu.item(labels[i], null, null, values[i].equals(selected), false, () -> {
                    if (!canSelect.test(values[option])) return;
                    preferences.edit().putString(key, values[option]).apply();
                    updateChoiceButton(button, label, key, defaultValue, labels, values);
                });
            }
            host.showChoicePopup(button, menu);
        });
        return button;
    }

    private String choice(String key, String fallback) {
        try {
            return preferences.getString(key, fallback);
        } catch (ClassCastException legacy) {
            Object value = preferences.getAll().get(key);
            return value instanceof Integer ? value.toString() : fallback;
        }
    }

    private void updateChoiceButton(TextView button, String label, String key, String defaultValue,
                                    String[] labels, String[] values) {
        String selected = choice(key, defaultValue);
        int position = Arrays.asList(values).indexOf(selected);
        if (position < 0) position = Math.max(0, Arrays.asList(values).indexOf(defaultValue));
        button.setText(host.getString(R.string.setting_choice_value, labels[position]));
        button.setContentDescription(host.getString(R.string.settings_label_value, label, labels[position]));
        if (button.getParent() instanceof View && "setting-choice".equals(((View) button.getParent()).getTag()))
            ((View) button.getParent()).setContentDescription(button.getContentDescription());
    }

}
