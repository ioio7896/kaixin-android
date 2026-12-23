package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import kotlin.math.roundToInt

/** Window and keyboard geometry. Respect both the configuration and the current window bounds. */
internal object KeyboardPlacement {
    const val PREF_HARDWARE_COMPACT = "hw_keyboard_hide_soft"

    private fun available(context: Context, horizontal: Boolean): Int {
        val config = context.resources.configuration
        val configured = (if (horizontal) config.screenWidthDp else config.screenHeightDp).coerceAtLeast(1)
        if (Build.VERSION.SDK_INT < 30) return configured
        val bounds = context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
            ?: return configured
        val pixels = if (horizontal) bounds.width() else bounds.height()
        val measured = (pixels / context.resources.displayMetrics.density.coerceAtLeast(0.5f)).roundToInt()
        return if (measured > 0) minOf(configured, measured) else configured
    }

    @JvmStatic fun availableWidthDp(c: Context) = available(c, true)
    @JvmStatic fun availableHeightDp(c: Context) = available(c, false)
    @JvmStatic fun isTabletWidth(c: Context) = availableWidthDp(c) >= 600
    @JvmStatic fun landscape(c: Context) = c.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    @JvmStatic fun axis(c: Context) = if (landscape(c)) "landscape" else "portrait"

    @JvmStatic fun hardwareKeyboardConnected(c: Context): Boolean {
        val config = c.resources.configuration
        return (config.keyboard == Configuration.KEYBOARD_QWERTY || config.keyboard == Configuration.KEYBOARD_12KEY) &&
            config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    }

    @JvmStatic fun hardwareCompactBar(c: Context, p: SharedPreferences) =
        hardwareKeyboardConnected(c) && p.getBoolean("hw_keyboard_enabled", true) &&
            p.getBoolean(PREF_HARDWARE_COMPACT, pad(c))

    @JvmStatic fun pad(c: Context): Boolean {
        if (!isTabletWidth(c)) return false
        if (c.resources.configuration.smallestScreenWidthDp >= 600) return true
        if (Build.VERSION.SDK_INT < 30) return false
        val bounds = c.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return false
        return minOf(bounds.width(),bounds.height()) >= 600 * c.resources.displayMetrics.density
    }
    @JvmStatic fun profile(c: Context): String {
        val config = c.resources.configuration
        if (Build.VERSION.SDK_INT >= 30) {
            val windows = c.getSystemService(WindowManager::class.java)
            if (windows != null && (windows.currentWindowMetrics.bounds.width() < windows.maximumWindowMetrics.bounds.width() * .92f || windows.currentWindowMetrics.bounds.height() < windows.maximumWindowMetrics.bounds.height() * .92f)) return "window"
        }
        return if (isTabletWidth(c) && config.smallestScreenWidthDp > availableWidthDp(c) + 32) "window" else axis(c)
    }
    @JvmStatic fun preset(c: Context, p: SharedPreferences): String {
        val value = p.getString("tablet_preset_" + profile(c), "legacy") ?: "legacy"
        return if (!isTabletWidth(c) && value in listOf("split","pc","compact")) "legacy" else value
    }

    @JvmStatic fun floating(c: Context, p: SharedPreferences) = when (preset(c, p)) {
        "legacy" -> p.getBoolean("floating", false)
        "floating" -> true
        else -> false
    }

    private fun compactNine(c: Context) = c is OfflineImeService && c.compactNineLayout() && isTabletWidth(c)

    @JvmStatic fun side(p: SharedPreferences): String {
        val default = if (p.getBoolean("one_hand", false)) "right" else "off"
        return p.getString("one_hand_side", default)?.takeIf { it == "left" || it == "right" } ?: "off"
    }

    @JvmStatic fun side(c: Context, p: SharedPreferences): String = when (val preset = preset(c, p)) {
        "legacy" -> {
            val configured = side(p)
            if (configured == "off" && !p.getBoolean("floating", false) &&
                !p.getBoolean("split_keyboard", false) && compactNine(c)) "right" else configured
        }
        "split" -> if (compactNine(c)) "right" else "off"
        "left", "right" -> preset
        else -> "off"
    }

    @JvmStatic fun defaultHeight(c: Context): Int {
        val tablet = pad(c)
        return when {
            tablet -> PadRules.height(availableWidthDp(c),landscape(c))
            landscape(c) -> 220
            else -> KeyboardSizing.DEFAULT_HEIGHT
        }
    }

