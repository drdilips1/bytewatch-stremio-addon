package com.cinemora.app.core.design.components

/**
 * Asks image hosts for a copy close to the size it will be shown at. Some catalogs link full-size
 * originals (Amazon's are often 2000 px and 1–2 MB), which made grids slow to fill in.
 */
object ImageUrls {
    private val amazon = Regex("""(https://m\.media-amazon\.com/images/M/[^@]+@)(\._V1_[^/]*)?\.(jpg|jpeg|png)$""", RegexOption.IGNORE_CASE)
    private val tmdb = Regex("""(https://image\.tmdb\.org/t/p/)(original|w\d+|h\d+)(/.+)""")
    private val tmdbWidths = listOf(92, 154, 185, 342, 500, 780, 1280)

    fun sized(url: String?, width: Int): String? {
        if (url == null || width <= 0) return url
        amazon.matchEntire(url)?.let { m -> return "${m.groupValues[1]}._V1_SX$width.${m.groupValues[3]}" }
        tmdb.matchEntire(url)?.let { m ->
            val current = m.groupValues[2]
            if (current.startsWith("h")) return url
            val w = tmdbWidths.firstOrNull { it >= width } ?: 1280
            val have = current.removePrefix("w").toIntOrNull() ?: Int.MAX_VALUE
            return if (have <= w) url else "${m.groupValues[1]}w$w${m.groupValues[3]}"
        }
        return url
    }

    /** Pixel widths used across the app. */
    const val POSTER = 400
    const val BACKDROP = 1280
}
