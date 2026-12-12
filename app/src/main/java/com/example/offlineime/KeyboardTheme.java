package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Build;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 集中的主题令牌，所有键盘控件使用同一套颜色和尺寸。 */
public final class KeyboardTheme {
    static final String PREF_SKIN = "theme";
    static final String PREF_KEY_STYLE = "key_style";
    static final String PREF_LETTER_COLOR = "key_letter_color";
    static final String PREF_FUNCTION_COLOR = "key_function_color";
    static final String KEY_COLOR_SKIN = "skin";
    static final String STYLE_SCULPTED = "sculpted";
    static final String STYLE_SOFT_FLAT = "soft_flat";
    static final String STYLE_BORDERLESS = "borderless";
    static final int DEFAULT_RADIUS = 8;
    static final int DEFAULT_GAP = 2;
    static final int DEFAULT_KEY_WEIGHT = 500;
    static final String SKIN_IOS_WARM = "ios_warm";
    static final String SKIN_MATERIAL_YOU = "material_you";

    static final class KeyColorOption {
        final String id, label;
        final int light, dark;

        KeyColorOption(String id, String label, int light, int dark) {
            this.id = id;
            this.label = label;
            this.light = light;
            this.dark = dark;
        }

        int color(boolean isDark) {
            return isDark ? dark : light;
        }
    }

    static final List<KeyColorOption> KEY_COLOR_OPTIONS = Collections.unmodifiableList(Arrays.asList(
            new KeyColorOption(KEY_COLOR_SKIN, "跟随皮肤", 0, 0),
            new KeyColorOption("pure_white", "纯白", 0xffffffff, 0xff464c58),
            new KeyColorOption("mist_gray", "柔雾灰", 0xffd8dfe8, 0xff282d37),
            new KeyColorOption("warm_sand", "暖砂米", 0xffefe4d2, 0xff483d30),
            new KeyColorOption("ice_blue", "冰雾蓝", 0xffd5e6fc, 0xff273d5c),
            new KeyColorOption("deep_blue", "深海蓝", 0xff3563a8, 0xff1e4276),
            new KeyColorOption("mint", "薄荷绿", 0xffd2efe5, 0xff20473d),
            new KeyColorOption("sage", "青苔绿", 0xffd9e7cf, 0xff2f462d),
            new KeyColorOption("sakura", "樱花粉", 0xfff8dce5, 0xff542f3e),
            new KeyColorOption("lavender", "丁香紫", 0xffe6dcf8, 0xff40305a),
            new KeyColorOption("apricot", "暖杏橙", 0xfff9e1ca, 0xff563a24),
            new KeyColorOption("graphite", "炭墨灰", 0xff47505d, 0xff171a20)
    ));

    static KeyColorOption keyColorOption(String id) {
        for (KeyColorOption option : KEY_COLOR_OPTIONS) {
            if (option.id.equals(id)) return option;
        }
        return KEY_COLOR_OPTIONS.get(0);
    }

    static KeyColorOption selectedKeyColor(SharedPreferences preferences, String prefKey) {
        return keyColorOption(preferences.getString(prefKey, KEY_COLOR_SKIN));
    }

    /** Palette order: canvas, letter keys, function keys, accent, text. */
    static final class Skin {
        final String id, label, subtitle, preferredStyle;
        private final int[] light, dark;

        Skin(String id, String label, int[] light, int[] dark) {
            this(id, label, "", null, light, dark);
        }

        Skin(String id, String label, String subtitle, String preferredStyle, int[] light, int[] dark) {
            this.id = id;
            this.label = label;
            this.subtitle = subtitle;
            this.preferredStyle = preferredStyle;
            this.light = light;
            this.dark = dark;
        }
    }

