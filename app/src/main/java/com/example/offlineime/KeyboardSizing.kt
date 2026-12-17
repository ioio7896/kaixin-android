package com.example.offlineime

import android.content.SharedPreferences
import android.view.View.MeasureSpec
import kotlin.math.roundToInt

/** Dimensions in dp shared by the settings slider and native keyboard views. */
internal object KeyboardSizing {
    const val DEFAULT_HEIGHT = 260
    const val MIN_HEIGHT = 240
    const val MAX_HEIGHT = 560

    @JvmStatic fun height(prefs: SharedPreferences) =
        SettingsRepository.integer(prefs, "key_height", DEFAULT_HEIGHT).coerceIn(MIN_HEIGHT, MAX_HEIGHT)

    @JvmStatic fun bottomRow(available: Int, landscape: Boolean, fiveRows: Boolean): Int {
        val scaled = (available * if (fiveRows) 0.205f else 0.24f).roundToInt()
        return when {
            landscape && fiveRows -> scaled.coerceIn(38, 52)
            landscape -> scaled.coerceIn(40, 54)
            fiveRows -> scaled.coerceIn(42, 58)
            else -> scaled.coerceIn(46, 64)
        }
    }

    // Keep the same viewport for typing, emoji and clipboard. Their contents scroll inside it.
    @JvmStatic fun typingHeight(preferred: Int, inset: Int, screenDp: Int, landscape: Boolean, density: Float): Int {
        val requested = preferred.coerceAtLeast(0) + inset
        val maxDp = (screenDp * if (landscape) .65f else .78f).roundToInt()
        val cap = (maxDp * density).roundToInt()
        return if (cap > 0) minOf(requested, cap) else requested
    }

    @JvmStatic fun measure(desired: Int, mode: Int, available: Int, fullscreen: Boolean) = when {
        mode == MeasureSpec.EXACTLY -> available
        mode != MeasureSpec.AT_MOST || available <= 0 -> desired
        fullscreen -> available
        else -> minOf(desired, available)
    }

    fun panelHeight(screen: Int, requested: Int, landscape: Boolean) =
        requested.coerceAtLeast(if (landscape) 120 else 180)
            .coerceAtMost((screen * if (landscape) 0.60f else 0.72f).roundToInt().coerceAtLeast(1))

    fun panelWidth(screen: Int, requested: Int) = requested.coerceIn(minOf(280, screen), screen)
}
