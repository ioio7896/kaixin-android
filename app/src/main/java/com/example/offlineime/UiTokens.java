package com.example.offlineime;

import android.content.Context;

/** Shared visual tokens for settings surfaces and keyboard chrome. */
public final class UiTokens {
    public static final int SPACE_XS = 4;
    public static final int SPACE_SM = 8;
    public static final int SPACE_MD = 12;
    public static final int SPACE_LG = 16;
    public static final int SPACE_XL = 24;
    public static final int RADIUS_CONTROL = 12;
    public static final int RADIUS_CARD = 16;
    public static final int MIN_TOUCH = 48;
    public static final int TITLE_SP = 20;
    public static final int BODY_SP = 15;
    public static final int CAPTION_SP = 13;

    private UiTokens() {}

    public static boolean isDark(Context context) {
        return KeyboardTheme.resolveDark(context);
    }

    public static Palette palette(Context context) {
        return isDark(context) ? Palette.DARK : Palette.LIGHT;
    }

    static Palette settingsPalette(Context context) {
        boolean dark = isDark(context);
        if (SettingsSkin.isIos(context)) return dark ? Palette.IOS_DARK : Palette.IOS_LIGHT;
        return dark ? Palette.FLUENT_DARK : Palette.FLUENT_LIGHT;
    }

    public static final class Palette {
        public static final Palette LIGHT = new Palette(
                0xfff4f6fa, 0xffffffff, 0xffeaf0f8, 0xff1b2430, 0xff5b6675,
                0xffdce3ec, 0xff315fa8, 0xffe0eafb, 0xffb3261e, 0xfffce8e6);
        public static final Palette DARK = new Palette(
                0xff12151b, 0xff1d222b, 0xff2a313d, 0xfff0f3f9, 0xffb6c0cf,
                0xff485364, 0xffadc9ff, 0xff263b58, 0xffffb4ab, 0xff4a2926);

        private static final Palette FLUENT_LIGHT = new Palette(
                0xfff1f6fc, 0xffffffff, 0xffe7eef7, 0xff152d4d, 0xff52657c,
                0xffd8e3ef, 0xff0f5cbd, 0xffdeecff, 0xffae3027, 0xffffe9e6);
        private static final Palette FLUENT_DARK = new Palette(
                0xff111a26, 0xff1c2837, 0xff26384c, 0xfff1f6fd, 0xffb5c7da,
                0xff3d5065, 0xff9ec9ff, 0xff233e60, 0xffffb3a9, 0xff502d2c);
        private static final Palette IOS_LIGHT = new Palette(
                0xfff2f2f7, 0xffffffff, 0xffe8e8ed, 0xff1c1c1e, 0xff626268,
                0xffc6c6c8, 0xff005fc9, 0xffe6f1ff, 0xffb72a20, 0xffffe9e7);
        private static final Palette IOS_DARK = new Palette(
                0xff000000, 0xff1c1c1e, 0xff2c2c2e, 0xfff5f5f7, 0xffb7b7be,
                0xff444448, 0xff76b5ff, 0xff1c324b, 0xffffaba4, 0xff4e2928);

        public final int background;
        public final int surface;
        public final int surfaceMuted;
        public final int textPrimary;
        public final int textSecondary;
        public final int divider;
        public final int accent;
        public final int accentSoft;
        public final int danger;
        public final int dangerSoft;

        private Palette(int background, int surface, int surfaceMuted, int textPrimary,
                        int textSecondary, int divider, int accent, int accentSoft,
                        int danger, int dangerSoft) {
            this.background = background;
            this.surface = surface;
            this.surfaceMuted = surfaceMuted;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.divider = divider;
            this.accent = accent;
            this.accentSoft = accentSoft;
            this.danger = danger;
            this.dangerSoft = dangerSoft;
        }
    }
}
