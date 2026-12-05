package com.cinemora.app.core.player

/**
 * The age rating as the player carries it: "UA 16+|Violence|Language". Kept as one string so it fits an Intent
 * extra and a settings value; "|" can't appear in a rating code or a board's reason.
 */
data class AgeRating(val code: String, val reasons: List<String>) {
    val reasonLine get() = reasons.joinToString(" · ").ifEmpty { null }

    companion object {
        /** How long the rating stays in the corner once the picture is up. */
        const val SHOW_MS = 6_000L

        fun encode(code: String, reasons: List<String>): String =
            (listOf(code) + reasons).map { it.replace("|", "/").trim() }.filter { it.isNotEmpty() }.joinToString("|")

        fun decode(text: String?): AgeRating? {
            val parts = text?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            if (parts.isEmpty()) return null
            return AgeRating(parts[0], parts.drop(1).take(4))
        }

        /** The IMDb id a player key belongs to ("tt0944947:3:9" → "tt0944947"), or null for files and server items. */
        fun titleOf(key: String): String? = key.takeIf { it.startsWith("tt") }?.substringBefore(':')
    }
}
