package com.example.offlineime;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Draws the same key faces in the IME and the settings preview. */
final class KeyCapDrawable extends Drawable {
    private final KeyboardTheme theme;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF face = new RectF();
    private final RectF outline = new RectF();
    private float radiusDp;
    private int normalColor, pressedColor, lipColor, borderColor, highlightColor, ringColor;
    private float ringWidth;
    private int alpha = 255;
    private boolean pressed;

    KeyCapDrawable(KeyboardTheme theme, float density) {
        this.theme = theme;
        this.density = density;
        radiusDp = theme.radius;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setRadius(float radiusDp) {
        this.radiusDp = radiusDp;
        invalidateSelf();
    }

    void setNormalStyle(boolean functionKey, boolean spaceKey) {
        int normal = functionKey ? theme.functionSurface : theme.keySurface;
        if (theme.isBorderless()) {
            if (!functionKey && theme.hasCustomLetterColor) {
                normal = KeyboardTheme.withAlpha(theme.key, theme.hasCustomBackground ? 0xc8 : 0xdc);
            } else if (functionKey && theme.hasCustomFunctionColor) {
                normal = KeyboardTheme.withAlpha(theme.function, theme.hasCustomBackground ? 0xc0 : 0xdc);
            } else {
                normal = spaceKey || functionKey
                        ? KeyboardTheme.withAlpha(theme.function, spaceKey ? 0x80 : 0x58)
                        : Color.TRANSPARENT;
            }
        }
        int pressed = KeyboardTheme.mix(functionKey ? theme.function : theme.key,
                theme.accent, theme.isDark ? 0.30 : 0.18);
        int border = theme.isSculpted() || theme.isSoftFlat() && theme.hasCustomBackground
                ? theme.keyBorder : Color.TRANSPARENT;
        setStyle(normal, pressed, theme.keyShadow, border, theme.keyHighlight, Color.TRANSPARENT, 0f);
    }

    void setAccentStyle() {
        setStyle(theme.accent, theme.accentPressed, theme.accentShadow, Color.TRANSPARENT,
                0x26ffffff, Color.TRANSPARENT, 0f);
    }

    void setSelectedStyle(int normal, int pressed, boolean locked) {
        setStyle(normal, pressed, theme.keyShadow, theme.keyBorder, Color.TRANSPARENT,
                theme.accent, locked ? 1.5f * density : 0f);
    }

    private void setStyle(int normal, int pressed, int lip, int border, int highlight, int ring, float ringWidth) {
        normalColor = normal;
        pressedColor = pressed;
        lipColor = lip;
        borderColor = border;
        highlightColor = highlight;
        ringColor = ring;
        this.ringWidth = ringWidth;
        invalidateSelf();
    }

    float faceOffset(boolean pressed) {
        return lipHeight(getBounds().height()) * (pressed ? 0.35f : -0.5f);
    }

    private float lipHeight(int height) {
        return theme.isSculpted() ? Math.min(1.5f * density, height * 0.20f) : 0f;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        float lip = lipHeight(bounds.height());
        float shift = pressed ? lip * 0.85f : 0f;
        face.set(bounds.left, bounds.top + shift, bounds.right, bounds.bottom - lip + shift);
        float limit = theme.isSoftFlat() ? 0.34f : 0.28f;
        float radius = Math.max(0f, Math.min(radiusDp * density, Math.min(face.width(), face.height()) * limit));

        paint.setStyle(Paint.Style.FILL);
        if (lip > 0f && !pressed) {
            // Keep the underside out of the translucent face so wallpaper can show through it.
            int save = canvas.save();
            canvas.clipRect(bounds.left, face.bottom, bounds.right, bounds.bottom);
            setColor(lipColor);
            canvas.drawRoundRect(bounds.left, bounds.top + lip, bounds.right, bounds.bottom, radius, radius, paint);
            canvas.restoreToCount(save);
        }
        setColor(pressed ? pressedColor : normalColor);
        if (paint.getAlpha() > 0) canvas.drawRoundRect(face, radius, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        float strokeWidth = ringWidth > 0f ? ringWidth : Math.max(1f, 0.55f * density);
        setColor(ringWidth > 0f ? ringColor : borderColor);
        if (paint.getAlpha() > 0 && face.width() > strokeWidth && face.height() > strokeWidth) {
            float half = strokeWidth * 0.5f;
            outline.set(face);
            outline.inset(half, half);
            paint.setStrokeWidth(strokeWidth);
            canvas.drawRoundRect(outline, Math.max(0f, radius - half), Math.max(0f, radius - half), paint);
        }
        float inset = radius + density;
        if (lip > 0f && !pressed && face.width() > 2f * inset && Color.alpha(highlightColor) > 0) {
            setColor(highlightColor);
            paint.setStrokeWidth(Math.max(1f, 0.65f * density));
            float y = face.top + Math.max(1f, density);
            canvas.drawLine(face.left + inset, y, face.right - inset, y, paint);
        }
    }

    private void setColor(int color) {
        paint.setColor(color);
        paint.setAlpha(Color.alpha(color) * alpha / 255);
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] states) {
        boolean next = false;
        for (int state : states) {
            if (state == android.R.attr.state_pressed) {
                next = true;
                break;
            }
        }
        if (next == pressed) return false;
        pressed = next;
        invalidateSelf();
        return true;
    }

    @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
