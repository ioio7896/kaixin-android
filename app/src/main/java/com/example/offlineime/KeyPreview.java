package com.example.offlineime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.PopupWindow;
import android.widget.TextView;

/** One touch-transparent floating key preview bubble per IME window. */
final class KeyPreview {
    private static final int LEFT = Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::dismiss;
    private final PopupWindow popup;
    private final TextView glyph;
    private final BubbleDrawable bubble;
    private final Rect displayFrame = new Rect();
    private final int[] anchorPosition = new int[2];
    private KeyButton anchor;
    private Object owner;
    private KeyboardTheme theme;
    private String text = "";
    private boolean accented;
    private int lastX, lastY, lastWidth, lastHeight;

    /** Soft floating bubble with subtle shadow and smooth bottom teardrop pointer. */
    private static final class BubbleDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF cardRect = new RectF();
        private final float density;
        private int fillColor = Color.WHITE;
        private int strokeColor = Color.TRANSPARENT;
        private int shadowColor = 0x24000000;
        private float cornerRadius;
        private float strokeWidth;
        private boolean showTail = true;

        BubbleDrawable(float density) {
            this.density = density;
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            shadowPaint.setStyle(Paint.Style.FILL);
        }

        void configure(int fillColor, int strokeColor, float strokeWidth, int shadowColor,
                       float cornerRadius, boolean showTail) {
            this.fillColor = fillColor;
            this.strokeColor = strokeColor;
            this.strokeWidth = strokeWidth;
            this.shadowColor = shadowColor;
            this.cornerRadius = cornerRadius;
            this.showTail = showTail;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float padX = 3f * density;
            float padTop = 2f * density;
            float tailH = showTail ? 6f * density : 0f;
            float padBottom = 4f * density;
            float left = b.left + padX;
            float top = b.top + padTop;
            float right = b.right - padX;
            float bottom = b.bottom - padBottom - tailH;
            float r = Math.min(cornerRadius, Math.min(right - left, bottom - top) * 0.45f);
            float cx = (left + right) * 0.5f;
            float neckHalf = Math.min((right - left) * 0.22f, 9f * density);

            path.rewind();
            if (showTail && bottom > top + r * 2f) {
                path.moveTo(left + r, top);
                path.lineTo(right - r, top);
                path.quadTo(right, top, right, top + r);
                path.lineTo(right, bottom - r);
                path.quadTo(right, bottom, right - r, bottom);
                path.lineTo(cx + neckHalf, bottom);
                path.quadTo(cx + neckHalf * 0.45f, bottom + tailH * 0.15f, cx, bottom + tailH);
                path.quadTo(cx - neckHalf * 0.45f, bottom + tailH * 0.15f, cx - neckHalf, bottom);
                path.lineTo(left + r, bottom);
                path.quadTo(left, bottom, left, bottom - r);
                path.lineTo(left, top + r);
                path.quadTo(left, top, left + r, top);
                path.close();
            } else {
                cardRect.set(left, top, right, bottom);
                path.addRoundRect(cardRect, r, r, Path.Direction.CW);
            }

            int save = canvas.save();
            canvas.translate(0f, 2f * density);
            shadowPaint.setColor(KeyboardTheme.withAlpha(shadowColor, Color.alpha(shadowColor) / 3));
            shadowPaint.setStrokeWidth(4f * density);
            shadowPaint.setStyle(Paint.Style.FILL_AND_STROKE);
            canvas.drawPath(path, shadowPaint);
            shadowPaint.setColor(shadowColor);
            shadowPaint.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, shadowPaint);
            canvas.restoreToCount(save);

            fillPaint.setColor(fillColor);
            canvas.drawPath(path, fillPaint);

