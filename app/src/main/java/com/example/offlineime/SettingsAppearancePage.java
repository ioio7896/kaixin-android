package com.example.offlineime;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

final class SettingsAppearancePage {
    private final SettingsActivity host;
    private final SharedPreferences prefs;
    private final UiTokens.Palette palette;
    private TextView customBgValue;
    private View customBgExtrasGroup;
    private KeyboardSkinPreview preview;
    private final LinearLayout[] pages = new LinearLayout[4];
    private final List<Runnable> painters = new ArrayList<>();
    private boolean dark;
    private int tab;

    SettingsAppearancePage(SettingsActivity host) {
        this.host = host;
        prefs = host.preferences();
        palette = host.palette();
        dark = KeyboardTheme.resolveDark(host);
    }

    void buildPlacement(LinearLayout content) {
        LinearLayout parent = content;
        host.addSubheading(content, host.getString(R.string.settings_appearance_sizing));
        boolean tablet = host.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_height_landscape), "key_height_landscape", 180, 360, tablet ? 300 : 220, 10, " dp");
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_height), "key_height", KeyboardSizing.MIN_HEIGHT,
                KeyboardSizing.MAX_HEIGHT, tablet ? 320 : KeyboardSizing.DEFAULT_HEIGHT, 10, " dp");
        host.rows.addExpandableHelp(parent, host.getString(R.string.settings_help_keyboard_height),
                host.getString(R.string.settings_help_keyboard_height_detail));
        host.rows.addNumber(content,"底部抬高","key_lift",0,48,0,2," dp");
        host.rows.addNumber(content,"左右边距","key_inset",0,20,5,1," dp");
        host.addSubheading(content, "特殊布局");
        host.rows.addChoice(content, host.getString(R.string.settings_pref_one_hand_side), "one_hand_side",
                host.getResources().getStringArray(R.array.settings_pref_one_hand_side_options),
                new String[]{"off", "left", "right"}, KeyboardPlacement.side(prefs));
        host.rows.addNumber(content, host.getString(R.string.settings_pref_one_hand_width), "one_hand_width", 70, 90, 80, 10, "%");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_split_keyboard), "split_keyboard", false);
        host.rows.addNumber(content, host.getString(R.string.settings_pref_split_gap), "split_gap", 1, 4, 2, 1, " 级");
        host.rows.addChoice(content, host.getString(R.string.settings_pref_split_center_panel), "split_center_panel",
                PadSettings.centerOptions(host),
                new String[]{"empty", "numpad", "edit","arrows","trackpad"}, "empty");
        if (KeyboardPlacement.pad(host)) {
        host.addSubheading(content, "平板设置");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_tablet_pc_layout), "tablet_pc_layout", true);
        host.rows.addChoice(content, host.getString(R.string.settings_pref_tablet_width_mode), "tablet_width_mode",
                host.getResources().getStringArray(R.array.settings_pref_tablet_width_mode_options),
                new String[]{"compact", "standard", "full"}, "standard");
        host.rows.addNumber(content, host.getString(R.string.settings_pref_tablet_edge_margin), "tablet_edge_margin", 0, 32, 0, 4, " dp");
        }
        host.addSubheading(content, "悬浮键盘");
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_floating), "floating", false);
        String axis=KeyboardPlacement.profile(host);
        host.rows.addNumber(content, host.getString(R.string.settings_pref_floating_width), "floating_width_"+axis, 280,
                Math.max(280, host.getResources().getConfiguration().screenWidthDp), SettingsRepository.integer(prefs,"floating_width",340), 10, " dp");
        host.rows.addNumber(content, host.getString(R.string.settings_pref_floating_height), "floating_height_"+axis, 200, 560, SettingsRepository.integer(prefs,"floating_height",300), 10, " dp");
        TextView reset = link(content, "重置悬浮位置", () -> {
            SharedPreferences.Editor e = prefs.edit();
            for (String orientation : new String[]{"portrait","landscape","window"})
                for (String dir : new String[]{"x","y"}) e.remove("floating_"+dir+"_"+orientation);
            e.apply();
            Toast.makeText(host, "悬浮位置已重置", Toast.LENGTH_SHORT).show();
        });
        host.bindSetting(reset, "重置悬浮位置", "floating_reset", null);
    }

    void buildFeedback(LinearLayout content) {
        host.addSubheading(content, host.getString(R.string.settings_appearance_feedback));
        host.rows.addSwitch(content, host.getString(R.string.settings_pref_key_preview),
                host.getString(R.string.settings_pref_key_preview_detail), "key_preview", true);
        host.rows.addSwitch(content, "按键振动", "vibration_enabled", !"off".equals(prefs.getString("haptic_strength", prefs.getBoolean("haptic", true) ? "standard" : "off")));
        host.rows.addChoice(content, host.getString(R.string.settings_pref_haptic_strength), "haptic_strength",
                host.getResources().getStringArray(R.array.settings_pref_haptic_strength_options),
                new String[]{"light", "standard", "strong"}, "standard");
        host.rows.addSwitch(content, "按键音", "audio_enabled", !"off".equals(prefs.getString("sound_volume", prefs.getBoolean("sound", false) ? "medium" : "off")));
        host.rows.addChoice(content, host.getString(R.string.settings_pref_sound_volume), "sound_volume",
                host.getResources().getStringArray(R.array.settings_pref_sound_volume_options),
                new String[]{"low", "medium", "high"}, "medium");
        host.rows.addChoice(content, "声音类型", "sound_type", new String[]{"轻触","键盘","确认"}, new String[]{"click","key","return"}, "click");
    }

    private void font(LinearLayout parent) {
        host.rows.addNumber(parent, host.getString(R.string.settings_pref_key_font), KeyboardPlacement.pad(host)?"pad_font":"key_font", 14, KeyboardPlacement.pad(host)?28:24, KeyboardPlacement.pad(host)?24:22, 2, " sp");
        host.rows.addSegmentedChoice(parent, host.getString(R.string.settings_pref_key_weight), "key_weight",
                host.getResources().getStringArray(R.array.settings_pref_key_weight_options),
                new String[]{"400", "500", "600"}, String.valueOf(KeyboardTheme.DEFAULT_KEY_WEIGHT));
    }
    private void addCustomBackgroundControls(LinearLayout parent) {
        UiTokens.Palette palette = host.palette();
        LinearLayout pickRow = new LinearLayout(host);
        pickRow.setTag("setting-choice");
        pickRow.setGravity(Gravity.CENTER_VERTICAL);
        pickRow.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(10));
        pickRow.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        LinearLayout labels = new LinearLayout(host);
        labels.setTag("setting-choice");
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(host.text(host.getString(R.string.settings_pref_custom_bg), UiTokens.BODY_SP, palette.textPrimary),
                new LinearLayout.LayoutParams(-1, -2));
        TextView detail = host.text(host.getString(R.string.settings_pref_custom_bg_summary), UiTokens.CAPTION_SP, palette.textSecondary);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-1, -2);
        detailLp.topMargin = host.dp(3);
        labels.addView(detail, detailLp);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, -2, 1);
        labelsLp.rightMargin = host.dp(10);
        pickRow.addView(labels, labelsLp);

        customBgValue = host.text("", 14, palette.accent);
        customBgValue.setGravity(Gravity.CENTER);
        customBgValue.setSingleLine(true);
        customBgValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        customBgValue.setMinimumHeight(host.dp(34));
        customBgValue.setPadding(host.dp(12), host.dp(6), host.dp(10), host.dp(6));
        boolean ios = SettingsSkin.isIos(host);
        boolean dark = UiTokens.isDark(host);
        customBgValue.setTextColor(ios ? palette.textSecondary : palette.accent);
        customBgValue.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        customBgValue.setBackground(SettingsUi.capsule(host, ios ? palette.surfaceMuted : palette.accentSoft,
                ios ? palette.divider : KeyboardTheme.withAlpha(palette.accent, dark ? 0x3a : 0x22), 0.75f));
        customBgValue.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        pickRow.addView(customBgValue, new LinearLayout.LayoutParams(-2, -2));
        pickRow.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.surfaceMuted, SettingsUi.CONTROL_RADIUS));
        pickRow.setFocusable(true);
        pickRow.setOnClickListener(v -> host.launchCustomBackgroundPicker());
        parent.addView(pickRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout extras = new LinearLayout(host);
        extras.setOrientation(LinearLayout.VERTICAL);
        addGroupDivider(extras, palette.divider);
        host.rows.addNumber(extras, host.getString(R.string.settings_pref_custom_bg_dim),
                KeyboardBackgroundStore.PREF_DIM, 20, 85, KeyboardBackgroundStore.DEFAULT_DIM, 5, "%");
        addGroupDivider(extras, palette.divider);

        LinearLayout clearRow = new LinearLayout(host);
        clearRow.setTag("setting-choice");
        clearRow.setGravity(Gravity.CENTER_VERTICAL);
        clearRow.setPadding(host.dp(SettingsUi.CARD_INSET), host.dp(10), host.dp(SettingsUi.CARD_INSET), host.dp(10));
        clearRow.setMinimumHeight(host.dp(SettingsUi.ROW_MIN_HEIGHT));
        TextView clearText = host.text(host.getString(R.string.settings_pref_custom_bg_clear), UiTokens.BODY_SP, palette.danger);
        clearRow.addView(clearText, new LinearLayout.LayoutParams(-1, -2));
        clearRow.setBackground(host.pressableRoundRect(Color.TRANSPARENT, palette.dangerSoft, SettingsUi.CONTROL_RADIUS));
        clearRow.setFocusable(true);
        clearRow.setOnClickListener(v -> {
            KeyboardBackgroundStore.clear(host);
            Toast.makeText(host, R.string.settings_pref_custom_bg_cleared, Toast.LENGTH_SHORT).show();
            refreshPreview(null, 0);
        });
        extras.addView(clearRow, new LinearLayout.LayoutParams(-1, -2));
        host.rows.addNumber(extras, "背景模糊", "wall_blur", 0, 40, 0, 1, "");
        host.rows.addNumber(extras, "背景不透明度", "wall_opacity", 0, 100, 100, 5, "%");
        customBgExtrasGroup = extras;
        parent.addView(extras, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addGroupDivider(LinearLayout parent, int color) {
        View divider = new View(host);
        divider.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, host.dp(1)));
        lp.setMargins(host.dp(SettingsUi.CARD_INSET), 0, host.dp(SettingsUi.CARD_INSET), 0);
        parent.addView(divider, lp);
    }

    private void updateCustomBackgroundUi() {
        if (customBgValue == null) return;
        boolean active = KeyboardBackgroundStore.isActive(host);
        int status = !active ? R.string.settings_pref_custom_bg_choose
                : host.preferences().getBoolean("high_contrast", false) ? R.string.settings_pref_custom_bg_paused
                : R.string.settings_pref_custom_bg_active;
        String message = host.getString(status);
        customBgValue.setText(host.getString(R.string.setting_choice_value, message));
        ((View) customBgValue.getParent()).setContentDescription(host.getString(R.string.settings_label_value,
                host.getString(R.string.settings_pref_custom_bg), message));
        if (customBgExtrasGroup != null) customBgExtrasGroup.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private LinearLayout box(LinearLayout parent, boolean vertical) {
        LinearLayout v = new LinearLayout(host);
        v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        v.setBaselineAligned(false);
        parent.addView(v, new LinearLayout.LayoutParams(-1,-2));
        return v;
    }

    private TextView link(LinearLayout parent, String title, Runnable click) {
        TextView v = host.text(title,14,palette.accent);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(host.dp(48));
        v.setPadding(host.dp(4),host.dp(4),host.dp(4),host.dp(4));
        v.setBackground(host.pressableRoundRect(Color.TRANSPARENT,palette.accentSoft,12));
        v.setOnClickListener(x -> click.run());
        parent.addView(v, parent.getOrientation()==LinearLayout.HORIZONTAL ?
            new LinearLayout.LayoutParams(0,-2,1) : new LinearLayout.LayoutParams(-1,-2));
        return v;
    }

    private void segments(LinearLayout parent, String[] labels, int selected, java.util.function.IntConsumer onSelect) {
        LinearLayout row = box(parent,false);
        row.setBackground(host.roundRect(palette.surfaceMuted,14));
        Runnable paint = () -> {
            for(int j=0;j<row.getChildCount();j++) {
                TextView v=(TextView)row.getChildAt(j);
                v.setSelected(j==(int)row.getTag());
                v.setBackground(host.roundRect(v.isSelected()?palette.accent:Color.TRANSPARENT,13));
                v.setTextColor(v.isSelected()?SettingsUi.contrastingInk(palette.accent):palette.textSecondary);
            }
        };
        if(labels.length==4)paintTabs=()->{row.setTag(tab);paint.run();};
        row.setTag(selected);
        for(int i=0;i<labels.length;i++){
            int index=i;
            link(row,labels[i],()->{ row.setTag(index); paint.run(); onSelect.accept(index); });
        }
        paint.run();
    }

    void build(LinearLayout content) {
        LinearLayout root = box(content,true);
        root.setTag("setting-subsection");
        preview = new KeyboardSkinPreview(host);
        preview.enableInteraction();
        host.pinPreview(preview);
        LinearLayout options = box(root,false);
        LinearLayout modes = box(options,true);
        modes.setLayoutParams(new LinearLayout.LayoutParams(0,-2,3));
        segments(modes,new String[]{"中文","英文","九宫格"},0,preview::setSample);
        TextView toggle=link(options,dark?"预览浅色":"预览深色",()->{});
        toggle.setOnClickListener(v->{
            dark=!dark;
            toggle.setText(dark?"预览浅色":"预览深色");
            refreshPreview(null,0);
            showSkins();
        });
        tab=prefs.getInt("studio_tab",0);
        root.setContentDescription(host.getString(R.string.settings_appearance_keyboard_style));
        segments(root,new String[]{"主题","键帽","背景","字体"},tab,i->{
            tab=i;host.scrollTop();
            prefs.edit().putInt("studio_tab",i).apply();
            showTab();
        });
        for(int i=0;i<pages.length;i++){
            pages[i]=box(root,true);
            pages[i].setBackground(SettingsUi.groupBackground(host,palette));
            pages[i].setPadding(host.dp(6),host.dp(8),host.dp(6),host.dp(8));
        }
        host.rows.addSegmentedChoice(pages[0],host.getString(R.string.settings_pref_appearance_mode),"appearance_mode",
            host.getResources().getStringArray(R.array.settings_pref_appearance_mode_options),new String[]{"system","light","dark"},()->KeyboardTheme.appearanceMode(prefs));
        String[] filters={"精选","简约","暖色","冷色","深色","自定义","全部"};
        HorizontalScrollView strip=new HorizontalScrollView(host);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout rail=new LinearLayout(host);
        strip.addView(rail);
        pages[0].addView(strip);
        for(int i=0;i<filters.length;i++){
            int n=i;
            TextView v=link(rail,filters[i],()->{ filter=n; showSkins(); });
            v.setLayoutParams(new LinearLayout.LayoutParams(host.dp(64),-2));
        }
        filterBar=rail;
        gallery=box(pages[0],true);
        gallery.setContentDescription(host.getString(R.string.settings_appearance_skin));
        showSkins();
        host.rows.addSwitch(pages[0],host.getString(R.string.settings_pref_high_contrast),"high_contrast",false);
        host.rows.addSwitch(pages[0],"自定义配色","custom_colors",false);
        colors=box(pages[0],true);
        String[] labels={"键盘背景",host.getString(R.string.settings_pref_letter_color),host.getString(R.string.settings_pref_function_color),"强调色","主文字","小符号","按压颜色"};
        for(int i=0;i<labels.length;i++){
            int n=i;
            TextView v=link(colors,labels[i],()->pickColor(n,labels[n]));
            v.setGravity(Gravity.CENTER_VERTICAL);
            painters.add(()->{
                int color=baseColor(n);
                v.setCompoundDrawablePadding(host.dp(10));
                v.setText(host.getString(R.string.color_setting_line,labels[n],hex(color)));
                android.graphics.drawable.GradientDrawable dot=host.roundRect(color,12);
                dot.setSize(host.dp(24),host.dp(24)); dot.setStroke(1,palette.divider);
                v.setCompoundDrawablesWithIntrinsicBounds(dot,null,null,null);
            });
        }
        host.rows.addSwitch(colors,"自动适配文字颜色","auto_text",true);
        host.rows.addSwitch(colors,"自动生成深色配色","auto_dark",true);
        link(pages[0],"保存为我的主题",this::saveTheme);
        preview.setContentDescription(host.getString(R.string.settings_appearance_skin_summary));
        host.addSubheading(pages[1],host.getString(R.string.settings_pref_key_style));
        buildCaps(pages[1]);
        addCustomBackgroundControls(pages[2]);
        font(pages[3]);
        for(int i=0;i<4;i++){
            int n=i;
            link(pages[i],"恢复本页默认值",()->reset(n));
        }
        showTab();
        refreshPreview(null,0);
    }

    private int filter;
    private LinearLayout gallery,filterBar,colors;
    private Runnable paintTabs;
    void selectTab(int index){tab=index;paintTabs.run();showTab();host.scrollTop();}
    private void showTab(){
        for(int i=0;i<pages.length;i++) pages[i].setVisibility(i==tab?View.VISIBLE:View.GONE);
    }

    void refreshPreview(String key,int value){
        if(preview==null) return;
        preview.preview(dark,key,value);
        updateCustomBackgroundUi();
        colors.setVisibility(prefs.getBoolean("custom_colors",false)?View.VISIBLE:View.GONE);
        if(key==null)for(Runnable r:painters)r.run();
    }

    private void showSkins(){
        gallery.removeAllViews();
        for(int i=0;i<filterBar.getChildCount();i++)
            filterBar.getChildAt(i).setBackground(host.roundRect(i==filter?palette.accentSoft:Color.TRANSPARENT,14));
        filterBar.getChildAt(filter).post(()->{
            View selected=filterBar.getChildAt(filter);
            if(filterBar.getParent() instanceof HorizontalScrollView)
                ((HorizontalScrollView)filterBar.getParent()).smoothScrollTo(Math.max(0,selected.getLeft()-host.dp(86)),0);
        });
        if(filter==5){ savedThemes();return; }
        LinearLayout row=null;
        int count=0;
        for(int i=0;i<KeyboardTheme.SKINS.size();i++){
            KeyboardTheme.Skin skin=KeyboardTheme.SKINS.get(i);
            int c=skin.getLight()[0];
            if(filter==0 && i>=8 || filter==1 && Math.abs(Color.red(c)-Color.blue(c))>10 ||
                filter==2 && Color.red(c)<=Color.blue(c) || filter==3 && Color.red(c)>=Color.blue(c)) continue;
            if(count++%2==0)row=box(gallery,false);
            boolean checked=skin.id.equals(KeyboardTheme.selectedSkin(prefs).id) && !prefs.getBoolean("custom_colors",false);
            LinearLayout tile=box(row,true);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            lp.setMargins(host.dp(3),host.dp(4),host.dp(3),host.dp(4));
            tile.setLayoutParams(lp);
            tile.setPadding(6,6,6,0);
            tile.setBackground(host.roundRect(checked?palette.accentSoft:palette.surfaceMuted,12));
            KeyboardTheme sample=KeyboardTheme.forSkinPreview(host,skin,filter==4||dark,skin.preferredStyle);
            tile.addView(new KeyboardSkinPreview(host,sample),new LinearLayout.LayoutParams(-1,host.dp(86)));
            Runnable select=()->{
                SharedPreferences.Editor e=prefs.edit().putString("theme",skin.id).putBoolean("custom_colors",false)
                    .remove(KeyboardTheme.PREF_LETTER_COLOR).remove(KeyboardTheme.PREF_FUNCTION_COLOR);
                if(skin.preferredStyle!=null)e.remove("key_style");
                e.apply();
                showSkins();
            };
            link(tile,skin.label+(checked?"  ✓":""),select);
            tile.setOnClickListener(v->select.run());
        }
        if(count%2==1)row.addView(new View(host),new LinearLayout.LayoutParams(0,1,1));
    }

    private void buildCaps(LinearLayout page){
        String[] names=Arrays.copyOf(host.getResources().getStringArray(R.array.settings_pref_key_style_options),8);
        names[7]="自定义";
        String[] styles={"floating","soft_flat","ceramic","glass","sculpted","borderless","mechanical"};
        LinearLayout advanced=new LinearLayout(host);
        advanced.setOrientation(LinearLayout.VERTICAL);
        LinearLayout samples=box(page,true);
        samples.setBackground(host.roundRect(palette.surfaceMuted,14));
        samples.setPadding(host.dp(5),host.dp(5),host.dp(5),host.dp(5));
        LinearLayout row=null;
        for(int i=0;i<names.length;i++){
            if(i%3==0)row=box(samples,false);
            int n=i;
            TextView v=link(row,i==7?"＋ 自定义":"Aa",()->{
                if(n==7) {
                    advanced.setVisibility(advanced.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
                    if(advanced.getVisibility()==View.VISIBLE)advanced.post(()->advanced.requestRectangleOnScreen(
                        new android.graphics.Rect(0,0,advanced.getWidth(),host.dp(140)),false));
                }
                else prefs.edit().putString("key_style",styles[n]).apply();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,host.dp(76),1);
            lp.setMargins(host.dp(3),host.dp(4),host.dp(3),host.dp(4));v.setLayoutParams(lp);
            if(i==7)continue;
            painters.add(()->{
                KeyboardTheme.Skin skin=KeyboardTheme.selectedSkin(prefs);
                KeyboardTheme sample=KeyboardTheme.forSkinPreview(host,skin,dark,styles[n]);
                KeyCapDrawable cap=new KeyCapDrawable(sample,host.getResources().getDisplayMetrics().density);
                cap.setNormalStyle(false,false);v.setBackground(cap);
                boolean active=styles[n].equals(KeyboardTheme.keyStyle(prefs,skin));
                v.setText(host.getString(R.string.cap_style_sample,active?"✓ ":"",names[n]));
                v.setSelected(active);
                v.setTextColor(active?KeyboardTheme.readableText(sample.accent,sample.key):sample.keyForeground(false,false));
            });
        }
        row.addView(new View(host),new LinearLayout.LayoutParams(0,1,1));
        host.rows.addNumber(page,host.getString(R.string.settings_pref_key_radius),KeyboardPlacement.pad(host)?"pad_radius":"key_radius",0,16,KeyboardPlacement.pad(host)?11:9,1," dp");
        host.rows.addNumber(page,host.getString(R.string.settings_pref_key_gap),KeyboardPlacement.pad(host)?"pad_gap":"key_gap",0,3,KeyboardPlacement.pad(host)?3:2,1," dp");
        page.addView(advanced);
        advanced.setVisibility(View.GONE);
        host.rows.addNumber(advanced,"阴影强度","cap_shadow",0,100,50,5,"%");
        host.rows.addNumber(advanced,"键帽厚度","cap_depth",0,200,100,10,"%");
        host.rows.addNumber(advanced,"描边透明度","cap_border",0,100,0,5,"%");
        host.rows.addNumber(advanced,"键帽不透明度","cap_opacity",10,100,100,5,"%");
        host.rows.addNumber(advanced,"按压动画强度","cap_motion",0,150,100,5,"%");
    }

    private int baseColor(int n){
        int[] c=KeyboardTheme.selectedSkin(prefs).getLight();
        int fallback=n==6 && "cloud".equals(KeyboardTheme.selectedSkin(prefs).id)?0xffdce5fc:n<5?c[n]:n==5?KeyboardTheme.readableText(0xff677487,c[1]):KeyboardTheme.mix(c[1],c[3],.15);
        return prefs.getInt("tone_"+n,fallback);
    }
    private static String hex(int color){return String.format(Locale.ROOT,"#%06X",color&0xffffff);}

    private void pickColor(int n,String title){
        LinearLayout body=new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(host.dp(20),0,host.dp(20),0);
        EditText code=new EditText(host);code.setSingleLine(true);code.setHint("#RRGGBB");
        body.addView(code);
        TextView sample=host.text("",14,palette.textPrimary);
        sample.setGravity(Gravity.CENTER);sample.setMinHeight(host.dp(52));body.addView(sample);
        LinkedHashSet<String> choices=new LinkedHashSet<>(Arrays.asList(prefs.getString("recent_tones","").split(",")));
        choices.remove("");
        choices.addAll(Arrays.asList("#FFFFFF","#ECEEF2","#D9DEE7","#20242C","#141518","#3864D9","#28765B","#B44270","#7352B5","#A65A37","#677487","#89A8FF"));
        LinearLayout row=null;
        int count=0;
        for(String choice:choices){
            if(count++%5==0)row=box(body,false);
            TextView dot=link(row,"●",()->code.setText(choice));
            dot.setTextSize(26);dot.setTextColor(Color.parseColor(choice));dot.setContentDescription(choice);
            dot.setBackground(host.roundRect(palette.surfaceMuted,10));
        }
        SeekBar[] channels=new SeekBar[3];
        for(int i=0;i<3;i++){
            SeekBar slider=new SeekBar(host);
            channels[i]=slider;
            slider.setMax(255);
            slider.setContentDescription(new String[]{"红色","绿色","蓝色"}[i]);
            android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(
                new int[]{0xffce4552,0xff288358,0xff3864d9}[i]);
            slider.setProgressTintList(tint);slider.setThumbTintList(tint);
            body.addView(slider,new LinearLayout.LayoutParams(-1,host.dp(40)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
                public void onProgressChanged(SeekBar s,int progress,boolean user){
                    if(user)code.setText(hex(Color.rgb(channels[0].getProgress(),channels[1].getProgress(),channels[2].getProgress())));
                }
            });
        }
        code.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int old,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int after){}
            public void afterTextChanged(android.text.Editable s){
                String v=s.toString().trim();
                if(!v.matches("#?[0-9a-fA-F]{6}")){ sample.setText(R.string.color_hex_error);return; }
                int color=Color.parseColor(v.startsWith("#")?v:"#"+v);
                int fg=n==4||n==5?color:baseColor(4), bg=n==4||n==5?baseColor(1):color;
                channels[0].setProgress(Color.red(color));
                channels[1].setProgress(Color.green(color));
                channels[2].setProgress(Color.blue(color));
                if(n==3)fg=KeyboardTheme.readableText(Color.WHITE,bg);
                double ratio=KeyboardTheme.contrast(fg,bg);
                sample.setBackground(host.roundRect(bg,12));sample.setTextColor(KeyboardTheme.readableText(fg,bg));
                sample.setText(String.format(Locale.ROOT,"Aa   对比度 %.2f   %s",ratio,ratio<4.5?"建议提高对比度":"清晰"));
            }
        });
        code.setText(hex(baseColor(n)));
        ScrollView scroll=new ScrollView(host);scroll.addView(body);
        AlertDialog d=new AlertDialog.Builder(host).setTitle(title+" · 浅色基准").setView(scroll)
            .setNegativeButton("取消",null).setNeutralButton("跟随主题",(x,w)->prefs.edit().remove("tone_"+n).apply())
            .setPositiveButton("应用",null).create();
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            String value=code.getText().toString().trim();
            if(!value.matches("#?[0-9a-fA-F]{6}")){code.setError(host.getString(R.string.color_hex_error));return;}
            int c=Color.parseColor(value.startsWith("#")?value:"#"+value);
            LinkedHashSet<String> recent=new LinkedHashSet<>();
            recent.add(hex(c));
            for(String old:prefs.getString("recent_tones","").split(","))if(!old.isEmpty()&&recent.size()<5)recent.add(old);
            prefs.edit().putInt("tone_"+n,c).putString("recent_tones",String.join(",",recent)).apply();
            d.dismiss();
        });
    }

    private static boolean themeKey(String k){
        return !k.startsWith("custom_bg")&&!k.startsWith("wall_")&&!k.equals("appearance_mode")&&!k.equals("dark");
    }
    private void saveTheme(){
        EditText name=new EditText(host);name.setSingleLine(true);name.setHint("主题名称");
        new AlertDialog.Builder(host).setTitle("保存到本机").setView(name).setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,w)->{
                String label=name.getText().toString().trim();
                if(label.isEmpty())label="我的主题 "+(saved().size()+1);
                JSONObject obj=new JSONObject();
                Map<String,?> all=prefs.getAll();
                try{
                    for(String k:SettingsSections.APPEARANCE_KEYS)if(themeKey(k)&&all.containsKey(k))obj.put(k,all.get(k));
                }catch(org.json.JSONException ex){throw new IllegalStateException(ex);}
                String id="favorite."+label;
                if(prefs.contains(id)){Toast.makeText(host,"名称已使用，请换一个名称",Toast.LENGTH_SHORT).show();return;}
                prefs.edit().putString(id,obj.toString()).apply();
                filter=5;showSkins();host.scrollTop();
                Toast.makeText(host,"已保存到本机",Toast.LENGTH_SHORT).show();
            }).show();
    }
    private Set<String> saved(){
        Set<String> names=new TreeSet<>();
        for(String s:prefs.getAll().keySet())if(s.startsWith("favorite."))names.add(s);
        return names;
    }
    private void savedThemes(){
        if(saved().isEmpty()) gallery.addView(host.text("还没有收藏。调好配色后，点击下方保存。",14,palette.textSecondary));
        for(String id:saved()){
            LinearLayout row=box(gallery,false);
            link(row,id.substring(9),()->{
                try{
                    JSONObject obj=new JSONObject(prefs.getString(id,"{}"));
                    SharedPreferences.Editor e=prefs.edit();
                    for(String k:SettingsSections.APPEARANCE_KEYS)if(themeKey(k)){
                        Object value=obj.opt(k);
                        if(value instanceof Integer)e.putInt(k,(Integer)value);
                        else if(value instanceof String)e.putString(k,(String)value);
                        else if(value instanceof Boolean)e.putBoolean(k,(Boolean)value);
                        else e.remove(k);
                    }
                    e.apply();host.scheduleRecreate();
                }catch(org.json.JSONException ex){Toast.makeText(host,"主题无法读取",Toast.LENGTH_SHORT).show();}
            });
            link(row,"删除",()->new AlertDialog.Builder(host).setMessage("删除收藏的主题 "+id.substring(9)+"？")
                .setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->{prefs.edit().remove(id).apply();showSkins();}).show()).setTextColor(palette.danger);
        }
    }
    private void reset(int n){
        new AlertDialog.Builder(host).setMessage("恢复本页默认值？已收藏主题会保留。").setNegativeButton("取消",null)
            .setPositiveButton("恢复",(d,w)->{
                SharedPreferences.Editor e=prefs.edit();
                for(String k:SettingsSections.APPEARANCE_KEYS){
                    int group=k.startsWith("cap_")||k.equals("key_style")||k.equals("key_gap")||k.equals("key_radius")?1:
                        k.startsWith("custom_bg")||k.startsWith("wall_")?2:k.equals("key_font")||k.equals("key_weight")?3:0;
                    if(group==n)e.remove(k);
                }
                if(KeyboardPlacement.pad(host)){
                    if(n==1)e.remove("pad_radius").remove("pad_gap");
                    if(n==3)e.remove("pad_font");
                }
                if(n==2)KeyboardBackgroundStore.clear(host);
                e.apply();host.scheduleRecreate();
            }).show();
    }
}
