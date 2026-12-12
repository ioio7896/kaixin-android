package com.example.offlineime;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;

/** Collects ink and keeps handwriting results local to this input session. */
@SuppressLint("ViewConstructor")
public final class HandwritingView extends View {
    interface Callback {
        void onChoices(List<String> candidates, String draft);
        void onInkChanged(boolean hasInk);
        void onStatus(String message);
        void onConfirm(String value);
    }

    private static final int MAX_STROKES = OfflineHandwritingRecognizer.MAX_STROKES;
    private final SharedPreferences settings;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guideFramePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint watermarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics watermarkMetrics = new Paint.FontMetrics();
    private final float density;

    private final List<Path> paths = new ArrayList<>();
    private final List<List<OfflineHandwritingRecognizer.Point>> strokes = new ArrayList<>();
    private final List<Integer> boundaries = new ArrayList<>();
    // A marked segment ends at a stroke index. The unsegmented line uses its
    // recognized character positions and keeps edits while that prefix still matches.
    private final Map<Integer, String> segmentEdits = new HashMap<>();
    private final Map<Integer, String> lineEdits = new HashMap<>();
    private final List<Integer> draftPositions = new ArrayList<>();
    private String recognizedLine = "";
    private String draft = "";
    private List<String> candidates = Collections.emptyList();
    private HandwritingEngine.Result result;
    private boolean continuous;

    private boolean attached;
    private Future<?> preloadTask;
    private Future<?> recognitionTask;
    private int revision;
    private boolean recognitionRunning;
    private boolean confirmWhenReady;
    private final Runnable recognizeRunnable = this::recognize;

    private Path currentPath;
    private final Path segmentPath = new Path();
    private List<OfflineHandwritingRecognizer.Point> currentStroke;
    private boolean currentStrokeCached;
    private float currentStrokeWidthScale = 1f;
    private float lastInkRadius;
    private float lastMoveX, lastMoveY;
    private long lastMoveTimeMs;
    private int activePointer = -1;
    private float inkScale = 1f;
    private Bitmap committedBitmap;
    private Canvas committedCanvas;
    private boolean committedDirty = true;
    private final Rect dirtyRect = new Rect();
    private long stylusPalmRejectUntilMs;
    private static final long PALM_REJECT_WINDOW_MS = 4000L;

