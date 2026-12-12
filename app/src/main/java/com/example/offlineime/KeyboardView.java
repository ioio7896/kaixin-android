package com.example.offlineime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.graphics.Insets;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.GridLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;

/** 无外部依赖的键盘 View，便于输入法进程快速启动。 */
public final class KeyboardView extends LinearLayout {
    private static final int HEADER_HEIGHT_DP = 48;
    private static final int CANDIDATE_HEIGHT_DP = HEADER_HEIGHT_DP;
    private static final int TOOL_BUTTON_SIZE_DP = 48;
    private static final String ENGLISH_SWIPE_LETTERS = "qwertyuiopasdfghjklzxcvbnm";
    private static final String ENGLISH_SWIPE_SYMBOLS = "1234567890@#$%&-+()!?'\"/,.";
    private static final String PINYIN_SWIPE_SYMBOLS = "1234567890@#￥%&-+()！？；：“”、";
    static final String[] NINE_IDLE_SYMBOLS = {"，", "。", "？", "！", "、", "：", "；", "……"};
    static final String[][] NINE_KEY_LABELS = {
            {"1\n@/.", "2\nABC", "3\nDEF"},
            {"4\nGHI", "5\nJKL", "6\nMNO"},
            {"7\nPQRS", "8\nTUV", "9\nWXYZ"}
    };
    public interface Callback {
        void onKey(String key);
        void onTouchKey(String key, TouchCorrectionModel.Sample sample);
        void onCandidate(int index);
        void onCandidateEntry(PinyinDictionary.Entry entry);
        void onCandidatePage(int delta);
        void onCandidateExpand();
        void onDismissNextWordPrediction();
        void onMode(OfflineImeService.Mode mode);
    }

    private final Callback callback;
    private final ArrayList<KeyButton> letterButtons = new ArrayList<>();
    private boolean dark;
    private int candidatePage;
    private final Handler interactionHandler = new Handler(Looper.getMainLooper());
    private KeyboardTheme theme;
    /** Candidate words and toolbar share one fixed-height header row. */
    private final CandidateHeaderView header;
    private final LinearLayout toolbarRow;
    private ScrollView ninePathScroll;
    private LinearLayout ninePathPanel;
    private String renderedNinePathInput;
    private int renderedNineFocusStart = -1;
    private boolean ninePathTouched;
    private RoundedCardPopup activeMenu;
    private ScrollView expandedCandidatesScroll;
    private List<PinyinDictionary.Entry> expandedCandidateWords = java.util.Collections.emptyList();
    private String expandedCandidateKey = "";
    private long expandedCandidateStyleRevision = -1;
    private boolean expandedCandidatesTouched;
    private boolean expandedPageRefreshPending;
    private boolean candidateListShown;
    private final TextView composing = new TextView(getContext());
    private final ArrayList<NinePathSlot> ninePathChoicePool = new ArrayList<>();
    private final java.util.ArrayDeque<TextView> symbolTilePool = new java.util.ArrayDeque<>();
    private int symbolTilePoolKey = Integer.MIN_VALUE;
    private HandwritingPanel handwritingPanel;
    private boolean handwritingFullscreen;
    private int baseLeftPadding;
    private int baseTopPadding;
    private int baseRightPadding;
    private int baseBottomPadding;
    private int safeBottomInset;
    private int preferredMinHeight;
    private boolean clipboardPanelShown;
    private ClipboardPanel clipboardPanel;
    private boolean browsingPanelExpanded;
    private View keyboardOverflowSpace;
    private EditorPanelView editorPanel;
    private VoicePanelView voicePanel;
    private boolean voiceHoldActive;
    private boolean floatingLandscape;
    private boolean hardwareCompactMode;
    private String activeToolbarAction = "";
    private OfflineImeService.Mode toolbarKeyboardMode = OfflineImeService.Mode.PINYIN;
    private String renderedKeyboardKey;
    private final ArrayList<KeyButton> qwertyLetters = new ArrayList<>();
    private final ArrayList<KeyButton> editorActionKeys = new ArrayList<>();
    private final ArrayList<KeyButton> qwertyShifts = new ArrayList<>();
    private KeyButton tabletCapsKey;
    private int typingRowCount;
    private int typingCapRows;
    private final float[] typingRowWeights = new float[6];
    private String toolbarRenderKey;
    private final android.content.SharedPreferences renderSettings;
    private long styleRevision;
    private CandidateTextStyle candidateTextStyle;
    private long candidateTextStyleRevision = -1;
    private long renderedWordStatusStyle = -1;
    private String renderedWordStatus = "";
    private String renderedSurfaceKey = "";
    private boolean settingsListenerRegistered;
    private boolean keyLayoutRefreshPending;
    private OfflineImeService.Mode renderedKeyboardMode;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener renderSettingsListener = (prefs, name) -> {
        if (name == null || name.startsWith("toolbar") || name.equals(KeyboardTheme.PREF_SKIN) || name.equals("dark")
                || name.equals("high_contrast") || name.startsWith("key_") || name.equals("keyboard_height")
                || name.startsWith("custom_bg_")
                || name.startsWith("one_hand") || name.startsWith("floating") || name.startsWith("tablet_") || name.startsWith("split_") || name.startsWith("hw_keyboard_") || name.equals("appearance_mode") || name.equals("privacy_mode")
                || CandidateTextStyle.affects(name) || name.equals("candidate_count")
                || name.equals("pinyin_scheme") || name.equals("emoji_legacy_markers")
                || name.equals("show_mode") || name.equals("show_composing")
                || name.startsWith("nine_key_") || name.startsWith("qwerty_")) styleRevision++;
    };

    private static final class NinePathSlot {
        final TouchTrackingTextView view;
        String label = "";
        String action = "", pressedAction;
        String description = "";
        int textColor;
        int backgroundColor;
        boolean selected;
        boolean hasStyle;
        boolean quickSymbol;

        NinePathSlot(TouchTrackingTextView view) { this.view = view; }
    }

    public KeyboardView(Context context) {
        this(context, requireService(context));
    }

    static OfflineImeService requireService(Context context) {
        if (context instanceof OfflineImeService) return (OfflineImeService) context;
        throw new IllegalArgumentException("The keyboard must be hosted by OfflineImeService");
    }

