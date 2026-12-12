package com.example.offlineime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Hosts the settings home and builds the selected section on demand. */
public final class SettingsActivity extends Activity {
    private static final int REQUEST_PICK_BACKGROUND = 1042;
    private SharedPreferences preferences;
    private SettingsNavigator navigator;
    private SettingsSetupPage setupPage;
    private SettingsAppearancePage appearancePage;
    private SettingsCandidatePage candidatePage;
    private QuickPhraseSettingsPage quickPhrasePage;
    private KeyboardSkinPreview inputLayoutPreview;
    private UiTokens.Palette palette;
    private boolean iosSettingsSkin;
    private RoundedCardPopup choicePopup;
    private boolean recreatePending;
    SettingsRows rows;

    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener = (prefs, key) -> {
        if (key == null || "appearance_mode".equals(key) || "dark".equals(key)
                || SettingsSkin.PREF.equals(key)) {
            scheduleRecreate();
            return;
        }
        if (appearancePage != null) appearancePage.refreshPreview(null, 0);
        if (candidatePage != null) candidatePage.refreshPreview(null, 0);
        if (inputLayoutPreview != null) inputLayoutPreview.refresh(null, 0);
    };

    SharedPreferences preferences() { return preferences; }
    UiTokens.Palette palette() { return palette; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = SettingsRepository.preferences(this);
        iosSettingsSkin = SettingsSkin.isIos(this);
        palette = UiTokens.settingsPalette(this);
        rows = new SettingsRows(this);
        setupPage = new SettingsSetupPage(this);
        setTitle(R.string.settings_title);
        configureSystemBars();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.background);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setMinimumHeight(dp(64));
        toolbar.setPaddingRelative(dp(8), dp(4), dp(SettingsUi.PAGE_INSET), dp(4));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_settings_back);
        back.setImageTintList(ColorStateList.valueOf(palette.textPrimary));
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.accentSoft), null,
                roundRect(Color.WHITE, 24)));
        back.setContentDescription(getString(R.string.settings_back));
        back.setOnClickListener(v -> {
            if (!navigator.back()) finish();
        });
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(UiTokens.MIN_TOUCH), dp(UiTokens.MIN_TOUCH)));

        TextView toolbarTitle = text(getString(R.string.settings_title), UiTokens.TITLE_SP, palette.textPrimary);
        toolbarTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toolbar.addView(toolbarTitle, new LinearLayout.LayoutParams(0, -2, 1));

        TextView offlineBadge = text(getString(R.string.settings_offline), UiTokens.CAPTION_SP, palette.accent);
        offlineBadge.setMinimumHeight(dp(28));
        SettingsUi.styleCapsuleBadge(offlineBadge, this, palette.accentSoft,
                KeyboardTheme.withAlpha(palette.accent, UiTokens.isDark(this) ? 0x44 : 0x28),
                palette.accent, 12, 4);
        toolbar.addView(offlineBadge, new LinearLayout.LayoutParams(-2, -2));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        android.content.res.Configuration config = getResources().getConfiguration();
        boolean twoPane = config.screenWidthDp >= 720;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        FrameLayout pageHost = new FrameLayout(this);
        LinearLayout home = buildHome();
        if (twoPane) {
            LinearLayout panes = new LinearLayout(this);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            ScrollView navScroll = new ScrollView(this);
            navScroll.setFillViewport(true);
            navScroll.setVerticalScrollBarEnabled(false);
            navScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            navScroll.addView(home, new ScrollView.LayoutParams(-1, -2));
            panes.addView(navScroll, new LinearLayout.LayoutParams(dp(296), -1));

            View divider = new View(this);
            divider.setBackgroundColor(palette.divider);
            panes.addView(divider, new LinearLayout.LayoutParams(dp(1), -1));

            int detailMax = config.screenWidthDp - 300 > 680 ? dp(680) : -1;
            FrameLayout detailFrame = new FrameLayout(this);
            detailFrame.addView(pageHost, new FrameLayout.LayoutParams(detailMax, -2,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            scroll.addView(detailFrame, new ScrollView.LayoutParams(-1, -2));
            panes.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
            root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            FrameLayout pageFrame = new FrameLayout(this);
            pageFrame.addView(pageHost, new FrameLayout.LayoutParams(-1, -2,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            scroll.addView(pageFrame, new ScrollView.LayoutParams(-1, -2));
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            pageHost.addView(home, new FrameLayout.LayoutParams(-1, -2));
        }
        navigator = new SettingsNavigator(this, scroll, pageHost, home, toolbar, toolbarTitle, offlineBadge, twoPane);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = safe.left; top = safe.top; right = safe.right; bottom = safe.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });

        setContentView(root);
        root.requestApplyInsets();
        navigator.restore(state);
        preferences.registerOnSharedPreferenceChangeListener(settingsListener);
    }

    private LinearLayout buildHome() {
        LinearLayout content = page();
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPaddingRelative(0, dp(6), 0, dp(12));
        TextView appTitle = text(getString(R.string.settings_app_title), iosSettingsSkin ? 32 : 29,
                palette.textPrimary);
        appTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) appTitle.setAccessibilityHeading(true);
        heading.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView skinButton = text(getString(R.string.settings_skin_title), 13, palette.accent);
        skinButton.setGravity(Gravity.CENTER);
        skinButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        skinButton.setMinimumHeight(dp(UiTokens.MIN_TOUCH));
        skinButton.setPaddingRelative(dp(14), 0, dp(14), 0);
        boolean dark = UiTokens.isDark(this);
        skinButton.setBackground(SettingsUi.insetCapsule(this, palette.accentSoft,
                KeyboardTheme.withAlpha(palette.accent, dark ? 0x38 : 0x22),
                KeyboardTheme.withAlpha(palette.accent, dark ? 0x44 : 0x28),
                0.75f, 0, 7));
        skinButton.setContentDescription(getString(R.string.settings_skin_title) + "，"
                + getString(iosSettingsSkin ? R.string.settings_skin_ios : R.string.settings_skin_fluent));
        skinButton.setOnClickListener(v -> SettingsSkin.showPicker(this, v));
        skinButton.setFocusable(true);
        heading.addView(skinButton, new LinearLayout.LayoutParams(-2, -2));
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        setupPage.addHomeSetupCard(content);
        addGroupLabel(content, getString(R.string.settings_keyboard_group));
        if (iosSettingsSkin) {
            LinearLayout inputGroup = addSettingsGroup(content);
            addCategoryRow(inputGroup, SettingsSections.APPEARANCE);
            addCategoryRow(inputGroup, SettingsSections.CANDIDATE);
            addCategoryRow(inputGroup, SettingsSections.INPUT);
            addCategoryRow(inputGroup, SettingsSections.LAYOUT);
        } else {
            addCategoryTilePair(content, SettingsSections.APPEARANCE, SettingsSections.CANDIDATE);
            addCategoryTilePair(content, SettingsSections.INPUT, SettingsSections.LAYOUT);
        }
        addGroupLabel(content, getString(R.string.settings_data_group));
        LinearLayout dataGroup = addSettingsGroup(content);
        addCategoryRow(dataGroup, SettingsSections.DICTIONARY);
        addCategoryRow(dataGroup, SettingsSections.PRIVACY);
        addCategoryRow(dataGroup, SettingsSections.CLIPBOARD);
        addCategoryRow(dataGroup, SettingsSections.QUICK_PHRASES);
        addCategoryRow(dataGroup, SettingsSections.ABOUT);
        LinearLayout footer = new LinearLayout(this);
        footer.addView(text(getString(R.string.settings_local_storage), UiTokens.CAPTION_SP, palette.textSecondary),
                new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(text(BuildConfig.VERSION_NAME, UiTokens.CAPTION_SP, palette.textSecondary));
        footer.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        return content;
    }

    private LinearLayout page() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(SettingsUi.PAGE_INSET), dp(12), dp(SettingsUi.PAGE_INSET), dp(32));
        page.setBackgroundColor(palette.background);
        return page;
    }

    void openSection(SettingsSections section) {
        navigator.open(section);
    }

    LinearLayout buildSection(SettingsSections section) {
        LinearLayout page = page();
        if (section == SettingsSections.SETUP) {
            page.addView(setupPage.createSetupDetails(), new LinearLayout.LayoutParams(-1, -2));
            return page;
        }
        TextView summary = text(getString(section.summary), UiTokens.BODY_SP, palette.textSecondary);
        summary.setPadding(dp(4), dp(4), dp(4), dp(8));
        page.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        switch (section) {
            case APPEARANCE:
                appearancePage = new SettingsAppearancePage(this);
                appearancePage.build(controls);
                break;
            case CANDIDATE:
                candidatePage = new SettingsCandidatePage(this);
                candidatePage.build(controls);
                break;
            case INPUT:
            case LAYOUT:
                inputLayoutPreview = new KeyboardSkinPreview(this);
                inputLayoutPreview.setShowsLayoutOptions(section == SettingsSections.LAYOUT);
                inputLayoutPreview.setTag("setting-subsection");
                LinearLayout.LayoutParams preview = new LinearLayout.LayoutParams(-1, dp(156));
                preview.bottomMargin = dp(8);
                controls.addView(inputLayoutPreview, preview);
                SettingsInputLayoutPage inputLayout = new SettingsInputLayoutPage(this);
                if (section == SettingsSections.INPUT) inputLayout.buildInputSection(controls);
                else inputLayout.buildLayoutSection(controls);
                break;
            case DICTIONARY: new SettingsDataPages(this).buildDictionarySection(controls); break;
            case PRIVACY: new SettingsDataPages(this).buildPrivacySection(controls); break;
            case CLIPBOARD: new SettingsDataPages(this).buildClipboardSection(controls); break;
            case QUICK_PHRASES:
                addSubheading(controls, getString(R.string.settings_phrases_list));
                LinearLayout list = new LinearLayout(this);
                list.setOrientation(LinearLayout.VERTICAL);
                list.setTag("setting-custom-content");
                list.setPadding(dp(SettingsUi.CARD_INSET), dp(SettingsUi.CARD_INSET),
                        dp(SettingsUi.CARD_INSET), dp(SettingsUi.CARD_INSET));
                controls.addView(list, new LinearLayout.LayoutParams(-1, -2));
                quickPhrasePage = new QuickPhraseSettingsPage(this, list, palette);
                quickPhrasePage.refresh();
                break;
            case ABOUT: new SettingsDataPages(this).buildAboutSection(controls); break;
            default: throw new IllegalArgumentException(section.name());
        }

        LinearLayout card = null;
        boolean previousRow = false;
        while (controls.getChildCount() > 0) {
            View child = controls.getChildAt(0);
            styleSecondaryControl(child);
            controls.removeViewAt(0);
            if ("setting-subsection".equals(child.getTag())) {
                page.addView(child);
                card = null;
                previousRow = false;
            } else {
                if (card == null) card = addSettingsGroup(page);
                boolean row = "setting-choice".equals(child.getTag());
                if (row && previousRow) addDivider(card, SettingsUi.CARD_INSET);
                card.addView(child);
                previousRow = row;
            }
        }
        String[] resetKeys = section.resetKeys();
        if (resetKeys.length > 0) addReset(page, section, resetKeys);
        flattenButtonShadows(page);
        return page;
    }

    private void addReset(LinearLayout page, SettingsSections section, String[] keys) {
        Button reset = new Button(this);
        reset.setText(R.string.settings_reset_section);
        SettingsUi.styleActionButton(reset, this, palette, false, false);
        reset.setOnClickListener(v -> RoundedCardPopup.showDialog(new AlertDialog.Builder(this)
                .setTitle(R.string.settings_reset_title)
                .setMessage(getString(R.string.settings_reset_message, getString(section.title)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.settings_reset_confirm, (dialog, which) -> {
                    SharedPreferences.Editor editor = preferences.edit();
                    for (String key : keys) editor.remove(key);
                    if (section == SettingsSections.LAYOUT) {
                        for (int i = 0; i < ToolbarConfig.DEFAULTS.length; i++)
                            editor.remove("toolbar_item_" + i);
                    }
                    if (section == SettingsSections.APPEARANCE) {
                        KeyboardBackgroundStore.clear(this);
                    }
                    editor.apply();
                    scheduleRecreate();
                }).create()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        page.addView(reset, params);
    }

    void previewNumber(String key, int value) {
        if (appearancePage != null) appearancePage.refreshPreview(key, value);
        if (candidatePage != null) candidatePage.refreshPreview(key, value);
    }

    void scheduleRecreate() {
        if (recreatePending) return;
        recreatePending = true;
        getWindow().getDecorView().post(() -> {
            if (!isFinishing() && !isDestroyed()) recreate();
        });
    }

    void closeSection() {
        if (quickPhrasePage != null) quickPhrasePage.close();
        quickPhrasePage = null;
        appearancePage = null;
        candidatePage = null;
        inputLayoutPreview = null;
        setupPage.releaseDetails();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (navigator != null) navigator.save(state);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        if (quickPhrasePage != null) quickPhrasePage.refresh();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && setupPage != null) setupPage.refresh();
    }

    private void addGroupLabel(LinearLayout parent, String title) {
        TextView label = text(title, 14, iosSettingsSkin ? palette.textSecondary : palette.textPrimary);
        label.setTypeface(Typeface.DEFAULT, iosSettingsSkin ? Typeface.NORMAL : Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        label.setPadding(dp(4), dp(6), dp(4), dp(8));
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    void addSubheading(LinearLayout parent, String title) {
        TextView label = text(title, 14, iosSettingsSkin ? palette.textSecondary : palette.textPrimary);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        label.setTag("setting-subsection");
        label.setPadding(dp(4), dp(16), dp(4), dp(8));
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout addSettingsGroup(LinearLayout parent) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(SettingsUi.groupBackground(this, palette));
        group.setClipToOutline(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        parent.addView(group, params);
        return group;
    }

    private void addDivider(LinearLayout group, int inset) {
        View divider = new View(this);
        divider.setBackgroundColor(palette.divider);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, iosSettingsSkin ? 1 : dp(1));
        params.setMarginStart(dp(inset));
        params.setMarginEnd(dp(SettingsUi.CARD_INSET));
        group.addView(divider, params);
    }

    void bindPalette(View view, Runnable binding) {
        binding.run();
    }

    private void addCategoryTilePair(LinearLayout parent, SettingsSections first, SettingsSections second) {
        LinearLayout pair = new LinearLayout(this);
        pair.setBaselineAligned(false);
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(0, -1, 1);
        firstParams.setMarginEnd(dp(8));
        pair.addView(categoryEntry(first, true), firstParams);
        pair.addView(categoryEntry(second, true), new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams pairParams = new LinearLayout.LayoutParams(-1, -2);
        pairParams.bottomMargin = dp(8);
        parent.addView(pair, pairParams);
    }

    private void addCategoryRow(LinearLayout parent, SettingsSections section) {
        if (parent.getChildCount() > 0) addDivider(parent, iosSettingsSkin ? 54 : 48);
        parent.addView(categoryEntry(section, false), new LinearLayout.LayoutParams(-1, -2));
    }

    private View categoryEntry(SettingsSections section, boolean tile) {
        String title = getString(section.title);
        String summary = getString(section.summary);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(tile ? 72 : UiTokens.MIN_TOUCH));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.accentSoft),
                tile ? SettingsUi.groupBackground(this, palette) : null, roundRect(Color.WHITE, tile ? 12 : 0)));
        ImageView icon = new ImageView(this);
        icon.setImageResource(section.icon);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = dp(iosSettingsSkin ? 30 : 24);
        icon.setColorFilter(iosSettingsSkin ? Color.WHITE : palette.accent);
        if (iosSettingsSkin) {
            icon.setBackground(roundRect(section.iosIconColor, 7));
            icon.setPadding(dp(4), dp(4), dp(4), dp(4));
        }
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd(dp(12));
        row.addView(icon, iconParams);
        TextView name = text(title, 16, palette.textPrimary);
        name.setTypeface(Typeface.create(tile ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (!tile) {
            ImageView arrow = new ImageView(this);
            arrow.setImageResource(R.drawable.ic_settings_chevron);
            arrow.setColorFilter(palette.textSecondary);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(dp(16), dp(16));
            arrowParams.setMarginStart(dp(8));
            row.addView(arrow, arrowParams);
        }
        row.setContentDescription(title + "，" + summary);
        row.setFocusable(true);
        row.setOnClickListener(v -> openSection(section));
        return row;
    }

    private void styleSecondaryControl(View view) {
        if ("setting-custom-content".equals(view.getTag())) return;
        if (view instanceof Switch) {
            SettingsUi.styleCapsuleSwitch((Switch) view, this, palette);
        } else if (view instanceof Button) {
            Button button = (Button) view;
            Object action = button.getTag();
            boolean danger = "action-danger".equals(action);
            boolean secondary = "action-secondary".equals(action);
            boolean primary = "action-primary".equals(action);
            bindPalette(button, () -> {
                if (danger || secondary || primary) {
                    SettingsUi.styleActionButton(button, this, palette, primary, danger);
                } else {
                    boolean darkMode = UiTokens.isDark(this);
                    button.setAllCaps(false);
                    button.setTextSize(15);
                    button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    button.setTextColor(palette.accent);
                    button.setGravity(Gravity.CENTER);
                    button.setPadding(dp(18), 0, dp(18), 0);
                    button.setMinHeight(dp(46));
                    button.setBackground(SettingsUi.pressableCapsule(this, palette.surfaceMuted,
                            KeyboardTheme.withAlpha(palette.accent, darkMode ? 0x30 : 0x1e),
                            palette.divider, 0.75f));
                }
            });
            if (button.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
                params.height = -2;
                params.leftMargin = dp(SettingsUi.CARD_INSET);
                params.rightMargin = dp(SettingsUi.CARD_INSET);
                params.topMargin = dp(danger ? 14 : 6);
                params.bottomMargin = dp(secondary ? 14 : 6);
                button.setLayoutParams(params);
            }
        } else if (view instanceof EditText) {
            EditText field = (EditText) view;
            field.setTextColor(palette.textPrimary);
            field.setHintTextColor(palette.textSecondary);
            field.setPadding(dp(SettingsUi.CARD_INSET), dp(8),
                    dp(SettingsUi.CARD_INSET), dp(8));
            bindPalette(field, () -> field.setBackgroundTintList(new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                    new int[]{palette.accent, palette.divider})));
        } else if (view instanceof TextView) {
            TextView label = (TextView) view;
            Object parentTag = label.getParent() instanceof View ? ((View) label.getParent()).getTag() : null;
            if (!"setting-choice".equals(parentTag)
                    && label.getPaddingLeft() == 0 && label.getPaddingRight() == 0) {
                label.setPadding(dp(SettingsUi.CARD_INSET), Math.max(dp(8), label.getPaddingTop()),
                        dp(SettingsUi.CARD_INSET), Math.max(dp(8), label.getPaddingBottom()));
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleSecondaryControl(group.getChildAt(i));
        }
    }

    private void flattenButtonShadows(View view) {
        if (view instanceof Button) {
            // Material's default state animator raises even custom backgrounds,
            // causing overlapping shadows at adjacent rounded button corners.
            view.setStateListAnimator(null);
            view.setElevation(0f);
            view.setTranslationZ(0f);
            view.setBackgroundTintList(null);
            view.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            view.setClipToOutline(true);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) flattenButtonShadows(group.getChildAt(i));
        }
    }

    void showChoicePopup(View anchor, RoundedCardPopup menu) {
        if (choicePopup != null) choicePopup.dismiss();
        choicePopup = menu;
        menu.onDismiss(() -> { if (choicePopup == menu) choicePopup = null; });
        menu.show(anchor);
    }

    boolean dismissChoicePopup() {
        if (choicePopup == null || !choicePopup.isShowing()) return false;
        choicePopup.dismiss();
        return true;
    }

    @SuppressWarnings("deprecation")
    void launchCustomBackgroundPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_PICK_BACKGROUND);
        } catch (android.content.ActivityNotFoundException ignored) {
            android.widget.Toast.makeText(this, R.string.settings_pref_custom_bg_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_BACKGROUND && resultCode == RESULT_OK && data != null && data.getData() != null) {
            boolean ok = KeyboardBackgroundStore.importFromUri(this, data.getData());
            android.widget.Toast.makeText(this, ok
                    ? R.string.settings_pref_custom_bg_saved
                    : R.string.settings_pref_custom_bg_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
            if (appearancePage != null) appearancePage.refreshPreview(null, 0);
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (navigator == null || !navigator.back()) super.onBackPressed();
    }

    @Override protected void onDestroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(settingsListener);
        if (navigator != null) navigator.close();
        dismissChoicePopup();
        closeSection();
        super.onDestroy();
    }

    TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    android.graphics.drawable.StateListDrawable pressableRoundRect(
            int normalColor, int pressedColor, int radiusDp) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, roundRect(pressedColor, radiusDp));
        states.addState(new int[]{}, roundRect(normalColor, radiusDp));
        return states;
    }

    int darken(int color) {
        return Color.rgb((int) (Color.red(color) * 0.82f),
                (int) (Color.green(color) * 0.82f),
                (int) (Color.blue(color) * 0.82f));
    }

    GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private void configureSystemBars() {
        android.view.Window window = getWindow();
        window.setStatusBarColor(palette.background);
        window.setNavigationBarColor(palette.background);
        if (Build.VERSION.SDK_INT >= 28) window.setNavigationBarDividerColor(palette.divider);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        int flags = 0;
        if (!UiTokens.isDark(this)) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
}
