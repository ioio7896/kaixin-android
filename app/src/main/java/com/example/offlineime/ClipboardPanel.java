package com.example.offlineime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.graphics.Insets;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.GridLayout;
import android.widget.FrameLayout;
import android.media.ToneGenerator;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;

/** Clipboard presentation only; storage and permission policy stay in the service. */
final class ClipboardPanel extends LinearLayout {
    private static final int HEADER_HEIGHT_DP = 42;
    private final KeyboardView.Callback callback;
    private final KeyboardTheme theme;
    private final boolean dark;
    private final android.content.SharedPreferences renderSettings;
    private final java.util.function.BiConsumer<View, RoundedCardPopup> menus;
    private final java.util.function.BooleanSupplier expandedState;
    private final Runnable toggleExpanded;
    private android.widget.ImageButton expandButton;
    private ScrollView contentScroll;
    private android.widget.ListView historyList;
    private int firstRow, firstTop;
    private String historyContext="";
    private void addClipTools(boolean selecting,int count) {
        HorizontalScrollView scroll=new HorizontalScrollView(getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tools=new LinearLayout(getContext());
        if (selecting) {
            for (String order:new String[]{"选择","时间"}) {
                TextView button=new TextView(getContext());
                button.setText(getContext().getString(R.string.clipboard_merge_order,order));
                button.setTextSize(13); button.setTextColor(theme.accent);
                button.setGravity(Gravity.CENTER); button.setPadding(dp(12),0,dp(12),0);
                button.setOnClickListener(v->{
                    RoundedCardPopup menu=RoundedCardPopup.keyboard(getContext(),"选择分隔符",theme);
                    for (String sep:new String[]{"换行","空格","逗号","无间隔","自定义"})
                        menu.item(sep,null,null,false,false,()->callback.onKey("剪贴工具:合并"+order+sep));
                    menus.accept(v,menu);
                });
                tools.addView(button,new LayoutParams(-2,dp(36)));
            }
        } else {
            OfflineImeService service=(OfflineImeService)getContext();
            addPanelTextAction(tools,service.clipPaused()?"恢复记录":"暂停记录", "剪贴工具:暂停0");
            if (!service.clipPaused()) tools.getChildAt(0).setOnClickListener(v->{
                RoundedCardPopup menu=RoundedCardPopup.keyboard(getContext(),"暂停记录",theme);
                for (int minutes:new int[]{5,30,-1})
                    menu.item(minutes<0?"至下次解锁":minutes+" 分钟",null,null,false,false,
                            ()->callback.onKey("剪贴工具:暂停"+minutes));
                menus.accept(v,menu);
            });
            addPanelTextAction(tools,renderSettings.getBoolean("clipboard_continuous",false)?"连续 ✓":"连续粘贴","剪贴工具:连续");
            addPanelTextAction(tools,"顺序粘贴","剪贴工具:顺序",count>0);
            addPanelTextAction(tools,"倒序粘贴","剪贴工具:倒序",count>0);
            addPanelTextAction(tools,"清除最近一小时","剪贴工具:一小时");
            TextView stats=new TextView(getContext());
            stats.setText(getContext().getString(R.string.clipboard_stats,count)); stats.setTextSize(12); stats.setTextColor(theme.text);
            stats.setGravity(Gravity.CENTER); stats.setPadding(dp(8),0,dp(8),0);
            tools.addView(stats,new LayoutParams(-2,dp(36)));
        }
        scroll.addView(tools);
        addView(scroll,new LayoutParams(-1,dp(36)));
    }
    private String lastScrollContext = "";
    private long styleRevision = -1;

    long styleRevision() { return styleRevision; }
    void setStyleRevision(long revision) { styleRevision = revision; }

    public ClipboardPanel(Context context) {
        this(context, KeyboardView.requireService(context), KeyboardTheme.from(context, false),
                KeyboardTheme.resolveDark(context), (anchor, menu) -> menu.show(anchor),
                () -> false, () -> { });
    }

    ClipboardPanel(Context context, KeyboardView.Callback callback, KeyboardTheme theme,
                   boolean dark, java.util.function.BiConsumer<View, RoundedCardPopup> menus) {
        this(context, callback, theme, dark, menus, () -> false, () -> { });
    }

    ClipboardPanel(Context context, KeyboardView.Callback callback, KeyboardTheme theme,
                   boolean dark, java.util.function.BiConsumer<View, RoundedCardPopup> menus,
                   java.util.function.BooleanSupplier expandedState, Runnable toggleExpanded) {
        super(context); setOrientation(VERTICAL);
        this.callback = callback; this.theme = theme; this.dark = dark; this.menus = menus;
        this.expandedState = expandedState; this.toggleExpanded = toggleExpanded;
        renderSettings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
    public void showClipboardHistory(List<ClipboardHistoryStore.Entry> values, String filter,
                                    String query, boolean confirmingClear, boolean undoAvailable,
                                    boolean multiSelect, Set<String> selected) {
        if (historyList!=null && historyList.getChildCount()>0) {
            firstRow=historyList.getFirstVisiblePosition();
            firstTop=historyList.getChildAt(0).getTop();
        }
        String scrollContext = "history:" + filter + ":" + (query == null ? "" : query);
        int savedScrollY = contentScroll != null && scrollContext.equals(lastScrollContext)
                ? contentScroll.getScrollY() : 0;
        lastScrollContext = scrollContext;
        removeAllViews();
        expandButton = null;
        contentScroll = null;
        boolean empty = values == null || values.isEmpty();
        boolean searching = query != null && !query.isEmpty();
        boolean twoCol = isTwoColumnEnabled();
        LinearLayout header = clipboardControlHeader();
        if (searching && !multiSelect && !undoAvailable && !confirmingClear) {
            addInlineSearchChip(header, query);
        } else {
            addClipboardFilters(header, filter);
            if (!multiSelect)
                addClipboardIcon(header, R.drawable.ic_panel_search, "搜索", "搜索剪贴板", true, 32, 7);
        }
        // Clear applies to the entire history, even if the active filter has no results.
        boolean hasHistory = ((OfflineImeService) getContext()).hasClipboardHistory();
        if (multiSelect) {
            addPanelTextAction(header, "删除(" + selected.size() + ")", "删除所选剪贴板", !selected.isEmpty());
            addPanelTextAction(header, "完成", "退出剪贴板多选");
        } else if (undoAvailable) addPanelTextAction(header, "撤销删除", "撤销清空剪贴板");
        else if (confirmingClear) {
            addPanelTextAction(header, "确定清空", "确认清空剪贴板");
            addPanelTextAction(header, "取消", "取消清空剪贴板");
        } else {
            if (canTwoColumn()) {
                addColumnToggle(header, twoCol, () -> showClipboardHistory(
                        values, filter, query, confirmingClear, undoAvailable, multiSelect, selected));
            }
            if (!searching) {
                addPanelTextAction(header, "多选", "剪贴板多选", hasHistory && !empty);
                addClipboardIcon(header, R.drawable.ic_panel_clear, "清空", "清空剪贴板", hasHistory, 32, 7);
            }
        }
        addExpandToggle(header);
        addView(header, new LayoutParams(-1, dp(HEADER_HEIGHT_DP)));

        addClipTools(multiSelect,values==null?0:values.size());
        if (!historyContext.equals(scrollContext)) { firstRow=0; firstTop=0; }
        historyContext=scrollContext;
        historyList=null;
        LinearLayout list=new LinearLayout(getContext());
        list.setOrientation(VERTICAL);
        if (empty) {
            list.setGravity(Gravity.CENTER);
            String title = searching ? "没有匹配的剪贴板内容"
                    : "pinned".equals(filter) ? "暂无固定内容"
                    : "recent".equals(filter) ? "暂无最近内容" : "暂无剪贴板内容";
            String hint = searching ? "试试其他关键词，或清除搜索"
                    : "pinned".equals(filter) ? "长按内容卡片，可固定常用文字"
                    : "复制文字后，打开剪贴板即可查看";
            addClipboardEmptyState(list,title,hint);
            addView(list,new LayoutParams(-1,0,1f));
            return;
        }
        historyList=new android.widget.ListView(getContext());
        historyList.setDivider(null);
        historyList.setPadding(dp(6),dp(2),dp(6),dp(4));
        final int columns=twoCol?2:1;
        historyList.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return (values.size()+columns-1)/columns; }
            public Object getItem(int i) { return values.get(i*columns); }
            public long getItemId(int i) { return i; }
            public View getView(int position,View recycled,ViewGroup parent) {
                LinearLayout pair=recycled==null?new LinearLayout(getContext()):(LinearLayout)recycled;
                pair.removeAllViews();
                for (int col=0;col<columns;col++) {
                    int i=position*columns+col;
                    LinearLayout cell=new LinearLayout(getContext());
                    cell.setOrientation(VERTICAL);
                    if (i<values.size()) {
                        ClipboardHistoryStore.Entry e=values.get(i);
                        addClipboardRow(cell,e,i,multiSelect,selected.contains(e.text),twoCol);
                    }
                    LayoutParams params=new LayoutParams(0,-2,1f);
                    if (twoCol) params.setMargins(col==1?dp(3):0,0,col==0?dp(3):0,0);
                    pair.addView(cell,params);
                }
                return pair;
            }
        });
        addView(historyList,new LayoutParams(-1,0,1f));
        historyList.setSelectionFromTop(firstRow,firstTop);
        if (!scrollContext.equals(lastAnimated)) {
            historyList.setAlpha(0.6f);
            historyList.animate().alpha(1f).setDuration(110).start();
            lastAnimated=scrollContext;
        }
    }
    private String lastAnimated="";

    public void showQuickPhrases(List<QuickPhraseStore.Entry> phrases, String status) {
        String scrollContext = "phrases";
        int savedScrollY = contentScroll != null && scrollContext.equals(lastScrollContext)
                ? contentScroll.getScrollY() : 0;
        lastScrollContext = scrollContext;
        removeAllViews();
        expandButton = null;
        contentScroll = null;
        boolean twoCol = isTwoColumnEnabled();
        LinearLayout header = clipboardHeader("快捷短语");
        if (canTwoColumn()) addColumnToggle(header, twoCol, () -> showQuickPhrases(phrases, status));
        addExpandToggle(header);
        addView(header, new LayoutParams(-1, dp(HEADER_HEIGHT_DP)));

        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(VERTICAL);
        list.setPadding(dp(6), dp(2), dp(6), dp(4));
        if (phrases == null || phrases.isEmpty()) {
            list.setGravity(Gravity.CENTER);
            addClipboardEmptyState(list, status.isEmpty() ? "暂无快捷短语" : status, "请在设置首页的“快捷短语”中添加；点按短语输入，长按可编辑或删除",
                    R.drawable.ic_toolbar_phrases);
        } else {
            if (!twoCol) {
                for (QuickPhraseStore.Entry phrase : phrases) addQuickPhraseRow(list, phrase, false);
            } else {
                for (int i = 0; i < phrases.size(); i += 2) {
                    LinearLayout pair = new LinearLayout(getContext());
                    pair.setOrientation(HORIZONTAL);
                    LinearLayout left = new LinearLayout(getContext());
                    left.setOrientation(VERTICAL);
                    addQuickPhraseRow(left, phrases.get(i), true);
                    LayoutParams lpLeft = new LayoutParams(0, -2, 1f);
                    lpLeft.setMargins(0, 0, dp(3), 0);
                    pair.addView(left, lpLeft);
                    LinearLayout right = new LinearLayout(getContext());
                    right.setOrientation(VERTICAL);
                    if (i + 1 < phrases.size()) addQuickPhraseRow(right, phrases.get(i + 1), true);
                    LayoutParams lpRight = new LayoutParams(0, -2, 1f);
                    lpRight.setMargins(dp(3), 0, 0, 0);
                    pair.addView(right, lpRight);
                    list.addView(pair, new LayoutParams(-1, -2));
                }
            }
        }
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        contentScroll = scroll;
        addView(scroll, new LayoutParams(-1, 0, 1f));
        if (savedScrollY > 0) {
            final int restoreY = savedScrollY;
            scroll.post(() -> scroll.scrollTo(0, restoreY));
        }
    }

    private boolean canTwoColumn() {
        return KeyboardPlacement.width(getContext(), renderSettings) >= 320;
    }

    private boolean isTwoColumnEnabled() {
        int width = KeyboardPlacement.width(getContext(), renderSettings);
        if (width < 320) return false;
        return renderSettings.getBoolean("clipboard_two_column", width >= 600);
    }

    private void addInlineSearchChip(LinearLayout header, String query) {
        LinearLayout chip = new LinearLayout(getContext());
        chip.setOrientation(HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable chipBg = roundRect(theme.keySurface, 16);
        chipBg.setStroke(Math.max(1, dp(1)), theme.keyBorder);
        chip.setBackground(chipBg);
        android.widget.ImageView searchIcon = new android.widget.ImageView(getContext());
        searchIcon.setImageResource(R.drawable.ic_panel_search);
        searchIcon.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        searchIcon.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
        searchIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams searchIconLp = new LayoutParams(dp(16), dp(16));
        searchIconLp.setMargins(dp(8), 0, dp(2), 0);
        chip.addView(searchIcon, searchIconLp);
        TextView text = new TextView(getContext());
        text.setText(query);
        text.setTextSize(13);
        text.setTextColor(theme.text);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(dp(4), 0, dp(4), 0);
        text.setContentDescription("搜索剪贴板，当前：" + query);
        text.setOnClickListener(v -> callback.onKey("搜索剪贴板"));
        chip.addView(text, new LayoutParams(0, -1, 1f));
        android.widget.ImageView clear = new android.widget.ImageView(getContext());
        clear.setImageResource(R.drawable.ic_panel_close);
        clear.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        clear.setPadding(dp(7), dp(7), dp(7), dp(7));
        clear.setColorFilter(theme.toolbarIcon, android.graphics.PorterDuff.Mode.SRC_IN);
        clear.setContentDescription("清除剪贴板搜索");
        clear.setOnClickListener(v -> callback.onKey("清除剪贴板搜索"));
        chip.addView(clear, new LayoutParams(dp(30), -1));
        LayoutParams lp = new LayoutParams(0, dp(32), 1f);
        lp.setMargins(dp(2), 0, dp(4), 0);
        header.addView(chip, lp);
    }

    private void addColumnToggle(LinearLayout row, boolean twoCol, Runnable rerender) {
        TextView toggle = new TextView(getContext());
        toggle.setText(twoCol ? "单列" : "双列");
        toggle.setTextSize(11);
        toggle.setTextColor(twoCol ? theme.accent : blendColor(theme.text, theme.background, 0.2f));
        toggle.setGravity(Gravity.CENTER);
        toggle.setSingleLine(true);
        toggle.setPadding(dp(5), 0, dp(5), 0);
        toggle.setBackground(panelButtonBackground(twoCol));
        toggle.setContentDescription(twoCol ? "切换为单列列表" : "切换为双列网格");
        toggle.setOnClickListener(v -> {
            renderSettings.edit().putBoolean("clipboard_two_column", !twoCol).apply();
            rerender.run();
        });
        LayoutParams lp = new LayoutParams(-2, dp(32));
        lp.setMargins(dp(1), 0, dp(1), 0);
        row.addView(toggle, lp);
    }

    private void addExpandToggle(LinearLayout row) {
        android.widget.ImageButton button = new android.widget.ImageButton(getContext());
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(7), dp(7), dp(7), dp(7));
        button.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN);
        button.setOnClickListener(v -> {
            toggleExpanded.run();
            updateExpandButton();
        });
        expandButton = button;
        updateExpandButton();
        row.addView(button, new LayoutParams(dp(34), dp(36)));
    }

    private void updateExpandButton() {
        if (expandButton == null) return;
        boolean expanded = expandedState.getAsBoolean();
        expandButton.setImageResource(expanded ? R.drawable.ic_panel_collapse : R.drawable.ic_panel_expand);
        expandButton.setBackground(panelButtonBackground(expanded));
        expandButton.setContentDescription(expanded ? "恢复默认面板高度" : "展开面板高度");
    }

    private void addClipboardFilters(LinearLayout header, String selected) {
        HorizontalScrollView scroll = new HorizontalScrollView(getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(12));
        LinearLayout filters = new LinearLayout(getContext());
        filters.setGravity(Gravity.CENTER_VERTICAL);
        addClipboardFilter(filters, "全部", "all", selected);
        addClipboardFilter(filters, "固定", "pinned", selected);
        addClipboardFilter(filters, "最近", "recent", selected);
        if (renderSettings.getBoolean("clipboard_categories",true))
            for (String label:new String[]{"文本","链接","电话","邮箱","数字","地址","长文本"})
                addClipboardFilter(filters,label,label,selected);
        scroll.addView(filters, new HorizontalScrollView.LayoutParams(-2, -1));
        scroll.post(()->{
            for (int i=0;i<filters.getChildCount();i++) {
                View tab=filters.getChildAt(i);
                if (selected.equals(tab.getTag())) scroll.scrollTo(Math.max(0,tab.getLeft()-dp(28)),0);
            }
        });
        header.addView(scroll, new LayoutParams(0, -1, 1f));
    }

    private LinearLayout clipboardHeader() {
        return clipboardHeader("剪贴板");
    }

    private LinearLayout clipboardHeader(String titleText) {
        LinearLayout header = clipboardControlHeader();
        TextView title = new TextView(getContext());
        title.setText(titleText);
        title.setTextSize(15);
        title.setTextColor(theme.text);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title, new LayoutParams(0, -2, 1f));
        return header;
    }

    private LinearLayout clipboardControlHeader() {
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), 0, dp(4), 0);
        android.widget.ImageButton back = new android.widget.ImageButton(getContext());
        back.setImageResource(R.drawable.ic_panel_back);
        back.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        back.setPadding(dp(7), dp(7), dp(7), dp(7));
        back.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN);
        back.setContentDescription("返回键盘");
        back.setBackground(panelButtonBackground(false));
        back.setOnClickListener(v -> callback.onKey("返回"));
        header.addView(back, new LayoutParams(dp(34), dp(36)));
        return header;
    }

    private android.widget.ImageButton addClipboardIcon(LinearLayout row, int drawable,
                                                        String label, String action, boolean enabled) {
        return addClipboardIcon(row, drawable, label, action, enabled, 34, 8);
    }

    private android.widget.ImageButton addClipboardIcon(LinearLayout row, int drawable,
                                                        String label, String action, boolean enabled,
                                                        int sizeDp, int padDp) {
        android.widget.ImageButton button = new android.widget.ImageButton(getContext());
        button.setImageResource(drawable);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        button.setColorFilter(theme.text, android.graphics.PorterDuff.Mode.SRC_IN);
        button.setBackground(panelButtonBackground(false));
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.35f);
        button.setOnClickListener(v -> callback.onKey(action));
        row.addView(button, new LayoutParams(dp(sizeDp), dp(36)));
        return button;
    }

    private android.graphics.drawable.StateListDrawable panelButtonBackground(boolean selected) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, roundRect(theme.function, 10));
        states.addState(new int[]{}, roundRect(selected ? blendColor(theme.key, theme.accent, dark ? 0.24f : 0.12f) : Color.TRANSPARENT, 10));
        return states;
    }

    private void addPanelTextAction(LinearLayout row, String label, String action) {
        addPanelTextAction(row, label, action, true);
    }

    private void addPanelTextAction(LinearLayout row, String label, String action, boolean enabled) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setTextSize(12);
        button.setTextColor(theme.accent);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setBackground(panelButtonBackground(false));
        button.setContentDescription(label);
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.35f);
        button.setOnClickListener(v -> callback.onKey(action));
        row.addView(button, new LayoutParams(-2, dp(36)));
    }

    private void addClipboardFilter(LinearLayout row, String label, String value, String active) {
        TextView tab = new TextView(getContext());
        tab.setTag(value);
        boolean selected = value.equals(active);
        tab.setText(label);
        tab.setTextSize(13);
        tab.setTextColor(selected ? theme.accent : blendColor(theme.text, theme.background, 0.25f));
        tab.setGravity(Gravity.CENTER);
        tab.setSelected(selected);
        tab.setBackground(panelButtonBackground(selected));
        tab.setContentDescription(label);
        tab.setOnClickListener(v -> callback.onKey("剪贴板筛选:" + value));
        LayoutParams params = new LayoutParams(dp(42), dp(30));
        params.setMargins(0, 0, dp(2), 0);
        row.addView(tab, params);
    }

    private void addClipboardEmptyState(LinearLayout parent, String title, String hint) {
        addClipboardEmptyState(parent, title, hint, R.drawable.ic_toolbar_clipboard);
    }

    private void addClipboardEmptyState(LinearLayout parent, String title, String hint, int iconResource) {
        android.widget.ImageView icon = new android.widget.ImageView(getContext());
        icon.setImageResource(iconResource);
        icon.setColorFilter(blendColor(theme.text, theme.background, 0.60f));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(icon, new LayoutParams(dp(32), dp(32)));
        TextView message = new TextView(getContext());
        message.setText(title);
        message.setTextSize(14);
        message.setTextColor(theme.text);
        message.setGravity(Gravity.CENTER);
        LayoutParams messageParams = new LayoutParams(-1, -2);
        messageParams.setMargins(0, dp(8), 0, dp(4));
        parent.addView(message, messageParams);
        TextView detail = new TextView(getContext());
        detail.setText(hint);
        detail.setTextSize(11);
        detail.setTextColor(blendColor(theme.text, theme.background, 0.35f));
        detail.setGravity(Gravity.CENTER);
        parent.addView(detail, new LayoutParams(-1, -2));
    }

    public void showClipboardEnablePrompt() {
        removeAllViews();
        expandButton = null;
        LinearLayout header = clipboardHeader();
        addExpandToggle(header);
        addView(header, new LayoutParams(-1, dp(HEADER_HEIGHT_DP)));
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout explanation = new LinearLayout(getContext());
        explanation.setOrientation(VERTICAL);
        explanation.setGravity(Gravity.CENTER);
        explanation.setPadding(dp(16), dp(8), dp(16), dp(8));
        addClipboardEmptyState(explanation, "剪贴板历史已关闭", "开启后，打开面板时可将当前复制的文字保存到历史");
        TextView privacy = new TextView(getContext());
        int limit = getIntPreference(renderSettings, "clipboard_limit", 50);
        int days = getIntPreference(renderSettings, "clipboard_retention_days", 7);
        String retention = days == -1 ? "1 小时" : days == 0 ? getContext().getString(R.string.clipboard_retention_forever)
                : getContext().getString(R.string.clipboard_retention_days, days);
        privacy.setText(getContext().getString(R.string.clipboard_privacy_summary, limit, retention));
        privacy.setTextSize(11);
        privacy.setTextColor(blendColor(theme.text, theme.background, 0.25f));
        privacy.setGravity(Gravity.CENTER);
        LayoutParams detailParams = new LayoutParams(-1, -2);
        detailParams.setMargins(0, dp(10), 0, 0);
        explanation.addView(privacy, detailParams);
        scroll.addView(explanation, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, 0, 1f));
        LinearLayout actions = new LinearLayout(getContext());
        actions.setGravity(Gravity.CENTER);
        addPanelTextAction(actions, "开启剪贴板历史", "启用剪贴板历史");
        addPanelTextAction(actions, "暂不开启", "暂不开启剪贴板");
        addView(actions, new LayoutParams(-1, dp(40)));
    }

    private void addClipboardRow(LinearLayout list, ClipboardHistoryStore.Entry entry,
                                 int index, boolean multiSelect, boolean selected, boolean compact) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(compact ? 10 : 12), dp(7), dp(2), dp(7));
        int rowColor = theme.keySurface;
        GradientDrawable cardBackground = roundRect(selected
                ? blendColor(theme.key, theme.accent, dark ? 0.30f : 0.14f) : rowColor, 12);
        cardBackground.setStroke(selected ? dp(2) : Math.max(1, dp(1)), selected ? theme.accent : theme.keyBorder);
        card.setBackground(cardBackground);
        LinearLayout preview = new LinearLayout(getContext());
        preview.setOrientation(VERTICAL);
        TextView content = new TextView(getContext());
        content.setText(entry.text.substring(0,Math.min(256,entry.text.length())));
        content.setTextSize(compact ? 13 : 14);
        content.setTextColor(theme.text);
        content.setMaxLines(2);
        content.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout metaRow = new LinearLayout(getContext());
        metaRow.setOrientation(HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        if (entry.pinned) {
            android.widget.ImageView pin = new android.widget.ImageView(getContext());
            pin.setImageResource(R.drawable.ic_panel_pin);
            pin.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            pin.setColorFilter(theme.accent, android.graphics.PorterDuff.Mode.SRC_IN);
            pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams pinLp = new LayoutParams(dp(12), dp(12));
            pinLp.rightMargin = dp(4);
            metaRow.addView(pin, pinLp);
        }
        TextView metadata = new TextView(getContext());
        String time = clipboardTime(entry.timestamp);
        if (compact) {
            metadata.setText(entry.pinned ? getContext().getString(R.string.clipboard_entry_pinned_time, time) : time);
        } else {
            int retention = getIntPreference(renderSettings, "clipboard_retention_days", 7);
            String expiry = entry.pinned ? getContext().getString(R.string.clipboard_expiry_pinned)
                    : retention == -1 ? "保留 1 小时" : retention == 0 ? getContext().getString(R.string.clipboard_expiry_forever)
                    : getContext().getString(R.string.clipboard_expiry_days, Math.max(1,
                            (int) Math.ceil((entry.timestamp + retention * 86400000L
                                    - System.currentTimeMillis()) / 86400000.0)));
            metadata.setText(getContext().getString(R.string.clipboard_entry_metadata,
                    time, expiry, entry.text.codePointCount(0, entry.text.length())));
        }
        if (!renderSettings.getBoolean("clipboard_time",true)) metadata.setVisibility(GONE);
        metadata.setTextSize(compact ? 10 : 10.5f);
        metadata.setSingleLine(true);
        metadata.setEllipsize(android.text.TextUtils.TruncateAt.END);
        metadata.setTextColor(blendColor(theme.text, theme.key, 0.36f));
        metaRow.addView(metadata, new LayoutParams(0, -2, 1f));
        preview.addView(content, new LayoutParams(-1, -2));
        LayoutParams metadataParams = new LayoutParams(-1, -2);
        metadataParams.setMargins(0, dp(3), 0, 0);
        preview.addView(metaRow, metadataParams);
        card.addView(preview, new LayoutParams(0, -2, 1f));
        card.setContentDescription((multiSelect ? (selected ? "已选择：" : "选择：") : "粘贴剪贴板内容：")
                + entry.text + (entry.pinned ? "，已固定" : ""));
        card.setOnClickListener(v -> callback.onKey(multiSelect
                ? "选择剪贴板:" + entry.text : "粘贴历史" + entry.text));
        card.setOnLongClickListener(v -> {
            if (multiSelect) callback.onKey("选择剪贴板:" + entry.text);
            else showClipboardItemMenu(card, entry);
            return true;
        });
        if (!multiSelect) {
            android.widget.ImageButton more = addClipboardIcon(card, R.drawable.ic_panel_more,
                    "剪贴板内容操作：" + entry.text, "", true, compact ? 28 : 34, compact ? 6 : 8);
            more.setOnClickListener(v -> showClipboardItemMenu(more, entry));
            more.setTooltipText("固定或删除");
        }
        LayoutParams params = new LayoutParams(-1, -2);
        params.setMargins(0, dp(2), 0, dp(2));
        list.addView(card, params);
    }

    private void showClipboardItemMenu(View anchor, ClipboardHistoryStore.Entry entry) {
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "剪贴板操作", theme);
        menu.item(entry.pinned ? "取消固定" : "固定", entry.pinned ? null : "保留这条剪贴板内容", null,
                false, false, () -> callback.onKey("固定:" + entry.text));
        menu.item("查看完整内容", "长文本可滚动查看", null, false, false, () -> {
            RoundedCardPopup preview = RoundedCardPopup.keyboard(getContext(), "剪贴板内容", theme);
            ScrollView scroll = new ScrollView(getContext()); TextView text = new TextView(getContext());
            text.setText(entry.text); text.setTextSize(16); text.setTextColor(theme.text); text.setPadding(dp(12), dp(12), dp(12), dp(12));
            scroll.addView(text); scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(240))); preview.content(scroll);
            preview.item("粘贴", null, null, false, false, () -> callback.onKey("粘贴历史" + entry.text)); menus.accept(anchor, preview);
        });
        if (entry.pinned) menu.item("移到固定区首位",null,null,false,false,()->callback.onKey("剪贴工具:置顶:"+entry.text));
        String[] labels={"编辑","复制到系统剪贴板","添加到快捷短语","提取数字粘贴","去除换行粘贴","修剪首尾空格粘贴"};
        String[] actions={"编辑","复制","短语","数字","单行","修剪"};
        for (int i=0;i<labels.length;i++) {
            String command="剪贴工具:"+actions[i]+":"+entry.text;
            menu.item(labels[i],null,null,false,false,()->callback.onKey(command));
        }
        menu.divider().item("删除", null, null, false, true,
                () -> callback.onKey("删除剪贴板:" + entry.text));
        menus.accept(anchor, menu);
    }

    private void addQuickPhraseRow(LinearLayout list, QuickPhraseStore.Entry phrase, boolean compact) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(compact ? 10 : 12), dp(8), dp(2), dp(8));
        GradientDrawable phraseBg = roundRect(theme.keySurface, 12);
        phraseBg.setStroke(Math.max(1, dp(1)), theme.keyBorder);
        card.setBackground(phraseBg);
        TextView content = new TextView(getContext());
        content.setText(phrase.text);
        content.setTextSize(compact ? 13 : 14);
        content.setTextColor(theme.text);
        content.setMaxLines(2);
        content.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(content, new LayoutParams(0, -2, 1f));
        card.setContentDescription("输入快捷短语：" + phrase.text);
        card.setOnClickListener(v -> callback.onKey("输入快捷短语:" + phrase.id));
        card.setOnLongClickListener(v -> { showQuickPhraseMenu(card, phrase); return true; });
        android.widget.ImageButton more = addClipboardIcon(card, R.drawable.ic_panel_more,
                "快捷短语操作：" + phrase.text, "", true, compact ? 28 : 34, compact ? 6 : 8);
        more.setOnClickListener(v -> showQuickPhraseMenu(more, phrase));
        more.setTooltipText("编辑或删除");
        LayoutParams params = new LayoutParams(-1, -2);
        params.setMargins(0, dp(2), 0, dp(2));
        list.addView(card, params);
    }

    private void showQuickPhraseMenu(View anchor, QuickPhraseStore.Entry phrase) {
        RoundedCardPopup menu = RoundedCardPopup.keyboard(getContext(), "快捷短语", theme);
        menu.item("编辑", null, null, false, false,
                () -> callback.onKey("编辑快捷短语:" + phrase.id));
        menu.item("查看完整内容", null, null, false, false, () -> {
            RoundedCardPopup preview = RoundedCardPopup.keyboard(getContext(), "快捷短语", theme);
            ScrollView scroll = new ScrollView(getContext());
            TextView text = new TextView(getContext());
            text.setText(phrase.text);
            text.setTextSize(16);
            text.setTextColor(theme.text);
            text.setPadding(dp(12), dp(12), dp(12), dp(12));
            scroll.addView(text);
            scroll.setLayoutParams(new LayoutParams(-1, dp(240)));
            preview.content(scroll);
            preview.item("输入", null, null, false, false,
                    () -> callback.onKey("输入快捷短语:" + phrase.id));
            menus.accept(anchor, preview);
        });
        menu.divider().item("删除", null, null, false, true, () -> {
            RoundedCardPopup confirm = RoundedCardPopup.keyboard(getContext(), "删除快捷短语？", theme);
            confirm.item("确认删除", null, null, false, true,
                    () -> callback.onKey("删除快捷短语:" + phrase.id));
            menus.accept(anchor, confirm);
        });
        menus.accept(anchor, menu);
    }

    private String clipboardTime(long timestamp) {
        long age = Math.max(0, System.currentTimeMillis() - timestamp);
        if (age < 60_000L) return "刚刚";
        if (age < 60L * 60_000L) return (age / 60_000L) + " 分钟前";
        if (age < 24L * 60 * 60_000L) return (age / (60L * 60_000L)) + " 小时前";
        return new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new java.util.Date(timestamp));
    }

    private static int blendColor(int base, int overlay, float amount) {
        int alpha = Math.round(255 * amount);
        int red = ((base >> 16) & 0xff) * (255 - alpha) / 255
                + ((overlay >> 16) & 0xff) * alpha / 255;
        int green = ((base >> 8) & 0xff) * (255 - alpha) / 255
                + ((overlay >> 8) & 0xff) * alpha / 255;
        int blue = (base & 0xff) * (255 - alpha) / 255
                + (overlay & 0xff) * alpha / 255;
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private static int getIntPreference(android.content.SharedPreferences prefs, String key, int fallback) {
        try { return prefs.getInt(key, fallback); }
        catch (ClassCastException ignored) {
            String value = prefs.getString(key, null);
            if (value != null) try { return Integer.parseInt(value); } catch (NumberFormatException ignoredNumber) { }
            return fallback;
        }
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
