package net.lumalyte.lg.config

import net.lumalyte.lg.domain.entities.HolidayGuildEmoji
import net.lumalyte.lg.domain.entities.MAX_COSMETIC_KEY_LENGTH
import org.bukkit.configuration.file.YamlConfiguration
import java.io.Reader
import java.util.Locale

internal class GuildEmojiCatalog private constructor(val entries: List<HolidayGuildEmoji>) {
    val byGlyph = entries.associateBy { it.glyph }
    val byKey = entries.associateBy { it.key }

    companion object {
        const val FILE = "guild-emojis.yml"
        private val glyphId = Regex("[A-Za-z0-9_-]+")
        private val fontId = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")
        private val codepoint = Regex("U\\+[0-9a-fA-F]{4,6}")

        val bundled by lazy {
            checkNotNull(GuildEmojiCatalog::class.java.getResourceAsStream("/$FILE"))
                .bufferedReader(Charsets.UTF_8).use(::load)
        }

        fun load(reader: Reader): GuildEmojiCatalog {
            val yaml = YamlConfiguration().apply { load(reader) }
            val rows = requireNotNull(yaml.getList("emojis")) { "$FILE requires an emojis list" }
            val entries = rows.mapIndexed(::parseEntry)
            val catalog = GuildEmojiCatalog(entries)
            require(catalog.byKey.size == entries.size) { "$FILE has duplicate unlock keys" }
            require(catalog.byGlyph.size == entries.size) { "$FILE has duplicate glyph IDs" }
            return catalog
        }

        private fun parseEntry(index: Int, row: Any?): HolidayGuildEmoji {
            val location = "$FILE entry ${index + 1}"
            require(row is Map<*, *>) { "$location must be a mapping" }
            val key = (row["key"] as? String).orEmpty().trim().uppercase(Locale.ROOT)
            require(key.length <= MAX_COSMETIC_KEY_LENGTH && glyphId.matches(key)) { "$location has invalid key" }
            val glyph = (row["glyph"] as? String).orEmpty()
            require(glyphId.matches(glyph)) { "$location ($key) has invalid glyph" }
            val font = if ("font" in row) (row["font"] as? String).orEmpty() else "minecraft:default"
            require(fontId.matches(font)) { "$location ($key) has invalid font" }
            val value = (row["codepoint"] as? String).orEmpty()
            require(codepoint.matches(value)) { "$location ($key) requires a Unicode code point such as U+A0A0" }
            val point = value.substring(2).toInt(16)
            require(Character.isValidCodePoint(point) && point !in 0xD800..0xDFFF &&
                !Character.isISOControl(point) && !Character.isWhitespace(point)) { "$location ($key) has invalid code point" }
            return HolidayGuildEmoji(key, glyph, String(Character.toChars(point)), font)
        }
    }
}
