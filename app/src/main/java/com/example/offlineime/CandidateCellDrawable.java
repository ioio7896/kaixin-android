package com.example.offlineime;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Subtle dividers, rounded press highlights, and primary-candidate emphasis for candidate cells. */
final class CandidateCellDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int dividerColor, pressedColor, highlightColor, indicatorColor;
    private final boolean grid, emphasized;
    private final float density;
    private boolean pressed;

    CandidateCellDrawable(int dividerColor, int pressedColor, boolean grid, float density) {
        this(dividerColor, pressedColor, Color.TRANSPARENT, Color.TRANSPARENT, false, grid, density);
    }

    CandidateCellDrawable(int dividerColor, int pressedColor, int highlightColor, int indicatorColor,
                          boolean emphasized, boolean grid, float density) {
        this.dividerColor = dividerColor;
        this.pressedColor = pressedColor;
        this.highlightColor = highlightColor;
        this.indicatorColor = indicatorColor;
        this.emphasized = emphasized;
        this.grid = grid;
        this.density = density;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.width() <= 0 || bounds.height() <= 0) return;

        if (pressed) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pressedColor);
            float padX = (grid ? 2f : 3f) * density;
            float padY = (grid ? 2f : 5f) * density;
            rect.set(bounds.left + padX, bounds.top + padY, bounds.right - padX, bounds.bottom - padY);
            canvas.drawRoundRect(rect, 9f * density, 9f * density, paint);
        } else if (emphasized && Color.alpha(highlightColor) > 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(highlightColor);
            float padX = (grid ? 2f : 3f) * density;
            float padY = (grid ? 2f : 6f) * density;
            rect.set(bounds.left + padX, bounds.top + padY, bounds.right - padX, bounds.bottom - padY);
            canvas.drawRoundRect(rect, 9f * density, 9f * density, paint);
            if (!grid && Color.alpha(indicatorColor) > 0) {
                float barWidth = Math.min(rect.width() * 0.45f, 18f * density);
                float barHeight = 2f * density;
                float cx = rect.centerX();
                float barBottom = bounds.bottom - 3f * density;
                paint.setColor(indicatorColor);
                rect.set(cx - barWidth * 0.5f, barBottom - barHeight, cx + barWidth * 0.5f, barBottom);
                canvas.drawRoundRect(rect, barHeight * 0.5f, barHeight * 0.5f, paint);
            }
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(dividerColor);
        paint.setStrokeWidth(Math.max(1f, 0.75f * density));
        float inset = (grid ? 6f : 14f) * density;
        float right = bounds.right - paint.getStrokeWidth() / 2f;
        canvas.drawLine(right, bounds.top + inset, right, bounds.bottom - inset, paint);
        if (grid) {
            float bottom = bounds.bottom - paint.getStrokeWidth() / 2f;
            canvas.drawLine(bounds.left + 6f * density, bottom,
                    bounds.right - 6f * density, bottom, paint);
        }
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] states) {
        boolean next = false;
        for (int state : states) if (state == android.R.attr.state_pressed) { next = true; break; }
        if (next == pressed) return false;
        pressed = next;
        invalidateSelf();
        return true;
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
