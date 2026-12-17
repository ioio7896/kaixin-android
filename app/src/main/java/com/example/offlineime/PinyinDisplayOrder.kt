package com.example.offlineime

/** Display order only. Keep the editor locks and engine ranking intact. */
internal object PinyinDisplayOrder {
    @JvmField val READINGS = compareByDescending<String> { it.length }.thenBy { it }

    @JvmStatic
    fun paths(source: List<List<String>>): List<List<String>> =
        source.distinctBy { it.joinToString("'") }.sortedWith { left, right ->
            val lengthOrder = right.sumOf { it.length }.compareTo(left.sumOf { it.length })
            if (lengthOrder != 0) return@sortedWith lengthOrder
            for (index in 0 until minOf(left.size, right.size)) {
                val order = READINGS.compare(left[index], right[index])
                if (order != 0) return@sortedWith order
            }
            left.size.compareTo(right.size)
        }
}