            if (strokeWidth > 0f && Color.alpha(strokeColor) > 0) {
                strokePaint.setColor(strokeColor);
                strokePaint.setStrokeWidth(strokeWidth);
                canvas.drawPath(path, strokePaint);
            }
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { fillPaint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    KeyPreview(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        bubble = new BubbleDrawable(density);
        glyph = new TextView(context);
        glyph.setGravity(Gravity.CENTER);
        glyph.setSingleLine(true);
        glyph.setIncludeFontPadding(false);
        glyph.setPadding(0, 0, 0, Math.round(7f * density));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        glyph.setBackground(bubble);
        popup = new PopupWindow(glyph, 0, 0, false);
        popup.setTouchable(false);
        popup.setAnimationStyle(0);
        popup.setAttachedInDecor(false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        popup.setOnDismissListener(() -> {
            handler.removeCallbacks(hide);
            anchor = null;
            owner = null;
        });
    }

    void show(KeyButton key, Object press, String value, KeyboardTheme palette) {
        if (!key.isShown() || key.getWindowToken() == null || value.isEmpty()) return;
        handler.removeCallbacks(hide);
        if (theme != palette || accented) {
            theme = palette;
            accented = false;
            applyPalette(false);
        }
        position(key, value, false, 0, 0);
        if (popup.isShowing()) {
            anchor = key;
            owner = press;
        }
    }

    void follow(KeyButton key, Object press, String value, float x, float y) {
        if (anchor == key && owner == press) {
            if (!accented && theme != null) {
                accented = true;
                applyPalette(true);
            }
            position(key, value, true, x, y);
        }
    }

    private void applyPalette(boolean swipeAccent) {
        if (theme == null) return;
        float density = glyph.getResources().getDisplayMetrics().density;
        int fill = theme.isDark ? CandidateHeaderView.blendColor(theme.key, 0xffffffff, 0.08f) : theme.key;
        int border = swipeAccent ? theme.accent : theme.keyBorder;
        float strokePx = (swipeAccent ? 1.4f : 0.75f) * density;
        int shadow = theme.isDark ? 0x48000000 : 0x1e0f172a;
        bubble.configure(fill, border, strokePx, shadow,
                dp(Math.max(12f, theme.radius + 4f)), !swipeAccent);
        glyph.setPadding(0, 0, 0, Math.round((swipeAccent ? 3f : 8f) * density));
        glyph.setTypeface(theme.keyTypeface());
        glyph.setTextColor(KeyboardTheme.readableText(swipeAccent ? theme.accent : theme.text, fill));
    }

    void release(KeyButton key, Object press, boolean delayed) {
        if (anchor != key || owner != press) return;
        if (delayed) handler.postDelayed(hide, KeyButton.RELEASE_DELAY_MS);
        else dismiss();
    }

    void cancel(KeyButton key) {
        if (anchor == key) dismiss();
    }

    void dismiss() {
        handler.removeCallbacks(hide);
        anchor = null;
        owner = null;
        if (popup.isShowing()) popup.dismiss();
    }

    private void position(KeyButton key, String value, boolean follow, float x, float y) {
        key.getWindowVisibleDisplayFrame(displayFrame);
        key.getLocationOnScreen(anchorPosition);
        int inset = dp(6);
        int height = dp(follow ? 52 : 58);
        if (displayFrame.width() <= 2 * inset || displayFrame.height() < height + 2 * inset) {
            dismiss();
            return;
        }
        int width = Math.min(displayFrame.width() - 2 * inset,
                Math.min(dp(96), Math.max(dp(58), key.getWidth() + dp(16))));
        int left = Math.round(anchorPosition[0] + (follow ? x : key.getWidth() / 2f) - width / 2f);
        int top = Math.round(anchorPosition[1] + (follow ? y - dp(10) : 0) - height + dp(2));
        left = Math.max(displayFrame.left + inset, Math.min(left, displayFrame.right - inset - width));
        top = Math.max(displayFrame.top + inset, Math.min(top, displayFrame.bottom - inset - height));
        int offsetX = left - anchorPosition[0];
        int offsetY = top - anchorPosition[1] - key.getHeight();
        if (!text.equals(value) || lastWidth != width) {
            text = value;
            int length = value.codePointCount(0, value.length());
            glyph.setTextSize(length >= 4 ? 17 : length >= 3 ? 20 : 28);
            glyph.setText(value);
        }
        try {
            if (!popup.isShowing()) {
                popup.setWidth(width);
                popup.setHeight(height);
                popup.showAsDropDown(key, offsetX, offsetY, LEFT);
            } else if (anchor != key || offsetX != lastX || offsetY != lastY || width != lastWidth || height != lastHeight) {
                popup.update(key, offsetX, offsetY, width, height);
            }
        } catch (WindowManager.BadTokenException | IllegalStateException unavailableWindow) {
            dismiss();
        }
        lastX = offsetX;
        lastY = offsetY;
        lastWidth = width;
        lastHeight = height;
    }

    private int dp(float size) {
        return Math.round(size * glyph.getResources().getDisplayMetrics().density);
    }
}
