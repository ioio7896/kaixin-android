package com.example.offlineime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;

/** 统一处理按键外观、触摸反馈和可访问性。 */
public final class KeyButton extends Button {
    static final long RELEASE_DELAY_MS = 33;
    private static final String OPTICAL_PUNCTUATION = ",.，。、；：！？·…";

    private final float maxFont;
    private final String label;
    private final KeyboardTheme theme;
    private final boolean functionKey;
    private final boolean spaceKey;
    private final boolean opticalPunctuation;
    private boolean previewEnabled, deleteKey, releasePending;
    private KeyPreview preview;
    private final Runnable restorePress = this::restorePress;
    private String primaryLabel;
    private final String secondaryLabel;
    private String letterLabel;
    private final int secondaryLabelColor;
    private final Paint primaryLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondaryLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics primaryMetrics = new Paint.FontMetrics();
    private final Paint.FontMetrics secondaryMetrics = new Paint.FontMetrics();
    private final Rect glyphBounds = new Rect();
    private String swipeUpHint = "";
    private boolean secondaryLabelVisible = true;
    private final SparseArray<Touch> touches = new SparseArray<>();
    private final KeyFeedback feedback;
    private final OrderedKeyInput inputOrder;
    private final int touchSlop;
    private static final DecelerateInterpolator RELEASE_INTERPOLATOR = new DecelerateInterpolator();
    interface TouchAction { Runnable action(float x, float y); }
    private TouchAction touchAction;
    private char inputLetter;
    private int splitSide;
    void setTouchAction(TouchAction action) { touchAction = action; }
    void setInputLetter(char value) { inputLetter = value; }
    char inputLetter() { return inputLetter; }
    void setSplitSide(int side) { splitSide = side; }
    int splitSide() { return splitSide; }
    private Runnable alternate;
    private boolean alternateSwipeEnabled = true;
    private int alternateHoldTimeout;
    private Runnable swipeLeft, swipeRight;
    private java.util.function.IntConsumer trackpadMove;
    private Runnable trackpadSelection;
    private boolean repeatAction;
    interface DeleteAction { void delete(boolean first); }
    private java.util.function.Supplier<DeleteAction> deleteAction;
    private boolean shiftStyleInitialized;
    private boolean shiftUppercase, shiftLocked, capsHighlighted;
    private final KeyCapDrawable keyCapBackground;
    private int symbolIconResource;
    private Drawable symbolIcon;
    private String symbolCaption = "";
    private final Paint captionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics captionMetrics = new Paint.FontMetrics();

    private static final class Touch {
        int id;
        float startX, startY;
        long downAt;
        boolean consumed, swipeUpArmed, longPressed, trackpad;
        int trackpadSteps, repeats;
        Runnable hold;
        OrderedKeyInput.Press press;
        DeleteAction deleteAction;
        boolean repeatStarted;

        boolean isVisuallyPressed() { return !consumed || swipeUpArmed || longPressed; }
    }