    private fun SharedPreferences.floatingSize(c: Context, dimension: String, fallback: Int): Int {
        val key = "floating_" + dimension
        val legacy = SettingsRepository.integer(this, key, fallback)
        return SettingsRepository.integer(this, key + "_" + profile(c), legacy)
    }

    @JvmStatic fun height(c: Context, p: SharedPreferences): Int {
        val wide = landscape(c)
        val height = when {
            pad(c) && p.contains("pad_height_" + profile(c)) -> SettingsRepository.integer(p, "pad_height_" + profile(c), defaultHeight(c))
            wide -> SettingsRepository.integer(p, "key_height_landscape", defaultHeight(c))
            p.contains("key_height") -> KeyboardSizing.height(p)
            else -> defaultHeight(c)
        }
        val requested = if (floating(c, p)) p.floatingSize(c, "height", height) else height
        return KeyboardSizing.panelHeight(availableHeightDp(c), requested, wide)
    }

    @JvmStatic fun tabletWidthMode(p: SharedPreferences) =
        p.getString("tablet_width_mode", "standard")?.takeIf { it == "compact" || it == "full" } ?: "standard"

    @JvmStatic fun tabletEdgeMargin(c: Context, p: SharedPreferences): Int {
        if (!isTabletWidth(c) || floating(c, p) || side(c, p) != "off") return 0
        return SettingsRepository.integer(p, "tablet_edge_margin", 0).coerceIn(0, 32)
    }

    @JvmStatic fun width(c: Context, p: SharedPreferences): Int {
        val screen = availableWidthDp(c)
        if (floating(c, p)) return KeyboardSizing.panelWidth(screen, p.floatingSize(c, "width", 340))
        if (side(c, p) != "off") {
            val requested = screen * SettingsRepository.integer(p, "one_hand_width", 80) / 100
            val maxWidth = if (screen < 600) screen else if (compactNine(c)) 440 else 560
            return KeyboardSizing.panelWidth(screen, minOf(requested, maxWidth))
        }
        if (compactNine(c)) return minOf(440, screen)
        if (screen < 600) return if (landscape(c)) minOf(680, screen) else screen
        val mode = preset(c, p)
        if (mode == "split" || (mode == "legacy" && p.getBoolean("split_keyboard", false))) return screen
        if (mode == "compact") return minOf(720, screen)
        if (mode == "pc" && !p.contains("pad_width_"+profile(c))) return minOf(screen,1100)
        if (pad(c) && p.contains("pad_width_" + profile(c))) {
            return (screen * SettingsRepository.integer(p,"pad_width_"+profile(c),90) / 100).coerceIn(600,screen)
        }
        return when (tabletWidthMode(p)) {
            "full" -> screen
            "compact" -> minOf(720, screen)
            else -> minOf(860, screen)
        }
    }

    @JvmStatic fun split(c: Context, p: SharedPreferences): Boolean {
        val requested = when (preset(c, p)) {
            "legacy" -> p.getBoolean("split_keyboard", false)
            "split" -> true
            else -> false
        }
        return requested && !compactNine(c) && width(c, p) >= 600
    }

    @JvmStatic fun splitGap(p: SharedPreferences) =
        SettingsRepository.integer(p, "split_gap", 2).coerceIn(1, 4).toFloat()

    @JvmStatic fun splitCenterPanel(c: Context, p: SharedPreferences): String {
        if (!split(c, p) || width(c, p) < 680) return "empty"
        return p.getString("split_center_panel", "empty")?.takeIf { it == "numpad" || it == "edit" || it == "arrows" || it == "trackpad" } ?: "empty"
    }

    @JvmStatic fun candidates(c: Context, p: SharedPreferences): Int {
        val width = width(c,p)
        return if (width >= 600 && pad(c) && p.getBoolean("pad_auto_candidates",true))
            (width / 78).coerceIn(7,15)
        else CandidatePaging.pageSize(SettingsRepository.integer(p,"candidate_count",6))
    }

    @JvmStatic fun tabletPcLayout(c: Context, p: SharedPreferences) =
        pad(c) && !floating(c, p) && side(c, p) == "off" &&
            !split(c, p) && preset(c,p) !in listOf("compact","center") && (preset(c,p) == "pc" || p.getBoolean("tablet_pc_layout", true))
}
