package net.lumalyte.lg.domain.entities

/**
 * Holiday guild emojis: existing glyph artwork that a guild earns (from EnthusiaHolidays), not a personal tag grant.
 * Each is admitted only as the exact glyph below, even though Nexo does not register it as an emoji.
 */
internal data class HolidayGuildEmoji(
    /** Cosmetic unlock key (type [TYPE]). */
    val key: String,
    /** Nexo glyph id. */
    val glyph: String,
    /** Character the glyph must resolve to. */
    val character: String,
    /** Font the glyph must resolve to. */
    val font: String = "minecraft:default",
) {
    val placeholder: String get() = ":$glyph:"

    companion object {
        const val TYPE = "EMOJI"

        /** Halloween's Pumpkin King pumpkin. */
        val PUMPKIN_KING = HolidayGuildEmoji("PUMPKIN_KING", "pumpkin_king_icon", "ꂠ")

        /** Christmas: the peppermint from the peppermint hunt. */
        val PEPPERMINT = HolidayGuildEmoji("PEPPERMINT", "peppermint_find_icon", "ꂢ")

        val ALL = listOf(PUMPKIN_KING, PEPPERMINT)

        fun forGlyph(glyph: String?): HolidayGuildEmoji? = ALL.firstOrNull { it.glyph == glyph }

        fun forKey(key: String): HolidayGuildEmoji? = ALL.firstOrNull { it.key == key }
    }
}