    public void setAlternateAction(Runnable action) {
        alternate = action;
        setOnLongClickListener(v -> { action.run(); return true; });
        AccessibilitySupport.longClick(this, "输入副符号");
    }
    public void setLongPressOnlyAction(Runnable action) {
        setAlternateAction(action);
        alternateSwipeEnabled = false;
        alternateHoldTimeout = Math.max(800, ViewConfiguration.getLongPressTimeout());
    }
    public void setSwipeUpSymbol(String symbol, Runnable action) {
        swipeUpHint = symbol;
        setAlternateAction(action);
        alternateSwipeEnabled = true;
        alternateHoldTimeout = 0;
        setText("");
        setContentDescription(symbolDescription(label) + "，上划或长按输入 " + symbol);
        invalidate();
    }
    public void setSecondaryLabelVisible(boolean visible) {
        secondaryLabelVisible = visible;
        invalidate();
    }
    public void setRepeatDelete() {
        deleteKey = true;
        setRepeatAction();
    }
    void setRepeatDelete(java.util.function.Supplier<DeleteAction> action) {
        setRepeatDelete();
        deleteAction = action;
    }
    public void setRepeatAction() { repeatAction = true; }
    void enableKeyPreview() { previewEnabled = true; }
    public void setHorizontalActions(Runnable left, Runnable right) { swipeLeft = left; swipeRight = right; }
    public void setTrackpadActions(java.util.function.IntConsumer move, Runnable selection) {
        trackpadMove = move;
        trackpadSelection = selection;
        setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(android.view.View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.accessibility_cursor_left, "光标左移"));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.accessibility_cursor_right, "光标右移"));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.accessibility_selection, "切换选择模式"));
            }
            @Override public boolean performAccessibilityAction(android.view.View host, int action, android.os.Bundle args) {
                if (action == R.id.accessibility_cursor_left) { move.accept(-1); return true; }
                if (action == R.id.accessibility_cursor_right) { move.accept(1); return true; }
                if (action == R.id.accessibility_selection) { selection.run(); return true; }
                return super.performAccessibilityAction(host, action, args);
            }
        });
        setContentDescription(symbolDescription(label) + "，左右滑动移动光标，上滑或双指切换选择模式");
    }
    public KeyButton(Context context) {
        this(context, "", false, KeyboardTheme.from(context, false));
    }

    public KeyButton(Context c, String label, boolean function, KeyboardTheme theme) {
        super(c); this.label = label == null ? "" : label; this.maxFont = theme.font;
        this.theme = theme;
        this.functionKey = function;
        this.spaceKey = "空格".equals(this.label) || this.label.startsWith("Space");
        this.opticalPunctuation = isOpticalPunctuation(this.label);
        deleteKey = "⌫".equals(this.label) || "退格".equals(this.label) || "删除".equals(this.label);
        feedback = KeyFeedback.get(c);
        inputOrder = c instanceof OfflineImeService ? ((OfflineImeService) c).keyInputOrder() : new OrderedKeyInput();
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        Typeface keyFace = theme.keyTypeface();
        captionPaint.setTextAlign(Paint.Align.CENTER);
        captionPaint.setTypeface(keyFace);
        secondaryLabelPaint.setTypeface(Typeface.SANS_SERIF);
        int lineBreak = this.label.indexOf('\n');
        boolean stacked = lineBreak > 0 && lineBreak + 1 < this.label.length();
        primaryLabel = stacked ? this.label.substring(lineBreak + 1) : "";
        secondaryLabel = stacked ? this.label.substring(0, lineBreak) : "";
        secondaryLabelColor = KeyboardTheme.withAlpha(theme.text, theme.isDark ? 0x80 : 0x76);
        setText(this.label); setAllCaps(false); setMinHeight(0); setMinWidth(0); setGravity(Gravity.CENTER); setPadding(0,0,0,0);
        setIncludeFontPadding(false);
        setTypeface(keyFace);
        boolean hasSecondaryLabel = this.label.indexOf(' ') >= 0 || this.label.indexOf('\n') >= 0;
        setTextSize(spaceKey ? 13
                : this.label.indexOf('\n') >= 0 ? theme.font
                : hasSecondaryLabel ? Math.max(11, theme.font - 5)
                : (this.label.length() > 1 ? Math.max(11, theme.font - 5) : theme.font));
        setTextColor(theme.keyForeground(functionKey, spaceKey));
        if (stacked || opticalPunctuation) setText("");
        keyCapBackground = new KeyCapDrawable(theme, getResources().getDisplayMetrics().density);
        keyCapBackground.setNormalStyle(functionKey, spaceKey);
        setBackground(keyCapBackground);
        setElevation(0f);
        setContentDescription(symbolDescription(this.label));
        applySymbolIcon();
        setFocusable(true); setStateListAnimator(null);
    }

    static boolean isOpticalPunctuation(String text) {
        return text != null && text.length() == 1 && OPTICAL_PUNCTUATION.indexOf(text.charAt(0)) >= 0;
    }

    public void setActionIcon(int drawableResource, String description) {
        String currentText = getText() == null ? "" : getText().toString();
        if (!currentText.isEmpty()) symbolCaption = currentText;
        symbolIconResource = drawableResource;
        symbolIcon = null;
        setText("");
        if (description != null && !description.isEmpty()) setContentDescription(description);
        invalidate();
    }

    void setActionCaption(String caption) {
        if (caption.equals(symbolCaption)) return;
        symbolCaption = caption;
        setContentDescription(caption);
        invalidate();
    }

    void setLetterUppercase(boolean uppercase) {
        char lower = label.charAt(label.length() - 1);
        char glyph = uppercase ? Character.toUpperCase(lower) : lower;
        if (letterLabel != null && letterLabel.charAt(0) == glyph) return;
        String display = String.valueOf(glyph);
        letterLabel = display;
        if (!primaryLabel.isEmpty()) primaryLabel = display;
        else if (swipeUpHint.isEmpty()) setText(display);
        setContentDescription(!primaryLabel.isEmpty() ? secondaryLabel + "\n" + display
                : swipeUpHint.isEmpty() ? display : display + "，上划或长按输入 " + swipeUpHint);
        invalidate();
    }

    private void applySymbolIcon() {
        if ("⇧".equals(label)) {
            symbolIconResource = R.drawable.ic_key_shift;
            symbolCaption = "";
            setText("");
        } else if ("⌫".equals(label)) {
            symbolIconResource = R.drawable.ic_key_backspace;
            symbolCaption = "";
            setText("");
        } else if ("回车".equals(label)) {
            symbolIconResource = R.drawable.ic_key_enter;
            symbolCaption = "换行";
            setText("");
        }
    }

    private boolean enterUsesTextOnly() {
        if (symbolIconResource != R.drawable.ic_key_enter) return false;
        return !symbolCaption.isEmpty() && !"换行".equals(symbolCaption) && !"回车".equals(symbolCaption);
    }

    @Override protected void onDraw(Canvas canvas) {
        float lipOffset = keyCapBackground.faceOffset(isPressed());
        int save = canvas.save();
        if (lipOffset != 0f) canvas.translate(0f, lipOffset);
        super.onDraw(canvas);
        canvas.translate(getScrollX(), getScrollY());
        if (symbolIconResource == 0 && (!primaryLabel.isEmpty() || !swipeUpHint.isEmpty())) {
            drawKeyLabels(canvas);
            canvas.restoreToCount(save);
            return;
        }
        if (symbolIconResource == 0 && opticalPunctuation) {
            drawOpticalPunctuation(canvas, label);
            canvas.restoreToCount(save);
            return;
        }
        if (symbolIconResource == 0) {
            canvas.restoreToCount(save);
            return;
        }
        if (enterUsesTextOnly()) {
            drawCenteredEnterCaption(canvas);
            canvas.restoreToCount(save);
            return;
        }
        if (symbolIcon == null) {
            Drawable loaded = getContext().getDrawable(symbolIconResource);
            if (loaded == null) { canvas.restoreToCount(save); return; }
            symbolIcon = loaded.mutate();
        }
        Drawable icon = symbolIcon;
        icon.setTint(getCurrentTextColor());

        boolean pureEnterIcon = symbolIconResource == R.drawable.ic_key_enter;
        float iconSize = dp(pureEnterIcon ? 22 : 21);
        captionPaint.setColor(getCurrentTextColor());
        float textSp = (pureEnterIcon || symbolCaption.isEmpty()) ? 0 : Math.max(10, maxFont - 6);
        if (textSp > 0) {
            float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
            captionPaint.setTextSize(textSp * scaledDensity);
            float maxTextWidth = Math.max(dp(24), getWidth() - dp(8));
            while (captionPaint.measureText(symbolCaption) > maxTextWidth && textSp > 10) {
                textSp -= 1;
                captionPaint.setTextSize(textSp * scaledDensity);
            }
        }

        captionPaint.getFontMetrics(captionMetrics);
        Paint.FontMetrics metrics = captionMetrics;
        float captionHeight = textSp == 0 ? 0 : metrics.descent - metrics.ascent;
        float gap = textSp == 0 ? 0 : dp(2);
        float groupHeight = iconSize + gap + captionHeight;
        float availableHeight = Math.max(dp(16), getHeight() - dp(6));
        if (groupHeight > availableHeight && groupHeight > 0) {
            float scale = availableHeight / groupHeight;
            iconSize *= scale;
            gap *= scale;
            if (textSp > 0) {
                textSp *= scale;
                captionPaint.setTextSize(textSp * getResources().getDisplayMetrics().scaledDensity);
                captionPaint.getFontMetrics(metrics);
                captionHeight = metrics.descent - metrics.ascent;
            }
            groupHeight = iconSize + gap + captionHeight;
        }

        float iconLeft = (getWidth() - iconSize) / 2f;
        float groupTop = (getHeight() - groupHeight) / 2f;
        icon.setBounds(Math.round(iconLeft), Math.round(groupTop),
                Math.round(iconLeft + iconSize), Math.round(groupTop + iconSize));
        icon.draw(canvas);
        if (textSp > 0) {
            float baseline = groupTop + iconSize + gap - metrics.ascent;
            canvas.drawText(symbolCaption, getWidth() / 2f, baseline, captionPaint);
        }
        canvas.restoreToCount(save);
    }

    private void drawCenteredEnterCaption(Canvas canvas) {
        captionPaint.setColor(getCurrentTextColor());
        captionPaint.setTypeface(theme.actionTypeface);
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float textSp = Math.max(13, Math.min(16, maxFont - 4));
        captionPaint.setTextSize(textSp * scaledDensity);
        float maxWidth = Math.max(dp(24), getWidth() - dp(10));
        float measured = captionPaint.measureText(symbolCaption);
        if (measured > maxWidth && measured > 0) {
            captionPaint.setTextSize(captionPaint.getTextSize() * maxWidth / measured);
        }
        captionPaint.getFontMetrics(captionMetrics);
        float availableHeight = Math.max(1, getHeight() - dp(6));
        float textHeight = captionMetrics.descent - captionMetrics.ascent;
        if (textHeight > availableHeight) {
            captionPaint.setTextSize(captionPaint.getTextSize() * availableHeight / textHeight);
            captionPaint.getFontMetrics(captionMetrics);
        }
        float baseline = (getHeight() - captionMetrics.ascent - captionMetrics.descent) / 2f;
        canvas.drawText(symbolCaption, getWidth() / 2f, baseline, captionPaint);
        captionPaint.setTypeface(theme.keyTypeface());
    }

    private void drawOpticalPunctuation(Canvas canvas, String text) {
        primaryLabelPaint.setTypeface(getTypeface());
        primaryLabelPaint.setTextAlign(Paint.Align.LEFT);
        primaryLabelPaint.setColor(getCurrentTextColor());
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        primaryLabelPaint.setTextSize(Math.min(maxFont, 21f) * scaledDensity);
        primaryLabelPaint.getTextBounds(text, 0, text.length(), glyphBounds);
        float x = (getWidth() - glyphBounds.width()) / 2f - glyphBounds.left;
        float y = (getHeight() + glyphBounds.height()) / 2f - glyphBounds.bottom;
        canvas.drawText(text, x, y, primaryLabelPaint);
    }

    private void drawKeyLabels(Canvas canvas) {
        boolean stacked = !primaryLabel.isEmpty();
        String main = stacked ? primaryLabel : letterLabel == null ? label : letterLabel;
        String hint = secondaryLabelVisible ? (stacked ? secondaryLabel : swipeUpHint) : "";
        primaryLabelPaint.setTypeface(getTypeface());
        primaryLabelPaint.setTextAlign(Paint.Align.CENTER);
        secondaryLabelPaint.setTextAlign(Paint.Align.CENTER);
        primaryLabelPaint.setColor(getCurrentTextColor());
        secondaryLabelPaint.setColor(secondaryLabelColor);
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;

        if (!stacked) {
            // QWERTY keys: lock the main letter onto a steady horizontal baseline across the row,
            // and pin the swipe-up hint neatly in the top-right corner without pushing the letter down.
            primaryLabelPaint.setTextSize(maxFont * scaledDensity);
            float horizontalInset = dp(4);
            float availableWidth = Math.max(1, getWidth() - horizontalInset * 2);
            float mainWidth = primaryLabelPaint.measureText(main);
            if (mainWidth > availableWidth) {
                primaryLabelPaint.setTextSize(primaryLabelPaint.getTextSize() * availableWidth / mainWidth);
            }
            primaryLabelPaint.getFontMetrics(primaryMetrics);
            float availableHeight = Math.max(1, getHeight() - dp(10));
            float mainHeight = primaryMetrics.descent - primaryMetrics.ascent;
            if (mainHeight > availableHeight) {
                primaryLabelPaint.setTextSize(primaryLabelPaint.getTextSize() * availableHeight / mainHeight);
                primaryLabelPaint.getFontMetrics(primaryMetrics);
            }
            if (isOpticalPunctuation(main)) {
                primaryLabelPaint.setTextAlign(Paint.Align.LEFT);
                primaryLabelPaint.getTextBounds(main, 0, main.length(), glyphBounds);
                float x = (getWidth() - glyphBounds.width()) / 2f - glyphBounds.left;
                float y = (getHeight() + glyphBounds.height()) / 2f - glyphBounds.bottom;
                canvas.drawText(main, x, y, primaryLabelPaint);
            } else {
                float baseline = (getHeight() - primaryMetrics.ascent - primaryMetrics.descent) / 2f;
                canvas.drawText(main, getWidth() / 2f, baseline, primaryLabelPaint);
            }
            if (!hint.isEmpty()) {
                secondaryLabelPaint.setTextSize(9.5f * scaledDensity);
                secondaryLabelPaint.setTextAlign(Paint.Align.RIGHT);
                secondaryLabelPaint.getFontMetrics(secondaryMetrics);
                float hintX = getWidth() - dpFloat(4.5f);
                float hintBaseline = dpFloat(3.5f) - secondaryMetrics.ascent;
                canvas.drawText(hint, hintX, hintBaseline, secondaryLabelPaint);
            }
            return;
        }

        // Stacked keys (e.g., 9-key "2\nABC" or Shuangpin): refined two-tier hierarchy.
        float mainSp = main.length() >= 3 ? Math.min(maxFont * 0.88f, 17f) : maxFont;
        primaryLabelPaint.setTextSize(mainSp * scaledDensity);
        secondaryLabelPaint.setTextSize(Math.max(9f, Math.min(10.5f, maxFont * 0.50f)) * scaledDensity);
        float horizontalInset = dp(6);
        float availableWidth = Math.max(1, getWidth() - horizontalInset * 2);
        float widest = Math.max(primaryLabelPaint.measureText(main), secondaryLabelPaint.measureText(hint));
        if (widest > availableWidth) {
            float scale = availableWidth / widest;
            primaryLabelPaint.setTextSize(primaryLabelPaint.getTextSize() * scale);
            secondaryLabelPaint.setTextSize(secondaryLabelPaint.getTextSize() * scale);
        }
        primaryLabelPaint.getFontMetrics(primaryMetrics);
        if (hint.isEmpty()) {
            float availableHeight = Math.max(1, getHeight() - dp(12));
            float mainHeight = primaryMetrics.descent - primaryMetrics.ascent;
            if (mainHeight > availableHeight) {
                primaryLabelPaint.setTextSize(primaryLabelPaint.getTextSize() * availableHeight / mainHeight);
                primaryLabelPaint.getFontMetrics(primaryMetrics);
            }
            canvas.drawText(main, getWidth() / 2f,
                    (getHeight() - primaryMetrics.ascent - primaryMetrics.descent) / 2f, primaryLabelPaint);
            return;
        }
        secondaryLabelPaint.getFontMetrics(secondaryMetrics);
        float mainHeight = primaryMetrics.descent - primaryMetrics.ascent;
        float hintHeight = secondaryMetrics.descent - secondaryMetrics.ascent;
        float gap = dpFloat(2.5f);
        float groupHeight = hintHeight + gap + mainHeight;
        float availableHeight = Math.max(1, getHeight() - dp(12));
        if (groupHeight > availableHeight) {
            float scale = availableHeight / groupHeight;
            primaryLabelPaint.setTextSize(primaryLabelPaint.getTextSize() * scale);
            secondaryLabelPaint.setTextSize(secondaryLabelPaint.getTextSize() * scale);
            gap *= scale;
            primaryLabelPaint.getFontMetrics(primaryMetrics);
            secondaryLabelPaint.getFontMetrics(secondaryMetrics);
            mainHeight = primaryMetrics.descent - primaryMetrics.ascent;
            hintHeight = secondaryMetrics.descent - secondaryMetrics.ascent;
            groupHeight = hintHeight + gap + mainHeight;
        }
        float top = (getHeight() - groupHeight) / 2f;
        canvas.drawText(hint, getWidth() / 2f, top - secondaryMetrics.ascent, secondaryLabelPaint);
        canvas.drawText(main, getWidth() / 2f,
                top + hintHeight + gap - primaryMetrics.ascent, primaryLabelPaint);
    }

    private String symbolDescription(String value) {
        if ("⇧".equals(value)) return "大小写切换";
        if ("⌫".equals(value)) return "退格删除";
        if ("空格".equals(value) || value.startsWith("Space")) return "空格";
        if ("回车".equals(value)) return "回车";
        return value.replace('\n', ' ');
    }

    /** Use the theme's primary action color for this key. */
    public void setEmphasized() {
        keyCapBackground.setAccentStyle();
        setTextColor(theme.accentTextColors);
    }

    public void clearEmphasized() {
        keyCapBackground.setNormalStyle(functionKey, spaceKey);
        setTextColor(theme.keyForeground(functionKey, spaceKey));
    }

    public void setShiftState(boolean uppercase, boolean locked) {
        if (shiftStyleInitialized && shiftUppercase == uppercase && shiftLocked == locked) return;
        shiftStyleInitialized = true;
        shiftUppercase = uppercase;
        shiftLocked = locked;
        setSelected(locked);
        setContentDescription(locked ? "大写锁定，点击解除"
                : uppercase ? "下一字母大写，双击锁定大写" : "大小写切换，双击锁定大写");
        if ("⇧".equals(label)) {
            int nextIcon = locked ? R.drawable.ic_key_shift_locked : R.drawable.ic_key_shift;
            if (symbolIconResource != nextIcon) {
                symbolIconResource = nextIcon;
                symbolIcon = null;
            }
        }
        if (!uppercase) {
            clearEmphasized();
            return;
        }
        applySelectedStyle(locked ? 0.36f : 0.18f, locked);
    }

    public void setCapsLockState(boolean locked) {
        if (shiftStyleInitialized && capsHighlighted == locked) return;
        shiftStyleInitialized = true;
        capsHighlighted = locked;
        setSelected(locked);
        setContentDescription(locked ? "大写锁定已开启，点击关闭" : "大写锁定，点击开启");
        if (!locked) {
            clearEmphasized();
            return;
        }
        applySelectedStyle(0.34f, true);
    }

    private void applySelectedStyle(float accentAmount, boolean locked) {
        int surface = KeyboardTheme.mix(theme.function, theme.accent, accentAmount);
        int pressed = KeyboardTheme.mix(surface, theme.accent, 0.20);
        keyCapBackground.setSelectedStyle(surface, pressed, locked);
        setTextColor(KeyboardTheme.readableText(theme.accent, surface));
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private float dpFloat(float value) { return value * getResources().getDisplayMetrics().density; }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || label.isEmpty()) return;
        if (symbolIconResource != 0 || opticalPunctuation) return;
        if (!primaryLabel.isEmpty() || !swipeUpHint.isEmpty()) return;
        if ("⇧".equals(label) || "⌫".equals(label)) return;
        float target = maxFont;
        if (spaceKey) target = 13;
        else if (label.indexOf(' ') >= 0) target = Math.max(11, maxFont - 5);
        else if (label.length() > 1) target = Math.max(11, maxFont - 5);
        float available = Math.max(dp(12), w - getPaddingLeft() - getPaddingRight() - dp(6));
        android.graphics.Paint measure = new android.graphics.Paint(getPaint());
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        measure.setTextSize(target * scaledDensity);
        Paint.FontMetrics metrics = measure.getFontMetrics();
        float measuredHeight = metrics.descent - metrics.ascent;
        float availableHeight = Math.max(dp(10), h - getPaddingTop() - getPaddingBottom() - dp(4));
        if (measuredHeight > availableHeight)
            target = Math.max(10, target * availableHeight / measuredHeight);
        measure.setTextSize(target * scaledDensity);
        float measured = measure.measureText(label);
        if (measured > available && measured > 0) target = Math.max(10, target * available / measured);
        if (target > 0) setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, target);
    }

    @Override public void setPressed(boolean pressed) {
        if (isPressed() == pressed) return;
        super.setPressed(pressed);
        animate().cancel();
        boolean animations = android.animation.ValueAnimator.areAnimatorsEnabled();
        if (!animations || (!pressed && deleteKey)) { setScaleX(1f); setScaleY(1f); return; }
        if (pressed) { setScaleX(0.975f); setScaleY(0.975f); }
        else animate().scaleX(1f).scaleY(1f).setDuration(45)
                .setInterpolator(RELEASE_INTERPOLATOR).withEndAction(null).start();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int index = event.getActionIndex(), id = event.getPointerId(index);
            Touch old = touches.get(id);
            if (old != null) finishTouch(old, null, false);
            Touch touch = new Touch();
            touch.id = id; touch.startX = event.getX(index); touch.startY = event.getY(index);
            touch.downAt = event.getEventTime();
            boolean twoFingerTrackpad = false;
            if (trackpadMove != null) {
                for (int i = 0; i < touches.size(); i++) {
                    Touch other = touches.valueAt(i);
                    if (!other.consumed || other.trackpad) {
                        beginTrackpad(other);
                        twoFingerTrackpad = true;
                    }
                }
            }
            if (twoFingerTrackpad) {
                beginTrackpad(touch);
                if (trackpadSelection != null) trackpadSelection.run();
            }
            if (!touch.consumed) {
                touch.press = inputOrder.begin();
                if (touch.press.discarded) return true;
            }
            removeCallbacks(restorePress);
            releasePending = false;
            touches.put(id, touch);
            updateTouchPressed();
            if (!touch.consumed) showPreview(touch);
            feedback.press(this);
            if (touch.press != null && !repeatAction) {
                inputOrder.armEarly(touch.press, () -> {
                    if (touches.get(id) != touch || touch.consumed) return;
                    touch.consumed = true;
                    removeCallbacks(touch.hold);
                    releaseTouchFeedback(touch, true);
                    Runnable commit = tapAction(touch);
                    if (commit != null) commit.run();
                });
            }
            touch.hold = () -> holdTouch(touch);
            if (repeatAction) inputOrder.finish(touch.press, () -> {
                touch.repeatStarted = true;
                if (deleteAction == null) performClick();
                else {
                    touch.deleteAction = deleteAction.get();
                    touch.deleteAction.delete(true);
                }
            });
            if (touches.get(id) == touch && (repeatAction || trackpadMove != null
                    || alternate != null || isLongClickable()))
                postDelayed(touch.hold, repeatAction ? 360 : alternateHoldTimeout > 0
                        ? alternateHoldTimeout : ViewConfiguration.getLongPressTimeout());
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) { cancelTouch(); return true; }
        if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                Touch touch = touches.get(event.getPointerId(i));
                if (touch != null) moveTouch(touch, event.getX(i), event.getY(i), event.getEventTime());
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            int index = event.getActionIndex();
            Touch touch = touches.get(event.getPointerId(index));
            if (touch != null) {
                float x = event.getX(index), y = event.getY(index);
                moveTouch(touch, x, y, event.getEventTime());
                Runnable commit = touch.swipeUpArmed ? alternate
                        : !touch.consumed && !repeatAction ? tapAction(touch) : null;
                finishTouch(touch, commit, true);
            }
        }
        return true;
    }

    private Runnable tapAction(Touch touch) {
        return touchAction == null ? this::performClick : touchAction.action(touch.startX, touch.startY);
    }

    private void showPreview(Touch touch) {
        if (!previewEnabled || deleteKey || symbolIconResource != 0 || trackpadMove != null
                || !(getContext() instanceof OfflineImeService)) return;
        String glyph = !primaryLabel.isEmpty() ? primaryLabel : letterLabel != null ? letterLabel : label;
        if (glyph.isEmpty()) return;
        preview = ((OfflineImeService) getContext()).keyPreview();
        if (preview != null) preview.show(this, touch, glyph, theme);
    }

    private void moveTouch(Touch touch, float x, float y, long eventTime) {
        if (touch.swipeUpArmed) {
            if (preview != null && !swipeUpHint.isEmpty()) preview.follow(this, touch, swipeUpHint, x, y);
            return;
        }
        float dx = x - touch.startX, dy = y - touch.startY;
        if (dx * dx + dy * dy > touchSlop * touchSlop) {
            removeCallbacks(touch.hold);
            inputOrder.disarmEarly(touch.press);
        }
        if (touch.consumed && !touch.trackpad) return;
        if (trackpadMove != null && !touch.trackpad && -dy >= dp(24) && -dy > Math.abs(dx)) {
            beginTrackpad(touch);
            if (trackpadSelection != null) trackpadSelection.run();
        } else if (trackpadMove != null && (touch.trackpad || (Math.abs(dx) >= dp(28)
                && eventTime - touch.downAt >= 60)) && Math.abs(dx) >= Math.abs(dy) * 2f) {
            beginTrackpad(touch);
            int steps = (int) (dx / dp(12));
            int change = steps - touch.trackpadSteps;
            if (change != 0) {
                touch.trackpadSteps = steps;
                trackpadMove.accept(change);
            }
        } else if (!touch.consumed && alternate != null && alternateSwipeEnabled
                && -dy >= dp(swipeUpHint.isEmpty() ? 28 : 24) && -dy > Math.abs(dx)) {
            touch.consumed = true;
            touch.swipeUpArmed = true;
            removeCallbacks(touch.hold);
            if (preview != null && !swipeUpHint.isEmpty()) preview.follow(this, touch, swipeUpHint, x, y);
        } else if (!touch.consumed && swipeLeft != null && Math.abs(dx) > dp(30) && Math.abs(dx) > Math.abs(dy)) {
            touch.consumed = true;
            releaseTouchFeedback(touch, false);
            inputOrder.finish(touch.press, dx < 0 ? swipeLeft : swipeRight);
        } else if (!touch.consumed && (Math.abs(dx) > Math.max(dp(32), getWidth())
                || Math.abs(dy) > Math.max(dp(32), getHeight()))) {
            touch.consumed = true;
            removeCallbacks(touch.hold);
            releaseTouchFeedback(touch, false);
            inputOrder.finish(touch.press, null);
        }
        updateTouchPressed();
    }

    private void beginTrackpad(Touch touch) {
        if (touch == null || touch.trackpad) return;
        touch.trackpad = true;
        if (getContext().getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("gesture_hints", true)) {
            android.content.SharedPreferences tips = getContext().getSharedPreferences("gesture_tips", Context.MODE_PRIVATE);
            if (!tips.getBoolean("trackpad", false)) {
                tips.edit().putBoolean("trackpad", true).apply();
                android.widget.Toast.makeText(getContext(), "左右滑动移动光标，上滑切换选择；编辑面板也可使用方向键", android.widget.Toast.LENGTH_LONG).show();
            }
        }
        touch.consumed = true;
        if (touch.hold != null) removeCallbacks(touch.hold);
        releaseTouchFeedback(touch, false);
        inputOrder.finish(touch.press, null);
        touch.press = null;
    }

    private void holdTouch(Touch touch) {
        if (touches.get(touch.id) != touch || touch.consumed || !isAttachedToWindow()) return;
        if (repeatAction) {
            if (touch.repeatStarted) {
                if (touch.deleteAction == null) performClick();
                else touch.deleteAction.delete(false);
            }
            if (!touch.consumed && touches.get(touch.id) == touch)
                postDelayed(touch.hold, Math.max(42, 95 - (++touch.repeats) * 4));
        } else if (trackpadMove != null) {
            beginTrackpad(touch);
            updateTouchPressed();
        } else {
            touch.consumed = true;
            touch.longPressed = true;
            inputOrder.finish(touch.press, alternate != null ? alternate : () -> performLongClick());
        }
    }

    private void finishTouch(Touch touch, Runnable action, boolean released) {
        touches.remove(touch.id);
        if (touch.hold != null) removeCallbacks(touch.hold);
        inputOrder.disarmEarly(touch.press);
        if (!released || touch.isVisuallyPressed()) releaseTouchFeedback(touch, released);
        else updateTouchPressed();
        inputOrder.finish(touch.press, action);
    }

    private void releaseTouchFeedback(Touch touch, boolean released) {
        boolean delay = released && !deleteKey;
        if (preview != null) preview.release(this, touch, delay);
        if (delay && !hasPressedTouch() && isPressed() && !releasePending) {
            releasePending = true;
            postDelayed(restorePress, RELEASE_DELAY_MS);
        }
        updateTouchPressed();
    }

    private void restorePress() {
        releasePending = false;
        updateTouchPressed();
    }

    private boolean hasPressedTouch() {
        for (int i = 0; i < touches.size(); i++) if (touches.valueAt(i).isVisuallyPressed()) return true;
        return false;
    }

    private void updateTouchPressed() {
        setPressed(releasePending || hasPressedTouch());
    }

    @Override public boolean performClick() {
        boolean sound = isSoundEffectsEnabled(); setSoundEffectsEnabled(false);
        boolean result = super.performClick(); setSoundEffectsEnabled(sound); return result;
    }
    public void cancelTouch() {
        removeCallbacks(restorePress);
        releasePending = false;
        if (preview != null) preview.cancel(this);
        while (touches.size() > 0) finishTouch(touches.valueAt(0), null, false);
        setPressed(false);
    }
    @Override protected void onDetachedFromWindow() {
        cancelTouch(); animate().cancel(); setScaleX(1f); setScaleY(1f);
        super.onDetachedFromWindow();
    }
}
