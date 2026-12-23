package com.example.offlineime

/** All breakpoints use the current window or keyboard width in dp. */
internal object PadRules {
    @JvmStatic fun panes(width: Int) = when {
        width >= 1100 -> 3
        width >= 600 -> 2
        else -> 1
    }
    @JvmStatic fun columns(width: Int) = when {
        width >= 1024 -> 4
        width >= 760 -> 3
        else -> 2
    }
    @JvmStatic fun height(width: Int, landscape: Boolean) = when {
        width >= 1200 -> 360
        width >= 1024 -> 340
        width >= 840 -> 330
        width >= 720 -> 320
        else -> 300
    } - if (landscape) 20 else 0

    @JvmStatic fun snap(position: Int, limit: Int, threshold: Int): Int {
        val max = limit.coerceAtLeast(0)
        val x = position.coerceIn(0, max)
        return when {
            x <= threshold && x <= max / 2 -> 0
            max - x <= threshold -> max
            else -> x
        }
    }
}