    static final List<Skin> SKINS = Collections.unmodifiableList(Arrays.asList(
            new Skin(SKIN_IOS_WARM, "温润立体", "iOS / 微信键帽风", STYLE_SCULPTED,
                    new int[]{0xffe9e5e0, 0xfffffdfa, 0xffd6cfc7, 0xff2465c4, 0xff28252a},
                    new int[]{0xff211f23, 0xff434047, 0xff2c292f, 0xff88b7ff, 0xfff8f3ee}),
            new Skin(SKIN_MATERIAL_YOU, "柔和极简",
                    Build.VERSION.SDK_INT >= 31 ? "Material You 动态取色" : "Gboard 柔和极简风",
                    STYLE_SOFT_FLAT,
                    new int[]{0xffedf1f8, 0xffffffff, 0xffd7e2f5, 0xff2b62d6, 0xff1b2330},
                    new int[]{0xff13161c, 0xff252a35, 0xff313a4b, 0xff8ab4f8, 0xffeef2f9}),
            original("system", "默认蓝", 0xff3478f6, 0xff6ea4ff),
            original("ocean", "海洋蓝", 0xff237bc4, 0xff6cb8f6),
            original("mint", "薄荷绿", 0xff159570, 0xff5cd6b0),
            original("violet", "优雅紫", 0xff7657d9, 0xffb49bff),
            new Skin("classic_bw", "黑白经典",
                    new int[]{0xffe9e9e9, 0xffffffff, 0xffd6d6d6, 0xff303030, 0xff202020},
                    new int[]{0xff121212, 0xff292929, 0xff414141, 0xfff0f0f0, 0xfff5f5f5}),
            new Skin("cream", "奶油米白",
                    new int[]{0xffeee7d8, 0xfffffcf4, 0xffe0d4bc, 0xff80602f, 0xff453b2e},
                    new int[]{0xff242119, 0xff373126, 0xff4b4131, 0xffe9c98b, 0xfffff4df}),
            new Skin("coffee", "复古咖啡",
                    new int[]{0xffe6d8cc, 0xfffaf3eb, 0xffd3b9a3, 0xff7c4930, 0xff49342b},
                    new int[]{0xff261d19, 0xff3b2d26, 0xff543e32, 0xffe5b48e, 0xfffaf0e6}),
            new Skin("sakura", "樱花粉",
                    new int[]{0xfff7e6eb, 0xfffff9fb, 0xffefcbd7, 0xffa83f68, 0xff52313e},
                    new int[]{0xff2a1d24, 0xff402c36, 0xff593b49, 0xffffa8c7, 0xffffedf3}),
            new Skin("burgundy", "经典酒红",
                    new int[]{0xffeadde0, 0xfffff7f8, 0xffd7b5bd, 0xff8a2840, 0xff4c2631},
                    new int[]{0xff29171d, 0xff43232d, 0xff603340, 0xffffa3b7, 0xffffedf1}),
            new Skin("forest", "森林绿",
                    new int[]{0xffdfe9df, 0xfff7fcf5, 0xffbdd1bd, 0xff2d6542, 0xff293f30},
                    new int[]{0xff18241c, 0xff26392c, 0xff38523e, 0xffa0d6aa, 0xffedf7ec}),
            new Skin("navy", "经典藏蓝",
                    new int[]{0xffdfe5ef, 0xfff8faff, 0xffbfccdf, 0xff284d80, 0xff26364e},
                    new int[]{0xff152032, 0xff253550, 0xff364d70, 0xffa9c8ff, 0xffedf3ff}),
            new Skin("graphite", "石墨灰",
                    new int[]{0xffdfe3e6, 0xfff4f6f7, 0xffbcc4cb, 0xff45576a, 0xff28333d},
                    new int[]{0xff1c2228, 0xff303a43, 0xff46535f, 0xffb8d2e8, 0xffeef3f7}),
            new Skin("amber", "琥珀橙",
                    new int[]{0xfff6e5d3, 0xfffff9f0, 0xffefc69c, 0xff99501b, 0xff513921},
                    new int[]{0xff2b2017, 0xff433123, 0xff5e452f, 0xffffc084, 0xfffff2e0}),
            new Skin("lavender", "薰衣草",
                    new int[]{0xffeae4f2, 0xfffdfaff, 0xffd3c4e3, 0xff725092, 0xff40334c},
                    new int[]{0xff241c2d, 0xff382b46, 0xff50405f, 0xffd4b6f3, 0xfff6edff}),
            new Skin("peach", "蜜桃珊瑚",
                    new int[]{0xfff9e4dd, 0xfffffaf7, 0xfff0c4b5, 0xffad4d3d, 0xff53352e},
                    new int[]{0xff2d1e1a, 0xff452e28, 0xff62443a, 0xffffb5a1, 0xfffff0e9}),
            new Skin("lemon", "柠檬黄",
                    new int[]{0xfff2edcf, 0xfffffef2, 0xffe2d99e, 0xff78620b, 0xff453e21},
                    new int[]{0xff292616, 0xff403b22, 0xff5a5330, 0xffe8d671, 0xfffaf5db}),
            new Skin("sky", "晴空蓝",
                    new int[]{0xffdceef7, 0xfff7fcff, 0xffb7d9ea, 0xff226887, 0xff29424e},
                    new int[]{0xff17262e, 0xff253d49, 0xff365564, 0xff9cd8f2, 0xffeaf8ff}),
            new Skin("teal", "孔雀青",
                    new int[]{0xffd9ece9, 0xfff5fffc, 0xffafd7d0, 0xff126e65, 0xff26433f},
                    new int[]{0xff162927, 0xff233f3b, 0xff335953, 0xff8adbd0, 0xffe8faf5}),
            new Skin("olive", "橄榄绿",
                    new int[]{0xffe9ebd9, 0xfffbfdf3, 0xffd1d8b2, 0xff596d2d, 0xff3a422b},
                    new int[]{0xff222719, 0xff363e29, 0xff4d573b, 0xffc2da91, 0xfff1f8e4}),
            new Skin("rose", "玫瑰豆沙",
                    new int[]{0xfff0e2e2, 0xfffff9f8, 0xffddc0c1, 0xff98545d, 0xff4d3437},
                    new int[]{0xff2b1e21, 0xff422e32, 0xff5c4247, 0xffedb0b9, 0xffffeff0}),
            new Skin("plum", "暮色梅紫",
                    new int[]{0xffece0eb, 0xfffff8fe, 0xffd7bfd4, 0xff824d7b, 0xff483349},
                    new int[]{0xff291b29, 0xff402b40, 0xff5a3e59, 0xffedb4e2, 0xffffeeff}),
            new Skin("sand", "沙漠暖棕",
                    new int[]{0xffeee2cf, 0xfffffaf1, 0xffdac5a5, 0xff86603a, 0xff493b2c},
                    new int[]{0xff292219, 0xff403428, 0xff594936, 0xffe7c397, 0xfffff2e1}),
            new Skin("slate", "雾霭青灰",
                    new int[]{0xffdfe9e9, 0xfff7fbfb, 0xffbfd0d1, 0xff46696c, 0xff304143},
                    new int[]{0xff1b2627, 0xff2c3c3d, 0xff405556, 0xffafd4d4, 0xffedf8f7})
    ));

