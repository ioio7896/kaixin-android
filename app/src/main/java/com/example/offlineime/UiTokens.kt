package com.example.offlineime

import android.content.Context

/** Shared visual tokens for settings surfaces and keyboard chrome. */
internal object UiTokens {
    const val SPACE_XS: Int = 4
    const val SPACE_SM: Int = 8
    const val SPACE_MD: Int = 12
    const val SPACE_LG: Int = 16
    const val SPACE_XL: Int = 24
    const val RADIUS_CONTROL: Int = 12
    const val RADIUS_CARD: Int = 16
    const val MIN_TOUCH: Int = 48
    const val TITLE_SP: Int = 22
    const val BODY_SP: Int = 16
    const val CAPTION_SP: Int = 13

    @JvmStatic fun isDark(context: Context): Boolean = KeyboardTheme.resolveDark(context)

    @JvmStatic
    fun palette(context: Context): Palette = (if (isDark(context)) Palette.DARK else Palette.LIGHT)

    @JvmStatic
    fun settingsPalette(context: Context): Palette {
        val dark: Boolean = isDark(context)
        if (SettingsSkin.isIos(context)) return (if (dark) Palette.IOS_DARK else Palette.IOS_LIGHT)
        return (if (dark) Palette.FLUENT_DARK else Palette.FLUENT_LIGHT)
    }

    class Palette {
        companion object {
            @JvmField
            val LIGHT: Palette =
                Palette(
                    0xfff5f6f8.toInt(),
                    0xffffffff.toInt(),
                    0xffeaf0f8.toInt(),
                    0xff20242c.toInt(),
                    0xff5b6675.toInt(),
                    0xffeceef2.toInt(),
                    0xff3864d9.toInt(),
                    0xffe0eafb.toInt(),
                    0xffb3261e.toInt(),
                    0xfffce8e6.toInt(),
                )
            @JvmField
            val DARK: Palette =
                Palette(
                    0xff12151b.toInt(),
                    0xff1d222b.toInt(),
                    0xff2a313d.toInt(),
                    0xfff0f3f9.toInt(),
                    0xffb6c0cf.toInt(),
                    0xff485364.toInt(),
                    0xffadc9ff.toInt(),
                    0xff263b58.toInt(),
                    0xffffb4ab.toInt(),
                    0xff4a2926.toInt(),
                )
            val FLUENT_LIGHT: Palette =
                Palette(
                    0xfff5f6f8.toInt(),
                    0xffffffff.toInt(),
                    0xffeceef2.toInt(),
                    0xff20242c.toInt(),
                    0xff656d7b.toInt(),
                    0xffeceef2.toInt(),
                    0xff3864d9.toInt(),
                    0xffe3ebff.toInt(),
                    0xffae3027.toInt(),
                    0xffffe9e6.toInt(),
                )
            val FLUENT_DARK: Palette =
                Palette(
                    0xff111a26.toInt(),
                    0xff1c2837.toInt(),
                    0xff26384c.toInt(),
                    0xfff1f6fd.toInt(),
                    0xffb5c7da.toInt(),
                    0xff3d5065.toInt(),
                    0xff9ec9ff.toInt(),
                    0xff233e60.toInt(),
                    0xffffb3a9.toInt(),
                    0xff502d2c.toInt(),
                )
            val IOS_LIGHT: Palette =
                Palette(
                    0xfff2f2f7.toInt(),
                    0xffffffff.toInt(),
                    0xffe8e8ed.toInt(),
                    0xff1c1c1e.toInt(),
                    0xff626268.toInt(),
                    0xffc6c6c8.toInt(),
                    0xff005fc9.toInt(),
                    0xffe6f1ff.toInt(),
                    0xffb72a20.toInt(),
                    0xffffe9e7.toInt(),
                )
            val IOS_DARK: Palette =
                Palette(
                    0xff000000.toInt(),
                    0xff1c1c1e.toInt(),
                    0xff2c2c2e.toInt(),
                    0xfff5f5f7.toInt(),
                    0xffb7b7be.toInt(),
                    0xff444448.toInt(),
                    0xff76b5ff.toInt(),
                    0xff1c324b.toInt(),
                    0xffffaba4.toInt(),
                    0xff4e2928.toInt(),
                )
        }

        @JvmField val background: Int
        @JvmField val surface: Int
        @JvmField val surfaceMuted: Int
        @JvmField val textPrimary: Int
        @JvmField val textSecondary: Int
        @JvmField val divider: Int
        @JvmField val accent: Int
        @JvmField val accentSoft: Int
        @JvmField val danger: Int
        @JvmField val dangerSoft: Int

        private constructor(
            background: Int,
            surface: Int,
            surfaceMuted: Int,
            textPrimary: Int,
            textSecondary: Int,
            divider: Int,
            accent: Int,
            accentSoft: Int,
            danger: Int,
            dangerSoft: Int,
        ) {
            this.background = background
            this.surface = surface
            this.surfaceMuted = surfaceMuted
            this.textPrimary = textPrimary
            this.textSecondary = textSecondary
            this.divider = divider
            this.accent = accent
            this.accentSoft = accentSoft
            this.danger = danger
            this.dangerSoft = dangerSoft
        }
    }
}
