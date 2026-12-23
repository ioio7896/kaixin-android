package com.example.offlineime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Hosts the settings home and builds the selected section on demand. */
public final class SettingsActivity extends Activity {
    private static final int REQUEST_PICK_BACKGROUND = 1042;
    private SharedPreferences preferences;
    private SettingsNavigator navigator;
    private SettingsSetupPage setupPage;
    private SettingsAppearancePage appearancePage;
    private SettingsCandidatePage candidatePage;
    private QuickPhraseSettingsPage quickPhrasePage;
    private KeyboardSkinPreview inputLayoutPreview;
    private UiTokens.Palette palette;
    private boolean iosSettingsSkin;
    private RoundedCardPopup choicePopup;
    private boolean recreatePending;
    SettingsRows rows;

    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener = (prefs, key) -> {
        if ("recent_sections".equals(key)||"studio_tab".equals(key))return;
        if (key == null || "appearance_mode".equals(key) || "dark".equals(key)
                || SettingsSkin.PREF.equals(key)) {
            scheduleRecreate();
            return;
        }
        updateRows();
        if (appearancePage != null) appearancePage.refreshPreview(null, 0);
        if (candidatePage != null) candidatePage.refreshPreview(null, 0);
        if (inputLayoutPreview != null) inputLayoutPreview.refresh(null, 0);
    };