    public KeyboardView(Context context, Callback callback) {
        super(context);
        renderSettings = SettingsRepository.preferences(context);
        setMotionEventSplittingEnabled(true);
        this.callback = callback;
        setOrientation(VERTICAL);
        setPadding(dp(5), 0, dp(5), dp(5));
        baseLeftPadding = getPaddingLeft();
        baseTopPadding = getPaddingTop();
        baseRightPadding = getPaddingRight();
        baseBottomPadding = getPaddingBottom();
        // IME windows are edge-to-edge on some OEMs (notably Vivo). Keep content out
        // of navigation/gesture regions, but do not use the IME inset itself: inside
        // an IME window it can describe the whole keyboard and cause double padding.
        setOnApplyWindowInsetsListener((v, insets) -> {
            int safeLeft;
            int safeTop = 0;
            int safeRight;
            int safeBottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                Insets mandatory = insets.getInsets(WindowInsets.Type.mandatorySystemGestures());
                Insets tappable = insets.getInsets(WindowInsets.Type.tappableElement());
                safeLeft = Math.max(nav.left, mandatory.left);
                safeRight = Math.max(nav.right, mandatory.right);
                safeBottom = Math.max(Math.max(nav.bottom, mandatory.bottom), tappable.bottom);
                if (handwritingFullscreen) {
                    safeTop = insets.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
                }
            } else {
                safeLeft = insets.getSystemWindowInsetLeft();
                safeRight = insets.getSystemWindowInsetRight();
                safeBottom = insets.getSystemWindowInsetBottom();
                if (handwritingFullscreen) safeTop = insets.getSystemWindowInsetTop();
            }
            safeBottomInset = safeBottom;
            setPadding(baseLeftPadding + safeLeft, baseTopPadding + safeTop,
                    baseRightPadding + safeRight, baseBottomPadding + safeBottom);
            return insets;
        });
        // Insets are applied explicitly above. Keeping this false prevents Android
        // from applying the same inset a second time on 3-button navigation.
        setFitsSystemWindows(false);
        post(this::requestApplyInsets);
        composing.setGravity(Gravity.CENTER_VERTICAL);
        composing.setTextSize(15);
        composing.setPadding(dp(12), 0, dp(12), 0);
        header = new CandidateHeaderView(context, new CandidateHeaderView.Host() {
            @Override public Callback callback() { return callback; }
            @Override public KeyboardTheme theme() { return theme; }
            @Override public android.content.SharedPreferences settings() { return renderSettings; }
            @Override public CandidateTextStyle candidateStyle() { return KeyboardView.this.candidateStyle(); }
            @Override public int candidateHeightDp() { return KeyboardView.this.candidateHeightDp(); }
            @Override public int candidateGapDp() { return SettingsRepository.integer(renderSettings, "key_gap", KeyboardTheme.DEFAULT_GAP); }
            @Override public int candidatePageSize() {
                return CandidatePaging.pageSize(SettingsRepository.integer(renderSettings, "candidate_count", 6));
            }
            @Override public boolean isCandidateListShown() { return candidateListShown; }
            @Override public void requestPendingRefresh() {
                ((OfflineImeService) getContext()).refreshPinyinPaths();
            }
        });
        toolbarRow = header.toolbarRow();
        int candidateHeight = candidateHeightDp();
        addView(header, new LayoutParams(-1, dp(candidateHeight)));
        addView(composing, new LayoutParams(-1, dp(30)));
        // The window can measure us before the first posted refresh runs.
        applyLayoutPreferences();
    }

    @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
        long started = ImePerformanceMonitor.start();
        super.dispatchDraw(canvas);
        ImePerformanceMonitor.stage(getContext(), "ui_draw", started, 0, renderedKeyboardMode == OfflineImeService.Mode.NINE);
        ((OfflineImeService) getContext()).onCandidateFrameDrawn(candidateListShown ? expandedCandidateWords : header.renderedCandidateWords());
        ImePerformanceMonitor.firstDraw(getContext());
    }

    public void setDark(boolean dark) { this.dark = dark; }
    public void setHardwareCompactMode(boolean compact) {
        if (hardwareCompactMode == compact) return;
        hardwareCompactMode = compact;
        renderedKeyboardKey = null;
        requestLayout();
    }
    public void setFloatingLandscape(boolean floating) {
        int edgeMargin = KeyboardPlacement.tabletEdgeMargin(getContext(), renderSettings);
        int nextSide = dp((floating ? 8 : 5) + edgeMargin);
        int nextBottom = dp(floating ? 7 : 5);
        if (floatingLandscape == floating && baseLeftPadding == nextSide && baseBottomPadding == nextBottom) return;
        floatingLandscape = floating;
        baseLeftPadding = nextSide;
        baseRightPadding = nextSide;
        baseBottomPadding = nextBottom;
        setPadding(baseLeftPadding, baseTopPadding, baseRightPadding, baseBottomPadding);
        updateSurfaceBackground();
        requestApplyInsets();
        requestLayout();
    }

    private void updateSurfaceBackground() {
        KeyboardTheme current = theme == null ? KeyboardTheme.from(getContext(), dark) : theme;
        android.graphics.Bitmap wallpaper = current.hasCustomBackground
                ? KeyboardBackgroundStore.load(getContext()) : null;
        float density = getResources().getDisplayMetrics().density;
        setBackground(new KeyboardSurfaceDrawable(current, wallpaper, floatingLandscape, density));
        header.setBackgroundColor(wallpaper == null ? Color.TRANSPARENT
                : KeyboardTheme.withAlpha(current.background, 0xeb));
        if (floatingLandscape) {
            setElevation(dp(8));
            setClipToOutline(true);
        } else {
            setElevation(0f);
            setClipToOutline(false);
        }
    }

    /** Renders keyboard surface: solid/wallpaper background, subtle top hairline divider, or floating card. */
    private static final class KeyboardSurfaceDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final android.graphics.Rect wallpaperSource = new android.graphics.Rect();
        private final android.graphics.Path clipPath = new android.graphics.Path();
        private final KeyboardTheme theme;
        private final android.graphics.Bitmap wallpaper;
        private final boolean floating;
        private final float density;

        KeyboardSurfaceDrawable(KeyboardTheme theme, android.graphics.Bitmap wallpaper,
                                boolean floating, float density) {
            this.theme = theme;
            this.wallpaper = wallpaper;
            this.floating = floating;
            this.density = density;
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (floating) {
                float radius = 22f * density;
                rect.set(b);
                clipPath.rewind();
                clipPath.addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW);
                int save = canvas.save();
                canvas.clipPath(clipPath);
                if (wallpaper != null && !wallpaper.isRecycled()) {
                    KeyboardBackgroundStore.drawCenterCrop(canvas, wallpaper, b,
                            theme.background, theme.customBgDim, paint, wallpaperSource);
                } else {
                    paint.setStyle(android.graphics.Paint.Style.FILL);
                    paint.setColor(theme.background);
                    canvas.drawRect(rect, paint);
                }
                canvas.restoreToCount(save);
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, density));
                paint.setColor(theme.isDark ? 0x38ffffff : 0x26303b49);
                float half = paint.getStrokeWidth() * 0.5f;
                rect.inset(half, half);
                canvas.drawRoundRect(rect, radius - half, radius - half, paint);
                return;
            }
            if (wallpaper != null && !wallpaper.isRecycled()) {
                KeyboardBackgroundStore.drawCenterCrop(canvas, wallpaper, b,
                        theme.background, theme.customBgDim, paint, wallpaperSource);
            } else {
                paint.setStyle(android.graphics.Paint.Style.FILL);
                paint.setColor(theme.background);
                canvas.drawRect(b, paint);
            }
            // Subtle top edge hairline separating keyboard canvas from the host app.
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(theme.topDivider);
            float lineH = Math.max(1f, 0.75f * density);
            canvas.drawRect(b.left, b.top, b.right, b.top + lineH, paint);
        }

        @Override public void getOutline(android.graphics.Outline outline) {
            android.graphics.Rect b = getBounds();
            if (floating) outline.setRoundRect(b, 22f * density);
            else outline.setRect(b);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Unified slot divider drawable for side punctuation rail (no stacked pill boxes). */
    private static final class RailSlotDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final int pressedColor, dividerColor;
        private final boolean showBottomDivider;
        private final float density;
        private boolean pressed;

        RailSlotDrawable(int pressedColor, int dividerColor, boolean showBottomDivider, float density) {
            this.pressedColor = pressedColor;
            this.dividerColor = dividerColor;
            this.showBottomDivider = showBottomDivider;
            this.density = density;
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (pressed) {
                paint.setStyle(android.graphics.Paint.Style.FILL);
                paint.setColor(pressedColor);
                float pad = 2f * density;
                rect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
                canvas.drawRoundRect(rect, 7f * density, 7f * density, paint);
            }
            if (showBottomDivider) {
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setColor(dividerColor);
                paint.setStrokeWidth(Math.max(1f, 0.6f * density));
                float inset = 8f * density;
                float y = b.bottom - paint.getStrokeWidth() * 0.5f;
                canvas.drawLine(b.left + inset, y, b.right - inset, y, paint);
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
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void animatePanelIn(View panel) {
        if (panel == null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        panel.setAlpha(0.84f);
        panel.setTranslationY(dp(4));
        panel.animate().alpha(1f).translationY(0f).setDuration(95L).start();
    }
    public void setCandidatePage(int page) { this.candidatePage = Math.max(0, page); }

    public void refresh(OfflineImeService.Mode mode, boolean shift, String input,
                        List<PinyinDictionary.Entry> words) {
        if (header.isCandidateTouched() && mode == toolbarKeyboardMode) {
            header.markCandidateRefreshPending();
            return;
        }
        candidateListShown = false;
        expandedCandidatesScroll = null;
        expandedCandidateWords = java.util.Collections.emptyList();
        expandedCandidateKey = "";
        expandedCandidatesTouched = false;
        expandedPageRefreshPending = false;
        applyLayoutPreferences(hardwareCompactMode);
        applyCandidateHeaderSizing();
        header.setVisibility(VISIBLE);
        toolbarKeyboardMode = mode;
        activeToolbarAction = mode == OfflineImeService.Mode.NINE ? "9键"
                : mode == OfflineImeService.Mode.STROKE ? "笔画"
                : mode == OfflineImeService.Mode.ENGLISH ? "ABC"
                : mode == OfflineImeService.Mode.SYMBOLS ? "符" : "字";
        android.content.SharedPreferences settings = renderSettings;
        OfflineImeService service = (OfflineImeService) getContext();
        boolean typing = !input.isEmpty() || !words.isEmpty();
        // Only explicitly entered word creation uses the separate draft row.
        showWordCreationStatus(service.wordCreationStatus());
        header.bindCandidates(mode, input, composingReading(input), words, candidatePage,
                service.candidateSurfaceReady(), service.candidateFirstFramePending(),
                styleRevision, renderedSurfaceKey);
        // 空候选时保持干净留白；离线隐私说明放在设置页，不占用键盘空间。
        if (!typing) addIconToolbar();
        // 候选栏直接占用工具栏的固定位置，两者高度一致，输入时键区不跳动。
        header.setToolbarVisibility(!typing && (settings.getBoolean("toolbar", true) || KeyboardPlacement.floating(getContext(), settings)) ? VISIBLE : GONE);
        // Candidate completions can arrive between DOWN and UP. Keep the same
        // key instances so an asynchronous repaint cannot cancel that gesture.
        String keyboardKey = mode.name() + ':' + renderedSurfaceKey + ':' + service.editorLayoutKind()
                + ':' + (mode == OfflineImeService.Mode.ENGLISH && service.englishWordMode())
                + ':' + hardwareCompactMode;
        if (keyboardKey.equals(renderedKeyboardKey)) {
            updateKeyLabels(shift, service);
            renderPinyinPaths(mode, input);
            return;
        }
        if (renderedKeyboardKey != null && service.keyInputOrder().hasPending()) {
            keyLayoutRefreshPending = true;
            return;
        }
        removeRows();
        if (hardwareCompactMode) {
            addHardwareStatusBar(mode);
        } else if (mode == OfflineImeService.Mode.PINYIN) {
            addQwertyStyle(false);
        } else if (mode == OfflineImeService.Mode.NINE) {
            addNineStyle();
        } else if (mode == OfflineImeService.Mode.STROKE) {
            addStrokeStyle();
        } else if (mode == OfflineImeService.Mode.ENGLISH) {
            addQwertyStyle(true);
        } else {
            addNumericStyle();
        }
        if (!hardwareCompactMode && KeyboardPlacement.floating(getContext(), renderSettings)) {
            addFloatingControlBar();
        }
        renderedKeyboardKey = keyboardKey;
        renderedKeyboardMode = mode;
        updateKeyLabels(shift, service);
        renderPinyinPaths(mode, input);
    }

    private void updateKeyLabels(boolean shift, OfflineImeService service) {
        boolean capsLocked = service.capsLockEnabled();
        if (!qwertyShifts.isEmpty()) {
            for (KeyButton shiftKey : qwertyShifts) shiftKey.setShiftState(shift, capsLocked);
            for (KeyButton letter : qwertyLetters) letter.setLetterUppercase(shift);
        }
        if (tabletCapsKey != null) tabletCapsKey.setCapsLockState(capsLocked);
        String action = service.editorActionLabel();
        for (KeyButton key : editorActionKeys) key.setActionCaption(action);
    }

    void showWordCreationStatus(String value) {
        if (value == null || value.isEmpty()) {
            if (composing.getVisibility() != GONE) composing.setVisibility(GONE);
            return;
        }
        if (value.equals(renderedWordStatus) && styleRevision == renderedWordStatusStyle) {
            if (composing.getVisibility() != VISIBLE) composing.setVisibility(VISIBLE);
            return;
        }
        renderedWordStatus = value; renderedWordStatusStyle = styleRevision;
        composing.setText(value); composing.setTextColor(theme.accent); composing.setTextSize(13);
        composing.setMaxLines(2); composing.setEllipsize(android.text.TextUtils.TruncateAt.END);
        composing.setBackground(roundRect(blendColor(theme.key, theme.accent, dark ? 0.18f : 0.07f), 10));
        composing.setLayoutParams(new LayoutParams(-1, dp(42)));
        composing.setContentDescription(value + "，点击打开造词操作");
        composing.setOnClickListener(view -> callback.onKey("造词菜单"));
        composing.setVisibility(VISIBLE);
    }

    void showWordMenu(RoundedCardPopup menu) {
        showCardMenu(composing.getVisibility() == VISIBLE ? composing : header, menu);
    }

    private void showPinyinEditMenu(View anchor, String path) {
        OfflineImeService service = (OfflineImeService) getContext();
        String raw = service.pinyinRawInput();
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "编辑拼音", theme);
        for (PinyinPathEditor.Segment segment : service.pinyinSegments()) {
            menu.item(service.pinyinDisplayReading(segment), null, null,
                    service.pinyinSegmentFocused(segment), false, () -> {
                        if (raw.equals(service.pinyinRawInput()))
                            showSyllableChoiceMenu(anchor, raw, segment.start);
                    });
        }
        menu.divider();
        menu.item("原文上屏", "直接输入字母或九宫格数字", null, false, false, () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("原文上屏"); });
        if (service.pinyinPathLocked()) menu.item("取消读音限定", "保留已输入的拼音", null,
                false, false, () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("选择路径:自动"); });
        menu.item("只解锁当前音节", "其他已确认读音保持不变", null, false, false,
                () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("解锁当前音节"); });
        menu.item("删除当前音节", null, null, false, true,
                () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("删除当前音节"); });
        showCardMenu(anchor, menu);
    }

    private void showSyllableChoiceMenu(View anchor, String raw, int start) {
        OfflineImeService service = (OfflineImeService) getContext();
        if (!raw.equals(service.pinyinRawInput())) return;
        callback.onKey("编辑音节:" + raw + ":" + start);
        PinyinPathEditor.Segment segment = service.focusedPinyinSegment();
        if (segment == null || segment.start != start) return;
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "选择读音 · " + service.pinyinDisplayReading(segment), theme);
        for (String reading : service.pinyinSyllableChoices(segment)) {
            menu.item(reading, null, null, service.pinyinReadingSelected(segment, reading), false, () -> {
                if (raw.equals(service.pinyinRawInput()))
                    callback.onKey("选择音节:" + raw + ":" + segment.start + ":" + segment.end + ":" + reading);
            });
        }
        menu.divider();
        if (service.pinyinPathLocked()) menu.item("取消读音限定", null, null, false, false,
                () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("选择路径:自动"); });
        menu.item("只解锁此音节", null, null, false, false,
                () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("解锁当前音节"); });
        menu.item("删除此音节", null, null, false, true,
                () -> { if (raw.equals(service.pinyinRawInput())) callback.onKey("删除当前音节"); });
        showCardMenu(anchor, menu);
    }

    private void showCardMenu(View anchor, RoundedCardPopup menu) {
        if (activeMenu != null) activeMenu.dismiss();
        ninePathTouched = false;
        activeMenu = menu;
        menu.onDismiss(() -> {
            if (activeMenu == menu) activeMenu = null;
            if (candidateListShown) post(() -> ((OfflineImeService) getContext()).refreshPinyinPaths());
        });
        menu.show(anchor);
    }

    private void activatePathAction(View anchor, String action) {
        if (action == null || action.isEmpty()) return;
        if (action.startsWith("更多音节:")) {
            String[] parts = action.substring("更多音节:".length()).split(":", 2);
            if (parts.length == 2) {
                try { showSyllableChoiceMenu(anchor, parts[0], Integer.parseInt(parts[1])); }
                catch (NumberFormatException ignored) { }
            }
        } else if (action.startsWith("编辑音节:") && (candidateListShown
                || !((OfflineImeService) getContext()).nineKeyMode())) {
            String[] parts = action.substring("编辑音节:".length()).split(":", 2);
            if (parts.length == 2) {
                try { showSyllableChoiceMenu(anchor, parts[0], Integer.parseInt(parts[1])); }
                catch (NumberFormatException ignored) { }
            }
        } else callback.onKey(action);
    }

    private void addNumericStyle() {
        addKeyboardOverflowSpace();
        typingRowCount = 1;
        typingCapRows = 4;
        typingRowWeights[0] = 1f;
        String kind = ((OfflineImeService) getContext()).editorLayoutKind();
        boolean phone = "phone".equals(kind);
        boolean signed = kind.startsWith("signed");
        boolean number = signed || "number".equals(kind) || "decimal".equals(kind);
        String secondAction = signed ? "-" : "符号";
        String thirdAction = number ? (signed ? "符号" : "") : "空格";
        String bottomLeft = "返回";
        String bottomRight = number && !kind.contains("decimal") ? "" : ".";
        if (phone) { bottomLeft = "*"; bottomRight = "#"; thirdAction = "返回"; }
        else if ("date".equals(kind)) { bottomRight = "/"; thirdAction = "-"; }
        else if ("time".equals(kind)) { bottomRight = ":"; thirdAction = ""; }
        else if ("datetime".equals(kind)) { bottomRight = ":"; secondAction = "/"; thirdAction = "-"; }

        int bottomRowHeight = unifiedBottomKeyHeight();
        // Balanced five-column proportion (0.85 : 3.0 : 0.95): generous left symbol strip
        // with smooth vertical scroll, centered 3x4 digit pad (0 stays aligned with 2/5/8),
        // and right control column where Enter expands to fill empty slots cleanly.
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        String[] sideSymbols = {"+", "-", "%", "/", "×", "÷", "=", "(", ")", ":", "@", "#"};
        if (phone) sideSymbols = new String[]{"+", "-", "*", "#", "(", ")", ",", ";"};
        else if ("date".equals(kind)) sideSymbols = new String[]{"/", "-", ".", "符号", ":", "年", "月", "日"};
        else if ("time".equals(kind)) sideSymbols = new String[]{":", ".", "/", "符号", "-", "时", "分"};
        else if ("datetime".equals(kind)) sideSymbols = new String[]{"/", "-", ":", "符号", ".", "年", "月", "日"};
        ScrollView symbols = createScrollableSymbolColumn(sideSymbols, 4, bottomRowHeight);

        LinearLayout grid = new LinearLayout(getContext());
        grid.setOrientation(VERTICAL);
        addNumericGridRow(grid, new String[]{"1", "2", "3"}, phone, 0);
        addNumericGridRow(grid, new String[]{"4", "5", "6"}, phone, 0);
        addNumericGridRow(grid, new String[]{"7", "8", "9"}, phone, 0);
        addNumericGridRow(grid, new String[]{bottomLeft, "0", bottomRight}, phone, bottomRowHeight);

        KeyTouchRow rightControls = new KeyTouchRow(getContext());
        rightControls.setOrientation(VERTICAL);
        addVerticalControlKey(rightControls, "⌫", 0, 1f);
        if (!secondAction.isEmpty()) addVerticalControlKey(rightControls, secondAction, 0, 1f);
        if (!thirdAction.isEmpty()) addVerticalControlKey(rightControls, thirdAction, 0, 1f);
        int mergedRows = (secondAction.isEmpty() ? 1 : 0) + (thirdAction.isEmpty() ? 1 : 0);
        int verticalMargins = 2 * dp(nineKeyVerticalGap());
        // Enter keeps the fixed bottom slot and absorbs the space and margins of any skipped rows.
        int enterBaseHeight = bottomRowHeight + (mergedRows - 1) * verticalMargins;
        addVerticalControlKey(rightControls, "回车", enterBaseHeight, mergedRows);

        boolean mirror = "left".equals(KeyboardPlacement.side(getContext(), renderSettings));
        if (mirror) {
            body.addView(rightControls, new LayoutParams(0, -1, 0.95f));
            body.addView(grid, new LayoutParams(0, -1, 3f));
            body.addView(symbols, new LayoutParams(0, -1, 0.85f));
        } else {
            body.addView(symbols, new LayoutParams(0, -1, 0.85f));
            body.addView(grid, new LayoutParams(0, -1, 3f));
            body.addView(rightControls, new LayoutParams(0, -1, 0.95f));
        }
        addView(body, new LayoutParams(-1, 0, 1f));
    }

    private ScrollView createScrollableSymbolColumn(String[] symbols, int visibleRows, int bottomRowHeight) {
        final int hGap = nineKeyHorizontalGap();
        final int vGap = nineKeyVerticalGap();
        final float density = getResources().getDisplayMetrics().density;
        final LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        int pressedBg = blendColor(theme.function, theme.accent, dark ? 0.28f : 0.16f);
        int dividerColor = KeyboardTheme.withAlpha(theme.text, dark ? 0x20 : 0x16);
        for (int i = 0; i < symbols.length; i++) {
            String symbol = symbols[i];
            boolean fn = isFunctionKey(symbol);
            TouchTrackingTextView b = new TouchTrackingTextView(getContext());
            b.setText(symbol);
            b.setTextSize(fn ? 13 : 17);
            b.setTypeface(theme.keyTypeface());
            b.setTextColor(theme.keyForeground(true, false));
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setIncludeFontPadding(false);
            b.setOpticalCentering(!fn);
            b.setBackground(new RailSlotDrawable(pressedBg, dividerColor, i + 1 < symbols.length, density));
            b.setOnClickListener(v -> callback.onKey(symbol));
            if ("符号".equals(symbol)) b.setContentDescription("打开全部符号面板");
            else b.setContentDescription("输入符号 " + symbol);
            column.addView(b, new LayoutParams(-1, dp(44)));
        }
        ScrollView scroll = new ScrollView(getContext()) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int viewport = MeasureSpec.getSize(heightMeasureSpec);
                int innerViewport = Math.max(0, viewport - 2 * dp(vGap));
                if (innerViewport > 0 && visibleRows > 0) {
                    int defaultSlot = Math.max(dp(38), innerViewport / visibleRows);
                    int remainingHeight = Math.max(0, innerViewport - Math.max(0, bottomRowHeight - 2 * dp(vGap)));
                    int remainingRows = visibleRows - 1;
                    for (int i = 0; i < column.getChildCount(); i++) {
                        int slotH = defaultSlot;
                        if (bottomRowHeight > 0 && i < visibleRows) {
                            int rowHeight = Math.max(dp(36), bottomRowHeight - 2 * dp(vGap));
                            if (remainingRows > 0) {
                                rowHeight = remainingHeight / remainingRows;
                                remainingHeight -= rowHeight;
                                remainingRows--;
                            }
                            slotH = Math.max(dp(32), rowHeight);
                        }
                        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) column.getChildAt(i).getLayoutParams();
                        if (lp.height != slotH) {
                            lp.height = slotH;
                            column.forceLayout();
                        }
                    }
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(14));
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setPadding(dp(hGap), dp(vGap), dp(hGap), dp(vGap));
        scroll.setClipToPadding(false);
        GradientDrawable railCard = new GradientDrawable();
        railCard.setColor(theme.isBorderless()
                ? KeyboardTheme.withAlpha(theme.function, dark ? 0x62 : 0x58) : theme.functionSurface);
        railCard.setCornerRadius(dp(Math.round(theme.radius)));
        if (!theme.isBorderless()) railCard.setStroke(Math.max(1, Math.round(0.6f * density)), theme.keyBorder);
        column.setBackground(railCard);
        column.setClipToOutline(true);
        scroll.setContentDescription("常用符号列表，可上下滑动查看更多");
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private void addVerticalControlKey(LinearLayout parent, String action, int height, float weight) {
        String key = "回车".equals(action) ? ((OfflineImeService) getContext()).editorActionLabel() : action;
        KeyboardTheme current = theme == null ? KeyboardTheme.from(getContext(), dark) : theme;
        boolean space = "空格".equals(action);
        KeyButton button = new KeyButton(getContext(), key, !space, current);
        if ("回车".equals(action)) {
            button.setActionIcon(R.drawable.ic_key_enter, key);
            button.setEmphasized();
            editorActionKeys.add(button);
        } else if ("返回".equals(action)) {
            button.setContentDescription("返回进入数字页前的键盘");
        }
        button.setOnClickListener(v -> callback.onKey(action));
        if (space) button.setTrackpadActions(
                delta -> callback.onKey("移动光标:" + delta), () -> callback.onKey("选择"));
        if ("⌫".equals(action)) enableRepeatDelete(button);
        LayoutParams params = new LayoutParams(-1, height, weight);
        params.setMargins(dp(nineKeyHorizontalGap()), dp(nineKeyVerticalGap()),
                dp(nineKeyHorizontalGap()), dp(nineKeyVerticalGap()));
        parent.addView(button, params);
    }

    private void addNumericGridRow(LinearLayout parent, String[] actions, boolean phone, int height) {
        LinearLayout row = new KeyTouchRow(getContext()); row.setGravity(Gravity.CENTER);
        for (String action : actions) {
            String label = phone && "0".equals(action) ? "+\n0" : action;
            KeyButton button = addKey(row, label, action, 1f, nineKeyHorizontalGap(), nineKeyVerticalGap());
            if (action.isEmpty()) {
                button.setEnabled(false); button.setFocusable(false); button.setVisibility(INVISIBLE);
                button.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            } else if (phone && "0".equals(action)) {
                button.setLongPressOnlyAction(() -> callback.onKey("+"));
                button.setContentDescription("数字 0，长按输入加号");
                AccessibilitySupport.longClick(button, "输入加号");
            } else if ("返回".equals(action)) button.setContentDescription("返回进入数字页前的键盘");
        }
        parent.addView(row, height == 0 ? new LayoutParams(-1, 0, 1f) : new LayoutParams(-1, height));
    }

    private String selectedSymbolCategory = "常用";
    private boolean symbolPanelShown;
    private String symbolPanelSurfaceKey = "";
    private ScrollView symbolContent;
    private LinearLayout symbolGrid;
    private int savedSymbolScroll;
    private int savedEmojiPosition, savedEmojiTop;
    private final java.util.Map<String, TextView> symbolCategoryTabs = new java.util.LinkedHashMap<>();

    public void showSymbols() { showSymbols(selectedSymbolCategory); }

    public void showSymbols(String category) {
        applyLayoutPreferences();
        boolean categoryChanged = !category.equals(selectedSymbolCategory);
        if (symbolPanelShown && renderedSurfaceKey.equals(symbolPanelSurfaceKey)) {
            if (categoryChanged) {
                selectedSymbolCategory = category;
                savedSymbolScroll = 0;
                updateSymbolCategory(category);
            }
            return;
        }
        activeToolbarAction = "符号";
        hideComposingHeader();
        removeRows();
        if (categoryChanged) savedSymbolScroll = 0;
        selectedSymbolCategory = category;
        symbolPanelSurfaceKey = renderedSurfaceKey;
        showSymbolHeader();

        // Left vertical category rail + right symbol grid doubles visible symbol rows
        // compared to stacking two full-width header bars above the grid.
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        ScrollView categoryRail = buildSymbolCategoryRail(category);
        body.addView(categoryRail, new LayoutParams(dp(68), -1));

        symbolContent = new ScrollView(getContext());
        symbolContent.setFillViewport(false);
        symbolContent.setVerticalScrollBarEnabled(false);
        symbolGrid = new LinearLayout(getContext());
        symbolGrid.setOrientation(VERTICAL);
        symbolContent.addView(symbolGrid, new ScrollView.LayoutParams(-1, -2));
        body.addView(symbolContent, new LayoutParams(0, -1, 1f));
        addView(body, new LayoutParams(-1, 0, 1f));
        animatePanelIn(body);
        addBottomMappedFixed(new String[]{"返回", "123", "空格", "⌫"},
                new String[]{"返回符号", "123", "空格", "⌫"}, unifiedBottomKeyHeight());
        symbolPanelShown = true;
        updateSymbolCategory(category);
        if (savedSymbolScroll > 0) {
            ScrollView list = symbolContent;
            int scrollY = savedSymbolScroll;
            list.post(() -> {
                if (list == symbolContent && category.equals(selectedSymbolCategory)) list.scrollTo(0, scrollY);
            });
        }
    }

    private void showSymbolHeader() {
        toolbarRenderKey = null;
        toolbarRow.removeAllViews();
        toolbarRow.setPadding(dp(4), 0, dp(4), 0);
        toolbarRow.setBackgroundColor(Color.TRANSPARENT);
        header.setToolbarVisibility(VISIBLE);
        header.applyHeight(dp(48));
        LinearLayout row = new KeyTouchRow(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        addCompactPanelCell(row, "表情", "表情，点击打开", false, 14, () -> callback.onKey("😊"));
        addCompactPanelCell(row, "符号", "符号，已打开，点击收起", true, 14, () -> callback.onKey("符号"));
        addCompactPanelCell(row, "剪贴板", "剪贴板，点击打开", false, 14, () -> callback.onKey("剪贴板"));
        addCompactPanelCell(row, "返回", "返回键盘", false, 14, () -> callback.onKey("返回符号"));
        toolbarRow.addView(row, new LayoutParams(-1, -1));
    }

    private ScrollView buildSymbolCategoryRail(String selected) {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        symbolCategoryTabs.clear();
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        column.setPadding(dp(2), dp(2), dp(4), dp(2));
        for (String category : SymbolCatalog.CATEGORIES) {
            TextView tab = new TextView(getContext());
            boolean active = category.equals(selected);
            tab.setText(category);
            tab.setTextSize(13);
            tab.setTextColor(active ? theme.accent : theme.text);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setSelected(active);
            tab.setContentDescription(category + "符号" + (active ? "，已选中" : ""));
            tab.setBackground(active
                    ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10)
                    : null);
            tab.setOnClickListener(v -> callback.onKey("符号分类:" + category));
            LayoutParams params = new LayoutParams(-1, dp(40));
            params.setMargins(0, dp(1), 0, dp(1));
            column.addView(tab, params);
            symbolCategoryTabs.put(category, tab);
            if (active) tab.post(() -> scroll.scrollTo(0, Math.max(0, tab.getTop() - dp(40))));
        }
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private void updateSymbolCategory(String category) {
        for (java.util.Map.Entry<String, TextView> entry : symbolCategoryTabs.entrySet()) {
            boolean active = entry.getKey().equals(category);
            TextView tab = entry.getValue();
            tab.setSelected(active);
            tab.setTextColor(active ? theme.accent : theme.text);
            tab.setContentDescription(entry.getKey() + "符号" + (active ? "，已选中" : ""));
            tab.setBackground(active
                    ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10)
                    : null);
        }
        if (symbolContent == null || symbolGrid == null) return;
        int tileStyleKey = theme.text * 31 + theme.key * 17 + theme.accent;
        if (tileStyleKey != symbolTilePoolKey) {
            symbolTilePool.clear();
            symbolTilePoolKey = tileStyleKey;
        } else {
            for (int r = 0; r < symbolGrid.getChildCount(); r++) {
                View rowView = symbolGrid.getChildAt(r);
                if (rowView instanceof LinearLayout) {
                    LinearLayout row = (LinearLayout) rowView;
                    for (int c = row.getChildCount() - 1; c >= 0; c--) {
                        View child = row.getChildAt(c);
                        if (child instanceof TextView && symbolTilePool.size() < 160) {
                            row.removeViewAt(c);
                            symbolTilePool.addLast((TextView) child);
                        }
                    }
                }
            }
        }
        symbolGrid.removeAllViews();
        int gridWidth = Math.max(200, KeyboardPlacement.width(getContext(), renderSettings) - 78);
        int columns = Math.max(5, Math.min(12, gridWidth / 50));
        String[] symbols = SymbolCatalog.values(category);
        if ("最近".equals(category)) {
            String saved = getContext().getSharedPreferences("symbol_recent", Context.MODE_PRIVATE).getString("items", "");
            symbols = saved.isEmpty() ? SymbolCatalog.values("常用") : saved.split("\n");
        }
        for (int start = 0; start < symbols.length; start += columns) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            for (int i = start; i < Math.min(start + columns, symbols.length); i++) {
                String symbol = symbols[i];
                TextView tile = symbolTilePool.pollFirst();
                if (tile == null) {
                    tile = new TextView(getContext());
                    tile.setTextColor(theme.text);
                    tile.setGravity(Gravity.CENTER);
                    tile.setSingleLine(true);
                    android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
                    states.addState(new int[]{android.R.attr.state_pressed},
                            roundRect(blendColor(theme.key, theme.accent, 0.22f), 10));
                    states.addState(new int[]{}, roundRect(theme.key, 10));
                    tile.setBackground(states);
                }
                tile.setText(symbol);
                tile.setTextSize(symbol.codePointCount(0, symbol.length()) > 1 ? 17 : 22);
                tile.setContentDescription("输入符号 " + symbol);
                tile.setOnClickListener(v -> callback.onKey("符号输入:" + symbol));
                LayoutParams cell = new LayoutParams(0, dp(46), 1f);
                cell.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(tile, cell);
            }
            for (int i = symbols.length - start; i < columns && start + columns >= symbols.length; i++)
                row.addView(new View(getContext()), new LayoutParams(0, dp(46), 1f));
            symbolGrid.addView(row, new LayoutParams(-1, dp(50)));
        }
        symbolContent.scrollTo(0, 0);
    }

    private void addIconToolbar() {
        android.content.SharedPreferences settings = renderSettings;
        ToolbarConfig.migrateFormerDefaults(settings);
        boolean toolbarEnabled = settings.getBoolean("toolbar", true) || KeyboardPlacement.floating(getContext(), settings);
        toolbarRow.setVisibility(toolbarEnabled ? VISIBLE : GONE);
        if (!toolbarEnabled) return;
        String preview=((OfflineImeService)getContext()).quickPreview();
        if (preview!=null) {
            toolbarRenderKey=null;
            toolbarRow.removeAllViews();
            TextView chip=new TextView(getContext());
            chip.setText(getContext().getString(R.string.clipboard_quick_label,preview));
            chip.setTextColor(theme.accent);
            chip.setTextSize(15);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(14),0,dp(6),0);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setOnClickListener(v->callback.onKey("剪贴工具:快捷"));
            toolbarRow.addView(chip,new LayoutParams(0,-1,1f));
            TextView close=new TextView(getContext());
            close.setText("×"); close.setTextSize(22); close.setTextColor(theme.text);
            close.setContentDescription("关闭快捷粘贴"); close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v->callback.onKey("剪贴工具:关闭"));
            toolbarRow.addView(close,new LayoutParams(dp(44),-1));
            return;
        }
        String cacheKey = renderedSurfaceKey + ':' + activeToolbarAction + ':' + toolbarKeyboardMode
                + ':' + ((OfflineImeService) getContext()).isNameMode();
        if (cacheKey.equals(toolbarRenderKey)) return;
        List<String> actions = ToolbarConfig.actions(settings);
        toolbarRenderKey = cacheKey;
        toolbarRow.removeAllViews();
        toolbarRow.setPadding(dp(8), 0, dp(8), 0);
        toolbarRow.setBackgroundColor(Color.TRANSPARENT);
        for (String action : actions) addToolbarAction(action);
        if (handwritingPanel == null && (getResources().getConfiguration().screenWidthDp >= 600
                || KeyboardPlacement.floating(getContext(), settings)
                || !"off".equals(KeyboardPlacement.side(getContext(), settings)))) addPlacementHandle();
        if (settings.getBoolean("privacy_mode", false)) {
            TextView privacy = new TextView(getContext()); privacy.setText("隐私"); privacy.setTextColor(theme.accent);
            privacy.setGravity(Gravity.CENTER); privacy.setContentDescription("隐私模式已开启，点击关闭");
            privacy.setOnClickListener(v -> callback.onKey("隐私模式"));
            toolbarRow.addView(privacy, new LayoutParams(dp(48), -1));
        }
        // The dismiss control is always the last cell, separated by a hairline divider.
        if (actions.isEmpty()) {
            toolbarRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        } else {
            View sep = new View(getContext());
            sep.setBackgroundColor(KeyboardTheme.withAlpha(theme.text, dark ? 0x24 : 0x18));
            LayoutParams sepParams = new LayoutParams(Math.max(1, dp(1)), dp(18));
            sepParams.gravity = Gravity.CENTER_VERTICAL;
            sepParams.setMargins(dp(2), 0, dp(4), 0);
            toolbarRow.addView(sep, sepParams);
        }
        addToolbarAction("收起键盘");
    }

    void cancelKeyTouches() {
        voiceHoldActive = false;
        ninePathTouched = false;
        expandedCandidatesTouched = false;
        header.cancelCandidateTouch();
        header.dismissComposingOverlay();
        cancelTouchesIn(this);
    }

    void repositionComposingOverlay() {
        header.repositionComposingOverlay();
    }
    private void cancelTouchesIn(View view) {
        if (view instanceof KeyButton) ((KeyButton) view).cancelTouch();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) cancelTouchesIn(group.getChildAt(i));
        }
    }
    private static final class PlacementIcon extends ImageView {
        PlacementIcon(Context context) { super(context); }
        @Override public boolean performClick() { return super.performClick(); }
    }

    private static final class FloatingDragHandle extends FrameLayout {
        FloatingDragHandle(Context context) { super(context); }
        @Override public boolean performClick() { return super.performClick(); }
    }

    private void addPlacementHandle() {
        PlacementIcon handle = new PlacementIcon(getContext());
        handle.setImageResource(R.drawable.ic_floating_move);
        handle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        handle.setColorFilter(theme.toolbarIcon);
        handle.setContentDescription("键盘位置：浮动时拖动，点击调整尺寸或停靠");
        handle.setOnClickListener(v -> showPlacementMenu(handle));
        final float[] point = new float[4]; final boolean[] dragged = {false};
        handle.setOnTouchListener((v, event) -> {
            if (!KeyboardPlacement.floating(getContext(), renderSettings)) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                point[0] = point[2] = event.getRawX(); point[1] = point[3] = event.getRawY(); dragged[0] = false; return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(event.getRawX() - point[2], event.getRawY() - point[3]) > dp(6)) dragged[0] = true;
                if (dragged[0]) ((OfflineImeService) getContext()).moveFloatingKeyboard(event.getRawX() - point[0], event.getRawY() - point[1], false);
                point[0] = event.getRawX(); point[1] = event.getRawY(); return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (dragged[0]) ((OfflineImeService) getContext()).moveFloatingKeyboard(0, 0, true);
                else if (event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                return true;
            }
            return true;
        });
        toolbarRow.addView(handle, new LayoutParams(dp(48), -1));
    }

    private void showPlacementMenu(View anchor) {
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "键盘尺寸与位置", theme);
        String preset = KeyboardPlacement.preset(getContext(), renderSettings);
        menu.item("居中", "紧凑停靠键盘", null, "center".equals(preset), false, () -> setPlacementPreset("center"));
        menu.item("分离", "宽屏双手输入", null, "split".equals(preset), false, () -> setPlacementPreset("split"));
        menu.item("左手", null, null, "left".equals(preset), false, () -> setPlacementPreset("left"));
        menu.item("右手", null, null, "right".equals(preset), false, () -> setPlacementPreset("right"));
        menu.item("浮动键盘", "拖动底部手柄或工具栏箭头移动", null, "floating".equals(preset), false, () -> setPlacementPreset("floating"));
        if (KeyboardPlacement.isTabletWidth(getContext())) {
            menu.divider();
            boolean pcOn = renderSettings.getBoolean("tablet_pc_layout", true);
            menu.item("平板 PC 全键盘", "顶部数字行 + 标点与方向键", null, pcOn, false,
                    () -> renderSettings.edit().putBoolean("tablet_pc_layout", !pcOn).apply());
            String widthMode = KeyboardPlacement.tabletWidthMode(renderSettings);
            String widthLabel = "compact".equals(widthMode) ? "紧凑 720dp"
                    : "full".equals(widthMode) ? "铺满屏幕" : "标准 860dp";
            String nextWidth = "compact".equals(widthMode) ? "standard"
                    : "standard".equals(widthMode) ? "full" : "compact";
            menu.item("平板居中宽度", "点击切换紧凑 / 标准 / 铺满", widthLabel, false, false,
                    () -> renderSettings.edit().putString("tablet_width_mode", nextWidth).apply());
            if (KeyboardPlacement.split(getContext(), renderSettings)) {
                String center = KeyboardPlacement.splitCenterPanel(getContext(), renderSettings);
                String centerLabel = "numpad".equals(center) ? "数字小键盘"
                        : "edit".equals(center) ? "编辑快捷键" : "留空";
                String nextCenter = "empty".equals(center) ? "numpad"
                        : "numpad".equals(center) ? "edit" : "empty";
                menu.item("分离键盘中间区", "点击切换留空 / 数字 / 编辑", centerLabel, false, false,
                        () -> renderSettings.edit().putString("split_center_panel", nextCenter).apply());
            }
            menu.divider();
        }
        menu.item("加宽", null, null, false, false, () -> resizeFloating(24, 0));
        menu.item("收窄", null, null, false, false, () -> resizeFloating(-24, 0));
        menu.item("增高", null, null, false, false, () -> resizeFloating(0, 24));
        menu.item("降低", null, null, false, false, () -> resizeFloating(0, -24));
        menu.item("使用设置页布局", null, null, "legacy".equals(preset), false, () -> setPlacementPreset("legacy"));
        showCardMenu(anchor, menu);
    }

    private void addHardwareStatusBar(OfflineImeService.Mode mode) {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(2), dp(10), dp(2));

        TextView modeBadge = new TextView(getContext());
        boolean english = mode == OfflineImeService.Mode.ENGLISH;
        modeBadge.setText(english ? "EN 实体键盘" : "中 实体键盘");
        modeBadge.setTextSize(13);
        modeBadge.setTextColor(theme.accent);
        modeBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        modeBadge.setBackground(roundRect(blendColor(theme.key, theme.accent, dark ? 0.22f : 0.12f), 10));
        modeBadge.setOnClickListener(v -> callback.onKey("中英"));
        bar.addView(modeBadge, new LayoutParams(-2, -2));

        TextView hint = new TextView(getContext());
        hint.setText(R.string.hw_keyboard_bar_hint);
        hint.setTextSize(12);
        hint.setSingleLine(true);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setTextColor(blendColor(theme.text, theme.background, 0.35f));
        hint.setPadding(dp(10), 0, dp(10), 0);
        bar.addView(hint, new LayoutParams(0, -2, 1f));

        TextView expand = new TextView(getContext());
        expand.setText("展开软键盘");
        expand.setTextSize(13);
        expand.setTextColor(theme.text);
        expand.setPadding(dp(10), dp(4), dp(10), dp(4));
        expand.setBackground(roundRect(theme.function, 10));
        expand.setOnClickListener(v -> callback.onKey("展开软键盘"));
        bar.addView(expand, new LayoutParams(-2, -2));

        addView(bar, new LayoutParams(-1, dp(32)));
    }

    private void addFloatingControlBar() {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(2), dp(6), 0);

        TextView dock = new TextView(getContext());
        dock.setText("停靠");
        dock.setTextSize(12);
        dock.setTextColor(blendColor(theme.text, theme.background, 0.30f));
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(8), dp(2), dp(8), dp(2));
        dock.setContentDescription("停靠回屏幕底部");
        dock.setOnClickListener(v -> callback.onKey("停靠键盘"));
        bar.addView(dock, new LayoutParams(-2, dp(24)));

        FloatingDragHandle dragPill = new FloatingDragHandle(getContext());
        dragPill.setContentDescription("拖动移动浮动键盘，拖到底部自动停靠");
        View pillBar = new View(getContext());
        pillBar.setBackground(roundRect(KeyboardTheme.withAlpha(theme.text, dark ? 0x4c : 0x38), 3));
        dragPill.addView(pillBar, new FrameLayout.LayoutParams(dp(36), dp(4), Gravity.CENTER));
        dragPill.setOnClickListener(v -> showPlacementMenu(dragPill));
        final float[] dragPt = new float[4];
        final boolean[] moved = {false};
        dragPill.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dragPt[0] = dragPt[2] = event.getRawX();
                dragPt[1] = dragPt[3] = event.getRawY();
                moved[0] = false;
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(event.getRawX() - dragPt[2], event.getRawY() - dragPt[3]) > dp(6)) moved[0] = true;
                ((OfflineImeService) getContext()).moveFloatingKeyboard(
                        event.getRawX() - dragPt[0], event.getRawY() - dragPt[1], false);
                dragPt[0] = event.getRawX();
                dragPt[1] = event.getRawY();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (moved[0]) {
                    ((OfflineImeService) getContext()).moveFloatingKeyboard(
                            0, event.getRawY() - dragPt[3], true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    v.performClick();
                }
                return true;
            }
            return true;
        });
        bar.addView(dragPill, new LayoutParams(0, dp(24), 1f));

        PlacementIcon resizeCorner = new PlacementIcon(getContext());
        resizeCorner.setImageResource(R.drawable.ic_floating_resize);
        resizeCorner.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        resizeCorner.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN);
        resizeCorner.setPadding(dp(6), dp(3), dp(6), dp(3));
        resizeCorner.setContentDescription("拖动调整浮动键盘宽高");
        resizeCorner.setOnClickListener(v -> showPlacementMenu(resizeCorner));
        final float[] resizePt = new float[2];
        final boolean[] resized = {false};
        resizeCorner.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                resizePt[0] = event.getRawX();
                resizePt[1] = event.getRawY();
                resized[0] = false;
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = event.getRawX() - resizePt[0];
                float dy = event.getRawY() - resizePt[1];
                if (Math.abs(dx) >= dp(8) || Math.abs(dy) >= dp(8)) {
                    resized[0] = true;
                    ((OfflineImeService) getContext()).resizeFloatingKeyboard(dx, dy, false);
                    resizePt[0] = event.getRawX();
                    resizePt[1] = event.getRawY();
                }
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (resized[0]) {
                    ((OfflineImeService) getContext()).resizeFloatingKeyboard(0, 0, true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    v.performClick();
                }
                return true;
            }
            return true;
        });
        bar.addView(resizeCorner, new LayoutParams(dp(34), dp(24)));

        addView(bar, new LayoutParams(-1, dp(26)));
    }
    private void setPlacementPreset(String preset) {
        renderSettings.edit().putString("tablet_preset_" + KeyboardPlacement.axis(getContext()), preset).apply();
    }
    private void resizeFloating(int width, int height) {
        String axis = KeyboardPlacement.axis(getContext());
        renderSettings.edit().putString("tablet_preset_" + axis, "floating")
                .putInt("floating_width_" + axis, Math.max(280, Math.min(getResources().getConfiguration().screenWidthDp, KeyboardPlacement.width(getContext(), renderSettings) + width)))
                .putInt("floating_height_" + axis, Math.max(200, Math.min(560, KeyboardPlacement.height(getContext(), renderSettings) + height))).apply();
    }

    private void addToolbarAction(String action) {
        View button;
        OfflineImeService.Mode mode = modeForToolbar();
        boolean layout = "键盘布局".equals(action);
        boolean isModeBadge = layout && renderSettings.getBoolean("show_mode", true);
        boolean selected = action.equals(activeToolbarAction) || (layout && mode != null)
                || "人名模式".equals(action) && ((OfflineImeService) getContext()).isNameMode();
        if (isModeBadge) {
            TextView badge = new TextView(getContext());
            styleModeBadge(badge, toolbarKeyboardMode, true);
            badge.setTextColor(selected ? theme.accent : theme.toolbarIcon);
            badge.setContentDescription("键盘布局");
            button = badge;
        } else {
            android.widget.ImageButton icon = new android.widget.ImageButton(getContext());
            icon.setImageResource(ToolbarConfig.icon(action));
            icon.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            icon.setPadding(dp(8), dp(8), dp(8), dp(8));
            icon.setColorFilter(selected ? theme.accent : theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
            button = icon;
        }
        button.setContentDescription("人名模式".equals(action) ? "人名候选，" + (selected ? "已开启，点击退出" : "点击开启")
                : "工具".equals(action) ? "文本编辑"
                : "语音".equals(action) ? "语音，点击听写，长按说话松手上屏" : action);
        AccessibilitySupport.selected(button, selected);
        button.setTooltipText("工具".equals(action) ? "文本编辑" : action);
        int softAccent = blendColor(theme.background, theme.accent, dark ? 0.24f : 0.12f);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, roundRect(blendColor(theme.function, theme.accent, 0.18f), isModeBadge ? 8 : 11));
        GradientDrawable idleBg = roundRect(selected ? softAccent : Color.TRANSPARENT, isModeBadge ? 8 : 11);
        if (isModeBadge && selected) {
            idleBg.setStroke(Math.max(1, dp(1)), KeyboardTheme.withAlpha(theme.accent, dark ? 0x55 : 0x38));
        }
        states.addState(new int[]{}, idleBg);
        button.setBackground(states);
        button.setOnClickListener(v -> {
            if ("日期时间".equals(action)) showDateTimeMenu(button);
            else callback.onKey(action);
        });
        if ("语音".equals(action)) attachVoiceHoldGesture(button);
        final int targetWidth = dp(38);
        final int targetHeight = dp(isModeBadge ? 28 : 38);
        FrameLayout cell = new FrameLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                FrameLayout.LayoutParams child = (FrameLayout.LayoutParams) getChildAt(0).getLayoutParams();
                child.width = Math.min(targetWidth, Math.max(0, MeasureSpec.getSize(widthSpec) - dp(2)));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        // Equal cells keep the hit targets generous; the selected surface stays compact.
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(targetWidth, targetHeight, Gravity.CENTER);
        cell.addView(button, params);
        cell.setOnClickListener(v -> button.performClick());
        toolbarRow.addView(cell, "收起键盘".equals(action)
                ? new LayoutParams(dp(40), -1) : new LayoutParams(0, -1, 1f));
    }

    private void attachVoiceHoldGesture(View button) {
        final int touchSlop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
        final float cancelDistance = dp(48);
        final float[] downPos = new float[2];
        final boolean[] state = new boolean[2]; // [0] = holdTriggered, [1] = slideCancel
        final Runnable startHold = () -> {
            state[0] = true;
            state[1] = false;
            voiceHoldActive = true;
            KeyFeedback.get(getContext()).press(button);
            callback.onKey("语音按住开始");
        };
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downPos[0] = event.getRawX();
                    downPos[1] = event.getRawY();
                    state[0] = false;
                    state[1] = false;
                    v.setPressed(true);
                    v.removeCallbacks(startHold);
                    v.postDelayed(startHold, 320L);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!state[0]) {
                        if (Math.hypot(event.getRawX() - downPos[0], event.getRawY() - downPos[1]) > touchSlop) {
                            v.removeCallbacks(startHold);
                        }
                    } else {
                        boolean shouldCancel = (downPos[1] - event.getRawY()) > cancelDistance;
                        if (shouldCancel != state[1]) {
                            state[1] = shouldCancel;
                            callback.onKey(shouldCancel ? "语音按住取消提示" : "语音按住恢复提示");
                        }
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    v.removeCallbacks(startHold);
                    if (state[0]) {
                        boolean cancel = state[1];
                        state[0] = false;
                        state[1] = false;
                        voiceHoldActive = false;
                        KeyFeedback.get(getContext()).press(v);
                        callback.onKey(cancel ? "语音取消" : "语音完成");
                    } else if (event.getX() >= 0 && event.getX() <= v.getWidth()
                            && event.getY() >= 0 && event.getY() <= v.getHeight()) {
                        v.performClick();
                    }
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    v.removeCallbacks(startHold);
                    if (state[0]) {
                        state[0] = false;
                        state[1] = false;
                        voiceHoldActive = false;
                        callback.onKey("语音取消");
                    }
                    return true;
                default:
                    return false;
            }
        });
    }

    private OfflineImeService.Mode modeForToolbar() {
        if ("9键".equals(activeToolbarAction)) return OfflineImeService.Mode.NINE;
        if ("笔画".equals(activeToolbarAction)) return OfflineImeService.Mode.STROKE;
        if ("ABC".equals(activeToolbarAction)) return OfflineImeService.Mode.ENGLISH;
        if ("符".equals(activeToolbarAction)) return OfflineImeService.Mode.SYMBOLS;
        if ("字".equals(activeToolbarAction)) return OfflineImeService.Mode.PINYIN;
        return null;
    }

    private void addQwertyStyle(boolean english) {
        addKeyboardOverflowSpace();
        if (KeyboardPlacement.tabletPcLayout(getContext(), renderSettings)) {
            addTabletPcQwerty(english);
            return;
        }
        boolean split = KeyboardPlacement.split(getContext(), renderSettings);
        String centerPanel = KeyboardPlacement.splitCenterPanel(getContext(), renderSettings);
        boolean showNumberRow = renderSettings.getBoolean("qwerty_number_row", false);
        int rowSlot = 0;
        if (showNumberRow) {
            addQwertyNumberRow(split, centerPanel);
            typingRowWeights[rowSlot++] = 0.78f;
        }
        addLetterRow("qwertyuiop", false, english, 0, centerPanel);
        typingRowWeights[rowSlot++] = 1f;
        addLetterRow("asdfghjkl", true, english, 1, centerPanel);
        typingRowWeights[rowSlot++] = 1f;
        LinearLayout third = new KeyTouchRow(getContext());
        third.setBaselineAligned(false);
        if (split) {
            // Split Row 3: Left = 1.3 + 4*1.05 = 5.5, Right = 3*1.1 + 0.9 + 1.3 = 5.5.
            KeyButton shiftBtn = addKey(third, "⇧", "⇧", 1.3f,
                    qwertyHorizontalGap(), qwertyVerticalGap());
            qwertyShifts.add(shiftBtn);
            for (char letter : "zxcv".toCharArray()) {
                KeyButton btn = addQwertyLetter(third, letter, english, 1.05f,
                        qwertyHorizontalGap(), qwertyVerticalGap());
                btn.setSplitSide(-1);
            }
            addSplitCenterCell(third, 2, centerPanel);
            for (char letter : "bnm".toCharArray()) {
                KeyButton btn = addQwertyLetter(third, letter, english, 1.1f,
                        qwertyHorizontalGap(), qwertyVerticalGap());
                btn.setSplitSide(1);
            }
            String qKey = english ? "?" : "？";
            String exclKey = english ? "!" : "！";
            KeyButton qBtn = addKey(third, qKey, qKey, 0.9f,
                    qwertyHorizontalGap(), qwertyVerticalGap());
            qBtn.setSwipeUpSymbol(exclKey, () -> callback.onKey(exclKey));
            addKey(third, "⌫", "⌫", 1.3f,
                    qwertyHorizontalGap(), qwertyVerticalGap());
        } else {
            // Shift (1.5) + 7 letters (7.0) + Backspace (1.5) = 10.0 units, flush with row 1.
            KeyButton shiftBtn = addKey(third, "⇧", "⇧", 1.5f,
                    qwertyHorizontalGap(), qwertyVerticalGap());
            qwertyShifts.add(shiftBtn);
            for (char letter : "zxcvbnm".toCharArray()) {
                addQwertyLetter(third, letter, english);
            }
            addKey(third, "⌫", "⌫", 1.5f,
                    qwertyHorizontalGap(), qwertyVerticalGap());
        }
        addView(third, new LayoutParams(-1, 0, 1f));
        typingRowWeights[rowSlot++] = 1f;
        typingRowCount = rowSlot;
        typingCapRows = rowSlot;
        addSogouBottomRow(english, true, showNumberRow);
    }

    private void addQwertyNumberRow(boolean split, String centerPanel) {
        float hGap = qwertyHorizontalGap();
        float vGap = qwertyVerticalGap();
        LinearLayout row = new KeyTouchRow(getContext());
        row.setBaselineAligned(false);
        String digits = "1234567890";
        String shifted = "!@#$%^&*()";
        float keyWeight = split ? 1.1f : 1f;
        for (int i = 0; i < digits.length(); i++) {
            if (split && i == 5) {
                row.addView(new View(getContext()), new LayoutParams(0, 1,
                        "empty".equals(centerPanel) ? KeyboardPlacement.splitGap(renderSettings)
                                : Math.max(2.6f, KeyboardPlacement.splitGap(renderSettings))));
            }
            String d = String.valueOf(digits.charAt(i));
            String sym = String.valueOf(shifted.charAt(i));
            KeyButton b = addKey(row, d, "长按数字:" + d, keyWeight, hGap, vGap);
            b.setSwipeUpSymbol(sym, () -> callback.onKey(sym));
        }
        addView(row, new LayoutParams(-1, 0, 0.78f));
    }

    private void addTabletPcQwerty(boolean english) {
        float hGap = tabletHorizontalGap();
        float vGap = tabletVerticalGap();
        OfflineImeService service = (OfflineImeService) getContext();
        String editorKind = service.editorLayoutKind();
        typingRowCount = 4;
        typingCapRows = typingRowCount;
        typingRowWeights[0] = 0.86f;
        typingRowWeights[1] = 1f;
        typingRowWeights[2] = 1f;
        typingRowWeights[3] = 1f;

        // Every row sums to exactly 12.5 units with unified horizontal and vertical gutters.
        // Row 0: 10*1.0 + 1.25 + 1.25 = 12.5
        LinearLayout numRow = new KeyTouchRow(getContext());
        numRow.setBaselineAligned(false);
        String digits = "1234567890";
        String shifted = "!@#$%^&*()";
        for (int i = 0; i < digits.length(); i++) {
            String d = String.valueOf(digits.charAt(i));
            String sym = String.valueOf(shifted.charAt(i));
            KeyButton b = addKey(numRow, d, "长按数字:" + d, 1f, hGap, vGap);
            b.setSwipeUpSymbol(sym, () -> callback.onKey(sym));
        }
        KeyButton minusKey = addKey(numRow, "-", "-", 1.25f, hGap, vGap);
        minusKey.setSwipeUpSymbol("_", () -> callback.onKey("_"));
        KeyButton equalKey = addKey(numRow, "=", "=", 1.25f, hGap, vGap);
        equalKey.setSwipeUpSymbol("+", () -> callback.onKey("+"));
        addView(numRow, new LayoutParams(-1, 0, 0.86f));

        // Row 1: 1.0 + 10*1.0 + 1.5 = 12.5
        LinearLayout r1 = new KeyTouchRow(getContext());
        r1.setBaselineAligned(false);
        addKey(r1, "Tab", "Tab", 1.0f, hGap, vGap);
        for (char c : "qwertyuiop".toCharArray()) addQwertyLetter(r1, c, english, 1f, hGap, vGap);
        addKey(r1, "⌫", "⌫", 1.5f, hGap, vGap);
        addView(r1, new LayoutParams(-1, 0, 1f));

        // Row 2: 1.25 + 9*1.0 + 0.95 + 1.3 = 12.5
        LinearLayout r2 = new KeyTouchRow(getContext());
        r2.setBaselineAligned(false);
        tabletCapsKey = addKey(r2, "Caps", "CapsLock", 1.25f, hGap, vGap);
        for (char c : "asdfghjkl".toCharArray()) addQwertyLetter(r2, c, english, 1f, hGap, vGap);
        String row2Punct = english ? "'" : "，";
        String row2Swipe = english ? "\"" : "、";
        KeyButton r2PunctKey = addKey(r2, row2Punct, row2Punct, 0.95f, hGap, vGap);
        r2PunctKey.setSwipeUpSymbol(row2Swipe, () -> callback.onKey(row2Swipe));
        addKey(r2, service.editorActionLabel(), "回车", 1.3f, hGap, vGap);
        addView(r2, new LayoutParams(-1, 0, 1f));

        // Row 3: 1.55 + 7*1.0 + 1.15 + 1.15 + 1.65 = 12.5
        LinearLayout r3 = new KeyTouchRow(getContext());
        r3.setBaselineAligned(false);
        qwertyShifts.add(addKey(r3, "⇧", "⇧", 1.55f, hGap, vGap));
        for (char c : "zxcvbnm".toCharArray()) addQwertyLetter(r3, c, english, 1f, hGap, vGap);
        if (english) {
            String firstSym = "email".equals(editorKind) ? "@" : ",";
            String firstSwipe = "email".equals(editorKind) ? "," : "!";
            String secondSym = ".";
            String secondSwipe = "uri".equals(editorKind) ? "/" : "?";
            KeyButton k1 = addKey(r3, firstSym, firstSym, 1.15f, hGap, vGap);
            k1.setSwipeUpSymbol(firstSwipe, () -> callback.onKey(firstSwipe));
            KeyButton k2 = addKey(r3, secondSym, secondSym, 1.15f, hGap, vGap);
            k2.setSwipeUpSymbol(secondSwipe, () -> callback.onKey(secondSwipe));
        } else {
            KeyButton periodKey = addKey(r3, "。", "。", 1.15f, hGap, vGap);
            periodKey.setSwipeUpSymbol("！", () -> callback.onKey("！"));
            KeyButton questionKey = addKey(r3, "？", "？", 1.15f, hGap, vGap);
            questionKey.setSwipeUpSymbol("：", () -> callback.onKey("："));
        }
        qwertyShifts.add(addKey(r3, "⇧", "⇧", 1.65f, hGap, vGap));
        addView(r3, new LayoutParams(-1, 0, 1f));

        // Row 4 (sum = 12.5): Chinese and English keep 中/英 and all right-side controls
        // at identical width and horizontal coordinates; English 字/词 sits left of Space.
        LinearLayout r4 = new KeyTouchRow(getContext());
        r4.setBaselineAligned(false);
        addKey(r4, "符号", "符号", 1.15f, hGap, vGap);
        addKey(r4, "123", "123", 1.10f, hGap, vGap);
        KeyButton undoKey = addKey(r4, "撤销", "撤销", 1.15f, hGap, vGap);
        undoKey.setLongPressOnlyAction(() -> callback.onKey("重做"));
        undoKey.setContentDescription("撤销，长按重做");
        String spaceCaption = english ? (service.englishWordMode() ? "Space" : "Space·字") : "空格";
        if (english) {
            addEnglishWordModeKey(r4, 1.05f, hGap, vGap);
            addKey(r4, spaceCaption, "空格", 3.70f, hGap, vGap);
        } else {
            addKey(r4, spaceCaption, "空格", 4.75f, hGap, vGap);
        }
        KeyButton langKey = addKey(r4, "中/英", "中英", 1.20f, hGap, vGap);
        if (english) {
            langKey.setLongPressOnlyAction(() -> callback.onKey("英文输入模式"));
            langKey.setContentDescription("中英文切换，长按切换英文单词或字母模式");
        }
        KeyButton leftArrow = addKey(r4, "←", "←", 1.00f, hGap, vGap);
        leftArrow.setRepeatAction();
        leftArrow.setContentDescription("光标左移，按住连续移动");
        KeyButton rightArrow = addKey(r4, "→", "→", 1.00f, hGap, vGap);
        rightArrow.setRepeatAction();
        rightArrow.setContentDescription("光标右移，按住连续移动");
        KeyButton hideKey = addKey(r4, "收起", "收起键盘", 1.15f, hGap, vGap);
        hideKey.setActionIcon(R.drawable.ic_toolbar_hide, "收起键盘");
        hideKey.setActionCaption("");
        hideKey.setContentDescription("收起键盘");
        addView(r4, new LayoutParams(-1, unifiedBottomKeyHeight(true)));
    }

    private void addSplitCenterCell(LinearLayout row, int rowIndex, String centerPanel) {
        float gapWeight = KeyboardPlacement.splitGap(renderSettings);
        if ("empty".equals(centerPanel)) {
            row.addView(new View(getContext()), new LayoutParams(0, 1, gapWeight));
            return;
        }
        int hGap = Math.max(1, nineKeyHorizontalGap() - 1);
        int vGap = nineKeyVerticalGap();
        float totalWeight = Math.max(2.6f, gapWeight);
        LinearLayout center = new KeyTouchRow(getContext());
        center.setBaselineAligned(false);
        if ("numpad".equals(centerPanel)) {
            String[][] nums = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "⌫"}};
            String[] keys = nums[Math.min(rowIndex, nums.length - 1)];
            for (String k : keys) {
                String action = (k.length() == 1 && k.charAt(0) >= '0' && k.charAt(0) <= '9') ? "长按数字:" + k : k;
                addKey(center, k, action, 1f, hGap, vGap);
            }
        } else {
            String[][] edits = {{"撤销", "全选"}, {"复制", "粘贴"}, {"←", "→"}, {"↑", "↓"}};
            String[] keys = edits[Math.min(rowIndex, edits.length - 1)];
            for (String k : keys) addKey(center, k, k, 1f, hGap, vGap);
        }
        LayoutParams lp = new LayoutParams(0, -1, totalWeight);
        lp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(center, lp);
    }

    private void addStrokeStyle() {
        addKeyboardOverflowSpace();
        typingRowCount = 1;
        typingCapRows = 3;
        typingRowWeights[0] = 1f;
        int keyboardWidth = KeyboardPlacement.width(getContext(), renderSettings);
        int sideWidth = Math.max(54, Math.min(72, Math.round(keyboardWidth * 0.155f)));
        int sideGutter = nineKeyHorizontalGap();
        int sideColumnWidth = dp(sideWidth) + 2 * dp(sideGutter);
        boolean mirror = "left".equals(KeyboardPlacement.side(getContext(), renderSettings));

        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        ScrollView leftSymbols = createScrollableSymbolColumn(NINE_IDLE_SYMBOLS, 4, 0);

        LinearLayout grid = new LinearLayout(getContext());
        grid.setOrientation(VERTICAL);
        LinearLayout first = new KeyTouchRow(getContext());
        first.setGravity(Gravity.CENTER);
        addKey(first, "一\n横", "1", 1f);
        addKey(first, "丨\n竖", "2", 1f);
        addKey(first, "丿\n撇", "3", 1f);
        grid.addView(first, new LayoutParams(-1, 0, 1f));
        LinearLayout second = new KeyTouchRow(getContext());
        second.setGravity(Gravity.CENTER);
        addKey(second, "丶\n点", "4", 1f);
        addKey(second, "乛\n折", "5", 1f);
        KeyButton wildcard = addKey(second, "？\n通配", "?", 1f);
        wildcard.setContentDescription("通配笔画，匹配任意一个笔画");
        grid.addView(second, new LayoutParams(-1, 0, 1f));

        KeyTouchRow right = new KeyTouchRow(getContext());
        right.setOrientation(VERTICAL);
        addNineSideKey(right, "⌫", "⌫", 1f);
        addNineSideKey(right, "重输", "重输", 1f);
        addNineSideKey(right, "分词", "分词", 1f);

        if (mirror) {
            body.addView(right, new LayoutParams(sideColumnWidth, -1));
            body.addView(grid, new LayoutParams(0, -1, 1f));
            body.addView(leftSymbols, new LayoutParams(sideColumnWidth, -1));
        } else {
            body.addView(leftSymbols, new LayoutParams(sideColumnWidth, -1));
            body.addView(grid, new LayoutParams(0, -1, 1f));
            body.addView(right, new LayoutParams(sideColumnWidth, -1));
        }
        addView(body, new LayoutParams(-1, 0, 1f));
        addSogouBottomRow(false);
    }

    /** Visible quick toggle between English word suggestions and letter input. */
    private KeyButton addEnglishWordModeKey(LinearLayout row, float weight, float hGap, float vGap) {
        boolean wordMode = ((OfflineImeService) getContext()).englishWordMode();
        KeyButton key = addKey(row, "字/词", "英文输入模式", weight, hGap, vGap);
        key.setContentDescription("英文" + (wordMode ? "单词联想" : "逐字母") + "模式，点击切换字/词");
        return key;
    }

    private void addSogouBottomRow(boolean english) {
        addSogouBottomRow(english, false, false);
    }

    private void addSogouBottomRow(boolean english, boolean qwertyLayout, boolean fiveRows) {
        LinearLayout bottom = new KeyTouchRow(getContext());
        bottom.setGravity(Gravity.CENTER);
        bottom.setBaselineAligned(false);
        float horizontalGap = qwertyLayout ? qwertyHorizontalGap() : nineKeyHorizontalGap();
        float verticalGap = qwertyLayout ? qwertyVerticalGap() : nineKeyVerticalGap();
        OfflineImeService service = (OfflineImeService) getContext();
        String editorKind = service.editorLayoutKind();
        String englishShortcut = english && "email".equals(editorKind) ? "@"
                : english && "uri".equals(editorKind) ? "/" : "";
        String spaceCaption = english ? (service.englishWordMode() ? "Space" : "Space·字") : "空格";
        if (qwertyLayout && KeyboardPlacement.split(getContext(), renderSettings)) {
            // Split Row 4: Left = 5.5, Right = 5.5 across both Chinese and English so center stays straight
            // and right-side 中/英 keeps identical size & position; English 字/词 sits left of Space.
            if (english) {
                addKey(bottom, "符号", "符号", 1.00f, horizontalGap, verticalGap);
                addKey(bottom, "123", "123", 0.95f, horizontalGap, verticalGap);
                String leftSym = englishShortcut.isEmpty() ? "," : englishShortcut;
                addKey(bottom, leftSym, leftSym, 0.80f, horizontalGap, verticalGap);
                addEnglishWordModeKey(bottom, 0.90f, horizontalGap, verticalGap);
                addKey(bottom, spaceCaption, "空格", 1.85f, horizontalGap, verticalGap);
            } else {
                addKey(bottom, "符号", "符号", 1.10f, horizontalGap, verticalGap);
                addKey(bottom, "123", "123", 1.00f, horizontalGap, verticalGap);
                KeyButton comma = addKey(bottom, "，", "，", 0.95f, horizontalGap, verticalGap);
                comma.setSwipeUpSymbol("、", () -> callback.onKey("、"));
                addKey(bottom, spaceCaption, "空格", 2.45f, horizontalGap, verticalGap);
            }
            addSplitCenterCell(bottom, 3, KeyboardPlacement.splitCenterPanel(getContext(), renderSettings));
            addKey(bottom, spaceCaption, "空格", 2.15f, horizontalGap, verticalGap);
            String rightPunct = english ? "." : "。";
            KeyButton dot = addKey(bottom, rightPunct, rightPunct, 0.95f, horizontalGap, verticalGap);
            dot.setSwipeUpSymbol(english ? "?" : "？", () -> callback.onKey(english ? "?" : "？"));
            KeyButton langKey = addKey(bottom, "中/英", "中英", 1.15f, horizontalGap, verticalGap);
            if (english) {
                langKey.setLongPressOnlyAction(() -> callback.onKey("英文输入模式"));
                langKey.setContentDescription("中英文切换，长按切换英文单词或字母模式");
            }
            addKey(bottom, service.editorActionLabel(), "回车", 1.25f, horizontalGap, verticalGap);
            addView(bottom, new LayoutParams(-1, unifiedBottomKeyHeight(fiveRows)));
            return;
        }
        boolean nineOrStroke = !qwertyLayout && !english
                && (toolbarKeyboardMode == OfflineImeService.Mode.NINE
                || toolbarKeyboardMode == OfflineImeService.Mode.STROKE);
        if (nineOrStroke && "left".equals(KeyboardPlacement.side(getContext(), renderSettings))) {
            addKey(bottom, service.editorActionLabel(), "回车", 16f, horizontalGap, verticalGap);
            addKey(bottom, "中/英", "中英", 12f, horizontalGap, verticalGap);
            addKey(bottom, "空格", "空格", 46f, horizontalGap, verticalGap);
            addKey(bottom, "123", "123", 14f, horizontalGap, verticalGap);
            addKey(bottom, "符号", "符号", 12f, horizontalGap, verticalGap);
            addView(bottom, new LayoutParams(-1, unifiedBottomKeyHeight(false)));
            return;
        }
        boolean compact = KeyboardPlacement.width(getContext(), renderSettings) < 340;
        boolean bottomPunct = qwertyLayout && renderSettings.getBoolean("qwerty_bottom_punctuation", true);
        String symLabel = compact || bottomPunct || !englishShortcut.isEmpty() ? "符" : "符号";
        if (english) {
            // Keep right-side 中/英 and 回车 at the exact same size and coordinates as Chinese mode,
            // placing 字/词 directly to the left of Space.
            if (!englishShortcut.isEmpty()) {
                addKey(bottom, symLabel, "符号", 10.5f, horizontalGap, verticalGap);
                addKey(bottom, "123", "123", 10.5f, horizontalGap, verticalGap);
                addKey(bottom, englishShortcut, englishShortcut, 8.0f, horizontalGap, verticalGap);
                addEnglishWordModeKey(bottom, 9.5f, horizontalGap, verticalGap);
                addKey(bottom, spaceCaption, "空格", 26.5f, horizontalGap, verticalGap);
                addKey(bottom, ".", ".", 9.5f, horizontalGap, verticalGap);
                KeyButton langKey = addKey(bottom, "中/英", "中英", 11.0f, horizontalGap, verticalGap);
                langKey.setLongPressOnlyAction(() -> callback.onKey("英文输入模式"));
                langKey.setContentDescription("中英文切换，长按切换英文单词或字母模式");
                addKey(bottom, service.editorActionLabel(), "回车", 14.5f, horizontalGap, verticalGap);
            } else if (bottomPunct) {
                addKey(bottom, symLabel, "符号", 10.5f, horizontalGap, verticalGap);
                addKey(bottom, "123", "123", 10.5f, horizontalGap, verticalGap);
                addKey(bottom, ",", ",", 8.0f, horizontalGap, verticalGap);
                addEnglishWordModeKey(bottom, 9.5f, horizontalGap, verticalGap);
                addKey(bottom, spaceCaption, "空格", 26.5f, horizontalGap, verticalGap);
                KeyButton dot = addKey(bottom, ".", ".", 9.5f, horizontalGap, verticalGap);
                dot.setSwipeUpSymbol("?", () -> callback.onKey("?"));
                KeyButton langKey = addKey(bottom, "中/英", "中英", 11.0f, horizontalGap, verticalGap);
                langKey.setLongPressOnlyAction(() -> callback.onKey("英文输入模式"));
                langKey.setContentDescription("中英文切换，长按切换英文单词或字母模式");
                addKey(bottom, service.editorActionLabel(), "回车", 14.5f, horizontalGap, verticalGap);
            } else {
                addKey(bottom, compact ? "符" : "符号", "符号", 12.0f, horizontalGap, verticalGap);
                addKey(bottom, "123", "123", 12.0f, horizontalGap, verticalGap);
                addEnglishWordModeKey(bottom, 10.0f, horizontalGap, verticalGap);
                addKey(bottom, spaceCaption, "空格", 38.0f, horizontalGap, verticalGap);
                KeyButton langKey = addKey(bottom, "中/英", "中英", 12.0f, horizontalGap, verticalGap);
                langKey.setLongPressOnlyAction(() -> callback.onKey("英文输入模式"));
                langKey.setContentDescription("中英文切换，长按切换英文单词或字母模式");
                addKey(bottom, service.editorActionLabel(), "回车", 16.0f, horizontalGap, verticalGap);
            }
        } else if (bottomPunct) {
            addKey(bottom, symLabel, "符号", 10.5f, horizontalGap, verticalGap);
            addKey(bottom, "123", "123", 10.5f, horizontalGap, verticalGap);
            KeyButton comma = addKey(bottom, "，", "，", 9.5f, horizontalGap, verticalGap);
            comma.setSwipeUpSymbol("、", () -> callback.onKey("、"));
            addKey(bottom, "空格", "空格", 34.5f, horizontalGap, verticalGap);
            KeyButton period = addKey(bottom, "。", "。", 9.5f, horizontalGap, verticalGap);
            period.setSwipeUpSymbol("？", () -> callback.onKey("？"));
            addKey(bottom, "中/英", "中英", 11.0f, horizontalGap, verticalGap);
            addKey(bottom, service.editorActionLabel(), "回车", 14.5f, horizontalGap, verticalGap);
        } else {
            addKey(bottom, compact ? "符" : "符号", "符号", 12.0f, horizontalGap, verticalGap);
            addKey(bottom, "123", "123", qwertyLayout ? 12.0f : 14.0f, horizontalGap, verticalGap);
            addKey(bottom, "空格", "空格", qwertyLayout ? 48.0f : 46.0f, horizontalGap, verticalGap);
            addKey(bottom, "中/英", "中英", 12.0f, horizontalGap, verticalGap);
            addKey(bottom, service.editorActionLabel(), "回车", 16.0f, horizontalGap, verticalGap);
        }
        addView(bottom, new LayoutParams(-1, unifiedBottomKeyHeight(fiveRows)));
    }

    private void addLetterRow(String letters, boolean inset, boolean english, int rowIndex, String centerPanel) {
        LinearLayout row = new KeyTouchRow(getContext());
        row.setBaselineAligned(false);
        boolean split = KeyboardPlacement.split(getContext(), renderSettings);
        if (split) {
            float hGap = qwertyHorizontalGap();
            float vGap = qwertyVerticalGap();
            int splitAt = (letters.length() + 1) / 2;
            if (inset) {
                // Split Row 2: Left = 0.25 + 5*1.05 = 5.5, Right = 4*1.1 + 1.1 = 5.5.
                addQwertyInset(row, 0.25f, false);
                for (int i = 0; i < splitAt; i++) {
                    KeyButton btn = addQwertyLetter(row, letters.charAt(i), english, 1.05f, hGap, vGap);
                    btn.setSplitSide(-1);
                }
                addSplitCenterCell(row, rowIndex, centerPanel);
                for (int i = splitAt; i < letters.length(); i++) {
                    KeyButton btn = addQwertyLetter(row, letters.charAt(i), english, 1.1f, hGap, vGap);
                    btn.setSplitSide(1);
                }
                String sidePunct = english ? "'" : "，";
                String sideSwipe = english ? "\"" : "、";
                KeyButton punct = addKey(row, sidePunct, sidePunct, 1.1f, hGap, vGap);
                punct.setSwipeUpSymbol(sideSwipe, () -> callback.onKey(sideSwipe));
            } else {
                // Split Row 1: Left = 5*1.1 = 5.5, Right = 5*1.1 = 5.5.
                for (int i = 0; i < letters.length(); i++) {
                    if (i == splitAt) addSplitCenterCell(row, rowIndex, centerPanel);
                    KeyButton btn = addQwertyLetter(row, letters.charAt(i), english, 1.1f, hGap, vGap);
                    btn.setSplitSide(i < splitAt ? -1 : 1);
                }
            }
            addView(row, new LayoutParams(-1, 0, 1f));
            return;
        }
        if (inset) addQwertyInset(row, 0.5f, false);
        for (int index = 0; index < letters.length(); index++) {
            addQwertyLetter(row, letters.charAt(index), english);
        }
        if (inset) addQwertyInset(row, 0.5f, true);
        addView(row, new LayoutParams(-1, 0, 1f));
    }

    private void addQwertyInset(LinearLayout row, float weight, boolean rightSide) {
        LayoutParams inset = new LayoutParams(0, 1, weight);
        // Symmetric outer gutter compensation keeps row 2 letter widths identical to row 1.
        if (rightSide) inset.rightMargin = dp(qwertyHorizontalGap());
        else inset.leftMargin = dp(qwertyHorizontalGap());
        row.addView(new View(getContext()), inset);
    }

    private KeyButton addQwertyLetter(LinearLayout row, char letter, boolean english) {
        return addQwertyLetter(row, letter, english, 1f, qwertyHorizontalGap(), qwertyVerticalGap());
    }

    private KeyButton addQwertyLetter(LinearLayout row, char letter, boolean english,
                                      float weight, float hGap, float vGap) {
        String action = String.valueOf(letter);
        String display = action;
        boolean shuangpin = !english && ((OfflineImeService) getContext()).isShuangpin();
        if (shuangpin) display = shuangpinHint(letter) + "\n" + display;
        KeyButton button = addKey(row, display, action, weight, hGap, vGap);
        qwertyLetters.add(button);
        if (!english) {
            button.setInputLetter(letter);
            letterButtons.add(button);
            button.setTouchAction((x, y) -> {
                TouchCorrectionModel.Sample sample = touchSample(button, x, y);
                return () -> callback.onTouchKey(action, sample);
            });
            if (!shuangpin && renderSettings.getBoolean("qwerty_swipe_symbols", true)) {
                int index = ENGLISH_SWIPE_LETTERS.indexOf(letter);
                if (index >= 0 && index < PINYIN_SWIPE_SYMBOLS.length()) {
                    String symbol = String.valueOf(PINYIN_SWIPE_SYMBOLS.charAt(index));
                    button.setSwipeUpSymbol(symbol, () -> callback.onKey(symbol));
                }
            }
        }
        if (english) {
            int index = ENGLISH_SWIPE_LETTERS.indexOf(letter);
            if (index >= 0) {
                String symbol = String.valueOf(ENGLISH_SWIPE_SYMBOLS.charAt(index));
                button.setSwipeUpSymbol(symbol, () -> callback.onKey(symbol));
            }
        }
        return button;
    }

    private String shuangpinHint(char key) {
        String[] values = {"q:iu", "w:ei", "e:e", "r:uan", "t:ue", "y:un", "u:sh/u", "i:ch/i", "o:uo", "p:ie",
                "a:a", "s:ong", "d:ai", "f:en", "g:eng", "h:ang", "j:an", "k:ing", "l:iang", "z:ou",
                "x:ia", "c:ao", "v:zh/ui", "b:in", "n:iao", "m:ian"};
        for (String value : values) if (value.charAt(0) == key) return value.substring(2);
        return "";
    }

    private TouchCorrectionModel.Sample touchSample(KeyButton source, float x, float y) {
        ArrayList<TouchCorrectionModel.Alternative> alternatives = new ArrayList<>();
        float nx = x / Math.max(1, source.getWidth()), ny = y / Math.max(1, source.getHeight());
        if (nx < 0.28f || nx > 0.72f || ny < 0.22f || ny > 0.78f) {
            int[] origin = new int[2], location = new int[2]; source.getLocationInWindow(origin);
            float gx = origin[0] + x, gy = origin[1] + y;
            float baseX = nx - 0.5f, baseY = ny - 0.5f;
            float base = baseX * baseX + baseY * baseY;
            for (KeyButton neighbor : letterButtons) {
                if (neighbor == source || !neighbor.isAttachedToWindow() || neighbor.getWidth() <= 0) continue;
                if (source.splitSide() != 0 && neighbor.splitSide() != 0 && source.splitSide() != neighbor.splitSide()) continue;
                neighbor.getLocationInWindow(location);
                float dx = (gx - location[0] - neighbor.getWidth() * 0.5f) / neighbor.getWidth();
                float dy = (gy - location[1] - neighbor.getHeight() * 0.5f) / Math.max(1, neighbor.getHeight());
                float cost = dx * dx + dy * dy - base;
                if (cost <= 0.85f && Math.abs(dx) < 1.25f && Math.abs(dy) < 1.2f)
                    alternatives.add(new TouchCorrectionModel.Alternative(neighbor.inputLetter(), Math.round(Math.max(0, cost) * 16) / 16f));
            }
            alternatives.sort(java.util.Comparator.comparingDouble(value -> value.cost));
            if (alternatives.size() > 2) alternatives.subList(2, alternatives.size()).clear();
        }
        return new TouchCorrectionModel.Sample(source.inputLetter(), alternatives);
    }

    private void addNineStyle() {
        // Sogou-style structure: symmetric side columns (15.5%, 54-72dp),
        // 3x3 keys, three unified side controls, and full-width bottom row.
        addKeyboardOverflowSpace();
        typingRowCount = 1;
        typingCapRows = 3;
        typingRowWeights[0] = 1f;
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        ninePathScroll = createNinePathPanel();
        int keyboardWidth = KeyboardPlacement.width(getContext(), renderSettings);
        int sideWidth = Math.max(54, Math.min(72, Math.round(keyboardWidth * 0.155f)));
        int sideGutter = nineKeyHorizontalGap();
        int sideColumnWidth = dp(sideWidth) + 2 * dp(sideGutter);
        LayoutParams strip = new LayoutParams(sideColumnWidth, -1);
        boolean mirror = "left".equals(KeyboardPlacement.side(getContext(), renderSettings));
        if (!mirror) body.addView(ninePathScroll, strip);
        LinearLayout grid = new LinearLayout(getContext());
        grid.setOrientation(VERTICAL);
        addNineGridRow(grid, NINE_KEY_LABELS[0], new String[]{"标点", "2", "3"}, 0);
        addNineGridRow(grid, NINE_KEY_LABELS[1], new String[]{"4", "5", "6"}, 0);
        addNineGridRow(grid, NINE_KEY_LABELS[2], new String[]{"7", "8", "9"}, 0);
        LinearLayout right = new KeyTouchRow(getContext());
        right.setOrientation(VERTICAL);
        addNineSideKey(right, "⌫", "⌫", 1f);
        addNineSideKey(right, "重输", "重输", 1f);
        addNineSideKey(right, "分隔", "分隔", 1f);
        if (mirror) body.addView(right, new LayoutParams(sideColumnWidth, -1));
        body.addView(grid, new LayoutParams(0, -1, 1f));
        if (mirror) body.addView(ninePathScroll, strip);
        else body.addView(right, new LayoutParams(sideColumnWidth, -1));
        addView(body, new LayoutParams(-1, 0, 1f));
        addSogouBottomRow(false);
    }

    private ScrollView createNinePathPanel() {
        final int hGap = nineKeyHorizontalGap();
        final int vGap = nineKeyVerticalGap();
        final float density = getResources().getDisplayMetrics().density;
        ScrollView scroll = new ScrollView(getContext()) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int viewport = MeasureSpec.getSize(heightMeasureSpec);
                int innerViewport = Math.max(0, viewport - 2 * dp(vGap));
                if (innerViewport > 0 && ninePathPanel != null) {
                    int slotHeight = Math.max(dp(32), innerViewport / 4);
                    boolean resized = false;
                    for (NinePathSlot slot : ninePathChoicePool) {
                        // Pinyin readings and idle shortcuts share the same rail
                        // geometry: four equal cells fill the height beside the grid.
                        if (slot.view.getVisibility() == VISIBLE) {
                            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) slot.view.getLayoutParams();
                            if (lp.height != slotHeight || lp.weight != 0f) {
                                lp.height = slotHeight;
                                lp.weight = 0f;
                                slot.view.forceLayout();
                                resized = true;
                            }
                        }
                    }
                    if (resized) ninePathPanel.forceLayout();
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) ninePathTouched = true;
                boolean handled = super.dispatchTouchEvent(event);
                if (ninePathTouched && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                        || action == MotionEvent.ACTION_DOWN && !handled)) {
                    ninePathTouched = false;
                    post(() -> ((OfflineImeService) getContext()).refreshPinyinPaths());
                }
                return handled;
            }
        };
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        // Keep the nine-key symbol/reading rail scrollable without white edge bands.
        scroll.setVerticalFadingEdgeEnabled(false);
        scroll.setFadingEdgeLength(0);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setPadding(dp(hGap), dp(vGap), dp(hGap), dp(vGap));
        scroll.setClipToPadding(true);
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(VERTICAL);
        panel.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        panel.setClipToOutline(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.isBorderless()
                ? KeyboardTheme.withAlpha(theme.function, dark ? 0x62 : 0x58) : theme.functionSurface);
        background.setCornerRadius(dp(Math.round(theme.radius)));
        if (!theme.isBorderless()) background.setStroke(Math.max(1, Math.round(0.6f * density)), theme.keyBorder);
        panel.setBackground(background);
        ninePathPanel = panel;
        scroll.addView(panel, new ScrollView.LayoutParams(-1, -2));
        scroll.setContentDescription("拼音路径或常用标点，上下滑动浏览");
        return scroll;
    }

    private void addNineGridRow(LinearLayout parent, String[] labels, String[] actions, int height) {
        LinearLayout row = new KeyTouchRow(getContext()); row.setGravity(Gravity.CENTER);
        int horizontalGap = nineKeyHorizontalGap();
        int verticalGap = nineKeyVerticalGap();
        boolean swipeNumbers = renderSettings.getBoolean("nine_key_swipe_numbers", true);
        boolean lettersOnly = "letters".equals(renderSettings.getString("nine_key_labels", "letters_numbers"));
        for (int i = 0; i < labels.length; i++) {
            KeyButton b = new KeyButton(getContext(), labels[i], false, theme);
            b.enableKeyPreview();
            final String action = actions[i]; b.setOnClickListener(v -> callback.onKey(action));
            // The first key opens punctuation on tap, but flicks/holds still enter 1.
            final String digit = labels[i].substring(0, labels[i].indexOf('\n'));
            Runnable enterDigit = () -> callback.onKey("长按数字:" + digit);
            if (swipeNumbers) b.setSwipeUpSymbol(digit, enterDigit);
            else b.setLongPressOnlyAction(enterDigit);
            b.setSecondaryLabelVisible(!lettersOnly);
            String description = "标点".equals(action) ? "标点" : labels[i].substring(labels[i].indexOf('\n') + 1);
            b.setContentDescription(description + (swipeNumbers ? "，上滑或长按输入数字 " : "，长按输入数字 ") + digit);
            LayoutParams lp = new LayoutParams(0, -1, 1f);
            lp.setMargins(dp(horizontalGap), dp(verticalGap), dp(horizontalGap), dp(verticalGap));
            row.addView(b, lp);
        }
        parent.addView(row, height == 0 ? new LayoutParams(-1, 0, 1f) : new LayoutParams(-1, height));
    }

    private int unifiedBottomKeyHeight() {
        return unifiedBottomKeyHeight(false);
    }

    private int unifiedBottomKeyHeight(boolean fiveRows) {
        int available = Math.max(0, KeyboardPlacement.height(getContext(), renderSettings) - candidateHeightDp());
        int minDp = isLandscapeLayout() ? (fiveRows ? 38 : 40) : (fiveRows ? 42 : 46);
        int maxDp = isLandscapeLayout() ? (fiveRows ? 52 : 54) : (fiveRows ? 58 : 64);
        float share = fiveRows ? 0.205f : 0.24f;
        return dp(Math.max(minDp, Math.min(maxDp, Math.round(available * share))));
    }

    private int bottomKeyHeight() {
        return unifiedBottomKeyHeight();
    }

    private void addNineSideKey(LinearLayout column, String label, String action, float weight) {
        KeyboardTheme current = theme == null ? KeyboardTheme.from(getContext(), dark) : theme;
        KeyButton button = new KeyButton(getContext(), label, true, current);
        button.setOnClickListener(v -> callback.onKey(action));
        if ("⌫".equals(action)) enableRepeatDelete(button);
        if ("重输".equals(action)) {
            button.setContentDescription("清空尚未上屏的拼音或笔画，不删除已输入文字");
        } else if ("分隔".equals(action)) button.setContentDescription("在当前拼音位置插入分隔符");
        else if ("分词".equals(action)) button.setContentDescription("展开更多候选词");
        int horizontalGap = nineKeyHorizontalGap();
        int verticalGap = nineKeyVerticalGap();
        LayoutParams params = new LayoutParams(-1, 0, weight);
        params.setMargins(dp(horizontalGap), dp(verticalGap), dp(horizontalGap), dp(verticalGap));
        column.addView(button, params);
    }

    private void enableRepeatDelete(KeyButton button) {
        button.setRepeatDelete(((OfflineImeService) getContext())::beginDeleteRun);
    }

    private void showDateTimeMenu(View anchor) {
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "插入日期时间", theme);
        for (String id : DateTimeInsertion.FORMATS) {
            String value = DateTimeInsertion.format(id);
            menu.item(DateTimeInsertion.label(id), value, null, false, false,
                    () -> callback.onKey("插入日期时间:" + id));
        }
        showCardMenu(anchor, menu);
    }

    /** Layout cards keep their content height inside the fixed-height IME. */
    public void showLayoutChooser(OfflineImeService.Mode currentMode) {
        applyLayoutPreferences();
        activeToolbarAction = "键盘布局";
        addIconToolbar();
        hideComposingHeader();
        removeRows();
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setScrollBarStyle(SCROLLBARS_INSIDE_OVERLAY);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setPadding(dp(2), dp(2), dp(4), dp(4));
        scroll.setContentDescription("键盘布局选项，可上下滑动查看更多");
        LinearLayout choices = new LinearLayout(getContext());
        choices.setOrientation(VERTICAL);
        choices.setGravity(Gravity.TOP);
        boolean wideChooser = isLandscapeLayout() || KeyboardPlacement.isTabletWidth(getContext());
        int columns = wideChooser ? 5 : 3;
        String[] titles = {"中文 26键", "中文 9键", "数字键盘", "English", "笔画输入"};
        String[] subtitles = {"全拼 · 简拼", "九宫格拼音",
                "数字 · 运算", "拼写 · 联想", "横竖撇点折"};
        String[] actions = {"字", "9键", "符", "ABC", "笔画"};
        OfflineImeService.Mode[] modes = {OfflineImeService.Mode.PINYIN,
                OfflineImeService.Mode.NINE, OfflineImeService.Mode.SYMBOLS, OfflineImeService.Mode.ENGLISH,
                OfflineImeService.Mode.STROKE};
        LinearLayout row = null;
        for (int i = 0; i < titles.length; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(HORIZONTAL);
                row.setBaselineAligned(false);
                choices.addView(row, new LayoutParams(-1, -2));
            }
            addLayoutChoice(row, titles[i], subtitles[i], actions[i], currentMode == modes[i]);
        }
        LinearLayout utilities = new LinearLayout(getContext());
        utilities.setOrientation(HORIZONTAL);
        choices.addView(utilities, new LayoutParams(-1, dp(54)));
        TextView help = addLayoutChooserAction(utilities, "拼音帮助", false, 13);
        help.setOnClickListener(v -> {
            RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "拼音输入提示", theme);
            TextView text = new TextView(getContext()); text.setTextSize(15); text.setTextColor(theme.text); text.setPadding(dp(12), dp(12), dp(12), dp(12));
            text.setText("拼音路径：长音节在前，同长度按 A–Z 排列。点击选择读音，长按可编辑、只解锁此音节或原文上屏。\n\n小鹤双拼：每个音节两个按键，键帽上方显示韵母。单字母零声母双击，如 a→aa；两字母零声母直接输入，如 ai；三字母零声母用首字母加韵母键，如 ang→ah。\n\n空格左右滑动移动光标，上滑切换选择。回车先确认拼音，再次点击才执行发送或换行。");
            ScrollView helpScroll = new ScrollView(getContext()); helpScroll.addView(text); menu.content(helpScroll); showCardMenu(help, menu);
        });
        help.setContentDescription("拼音路径与小鹤双拼帮助");
        TextView placement = addLayoutChooserAction(utilities, "单手 · 浮动", false, 13);
        placement.setOnClickListener(v -> showPlacementMenu(placement));
        placement.setContentDescription("单手、浮动与键盘尺寸");
        boolean privacy = renderSettings.getBoolean("privacy_mode", false);
        TextView privacyToggle = addLayoutChooserAction(utilities, privacy ? "关闭隐私" : "开启隐私", privacy, 13);
        privacyToggle.setOnClickListener(v -> callback.onKey("隐私模式"));
        privacyToggle.setContentDescription(privacy ? "关闭隐私模式" : "开启隐私模式");
        scroll.addView(choices, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1f));
        animatePanelIn(scroll);
        addLayoutChooserFooter();
    }

    private void addLayoutChooserFooter() {
        LinearLayout footer = new LinearLayout(getContext());
        footer.setOrientation(HORIZONTAL);
        int height = Math.max(dp(54), bottomKeyHeight());
        String[] labels = {"手写", "语音", ((OfflineImeService) getContext()).isNameMode() ? "退出人名" : "人名", "返回"};
        String[] actions = {"手写", "语音", "人名模式", "返回"};
        for (int i = 0; i < labels.length; i++) {
            String action = actions[i];
            TextView button = addLayoutChooserAction(footer, labels[i], false, 15);
            button.setOnClickListener(v -> callback.onKey(action));
            if ("人名模式".equals(action))
                button.setContentDescription("退出人名".equals(labels[i]) ? "退出人名模式" : "开启人名模式");
        }
        addView(footer, new LayoutParams(-1, height));
    }

    private TextView addLayoutChooserAction(LinearLayout row, String label, boolean selected, int textSize) {
        TextView action = new TextView(getContext());
        action.setText(label); action.setTextSize(textSize); action.setTextColor(theme.accent);
        action.setGravity(Gravity.CENTER); action.setIncludeFontPadding(false);
        action.setSingleLine(true); action.setEllipsize(android.text.TextUtils.TruncateAt.END);
        action.setMinHeight(dp(UiTokens.MIN_TOUCH));
        action.setBackground(layoutChooserBackground(selected));
        LayoutParams params = new LayoutParams(0, dp(UiTokens.MIN_TOUCH), 1f);
        int gap = dp(3);
        params.setMargins(gap, gap, gap, gap);
        row.addView(action, params);
        return action;
    }

    private android.graphics.drawable.StateListDrawable layoutChooserBackground(boolean selected) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, layoutChooserSurface(selected, true));
        states.addState(new int[]{}, layoutChooserSurface(selected, false));
        return states;
    }

    private GradientDrawable layoutChooserSurface(boolean selected, boolean pressed) {
        int surface = selected || pressed ? blendColor(theme.key, theme.accent,
                selected ? (dark ? 0.23f : 0.10f) : (dark ? 0.18f : 0.07f)) : theme.key;
        GradientDrawable background = roundRect(surface, UiTokens.RADIUS_CARD);
        background.setStroke(dp(selected ? 2 : 1), selected ? theme.accent
                : blendColor(theme.key, theme.accent, dark ? 0.55f : 0.28f));
        return background;
    }

    private void addLayoutChoice(LinearLayout parent, String title, String subtitle,
                                 String action, boolean selected) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(3), dp(10), dp(3));
        card.setMinimumHeight(dp(UiTokens.MIN_TOUCH));
        int accent = theme.accent;
        int foreground = theme.text;
        card.setBackground(layoutChooserBackground(selected));
        card.setContentDescription(title + "，" + subtitle + "，"
                + (selected ? "当前布局" : "点击切换"));
        card.setOnClickListener(view -> {
            if (hardwareCompactMode) callback.onKey("展开软键盘");
            callback.onKey(selected ? "返回" : action);
        });

        LinearLayout titleRow = new LinearLayout(getContext());
        titleRow.setOrientation(HORIZONTAL); titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setBaselineAligned(false);
        TextView label = new TextView(getContext()); label.setText(title);
        label.setTextSize(14); label.setTextColor(foreground); label.setGravity(Gravity.CENTER_VERTICAL);
        label.setIncludeFontPadding(false);
        label.setSingleLine(true); label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setTypeface(android.graphics.Typeface.DEFAULT,
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        TextView status = new TextView(getContext()); status.setText(selected ? "✓" : "›");
        status.setTextSize(selected ? 18 : 20); status.setGravity(Gravity.CENTER);
        status.setIncludeFontPadding(false);
        status.setTextColor(accent);
        titleRow.addView(label, new LayoutParams(0, -2, 1f));
        titleRow.addView(status, new LayoutParams(dp(24), -2));
        card.addView(titleRow, new LayoutParams(-1, -2));
        TextView description = new TextView(getContext());
        description.setText(subtitle);
        description.setTextSize(11);
        description.setTextColor(dark ? 0xffaeb7c4 : 0xff677180);
        description.setGravity(Gravity.CENTER_VERTICAL);
        description.setIncludeFontPadding(false);
        description.setSingleLine(true);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams descriptionParams = new LayoutParams(-1, -2);
        descriptionParams.topMargin = dp(2);
        card.addView(description, descriptionParams);

        // Equal-width columns with natural content height prevent both horizontal
        // overflow and vertically clipped subtitles at low keyboard heights.
        LayoutParams params = new LayoutParams(0, -1, 1f);
        int gap = dp(3);
        params.setMargins(gap, gap, gap, gap);
        parent.addView(card, params);
    }

    private void renderPinyinPaths(OfflineImeService.Mode mode, String input) {
        if (mode != OfflineImeService.Mode.NINE || ninePathPanel == null || ninePathTouched) return;
        OfflineImeService service = (OfflineImeService) getContext();
        PinyinPathEditor.Segment focus = !input.isEmpty() && service.candidateSurfaceReady()
                ? service.focusedPinyinSegment() : null;
        int slotIndex = 0;
        int focusStart = -1;
        if (focus != null) {
            java.util.Map<String, PinyinPathEditor.Segment> choices = new java.util.TreeMap<>(PinyinDisplayOrder.READINGS);
            for (PinyinPathEditor.Segment option : service.ninePinyinChoiceSegments(focus))
                for (String reading : service.pinyinSyllableChoices(option)) choices.putIfAbsent(reading, option);
            for (java.util.Map.Entry<String, PinyinPathEditor.Segment> choice : choices.entrySet()) {
                String reading = choice.getKey(); PinyinPathEditor.Segment option = choice.getValue();
                boolean selected = service.pinyinReadingSelected(option, reading);
                bindNinePathSlot(slotIndex++, reading,
                        "选择音节:" + input + ":" + option.start + ":" + option.end + ":" + reading,
                        selected, "选择读音 " + reading + "，按长度和字母排序");
            }
            if (slotIndex > 0) focusStart = focus.start;
        }
        if (slotIndex == 0) {
            if (ninePathChoicePool.isEmpty() || !ninePathChoicePool.get(0).quickSymbol) {
                for (String symbol : NINE_IDLE_SYMBOLS) bindNineSymbolSlot(slotIndex++, symbol);
            } else {
                slotIndex = NINE_IDLE_SYMBOLS.length;
            }
        }
        for (int i = slotIndex; i < ninePathChoicePool.size(); i++)
            ninePathChoicePool.get(i).view.setVisibility(GONE);
        if ((!input.equals(renderedNinePathInput) || focusStart != renderedNineFocusStart)
                && ninePathScroll.getScrollY() != 0) ninePathScroll.scrollTo(0, 0);
        renderedNinePathInput = input;
        renderedNineFocusStart = focusStart;
    }

    private void bindNinePathSlot(int index, CharSequence label, String action, boolean selected, String description) {
        NinePathSlot slot = ensureNinePathSlot(index);
        slot.quickSymbol = false;
        slot.view.setOpticalCentering(false);
        slot.action = action;
        slot.view.setMinimumHeight(0);
        int viewport = ninePathScroll.getHeight() - ninePathScroll.getPaddingTop() - ninePathScroll.getPaddingBottom();
        // Match the idle rail: each reading fills one quarter of the rail height,
        // so four pinyin choices line up exactly with four grid cells.
        setNinePathSlotSize(slot, viewport > 0 ? Math.max(dp(32), viewport / 4) : dp(44), 0, 0f);
        slot.view.setTextSize(14);
        slot.view.setPadding(dp(2), dp(5), dp(2), dp(5));
        slot.view.setText(label); slot.label = label.toString();
        slot.view.setTypeface(theme.keyTypeface(),
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        fitNinePathLabel(slot);
        int backgroundColor = selected ? blendColor(theme.key, theme.accent, dark ? 0.24f : 0.14f) : Color.TRANSPARENT;
        int textColor = selected ? KeyboardTheme.readableText(theme.accent, backgroundColor) : theme.keyForeground(true, false);
        if (selected != slot.selected || textColor != slot.textColor) {
            slot.view.setTextColor(textColor);
            slot.textColor = textColor;
        }
        description = (selected ? "已选，" : "") + description;
        if (!description.equals(slot.description)) {
            slot.view.setContentDescription(description);
            slot.description = description;
        }
        if (!slot.hasStyle || backgroundColor != slot.backgroundColor) {
            android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed},
                    roundRect(blendColor(theme.key, theme.accent, dark ? 0.28f : 0.14f), 8));
            states.addState(new int[]{}, roundRect(backgroundColor, 8));
            slot.view.setBackground(states);
            slot.backgroundColor = backgroundColor;
            slot.hasStyle = true;
        }
        AccessibilitySupport.selected(slot.view, selected);
        slot.selected = selected;
        if (slot.view.getVisibility() != VISIBLE) slot.view.setVisibility(VISIBLE);
    }

    private void bindNineSymbolSlot(int index, String symbol) {
        NinePathSlot slot = ensureNinePathSlot(index);
        boolean styleChanged = !slot.hasStyle || !slot.quickSymbol
                || slot.backgroundColor != theme.function;
        slot.quickSymbol = true;
        slot.view.setOpticalCentering(true);
        AccessibilitySupport.selected(slot.view, false);
        slot.selected = false;
        if (!symbol.equals(slot.label)) {
            slot.view.setText(symbol);
            slot.label = symbol;
        }
        slot.view.setTextSize(17);
        slot.view.setTypeface(theme.keyTypeface());
        slot.view.setMinimumHeight(0);
        int railText = theme.keyForeground(true, false);
        slot.view.setTextColor(railText);
        slot.textColor = railText;
        slot.view.setPadding(dp(2), 0, dp(2), 0);
        // Idle shortcuts sit inside the unified rail container with flush hairline dividers.
        int viewport = ninePathScroll.getHeight() - ninePathScroll.getPaddingTop() - ninePathScroll.getPaddingBottom();
        setNinePathSlotSize(slot, viewport > 0 ? Math.max(dp(32), viewport / 4) : dp(44), 0, 0f);
        String description = "插入快捷符号 " + symbol;
        if (!description.equals(slot.description)) {
            slot.view.setContentDescription(description);
            slot.description = description;
        }
        if (styleChanged) {
            float density = getResources().getDisplayMetrics().density;
            int pressedBg = blendColor(theme.function, theme.accent, dark ? 0.28f : 0.16f);
            int dividerColor = KeyboardTheme.withAlpha(theme.text, dark ? 0x20 : 0x16);
            boolean showDivider = index + 1 < NINE_IDLE_SYMBOLS.length;
            slot.view.setBackground(new RailSlotDrawable(pressedBg, dividerColor, showDivider, density));
            slot.backgroundColor = theme.function;
            slot.hasStyle = true;
        }
        if (slot.view.getVisibility() != VISIBLE) slot.view.setVisibility(VISIBLE);
    }

    private NinePathSlot ensureNinePathSlot(int index) {
        while (ninePathChoicePool.size() <= index) {
            TouchTrackingTextView view = new TouchTrackingTextView(getContext());
            view.setGravity(Gravity.CENTER);
            view.setMaxLines(1);
            view.setEllipsize(android.text.TextUtils.TruncateAt.END);
            view.setIncludeFontPadding(false);
            view.setPadding(dp(4), dp(3), dp(4), dp(3));
            NinePathSlot slot = new NinePathSlot(view);
            view.addOnLayoutChangeListener((changed, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (right - left != oldRight - oldLeft && !slot.quickSymbol) fitNinePathLabel(slot);
            });
            view.setTouchObserver(event -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN)
                    slot.pressedAction = slot.quickSymbol ? slot.label : slot.action;
                else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) slot.pressedAction = null;
            });
            view.setOnClickListener(clicked -> {
                activatePathAction(view, slot.pressedAction == null
                        ? slot.quickSymbol ? slot.label : slot.action : slot.pressedAction);
                slot.pressedAction = null;
            });
            view.setOnLongClickListener(pressed -> {
                if (slot.quickSymbol) return false;
                showPinyinEditMenu(view, slot.action); return true;
            });
            LayoutParams params = new LayoutParams(-1, dp(34));
            params.setMargins(dp(3), dp(2), dp(3), dp(2));
            ninePathPanel.addView(view, params);
            ninePathChoicePool.add(slot);
        }
        return ninePathChoicePool.get(index);
    }

    private void fitNinePathLabel(NinePathSlot slot) {
        int width = slot.view.getWidth() - slot.view.getPaddingLeft() - slot.view.getPaddingRight();
        if (width <= 0 || slot.quickSymbol) return;
        android.graphics.Paint measure = new android.graphics.Paint(slot.view.getPaint());
        measure.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity);
        float measured = measure.measureText(slot.label);
        slot.view.setTextSize(measured > width ? Math.max(11, 14 * width / measured) : 14);
    }

    private void setNinePathSlotSize(NinePathSlot slot, int height, int verticalMargin, float weight) {
        LayoutParams params = (LayoutParams) slot.view.getLayoutParams();
        int horizontalMargin = slot.quickSymbol ? 0 : dp(3);
        if (params.height != height || params.leftMargin != horizontalMargin
                || params.topMargin != verticalMargin || params.rightMargin != horizontalMargin
                || params.bottomMargin != verticalMargin || params.weight != weight) {
            params.height = height;
            params.weight = weight;
            params.setMargins(horizontalMargin, verticalMargin, horizontalMargin, verticalMargin);
            slot.view.setLayoutParams(params);
        }
    }

    private static int blendColor(int base, int overlay, float amount) {
        return CandidateHeaderView.blendColor(base, overlay, amount);
    }

    private String composingReading(String raw) {
        if (raw.isEmpty() || !renderSettings.getBoolean("show_composing", true)) return "";
        return ((OfflineImeService) getContext()).currentPinyinPath();
    }

    public void showCandidatePage(OfflineImeService.Mode mode, String input,
                                  List<PinyinDictionary.Entry> words, int requestedPage) {
        if (candidateListShown && (expandedCandidatesTouched || activeMenu != null)) {
            expandedPageRefreshPending = true;
            return;
        }
        expandedPageRefreshPending = false;
        OfflineImeService service = (OfflineImeService) getContext();
        String pageKey = mode.name() + ':' + input + ':' + service.activePinyinPath();
        boolean sameSelection = pageKey.equals(expandedCandidateKey);
        if (candidateListShown && sameSelection && words == expandedCandidateWords
                && expandedCandidatesScroll != null && expandedCandidateStyleRevision == styleRevision) {
            expandedPageRefreshPending = false;
            return;
        }
        int previousScrollY = expandedCandidatesScroll == null || !sameSelection
                ? 0 : expandedCandidatesScroll.getScrollY();
        String focusedWord = sameSelection && expandedCandidatesScroll instanceof CandidatePanel
                ? ((CandidatePanel) expandedCandidatesScroll).focusedWord() : "";
        candidateListShown = true;
        applyLayoutPreferences();
        hideComposingHeader();
        // The expanded page is a focused candidate surface. Keeping the normal
        // tool strip here wastes one full row and makes the page feel nested.
        header.setToolbarVisibility(GONE);
        header.hideCandidateBar();
        composing.setVisibility(GONE);
        removeRows();
        expandedCandidateKey = pageKey;
        expandedCandidateStyleRevision = styleRevision;
        int count = words == null ? 0 : words.size();
        ArrayList<Integer> order = new ArrayList<>(count);
        for (int i = 0; i < count; i++) order.add(i);
        header.showExpandedTitle(mode, input, composingReading(input), count, theme, dp(candidateHeightDp()));

        expandedCandidateWords = words == null ? java.util.Collections.emptyList() : words;
        CandidateTextStyle pageStyle = candidateStyle();
        CandidatePanel panel = new CandidatePanel(getContext(), expandedCandidateWords, order,
                pageStyle, new CandidatePanel.Host() {
            public void style(TextView view, String word, int position) {
                CandidateHeaderView.applyCandidateStyle(view, word, position == 0, theme, pageStyle,
                        pageStyle.pageNumbers && position >= 0 ? position + 1 : 0, true);
            }
            public void select(PinyinDictionary.Entry entry) { callback.onCandidateEntry(entry); }
            public void touching(boolean active) {
                expandedCandidatesTouched = active;
                if (!active && expandedPageRefreshPending && activeMenu == null) service.refreshPinyinPaths();
            }
        });
        expandedCandidatesScroll = panel;
        addView(panel, new LayoutParams(-1, 0, 1f));
        addBottomMappedFixed(new String[]{"⌫", "空格", "返回"},
                new String[]{"⌫", "空格", "返回"}, bottomKeyHeight());
        panel.post(() -> {
            if (expandedCandidatesScroll == panel) {
                panel.scrollTo(0, previousScrollY);
                panel.scrollToWord(focusedWord);
            }
        });
    }

    public void showTools() {
        applyLayoutPreferences();
        OfflineImeService service = (OfflineImeService) getContext();
        if (editorPanel != null && editorPanel.getParent() == this
                && editorPanel.styleRevision() == styleRevision) {
            editorPanel.updateActionStates(service.selectionActive(), service.hasEditorSelection());
            return;
        }
        activeToolbarAction = "工具";
        addIconToolbar();
        hideComposingHeader();
        removeRows();
        editorPanel = new EditorPanelView(getContext(), theme, callback, this::showCardMenu, styleRevision);
        addView(editorPanel, new LayoutParams(-1, 0, 1f));
        animatePanelIn(editorPanel);
        editorPanel.updateActionStates(service.selectionActive(), service.hasEditorSelection());
    }

    private ClipboardPanel clipboardPanel(boolean phrases) {
        applyLayoutPreferences();
        activeToolbarAction = phrases ? "快捷短语" : "剪贴板";
        if (clipboardPanel != null && clipboardPanel.getParent() == this
                && clipboardPanel.styleRevision() == styleRevision) {
            clipboardPanelShown = true;
            header.setVisibility(GONE);
            return clipboardPanel;
        }
        hideComposingHeader();
        removeRows();
        clipboardPanelShown = true;
        header.setVisibility(GONE);
        ClipboardPanel panel = new ClipboardPanel(getContext(), callback, theme, dark,
                this::showCardMenu, () -> browsingPanelExpanded, this::toggleBrowsingPanelExpanded);
        panel.setStyleRevision(styleRevision);
        clipboardPanel = panel;
        addView(panel, new LayoutParams(-1, 0, 1f));
        animatePanelIn(panel);
        return panel;
    }
    public void showClipboardHistory(List<ClipboardHistoryStore.Entry> values, String filter,
                                    String query, boolean confirmingClear, boolean undoAvailable,
                                    boolean multiSelect, Set<String> selected) {
        clipboardPanel(false).showClipboardHistory(values, filter, query, confirmingClear, undoAvailable, multiSelect, selected);
    }
    public void showQuickPhrases(List<QuickPhraseStore.Entry> phrases, String status) {
        clipboardPanel(true).showQuickPhrases(phrases, status);
    }
    public void showClipboardEnablePrompt() { clipboardPanel(false).showClipboardEnablePrompt(); }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    public void showVoice(String status, String preview, boolean finishing, boolean paused,
                          float audioLevel, long elapsedMs, boolean segmentCommitMode,
                          String draftPreview, String quickSendLabel) {
        applyLayoutPreferences();
        if (voicePanel == null || voicePanel.getParent() != this
                || voicePanel.styleRevision() != styleRevision) {
            activeToolbarAction = "语音";
            // Keep the active toolbar view hierarchy intact while hold-to-talk owns the touch stream.
            if (!voiceHoldActive) addIconToolbar();
            hideComposingHeader();
            removeRows();
            voicePanel = new VoicePanelView(getContext(), theme, callback, styleRevision,
                    bottomKeyHeight(), nineKeyHorizontalGap(), nineKeyVerticalGap());
            addView(voicePanel, new LayoutParams(-1, 0, 1f));
            animatePanelIn(voicePanel);
        }
        voicePanel.update(status, preview, finishing, paused, audioLevel, elapsedMs,
                segmentCommitMode, draftPreview, quickSendLabel);
    }

    public void updateVoiceAudio(float audioLevel, long elapsedMs, boolean activeListening) {
        if (voicePanel != null && voicePanel.getParent() == this) {
            voicePanel.updateAudio(audioLevel, elapsedMs, activeListening);
        }
    }

    public void showHandwriting() {
        applyLayoutPreferences();
        activeToolbarAction = "手写";
        if (handwritingPanel == null) {
            hideComposingHeader();
            removeRows();
            handwritingPanel = new HandwritingPanel(((OfflineImeService) getContext()).isHandwritingWordCreation());
        }
        // On short landscape screens, the panel controls and return key leave
        // more room for ink than the general-purpose toolbar.
        boolean compact = handwritingTargetHeight() < dp(260);
        if (!compact) addIconToolbar();
        header.setVisibility(compact ? GONE : toolbarRow.getVisibility());
        handwritingPanel.bind(compact);
    }

    void setHandwritingFullscreen(boolean fullscreen) {
        if (handwritingFullscreen == fullscreen) return;
        handwritingFullscreen = fullscreen;
        requestApplyInsets();
        requestLayout();
    }

    private int handwritingTargetHeight() {
        int screenHeight = getResources().getConfiguration().screenHeightDp;
        return dp(handwritingFullscreen ? screenHeight : screenHeight / 2);
    }

    HandwritingView handwritingInput() {
        return handwritingPanel == null ? null : handwritingPanel.pad;
    }

    void closeHandwritingPanel() {
        if (handwritingPanel == null) return;
        dismissActiveMenu();
        removeRows();
    }

    private final class HandwritingPanel implements HandwritingView.Callback {
        final HandwritingView pad;
        final boolean creatingWord;
        final LinearLayout controls = new LinearLayout(getContext());
        final LinearLayout resultBar = new LinearLayout(getContext());
        final LinearLayout suggestions = new LinearLayout(getContext());
        final LinearLayout draftRow = new LinearLayout(getContext());
        final HorizontalScrollView candidateScroll = createStrip(suggestions);
        final HorizontalScrollView draftScroll = createStrip(draftRow);
        final LinearLayout bottom = new KeyTouchRow(getContext());
        final TextView status = new TextView(getContext());
        final TextView modeToggle, splitButton, sizeToggle, editToggle;
        KeyButton eraseKey, enterKey;
        List<String> choices = java.util.Collections.emptyList();
        String draft = "";
        boolean editing;
        KeyboardTheme styledTheme;

        HandwritingPanel(boolean creatingWord) {
            this.creatingWord = creatingWord;
            pad = new HandwritingView(getContext(), creatingWord, this);
            status.setText(pad.idlePrompt());
            status.setTextSize(12);
            status.setSingleLine();
            status.setEllipsize(android.text.TextUtils.TruncateAt.END);
            status.setGravity(Gravity.CENTER_VERTICAL);
            status.setPadding(dp(8), 0, dp(4), 0);
            controls.addView(status, new LayoutParams(0, -1, 1f));
            modeToggle = addControl(controls, "", () -> {
                pad.toggleContinuous();
                updateControls();
            });
            modeToggle.setEnabled(!creatingWord);
            splitButton = addControl(controls, "分字", pad::markCharacterBoundary);
            splitButton.setContentDescription("标记当前字已写完，继续写下一个字");
            sizeToggle = addControl(controls, "", () -> callback.onKey("切换手写屏幕"));

            FrameLayout results = new FrameLayout(getContext());
            results.addView(candidateScroll, new FrameLayout.LayoutParams(-1, -1));
            results.addView(draftScroll, new FrameLayout.LayoutParams(-1, -1));
            resultBar.addView(results, new LayoutParams(0, -1, 1f));
            editToggle = addControl(resultBar, "改字", () -> {
                editing = !editing;
                updateResultTab();
            });

            bottom.setGravity(Gravity.CENTER);
            addView(controls, new LayoutParams(-1, dp(38)));
            addView(resultBar, new LayoutParams(-1, dp(44)));
            LayoutParams padParams = new LayoutParams(-1, 0, 1f);
            padParams.setMargins(dp(6), dp(4), dp(6), dp(4));
            addView(pad, padParams);
            addView(bottom, new LayoutParams(-1, unifiedBottomKeyHeight()));
        }

        void bind(boolean compact) {
            setRowHeight(controls, dp(compact ? 34 : 40));
            setRowHeight(resultBar, dp(compact ? 39 : 44));
            setRowHeight(bottom, unifiedBottomKeyHeight());
            if (styledTheme != theme) {
                styledTheme = theme;
                pad.applyTheme(theme);
                status.setTextColor(KeyboardTheme.readableText(theme.text, theme.background));
                int controlColor = KeyboardTheme.readableText(theme.accent, theme.background);
                modeToggle.setTextColor(controlColor);
                splitButton.setTextColor(controlColor);
                sizeToggle.setTextColor(controlColor);
                editToggle.setTextColor(controlColor);
                bottom.removeAllViews();
                eraseKey = addKey(bottom, "撤一笔", "手写删除", 1.15f);
                addKey(bottom, "清空", "清空手写", 0.9f);
                addKey(bottom, "返回", "返回手写", 0.9f);
                addKey(bottom, "空格", "空格", 1.2f);
                enterKey = addKey(bottom, "确认", "回车手写", 1.05f);
                enterKey.setActionIcon(R.drawable.ic_key_enter, "确认");
                enterKey.setEmphasized();
                bindChoices();
            }
            updateControls();
            onInkChanged(pad.hasInk());
        }

        private void setRowHeight(View row, int height) {
            ViewGroup.LayoutParams params = row.getLayoutParams();
            if (params.height == height) return;
            params.height = height;
            row.setLayoutParams(params);
        }

        private TextView addControl(LinearLayout row, String label, Runnable action) {
            TextView button = new TextView(getContext());
            button.setText(label);
            button.setSingleLine();
            button.setGravity(Gravity.CENTER);
            button.setTextSize(14);
            button.setMinWidth(dp(48));
            button.setPadding(dp(5), 0, dp(5), 0);
            button.setOnClickListener(view -> action.run());
            row.addView(button, new LayoutParams(-2, -1));
            return button;
        }

        private HorizontalScrollView createStrip(LinearLayout row) {
            row.setGravity(Gravity.CENTER_VERTICAL);
            HorizontalScrollView scroll = new HorizontalScrollView(getContext());
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(row, new HorizontalScrollView.LayoutParams(-2, -1));
            return scroll;
        }

        private void updateControls() {
            modeToggle.setText(pad.isContinuous() ? "连写" : "单字");
            modeToggle.setContentDescription(pad.isContinuous() ? "连写模式，点击切换单字"
                    : "单字模式，点击切换连写");
            splitButton.setVisibility(pad.isContinuous() ? VISIBLE : GONE);
            sizeToggle.setText(handwritingFullscreen ? "半屏" : "全屏");
            sizeToggle.setContentDescription(handwritingFullscreen ? "切换到半屏手写" : "切换到全屏手写");
        }

        @Override public void onInkChanged(boolean hasInk) {
            eraseKey.setText(hasInk || creatingWord ? "撤一笔" : "退格");
            eraseKey.setContentDescription(hasInk || creatingWord ? "撤销上一笔" : "删除光标前的文字");
            eraseKey.setEnabled(hasInk || !creatingWord);
            String action = hasInk ? "确认" : ((OfflineImeService) getContext()).editorActionLabel();
            enterKey.setActionCaption(action);
            enterKey.setContentDescription(hasInk ? "确认手写候选" : action);
        }

        @Override public void onStatus(String message) { status.setText(message); }

        @Override public void onConfirm(String value) { callback.onKey("手写字:" + value); }

        @Override public void onChoices(List<String> values, String value) {
            choices = values;
            draft = value;
            if (draft.isEmpty()) editing = false;
            bindChoices();
            candidateScroll.scrollTo(0, 0);
        }

        private void bindChoices() {
            suggestions.removeAllViews();
            if (choices.isEmpty()) {
                TextView hint = new TextView(getContext());
                hint.setText("停笔后显示候选");
                hint.setTextSize(14);
                hint.setTextColor(KeyboardTheme.readableText(theme.text, theme.background));
                hint.setGravity(Gravity.CENTER_VERTICAL);
                hint.setPadding(dp(8), 0, dp(8), 0);
                suggestions.addView(hint, new LayoutParams(-2, -1));
            }
            for (String value : choices) {
                TextView candidate = addChoice(suggestions, value);
                candidate.setOnClickListener(view -> pad.choose(value));
            }
            draftRow.removeAllViews();
            int[] points = draft.codePoints().toArray();
            for (int i = 0; i < points.length; i++) {
                int position = i;
                String character = new String(Character.toChars(points[i]));
                TextView button = addChoice(draftRow, character);
                button.setContentDescription("修改第 " + (position + 1) + " 个字 " + character);
                button.setOnClickListener(view -> showCharacterChoices(button, position));
            }
            updateResultTab();
        }

        private TextView addChoice(LinearLayout row, String value) {
            TextView item = new TextView(getContext());
            item.setText(value);
            item.setTextSize(20);
            item.setTextColor(KeyboardTheme.readableText(theme.text, theme.key));
            item.setGravity(Gravity.CENTER);
            item.setMinWidth(dp(42));
            item.setSingleLine();
            item.setPadding(dp(12), 0, dp(12), 0);
            item.setBackground(roundRect(theme.key, Math.round(theme.radius)));
            LayoutParams params = new LayoutParams(-2, -1);
            params.setMargins(dp(2), dp(2), dp(2), dp(2));
            row.addView(item, params);
            return item;
        }

        private void updateResultTab() {
            editToggle.setText(editing ? "候选" : "改字");
            editToggle.setVisibility(draft.isEmpty() ? GONE : VISIBLE);
            candidateScroll.setVisibility(editing ? GONE : VISIBLE);
            draftScroll.setVisibility(editing ? VISIBLE : GONE);
        }

        private void showCharacterChoices(TextView anchor, int position) {
            int expectedRevision = pad.revision();
            RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(),
                    "修改第 " + (position + 1) + " 个字", theme);
            for (String choice : pad.alternativesFor(position)) {
                menu.item(choice, null, null, false, false,
                        () -> pad.replaceDraftCharacter(expectedRevision, position, choice));
            }
            menu.item("删除这个字", null, null, false, true,
                    () -> pad.replaceDraftCharacter(expectedRevision, position, ""));
            showCardMenu(anchor, menu);
        }
    }

    private String selectedEmojiCategory = "最近";
    private String shownEmojiQuery = "";
    private boolean emojiMarkers;
    private boolean emojiPanelShown;
    private String emojiPanelSurfaceKey;
    private android.widget.ListView emojiContent;
    private EmojiGridAdapter emojiGrid;
    private TextView emojiEmpty;
    private ScrollView emojiCategories;
    private android.widget.HorizontalScrollView emojiAuxBar;
    private final java.util.Map<String, TextView> emojiCategoryTabs = new java.util.LinkedHashMap<>();

    private android.content.SharedPreferences emojiPreferences() {
        return getContext().getSharedPreferences("emoji", Context.MODE_PRIVATE);
    }

    void showEmojiPanel(String query) {
        applyLayoutPreferences();
        boolean newQuery = !shownEmojiQuery.equals(query);
        if (emojiPanelShown && emojiContent != null && emojiContent.getParent() != null
                && renderedSurfaceKey.equals(emojiPanelSurfaceKey)) {
            if (newQuery) {
                shownEmojiQuery = query;
                showEmojiToolbar();
                updateEmojiItems(false);
            }
            return;
        }
        shownEmojiQuery = query;
        emojiMarkers = renderSettings.getBoolean("emoji_legacy_markers", false)
                && "wechat".equals(emojiPreferences().getString("style", "system"));
        activeToolbarAction = "😊";
        hideComposingHeader();
        removeRows();
        showEmojiToolbar();

        // Left vertical category rail + right emoji grid maximizes visible emoji rows.
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        emojiCategories = buildEmojiCategoryRail(selectedEmojiCategory);
        body.addView(emojiCategories, new LayoutParams(dp(48), -1));

        LinearLayout rightPane = new LinearLayout(getContext());
        rightPane.setOrientation(VERTICAL);
        emojiAuxBar = new android.widget.HorizontalScrollView(getContext());
        emojiAuxBar.setHorizontalScrollBarEnabled(false);
        emojiAuxBar.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        emojiAuxBar.setVisibility(GONE);
        rightPane.addView(emojiAuxBar, new LayoutParams(-1, dp(34)));

        FrameLayout contentHost = new FrameLayout(getContext());
        emojiEmpty = new TextView(getContext());
        emojiEmpty.setGravity(Gravity.CENTER);
        emojiEmpty.setTextColor(theme.text);
        emojiEmpty.setVisibility(GONE);
        contentHost.addView(emojiEmpty, new FrameLayout.LayoutParams(-1, -1));
        emojiContent = new android.widget.ListView(getContext());
        emojiContent.setDivider(null);
        emojiContent.setSelector(android.R.color.transparent);
        emojiContent.setItemsCanFocus(true);
        emojiContent.setVerticalScrollBarEnabled(false);
        emojiGrid = new EmojiGridAdapter(getContext(), EmojiCatalog.get(getContext()), emojiPreferences(),
                theme, glyph -> callback.onKey("表情:" + glyph), this::showEmojiMenu);
        emojiContent.setAdapter(emojiGrid);
        contentHost.addView(emojiContent, new FrameLayout.LayoutParams(-1, -1));
        contentHost.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (emojiContent != null && emojiContent.getParent() == view && right - left != oldRight - oldLeft) {
                updateEmojiItems(true);
            }
        });
        rightPane.addView(contentHost, new LayoutParams(-1, 0, 1f));
        body.addView(rightPane, new LayoutParams(0, -1, 1f));
        addView(body, new LayoutParams(-1, 0, 1f));
        animatePanelIn(body);

        emojiPanelShown = true;
        emojiPanelSurfaceKey = renderedSurfaceKey;
        updateEmojiItems(false);
        if (!newQuery && emojiGrid.getCount() > 0)
            emojiContent.setSelectionFromTop(Math.min(savedEmojiPosition, emojiGrid.getCount() - 1), savedEmojiTop);
    }

    void selectEmojiCategory(String category) {
        boolean clearedSearch = !shownEmojiQuery.isEmpty();
        selectedEmojiCategory = category;
        shownEmojiQuery = "";
        if (clearedSearch) showEmojiToolbar();
        updateEmojiItems(false);
    }

    void setEmojiMarkers(boolean selected) {
        if (selected && !renderSettings.getBoolean("emoji_legacy_markers", false)) return;
        emojiPreferences().edit().putString("style", selected ? "wechat" : "system").apply();
        emojiMarkers = selected;
        shownEmojiQuery = "";
        showEmojiToolbar();
        updateEmojiItems(false);
    }

    void refreshEmojiItems() { updateEmojiItems(true); }

    void onEmojiCommitted(boolean skinToneChanged) {
        // Keep the "最近" grid stable during rapid repeated taps; skin-tone changes still refresh immediately.
        if (skinToneChanged) updateEmojiItems(true);
    }

    private void updateEmojiAuxBar(boolean searching) {
        if (emojiAuxBar == null) return;
        emojiAuxBar.removeAllViews();
        boolean editable = ((OfflineImeService) getContext()).mayRememberEdit();
        boolean showCustomAction = !searching && !emojiMarkers && editable
                && ("收藏".equals(selectedEmojiCategory) || "颜文字".equals(selectedEmojiCategory));
        if (!searching && !showCustomAction) {
            emojiAuxBar.setVisibility(GONE);
            return;
        }
        LinearLayout chips = new LinearLayout(getContext());
        chips.setOrientation(HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(dp(4), dp(2), dp(4), dp(2));
        if (searching) {
            for (String tag : EmojiCatalog.SEARCH_HOT_TAGS) {
                boolean active = tag.equals(shownEmojiQuery);
                TextView chip = new TextView(getContext());
                chip.setText(tag);
                chip.setTextSize(12);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(10), 0, dp(10), 0);
                chip.setTextColor(active ? theme.accent : theme.text);
                chip.setBackground(roundRect(active
                        ? blendColor(theme.key, theme.accent, dark ? 0.24f : 0.14f) : theme.key, 12));
                chip.setOnClickListener(v -> callback.onKey("快捷搜索表情:" + tag));
                LayoutParams lp = new LayoutParams(-2, dp(26));
                lp.setMargins(dp(2), 0, dp(2), 0);
                chips.addView(chip, lp);
            }
        } else {
            TextView addBtn = new TextView(getContext());
            addBtn.setText("+ 添加自定义表情 / 颜文字");
            addBtn.setTextSize(12);
            addBtn.setGravity(Gravity.CENTER);
            addBtn.setPadding(dp(12), 0, dp(12), 0);
            addBtn.setTextColor(theme.accent);
            addBtn.setBackground(roundRect(blendColor(theme.key, theme.accent, dark ? 0.22f : 0.12f), 12));
            addBtn.setOnClickListener(v -> callback.onKey("添加自定义表情"));
            LayoutParams lp = new LayoutParams(-2, dp(26));
            lp.setMargins(dp(2), 0, dp(2), 0);
            chips.addView(addBtn, lp);
        }
        emojiAuxBar.addView(chips, new android.widget.HorizontalScrollView.LayoutParams(-2, -1));
        emojiAuxBar.setVisibility(VISIBLE);
    }

    private void updateEmojiItems(boolean keepScroll) {
        if (emojiContent == null || emojiGrid == null) return;
        int first = keepScroll ? emojiContent.getFirstVisiblePosition() : 0;
        int top = keepScroll && emojiContent.getChildCount() > 0 ? emojiContent.getChildAt(0).getTop() : 0;
        boolean searching = !shownEmojiQuery.isEmpty() && !emojiMarkers;
        updateEmojiAuxBar(searching);
        for (var entry : emojiCategoryTabs.entrySet()) {
            boolean active = !searching && entry.getKey().equals(selectedEmojiCategory);
            TextView tab = entry.getValue();
            tab.setSelected(active);
            tab.setTextColor(active ? theme.accent : theme.text);
            tab.setBackground(active ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10) : null);
            if (active && emojiCategories != null) {
                tab.post(() -> {
                    if (emojiCategories != null) emojiCategories.scrollTo(0, Math.max(0, tab.getTop() - dp(36)));
                });
            }
        }
        if (emojiCategories != null) emojiCategories.setVisibility(emojiMarkers ? GONE : VISIBLE);

        EmojiCatalog catalog = EmojiCatalog.get(getContext());
        android.content.SharedPreferences prefs = emojiPreferences();
        boolean legacy = renderSettings.getBoolean("emoji_legacy_markers", false);
        List<String> values;
        if (emojiMarkers) {
            values = java.util.Arrays.asList(WeChatEmojiCatalog.values());
        } else if (searching) {
            boolean chinese = shownEmojiQuery.codePoints().anyMatch(code -> Character.UnicodeScript.of(code)
                    == Character.UnicodeScript.HAN);
            String query = chinese ? HanConverter.get(getContext()).toSimplified(shownEmojiQuery) : shownEmojiQuery;
            values = EmojiSearch.find(catalog, prefs, query, legacy);
        } else if ("最近".equals(selectedEmojiCategory)) {
            values = new java.util.ArrayList<>();
            java.util.HashSet<String> seenBases = new java.util.HashSet<>();
            for (String glyph : EmojiPreferences.recent(prefs)) {
                if (!legacy && WeChatEmojiCatalog.contains(glyph)) continue;
                if (!EmojiCatalog.visible(glyph) && !EmojiPreferences.isCustomEntry(prefs, glyph)) continue;
                String base = catalog.base(glyph);
                if (seenBases.add(base)) values.add(base);
            }
            if (values.size() < 24) {
                for (String fallback : catalog.values("最近")) {
                    if (seenBases.add(catalog.base(fallback))) values.add(fallback);
                    if (values.size() >= 30) break;
                }
            }
        } else if ("收藏".equals(selectedEmojiCategory)) {
            List<String> custom = EmojiPreferences.customEntries(prefs);
            List<String> favorites = EmojiPreferences.favorites(prefs);
            favorites.removeIf(glyph -> (!legacy && WeChatEmojiCatalog.contains(glyph))
                    || (!EmojiCatalog.visible(glyph) && !custom.contains(glyph)));
            values = new java.util.ArrayList<>();
            if (!custom.isEmpty()) {
                values.add(EmojiCatalog.SECTION_PREFIX + "自定义");
                values.addAll(custom);
            }
            if (!favorites.isEmpty()) {
                if (!custom.isEmpty()) values.add(EmojiCatalog.SECTION_PREFIX + "收藏");
                for (String fav : favorites) if (!custom.contains(fav)) values.add(fav);
            }
        } else {
            values = catalog.values(selectedEmojiCategory);
        }
        float density = getResources().getDisplayMetrics().density;
        int gridWidth = Math.round(((View) emojiContent.getParent()).getWidth() / density);
        if (gridWidth == 0) {
            int horizontalPadding = Math.round((getPaddingLeft() + getPaddingRight()) / density);
            gridWidth = KeyboardPlacement.width(getContext(), renderSettings) - horizontalPadding
                    - (emojiMarkers ? 0 : 48);
        }
        emojiGrid.submit(values, gridWidth);
        emojiContent.setVisibility(values.isEmpty() ? GONE : VISIBLE);
        emojiEmpty.setVisibility(values.isEmpty() ? VISIBLE : GONE);
        emojiEmpty.setText(searching ? "没有找到表情" : "长按表情可收藏或选择肤色");
        if (!values.isEmpty()) emojiContent.setSelectionFromTop(Math.min(first, emojiGrid.getCount() - 1), top);
    }

    private void showEmojiMenu(View anchor, String glyph) {
        EmojiCatalog catalog = EmojiCatalog.get(getContext());
        android.content.SharedPreferences prefs = emojiPreferences();
        List<String> tones = catalog.skinTones(glyph);
        boolean editable = ((OfflineImeService) getContext()).mayRememberEdit();
        if (tones.isEmpty() && !editable) return;
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), catalog.description(glyph), theme);
        String preferred = EmojiPreferences.preferred(prefs, catalog, glyph);
        for (String tone : tones) {
            menu.item(tone, catalog.description(tone), null, tone.equals(preferred), false,
                    () -> callback.onKey("表情肤色:" + tone));
        }
        if (editable) {
            boolean isCustom = EmojiPreferences.isCustomEntry(prefs, glyph);
            if (!isCustom) {
                List<String> favorites = EmojiPreferences.favorites(prefs);
                int index = favorites.indexOf(glyph);
                menu.item(index < 0 ? "收藏" : "取消收藏", null, null, false, false,
                        () -> callback.onKey("收藏表情:" + glyph));
                if ("收藏".equals(selectedEmojiCategory) && shownEmojiQuery.isEmpty()) {
                    if (index > 0) menu.item("向前移动", null, null, false, false,
                            () -> callback.onKey("表情前移:" + glyph));
                    if (index >= 0 && index + 1 < favorites.size()) menu.item("向后移动", null, null, false, false,
                            () -> callback.onKey("表情后移:" + glyph));
                }
            } else {
                menu.item("删除自定义表情", null, null, false, true,
                        () -> callback.onKey("删除自定义表情:" + glyph));
            }
            if ("最近".equals(selectedEmojiCategory) && shownEmojiQuery.isEmpty()) {
                String base = catalog.base(glyph);
                boolean inRecent = false;
                for (String item : EmojiPreferences.recent(prefs)) {
                    if (item.equals(glyph) || catalog.base(item).equals(base)) { inRecent = true; break; }
                }
                if (inRecent) {
                    menu.item("从最近移除", null, null, false, false,
                            () -> callback.onKey("移除最近表情:" + glyph));
                }
            }
            if ("收藏".equals(selectedEmojiCategory) || "颜文字".equals(selectedEmojiCategory)
                    || "组合".equals(selectedEmojiCategory)) {
                menu.item("添加自定义表情", null, null, false, false,
                        () -> callback.onKey("添加自定义表情"));
            }
        }
        showCardMenu(anchor, menu);
    }

    private void showEmojiToolbar() {
        toolbarRenderKey = null;
        toolbarRow.removeAllViews();
        toolbarRow.setPadding(dp(2), 0, dp(2), 0);
        toolbarRow.setBackgroundColor(Color.TRANSPARENT);
        header.setVisibility(VISIBLE);
        header.setToolbarVisibility(VISIBLE);
        header.applyHeight(dp(42));
        LinearLayout row = new KeyTouchRow(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean searching = !shownEmojiQuery.isEmpty() && !emojiMarkers;
        int expandIcon = browsingPanelExpanded ? R.drawable.ic_panel_collapse : R.drawable.ic_panel_expand;
        if (searching) {
            LinearLayout chip = new LinearLayout(getContext());
            chip.setOrientation(HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackground(roundRect(theme.key, 12));
            ImageView searchIcon = new ImageView(getContext());
            searchIcon.setImageResource(R.drawable.ic_panel_search);
            searchIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            searchIcon.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
            searchIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams searchIconLp = new LayoutParams(dp(16), dp(16));
            searchIconLp.setMargins(dp(8), 0, dp(2), 0);
            chip.addView(searchIcon, searchIconLp);
            TextView queryText = new TextView(getContext());
            queryText.setText(shownEmojiQuery);
            queryText.setTextSize(13);
            queryText.setTextColor(theme.text);
            queryText.setSingleLine(true);
            queryText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            queryText.setGravity(Gravity.CENTER_VERTICAL);
            queryText.setPadding(dp(4), 0, dp(4), 0);
            queryText.setContentDescription("搜索表情，当前：" + shownEmojiQuery);
            queryText.setOnClickListener(v -> callback.onKey("搜索表情"));
            chip.addView(queryText, new LayoutParams(0, -1, 1f));
            ImageView clear = new ImageView(getContext());
            clear.setImageResource(R.drawable.ic_panel_close);
            clear.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            clear.setPadding(dp(7), dp(7), dp(7), dp(7));
            clear.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
            clear.setContentDescription("清除表情搜索");
            clear.setOnClickListener(v -> callback.onKey("清除表情搜索"));
            chip.addView(clear, new LayoutParams(dp(30), -1));
            LayoutParams chipLp = new LayoutParams(0, dp(32), 1f);
            chipLp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(chip, chipLp);
            addFixedCompactPanelIconCell(row, expandIcon,
                    browsingPanelExpanded ? "恢复默认面板高度" : "展开面板高度",
                    browsingPanelExpanded, 36, this::toggleBrowsingPanelExpanded);
            View deleteCell = addFixedCompactPanelIconCell(row, R.drawable.ic_key_backspace,
                    "退格", false, 38, () -> callback.onKey("⌫"));
            bindRepeatDelete(deleteCell);
            addFixedCompactPanelCell(row, "返回", "返回键盘", false, 13, 44, () -> callback.onKey("返回表情"));
        } else {
            for (String action : new String[]{"符号", "剪贴板"})
                addCompactPanelCell(row, action, action, false, 13, () -> callback.onKey(action));
            if (!emojiMarkers) {
                addCompactPanelCell(row, "搜索", "搜索表情", false, 13,
                        () -> callback.onKey("搜索表情"));
            }
            if (renderSettings.getBoolean("emoji_legacy_markers", false)) {
                addCompactPanelCell(row, "Emoji", "系统表情", !emojiMarkers, 12, () -> callback.onKey("表情样式:system"));
                addCompactPanelCell(row, "黄脸", "黄脸文字标记", emojiMarkers, 12, () -> callback.onKey("表情样式:wechat"));
            }
            addCompactPanelIconCell(row, expandIcon,
                    browsingPanelExpanded ? "恢复默认面板高度" : "展开面板高度",
                    browsingPanelExpanded, this::toggleBrowsingPanelExpanded);
            View deleteCell = addCompactPanelIconCell(row, R.drawable.ic_key_backspace,
                    "退格", false, () -> callback.onKey("⌫"));
            bindRepeatDelete(deleteCell);
            addCompactPanelCell(row, "返回", "返回键盘", false, 13, () -> callback.onKey("返回表情"));
        }
        toolbarRow.addView(row, new LayoutParams(-1, -1));
    }

    private View addCompactPanelIconCell(LinearLayout row, int drawableRes, String description,
                                         boolean active, Runnable action) {
        return addCompactPanelIconCell(row, drawableRes, description, active, action, new LayoutParams(0, -1, 1f));
    }

    private View addFixedCompactPanelIconCell(LinearLayout row, int drawableRes, String description,
                                              boolean active, int widthDp, Runnable action) {
        return addCompactPanelIconCell(row, drawableRes, description, active, action, new LayoutParams(dp(widthDp), -1));
    }

    private View addCompactPanelIconCell(LinearLayout row, int drawableRes, String description,
                                         boolean active, Runnable action, LayoutParams cellParams) {
        FrameLayout cell = new FrameLayout(getContext());
        cell.setContentDescription(description);
        AccessibilitySupport.selected(cell, active);
        cell.setOnClickListener(v -> action.run());
        ImageView icon = new ImageView(getContext());
        icon.setImageResource(drawableRes);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(dp(7), dp(7), dp(7), dp(7));
        icon.setColorFilter(active ? theme.accent : theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setBackground(active
                ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10) : null);
        cell.addView(icon, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
        row.addView(cell, cellParams);
        return cell;
    }

    private void toggleBrowsingPanelExpanded() {
        browsingPanelExpanded = !browsingPanelExpanded;
        if (emojiPanelShown) showEmojiToolbar();
        requestLayout();
    }

    private View addCompactPanelCell(LinearLayout row, String label, String description,
            boolean active, int textSize, Runnable action) {
        return addCompactPanelCell(row, label, description, active, textSize, action, new LayoutParams(0, -1, 1f));
    }

    private View addFixedCompactPanelCell(LinearLayout row, String label, String description,
            boolean active, int textSize, int widthDp, Runnable action) {
        return addCompactPanelCell(row, label, description, active, textSize, action, new LayoutParams(dp(widthDp), -1));
    }

    private View addCompactPanelCell(LinearLayout row, String label, String description,
            boolean active, int textSize, Runnable action, LayoutParams cellParams) {
        FrameLayout cell = new FrameLayout(getContext());
        cell.setContentDescription(description);
        cell.setOnClickListener(v -> action.run());
        TextView face = new TextView(getContext());
        face.setText(label);
        face.setTextSize(textSize);
        face.setGravity(Gravity.CENTER);
        face.setSingleLine(true);
        face.setEllipsize(android.text.TextUtils.TruncateAt.END);
        face.setMinWidth(dp(32));
        face.setPadding(dp(4), 0, dp(4), 0);
        face.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams faceParams = new FrameLayout.LayoutParams(-2, dp(34), Gravity.CENTER);
        faceParams.setMargins(dp(1), 0, dp(1), 0);
        cell.addView(face, faceParams);
        updateCompactPanelSelection(cell, active);
        row.addView(cell, cellParams);
        return cell;
    }

    private void updateCompactPanelSelection(View cell, boolean active) {
        AccessibilitySupport.selected(cell, active);
        if (!(cell instanceof FrameLayout)) return;
        View child = ((FrameLayout) cell).getChildAt(0);
        if (!(child instanceof TextView)) return;
        TextView face = (TextView) child;
        face.setTextColor(active ? theme.accent : theme.text);
        face.setBackground(active
                ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10)
                : null);
    }

    private void bindRepeatDelete(View view) {
        final Runnable[] repeater = new Runnable[1];
        final boolean[] repeating = {false};
        repeater[0] = () -> {
            repeating[0] = true;
            callback.onKey("⌫");
            view.postDelayed(repeater[0], 55L);
        };
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    repeating[0] = false;
                    v.setPressed(true);
                    ((OfflineImeService) getContext()).beginDeleteRun();
                    v.postDelayed(repeater[0], android.view.ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_UP:
                    v.removeCallbacks(repeater[0]);
                    v.setPressed(false);
                    if (!repeating[0]) v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.removeCallbacks(repeater[0]);
                    v.setPressed(false);
                    return true;
                default:
                    return false;
            }
        });
    }

    private ScrollView buildEmojiCategoryRail(String selected) {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        column.setPadding(dp(1), dp(2), dp(3), dp(2));
        emojiCategoryTabs.clear();
        String[] categories = EmojiCatalog.CATEGORIES;
        for (int i = 0; i < categories.length; i++) {
            final String value = categories[i];
            boolean wordTab = "最近".equals(value) || "收藏".equals(value)
                    || "颜文字".equals(value) || "组合".equals(value) || "装饰".equals(value);
            boolean active = value.equals(selected);
            TextView tab = new TextView(getContext());
            tab.setText(EmojiCatalog.categoryLabel(value));
            tab.setTextSize(wordTab ? 12 : 19);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setContentDescription(value);
            tab.setSelected(active);
            tab.setPadding(dp(2), 0, dp(2), 0);
            tab.setTextColor(active ? theme.accent : theme.text);
            tab.setBackground(active
                    ? roundRect(blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f), 10)
                    : null);
            tab.setOnClickListener(v -> callback.onKey("表情分类:" + value));
            LayoutParams lp = new LayoutParams(-1, dp(36));
            lp.setMargins(0, dp(1), 0, dp(1));
            column.addView(tab, lp);
            emojiCategoryTabs.put(value, tab);
            if (active) tab.post(() -> scroll.scrollTo(0, Math.max(0, tab.getTop() - dp(36))));
        }
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    boolean dismissActiveMenu() {
        if (activeMenu == null) return false;
        activeMenu.dismiss();
        return true;
    }

    private void removeRows() {
        handwritingPanel = null;
        header.setVisibility(VISIBLE);
        clipboardPanelShown = false;
        clipboardPanel = null;
        keyboardOverflowSpace = null;
        editorPanel = null;
        voicePanel = null;
        if (symbolPanelShown && symbolContent != null) savedSymbolScroll = symbolContent.getScrollY();
        if (emojiPanelShown && emojiContent != null) {
            savedEmojiPosition = emojiContent.getFirstVisiblePosition();
            savedEmojiTop = emojiContent.getChildCount() == 0 ? 0 : emojiContent.getChildAt(0).getTop();
        }
        symbolPanelShown = false;
        symbolContent = null;
        symbolGrid = null;
        symbolCategoryTabs.clear();
        emojiPanelShown = false;
        emojiContent = null;
        emojiGrid = null;
        emojiEmpty = null;
        emojiCategories = null;
        emojiCategoryTabs.clear();
        letterButtons.clear();
        qwertyLetters.clear();
        editorActionKeys.clear();
        qwertyShifts.clear();
        tabletCapsKey = null;
        typingRowCount = 0;
        typingCapRows = 0;
        keyLayoutRefreshPending = false;
        ((OfflineImeService) getContext()).keyInputOrder().cancelAll();
        ninePathTouched = false;
        ninePathScroll = null;
        ninePathPanel = null;
        ninePathChoicePool.clear();
        renderedNinePathInput = null;
        renderedNineFocusStart = -1;
        renderedKeyboardKey = null;
        interactionHandler.removeCallbacksAndMessages(null);
        expandedCandidatesScroll = null;
        expandedCandidateWords = java.util.Collections.emptyList();
        header.resetForRowsRemoved();
        // Fixed header and hidden composing label precede every page's body.
        while (getChildCount() > 2) removeViewAt(2);
    }

    private void hideComposingHeader() {
        header.hideCandidateBar();
        composing.setVisibility(GONE);
        applyCandidateHeaderSizing();
    }

    private void addRow(String[] keys, boolean upper) {
        LinearLayout row = new KeyTouchRow(getContext());
        row.setGravity(Gravity.CENTER);
        for (String raw : keys) {
            String key = upper && raw.length() == 1 ? raw.toUpperCase(Locale.ROOT) : raw;
            addKey(row, key, 1f);
        }
        addView(row, new LayoutParams(-1, 0, 1f));
    }

    private void addNineRow(String[] labels, String[] actions) {
        LinearLayout row = new KeyTouchRow(getContext()); row.setGravity(Gravity.CENTER);
        android.content.SharedPreferences prefs = getContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
        for (int i = 0; i < labels.length; i++) {
            KeyboardTheme current = theme == null ? KeyboardTheme.from(getContext(), dark) : theme;
            KeyButton button = new KeyButton(getContext(), labels[i], false, current);
            String action = actions[i]; button.setOnClickListener(v -> { callback.onKey(action); });
            if (action.length() == 1 && !isFunctionKey(action)) button.enableKeyPreview();
            if (action.length() == 1 && action.charAt(0) >= '0' && action.charAt(0) <= '9') button.setOnLongClickListener(v -> { callback.onKey("长按数字:" + action); return true; });
            if ("⌫".equals(action)) button.setOnLongClickListener(v -> { callback.onKey("⌫词"); return true; });
            int gap = SettingsRepository.integer(prefs, "key_gap", 2); LayoutParams p = new LayoutParams(0, -1, 1f); p.setMargins(dp(gap), dp(gap), dp(gap), dp(gap)); row.addView(button, p);
        }
        addView(row, new LayoutParams(-1, 0, 1f));
    }

    private void addBottom(String[] keys) {
        addBottomMappedFixed(keys, keys, bottomKeyHeight());
    }

    private void addBottomFixed(String[] keys, int height) {
        String[] actions = keys.clone();
        for (int i = 0; i < keys.length; i++) {
            if ("0".equals(keys[i])) actions[i] = "长按数字:0";
        }
        addBottomMappedFixed(keys, actions, height);
    }

    private void addBottomMappedFixed(String[] labels, String[] actions, int height) {
        float[] weights = new float[labels.length];
        for (int i = 0; i < weights.length; i++) {
            String action = actions[i];
            weights[i] = "空格".equals(action) ? 3f : "回车".equals(action) ? 1.4f
                    : "⌫".equals(action) ? 1.3f : 1f;
        }
        addBottomProportioned(labels, actions, weights, height);
    }

    private void addBottomProportioned(String[] labels, String[] actions, float[] weights, int height) {
        LinearLayout row = new KeyTouchRow(getContext());
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            KeyButton button = addKey(row, label, actions[i], weights[i]);
            if (!label.equals(actions[i]) && !"回车".equals(actions[i]))
                button.setContentDescription(actions[i]);
        }
        addView(row, new LayoutParams(-1, height));
    }

    private void addKey(LinearLayout row, String key, float weight) {
        addKey(row, key, key, weight);
    }

    private KeyButton addKey(LinearLayout row, String key, String action, float weight) {
        return addKey(row, key, action, weight, nineKeyHorizontalGap(), nineKeyVerticalGap());
    }

    private KeyButton addKey(LinearLayout row, String key, String action,
                             float weight, int gap) {
        return addKey(row, key, action, weight, gap, gap);
    }

    private KeyButton addKey(LinearLayout row, String key, String action,
                             float weight, float horizontalGap, float verticalGap) {
        if ("回车".equals(action)) key = ((OfflineImeService) getContext()).editorActionLabel();
        KeyboardTheme current = theme == null ? KeyboardTheme.from(getContext(), dark) : theme;
        boolean space = "空格".equals(action);
        boolean digit = action.length() == 1 && action.charAt(0) >= '0' && action.charAt(0) <= '9';
        boolean character = space || digit || isCharacterAction(action);
        boolean function = !character && isFunctionKey(key, action);
        KeyButton button = new KeyButton(getContext(), key, function, current);
        if ((action.length() == 1 && !isFunctionKey(action)) || action.startsWith("长按数字:"))
            button.enableKeyPreview();
        if ("123".equals(action)) button.setContentDescription("切换数字键盘");
        if ("回车".equals(action)) {
            button.setActionIcon(R.drawable.ic_key_enter, key);
            button.setEmphasized();
            editorActionKeys.add(button);
        }
        button.setOnClickListener(v -> callback.onKey(action));
        if (space) button.setTrackpadActions(
                delta -> callback.onKey("移动光标:" + delta), () -> callback.onKey("选择"));
        if ("⌫".equals(key)) enableRepeatDelete(button);
        LayoutParams params = new LayoutParams(0, -1, weight);
        params.setMargins(dp(horizontalGap), dp(verticalGap), dp(horizontalGap), dp(verticalGap));
        row.addView(button, params);
        return button;
    }

    private int nineKeyHorizontalGap() {
        int requested = Math.max(0, Math.min(3, SettingsRepository.integer(renderSettings, "key_gap", KeyboardTheme.DEFAULT_GAP)));
        return KeyboardPlacement.width(getContext(), renderSettings) < 340 ? Math.min(1, requested) : requested;
    }

    private int nineKeyVerticalGap() {
        return Math.max(0, Math.min(3, SettingsRepository.integer(renderSettings, "key_gap", KeyboardTheme.DEFAULT_GAP)));
    }

    /** Letter columns use narrower gutters than the spacing between rows. */
    private float qwertyHorizontalGap() {
        int requested = nineKeyVerticalGap();
        float widthLimit = KeyboardPlacement.width(getContext(), renderSettings) < 360 ? 1f : 2.25f;
        return Math.min(widthLimit, requested * 0.75f);
    }

    private float qwertyVerticalGap() {
        int requested = nineKeyVerticalGap();
        return requested == 0 ? 0f : 0.75f + requested * 0.75f;
    }

    private float tabletHorizontalGap() {
        int requested = nineKeyVerticalGap();
        return requested == 0 ? 0f : 0.75f + requested * 0.75f;
    }

    private float tabletVerticalGap() {
        int requested = nineKeyVerticalGap();
        return requested == 0 ? 0f : 0.75f + requested * 0.75f;
    }

    /** 候选字体设置随 styleRevision（任意 candidate_ 设置变化或重新附着）刷新。 */
    private CandidateTextStyle candidateStyle() {
        if (candidateTextStyle == null || candidateTextStyleRevision != styleRevision) {
            candidateTextStyle = CandidateTextStyle.read(renderSettings);
            candidateTextStyleRevision = styleRevision;
        }
        return candidateTextStyle;
    }

    private int candidateHeightDp() {
        return candidateStyle().barHeight(getContext());
    }

    private void applyCandidateHeaderSizing() {
        header.applyHeight(dp(candidateHeightDp()));
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    public void releaseAudio() {
        interactionHandler.removeCallbacksAndMessages(null);
    }

    void trimMemory(boolean handwritingActive) {
        symbolTilePool.clear();
        if (!handwritingActive && handwritingPanel != null) {
            handwritingPanel.pad.trimMemory();
        }
    }

    void onKeyInputIdle() {
        if (keyLayoutRefreshPending) {
            keyLayoutRefreshPending = false;
            post(() -> ((OfflineImeService) getContext()).refreshPinyinPaths());
        }
    }

    @Override protected void onDetachedFromWindow() {
        ((OfflineImeService) getContext()).onKeyboardViewDetached(this);
        if (activeMenu != null) activeMenu.dismiss();
        ninePathTouched = false;
        header.cancelCandidateTouch();
        header.dismissComposingOverlay();
        interactionHandler.removeCallbacksAndMessages(null);
        if (settingsListenerRegistered) {
            renderSettings.unregisterOnSharedPreferenceChangeListener(renderSettingsListener);
            settingsListenerRegistered = false;
        }
        ((OfflineImeService) getContext()).keyInputOrder().cancelAll();
        super.onDetachedFromWindow();
    }

    private int backgroundColor() {
        return KeyboardTheme.from(getContext(), dark).background;
    }

    private boolean isCharacterAction(String action) {
        if (action == null || action.isEmpty()) return false;
        if (action.startsWith("长按数字:")) return true;
        if (action.length() == 1) {
            return !isFunctionKey(action);
        }
        return false;
    }

    private boolean isFunctionKey(String key) {
        return key.length() > 1 || "符".equals(key) || "⌫".equals(key) || "⇧".equals(key)
                || "←".equals(key) || "→".equals(key) || "↑".equals(key) || "↓".equals(key);
    }

    private boolean isFunctionKey(String key, String action) {
        return isFunctionKey(key) || isFunctionKey(action);
    }
    private String modeLabel(OfflineImeService.Mode mode) {
        if (mode == OfflineImeService.Mode.NINE) return "中文 9键";
        if (mode == OfflineImeService.Mode.STROKE) return "笔画输入";
        if (mode == OfflineImeService.Mode.ENGLISH) return "English";
        if (mode == OfflineImeService.Mode.SYMBOLS) return "数字键盘";
        return "中文 26键";
    }

    private boolean isLandscapeLayout() {
        android.content.res.Configuration configuration = getResources().getConfiguration();
        return configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                || configuration.screenWidthDp > configuration.screenHeightDp;
    }

    private String modeBadgeLabel(OfflineImeService.Mode mode) {
        if (renderSettings.getBoolean("privacy_mode", false)) return "隐私";
        if (mode == OfflineImeService.Mode.NINE) return "中9";
        if (mode == OfflineImeService.Mode.STROKE) return "笔画";
        if (mode == OfflineImeService.Mode.ENGLISH) return "EN";
        if (mode == OfflineImeService.Mode.SYMBOLS) return "123";
        return "中26";
    }

    private String modeBadgeDescription(OfflineImeService.Mode mode) {
        if (renderSettings.getBoolean("privacy_mode", false)) return "隐私模式已开启，不学习输入，不读取剪贴板";
        if (mode == OfflineImeService.Mode.NINE) return "当前键盘：中文 9 键";
        if (mode == OfflineImeService.Mode.STROKE) return "当前键盘：五笔画输入";
        if (mode == OfflineImeService.Mode.ENGLISH) return "当前键盘：English QWERTY";
        if (mode == OfflineImeService.Mode.SYMBOLS) return "当前键盘：数字键盘";
        return "当前键盘：中文 26 键";
    }

    private void styleModeBadge(TextView badge, OfflineImeService.Mode mode, boolean toolbar) {
        badge.setText(modeBadgeLabel(mode));
        badge.setTextSize(toolbar ? 11.5f : 10f);
        badge.setTypeface(theme.keyTypeface(), android.graphics.Typeface.BOLD);
        badge.setTextColor(theme.accent);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setIncludeFontPadding(false);
        badge.setContentDescription(modeBadgeDescription(mode));
        GradientDrawable background = roundRect(blendColor(theme.background, theme.accent, dark ? 0.24f : 0.12f), toolbar ? 8 : 8);
        badge.setBackground(background);
    }

    private void applyLayoutPreferences() {
        applyLayoutPreferences(false);
    }

    private void applyLayoutPreferences(boolean compactBar) {
        android.content.res.Configuration current = getResources().getConfiguration();
        int height = compactBar ? candidateHeightDp() + 36 : KeyboardPlacement.height(getContext(), renderSettings);
        long serviceSettingsRev = getContext() instanceof OfflineImeService
                ? ((OfflineImeService) getContext()).settingsRevision() : 0L;
        String surfaceKey = styleRevision + ":" + serviceSettingsRev + ":" + dark + ':' + floatingLandscape + ':' + compactBar + ':' + current.orientation
                + ':' + current.screenWidthDp + ':' + current.screenHeightDp + ':' + current.fontScale
                + ':' + current.densityDpi + ':' + current.uiMode + ':' + height;
        if (surfaceKey.equals(renderedSurfaceKey)) return;
        renderedSurfaceKey = surfaceKey;
        theme = KeyboardTheme.from(getContext(), dark);
        preferredMinHeight = dp(height);
        applyCandidateHeaderSizing();
        setMinimumHeight(preferredMinHeight);
        setScaleX(1f); setScaleY(1f); setTranslationX(0f);
        updateSurfaceBackground();
    }

    void invalidateTheme() {
        styleRevision++;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!settingsListenerRegistered) {
            renderSettings.registerOnSharedPreferenceChangeListener(renderSettingsListener);
            settingsListenerRegistered = true;
        }
        post(() -> ((OfflineImeService) getContext()).refreshPinyinPaths());
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        setPivotY(height);
        boolean oneHand = !floatingLandscape && getContext().getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("one_hand", false);
        setPivotX(oneHand ? width : width / 2f);
    }

    private int browsingPanelTargetHeight() {
        int screenHeight = KeyboardPlacement.availableHeightDp(getContext());
        if (browsingPanelExpanded) {
            int expandedDp = Math.round(screenHeight * (isLandscapeLayout() ? 0.56f : 0.50f));
            return dp(Math.max(isLandscapeLayout() ? 260 : 360, expandedDp)) + safeBottomInset;
        }
        int minDp = floatingLandscape ? (isLandscapeLayout() ? 220 : 280)
                : (isLandscapeLayout() ? 240 : 316);
        int cappedMin = Math.min(minDp, Math.round(screenHeight * (isLandscapeLayout() ? 0.52f : 0.44f)));
        return dp(cappedMin) + safeBottomInset;
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Measure typing layouts and regular panels cleanly while preserving usable height
        // above system navigation insets and giving emoji/clipboard panels comfortable space.
        boolean writing = handwritingPanel != null;
        int target;
        if (writing) {
            target = handwritingTargetHeight();
        } else {
            // Toolbar, clipboard, emoji and other panels all render inside the
            // user-configured keyboard height. Panels scroll instead of growing
            // the keyboard, so the key area never shifts when a panel opens.
            target = Math.max(0, preferredMinHeight) + safeBottomInset;
            int maxTarget = dp(Math.round(KeyboardPlacement.availableHeightDp(getContext())
                    * (isLandscapeLayout() ? 0.65f : 0.78f)));
            if (maxTarget > 0) target = Math.min(target, maxTarget);
        }
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int available = MeasureSpec.getSize(heightMeasureSpec);
        if (heightMode == MeasureSpec.EXACTLY) target = available;
        else if (heightMode == MeasureSpec.AT_MOST && available > 0) {
            target = writing && handwritingFullscreen ? available : Math.min(target, available);
        }
        limitTypingRowHeight(target);
        setMinimumHeight(target);
        int exactHeightSpec = MeasureSpec.makeMeasureSpec(target, MeasureSpec.EXACTLY);
        super.onMeasure(widthMeasureSpec, exactHeightSpec);
        setMeasuredDimension(getMeasuredWidth(), target);
    }

    private void addKeyboardOverflowSpace() {
        keyboardOverflowSpace = new View(getContext());
        keyboardOverflowSpace.setVisibility(GONE);
        addView(keyboardOverflowSpace, new LayoutParams(-1, 0, 1f));
    }

    private void limitTypingRowHeight(int target) {
        if (keyboardOverflowSpace == null || keyboardOverflowSpace.getParent() != this) return;
        int rowCount = typingRowCount;
        int capRows = typingCapRows;
        if (rowCount <= 0 || capRows <= 0) return;
        int start = indexOfChild(keyboardOverflowSpace) + 1;
        if (start < 1 || getChildCount() < start + rowCount) return;
        int fixed = getPaddingTop() + getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            if (i >= start && i < start + rowCount) continue;
            View child = getChildAt(i);
            if (child == keyboardOverflowSpace || child.getVisibility() == GONE) continue;
            fixed += Math.max(0, ((LayoutParams) child.getLayoutParams()).height);
        }
        int rowHeight = dp(rowCount == 1 ? 96 : 100);
        float weightSum = 0f;
        for (int i = 0; i < rowCount; i++) {
            weightSum += i < typingRowWeights.length && typingRowWeights[i] > 0f ? typingRowWeights[i] : 1f;
        }
        int cappedTotal = rowCount == 1 ? rowHeight * capRows : Math.round(rowHeight * weightSum);
        boolean overflow = target - fixed > cappedTotal;
        keyboardOverflowSpace.setVisibility(overflow ? VISIBLE : GONE);
        for (int i = 0; i < rowCount; i++) {
            LayoutParams params = (LayoutParams) getChildAt(start + i).getLayoutParams();
            float baseWeight = i < typingRowWeights.length && typingRowWeights[i] > 0f ? typingRowWeights[i] : 1f;
            int height = overflow ? (rowCount == 1 ? cappedTotal : Math.round(rowHeight * baseWeight)) : 0;
            float weight = overflow ? 0f : baseWeight;
            if (params.height != height || params.weight != weight) {
                params.height = height;
                params.weight = weight;
            }
        }
    }
}
