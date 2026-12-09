package net.lumalyte.lg.domain.entities

/** A guild cosmetic bound to an exact resource-pack glyph. */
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
    }
}