    SharedPreferences preferences() { return preferences; }
    UiTokens.Palette palette() { return palette; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = SettingsRepository.preferences(this);
        iosSettingsSkin = SettingsSkin.isIos(this);
        palette = UiTokens.settingsPalette(this);
        rows = new SettingsRows(this);
        setupPage = new SettingsSetupPage(this);
        setTitle(R.string.settings_title);
        configureSystemBars();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.background);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setMinimumHeight(dp(64));
        toolbar.setPaddingRelative(dp(8), dp(4), dp(SettingsUi.PAGE_INSET), dp(4));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_settings_back);
        back.setImageTintList(ColorStateList.valueOf(palette.textPrimary));
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.accentSoft), null,
                roundRect(Color.WHITE, 24)));
        back.setContentDescription(getString(R.string.settings_back));
        back.setOnClickListener(v -> {
            if (!navigator.back()) finish();
        });
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(UiTokens.MIN_TOUCH), dp(UiTokens.MIN_TOUCH)));

        TextView toolbarTitle = text(getString(R.string.settings_title), UiTokens.TITLE_SP, palette.textPrimary);
        toolbarTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toolbar.addView(toolbarTitle, new LinearLayout.LayoutParams(0, -2, 1));

        TextView offlineBadge = text(getString(R.string.settings_offline), UiTokens.CAPTION_SP, palette.accent);
        offlineBadge.setMinimumHeight(dp(28));
        SettingsUi.styleCapsuleBadge(offlineBadge, this, palette.accentSoft,
                KeyboardTheme.withAlpha(palette.accent, UiTokens.isDark(this) ? 0x44 : 0x28),
                palette.accent, 12, 4);
        toolbar.addView(offlineBadge, new LinearLayout.LayoutParams(-2, -2));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        android.content.res.Configuration config = getResources().getConfiguration();
        int panesCount=PadRules.panes(config.screenWidthDp);
        int startWidth=config.screenWidthDp;
        root.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
            int current=getResources().getConfiguration().screenWidthDp;
            if (current!=startWidth && (PadRules.panes(current)!=panesCount ||
                    (current<720)!=(startWidth<720)))scheduleRecreate();
        });
        boolean twoPane=panesCount>=2;
        threePane=panesCount==3;
        ScrollView scroll = new ScrollView(this);
        contentScroll=scroll;
        LinearLayout detailColumn=new LinearLayout(this);
        detailColumn.setOrientation(LinearLayout.VERTICAL);
        pinned=new LinearLayout(this);
        pinned.setGravity(Gravity.CENTER_HORIZONTAL);
        pinned.setPadding(dp(16),0,dp(16),0);
        pinned.setOrientation(LinearLayout.VERTICAL);
        if(!threePane)detailColumn.addView(pinned,new LinearLayout.LayoutParams(-1,-2));
        detailColumn.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        FrameLayout pageHost = new FrameLayout(this);
        LinearLayout home = buildHome();
        if (twoPane) {
            LinearLayout panes = new LinearLayout(this);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            ScrollView navScroll = new ScrollView(this);
            navScroll.setFillViewport(true);
            navScroll.setVerticalScrollBarEnabled(false);
            navScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            navScroll.addView(home, new ScrollView.LayoutParams(-1, -2));
            panes.addView(navScroll, new LinearLayout.LayoutParams(dp(config.screenWidthDp<720?224:276), -1));

            View divider = new View(this);
            divider.setBackgroundColor(palette.divider);
            panes.addView(divider, new LinearLayout.LayoutParams(dp(1), -1));

            int detailMax = -1;
            FrameLayout detailFrame = new FrameLayout(this);
            detailFrame.addView(pageHost, new FrameLayout.LayoutParams(detailMax, -2,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            scroll.addView(detailFrame, new ScrollView.LayoutParams(-1, -2));
            panes.addView(detailColumn, new LinearLayout.LayoutParams(0, -1, 1));
            if(threePane){
                pinned.setBackgroundColor(palette.surface);
                pinned.setVisibility(View.GONE);
                panes.addView(pinned,new LinearLayout.LayoutParams(dp(Math.min(490,config.screenWidthDp/3)),-1));
            }
            root.addView(panes, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            FrameLayout pageFrame = new FrameLayout(this);
            pageFrame.addView(pageHost, new FrameLayout.LayoutParams(-1, -2,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            scroll.addView(pageFrame, new ScrollView.LayoutParams(-1, -2));
            root.addView(detailColumn, new LinearLayout.LayoutParams(-1, 0, 1));
            pageHost.addView(home, new FrameLayout.LayoutParams(-1, -2));
        }
        navigator = new SettingsNavigator(this, scroll, pageHost, home, toolbar, toolbarTitle, offlineBadge, twoPane);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = safe.left; top = safe.top; right = safe.right; bottom = safe.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });

        setContentView(root);
        root.requestApplyInsets();
        navigator.restore(state);
        preferences.registerOnSharedPreferenceChangeListener(settingsListener);
    }

    private final java.util.List<Runnable> rowBindings=new java.util.ArrayList<>();
    private final java.util.Map<String,View> settingViews=new java.util.HashMap<>();
    private final java.util.Map<SettingsSections,TextView> statuses=new java.util.EnumMap<>(SettingsSections.class);
    void refreshWithRows(Runnable action){rowBindings.add(action);}
    private LinearLayout recent;
    private boolean threePane;
    private LinearLayout pinned;
    private ScrollView contentScroll;
    void scrollTop(){contentScroll.scrollTo(0,0);}
    void pinPreview(KeyboardSkinPreview keyboard){
        if(threePane){
            pinned.setVisibility(View.VISIBLE);
            addSubheading(pinned,getString(R.string.pad_preview));
            pinned.addView(keyboard,new LinearLayout.LayoutParams(-1,dp(210)));
            addSubheading(pinned,getString(R.string.pad_tip));
            TextView info=text("",14,palette.textSecondary);
            pinned.addView(info);
            refreshWithRows(()->info.setText(PadSettings.describe(this)));
            return;
        }
        boolean pad=KeyboardPlacement.pad(this);
        int height=dp(Math.min(pad?214:158,getResources().getConfiguration().screenHeightDp/(pad?3:4)));
        pinned.addView(keyboard,new LinearLayout.LayoutParams(-1,height));
        contentScroll.setOnScrollChangeListener((v,x,y,ox,oy)->{
            int target=Math.max(Math.min(height,dp(pad?148:105)),height-y/3);
            if(keyboard.getLayoutParams().height!=target){
                keyboard.getLayoutParams().height=target;
                keyboard.requestLayout();
            }
        });
    }
    private java.util.Map<String,?> snapshot=java.util.Collections.emptyMap();
    private void updateRows(){
        snapshot=preferences.getAll();
        for(Runnable r:rowBindings)r.run();
        for(SettingsSections s:statuses.keySet())statuses.get(s).setText(status(s));
    }
    private String status(SettingsSections section){
        SharedPreferences p=preferences;
        switch(section){
            case PAD:return PadSettings.mode(this);
            case APPEARANCE:return p.getBoolean("custom_colors",false)?"自定义":KeyboardTheme.selectedSkin(p).label;
            case LAYOUT:return "nine".equals(p.getString("default_layout","qwerty"))?"九宫格":"全键盘";
            case PRIVACY:return p.getBoolean("privacy_mode",false)?"隐私模式":"本机存储";
            case CLIPBOARD:
                if(!p.getBoolean("clipboard_enabled",true))return "已关闭";
                if(p.getBoolean("privacy_mode",false))return "隐私暂停";
                String m=p.getString("clipboard_mode",p.getBoolean(SettingsRepository.CLIPBOARD_AUTO_CAPTURE,true)?"background":"manual");
                return "background".equals(m)?"后台记录":"foreground".equals(m)?"键盘显示时":"仅面板";
            case FEEDBACK:return p.getBoolean("audio_enabled",!"off".equals(p.getString("sound_volume","off")))?"音效开启":"静音";
            case DICTIONARY:return p.getBoolean("learn_words",true)?"自动学习":"手动管理";
            case INPUT:return "traditional".equals(p.getString("output_script","simplified"))?"繁体":"简体";
            case ABOUT:return BuildConfig.VERSION_NAME;
            default:return "";
        }
    }

    private boolean visibleSetting(String k){
        if("hw_keyboard_hide_soft".equals(k))return preferences.getBoolean("hw_keyboard_enabled",true);
        if(k.startsWith("pad_"))return PadSettings.visible(this,k);
        if(k.startsWith("floating_width")||k.startsWith("floating_height"))return KeyboardPlacement.floating(this,preferences);
        switch(k){
            case "one_hand_width":return !"off".equals(KeyboardPlacement.side(preferences));
            case "split_gap":case "split_center_panel":return settingViews.containsKey("pad_right_shift")||KeyboardPlacement.split(this,preferences)||preferences.getBoolean("split_keyboard",false);
            case "floating_reset":return KeyboardPlacement.floating(this,preferences);
            case "tablet_width_mode":case "tablet_edge_margin":return preferences.getBoolean("tablet_pc_layout",true);
            case "sound_volume":case "sound_type":return preferences.getBoolean("audio_enabled",
                    !"off".equals(preferences.getString("sound_volume",preferences.getBoolean("sound",false)?"medium":"off")));
            case "haptic_strength":return preferences.getBoolean("vibration_enabled",
                    !"off".equals(preferences.getString("haptic_strength",preferences.getBoolean("haptic",true)?"standard":"off")));
            case "cap_shadow":case "cap_depth":case "cap_border":case "cap_opacity":case "key_radius":
                String style=KeyboardTheme.keyStyle(preferences,KeyboardTheme.selectedSkin(preferences));
                if("borderless".equals(style))return false;
                return !(("cap_shadow".equals(k)||"cap_depth".equals(k))&&("soft_flat".equals(style)||"glass".equals(style)));
            case "clipboard_seconds":return preferences.getBoolean("clipboard_quick",true);
            case "clipboard_phone":return preferences.getBoolean("sensitive_filter",true);
            default:return true;
        }
    }

    void bindSetting(View row,String label,String key,Object fallback){
        settingViews.put(key,row);
        String help=label+"。恢复后使用应用默认值，其他选项保持不变。";
        if(key.equals("cap_depth"))help="控制键帽底边的厚度和按下时的下沉距离。";
        if(key.equals("wall_blur"))help="数值越高，背景照片的细节越柔和。";
        if(key.equals("clipboard_mode"))help="后台模式在键盘隐藏时也可能保存复制的文本。";
        if(key.equals("split_center_panel"))help="决定左右分离键盘之间显示的内容。";
        if(key.equals("key_radius"))help="控制键帽四角的弧度。设为 0 时使用直角。";
        if(key.equals("key_gap"))help="改变相邻键帽之间的视觉留白。";
        if(key.equals("key_lift"))help="在最下方留出空间，减少误触系统手势区域。";
        if(key.equals("auto_dark"))help="使用当前主题的深色底板，自动调整自定义颜色的明度。";
        if(key.equals("auto_text"))help="自动调整文字明度，提高文字与键帽之间的对比度。";
        if(key.equals("high_contrast"))help="暂时停用图片背景和自定义颜色，优先保证文字清晰。";
        String message=help;
        row.setOnLongClickListener(v->{
            new AlertDialog.Builder(this).setTitle(label).setMessage(message).setNegativeButton("关闭",null)
                .setPositiveButton("恢复默认",(d,w)->{preferences.edit().remove(key).apply();scheduleRecreate();}).show();
            return true;
        });
        android.graphics.drawable.GradientDrawable dot=roundRect(palette.accent,3);
        dot.setSize(dp(5),dp(5));
        android.graphics.drawable.LayerDrawable marker=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{dot});
        marker.setLayerGravity(0,Gravity.START|Gravity.CENTER_VERTICAL);
        marker.setLayerInsetLeft(0,dp(4));
        rowBindings.add(()->{
            row.setVisibility(visibleSetting(key)?View.VISIBLE:View.GONE);
            boolean modified=snapshot.containsKey(key)&&!String.valueOf(fallback).equals(String.valueOf(snapshot.get(key)));
            if(row instanceof LinearLayout)row.setForeground(modified?marker:null);
        });
    }

    private void buildSettingsHome(LinearLayout content){
        EditText search=new EditText(this);
        search.setSingleLine(true);search.setHint("搜索设置，例如大小、皮肤、音效");
        search.setTextSize(15);search.setTextColor(palette.textPrimary);search.setHintTextColor(palette.textSecondary);
        search.setPadding(dp(16),0,dp(12),0);
        search.setBackground(roundRect(palette.surface,16));
        LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,dp(52));
        searchParams.bottomMargin=dp(12);
        content.addView(search,searchParams);
        LinearLayout results=addSettingsGroup(content);
        results.setVisibility(View.GONE);
        LinearLayout main=new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        content.addView(main,new LinearLayout.LayoutParams(-1,-2));
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){
                String q=s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                main.setVisibility(q.isEmpty()?View.VISIBLE:View.GONE);
                results.removeAllViews();
                results.setVisibility(q.isEmpty()?View.GONE:View.VISIBLE);
                if(q.isEmpty())return;
                SettingsSearch.find(SettingsActivity.this,q,(section,title,key,tab)->{
                    TextView hit=text(title+"   ·   "+getString(section.title),15,palette.textPrimary);
                    hit.setMinHeight(dp(52));hit.setGravity(Gravity.CENTER_VERTICAL);hit.setPadding(dp(16),0,dp(12),0);
                    hit.setOnClickListener(v->{
                        search.clearFocus();
                        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);
                        if(tab>=0)preferences.edit().putInt("studio_tab",tab).apply();
                        openSection(section);
                        if(tab>=0&&appearancePage!=null)appearancePage.selectTab(tab);
                        View target=settingViews.get(key);
                        if(target!=null)target.postDelayed(()->{
                            if(target.isShown())target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight()),true);
                        },150);
                    });
                    results.addView(hit);
                });
                if(results.getChildCount()==0)results.addView(text("没有匹配项，试试其他关键词",15,palette.textSecondary));
            }
        });
        setupPage.addHomeSetupCard(main);
        addGroupLabel(main,"常用功能");
        LinearLayout grid=addSettingsGroup(main);
        SettingsSections[] shortcuts={SettingsSections.APPEARANCE,SettingsSections.LAYOUT,SettingsSections.DICTIONARY,
            SettingsSections.CLIPBOARD,SettingsSections.QUICK_PHRASES,SettingsSections.CANDIDATE};
        String[] shortNames={"外观","布局","词库","剪贴板","短语","候选"};
        for(int i=0;i<6;i+=3){
            LinearLayout row=new LinearLayout(this);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int j=i;j<i+3;j++){
                SettingsSections destination=shortcuts[j];
                TextView v=text(shortNames[j],14,palette.textPrimary);
                android.graphics.drawable.Drawable icon=getDrawable(destination.icon).mutate();
                icon.setTint(palette.accent);icon.setBounds(0,0,dp(22),dp(22));
                v.setPadding(0,dp(9),0,dp(5));v.setCompoundDrawables(null,icon,null,null);v.setCompoundDrawablePadding(dp(5));
                v.setGravity(Gravity.CENTER);v.setBackground(pressableRoundRect(Color.TRANSPARENT,palette.accentSoft,12));
                v.setOnClickListener(x->openSection(destination));
                row.addView(v,new LinearLayout.LayoutParams(0,dp(72),1));
            }
        }
        recent=new LinearLayout(this);recent.setGravity(Gravity.CENTER_VERTICAL);
        main.addView(recent,new LinearLayout.LayoutParams(-1,-2));refreshRecent();
        homeGroup(main,getString(R.string.settings_keyboard_group),SettingsSections.APPEARANCE,SettingsSections.LAYOUT,SettingsSections.INPUT,SettingsSections.CANDIDATE,SettingsSections.FEEDBACK);
        homeGroup(main,getString(R.string.settings_data_group),SettingsSections.DICTIONARY,SettingsSections.CLIPBOARD,SettingsSections.QUICK_PHRASES);
        homeGroup(main,"通用",SettingsSections.PRIVACY,SettingsSections.ABOUT);
    }

    private void homeGroup(LinearLayout main,String label,SettingsSections... group){
        addGroupLabel(main,label);
        LinearLayout card=addSettingsGroup(main);
        for(SettingsSections s:group){
            addCategoryRow(card,s);
            if(s==SettingsSections.LAYOUT && KeyboardPlacement.pad(this))addCategoryRow(card,SettingsSections.PAD);
        }
    }
    private void refreshRecent(){
        recent.removeAllViews();
        for(String id:preferences.getString("recent_sections","").split(",")){
            if(id.isEmpty())continue;
            SettingsSections s=SettingsSections.restore(this,id,null);
            if(s==null||(s==SettingsSections.PAD&&!KeyboardPlacement.pad(this)))continue;
            if(recent.getChildCount()==0)recent.addView(text("最近",13,palette.textSecondary));
            TextView chip=text(getString(s.title),13,palette.accent);
            chip.setGravity(Gravity.CENTER);chip.setOnClickListener(v->openSection(s));
            recent.addView(chip,new LinearLayout.LayoutParams(0,dp(48),1));
        }
    }

    private LinearLayout buildHome() {
        LinearLayout content = page();
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPaddingRelative(0, dp(6), 0, dp(12));
        TextView appTitle = text(getString(R.string.settings_app_title), iosSettingsSkin ? 32 : 29,
                palette.textPrimary);
        if(KeyboardPlacement.isTabletWidth(this)){
            appTitle.setTextSize(getResources().getConfiguration().screenWidthDp<720?19:25);
            appTitle.setSingleLine(true);
        }
        appTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) appTitle.setAccessibilityHeading(true);
        heading.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView skinButton = text(getString(R.string.settings_skin_title), 13, palette.accent);
        skinButton.setGravity(Gravity.CENTER);
        skinButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        skinButton.setMinimumHeight(dp(UiTokens.MIN_TOUCH));
        int inset=KeyboardPlacement.isTabletWidth(this)?dp(7):dp(14);
        skinButton.setPaddingRelative(inset,0,inset,0);
        boolean dark = UiTokens.isDark(this);
        skinButton.setBackground(SettingsUi.insetCapsule(this, palette.accentSoft,
                KeyboardTheme.withAlpha(palette.accent, dark ? 0x38 : 0x22),
                KeyboardTheme.withAlpha(palette.accent, dark ? 0x44 : 0x28),
                0.75f, 0, 7));
        skinButton.setContentDescription(getString(R.string.settings_skin_title) + "，"
                + getString(iosSettingsSkin ? R.string.settings_skin_ios : R.string.settings_skin_fluent));
        skinButton.setOnClickListener(v -> SettingsSkin.showPicker(this, v));
        skinButton.setFocusable(true);
        heading.addView(skinButton, new LinearLayout.LayoutParams(-2, -2));
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        buildSettingsHome(content);
        LinearLayout footer = new LinearLayout(this);
        footer.addView(text(getString(R.string.settings_local_storage), UiTokens.CAPTION_SP, palette.textSecondary),
                new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(text(BuildConfig.VERSION_NAME, UiTokens.CAPTION_SP, palette.textSecondary));
        footer.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        return content;
    }

    private LinearLayout page() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(SettingsUi.PAGE_INSET), dp(12), dp(SettingsUi.PAGE_INSET), dp(32));
        page.setBackgroundColor(palette.background);
        return page;
    }

    void openSection(SettingsSections section) {
        if(section!=SettingsSections.SETUP){
            java.util.LinkedHashSet<String> ids=new java.util.LinkedHashSet<>();
            ids.add(section.name());
            for(String old:preferences.getString("recent_sections","").split(","))if(ids.size()<3&&!old.isEmpty())ids.add(old);
            preferences.edit().putString("recent_sections",String.join(",",ids)).apply();
            refreshRecent();
        }
        navigator.open(section);
    }

    LinearLayout buildSection(SettingsSections section) {
        LinearLayout page = page();
        if (section == SettingsSections.SETUP) {
            page.addView(setupPage.createSetupDetails(), new LinearLayout.LayoutParams(-1, -2));
            return page;
        }
        TextView summary = text(getString(section.summary), UiTokens.BODY_SP, palette.textSecondary);
        summary.setPadding(dp(4), dp(4), dp(4), dp(8));
        if(section!=SettingsSections.APPEARANCE)page.addView(summary, new LinearLayout.LayoutParams(-1, -2));
        if(section==SettingsSections.CLIPBOARD)rowBindings.add(()->{
            String age=preferences.getString("clipboard_retention_days","7");
            String period="-1".equals(age)?"1 小时":"0".equals(age)?"永久":age+" 天";
            summary.setText(getString(R.string.clipboard_state_line,status(section),period,preferences.getString("clipboard_limit","50")));
        });

        LinearLayout controls = new LinearLayout(this);
        switch (section) {
            case APPEARANCE:
                appearancePage = new SettingsAppearancePage(this);
                appearancePage.build(controls);
                break;
            case PAD:
                inputLayoutPreview=new KeyboardSkinPreview(this);
                inputLayoutPreview.enableInteraction();
                inputLayoutPreview.setSample(-1);
                inputLayoutPreview.setShowsLayoutOptions(true);
                pinPreview(inputLayoutPreview);
                PadSettings.build(this,controls);
                break;
            case FEEDBACK: new SettingsAppearancePage(this).buildFeedback(controls); break;
            case CANDIDATE:
                candidatePage = new SettingsCandidatePage(this);
                candidatePage.build(controls);
                break;
            case INPUT:
            case LAYOUT:
                inputLayoutPreview = new KeyboardSkinPreview(this);
                inputLayoutPreview.setShowsLayoutOptions(section == SettingsSections.LAYOUT);
                inputLayoutPreview.setTag("setting-subsection");
                LinearLayout.LayoutParams preview = new LinearLayout.LayoutParams(-1, dp(156));
                preview.bottomMargin = dp(8);
                if(threePane){
                    inputLayoutPreview.enableInteraction();
                    inputLayoutPreview.setSample(-1);
                    pinPreview(inputLayoutPreview);
                } else controls.addView(inputLayoutPreview, preview);
                SettingsInputLayoutPage inputLayout = new SettingsInputLayoutPage(this);
                if (section == SettingsSections.INPUT) inputLayout.buildInputSection(controls);
                else {
                    inputLayout.buildLayoutSection(controls);
                    inputLayoutPreview.setPreviewsHeight(true);
                    if(!threePane)inputLayoutPreview.getLayoutParams().height=-2;
                }
                break;
            case DICTIONARY: new SettingsDataPages(this).buildDictionarySection(controls); break;
            case PRIVACY: new SettingsDataPages(this).buildPrivacySection(controls); break;
            case CLIPBOARD: new SettingsDataPages(this).buildClipboardSection(controls); break;
            case QUICK_PHRASES:
                addSubheading(controls, getString(R.string.settings_phrases_list));
                LinearLayout list = new LinearLayout(this);
                list.setOrientation(LinearLayout.VERTICAL);
                list.setTag("setting-custom-content");
                list.setPadding(dp(SettingsUi.CARD_INSET), dp(SettingsUi.CARD_INSET),
                        dp(SettingsUi.CARD_INSET), dp(SettingsUi.CARD_INSET));
                controls.addView(list, new LinearLayout.LayoutParams(-1, -2));
                quickPhrasePage = new QuickPhraseSettingsPage(this, list, palette);
                quickPhrasePage.refresh();
                break;
            case ABOUT: new SettingsDataPages(this).buildAboutSection(controls); break;
            default: throw new IllegalArgumentException(section.name());
        }

        LinearLayout card = null;
        boolean previousRow = false;
        while (controls.getChildCount() > 0) {
            View child = controls.getChildAt(0);
            styleSecondaryControl(child);
            controls.removeViewAt(0);
            if ("setting-subsection".equals(child.getTag())) {
                page.addView(child);
                card = null;
                previousRow = false;
            } else {
                if (card == null) card = addSettingsGroup(page);
                boolean row = "setting-choice".equals(child.getTag());
                if (row && previousRow) {
                    addDivider(card, SettingsUi.CARD_INSET);
                    View divider=card.getChildAt(card.getChildCount()-1);
                    rowBindings.add(()->divider.setVisibility(child.getVisibility()));
                }
                card.addView(child);
                previousRow = row;
            }
        }
        String[] resetKeys = section.resetKeys();
        if (resetKeys.length > 0) addReset(page, section, resetKeys);
        updateRows();
        flattenButtonShadows(page);
        return page;
    }

    private void addReset(LinearLayout page, SettingsSections section, String[] keys) {
        Button reset = new Button(this);
        reset.setText(R.string.settings_reset_section);
        SettingsUi.styleActionButton(reset, this, palette, false, false);
        reset.setOnClickListener(v -> RoundedCardPopup.showDialog(new AlertDialog.Builder(this)
                .setTitle(R.string.settings_reset_title)
                .setMessage(getString(R.string.settings_reset_message, getString(section.title)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.settings_reset_confirm, (dialog, which) -> {
                    SharedPreferences.Editor editor = preferences.edit();
                    for (String key : keys) editor.remove(key);
                    if (section == SettingsSections.LAYOUT) {
                        for (int i = 0; i < ToolbarConfig.DEFAULTS.length; i++)
                            editor.remove("toolbar_item_" + i);
                    }
                    if (section == SettingsSections.APPEARANCE) {
                        KeyboardBackgroundStore.clear(this);
                    }
                    editor.apply();
                    scheduleRecreate();
                }).create()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        page.addView(reset, params);
    }

    void previewNumber(String key, int value) {
        if (appearancePage != null) appearancePage.refreshPreview(key, value);
        if (candidatePage != null) candidatePage.refreshPreview(key, value);
        if(inputLayoutPreview!=null)inputLayoutPreview.refresh(key,value);
    }

    void scheduleRecreate() {
        if (recreatePending) return;
        recreatePending = true;
        getWindow().getDecorView().post(() -> {
            if (!isFinishing() && !isDestroyed()) recreate();
        });
    }

    void closeSection() {
        pinned.removeAllViews();
        if(threePane)pinned.setVisibility(View.GONE);
        contentScroll.setOnScrollChangeListener(null);
        rowBindings.clear();
        settingViews.clear();
        if (quickPhrasePage != null) quickPhrasePage.close();
        quickPhrasePage = null;
        appearancePage = null;
        candidatePage = null;
        inputLayoutPreview = null;
        setupPage.releaseDetails();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (navigator != null) navigator.save(state);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        if (quickPhrasePage != null) quickPhrasePage.refresh();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && setupPage != null) setupPage.refresh();
    }

    private void addGroupLabel(LinearLayout parent, String title) {
        TextView label = text(title, 14, iosSettingsSkin ? palette.textSecondary : palette.textPrimary);
        label.setTypeface(Typeface.DEFAULT, iosSettingsSkin ? Typeface.NORMAL : Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        label.setPadding(dp(4), dp(6), dp(4), dp(8));
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    void addSubheading(LinearLayout parent, String title) {
        TextView label = text(title, 14, iosSettingsSkin ? palette.textSecondary : palette.textPrimary);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        label.setTag("setting-subsection");
        label.setPadding(dp(4), dp(16), dp(4), dp(8));
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout addSettingsGroup(LinearLayout parent) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(SettingsUi.groupBackground(this, palette));
        group.setClipToOutline(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(16);
        parent.addView(group, params);
        return group;
    }

    private void addDivider(LinearLayout group, int inset) {
        View divider = new View(this);
        divider.setBackgroundColor(palette.divider);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, iosSettingsSkin ? 1 : dp(1));
        params.setMarginStart(dp(inset));
        params.setMarginEnd(dp(SettingsUi.CARD_INSET));
        group.addView(divider, params);
    }

    void bindPalette(View view, Runnable binding) {
        binding.run();
    }

    private void addCategoryTilePair(LinearLayout parent, SettingsSections first, SettingsSections second) {
        LinearLayout pair = new LinearLayout(this);
        pair.setBaselineAligned(false);
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(0, -1, 1);
        firstParams.setMarginEnd(dp(8));
        pair.addView(categoryEntry(first, true), firstParams);
        pair.addView(categoryEntry(second, true), new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams pairParams = new LinearLayout.LayoutParams(-1, -2);
        pairParams.bottomMargin = dp(8);
        parent.addView(pair, pairParams);
    }

    private void addCategoryRow(LinearLayout parent, SettingsSections section) {
        if (parent.getChildCount() > 0) addDivider(parent, iosSettingsSkin ? 54 : 48);
        parent.addView(categoryEntry(section, false), new LinearLayout.LayoutParams(-1, -2));
    }

    private View categoryEntry(SettingsSections section, boolean tile) {
        String title = getString(section.title);
        String summary = getString(section.summary);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(tile ? 72 : 56));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.accentSoft),
                tile ? SettingsUi.groupBackground(this, palette) : null, roundRect(Color.WHITE, tile ? 12 : 0)));
        ImageView icon = new ImageView(this);
        icon.setImageResource(section.icon);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = dp(iosSettingsSkin ? 30 : 24);
        icon.setColorFilter(iosSettingsSkin ? Color.WHITE : palette.accent);
        if (iosSettingsSkin) {
            icon.setBackground(roundRect(section.iosIconColor, 7));
            icon.setPadding(dp(4), dp(4), dp(4), dp(4));
        }
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd(dp(12));
        row.addView(icon, iconParams);
        TextView name = text(title, 16, palette.textPrimary);
        name.setTypeface(Typeface.create(tile ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (!tile) {
            TextView detail=text(status(section),13,palette.textSecondary);
            detail.setMaxWidth(dp(112));detail.setSingleLine(true);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            statuses.put(section,detail);row.addView(detail);
            ImageView arrow = new ImageView(this);
            arrow.setImageResource(R.drawable.ic_settings_chevron);
            arrow.setColorFilter(palette.textSecondary);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(dp(16), dp(16));
            arrowParams.setMarginStart(dp(8));
            row.addView(arrow, arrowParams);
        }
        row.setContentDescription(title + "，" + summary);
        row.setFocusable(true);
        row.setOnClickListener(v -> openSection(section));
        return row;
    }

    private void styleSecondaryControl(View view) {
        if ("setting-custom-content".equals(view.getTag())) return;
        if (view instanceof Switch) {
            SettingsUi.styleCapsuleSwitch((Switch) view, this, palette);
        } else if (view instanceof Button) {
            Button button = (Button) view;
            Object action = button.getTag();
            boolean danger = "action-danger".equals(action);
            boolean secondary = "action-secondary".equals(action);
            boolean primary = "action-primary".equals(action);
            bindPalette(button, () -> {
                if (danger || secondary || primary) {
                    SettingsUi.styleActionButton(button, this, palette, primary, danger);
                } else {
                    boolean darkMode = UiTokens.isDark(this);
                    button.setAllCaps(false);
                    button.setTextSize(15);
                    button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    button.setTextColor(palette.accent);
                    button.setGravity(Gravity.CENTER);
                    button.setPadding(dp(18), 0, dp(18), 0);
                    button.setMinHeight(dp(46));
                    button.setBackground(SettingsUi.pressableCapsule(this, palette.surfaceMuted,
                            KeyboardTheme.withAlpha(palette.accent, darkMode ? 0x30 : 0x1e),
                            palette.divider, 0.75f));
                }
            });
            if (button.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
                params.height = -2;
                params.leftMargin = dp(SettingsUi.CARD_INSET);
                params.rightMargin = dp(SettingsUi.CARD_INSET);
                params.topMargin = dp(danger ? 14 : 6);
                params.bottomMargin = dp(secondary ? 14 : 6);
                button.setLayoutParams(params);
            }
        } else if (view instanceof EditText) {
            EditText field = (EditText) view;
            field.setTextColor(palette.textPrimary);
            field.setHintTextColor(palette.textSecondary);
            field.setPadding(dp(SettingsUi.CARD_INSET), dp(8),
                    dp(SettingsUi.CARD_INSET), dp(8));
            bindPalette(field, () -> field.setBackgroundTintList(new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_focused}, new int[]{}},
                    new int[]{palette.accent, palette.divider})));
        } else if (view instanceof TextView) {
            TextView label = (TextView) view;
            Object parentTag = label.getParent() instanceof View ? ((View) label.getParent()).getTag() : null;
            if (!"setting-choice".equals(parentTag)
                    && label.getPaddingLeft() == 0 && label.getPaddingRight() == 0) {
                label.setPadding(dp(SettingsUi.CARD_INSET), Math.max(dp(8), label.getPaddingTop()),
                        dp(SettingsUi.CARD_INSET), Math.max(dp(8), label.getPaddingBottom()));
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleSecondaryControl(group.getChildAt(i));
        }
    }

    private void flattenButtonShadows(View view) {
        if (view instanceof Button) {
            // Material's default state animator raises even custom backgrounds,
            // causing overlapping shadows at adjacent rounded button corners.
            view.setStateListAnimator(null);
            view.setElevation(0f);
            view.setTranslationZ(0f);
            view.setBackgroundTintList(null);
            view.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            view.setClipToOutline(true);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) flattenButtonShadows(group.getChildAt(i));
        }
    }

    void showChoicePopup(View anchor, RoundedCardPopup menu) {
        if (choicePopup != null) choicePopup.dismiss();
        choicePopup = menu;
        menu.onDismiss(() -> { if (choicePopup == menu) choicePopup = null; });
        menu.show(anchor);
    }

    boolean dismissChoicePopup() {
        if (choicePopup == null || !choicePopup.isShowing()) return false;
        choicePopup.dismiss();
        return true;
    }

    @SuppressWarnings("deprecation")
    void launchCustomBackgroundPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_PICK_BACKGROUND);
        } catch (android.content.ActivityNotFoundException ignored) {
            android.widget.Toast.makeText(this, R.string.settings_pref_custom_bg_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_BACKGROUND && resultCode == RESULT_OK && data != null && data.getData() != null) {
            boolean ok = KeyboardBackgroundStore.importFromUri(this, data.getData());
            android.widget.Toast.makeText(this, ok
                    ? R.string.settings_pref_custom_bg_saved
                    : R.string.settings_pref_custom_bg_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
            updateRows();
        if (appearancePage != null) appearancePage.refreshPreview(null, 0);
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (navigator == null || !navigator.back()) super.onBackPressed();
    }

    @Override protected void onDestroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(settingsListener);
        if (navigator != null) navigator.close();
        dismissChoicePopup();
        closeSection();
        super.onDestroy();
    }

    TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    android.graphics.drawable.StateListDrawable pressableRoundRect(
            int normalColor, int pressedColor, int radiusDp) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, roundRect(pressedColor, radiusDp));
        states.addState(new int[]{}, roundRect(normalColor, radiusDp));
        return states;
    }

    int darken(int color) {
        return Color.rgb((int) (Color.red(color) * 0.82f),
                (int) (Color.green(color) * 0.82f),
                (int) (Color.blue(color) * 0.82f));
    }

    GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private void configureSystemBars() {
        android.view.Window window = getWindow();
        window.setStatusBarColor(palette.background);
        window.setNavigationBarColor(palette.background);
        if (Build.VERSION.SDK_INT >= 28) window.setNavigationBarDividerColor(palette.divider);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        int flags = 0;
        if (!UiTokens.isDark(this)) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
}
