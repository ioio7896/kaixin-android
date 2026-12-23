package com.example.offlineime;

import android.content.SharedPreferences;
import android.widget.LinearLayout;
import java.util.Arrays;

final class PadSettings {
    private static final String[] MODES={"legacy","pc","center","compact","split","left","right","floating"};
    private static final String[] NAMES={"自动","PC 全键盘","居中","紧凑","双手分离","靠左","靠右","悬浮"};
    private static final String[] AXES={"portrait","landscape","window"};
    private static final String[] TITLES={"竖屏","横屏","分屏"};
    static final String[] KEYS={"tablet_preset_portrait","tablet_preset_landscape","tablet_preset_window",
        "pad_width_portrait","pad_width_landscape","pad_width_window","pad_height_portrait","pad_height_landscape",
        "pad_height_window","pad_candidate_font","pad_font","pad_radius","pad_gap","pad_palette","pad_numbers","pad_functions",
        "pad_right_shift","pad_duplicate","pad_trackpad","pad_step","pad_tools","pad_columns","pad_auto_candidates",
        "pad_snap","pad_lock","split_center_panel","split_gap",KeyboardPlacement.PREF_HARDWARE_COMPACT};

    static String mode(SettingsActivity host){
        int i=Arrays.asList(MODES).indexOf(KeyboardPlacement.preset(host,host.preferences()));
        return NAMES[Math.max(0,i)];
    }

    static String describe(SettingsActivity host){
        SharedPreferences p=host.preferences();
        return KeyboardTheme.selectedSkin(p).label+"   ·   "+mode(host)+"\n\n"+
                KeyboardPlacement.width(host,p)+" × "+KeyboardPlacement.height(host,p)+" dp";
    }

    static String[] centerOptions(SettingsActivity host){
        String[] result=Arrays.copyOf(host.getResources().getStringArray(R.array.settings_pref_split_center_panel_options),5);
        result[3]="方向控制";result[4]="触控板";
        return result;
    }

    static boolean visible(SettingsActivity host,String key){
        SharedPreferences p=host.preferences();
        if("pad_step".equals(key))return p.getBoolean("pad_trackpad",true);
        if("pad_radius".equals(key))return !"borderless".equals(KeyboardTheme.keyStyle(p,KeyboardTheme.selectedSkin(p)));
        if(key.startsWith("pad_width_")){
            String mode=p.getString("tablet_preset_"+key.substring(10),"legacy");
            return "pc".equals(mode)||"center".equals(mode)||"legacy".equals(mode);
        }
        return true;
    }

    static void build(SettingsActivity host,LinearLayout content){
        SharedPreferences p=host.preferences();
        SettingsRows rows=host.rows;
        host.addSubheading(content,"当前窗口  ·  "+KeyboardPlacement.availableWidthDp(host)+" dp");
        for(int i=0;i<AXES.length;i++){
            String axis=AXES[i];
            rows.addChoice(content,TITLES[i]+"布局","tablet_preset_"+axis,NAMES,MODES,"legacy");
        }
        host.addSubheading(content,"键帽与配色");
        rows.addSwitch(content,"云瓷白 Pro","仅调整云瓷白的平板配色，保留自定义颜色","pad_palette",true);
        rows.addNumber(content,"平板字号","pad_font",14,28,24,2," sp");
        rows.addNumber(content,"圆角","pad_radius",0,16,11,1," dp");
        rows.addNumber(content,"间距","pad_gap",0,3,3,1," dp");
        host.addSubheading(content,"PC 全键盘");
        rows.addSwitch(content,"独立数字行","pad_numbers",true);
        rows.addSwitch(content,"功能键行","高度达到 290 dp 时显示。点按 Ctrl 或 Alt 后再按字母或方向键。","pad_functions",true);
        host.addSubheading(content,"双手分离");
        rows.addSwitch(content,"右侧 Shift","关闭后恢复问号键","pad_right_shift",true);
        rows.addSwitch(content,"两侧都显示 B","pad_duplicate",false);
        rows.addNumber(content,"左右间隔","split_gap",1,4,2,1," 级");
        rows.addChoice(content,"中间区域（680 dp 起）","split_center_panel",centerOptions(host),
            new String[]{"empty","numpad","edit","arrows","trackpad"},"empty");
        host.addSubheading(content,"输入与工具");
        rows.addSwitch(content,"四向空格触控板","滑动移动光标，双指切换选择模式","pad_trackpad",true);
        rows.addNumber(content,"移动一格的滑动距离","pad_step",6,24,12,2," dp");
        rows.addNumber(content,"候选词字号","pad_candidate_font",16,26,21,1," sp");
        rows.addSwitch(content,"自动匹配候选词数量","根据键盘宽度每页展示 7 至 15 个候选词","pad_auto_candidates",true);
        rows.addChoice(content,"工具栏预设","pad_tools",new String[]{"沿用自定义","聊天","办公","专业"},
            new String[]{"normal","chat","office","pro"},"normal");
        rows.addNumber(content,"剪贴板与短语列数上限","pad_columns",2,4,4,1," 列");
        rows.addSwitch(content,"实体键盘迷你栏","连接实体键盘时收起软键盘，保留候选与快捷入口",KeyboardPlacement.PREF_HARDWARE_COMPACT,true);
        host.addSubheading(content,"悬浮键盘");
        rows.addSwitch(content,"拖动到边缘时吸附","pad_snap",true);
        rows.addSwitch(content,"锁定位置与尺寸","pad_lock",false);
        host.addSubheading(content,"停靠尺寸");
        for(int i=0;i<AXES.length;i++){
            String axis=AXES[i];
            int height=PadRules.height(KeyboardPlacement.availableWidthDp(host),i==1);
            rows.addNumber(content,TITLES[i]+"宽度","pad_width_"+axis,60,100,90,5,"%");
            rows.addNumber(content,TITLES[i]+"高度","pad_height_"+axis,200,440,
                SettingsRepository.integer(p,i==1?"key_height_landscape":"key_height",height),10," dp");
        }
    }
}
