package com.example.offlineime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Switch;

/** Shared layout and control styling for the settings pages. */
final class SettingsUi {
    static final int PAGE_INSET = 16;
    static final int CARD_INSET = 16;
    static final int CARD_RADIUS = 20;
    static final int CONTROL_RADIUS = 14;
    static final int ROW_MIN_HEIGHT = 64;

    private SettingsUi() { }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        return drawable;
    }

    static StateListDrawable pressable(Context context, int normal, int pressed, int radius) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, rounded(context, pressed, radius));
        states.addState(new int[]{android.R.attr.state_focused}, rounded(context, pressed, radius));
        states.addState(new int[]{}, rounded(context, normal, radius));
        return states;
    }

    static GradientDrawable groupBackground(Context context, UiTokens.Palette palette) {
        boolean ios = SettingsSkin.isIos(context);
        GradientDrawable group = rounded(context, palette.surface, ios ? 12 : 14);
        if (!ios) group.setStroke(1, palette.divider);
        return group;
    }

    static void styleCapsuleSwitch(Switch control, Context context, UiTokens.Palette palette) {
        boolean ios = SettingsSkin.isIos(context);
        boolean dark = UiTokens.isDark(context);
        int width = dp(context, ios ? 52 : 44);
        int height = dp(context, ios ? 30 : 24);
        int onTrack = ios ? (dark ? 0xff30b554 : 0xff25873c) : palette.accent;
        int offTrack = ios ? (dark ? 0xff535358 : 0xffbcbcc3) : palette.surface;
        StateListDrawable track = new StateListDrawable();
        StateListDrawable thumb = new StateListDrawable();
        for (boolean checked : new boolean[]{true, false}) {
            int[] state = checked ? new int[]{android.R.attr.state_checked} : new int[0];
            GradientDrawable rail = rounded(context, checked ? onTrack : offTrack, 16);
            rail.setSize(width, height);
            if (!ios && !checked) rail.setStroke(dp(context, 1), palette.textSecondary);
            track.addState(state, rail);
            int thumbColor = ios ? Color.WHITE : checked ? contrastingInk(onTrack) : palette.textSecondary;
            GradientDrawable circle = rounded(context, thumbColor, 16);
            int inset = dp(context, ios ? 2 : 4);
            circle.setSize(height - 2 * inset, height - 2 * inset);
            thumb.addState(state, new InsetDrawable(circle, inset));
        }
        control.setShowText(false);
        control.setSplitTrack(false);
        control.setThumbTextPadding(0);
        control.setSwitchPadding(0);
        control.setSwitchMinWidth(width);
        control.setMinWidth(width);
        control.setMinHeight(height);
        control.setPadding(0, 0, 0, 0);
        control.setBackground(null);
        control.setThumbTintList(null);
        control.setTrackTintList(null);
        control.setThumbDrawable(thumb);
        control.setTrackDrawable(track);
    }

    static void styleSlider(SeekBar slider, Context context, UiTokens.Palette palette, boolean ios) {
        slider.setProgressTintList(ColorStateList.valueOf(palette.accent));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(palette.divider));
        int diameter = dp(context, ios ? 24 : 20);
        GradientDrawable thumb = rounded(context, ios ? Color.WHITE : palette.surface, 14);
        thumb.setSize(diameter, diameter);
        thumb.setStroke(dp(context, ios ? 1 : 3), ios ? palette.divider : palette.accent);
        slider.setThumbTintList(null);
        slider.setThumb(thumb);
        slider.setThumbOffset(diameter / 2);
    }

    static void styleActionButton(Button button, Context context, UiTokens.Palette palette,
                                  boolean primary, boolean danger) {
        boolean ios = SettingsSkin.isIos(context);
        int foreground = primary ? contrastingInk(palette.accent) : danger ? palette.danger : palette.accent;
        int fill = primary ? palette.accent : danger ? palette.dangerSoft : palette.accentSoft;
        int pressed = primary ? darker(palette.accent) : palette.surfaceMuted;
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(foreground);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(context, 16), 0, dp(context, 16), 0);
        button.setMinHeight(dp(context, 48));
        button.setBackground(pressable(context, fill, pressed, ios ? 12 : 8));
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        button.setElevation(0f);
    }

    static int contrastingInk(int background) {
        return Color.luminance(background) > 0.179f ? Color.BLACK : Color.WHITE;
    }

    private static int darker(int color) {
        return Color.rgb((int) (Color.red(color) * 0.82f),
                (int) (Color.green(color) * 0.82f),
                (int) (Color.blue(color) * 0.82f));
    }
}