    HandwritingView(Context context, boolean singleOnly, Callback callback) {
        super(context);
        this.callback = callback;
        settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        continuous = !singleOnly && settings.getBoolean("handwriting_continuous", false);
        density = getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.FILL);
        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setStrokeWidth(Math.max(1f, 0.9f * density));
        guidePaint.setPathEffect(new DashPathEffect(new float[]{4f * density, 4f * density}, 0f));
        guideFramePaint.setStyle(Paint.Style.STROKE);
        guideFramePaint.setStrokeWidth(Math.max(1f, 0.9f * density));
        watermarkPaint.setTextAlign(Paint.Align.CENTER);
        watermarkPaint.setTextSize(14f * getResources().getDisplayMetrics().scaledDensity);
        setContentDescription("手写输入区域");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setClickable(true);
    }

    boolean isContinuous() { return continuous; }
    boolean hasInk() { return currentStroke != null || !strokes.isEmpty(); }
    int revision() { return revision; }

    void applyTheme(KeyboardTheme theme) {
        int ink = KeyboardTheme.readableText(theme.text, theme.key);
        paint.setColor(ink);
        guidePaint.setColor(KeyboardTheme.withAlpha(ink, theme.isDark ? 0x1d : 0x17));
        guideFramePaint.setColor(KeyboardTheme.withAlpha(ink, theme.isDark ? 0x26 : 0x1c));
        watermarkPaint.setColor(KeyboardTheme.withAlpha(ink, theme.isDark ? 0x42 : 0x38));
        GradientDrawable card = new GradientDrawable();
        card.setColor(theme.keySurface);
        card.setCornerRadius(14f * density);
        card.setStroke(Math.max(1, Math.round(0.75f * density)), theme.keyBorder);
        setBackground(card);
        setClipToOutline(true);
        committedDirty = true;
        currentStrokeCached = false;
        invalidate();
    }

    void trimMemory() {
        releaseCommittedCache();
        currentStrokeCached = false;
    }

    private boolean ensureCommittedCache() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return false;
        if (committedBitmap == null || committedBitmap.isRecycled()
                || committedBitmap.getWidth() != w || committedBitmap.getHeight() != h) {
            releaseCommittedCache();
            try {
                committedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                committedCanvas = new Canvas(committedBitmap);
                committedDirty = true;
            } catch (OutOfMemoryError ignored) {
                committedBitmap = null;
                committedCanvas = null;
                return false;
            }
        }
        if (committedDirty) {
            committedCanvas.drawColor(0, PorterDuff.Mode.CLEAR);
            if (!strokes.isEmpty()) {
                committedCanvas.save();
                committedCanvas.scale(inkScale, inkScale);
                for (Path path : paths) committedCanvas.drawPath(path, paint);
                committedCanvas.restore();
            }
            committedDirty = false;
        }
        return true;
    }

    private void drawCommittedStroke(Path path) {
        if (committedDirty || committedBitmap == null || committedBitmap.isRecycled() || committedCanvas == null) {
            committedDirty = true;
            return;
        }
        committedCanvas.save();
        committedCanvas.scale(inkScale, inkScale);
        committedCanvas.drawPath(path, paint);
        committedCanvas.restore();
    }

    private void drawIncrementalSegment() {
        if (!ensureCommittedCache()) {
            currentStrokeCached = false;
            return;
        }
        committedCanvas.save();
        committedCanvas.scale(inkScale, inkScale);
        committedCanvas.drawPath(segmentPath, paint);
        committedCanvas.restore();
        currentStrokeCached = true;
    }

    private void releaseCommittedCache() {
        if (committedBitmap != null) {
            committedBitmap.recycle();
            committedBitmap = null;
        }
        committedCanvas = null;
        committedDirty = true;
        currentStrokeCached = false;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!isTransparentOverlay()) drawGuides(canvas);
        if (!strokes.isEmpty() || currentStrokeCached) {
            if (ensureCommittedCache()) {
                canvas.drawBitmap(committedBitmap, 0f, 0f, null);
            } else {
                canvas.save();
                canvas.scale(inkScale, inkScale);
                for (Path path : paths) canvas.drawPath(path, paint);
                canvas.restore();
                currentStrokeCached = false;
            }
        }
        if (currentStroke != null && !currentStrokeCached) {
            canvas.save();
            canvas.scale(inkScale, inkScale);
            canvas.drawPath(currentPath, paint);
            canvas.restore();
        }
    }

    private boolean isTransparentOverlay() {
        return getBackground() instanceof ColorDrawable
                && ((ColorDrawable) getBackground()).getColor() == Color.TRANSPARENT;
    }

    private void drawGuides(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (continuous) {
            float inset = 14f * density;
            float midY = h * 0.5f;
            float baseY = h * 0.78f;
            canvas.drawLine(inset, midY, w - inset, midY, guidePaint);
            canvas.drawLine(inset, baseY, w - inset, baseY, guideFramePaint);
        } else {
            float margin = 12f * density;
            float side = Math.min(w - margin * 2f, h - margin * 2f);
            if (side > 36f * density) {
                float left = (w - side) * 0.5f;
                float top = (h - side) * 0.5f;
                float right = left + side;
                float bottom = top + side;
                float cx = w * 0.5f;
                float cy = h * 0.5f;
                canvas.drawRoundRect(left, top, right, bottom, 8f * density, 8f * density, guideFramePaint);
                canvas.drawLine(left, cy, right, cy, guidePaint);
                canvas.drawLine(cx, top, cx, bottom, guidePaint);
                canvas.drawLine(left, top, right, bottom, guidePaint);
                canvas.drawLine(right, top, left, bottom, guidePaint);
            }
        }
        if (strokes.isEmpty() && currentStroke == null) {
            String hint = continuous ? "从左向右连写汉字" : "在此书写汉字";
            watermarkPaint.getFontMetrics(watermarkMetrics);
            float y = (h - watermarkMetrics.ascent - watermarkMetrics.descent) * 0.5f;
            canvas.drawText(hint, w * 0.5f, y, watermarkPaint);
        }
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // Keep the stored coordinates and aspect ratio so expansion restores the
        // original drawing. New strokes use the inverse of the same transform.
        float right = 1f, bottom = 1f;
        for (List<OfflineHandwritingRecognizer.Point> stroke : strokes) {
            for (OfflineHandwritingRecognizer.Point point : stroke) {
                right = Math.max(right, point.x);
                bottom = Math.max(bottom, point.y);
            }
        }
        if (currentStroke != null) {
            for (OfflineHandwritingRecognizer.Point point : currentStroke) {
                right = Math.max(right, point.x);
                bottom = Math.max(bottom, point.y);
            }
        }
        float margin = 3f * density;
        inkScale = Math.min(1f, Math.min(Math.max(1f, width - margin) / right,
                Math.max(1f, height - margin) / bottom));
        committedDirty = true;
        currentStrokeCached = false;
    }

    private static float stylusWidthScale(MotionEvent event, int pointerIndex) {
        if (event.getToolType(pointerIndex) != MotionEvent.TOOL_TYPE_STYLUS) return 1f;
        float pressure = event.getPressure(pointerIndex);
        if (Float.isNaN(pressure) || pressure <= 0f) return 0.9f;
        return Math.max(0.65f, Math.min(1.55f, 0.55f + pressure * 1.0f));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        int toolType = event.getToolType(actionIndex);
        boolean isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS;
        boolean isEraser = toolType == MotionEvent.TOOL_TYPE_ERASER;
        long now = android.os.SystemClock.uptimeMillis();
        if (isStylus || isEraser) {
            stylusPalmRejectUntilMs = now + PALM_REJECT_WINDOW_MS;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            if (isEraser) {
                undoLastStroke();
                return true;
            }
            boolean stylusOnly = settings.getBoolean("handwriting_stylus_only", false);
            if (!isStylus && (stylusOnly || now < stylusPalmRejectUntilMs)) {
                if (stylusOnly) callback.onStatus("已开启仅手写笔书写");
                return true;
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN && !isStylus && now < stylusPalmRejectUntilMs) {
            return true;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                int limit = continuous ? MAX_STROKES * CtcHandwritingDecoder.MAX_CHARACTERS : MAX_STROKES;
                if (strokes.size() >= limit) {
                    callback.onStatus("已达到笔画上限，请选字或撤销一笔");
                    return true;
                }
                cancelRecognition();
                clearChoices();
                activePointer = event.getPointerId(0);
                currentPath = new Path();
                currentStroke = new ArrayList<>();
                currentStrokeCached = false;
                currentStrokeWidthScale = stylusWidthScale(event, 0);
                lastMoveX = event.getX();
                lastMoveY = event.getY();
                lastMoveTimeMs = event.getEventTime();
                addPoint(event.getX(), event.getY());
                callback.onInkChanged(true);
                callback.onStatus(continuous ? "从左向右书写，可点「分字」" : "单字书写");
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                int pointerIndex = event.findPointerIndex(activePointer);
                if (pointerIndex < 0 || currentStroke == null) return true;
                if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
                    stylusPalmRejectUntilMs = now + PALM_REJECT_WINDOW_MS;
                    float sampleScale = stylusWidthScale(event, pointerIndex);
                    currentStrokeWidthScale = currentStrokeWidthScale * 0.7f + sampleScale * 0.3f;
                } else {
                    float exMove = event.getX(pointerIndex);
                    float eyMove = event.getY(pointerIndex);
                    long dt = Math.max(1L, event.getEventTime() - lastMoveTimeMs);
                    float speedDpPerMs = (float) (Math.hypot(exMove - lastMoveX, eyMove - lastMoveY) / (density * dt));
                    // Gentle speed-reactive brush taper: slower strokes are slightly richer, fast sweeps sleeker.
                    float targetScale = Math.max(0.78f, Math.min(1.16f, 1.14f - speedDpPerMs * 0.22f));
                    currentStrokeWidthScale = currentStrokeWidthScale * 0.78f + targetScale * 0.22f;
                    lastMoveX = exMove;
                    lastMoveY = eyMove;
                    lastMoveTimeMs = event.getEventTime();
                }
                int pad = (int) Math.ceil(5f * density * currentStrokeWidthScale) + 2;
                float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
                float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
                if (!currentStroke.isEmpty()) {
                    OfflineHandwritingRecognizer.Point prev = currentStroke.get(currentStroke.size() - 1);
                    float px = prev.x * inkScale, py = prev.y * inkScale;
                    minX = maxX = px;
                    minY = maxY = py;
                }
                for (int i = 0; i < event.getHistorySize(); i++) {
                    float hx = event.getHistoricalX(pointerIndex, i);
                    float hy = event.getHistoricalY(pointerIndex, i);
                    if (addPoint(hx, hy)) {
                        minX = Math.min(minX, hx); maxX = Math.max(maxX, hx);
                        minY = Math.min(minY, hy); maxY = Math.max(maxY, hy);
                    }
                }
                float ex = event.getX(pointerIndex), ey = event.getY(pointerIndex);
                if (addPoint(ex, ey)) {
                    minX = Math.min(minX, ex); maxX = Math.max(maxX, ex);
                    minY = Math.min(minY, ey); maxY = Math.max(maxY, ey);
                }
                if (minX <= maxX) {
                    dirtyRect.set(
                            Math.max(0, (int) Math.floor(minX) - pad),
                            Math.max(0, (int) Math.floor(minY) - pad),
                            Math.min(getWidth(), (int) Math.ceil(maxX) + pad),
                            Math.min(getHeight(), (int) Math.ceil(maxY) + pad));
                    invalidate(dirtyRect);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                int index = event.getActionIndex();
                if (currentStroke != null && event.getPointerId(index) == activePointer) {
                    addPoint(event.getX(index), event.getY(index));
                    boolean dot = currentStroke.size() == 1;
                    if (boundaries.isEmpty() || boundaries.get(boundaries.size() - 1) != strokes.size()) {
                        segmentEdits.remove(strokes.size());
                    }
                    strokes.add(currentStroke);
                    paths.add(currentPath);
                    if (!currentStrokeCached) drawCommittedStroke(currentPath);
                    currentStrokeCached = false;
                    endStroke();
                    scheduleRecognition();
                    if (dot && action == MotionEvent.ACTION_UP) performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (currentStroke != null) {
                    if (currentStrokeCached) {
                        committedDirty = true;
                        currentStrokeCached = false;
                    }
                    endStroke();
                    scheduleRecognition();
                    if (strokes.isEmpty()) callback.onStatus(idlePrompt());
                }
                return true;
            default:
                return true;
        }
    }

    private void endStroke() {
        currentPath = null;
        currentStroke = null;
        activePointer = -1;
        callback.onInkChanged(hasInk());
        invalidate();
    }

    private boolean addPoint(float x, float y) {
        x = Math.max(0f, Math.min(getWidth(), x)) / inkScale;
        y = Math.max(0f, Math.min(getHeight(), y)) / inkScale;
        float radius = 2.5f * density * currentStrokeWidthScale / inkScale;
        segmentPath.rewind();
        if (!currentStroke.isEmpty()) {
            OfflineHandwritingRecognizer.Point last = currentStroke.get(currentStroke.size() - 1);
            float dx = x - last.x, dy = y - last.y;
            float distance = (float) Math.hypot(dx, dy);
            if (distance * inkScale < 1.5f * density) return false;

            // Join the two sample widths, then round the end of each segment.
            float nx = -dy / distance, ny = dx / distance;
            float x1 = last.x + nx * lastInkRadius, y1 = last.y + ny * lastInkRadius;
            float x2 = last.x - nx * lastInkRadius, y2 = last.y - ny * lastInkRadius;
            float x3 = x - nx * radius, y3 = y - ny * radius;
            float x4 = x + nx * radius, y4 = y + ny * radius;
            currentPath.moveTo(x1, y1);
            currentPath.lineTo(x2, y2);
            currentPath.lineTo(x3, y3);
            currentPath.lineTo(x4, y4);
            currentPath.close();
            segmentPath.moveTo(x1, y1);
            segmentPath.lineTo(x2, y2);
            segmentPath.lineTo(x3, y3);
            segmentPath.lineTo(x4, y4);
            segmentPath.close();
        }
        currentPath.addCircle(x, y, radius, Path.Direction.CW);
        segmentPath.addCircle(x, y, radius, Path.Direction.CW);
        if (currentStroke.isEmpty() || currentStrokeCached) drawIncrementalSegment();
        lastInkRadius = radius;
        if (currentStroke.size() >= 2048) {
            ArrayList<OfflineHandwritingRecognizer.Point> compact = new ArrayList<>(1024);
            for (int i = 0; i < currentStroke.size(); i += 2) compact.add(currentStroke.get(i));
            currentStroke = compact;
        }
        currentStroke.add(new OfflineHandwritingRecognizer.Point(x, y));
        return true;
    }

    private void cancelRecognition() {
        revision++;
        confirmWhenReady = false;
        recognitionRunning = false;
        handler.removeCallbacks(recognizeRunnable);
        if (recognitionTask != null) {
            recognitionTask.cancel(true);
            recognitionTask = null;
        }
    }

    void cancelPendingConfirmation() { confirmWhenReady = false; }

    private void scheduleRecognition() {
        handler.removeCallbacks(recognizeRunnable);
        if (!attached || strokes.isEmpty()) return;
        int delay = continuous ? 900 : 400;
        try {
            delay = Integer.parseInt(settings.getString(continuous ? "handwriting_line_delay" : "handwriting_delay",
                    String.valueOf(delay)));
        } catch (NumberFormatException ignored) { }
        handler.postDelayed(recognizeRunnable, Math.max(200, Math.min(continuous ? 2000 : 1000, delay)));
    }

    private void recognize() {
        handler.removeCallbacks(recognizeRunnable);
        if (!attached || strokes.isEmpty() || currentStroke != null || recognitionRunning) return;
        int request = ++revision;
        boolean line = continuous;
        // Completed strokes are immutable. Only the outer list is edited on the UI thread.
        List<List<OfflineHandwritingRecognizer.Point>> snapshot = new ArrayList<>(strokes);
        List<Integer> marks = new ArrayList<>(boundaries);
        Context context = getContext().getApplicationContext();
        recognitionRunning = true;
        callback.onStatus("正在识别…");
        recognitionTask = HandwritingEngine.submitRecognize(context, snapshot, line, marks, recognized -> {
            handler.post(() -> {
                if (request != revision || !attached) return;
                recognitionRunning = false;
                recognitionTask = null;
                result = recognized;
                if (line && marks.isEmpty()) updateRecognizedLine(recognized.candidates);
                rebuildChoices();
                callback.onStatus(recognized.status);
                boolean confirm = confirmWhenReady;
                confirmWhenReady = false;
                if (confirm && !candidates.isEmpty() && isShown() && getWindowVisibility() == VISIBLE) {
                    choose(candidates.get(0));
                }
            });
        });
    }

    /** Returns true when Enter belongs to handwriting and must not reach the editor. */
    boolean confirm() {
        if (!hasInk()) return false;
        if (currentStroke != null) return true;
        if (!candidates.isEmpty()) choose(candidates.get(0));
        else if (result == null && attached) {
            confirmWhenReady = true;
            recognize();
        } else {
            callback.onStatus("暂无可确认的候选，请补写或清空");
        }
        return true;
    }

    void choose(String value) {
        if (result != null && currentStroke == null && candidates.contains(value)) {
            callback.onConfirm(value);
        }
    }

    void undoLastStroke() {
        cancelRecognition();
        if (currentStroke != null) {
            endStroke();
        } else if (!strokes.isEmpty()) {
            int last = strokes.size();
            strokes.remove(last - 1);
            paths.remove(last - 1);
            segmentEdits.remove(last);
            boundaries.removeIf(end -> end > strokes.size());
            committedDirty = true;
            callback.onInkChanged(hasInk());
            invalidate();
        }
        clearChoices();
        if (strokes.isEmpty()) {
            clearEdits();
            inkScale = 1f;
            callback.onStatus(idlePrompt());
        } else {
            callback.onStatus("已撤销一笔");
            scheduleRecognition();
        }
    }

    void clear() {
        cancelRecognition();
        strokes.clear();
        paths.clear();
        boundaries.clear();
        inkScale = 1f;
        committedDirty = true;
        clearEdits();
        endStroke();
        clearChoices();
        invalidate();
        callback.onStatus(idlePrompt());
    }

    private void clearEdits() {
        lineEdits.clear();
        segmentEdits.clear();
        recognizedLine = "";
    }

    private void clearChoices() {
        result = null;
        if (candidates.isEmpty() && draft.isEmpty()) return;
        draftPositions.clear();
        candidates = Collections.emptyList();
        draft = "";
        callback.onChoices(candidates, draft);
    }

    String idlePrompt() { return continuous ? "从左向右书写" : "请写一个字"; }

    void toggleContinuous() {
        cancelRecognition();
        continuous = !continuous;
        settings.edit().putBoolean("handwriting_continuous", continuous).apply();
        boundaries.clear();
        clearEdits();
        clearChoices();
        invalidate();
        callback.onStatus(idlePrompt());
        scheduleRecognition();
    }

    void markCharacterBoundary() {
        if (!continuous || strokes.isEmpty() || currentStroke != null) return;
        int end = strokes.size();
        if (!boundaries.isEmpty() && boundaries.get(boundaries.size() - 1) == end) return;
        if (boundaries.size() >= CtcHandwritingDecoder.MAX_CHARACTERS - 1) {
            callback.onStatus("最多连写 12 个字，请确认后继续");
            return;
        }
        if (boundaries.isEmpty()) {
            if (result != null && recognizedLine.codePointCount(0, recognizedLine.length()) == 1
                    && lineEdits.containsKey(0)) {
                segmentEdits.put(end, lineEdits.get(0));
            }
            lineEdits.clear();
            recognizedLine = "";
        }
        cancelRecognition();
        boundaries.add(end);
        clearChoices();
        callback.onStatus("已分字，请写下一个字");
        scheduleRecognition();
    }

    private void updateRecognizedLine(List<String> values) {
        if (values.isEmpty()) return;
        String next = values.get(0);
        int[] previous = recognizedLine.codePoints().toArray();
        int[] current = next.codePoints().toArray();
        int shared = 0;
        while (shared < previous.length && shared < current.length && previous[shared] == current[shared]) {
            shared++;
        }
        int prefixLength = shared;
        lineEdits.keySet().removeIf(position -> position >= prefixLength);
        recognizedLine = next;
    }

    private void rebuildChoices() {
        StringBuilder text = new StringBuilder();
        draftPositions.clear();
        if (!result.segments.isEmpty()) {
            for (HandwritingEngine.Segment part : result.segments) {
                String choice = segmentEdits.get(part.end);
                if (choice == null) choice = part.candidates.isEmpty() ? "□" : part.candidates.get(0);
                appendDraft(text, choice, part.end);
            }
            candidates = HandwritingEngine.combine(result.segments, segmentEdits);
        } else if (continuous && !result.candidates.isEmpty()) {
            int[] points = recognizedLine.codePoints().toArray();
            for (int i = 0; i < points.length; i++) {
                String choice = lineEdits.get(i);
                appendDraft(text, choice == null ? new String(Character.toChars(points[i])) : choice, i);
            }
            candidates = lineEdits.isEmpty() ? result.candidates
                    : text.length() == 0 ? Collections.emptyList() : Collections.singletonList(text.toString());
        } else {
            candidates = result.candidates;
        }
        draft = text.toString();
        callback.onChoices(candidates, draft);
    }

    private void appendDraft(StringBuilder text, String choice, int position) {
        if (choice.isEmpty()) return;
        draftPositions.add(position);
        text.append(choice);
    }

    List<String> alternativesFor(int position) {
        if (result == null || position < 0 || position >= draftPositions.size()) return Collections.emptyList();
        int key = draftPositions.get(position);
        if (!result.segments.isEmpty()) {
            for (HandwritingEngine.Segment part : result.segments) {
                if (part.end == key) return part.candidates;
            }
            return Collections.emptyList();
        }
        ArrayList<String> alternatives = new ArrayList<>();
        int length = recognizedLine.codePointCount(0, recognizedLine.length());
        for (String value : result.candidates) {
            int[] points = value.codePoints().toArray();
            if (points.length != length) continue;
            String character = new String(Character.toChars(points[key]));
            if (!alternatives.contains(character)) alternatives.add(character);
        }
        return alternatives;
    }

    void replaceDraftCharacter(int expectedRevision, int position, String replacement) {
        if (revision != expectedRevision || result == null || position < 0 || position >= draftPositions.size()) return;
        if (!replacement.isEmpty() && !alternativesFor(position).contains(replacement)) return;
        Map<Integer, String> edits = result.segments.isEmpty() ? lineEdits : segmentEdits;
        edits.put(draftPositions.get(position), replacement);
        revision++;
        rebuildChoices();
        callback.onStatus(candidates.isEmpty() ? "可继续书写或清空" : "点候选或按确认上屏");
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        preloadTask = HandwritingEngine.retainAndPrepare(getContext());
        if (result == null) scheduleRecognition();
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        cancelRecognition();
        handler.removeCallbacksAndMessages(null);
        currentStroke = null;
        currentPath = null;
        activePointer = -1;
        releaseCommittedCache();
        if (preloadTask != null) {
            preloadTask.cancel(false);
            preloadTask = null;
        }
        HandwritingEngine.releaseUser();
        super.onDetachedFromWindow();
    }
}