    private static Skin original(String id, String label, int lightAccent, int darkAccent) {
        return new Skin(id, label,
                new int[]{0xffeef0f5, 0xffffffff, 0xffdfe4ed, lightAccent, 0xff30343b},
                new int[]{0xff17191d, 0xff343941, 0xff4a515c, darkAccent, 0xffffffff});
    }

    static Skin skin(String id) {
        for (Skin skin : SKINS) if (skin.id.equals(id)) return skin;
        return SKINS.get(0);
    }

    static Skin selectedSkin(SharedPreferences preferences) {
        return skin(preferences.getString(PREF_SKIN, SKIN_IOS_WARM));
    }

    static String keyStyle(SharedPreferences preferences, Skin skin) {
        String fallback = skin.preferredStyle == null ? STYLE_SCULPTED : skin.preferredStyle;
        return normalizeKeyStyle(preferences.getString(PREF_KEY_STYLE, fallback));
    }

    static String normalizeKeyStyle(String value) {
        if (STYLE_SOFT_FLAT.equals(value) || STYLE_BORDERLESS.equals(value)) return value;
        return STYLE_SCULPTED;
    }

    static int normalizeKeyWeight(int value) {
        if (value <= 420) return 400;
        if (value >= 580) return 600;
        return 500;
    }

