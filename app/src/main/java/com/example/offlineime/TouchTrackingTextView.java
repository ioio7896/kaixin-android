package com.example.offlineime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.widget.TextView;
import java.util.function.Consumer;

/** Observes touch snapshots while TextView retains click, long-click and cancellation handling. */
final class TouchTrackingTextView extends TextView {
    private Consumer<MotionEvent> touchObserver;
    private boolean opticalCentering;
    private final Rect opticalBounds = new Rect();
    private final Paint opticalPaint = new Paint();

    TouchTrackingTextView(Context context) { super(context); }

    void setTouchObserver(Consumer<MotionEvent> observer) { touchObserver = observer; }

    void setOpticalCentering(boolean enabled) {
        if (opticalCentering != enabled) {
            opticalCentering = enabled;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (opticalCentering) {
            CharSequence seq = getText();
            if (seq != null && KeyButton.isOpticalPunctuation(seq.toString())) {
                String text = seq.toString();
                opticalPaint.set(getPaint());
                opticalPaint.setColor(getCurrentTextColor());
                opticalPaint.setTextAlign(Paint.Align.LEFT);
                opticalPaint.getTextBounds(text, 0, text.length(), opticalBounds);
                if (!opticalBounds.isEmpty()) {
                    // A centered single-line TextView can scroll its text layout horizontally.
                    // Draw in the visible part of that canvas, including its vertical scroll.
                    float x = getScrollX() + getWidth() / 2f - opticalBounds.exactCenterX();
                    float y = getScrollY() + getHeight() / 2f - opticalBounds.exactCenterY();
                    canvas.drawText(text, x, y, opticalPaint);
                    return;
                }
            }
        }
        super.onDraw(canvas);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (isEnabled() && onFilterTouchEventForSecurity(event) && touchObserver != null)
            touchObserver.accept(event);
        return super.dispatchTouchEvent(event);
    }

    /** Shared entry point for ordinary taps, custom drag handles and accessibility actions. */
    @Override public boolean performClick() { return super.performClick(); }
}
