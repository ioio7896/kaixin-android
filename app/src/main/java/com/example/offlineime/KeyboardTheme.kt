package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Typeface
import android.os.Build
import java.util.Arrays
import java.util.Collections

/** 集中的主题令牌，所有键盘控件使用同一套颜色和尺寸。 */
internal class KeyboardTheme {
    companion object {
        const val PREF_SKIN: String = "theme"
        const val PREF_KEY_STYLE: String = "key_style"
        const val PREF_LETTER_COLOR: String = "key_letter_color"
        const val PREF_FUNCTION_COLOR: String = "key_function_color"
        const val KEY_COLOR_SKIN: String = "skin"
        const val STYLE_SCULPTED: String = "sculpted"
        const val STYLE_SOFT_FLAT: String = "soft_flat"
        const val STYLE_BORDERLESS: String = "borderless"
        const val STYLE_FLOAT = "floating"
        const val STYLE_CERAMIC = "ceramic"
        const val STYLE_GLASS = "glass"
        const val STYLE_MECHANICAL = "mechanical"
        const val DEFAULT_RADIUS: Int = 9
        const val DEFAULT_GAP: Int = 2
        const val DEFAULT_KEY_WEIGHT: Int = 500
        const val SKIN_IOS_WARM: String = "ios_warm"
        const val SKIN_MATERIAL_YOU: String = "material_you"
        @JvmField
        val KEY_COLOR_OPTIONS: List<KeyColorOption> =
            Collections.unmodifiableList(
                Arrays.asList(
                    KeyColorOption(KEY_COLOR_SKIN, "跟随皮肤", 0, 0),
                    KeyColorOption("pure_white", "纯白", 0xffffffff.toInt(), 0xff464c58.toInt()),
                    KeyColorOption("mist_gray", "柔雾灰", 0xffd8dfe8.toInt(), 0xff282d37.toInt()),
                    KeyColorOption("warm_sand", "暖砂米", 0xffefe4d2.toInt(), 0xff483d30.toInt()),
                    KeyColorOption("ice_blue", "冰雾蓝", 0xffd5e6fc.toInt(), 0xff273d5c.toInt()),
                    KeyColorOption("deep_blue", "深海蓝", 0xff3563a8.toInt(), 0xff1e4276.toInt()),
                    KeyColorOption("mint", "薄荷绿", 0xffd2efe5.toInt(), 0xff20473d.toInt()),
                    KeyColorOption("sage", "青苔绿", 0xffd9e7cf.toInt(), 0xff2f462d.toInt()),
                    KeyColorOption("sakura", "樱花粉", 0xfff8dce5.toInt(), 0xff542f3e.toInt()),
                    KeyColorOption("lavender", "丁香紫", 0xffe6dcf8.toInt(), 0xff40305a.toInt()),
                    KeyColorOption("apricot", "暖杏橙", 0xfff9e1ca.toInt(), 0xff563a24.toInt()),
                    KeyColorOption("graphite", "炭墨灰", 0xff47505d.toInt(), 0xff171a20.toInt()),
                )
            )

        @JvmStatic
        fun keyColorOption(id: String): KeyColorOption {
            for (option in KEY_COLOR_OPTIONS) {
                if (option.id == id) return option
            }
            return KEY_COLOR_OPTIONS[0]
        }

        @JvmStatic
        fun selectedKeyColor(preferences: SharedPreferences, prefKey: String): KeyColorOption =
            keyColorOption(preferences.getString(prefKey, KEY_COLOR_SKIN) ?: KEY_COLOR_SKIN)

        @JvmField
        val SKINS: List<Skin> =
            Collections.unmodifiableList(
                Arrays.asList(
                    Skin("cloud", "云瓷白", "微悬浮", STYLE_FLOAT,
                        intArrayOf(0xffeceef2.toInt(), 0xffffffff.toInt(), 0xffd9dee7.toInt(), 0xff3864d9.toInt(), 0xff20242c.toInt()),
                        intArrayOf(0xff141518.toInt(), 0xff303237.toInt(), 0xff23252a.toInt(), 0xff89a8ff.toInt(), 0xfff1f2f5.toInt())),
                    Skin("moon", "月岩黑", "柔和平面", STYLE_SOFT_FLAT,
                        intArrayOf(0xffe6e7ea.toInt(), 0xfffafafa.toInt(), 0xffd1d3d9.toInt(), 0xff445b93.toInt(), 0xff20242c.toInt()),
                        intArrayOf(0xff141518.toInt(), 0xff303237.toInt(), 0xff23252a.toInt(), 0xff89a8ff.toInt(), 0xfff1f2f5.toInt())),
                    Skin("cream", "奶油杏", "柔光陶瓷", STYLE_CERAMIC,
                        intArrayOf(0xffefe8de.toInt(), 0xfffffcf5.toInt(), 0xffe3d7c8.toInt(), 0xffa65a37.toInt(), 0xff382d29.toInt()),
                        intArrayOf(0xff231e1b.toInt(), 0xff443933.toInt(), 0xff362c27.toInt(), 0xffffab80.toInt(), 0xfffff5e8.toInt())),
                    Skin("celadon", "青瓷绿", "微悬浮", STYLE_FLOAT,
                        intArrayOf(0xffe3ede8.toInt(), 0xfff9fffc.toInt(), 0xffcddfd6.toInt(), 0xff28765b.toInt(), 0xff20362c.toInt()),
                        intArrayOf(0xff14231d.toInt(), 0xff2b4036.toInt(), 0xff20332a.toInt(), 0xff8ddab3.toInt(), 0xffecfff6.toInt())),
                    Skin("rose_mist", "樱花粉", "柔光陶瓷", STYLE_CERAMIC,
                        intArrayOf(0xfff5e8ed.toInt(), 0xfffffbfd.toInt(), 0xffebd3de.toInt(), 0xffb44270.toInt(), 0xff422836.toInt()),
                        intArrayOf(0xff291d24.toInt(), 0xff49323e.toInt(), 0xff392631.toInt(), 0xffffa6cc.toInt(), 0xffffeef6.toInt())),
                    Skin("mist_sky", "雾霾蓝", "柔和平面", STYLE_SOFT_FLAT,
                        intArrayOf(0xffe2eaf4.toInt(), 0xfff9fcff.toInt(), 0xffcbd9ec.toInt(), 0xff365fa5.toInt(), 0xff1e3047.toInt()),
                        intArrayOf(0xff17202e.toInt(), 0xff2d4056.toInt(), 0xff213246.toInt(), 0xffa0c5ff.toInt(), 0xfff2f8ff.toInt())),
                    Skin("taro", "香芋紫", "通透玻璃", STYLE_GLASS,
                        intArrayOf(0xffece8f5.toInt(), 0xfffdfbff.toInt(), 0xffddd5ed.toInt(), 0xff7352b5.toInt(), 0xff30283f.toInt()),
                        intArrayOf(0xff221c30.toInt(), 0xff3c344e.toInt(), 0xff302840.toInt(), 0xffcfb4ff.toInt(), 0xfffaf3ff.toInt())),
                    Skin("pencil", "石墨灰", "方圆机械", STYLE_MECHANICAL,
                        intArrayOf(0xffe5e7ea.toInt(), 0xfff7f8fa.toInt(), 0xffcfd3db.toInt(), 0xff475a7b.toInt(), 0xff21232a.toInt()),
                        intArrayOf(0xff242628.toInt(), 0xff3b3e42.toInt(), 0xff303236.toInt(), 0xffb5c9e8.toInt(), 0xfff1f3f5.toInt())),
                    Skin(
                        SKIN_IOS_WARM,
                        "温润立体",
                        "iOS / 微信键帽风",
                        STYLE_SCULPTED,
                        intArrayOf(
                            0xffe9e5e0.toInt(),
                            0xfffffdfa.toInt(),
                            0xffd6cfc7.toInt(),
                            0xff2465c4.toInt(),
                            0xff28252a.toInt(),
                        ),
                        intArrayOf(
                            0xff211f23.toInt(),
                            0xff434047.toInt(),
                            0xff2c292f.toInt(),
                            0xff88b7ff.toInt(),
                            0xfff8f3ee.toInt(),
                        ),
                    ),
                    Skin(
                        SKIN_MATERIAL_YOU,
                        "柔和极简",
                        (if (Build.VERSION.SDK_INT >= 31) "Material You 动态取色" else "Gboard 柔和极简风"),
                        STYLE_SOFT_FLAT,
                        intArrayOf(
                            0xffedf1f8.toInt(),
                            0xffffffff.toInt(),
                            0xffd7e2f5.toInt(),
                            0xff2b62d6.toInt(),
                            0xff1b2330.toInt(),
                        ),
                        intArrayOf(
                            0xff13161c.toInt(),
                            0xff252a35.toInt(),
                            0xff313a4b.toInt(),
                            0xff8ab4f8.toInt(),
                            0xffeef2f9.toInt(),
                        ),
                    ),
                    original("system", "默认蓝", 0xff3478f6.toInt(), 0xff6ea4ff.toInt()),
                    original("ocean", "海洋蓝", 0xff237bc4.toInt(), 0xff6cb8f6.toInt()),
                    original("mint", "薄荷绿", 0xff159570.toInt(), 0xff5cd6b0.toInt()),
                    original("violet", "优雅紫", 0xff7657d9.toInt(), 0xffb49bff.toInt()),
                    Skin(
                        "classic_bw",
                        "黑白经典",
                        intArrayOf(
                            0xffe9e9e9.toInt(),
                            0xffffffff.toInt(),
                            0xffd6d6d6.toInt(),
                            0xff303030.toInt(),
                            0xff202020.toInt(),
                        ),
                        intArrayOf(
                            0xff121212.toInt(),
                            0xff292929.toInt(),
                            0xff414141.toInt(),
                            0xfff0f0f0.toInt(),
                            0xfff5f5f5.toInt(),
                        ),
                    ),
                    Skin(
                        "legacy_cream",
                        "奶油米白",
                        intArrayOf(
                            0xffeee7d8.toInt(),
                            0xfffffcf4.toInt(),
                            0xffe0d4bc.toInt(),
                            0xff80602f.toInt(),
                            0xff453b2e.toInt(),
                        ),
                        intArrayOf(
                            0xff242119.toInt(),
                            0xff373126.toInt(),
                            0xff4b4131.toInt(),
                            0xffe9c98b.toInt(),
                            0xfffff4df.toInt(),
                        ),
                    ),
                    Skin(
                        "coffee",
                        "复古咖啡",
                        intArrayOf(
                            0xffe6d8cc.toInt(),
                            0xfffaf3eb.toInt(),
                            0xffd3b9a3.toInt(),
                            0xff7c4930.toInt(),
                            0xff49342b.toInt(),
                        ),
                        intArrayOf(
                            0xff261d19.toInt(),
                            0xff3b2d26.toInt(),
                            0xff543e32.toInt(),
                            0xffe5b48e.toInt(),
                            0xfffaf0e6.toInt(),
                        ),
                    ),
                    Skin(
                        "sakura",
                        "樱花粉 · 经典",
                        intArrayOf(
                            0xfff7e6eb.toInt(),
                            0xfffff9fb.toInt(),
                            0xffefcbd7.toInt(),
                            0xffa83f68.toInt(),
                            0xff52313e.toInt(),
                        ),
                        intArrayOf(
                            0xff2a1d24.toInt(),
                            0xff402c36.toInt(),
                            0xff593b49.toInt(),
                            0xffffa8c7.toInt(),
                            0xffffedf3.toInt(),
                        ),
                    ),
                    Skin(
                        "burgundy",
                        "经典酒红",
                        intArrayOf(
                            0xffeadde0.toInt(),
                            0xfffff7f8.toInt(),
                            0xffd7b5bd.toInt(),
                            0xff8a2840.toInt(),
                            0xff4c2631.toInt(),
                        ),
                        intArrayOf(
                            0xff29171d.toInt(),
                            0xff43232d.toInt(),
                            0xff603340.toInt(),
                            0xffffa3b7.toInt(),
                            0xffffedf1.toInt(),
                        ),
                    ),
                    Skin(
                        "forest",
                        "森林绿",
                        intArrayOf(
                            0xffdfe9df.toInt(),
                            0xfff7fcf5.toInt(),
                            0xffbdd1bd.toInt(),
                            0xff2d6542.toInt(),
                            0xff293f30.toInt(),
                        ),
                        intArrayOf(
                            0xff18241c.toInt(),
                            0xff26392c.toInt(),
                            0xff38523e.toInt(),
                            0xffa0d6aa.toInt(),
                            0xffedf7ec.toInt(),
                        ),
                    ),
                    Skin(
                        "navy",
                        "经典藏蓝",
                        intArrayOf(
                            0xffdfe5ef.toInt(),
                            0xfff8faff.toInt(),
                            0xffbfccdf.toInt(),
                            0xff284d80.toInt(),
                            0xff26364e.toInt(),
                        ),
                        intArrayOf(
                            0xff152032.toInt(),
                            0xff253550.toInt(),
                            0xff364d70.toInt(),
                            0xffa9c8ff.toInt(),
                            0xffedf3ff.toInt(),
                        ),
                    ),
                    Skin(
                        "graphite",
                        "石墨灰 · 经典",
                        intArrayOf(
                            0xffdfe3e6.toInt(),
                            0xfff4f6f7.toInt(),
                            0xffbcc4cb.toInt(),
                            0xff45576a.toInt(),
                            0xff28333d.toInt(),
                        ),
                        intArrayOf(
                            0xff1c2228.toInt(),
                            0xff303a43.toInt(),
                            0xff46535f.toInt(),
                            0xffb8d2e8.toInt(),
                            0xffeef3f7.toInt(),
                        ),
                    ),
                    Skin(
                        "amber",
                        "琥珀橙",
                        intArrayOf(
                            0xfff6e5d3.toInt(),
                            0xfffff9f0.toInt(),
                            0xffefc69c.toInt(),
                            0xff99501b.toInt(),
                            0xff513921.toInt(),
                        ),
                        intArrayOf(
                            0xff2b2017.toInt(),
                            0xff433123.toInt(),
                            0xff5e452f.toInt(),
                            0xffffc084.toInt(),
                            0xfffff2e0.toInt(),
                        ),
                    ),
                    Skin(
                        "lavender",
                        "薰衣草",
                        intArrayOf(
                            0xffeae4f2.toInt(),
                            0xfffdfaff.toInt(),
                            0xffd3c4e3.toInt(),
                            0xff725092.toInt(),
                            0xff40334c.toInt(),
                        ),
                        intArrayOf(
                            0xff241c2d.toInt(),
                            0xff382b46.toInt(),
                            0xff50405f.toInt(),
                            0xffd4b6f3.toInt(),
                            0xfff6edff.toInt(),
                        ),
                    ),
                    Skin(
                        "peach",
                        "蜜桃珊瑚",
                        intArrayOf(
                            0xfff9e4dd.toInt(),
                            0xfffffaf7.toInt(),
                            0xfff0c4b5.toInt(),
                            0xffad4d3d.toInt(),
                            0xff53352e.toInt(),
                        ),
                        intArrayOf(
                            0xff2d1e1a.toInt(),
                            0xff452e28.toInt(),
                            0xff62443a.toInt(),
                            0xffffb5a1.toInt(),
                            0xfffff0e9.toInt(),
                        ),
                    ),
                    Skin(
                        "lemon",
                        "柠檬黄",
                        intArrayOf(
                            0xfff2edcf.toInt(),
                            0xfffffef2.toInt(),
                            0xffe2d99e.toInt(),
                            0xff78620b.toInt(),
                            0xff453e21.toInt(),
                        ),
                        intArrayOf(
                            0xff292616.toInt(),
                            0xff403b22.toInt(),
                            0xff5a5330.toInt(),
                            0xffe8d671.toInt(),
                            0xfffaf5db.toInt(),
                        ),
                    ),
                    Skin(
                        "sky",
                        "晴空蓝",
                        intArrayOf(
                            0xffdceef7.toInt(),
                            0xfff7fcff.toInt(),
                            0xffb7d9ea.toInt(),
                            0xff226887.toInt(),
                            0xff29424e.toInt(),
                        ),
                        intArrayOf(
                            0xff17262e.toInt(),
                            0xff253d49.toInt(),
                            0xff365564.toInt(),
                            0xff9cd8f2.toInt(),
                            0xffeaf8ff.toInt(),
                        ),
                    ),
                    Skin(
                        "teal",
                        "孔雀青",
                        intArrayOf(
                            0xffd9ece9.toInt(),
                            0xfff5fffc.toInt(),
                            0xffafd7d0.toInt(),
                            0xff126e65.toInt(),
                            0xff26433f.toInt(),
                        ),
                        intArrayOf(
                            0xff162927.toInt(),
                            0xff233f3b.toInt(),
                            0xff335953.toInt(),
                            0xff8adbd0.toInt(),
                            0xffe8faf5.toInt(),
                        ),
                    ),
                    Skin(
                        "olive",
                        "橄榄绿",
                        intArrayOf(
                            0xffe9ebd9.toInt(),
                            0xfffbfdf3.toInt(),
                            0xffd1d8b2.toInt(),
                            0xff596d2d.toInt(),
                            0xff3a422b.toInt(),
                        ),
                        intArrayOf(
                            0xff222719.toInt(),
                            0xff363e29.toInt(),
                            0xff4d573b.toInt(),
                            0xffc2da91.toInt(),
                            0xfff1f8e4.toInt(),
                        ),
                    ),
                    Skin(
                        "rose",
                        "玫瑰豆沙",
                        intArrayOf(
                            0xfff0e2e2.toInt(),
                            0xfffff9f8.toInt(),
                            0xffddc0c1.toInt(),
                            0xff98545d.toInt(),
                            0xff4d3437.toInt(),
                        ),
                        intArrayOf(
                            0xff2b1e21.toInt(),
                            0xff422e32.toInt(),
                            0xff5c4247.toInt(),
                            0xffedb0b9.toInt(),
                            0xffffeff0.toInt(),
                        ),
                    ),
                    Skin(
                        "plum",
                        "暮色梅紫",
                        intArrayOf(
                            0xffece0eb.toInt(),
                            0xfffff8fe.toInt(),
                            0xffd7bfd4.toInt(),
                            0xff824d7b.toInt(),
                            0xff483349.toInt(),
                        ),
                        intArrayOf(
                            0xff291b29.toInt(),
                            0xff402b40.toInt(),
                            0xff5a3e59.toInt(),
                            0xffedb4e2.toInt(),
                            0xffffeeff.toInt(),
                        ),
                    ),
                    Skin(
                        "sand",
                        "沙漠暖棕",
                        intArrayOf(
                            0xffeee2cf.toInt(),
                            0xfffffaf1.toInt(),
                            0xffdac5a5.toInt(),
                            0xff86603a.toInt(),
                            0xff493b2c.toInt(),
                        ),
                        intArrayOf(
                            0xff292219.toInt(),
                            0xff403428.toInt(),
                            0xff594936.toInt(),
                            0xffe7c397.toInt(),
                            0xfffff2e1.toInt(),
                        ),
                    ),
                    Skin(
                        "slate",
                        "雾霭青灰",
                        intArrayOf(
                            0xffdfe9e9.toInt(),
                            0xfff7fbfb.toInt(),
                            0xffbfd0d1.toInt(),
                            0xff46696c.toInt(),
                            0xff304143.toInt(),
                        ),
                        intArrayOf(
                            0xff1b2627.toInt(),
                            0xff2c3c3d.toInt(),
                            0xff405556.toInt(),
                            0xffafd4d4.toInt(),
                            0xffedf8f7.toInt(),
                        ),
                    ),
                )
            )

        private fun original(id: String, label: String, lightAccent: Int, darkAccent: Int): Skin {
            return Skin(
                id,
                label,
                intArrayOf(
                    0xffeef0f5.toInt(),
                    0xffffffff.toInt(),
                    0xffdfe4ed.toInt(),
                    lightAccent,
                    0xff30343b.toInt(),
                ),
                intArrayOf(
                    0xff17191d.toInt(),
                    0xff343941.toInt(),
                    0xff4a515c.toInt(),
                    darkAccent,
                    0xffffffff.toInt(),
                ),
            )
        }

        @JvmStatic
        fun skin(id: String): Skin {
            for (skin in SKINS) if (skin.id == id) return skin
            return SKINS[0]
        }

        @JvmStatic
        fun selectedSkin(preferences: SharedPreferences): Skin =
            skin(preferences.getString(PREF_SKIN, "cloud") ?: "cloud")

        @JvmStatic
        fun keyStyle(preferences: SharedPreferences, skin: Skin): String {
            val fallback: String =
                (if (skin.preferredStyle == null) STYLE_SCULPTED else skin.preferredStyle)
            return normalizeKeyStyle(preferences.getString(PREF_KEY_STYLE, fallback) ?: fallback)
        }

        @JvmStatic
        fun normalizeKeyStyle(value: String): String {
            if (value in listOf(STYLE_FLOAT, STYLE_CERAMIC, STYLE_GLASS, STYLE_MECHANICAL)) return value
            if ((STYLE_SOFT_FLAT == value) || (STYLE_BORDERLESS == value)) return value
            return STYLE_SCULPTED
        }

        @JvmStatic
        fun normalizeKeyWeight(value: Int): Int {
            if (value <= 420) return 400
            if (value >= 580) return 600
            return 500
        }

        @JvmStatic
        fun preview(c: Context, dark: Boolean): KeyboardTheme {
            val p = SettingsRepository.preferences(c)
            return forSkin(c, selectedSkin(p), dark, p.getBoolean("high_contrast", false), null, true, true)
        }

        @JvmStatic
        fun from(c: Context, dark: Boolean): KeyboardTheme {
            val p: SharedPreferences = SettingsRepository.preferences(c)
            return forSkin(
                c,
                selectedSkin(p),
                resolveDark(c),
                p.getBoolean("high_contrast", false),
                null,
                true,
                true,
            )
        }

        @JvmStatic
        fun appearanceMode(preferences: SharedPreferences): String {
            val legacy: String =
                (if (preferences.contains("dark"))
                    ((if (preferences.getBoolean("dark", false)) "dark" else "light"))
                else "system")
            return preferences.getString("appearance_mode", legacy) ?: legacy
        }

        @JvmStatic
        fun resolveDark(c: Context): Boolean {
            val mode: String = appearanceMode(SettingsRepository.preferences(c))
            return ("dark" == mode) ||
                ("system" == mode) &&
                    ((c.resources.getConfiguration().uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK)) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
        }

        @JvmStatic
        fun forSkinPreview(
            c: Context,
            skin: Skin,
            dark: Boolean,
            styleOverride: String?,
        ): KeyboardTheme = forSkin(c, skin, dark, false, styleOverride, false, false)

        private fun forSkin(
            c: Context,
            selected: Skin,
            dark: Boolean,
            highContrast: Boolean,
            styleOverride: String?,
            allowCustomBg: Boolean,
            allowCustomKeyColors: Boolean,
        ): KeyboardTheme {
            val p: SharedPreferences = SettingsRepository.preferences(c)
            val tablet = KeyboardPlacement.pad(c)
            val padColors = tablet && selected.id == "cloud" && p.getBoolean("pad_palette",true)
            val resolved: IntArray = if (!padColors) resolveColors(c, selected, dark)
                else if (dark) intArrayOf(0xff15161a.toInt(),0xff303238.toInt(),0xff24262b.toInt(),0xff89a8ff.toInt(),0xfff2f3f5.toInt())
                else intArrayOf(0xffe8ebf0.toInt(),0xffffffff.toInt(),0xffd6dce5.toInt(),0xff3864d9.toInt(),0xff20242c.toInt())
            val colors: IntArray =
                (if (highContrast)
                    ((if (dark)
                        intArrayOf(
                            0xff000000.toInt(),
                            0xff202020.toInt(),
                            0xff555555.toInt(),
                            0xff8dbbff.toInt(),
                            0xffffffff.toInt(),
                        )
                    else
                        intArrayOf(
                            0xffffffff.toInt(),
                            0xffffffff.toInt(),
                            0xffdddddd.toInt(),
                            0xff005fcc.toInt(),
                            0xff000000.toInt(),
                        )))
                else resolved.clone())
            var customLetter: Boolean = false
            var customFunction: Boolean = false
            if (allowCustomKeyColors && !highContrast) {
                val letterOption: KeyColorOption = selectedKeyColor(p, PREF_LETTER_COLOR)
                if (KEY_COLOR_SKIN != letterOption.id) {
                    colors[1] = letterOption.color(dark)
                    customLetter = true
                }
                val functionOption: KeyColorOption = selectedKeyColor(p, PREF_FUNCTION_COLOR)
                if (KEY_COLOR_SKIN != functionOption.id) {
                    colors[2] = functionOption.color(dark)
                    customFunction = true
                }
            }
            val customize = allowCustomKeyColors && !highContrast
            val automatic = p.getBoolean("auto_dark", true)
            fun override(index: Int): Int? {
                if (!customize || !p.getBoolean("custom_colors", false)) return null
                val name = "tone_$index"
                if (!p.contains(name)) return null
                val raw = p.getInt(name, 0)
                if (!dark || !automatic) return raw
                return when (index) {
                    0,1,2 -> mix(colors[index], raw, .14)
                    3,4,5 -> mix(raw, 0xffffffff.toInt(), .60)
                    else -> mix(colors[1], raw, .29)
                }
            }
            for (i in colors.indices) override(i)?.let {
                colors[i] = it
                if (i == 1) customLetter = true
                if (i == 2) customFunction = true
            }
            val style: String =
                (if (styleOverride != null) styleOverride else keyStyle(p, selected))
            val weight: Int = SettingsRepository.integer(p, "key_weight", DEFAULT_KEY_WEIGHT)
            val customBg: Boolean =
                allowCustomBg && !highContrast && KeyboardBackgroundStore.isActive(c)
            val bgDim: Int = KeyboardBackgroundStore.dimPercent(p)
            return KeyboardTheme(
                selected.id,
                colors[0],
                colors[1],
                colors[2],
                colors[3],
                colors[4],
                if (tablet) SettingsRepository.integer(p, "pad_radius", 11).toFloat() else SettingsRepository.integer(p, "key_radius", DEFAULT_RADIUS).toFloat(),
                if (tablet) SettingsRepository.integer(p, "pad_font", 24).toFloat() else SettingsRepository.integer(p, "key_font", 22).toFloat(),
                if (tablet) SettingsRepository.integer(p, "pad_gap", 3).toFloat() else SettingsRepository.integer(p, "key_gap", DEFAULT_GAP).toFloat(),
                dark,
                style,
                weight,
                customBg,
                bgDim,
                customLetter,
                customFunction,
            ).also { result ->
                result.tablet = tablet
                if (customize) {
                    result.hintOverride = override(5) ?: if (padColors) (if (dark) 0xffa4aab5.toInt() else 0xff657184.toInt()) else null
                    result.pressOverride = override(6)
                    result.autoText = !p.getBoolean("custom_colors", false) || p.getBoolean("auto_text", true)
                    for (name in effectDefaults.keys) result.adjust(name, SettingsRepository.integer(p, name, effectDefaults.getValue(name)))
                }
            }
        }

        private fun resolveColors(c: Context, selected: Skin, dark: Boolean): IntArray {
            if ((SKIN_MATERIAL_YOU == selected.id) && Build.VERSION.SDK_INT >= 31) {
                try {
                    if (dark) {
                        val n1_900: Int = c.getColor(android.R.color.system_neutral1_900)
                        val n2_800: Int = c.getColor(android.R.color.system_neutral2_800)
                        val n2_700: Int = c.getColor(android.R.color.system_neutral2_700)
                        val a2_700: Int = c.getColor(android.R.color.system_accent2_700)
                        val a1_200: Int = c.getColor(android.R.color.system_accent1_200)
                        val n1_50: Int = c.getColor(android.R.color.system_neutral1_50)
                        return intArrayOf(
                            mix(n1_900, 0xff0d0f13.toInt(), 0.25),
                            n2_800,
                            mix(n2_700, a2_700, 0.36),
                            a1_200,
                            n1_50,
                        )
                    } else {
                        val n2_50: Int = c.getColor(android.R.color.system_neutral2_50)
                        val n2_100: Int = c.getColor(android.R.color.system_neutral2_100)
                        val n1_0: Int = c.getColor(android.R.color.system_neutral1_0)
                        val a2_100: Int = c.getColor(android.R.color.system_accent2_100)
                        val a1_600: Int = c.getColor(android.R.color.system_accent1_600)
                        val n1_900: Int = c.getColor(android.R.color.system_neutral1_900)
                        return intArrayOf(
                            mix(n2_50, n2_100, 0.55),
                            n1_0,
                            mix(n2_100, a2_100, 0.50),
                            a1_600,
                            n1_900,
                        )
                    }
                } catch (ignored: Resources.NotFoundException) {
                    // Fall back to curated Material 3 tonal palette below.
                }
            }
            return (if (dark) selected.dark else selected.light)
        }

        private fun buildKeyTypeface(weight: Int): Typeface {
            if (Build.VERSION.SDK_INT >= 28) {
                return Typeface.create(Typeface.SANS_SERIF, weight, false)
            }
            if (weight >= 600) return Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (weight <= 400) return Typeface.create("sans-serif", Typeface.NORMAL)
            return Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        /** Retain the skin hue while bringing candidate text to at least 4.5:1. */
        @JvmStatic
        fun readableText(foreground: Int, surface: Int): Int {
            if (contrast(foreground, surface) >= 4.5) return foreground
            val target: Int =
                (if (contrast(0xff000000.toInt(), surface) >= contrast(0xffffffff.toInt(), surface))
                    0xff000000.toInt()
                else 0xffffffff.toInt())
            var low: Double = 0.0
            var high: Double = 1.0
            for (i in 0 until 12) {
                val middle: Double = (low + high) / 2
                if (contrast(mix(foreground, target, middle), surface) >= 4.5) high = middle
                else low = middle
            }
            return mix(foreground, target, high)
        }

        @JvmStatic
        fun withAlpha(color: Int, alpha: Int): Int =
            (((((alpha and 0xff)) shl 24)) or ((color and 0x00ffffff)))

        @JvmStatic
        fun mix(base: Int, overlay: Int, amount: Double): Int {
            val red: Int =
                (Math.round(
                        ((((base shr 16)) and 255)) * (1 - amount) +
                            ((((overlay shr 16)) and 255)) * amount
                    ))
                    .toInt()
            val green: Int =
                (Math.round(
                        ((((base shr 8)) and 255)) * (1 - amount) +
                            ((((overlay shr 8)) and 255)) * amount
                    ))
                    .toInt()
            val blue: Int =
                (Math.round(((base and 255)) * (1 - amount) + ((overlay and 255)) * amount)).toInt()
            return (((0xff000000.toInt() or ((red shl 16))) or ((green shl 8))) or blue)
        }

        val effectDefaults = mapOf("cap_shadow" to 50, "cap_depth" to 100, "cap_border" to 0,
            "cap_opacity" to 100, "cap_motion" to 100, "wall_blur" to 0, "wall_opacity" to 100)

        @JvmStatic
        fun contrast(first: Int, second: Int): Double {
            val a: Double = luminance(first)
            val b: Double = luminance(second)
            return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)
        }

        private fun luminance(color: Int): Double {
            return 0.2126 * linear((((color shr 16)) and 255)) +
                0.7152 * linear((((color shr 8)) and 255)) +
                0.0722 * linear((color and 255))
        }

        private fun linear(channel: Int): Double {
            val value: Double = channel / 255.0
            return (if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4))
        }
    }

    class KeyColorOption(
        @JvmField val id: String,
        @JvmField val label: String,
        @JvmField val light: Int,
        @JvmField val dark: Int,
    ) {
        fun color(isDark: Boolean): Int = (if (isDark) dark else light)
    }

    /** Palette order: canvas, letter keys, function keys, accent, text. */
    class Skin {
        @JvmField val id: String
        @JvmField val label: String
        @JvmField val subtitle: String
        @JvmField val preferredStyle: String?
        val light: IntArray
        val dark: IntArray

        constructor(
            id: String,
            label: String,
            light: IntArray,
            dark: IntArray,
        ) : this(id, label, "", null, light, dark) {}

        constructor(
            id: String,
            label: String,
            subtitle: String,
            preferredStyle: String?,
            light: IntArray,
            dark: IntArray,
        ) {
            this.id = id
            this.label = label
            this.subtitle = subtitle
            this.preferredStyle = preferredStyle
            this.light = light
            this.dark = dark
        }
    }

    var tablet = false
    var hintOverride: Int? = null
    var pressOverride: Int? = null
    var autoText = true
    var shadow = .5f
    var depth = 1f
    var border = 0f
    var opacity = 1f
    var motion = 1f
    var blur = 0
    var wallOpacity = 1f

    fun adjust(name: String, value: Int) {
        val proportion = value / 100f
        when (name) {
            "cap_shadow" -> shadow = proportion
            "cap_depth" -> depth = proportion
            "cap_border" -> border = proportion
            "cap_opacity" -> opacity = proportion
            "cap_motion" -> motion = proportion
            "wall_blur" -> blur = value
            "wall_opacity" -> wallOpacity = proportion
        }
    }

    @JvmField val background: Int
    @JvmField val key: Int
    @JvmField val function: Int
    @JvmField val accent: Int
    @JvmField val text: Int
    @JvmField val isDark: Boolean
    @JvmField val radius: Float
    @JvmField val font: Float
    @JvmField val gap: Float
    @JvmField val skinId: String
    @JvmField val keyStyle: String
    @JvmField val keyWeight: Int
    @JvmField val hasCustomBackground: Boolean
    @JvmField val hasCustomLetterColor: Boolean
    @JvmField val hasCustomFunctionColor: Boolean
    @JvmField val customBgDim: Int
    @JvmField val topDivider: Int
    @JvmField val toolbarIcon: Int
    @JvmField val keyShadow: Int
    @JvmField val keyHighlight: Int
    @JvmField val keyBorder: Int
    @JvmField val accentForeground: Int
    @JvmField val accentPressed: Int
    @JvmField val accentShadow: Int
    @JvmField val keySurface: Int
    @JvmField val functionSurface: Int
    @JvmField val candidateHighlight: Int
    @JvmField val candidatePressedBackground: Int
    @JvmField val candidateChipBackground: Int
    @JvmField val candidateChipText: Int
    private val keyText: Int
    private val functionText: Int
    private val spaceText: Int
    private val candidatePrimaryText: Int
    private val candidateRegularText: Int
    private val candidatePressedPrimaryText: Int
    private val candidatePressedText: Int
    private val keyTypeface: Typeface
    @JvmField val actionTypeface: Typeface
    @JvmField val accentTextColors: ColorStateList

    private constructor(
        skinId: String,
        b: Int,
        k: Int,
        f: Int,
        a: Int,
        t: Int,
        r: Float,
        fs: Float,
        g: Float,
        dark: Boolean,
        style: String,
        weight: Int,
        customBg: Boolean,
        bgDim: Int,
        customLetterColor: Boolean,
        customFunctionColor: Boolean,
    ) {
        this.skinId = skinId
        background = b
        key = k
        function = f
        accent = a
        text = t
        radius = r
        font = fs
        gap = g
        isDark = dark
        keyStyle = normalizeKeyStyle(style)
        keyWeight = normalizeKeyWeight(weight)
        hasCustomBackground = customBg
        hasCustomLetterColor = customLetterColor
        hasCustomFunctionColor = customFunctionColor
        customBgDim = bgDim
        topDivider =
            withAlpha(
                (if (dark) 0xffffffff.toInt() else 0xff000000.toInt()),
                (if (dark) 0x16 else 0x12),
            )
        toolbarIcon = withAlpha(text, (if (dark) 0xcc else 0xbf))
        keyShadow =
            (if (dark) mix(b, 0xff000000.toInt(), 0.58) else mix(b, 0xff0f172a.toInt(), 0.24))
        keyHighlight = withAlpha(0xffffffff.toInt(), (if (dark) 0x14 else 0x80))
        keyBorder =
            withAlpha(
                (if (dark) 0xffffffff.toInt() else 0xff0f172a.toInt()),
                (if (dark) 0x14 else 0x10),
            )
        accentForeground =
            (if (accent == 0xff89a8ff.toInt()) 0xff102653.toInt() else if (contrast(0xffffffff.toInt(), accent) >= 4.5) 0xffffffff.toInt()
            else readableText(0xff141820.toInt(), accent))
        accentPressed =
            (if (dark) mix(accent, 0xffffffff.toInt(), 0.14)
            else mix(accent, 0xff000000.toInt(), 0.14))
        accentTextColors =
            ColorStateList(
                arrayOf<IntArray>(intArrayOf(android.R.attr.state_pressed), IntArray(0)),
                intArrayOf(readableText(accentForeground, accentPressed), accentForeground),
            )
        accentShadow = mix(accent, 0xff000000.toInt(), (if (dark) 0.36 else 0.28))
        keySurface = (if (customBg) withAlpha(key, (if (dark) 0xd2 else 0xdc)) else key)
        functionSurface =
            (if (customBg) withAlpha(function, (if (dark) 0xc2 else 0xc8)) else function)
        val letterBackground: Int = (if (isBorderless() && !customLetterColor) background else key)
        val controlBackground: Int =
            (if (isBorderless() && !customFunctionColor)
                mix(background, function, (if (dark) 0.38 else 0.35))
            else function)
        keyText = readableText(text, letterBackground)
        functionText = readableText(text, controlBackground)
        spaceText = readableText(mix(keyText, letterBackground, 0.24), letterBackground)
        candidateHighlight = background
        candidatePressedBackground = mix(background, accent, (if (dark) 0.24 else 0.12))
        candidateChipBackground = mix(background, accent, (if (dark) 0.20 else 0.11))
        candidateChipText = readableText(accent, candidateChipBackground)
        candidatePrimaryText = readableText(if (accent == 0xff3864d9.toInt()) 0xff315dcc.toInt() else accent, candidateHighlight)
        candidateRegularText = readableText(text, background)
        candidatePressedPrimaryText = readableText(accent, candidatePressedBackground)
        candidatePressedText = readableText(text, candidatePressedBackground)
        keyTypeface = buildKeyTypeface(keyWeight)
        actionTypeface = Typeface.create(keyTypeface, Typeface.BOLD)
    }

    fun keyTypeface(): Typeface = keyTypeface

    fun isSculpted(): Boolean = (STYLE_SCULPTED == keyStyle)

    fun isSoftFlat(): Boolean = (STYLE_SOFT_FLAT == keyStyle)

    fun isBorderless(): Boolean = (STYLE_BORDERLESS == keyStyle)

    fun keyForeground(functionKey: Boolean, spaceKey: Boolean): Int =
        (if (!autoText) text else if (spaceKey) spaceText else (if (functionKey) functionText else keyText))

    fun keySecondaryForeground(functionKey: Boolean, spaceKey: Boolean): Int =
        if (hintOverride != null) (if (autoText) readableText(hintOverride!!, if (functionKey) function else key) else hintOverride!!)
        else if (skinId == "cloud" && !functionKey && !hasCustomLetterColor && !hasCustomBackground &&
            background == (if (isDark) 0xff141518.toInt() else 0xffeceef2.toInt()))
            (if (isDark) 0xffa1a7b3.toInt() else 0xff677487.toInt())
        else withAlpha(keyForeground(functionKey, spaceKey), (if (isDark) 0x9c else 0x8a))

    fun wallpaperDim(dim: Int): Int = 100 - ((100 - dim) * wallOpacity).toInt()

    fun emphasizedBackground(): Int = accent

    fun candidateBackground(first: Boolean): Int = (if (first) candidateHighlight else background)

    fun candidateForeground(first: Boolean, pressed: Boolean): Int {
        return (if (pressed) ((if (first) candidatePressedPrimaryText else candidatePressedText))
        else ((if (first) candidatePrimaryText else candidateRegularText)))
    }
}