    public final int background, key, function, accent, text;
    public final boolean isDark;
    public final float radius, font, gap;
    public final String skinId, keyStyle;
    public final int keyWeight;
    public final boolean hasCustomBackground;
    public final boolean hasCustomLetterColor, hasCustomFunctionColor;
    public final int customBgDim;
    public final int topDivider, toolbarIcon, keyShadow, keyHighlight, keyBorder;
    public final int accentForeground, accentPressed, accentShadow;
    public final int keySurface, functionSurface;
    public final int candidateHighlight, candidatePressedBackground, candidateChipBackground, candidateChipText;
    private final int keyText, functionText, spaceText;
    private final int candidatePrimaryText, candidateRegularText;
    private final int candidatePressedPrimaryText, candidatePressedText;
    private final Typeface keyTypeface;
    final Typeface actionTypeface;
    final ColorStateList accentTextColors;

    private KeyboardTheme(String skinId, int b, int k, int f, int a, int t, float r, float fs, float g,
                          boolean dark, String style, int weight, boolean customBg, int bgDim,
                          boolean customLetterColor, boolean customFunctionColor) {
        this.skinId = skinId;
        background = b; key = k; function = f; accent = a; text = t;
        radius = r; font = fs; gap = g; isDark = dark;
        keyStyle = normalizeKeyStyle(style);
        keyWeight = normalizeKeyWeight(weight);
        hasCustomBackground = customBg;
        hasCustomLetterColor = customLetterColor;
        hasCustomFunctionColor = customFunctionColor;
        customBgDim = bgDim;

        topDivider = withAlpha(dark ? 0xffffffff : 0xff000000, dark ? 0x16 : 0x12);
        toolbarIcon = withAlpha(text, dark ? 0xcc : 0xbf);
        keyShadow = dark ? mix(b, 0xff000000, 0.58) : mix(b, 0xff0f172a, 0.24);
        keyHighlight = withAlpha(0xffffffff, dark ? 0x14 : 0x80);
        keyBorder = withAlpha(dark ? 0xffffffff : 0xff0f172a, dark ? 0x14 : 0x10);

        accentForeground = contrast(0xffffffff, accent) >= 4.5
                ? 0xffffffff : readableText(0xff141820, accent);
        accentPressed = dark ? mix(accent, 0xffffffff, 0.14) : mix(accent, 0xff000000, 0.14);
        accentTextColors = new ColorStateList(new int[][]{new int[]{android.R.attr.state_pressed}, new int[0]},
                new int[]{readableText(accentForeground, accentPressed), accentForeground});
        accentShadow = mix(accent, 0xff000000, dark ? 0.36 : 0.28);

        keySurface = customBg ? withAlpha(key, dark ? 0xd2 : 0xdc) : key;
        functionSurface = customBg ? withAlpha(function, dark ? 0xc2 : 0xc8) : function;
        int letterBackground = isBorderless() && !customLetterColor ? background : key;
        int controlBackground = isBorderless() && !customFunctionColor
                ? mix(background, function, dark ? 0.38 : 0.35) : function;
        keyText = readableText(text, letterBackground);
        functionText = readableText(text, controlBackground);
        spaceText = readableText(mix(keyText, letterBackground, 0.24), letterBackground);

        candidateHighlight = mix(key, accent, dark ? 0.22 : 0.13);
        candidatePressedBackground = mix(background, accent, dark ? 0.24 : 0.12);
        candidateChipBackground = mix(background, accent, dark ? 0.20 : 0.11);
        candidateChipText = readableText(accent, candidateChipBackground);
        candidatePrimaryText = readableText(accent, candidateHighlight);
        candidateRegularText = readableText(text, background);
        candidatePressedPrimaryText = readableText(accent, candidatePressedBackground);
        candidatePressedText = readableText(text, candidatePressedBackground);
        keyTypeface = buildKeyTypeface(keyWeight);
        actionTypeface = Typeface.create(keyTypeface, Typeface.BOLD);
    }

