package com.example.offlineime;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Guides the user through enabling and selecting OfflineImeService in Android system settings. */
final class SettingsSetupPage {
    private final SettingsActivity host;
    private final boolean ios;
    private FrameLayout homeSetupCard;
    private int state = -1;
    private TextView homeSetupTitle, homeSetupDescription;
    private TextView setupStatus, setupStatusDescription, enableStepNumber, enableStepState;
    private TextView pickerStepNumber, pickerStepState, enableSetupAction, pickerSetupAction;

    SettingsSetupPage(SettingsActivity host) {
        this.host = host;
        ios = SettingsSkin.isIos(host);
    }

    void addHomeSetupCard(LinearLayout parent) {
        UiTokens.Palette palette = host.palette();
        homeSetupCard = new FrameLayout(host);
        int radius = ios ? 12 : 10;
        GradientDrawable background = host.roundRect(palette.surface, radius);
        if (!ios) {
            background.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            background.setColors(new int[]{palette.accentSoft, palette.surface, palette.accentSoft});
        }
        homeSetupCard.setBackground(background);
        homeSetupCard.setClipToOutline(true);
        homeSetupCard.setForeground(new RippleDrawable(ColorStateList.valueOf(palette.accentSoft),
                null, host.roundRect(Color.WHITE, radius)));
        homeSetupCard.setFocusable(true);
        homeSetupCard.setOnClickListener(v -> host.openSection(SettingsSections.SETUP));

        if (!ios) {
            ImageView fold = new ImageView(host);
            fold.setImageResource(R.drawable.ic_setup_fold);
            fold.setImageTintList(ColorStateList.valueOf(palette.accent));
            fold.setScaleType(ImageView.ScaleType.FIT_XY);
            fold.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            homeSetupCard.addView(fold, new FrameLayout.LayoutParams(host.dp(76), -1, Gravity.END));
        }
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(host.dp(ios ? 52 : 74));
        row.setPaddingRelative(host.dp(ios ? 14 : 18), host.dp(8), host.dp(16), host.dp(8));
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        homeSetupCard.addView(row, new FrameLayout.LayoutParams(-1, -2));
        if (ios) {
            ImageView gear = new ImageView(host);
            gear.setImageResource(R.drawable.ic_toolbar_settings);
            gear.setImageTintList(ColorStateList.valueOf(Color.WHITE));
            gear.setBackground(host.roundRect(0xff737e90, 7));
            int inset = host.dp(5);
            gear.setPadding(inset, inset, inset, inset);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(host.dp(28), host.dp(28));
            iconParams.setMarginEnd(host.dp(12));
            row.addView(gear, iconParams);
        }
        LinearLayout labels = new LinearLayout(host);
        labels.setOrientation(LinearLayout.VERTICAL);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        homeSetupTitle = host.text(host.getString(R.string.settings_setup_entry), ios ? 16 : 18, palette.textPrimary);
        homeSetupTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labels.addView(homeSetupTitle);
        homeSetupDescription = host.text("", 13, palette.textSecondary);
        homeSetupDescription.setVisibility(View.GONE);
        labels.addView(homeSetupDescription);
        ImageView chevron = new ImageView(host);
        chevron.setImageResource(R.drawable.ic_settings_chevron);
        chevron.setImageTintList(ColorStateList.valueOf(ios ? palette.textSecondary : palette.accent));
        row.addView(chevron, new LinearLayout.LayoutParams(host.dp(18), host.dp(18)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = host.dp(8);
        parent.addView(homeSetupCard, params);
    }

    void releaseDetails() {
        setupStatus = setupStatusDescription = enableStepNumber = enableStepState = null;
        pickerStepNumber = pickerStepState = enableSetupAction = pickerSetupAction = null;
    }

    LinearLayout createSetupDetails() {
        UiTokens.Palette palette = host.palette();
        LinearLayout page = new LinearLayout(host);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hero = new LinearLayout(host);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(host.dp(18), host.dp(20), host.dp(18), host.dp(20));
        TextView eyebrow = host.text("两步完成设置", 12, palette.accent);
        eyebrow.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        hero.addView(eyebrow);
        setupStatus = host.text("检查输入法状态", 21, palette.textPrimary);
        setupStatus.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = host.dp(8);
        hero.addView(setupStatus, statusParams);
        setupStatusDescription = host.text("按顺序完成下面两步，即可开始打字。", 14, palette.textSecondary);
        setupStatusDescription.setLineSpacing(host.dp(3), 1f);
        LinearLayout.LayoutParams statusDescriptionParams = new LinearLayout.LayoutParams(-1, -2);
        statusDescriptionParams.topMargin = host.dp(6);
        hero.addView(setupStatusDescription, statusDescriptionParams);
        page.addView(hero, new LinearLayout.LayoutParams(-1, -2));
        host.bindPalette(hero, () -> {
            UiTokens.Palette current = host.palette();
            hero.setBackground(host.roundRect(ios ? current.surface : current.accentSoft, ios ? 12 : 10));
            eyebrow.setTextColor(current.accent);
            setupStatus.setTextColor(current.textPrimary);
            setupStatusDescription.setTextColor(current.textSecondary);
        });

        host.addSubheading(page, host.getString(R.string.legal_section_title));
        SettingsLegalDocuments.addLinks(host, page);

        addSetupStep(page, true, "在系统中启用", "打开系统输入法列表，开启「开心离线输入法」。", v ->
                host.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        addSetupStep(page, false, "设为当前输入法", "从系统输入法选择器中选择「开心离线输入法」。", v -> {
            InputMethodManager manager = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.showInputMethodPicker();
        });
        TextView tip = host.text("完成后返回此页，状态会自动更新。以后也可以在输入框的键盘切换按钮中更换输入法。",
                13, palette.textSecondary);
        tip.setLineSpacing(host.dp(3), 1f);
        tip.setPadding(host.dp(4), host.dp(16), host.dp(4), 0);
        page.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        host.bindPalette(tip, () -> tip.setTextColor(host.palette().textSecondary));
        if (state >= 0) renderState();
        return page;
    }

    private void addSetupStep(LinearLayout page, boolean first, String title, String description,
                              View.OnClickListener listener) {
        UiTokens.Palette palette = host.palette();
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(host.dp(16), host.dp(17), host.dp(16), host.dp(16));
        LinearLayout heading = new LinearLayout(host);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView number = host.text(first ? "1" : "2", 15, palette.accent);
        number.setGravity(Gravity.CENTER);
        number.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        heading.addView(number, new LinearLayout.LayoutParams(host.dp(32), host.dp(32)));
        TextView label = host.text(title, 17, palette.textPrimary);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.leftMargin = host.dp(10);
        heading.addView(label, labelParams);
        TextView state = host.text("待完成", 12, palette.textSecondary);
        heading.addView(state);
        card.addView(heading);
        TextView detail = host.text(description, 14, palette.textSecondary);
        detail.setLineSpacing(host.dp(3), 1f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = host.dp(10);
        card.addView(detail, detailParams);
        TextView action = host.text(first ? "打开系统设置  ›" : "选择输入法  ›", 15, Color.WHITE);
        action.setGravity(Gravity.CENTER);
        action.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        action.setOnClickListener(listener);
        action.setMinimumHeight(host.dp(UiTokens.MIN_TOUCH));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = host.dp(16);
        card.addView(action, actionParams);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = host.dp(12);
        page.addView(card, cardParams);
        host.bindPalette(card, () -> {
            UiTokens.Palette current = host.palette();
            card.setBackground(host.roundRect(current.surface, SettingsUi.CARD_RADIUS));
            label.setTextColor(current.textPrimary);
            detail.setTextColor(current.textSecondary);
        });
        if (first) {
            enableStepNumber = number;
            enableStepState = state;
            enableSetupAction = action;
        } else {
            pickerStepNumber = number;
            pickerStepState = state;
            pickerSetupAction = action;
        }
    }

    private int inputMethodSetupState() {
        InputMethodManager manager = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager == null) return 0;
        boolean enabled = false;
        for (InputMethodInfo info : manager.getEnabledInputMethodList()) {
            if (host.getPackageName().equals(info.getPackageName())
                    && OfflineImeService.class.getName().equals(info.getServiceName())) {
                enabled = true;
                break;
            }
        }
        if (!enabled) return 0;
        String selectedId = Settings.Secure.getString(host.getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName selected = selectedId == null ? null : ComponentName.unflattenFromString(selectedId);
        return selected != null && host.getPackageName().equals(selected.getPackageName())
                && OfflineImeService.class.getName().equals(selected.getClassName()) ? 2 : 1;
    }

    void refresh() {
        int current = inputMethodSetupState();
        if (state == current) return;
        state = current;
        renderState();
    }

    private void renderState() {
        UiTokens.Palette palette = host.palette();
        homeSetupDescription.setText(state == 0 ? "尚未启用，点此开始设置"
                : state == 1 ? "已启用，还需选择为当前输入法" : "已设为当前输入法");
        homeSetupTitle.setText(state==2?"✓  已设为默认输入法":host.getString(R.string.settings_setup_entry));
        homeSetupDescription.setVisibility(state == 2 ? View.GONE : View.VISIBLE);
        homeSetupCard.setContentDescription(homeSetupTitle.getText() + "，" + homeSetupDescription.getText()
                + "，点击查看设置步骤");
        if (setupStatus == null) return;
        setupStatus.setText(state == 0 ? "先启用输入法" : state == 1 ? "再选择输入法" : "已准备就绪");
        setupStatusDescription.setText(state == 0 ? "在系统设置中开启后，返回完成第二步。"
                : state == 1 ? "输入法已启用，选择它作为当前输入法。" : "开心离线输入法已经启用并选为当前输入法。");
        enableStepNumber.setText(state > 0 ? "✓" : "1");
        enableStepState.setText(state > 0 ? "已完成" : "待完成");
        pickerStepNumber.setText(state == 2 ? "✓" : "2");
        pickerStepState.setText(state == 2 ? "已完成" : state == 1 ? "进行中" : "待完成");
        enableSetupAction.setText(state > 0 ? "查看系统设置  ›" : "打开系统设置  ›");
        pickerSetupAction.setText(state == 2 ? "更换输入法  ›" : "选择输入法  ›");
        styleSetupAction(enableSetupAction, state == 0, true);
        styleSetupAction(pickerSetupAction, state == 1, state > 0);
        enableStepNumber.setBackground(SettingsUi.capsule(host, palette.accentSoft, Color.TRANSPARENT, 0f));
        pickerStepNumber.setBackground(SettingsUi.capsule(host,
                state > 0 ? palette.accentSoft : palette.surfaceMuted, Color.TRANSPARENT, 0f));
        enableStepNumber.setTextColor(palette.accent);
        pickerStepNumber.setTextColor(state > 0 ? palette.accent : palette.textSecondary);
        boolean dark = UiTokens.isDark(host);
        SettingsUi.styleCapsuleBadge(enableStepState, host,
                state > 0 ? palette.accentSoft : palette.surfaceMuted,
                state > 0 ? KeyboardTheme.withAlpha(palette.accent, dark ? 0x44 : 0x26) : palette.divider,
                state > 0 ? palette.accent : palette.textSecondary, 10, 3);
        SettingsUi.styleCapsuleBadge(pickerStepState, host,
                state == 2 ? palette.accentSoft : palette.surfaceMuted,
                state == 2 ? KeyboardTheme.withAlpha(palette.accent, dark ? 0x44 : 0x26) : palette.divider,
                state == 2 ? palette.accent : palette.textSecondary, 10, 3);
    }

    private void styleSetupAction(TextView action, boolean primary, boolean enabled) {
        UiTokens.Palette palette = host.palette();
        boolean dark = UiTokens.isDark(host);
        action.setEnabled(enabled);
        int onAccent = SettingsUi.contrastingInk(palette.accent);
        action.setTextColor(primary ? onAccent : enabled ? palette.accent : palette.textSecondary);
        int fill = primary ? palette.accent : palette.accentSoft;
        int ripple = primary ? host.darken(palette.accent)
                : KeyboardTheme.withAlpha(palette.accent, dark ? 0x38 : 0x22);
        int stroke = primary ? Color.TRANSPARENT
                : KeyboardTheme.withAlpha(palette.accent, dark ? 0x48 : 0x2c);
        action.setBackground(SettingsUi.pressableCapsule(host, fill, ripple, stroke, primary ? 0f : 1f));
        action.setAlpha(enabled ? 1f : 0.65f);
    }
}
