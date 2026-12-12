package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Fixed-height keyboard header shared by the horizontal candidate strip, icon toolbar, and expanded title. */
final class CandidateHeaderView extends FrameLayout {
    interface Host {
        KeyboardView.Callback callback();
        KeyboardTheme theme();
        SharedPreferences settings();
        CandidateTextStyle candidateStyle();
        int candidateHeightDp();
        int candidateGapDp();
        int candidatePageSize();
        boolean isCandidateListShown();
        void requestPendingRefresh();
    }

    private static final class CandidateSlot {
        final TextView view;
        PinyinDictionary.Entry entry, pressedEntry;
        int candidateIndex = -1;
        boolean selectable;
        String word = "";
        String description = "";
        String styledWord = "";
        int styledForeground;
        int styledText;
        int styledKey;
        int styledAccent;
        int styledFunction;
        int styledRadius;
        int styledFont;
        int styledHeight;
        int styledNumber;
        long styledRevision = -1;
        int gap = -1;
        boolean styledFirst;
        boolean hasStyle;

        CandidateSlot(TextView view) {
            this.view = view;
        }
    }

    private static final int POPUP_LEFT = Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR);

    private final Host host;
    private final LinearLayout toolbarRow;
    private final LinearLayout candidateBar;
    private final HorizontalScrollView candidateScroll;
    private final LinearLayout candidates;
    private final ImageView expandCandidates;
    private final TextView composingReading;
    private final GradientDrawable readingChipBackground = new GradientDrawable();
    private final PopupWindow composingPopup;
    private final Rect displayFrame = new Rect();
    private final int[] anchorPosition = new int[2];
    private final Runnable syncComposingOverlay = this::updateComposingOverlay;
    private View expandedHeaderTitle;
    private String activeComposingReading = "";
    private int lastOverlayX, lastOverlayY, lastOverlayWidth, lastOverlayHeight;

    private final ArrayList<Integer> visibleCandidateIndexes = new ArrayList<>(15);
    private final ArrayList<CandidateSlot> candidatePool = new ArrayList<>();
    private int nextCandidateStripIndex;
    private boolean bindingCandidateStrip;
    private boolean candidateStripAppendPosted;
    private boolean candidateTouched;
    private boolean candidateRefreshPending;

    private String renderedCandidateInput = "";
    private List<PinyinDictionary.Entry> renderedCandidateWords = Collections.emptyList();
    private OfflineImeService.Mode renderedCandidateMode;
    private boolean renderedCandidateReady;
    private long renderedCandidateStyleRevision = -1;
    private int renderedCandidatePage = -1;
    private String renderedCandidateSurfaceKey = "";
    private long activeStyleRevision;
    private int candidatePageStart;
    private int styledExpandThemeKey;
    private int styledReadingThemeKey;
    private boolean expandShowingClose;

    public CandidateHeaderView(Context context) {
        this(context, null);
    }

    CandidateHeaderView(Context context, Host host) {
        super(context);
        this.host = host;
        toolbarRow = new LinearLayout(context);
        toolbarRow.setOrientation(LinearLayout.HORIZONTAL);
        toolbarRow.setGravity(Gravity.CENTER_VERTICAL);
        toolbarRow.setPadding(dp(8), 0, dp(8), 0);

        candidateBar = new LinearLayout(context);
        candidateBar.setOrientation(LinearLayout.HORIZONTAL);
        candidateBar.setGravity(Gravity.CENTER_VERTICAL);
        candidateBar.setBaselineAligned(false);

        composingReading = new TextView(context);
        composingReading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        composingReading.setTextSize(13f);
        composingReading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        composingReading.setSingleLine(true);
        composingReading.setIncludeFontPadding(false);
        composingReading.setEllipsize(android.text.TextUtils.TruncateAt.START);
        composingReading.setPadding(dp(11), dp(4), dp(11), dp(4));
        composingReading.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        readingChipBackground.setCornerRadius(dp(12));
        composingReading.setBackground(readingChipBackground);

        composingPopup = new PopupWindow(composingReading, 0, 0, false);
        composingPopup.setTouchable(false);
        composingPopup.setFocusable(false);
        composingPopup.setAnimationStyle(0);
        composingPopup.setAttachedInDecor(false);
        composingPopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        composingPopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        composingPopup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        if (Build.VERSION.SDK_INT >= 29) composingPopup.setIsLaidOutInScreen(true);

        addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!activeComposingReading.isEmpty()) post(syncComposingOverlay);
        });

        candidateScroll = new HorizontalScrollView(context) {
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                if (x > oldX && getContext() instanceof OfflineImeService) {
                    OfflineImeService service = (OfflineImeService) getContext();
                    if (getChildCount() > 0 && x + 2 * getWidth() >= getChildAt(0).getWidth())
                        service.requestAllCandidates();
                    service.requestMoreCandidates();
                }
                scheduleCandidateStripAppend();
            }

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) candidateTouched = true;
                boolean handled = super.dispatchTouchEvent(event);
                if (candidateTouched && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                        || action == MotionEvent.ACTION_DOWN && !handled)) {
                    candidateTouched = false;
                    if (candidateRefreshPending && CandidateHeaderView.this.host != null)
                        post(CandidateHeaderView.this.host::requestPendingRefresh);
                    candidateRefreshPending = false;
                }
                return handled;
            }
        };
        candidateScroll.setHorizontalScrollBarEnabled(false);
        candidateScroll.setHorizontalFadingEdgeEnabled(true);
        candidateScroll.setFadingEdgeLength(dp(18));
        candidateScroll.setFillViewport(false);
        candidateScroll.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> scheduleCandidateStripAppend());

        candidates = new LinearLayout(context);
        candidates.setOrientation(LinearLayout.HORIZONTAL);
        candidates.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> scheduleCandidateStripAppend());
        candidateScroll.addView(candidates, new HorizontalScrollView.LayoutParams(-2, -1));
        candidateBar.addView(candidateScroll, new LinearLayout.LayoutParams(0, -1, 1f));

        expandCandidates = new ImageView(context);
        expandCandidates.setImageResource(R.drawable.ic_candidate_expand);
        expandCandidates.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        expandCandidates.setPadding(dp(11), dp(11), dp(11), dp(11));
        expandCandidates.setMinimumWidth(dp(UiTokens.MIN_TOUCH));
        expandCandidates.setContentDescription("展开候选词");
        expandCandidates.setOnClickListener(view -> {
            if (this.host == null) return;
            KeyboardView.Callback cb = this.host.callback();
            if (renderedCandidateInput != null && renderedCandidateInput.isEmpty()
                    && renderedCandidateWords != null && !renderedCandidateWords.isEmpty()
                    && (renderedCandidateMode == OfflineImeService.Mode.PINYIN
                    || renderedCandidateMode == OfflineImeService.Mode.NINE)) {
                cb.onDismissNextWordPrediction();
            } else {
                cb.onCandidateExpand();
            }
        });
        LinearLayout.LayoutParams expandParams = new LinearLayout.LayoutParams(dp(44), dp(38));
        expandParams.rightMargin = dp(2);
        candidateBar.addView(expandCandidates, expandParams);

        int initialHeight = dp(host == null ? 48 : host.candidateHeightDp());
        addView(candidateBar, new LayoutParams(-1, initialHeight, Gravity.TOP));
        addView(toolbarRow, new LayoutParams(-1, initialHeight, Gravity.TOP));
    }

    LinearLayout toolbarRow() {
        return toolbarRow;
    }

    boolean isCandidateTouched() {
        return candidateTouched;
    }

    void markCandidateRefreshPending() {
        candidateRefreshPending = true;
    }

    List<PinyinDictionary.Entry> renderedCandidateWords() {
        return renderedCandidateWords;
    }

    void setToolbarVisibility(int visibility) {
        toolbarRow.setVisibility(visibility);
    }

    void hideCandidateBar() {
        candidateBar.setVisibility(GONE);
        activeComposingReading = "";
        dismissComposingOverlay();
    }

    void dismissComposingOverlay() {
        removeCallbacks(syncComposingOverlay);
        if (composingPopup.isShowing()) {
            try {
                composingPopup.dismiss();
            } catch (IllegalArgumentException ignored) { }
        }
    }

    void repositionComposingOverlay() {
        if (!activeComposingReading.isEmpty()) post(syncComposingOverlay);
    }

    @Override protected void onDetachedFromWindow() {
        dismissComposingOverlay();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) dismissComposingOverlay();
        else if (!activeComposingReading.isEmpty()) post(syncComposingOverlay);
    }

    private void updateComposingOverlay() {
        if (activeComposingReading.isEmpty()
                || candidateBar.getVisibility() != VISIBLE
                || expandedHeaderTitle != null
                || (host != null && host.isCandidateListShown())
                || !isAttachedToWindow() || !isShown() || getWindowToken() == null) {
            dismissComposingOverlay();
            return;
        }
        int hostWidth = getWidth();
        int hostHeight = getHeight();
        if (hostWidth <= 0 || hostHeight <= 0) {
            post(syncComposingOverlay);
            return;
        }
        if (host != null && host.theme() != null) {
            KeyboardTheme theme = host.theme();
            int themeKey = theme.background * 31 + theme.text * 17 + (theme.isDark ? 1 : 0);
            if (styledReadingThemeKey != themeKey) {
                styledReadingThemeKey = themeKey;
                int fill = KeyboardTheme.withAlpha(theme.background, theme.isDark ? 0xba : 0xcc);
                int stroke = KeyboardTheme.withAlpha(theme.text, theme.isDark ? 0x2c : 0x1c);
                readingChipBackground.setColor(fill);
                readingChipBackground.setStroke(Math.max(1, Math.round(0.75f * getResources().getDisplayMetrics().density)), stroke);
                composingReading.setTextColor(KeyboardTheme.readableText(theme.text, theme.background));
            }
        }
        if (!android.text.TextUtils.equals(composingReading.getText(), activeComposingReading)) {
            composingReading.setText(activeComposingReading);
        }
        int maxWidth = Math.max(dp(80), hostWidth - dp(16));
        composingReading.setMaxWidth(maxWidth);
        composingReading.measure(
                MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int width = Math.max(dp(28), Math.min(maxWidth, composingReading.getMeasuredWidth()));
        int height = Math.max(dp(26), composingReading.getMeasuredHeight());

        getWindowVisibleDisplayFrame(displayFrame);
        getLocationOnScreen(anchorPosition);
        int left = anchorPosition[0] + dp(8);
        int top = anchorPosition[1] - height - dp(4);
        if (displayFrame.width() > dp(16) && displayFrame.height() > height + dp(8)) {
            left = Math.max(displayFrame.left + dp(4),
                    Math.min(left, displayFrame.right - dp(4) - width));
            top = Math.max(displayFrame.top + dp(4), top);
        }
        int offsetX = left - anchorPosition[0];
        int offsetY = top - anchorPosition[1] - hostHeight;
        try {
            if (!composingPopup.isShowing()) {
                composingPopup.setWidth(width);
                composingPopup.setHeight(height);
                composingPopup.showAsDropDown(this, offsetX, offsetY, POPUP_LEFT);
            } else if (offsetX != lastOverlayX || offsetY != lastOverlayY
                    || width != lastOverlayWidth || height != lastOverlayHeight) {
                composingPopup.update(this, offsetX, offsetY, width, height);
            }
            lastOverlayX = offsetX;
            lastOverlayY = offsetY;
            lastOverlayWidth = width;
            lastOverlayHeight = height;
        } catch (WindowManager.BadTokenException | IllegalStateException unavailableWindow) {
            dismissComposingOverlay();
        }
    }

    void applyHeight(int heightPx) {
        LayoutParams candidateParams = (LayoutParams) candidateBar.getLayoutParams();
        if (candidateParams != null && candidateParams.height != heightPx) {
            candidateParams.height = heightPx;
            candidateBar.setLayoutParams(candidateParams);
        }
        ViewGroup.LayoutParams toolbarParams = toolbarRow.getLayoutParams();
        if (toolbarParams != null && toolbarParams.height != heightPx) {
            toolbarParams.height = heightPx;
            toolbarRow.setLayoutParams(toolbarParams);
        }
        ViewGroup.LayoutParams headerParams = getLayoutParams();
        if (headerParams != null && headerParams.height != heightPx) {
            headerParams.height = heightPx;
            setLayoutParams(headerParams);
        }
        if (expandedHeaderTitle != null) {
            LayoutParams titleParams = (LayoutParams) expandedHeaderTitle.getLayoutParams();
            if (titleParams != null && titleParams.height != heightPx) {
                titleParams.height = heightPx;
                expandedHeaderTitle.setLayoutParams(titleParams);
            }
        }
    }

    void showExpandedTitle(OfflineImeService.Mode mode, String input, String reading, int count,
                           KeyboardTheme theme, int heightPx) {
        dismissComposingOverlay();
        clearExpandedTitle();
        LinearLayout titleRow = new KeyTouchRow(getContext());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = new TextView(getContext());
        String title = mode == OfflineImeService.Mode.ENGLISH ? "English suggestions"
                : mode == OfflineImeService.Mode.STROKE ? "笔画候选"
                : input.isEmpty() && count > 0 ? "下一词建议" : "中文候选词";
        heading.setText(reading.isEmpty() ? title
                : getContext().getString(R.string.candidate_title_with_reading, title, reading));
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setTextSize(13.5f);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setTextColor(theme.text);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(12), 0, dp(12), 0);
        heading.setContentDescription(heading.getText());
        titleRow.addView(heading, new LinearLayout.LayoutParams(0, -1, 1f));

        TextView countLabel = new TextView(getContext());
        countLabel.setText(getContext().getString(R.string.candidate_count, count));
        countLabel.setTextSize(12);
        countLabel.setTextColor(theme.toolbarIcon);
        countLabel.setGravity(Gravity.CENTER);
        countLabel.setContentDescription("共" + count + "个候选词");
        titleRow.addView(countLabel, new LinearLayout.LayoutParams(dp(64), -1));

        addView(titleRow, new LayoutParams(-1, heightPx, Gravity.TOP));
        expandedHeaderTitle = titleRow;
    }

    void clearExpandedTitle() {
        if (expandedHeaderTitle != null) {
            removeView(expandedHeaderTitle);
            expandedHeaderTitle = null;
        }
    }

    void resetForRowsRemoved() {
        cancelCandidateTouch();
        dismissComposingOverlay();
        clearExpandedTitle();
        renderedCandidateWords = null;
        renderedCandidateMode = null;
        renderedCandidateSurfaceKey = "";
    }

    void cancelCandidateTouch() {
        candidateTouched = false;
        candidateRefreshPending = false;
    }

    void bindCandidates(OfflineImeService.Mode mode, String input, String reading, List<PinyinDictionary.Entry> words,
                        int candidatePage, boolean candidateSurfaceReady,
                        boolean candidateFirstFramePending, long styleRevision, String surfaceKey) {
        if (host == null) return;
        KeyboardTheme theme = host.theme();
        activeComposingReading = reading == null ? "" : reading;

        boolean candidateInputChanged = !input.equals(renderedCandidateInput);
        List<PinyinDictionary.Entry> displayWords = !candidateSurfaceReady && words.isEmpty()
                && candidateFirstFramePending && !input.isEmpty()
                && renderedCandidateInput != null && !renderedCandidateInput.isEmpty()
                && mode == renderedCandidateMode && renderedCandidateWords != null
                && !renderedCandidateWords.isEmpty()
                ? renderedCandidateWords : words;
        boolean candidateEntriesChanged = displayWords != renderedCandidateWords;
        boolean candidateSurfaceChanged = !sameCandidateWords(displayWords, renderedCandidateWords)
                || mode != renderedCandidateMode
                || candidateInputChanged
                || candidateSurfaceReady != renderedCandidateReady
                || styleRevision != renderedCandidateStyleRevision
                || candidatePage != renderedCandidatePage
                || !surfaceKey.equals(renderedCandidateSurfaceKey);
        boolean settledCandidateChange = candidateSurfaceReady && !displayWords.isEmpty()
                && (renderedCandidateWords == null || renderedCandidateWords.isEmpty()
                || !displayWords.get(0).word.equals(renderedCandidateWords.get(0).word))
                && candidatePage == renderedCandidatePage
                && KeyFeedback.get(getContext()).quietFor(120)
                && android.animation.ValueAnimator.areAnimatorsEnabled();
        renderedCandidateInput = input;
        boolean typing = !input.isEmpty() || !words.isEmpty();

        if (candidateSurfaceChanged) {
            bindingCandidateStrip = true;
            int previousCount = visibleCandidateIndexes.size();
            visibleCandidateIndexes.clear();
            int pageSize = host.candidatePageSize();
            int page = Math.min(candidatePage, CandidatePaging.pageCount(displayWords.size(), pageSize) - 1);
            nextCandidateStripIndex = page * pageSize;
            candidatePageStart = nextCandidateStripIndex;
            activeStyleRevision = styleRevision;
            int visibleEstimate = Math.max(8, Math.min(24,
                    KeyboardPlacement.width(getContext(), host.settings()) / 42));
            int initialCount = candidateInputChanged || candidatePage != renderedCandidatePage
                    ? visibleEstimate : Math.max(visibleEstimate, previousCount);
            appendCandidateStripBatch(displayWords, mode, candidateSurfaceReady, initialCount);
            for (int i = visibleCandidateIndexes.size(); i < candidatePool.size(); i++) {
                CandidateSlot slot = candidatePool.get(i);
                slot.entry = slot.pressedEntry = null;
                slot.candidateIndex = -1;
                slot.selectable = false;
                if (slot.view.getVisibility() != GONE) slot.view.setVisibility(GONE);
            }
            int expandThemeKey = theme.toolbarIcon * 31 + theme.function * 17 + theme.accent;
            if (styledExpandThemeKey != expandThemeKey) {
                styledExpandThemeKey = expandThemeKey;
                expandCandidates.setColorFilter(theme.toolbarIcon, PorterDuff.Mode.SRC_IN);
                GradientDrawable pressedBg = new GradientDrawable();
                pressedBg.setColor(blendColor(theme.background, theme.accent, theme.isDark ? 0.22f : 0.10f));
                pressedBg.setCornerRadius(dp(10));
                StateListDrawable states = new StateListDrawable();
                states.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
                expandCandidates.setBackground(states);
            }
            expandCandidates.setVisibility(typing ? VISIBLE : GONE);
            expandCandidates.setEnabled(candidateSurfaceReady);
            boolean showingNextWordPrediction = input.isEmpty() && !displayWords.isEmpty()
                    && (mode == OfflineImeService.Mode.PINYIN || mode == OfflineImeService.Mode.NINE);
            if (expandShowingClose != showingNextWordPrediction) {
                expandShowingClose = showingNextWordPrediction;
                expandCandidates.setImageResource(showingNextWordPrediction
                        ? R.drawable.ic_panel_close : R.drawable.ic_candidate_expand);
            }
            expandCandidates.setContentDescription(showingNextWordPrediction ? "关闭下一词联想" : "展开候选词");
            candidateBar.setVisibility(typing ? VISIBLE : GONE);
            if ((candidateInputChanged || candidatePage != renderedCandidatePage)
                    && candidateScroll.getScrollX() != 0) {
                candidateScroll.scrollTo(0, 0);
            }
            candidateScroll.setVisibility(visibleCandidateIndexes.isEmpty() ? INVISIBLE : VISIBLE);
            candidateScroll.animate().cancel();
            candidateScroll.setAlpha(settledCandidateChange ? 0.88f : 1f);
            if (settledCandidateChange) {
                candidateScroll.animate().alpha(1f).setDuration(70).start();
            }
            renderedCandidateWords = displayWords;
            renderedCandidateMode = mode;
            renderedCandidateReady = candidateSurfaceReady;
            renderedCandidateStyleRevision = styleRevision;
            renderedCandidatePage = candidatePage;
            renderedCandidateSurfaceKey = surfaceKey;
            bindingCandidateStrip = false;
            scheduleCandidateStripAppend();
        } else if (candidateEntriesChanged) {
            for (int i = 0; i < visibleCandidateIndexes.size(); i++) {
                int index = visibleCandidateIndexes.get(i);
                candidatePool.get(i).entry = displayWords.get(index);
            }
            renderedCandidateWords = displayWords;
            scheduleCandidateStripAppend();
        }
        updateComposingOverlay();
    }

    private CandidateSlot createCandidateSlot() {
        TouchTrackingTextView item = new TouchTrackingTextView(getContext());
        CandidateSlot slot = new CandidateSlot(item);
        item.setOnClickListener(view -> {
            if (host != null && slot.selectable && slot.candidateIndex >= 0) {
                host.callback().onCandidateEntry(slot.pressedEntry == null ? slot.entry : slot.pressedEntry);
            }
            slot.pressedEntry = null;
        });
        item.setTouchObserver(event -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) slot.pressedEntry = slot.entry;
            else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) slot.pressedEntry = null;
        });
        item.setLongClickable(false);
        return slot;
    }

    private void appendCandidateStripBatch(List<PinyinDictionary.Entry> words,
                                           OfflineImeService.Mode mode, boolean ready, int count) {
        if (host == null) return;
        KeyboardTheme theme = host.theme();
        boolean nextWordPrediction = renderedCandidateInput.isEmpty() && !words.isEmpty()
                && (mode == OfflineImeService.Mode.PINYIN || mode == OfflineImeService.Mode.NINE);
        int gap = host.candidateGapDp();
        boolean numbers = host.candidateStyle().barNumbers;
        int end = Math.min(words.size(), nextCandidateStripIndex + count);
        while (nextCandidateStripIndex < end) {
            int index = nextCandidateStripIndex++;
            int slotIndex = visibleCandidateIndexes.size();
            visibleCandidateIndexes.add(index);
            CandidateSlot slot;
            if (slotIndex < candidatePool.size()) {
                slot = candidatePool.get(slotIndex);
            } else {
                slot = createCandidateSlot();
                candidatePool.add(slot);
            }
            PinyinDictionary.Entry entry = words.get(index);
            String word = entry.word;
            boolean first = index == 0;
            String candidateType = mode == OfflineImeService.Mode.ENGLISH ? "英文联想词 "
                    : nextWordPrediction ? "下一词建议 " : "候选词 ";
            slot.entry = entry;
            slot.selectable = ready;
            bindCandidateSlot(slot, index, word,
                    entry.emojiSuggestion ? "表情 " + EmojiCatalog.get(getContext()).description(word)
                            : (first ? "首选" : "") + candidateType + word, first, theme, gap,
                    numbers ? index - candidatePageStart + 1 : 0);
            slot.view.setEnabled(ready);
        }
    }

    private void scheduleCandidateStripAppend() {
        if (host == null || bindingCandidateStrip || candidateStripAppendPosted || host.isCandidateListShown()
                || renderedCandidateWords == null
                || nextCandidateStripIndex >= renderedCandidateWords.size()) return;
        candidateStripAppendPosted = true;
        candidateScroll.post(() -> {
            candidateStripAppendPosted = false;
            if (bindingCandidateStrip || host.isCandidateListShown() || renderedCandidateWords == null
                    || candidateScroll.getVisibility() != VISIBLE
                    || candidateScroll.getWidth() == 0
                    || nextCandidateStripIndex >= renderedCandidateWords.size()) return;
            View content = candidateScroll.getChildAt(0);
            if (content == null || content.getWidth() - candidateScroll.getScrollX()
                    - candidateScroll.getWidth() > dp(96)) return;
            appendCandidateStripBatch(renderedCandidateWords, renderedCandidateMode,
                    renderedCandidateReady, 8);
        });
    }

    private void bindCandidateSlot(CandidateSlot slot, int candidateIndex, String word,
                                   String description, boolean first, KeyboardTheme theme, int gap,
                                   int number) {
        slot.candidateIndex = candidateIndex;
        slot.word = word;
        if (number > 0) description = number + "，" + description;
        if (!description.equals(slot.description)) {
            slot.view.setContentDescription(description);
            slot.description = description;
        }
        CandidateTextStyle style = host.candidateStyle();
        int fontSp = style.barFontSp;
        int heightDp = host.candidateHeightDp();
        int foreground = theme.text;
        if (!slot.hasStyle || !word.equals(slot.styledWord) || first != slot.styledFirst
                || foreground != slot.styledForeground || theme.text != slot.styledText
                || theme.key != slot.styledKey || theme.accent != slot.styledAccent
                || theme.function != slot.styledFunction
                || Math.round(theme.radius) != slot.styledRadius
                || fontSp != slot.styledFont || heightDp != slot.styledHeight
                || number != slot.styledNumber || activeStyleRevision != slot.styledRevision) {
            applyCandidateStyle(slot.view, word, first, theme, style, number, false);
            slot.styledWord = word;
            slot.styledFirst = first;
            slot.styledForeground = foreground;
            slot.styledText = theme.text;
            slot.styledKey = theme.key;
            slot.styledAccent = theme.accent;
            slot.styledFunction = theme.function;
            slot.styledRadius = Math.round(theme.radius);
            slot.styledFont = fontSp;
            slot.styledHeight = heightDp;
            slot.styledNumber = number;
            slot.styledRevision = activeStyleRevision;
            slot.hasStyle = true;
        }
        if (slot.view.getVisibility() != VISIBLE) slot.view.setVisibility(VISIBLE);
        if (slot.gap != gap) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -1);
            params.setMargins(0, 0, 0, 0);
            slot.view.setLayoutParams(params);
            slot.gap = gap;
        }
        if (slot.view.getParent() == null) candidates.addView(slot.view);
    }

    /** Shared cell styling for both live candidate surfaces and their settings previews. */
    static void applyCandidateStyle(TextView item, String word, boolean first, KeyboardTheme theme,
                                    CandidateTextStyle style, int number, boolean expanded) {
        float density = item.getResources().getDisplayMetrics().density;
        int length = word.codePointCount(0, word.length());
        int paddingDp = expanded ? style.pagePaddingDp : style.barPaddingDp;
        if (!expanded && (length == 2 || length == 3) && Character.isIdeographic(word.codePointAt(0))) {
            paddingDp = Math.max(5, paddingDp - (length == 2 ? 4 : 5));
        }
        int padding = Math.round(paddingDp * density);
        // Reset the bound on recycled cells. The expanded grid measures its own widths.
        int screen = item.getResources().getDisplayMetrics().widthPixels;
        item.setMaxWidth(!expanded && length > 4 ? Math.max(Math.round(108 * density), screen * 2 / 5)
                : Integer.MAX_VALUE);
        String marker = number > 0 ? number + " " : "";
        SpannableString label = new SpannableString(marker + word);
        if (!marker.isEmpty()) {
            label.setSpan(new RelativeSizeSpan(CandidateTextStyle.NUMBER_SCALE), 0, marker.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        item.setSingleLine(true);
        item.setText(label);
        style.applyTextSize(item, expanded);
        item.setTypeface(style.typeface(first, expanded));
        item.setIncludeFontPadding(false);
        boolean accent = first && style.accentFirst(expanded);
        item.setTextColor(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_pressed}, new int[]{}},
                new int[]{theme.candidateForeground(accent, true), theme.candidateForeground(accent, false)}));
        item.setGravity(Gravity.CENTER);
        int vertical = expanded ? Math.round(2 * density) : 0;
        item.setPadding(padding, vertical, padding, vertical);
        item.setEllipsize(expanded ? style.pageEllipsize : android.text.TextUtils.TruncateAt.END);
        item.setMinWidth(expanded ? 0 : Math.round(34 * density));
        item.setMinHeight(expanded ? 0 : Math.round(style.barHeight(item.getContext()) * density));
        int divider = KeyboardTheme.withAlpha(theme.text, theme.isDark ? 0x26 : 0x1a);
        int pressed = theme.candidatePressedBackground;
        int highlight = accent ? theme.candidateHighlight : Color.TRANSPARENT;
        int indicator = accent ? KeyboardTheme.withAlpha(theme.accent, 0xc8) : Color.TRANSPARENT;
        item.setBackground(new CandidateCellDrawable(divider, pressed, highlight, indicator, accent, expanded, density));
    }

    private static boolean sameCandidateWords(List<PinyinDictionary.Entry> left,
                                              List<PinyinDictionary.Entry> right) {
        if (left == right) return true;
        if (left == null || right == null || left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            if (!Objects.equals(left.get(i).word, right.get(i).word)) return false;
        }
        return true;
    }

    static int blendColor(int base, int overlay, float amount) {
        int alpha = Math.round(255 * amount);
        int red = ((base >> 16) & 0xff) * (255 - alpha) / 255
                + ((overlay >> 16) & 0xff) * alpha / 255;
        int green = ((base >> 8) & 0xff) * (255 - alpha) / 255
                + ((overlay >> 8) & 0xff) * alpha / 255;
        int blue = (base & 0xff) * (255 - alpha) / 255
                + (overlay & 0xff) * alpha / 255;
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