    public static KeyboardTheme from(Context c, boolean dark) {
        SharedPreferences p = SettingsRepository.preferences(c);
        return forSkin(c, selectedSkin(p), resolveDark(c), p.getBoolean("high_contrast", false), null, true, true);
    }

    static String appearanceMode(SharedPreferences preferences) {
        String legacy = preferences.contains("dark")
                ? (preferences.getBoolean("dark", false) ? "dark" : "light") : "system";
        return preferences.getString("appearance_mode", legacy);
    }

    static boolean resolveDark(Context c) {
        String mode = appearanceMode(SettingsRepository.preferences(c));
        return "dark".equals(mode) || "system".equals(mode)
                && (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    static KeyboardTheme forSkinPreview(Context c, Skin skin, boolean dark, String styleOverride) {
        return forSkin(c, skin, dark, false, styleOverride, false, false);
    }

    private static KeyboardTheme forSkin(Context c, Skin selected, boolean dark, boolean highContrast,
                                         String styleOverride, boolean allowCustomBg, boolean allowCustomKeyColors) {
        SharedPreferences p = SettingsRepository.preferences(c);
        int[] resolved = resolveColors(c, selected, dark);
        int[] colors = highContrast
                ? (dark ? new int[]{0xff000000, 0xff202020, 0xff555555, 0xff8dbbff, 0xffffffff}
                        : new int[]{0xffffffff, 0xffffffff, 0xffdddddd, 0xff005fcc, 0xff000000})
                : resolved.clone();
        boolean customLetter = false;
        boolean customFunction = false;
        if (allowCustomKeyColors && !highContrast) {
            KeyColorOption letterOption = selectedKeyColor(p, PREF_LETTER_COLOR);
            if (!KEY_COLOR_SKIN.equals(letterOption.id)) {
                colors[1] = letterOption.color(dark);
                customLetter = true;
            }
            KeyColorOption functionOption = selectedKeyColor(p, PREF_FUNCTION_COLOR);
            if (!KEY_COLOR_SKIN.equals(functionOption.id)) {
                colors[2] = functionOption.color(dark);
                customFunction = true;
            }
        }
        String style = styleOverride != null ? styleOverride : keyStyle(p, selected);
        int weight = SettingsRepository.integer(p, "key_weight", DEFAULT_KEY_WEIGHT);
        boolean customBg = allowCustomBg && !highContrast && KeyboardBackgroundStore.isActive(c);
        int bgDim = KeyboardBackgroundStore.dimPercent(p);
        return new KeyboardTheme(selected.id, colors[0], colors[1], colors[2], colors[3], colors[4],
                SettingsRepository.integer(p, "key_radius", DEFAULT_RADIUS),
                SettingsRepository.integer(p, "key_font", 20),
                SettingsRepository.integer(p, "key_gap", DEFAULT_GAP),
                dark, style, weight, customBg, bgDim, customLetter, customFunction);
    }

    private static int[] resolveColors(Context c, Skin selected, boolean dark) {
        if (SKIN_MATERIAL_YOU.equals(selected.id) && Build.VERSION.SDK_INT >= 31) {
            try {
                if (dark) {
                    int n1_900 = c.getColor(android.R.color.system_neutral1_900);
                    int n2_800 = c.getColor(android.R.color.system_neutral2_800);
                    int n2_700 = c.getColor(android.R.color.system_neutral2_700);
                    int a2_700 = c.getColor(android.R.color.system_accent2_700);
                    int a1_200 = c.getColor(android.R.color.system_accent1_200);
                    int n1_50 = c.getColor(android.R.color.system_neutral1_50);
                    return new int[]{
                            mix(n1_900, 0xff0d0f13, 0.25),
                            n2_800,
                            mix(n2_700, a2_700, 0.36),
                            a1_200,
                            n1_50
                    };
                } else {
                    int n2_50 = c.getColor(android.R.color.system_neutral2_50);
                    int n2_100 = c.getColor(android.R.color.system_neutral2_100);
                    int n1_0 = c.getColor(android.R.color.system_neutral1_0);
                    int a2_100 = c.getColor(android.R.color.system_accent2_100);
                    int a1_600 = c.getColor(android.R.color.system_accent1_600);
                    int n1_900 = c.getColor(android.R.color.system_neutral1_900);
                    return new int[]{
                            mix(n2_50, n2_100, 0.55),
                            n1_0,
                            mix(n2_100, a2_100, 0.50),
                            a1_600,
                            n1_900
                    };
                }
            } catch (Resources.NotFoundException ignored) {
                // Fall back to curated Material 3 tonal palette below.
            }
        }
        return dark ? selected.dark : selected.light;
    }

    Typeface keyTypeface() {
        return keyTypeface;
    }

    private static Typeface buildKeyTypeface(int weight) {
        if (Build.VERSION.SDK_INT >= 28) {
            return Typeface.create(Typeface.SANS_SERIF, weight, false);
        }
        if (weight >= 600) return Typeface.create("sans-serif-medium", Typeface.BOLD);
        if (weight <= 400) return Typeface.create("sans-serif", Typeface.NORMAL);
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    boolean isSculpted() { return STYLE_SCULPTED.equals(keyStyle); }
    boolean isSoftFlat() { return STYLE_SOFT_FLAT.equals(keyStyle); }
    boolean isBorderless() { return STYLE_BORDERLESS.equals(keyStyle); }

    int keyForeground(boolean functionKey, boolean spaceKey) {
        return spaceKey ? spaceText : functionKey ? functionText : keyText;
    }

    int keySecondaryForeground(boolean functionKey, boolean spaceKey) {
        return withAlpha(keyForeground(functionKey, spaceKey), isDark ? 0x9c : 0x8a);
    }

    int emphasizedBackground() {
        return accent;
    }

    int candidateBackground(boolean first) { return first ? candidateHighlight : background; }

    int candidateForeground(boolean first, boolean pressed) {
        return pressed ? (first ? candidatePressedPrimaryText : candidatePressedText)
                : (first ? candidatePrimaryText : candidateRegularText);
    }

    /** Retain the skin hue while bringing candidate text to at least 4.5:1. */
    static int readableText(int foreground, int surface) {
        if (contrast(foreground, surface) >= 4.5) return foreground;
        int target = contrast(0xff000000, surface) >= contrast(0xffffffff, surface)
                ? 0xff000000 : 0xffffffff;
        double low = 0, high = 1;
        for (int i = 0; i < 12; i++) {
            double middle = (low + high) / 2;
            if (contrast(mix(foreground, target, middle), surface) >= 4.5) high = middle;
            else low = middle;
        }
        return mix(foreground, target, high);
    }

    static int withAlpha(int color, int alpha) {
        return ((alpha & 0xff) << 24) | (color & 0x00ffffff);
    }

    static int mix(int base, int overlay, double amount) {
        int red = (int) Math.round(((base >> 16) & 255) * (1 - amount) + ((overlay >> 16) & 255) * amount);
        int green = (int) Math.round(((base >> 8) & 255) * (1 - amount) + ((overlay >> 8) & 255) * amount);
        int blue = (int) Math.round((base & 255) * (1 - amount) + (overlay & 255) * amount);
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }

    private static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear((color >> 16) & 255) + 0.7152 * linear((color >> 8) & 255)
                + 0.0722 * linear(color & 255);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
