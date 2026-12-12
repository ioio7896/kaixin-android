package com.example.offlineime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Shared layout and control styling for the settings pages. */
final class SettingsUi {
    static final int PAGE_INSET = 16;
    static final int CARD_INSET = 16;
    static final int CARD_RADIUS = 20;
    static final int CONTROL_RADIUS = 14;
    static final int CAPSULE_RADIUS = 999;
    static final int ROW_MIN_HEIGHT = 64;

    private SettingsUi() { }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static float dpF(Context context, float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }

    static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        return drawable;
    }

    static GradientDrawable capsule(Context context, int fill, int strokeColor, float strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(context, CAPSULE_RADIUS));
        if (strokeDp > 0f && Color.alpha(strokeColor) > 0) {
            drawable.setStroke(Math.max(1, Math.round(dpF(context, strokeDp))), strokeColor);
        }
        return drawable;
    }

    static Drawable pressableCapsule(Context context, int fill, int rippleColor,
                                     int strokeColor, float strokeDp) {
        GradientDrawable content = capsule(context, fill, strokeColor, strokeDp);
        GradientDrawable mask = capsule(context, Color.WHITE, Color.TRANSPARENT, 0f);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static Drawable insetCapsule(Context context, int fill, int rippleColor,
                                 int strokeColor, float strokeDp, int insetH, int insetV) {
        return new InsetDrawable(
                pressableCapsule(context, fill, rippleColor, strokeColor, strokeDp),
                dp(context, insetH), dp(context, insetV), dp(context, insetH), dp(context, insetV));
    }

    static void styleCapsuleBadge(TextView badge, Context context, int fill, int strokeColor,
                                  int textColor, int padH, int padV) {
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(textColor);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setPadding(dp(context, padH), dp(context, padV), dp(context, padH), dp(context, padV));
        badge.setBackground(capsule(context, fill, strokeColor, 0.75f));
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
        GradientDrawable group = rounded(context, palette.surface, ios ? 14 : 16);
        if (!ios) group.setStroke(1, palette.divider);
        return group;
    }

    static void styleCapsuleSwitch(Switch control, Context context, UiTokens.Palette palette) {
        boolean ios = SettingsSkin.isIos(context);
        boolean dark = UiTokens.isDark(context);
        float density = context.getResources().getDisplayMetrics().density;
        int width = dp(context, ios ? 50 : 48);
        int height = dp(context, ios ? 28 : 26);
        int inset = dp(context, 3);
        int knob = height - 2 * inset;

        int onTrack = ios ? (dark ? 0xff32c759 : 0xff26a644) : palette.accent;
        int offTrack = ios
                ? (dark ? 0xff3b3b40 : 0xffd5d5dc)
                : (dark ? 0xff2a3849 : 0xffdce4f0);
        int offBorder = ios
                ? (dark ? 0x22ffffff : 0x16000000)
                : (dark ? 0x30ffffff : 0x22152d4d);
        int onThumb = ios ? Color.WHITE : contrastingInk(onTrack);
        int offThumb = ios ? Color.WHITE : (dark ? 0xffeef3fa : Color.WHITE);
        int thumbShadow = dark ? 0x42000000 : 0x24000000;
        int thumbBorder = dark ? 0x18ffffff : 0x18000000;

        CapsuleSwitchTrackDrawable track = new CapsuleSwitchTrackDrawable(
                width, height, inset, onTrack, offTrack, offBorder, density);
        CapsuleSwitchThumbDrawable thumb = new CapsuleSwitchThumbDrawable(
                knob, height, onThumb, offThumb, thumbShadow, thumbBorder, density);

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
        control.setTrackDrawable(track);
        control.setThumbDrawable(thumb);
    }

    private static final class CapsuleSwitchTrackDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int width, height, inset;
        private final int onColor, offColor, offBorder;
        private final float strokeWidth;
        private boolean checked;
        private boolean enabled = true;

        CapsuleSwitchTrackDrawable(int width, int height, int inset,
                                   int onColor, int offColor, int offBorder, float density) {
            this.width = width;
            this.height = height;
            this.inset = inset;
            this.onColor = onColor;
            this.offColor = offColor;
            this.offBorder = offBorder;
            this.strokeWidth = Math.max(1f, 0.85f * density);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeWidth);
        }

        @Override public int getIntrinsicWidth() { return width; }
        @Override public int getIntrinsicHeight() { return height; }

        @Override public boolean getPadding(Rect padding) {
            padding.set(inset, 0, inset, 0);
            return true;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int alphaMul = enabled ? 255 : 120;
            float radius = b.height() * 0.5f;
            rect.set(b);
            fillPaint.setColor(checked ? onColor : offColor);
            fillPaint.setAlpha(Color.alpha(fillPaint.getColor()) * alphaMul / 255);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (!checked && Color.alpha(offBorder) > 0) {
                float half = strokeWidth * 0.5f;
                rect.inset(half, half);
                strokePaint.setColor(offBorder);
                strokePaint.setAlpha(Color.alpha(offBorder) * alphaMul / 255);
                canvas.drawRoundRect(rect, Math.max(0f, radius - half), Math.max(0f, radius - half), strokePaint);
            }
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] states) {
            boolean nextChecked = false;
            boolean nextEnabled = false;
            for (int state : states) {
                if (state == android.R.attr.state_checked) nextChecked = true;
                else if (state == android.R.attr.state_enabled) nextEnabled = true;
            }
            if (nextChecked == checked && nextEnabled == enabled) return false;
            checked = nextChecked;
            enabled = nextEnabled;
            invalidateSelf();
            return true;
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { fillPaint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class CapsuleSwitchThumbDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int diameter, trackHeight;
        private final int onColor, offColor, shadowColor, borderColor;
        private final float density;
        private boolean checked;
        private boolean pressed;
        private boolean enabled = true;

        CapsuleSwitchThumbDrawable(int diameter, int trackHeight, int onColor, int offColor,
                                   int shadowColor, int borderColor, float density) {
            this.diameter = diameter;
            this.trackHeight = trackHeight;
            this.onColor = onColor;
            this.offColor = offColor;
            this.shadowColor = shadowColor;
            this.borderColor = borderColor;
            this.density = density;
            paint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1f, 0.55f * density));
        }

        @Override public int getIntrinsicWidth() { return diameter; }
        @Override public int getIntrinsicHeight() { return trackHeight; }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float baseRadius = Math.min(diameter, Math.min(b.width(), b.height())) * 0.5f;
            float radius = pressed ? Math.max(1f, baseRadius - 0.5f * density) : baseRadius;
            int alphaMul = enabled ? 255 : 150;

            paint.setColor(shadowColor);
            paint.setAlpha(Color.alpha(shadowColor) * alphaMul / 255);
            canvas.drawCircle(cx, cy + 0.9f * density, radius + 0.35f * density, paint);

            int fill = checked ? onColor : offColor;
            paint.setColor(fill);
            paint.setAlpha(Color.alpha(fill) * alphaMul / 255);
            canvas.drawCircle(cx, cy, radius, paint);

            if (Color.alpha(borderColor) > 0) {
                borderPaint.setColor(borderColor);
                borderPaint.setAlpha(Color.alpha(borderColor) * alphaMul / 255);
                canvas.drawCircle(cx, cy, Math.max(0f, radius - borderPaint.getStrokeWidth() * 0.5f), borderPaint);
            }
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] states) {
            boolean nextChecked = false;
            boolean nextPressed = false;
            boolean nextEnabled = false;
            for (int state : states) {
                if (state == android.R.attr.state_checked) nextChecked = true;
                else if (state == android.R.attr.state_pressed) nextPressed = true;
                else if (state == android.R.attr.state_enabled) nextEnabled = true;
            }
            if (nextChecked == checked && nextPressed == pressed && nextEnabled == enabled) return false;
            checked = nextChecked;
            pressed = nextPressed;
            enabled = nextEnabled;
            invalidateSelf();
            return true;
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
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
        boolean dark = UiTokens.isDark(context);
        int foreground = primary ? contrastingInk(palette.accent) : danger ? palette.danger : palette.accent;
        int fill = primary ? palette.accent : danger ? palette.dangerSoft : palette.accentSoft;
        int ripple = primary ? darker(palette.accent)
                : KeyboardTheme.withAlpha(danger ? palette.danger : palette.accent, dark ? 0x38 : 0x22);
        int stroke = primary ? Color.TRANSPARENT
                : KeyboardTheme.withAlpha(danger ? palette.danger : palette.accent, dark ? 0x48 : 0x2c);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(foreground);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        button.setMinHeight(dp(context, 48));
        button.setBackground(pressableCapsule(context, fill, ripple, stroke, primary ? 0f : 1f));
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
