package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildCosmeticUnlockService
import net.lumalyte.lg.config.GuildEmojiCatalog
import org.bukkit.entity.Player
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class HolidayGuildEmojiTest {
    private val pumpkin = GuildEmojiCatalog.bundled.byKey.getValue("PUMPKIN_KING")
    private val guildId = UUID.randomUUID()
    private val cosmetics = mockk<GuildCosmeticUnlockService>()
    private val actor = mockk<Player>(relaxed = true)
    private val resolver =
        NexoGlyphResolver { name ->
            val holiday = GuildEmojiCatalog.bundled.byGlyph[name] ?: pumpkin
            ResolvedNexoGlyph(holiday.character, holiday.font, false, name)
        }
    private val service = NexoEmojiService(mockk<ConfigService>(), resolver, cosmetics)

    @Test
    fun customCatalogControlsRenderingPickerAndOwnershipAfterReload() {
        val yaml = "emojis: [{key: blossom, glyph: spring_icon, codepoint: 'U+E120', font: events:spring}]"
        var catalog = GuildEmojiCatalog.bundled
        val config = mockk<ConfigService>()
        every { config.loadConfig() } returns net.lumalyte.lg.config.MainConfig().apply {
            guild.emojiChoices = net.lumalyte.lg.domain.values.GuildEmojiRules(listOf("spring_icon"))
        }
        val glyphs = NexoGlyphResolver { ResolvedNexoGlyph("\uE120", "events:spring", true, "spring_icon") }
        val custom = NexoEmojiService(config, glyphs, cosmetics, emojiCatalog = { catalog })
        every { cosmetics.unlockedKeys(guildId, "EMOJI") } returns emptySet()
        assertEquals(listOf("spring_icon"), custom.getPlayerUnlockedEmojis(actor, guildId))

        catalog = GuildEmojiCatalog.load(yaml.reader())
        every { cosmetics.ownsHolidayEmoji(guildId, "BLOSSOM") } returns false
        assertFalse(custom.hasGuildEmojiPermission(actor, ":spring_icon:", guildId))
        assertTrue(custom.getPlayerUnlockedEmojis(actor, guildId).isEmpty())
        assertFalse(custom.doesEmojiExist(":alias:"))
        every { cosmetics.unlockedKeys(guildId, "EMOJI") } returns setOf("BLOSSOM")
        every { cosmetics.ownsHolidayEmoji(guildId, "BLOSSOM") } returns true
        assertEquals(listOf("spring_icon"), custom.getPlayerUnlockedEmojis(actor, guildId))
        assertTrue(custom.hasGuildEmojiPermission(actor, ":spring_icon:", guildId))
        assertEquals("<font:events:spring>\uE120</font>", custom.emojiToFontTag(":spring_icon:"))

        catalog = GuildEmojiCatalog.load(yaml.replace("U+E120", "U+E121").reader())
        assertFalse(custom.doesEmojiExist(":spring_icon:"))
    }

    @Test
    fun invalidCatalogEntriesAreRejected() {
        val entry = "{key: BLOSSOM, glyph: spring_icon, codepoint: U+E120}"
        for (rows in listOf("$entry, $entry", "$entry, ${entry.replace("BLOSSOM", "OTHER")}",
            "$entry, ${entry.replace("spring_icon", "other")}", entry.replace("U+E120", "U+D800"),
            entry.replace("spring_icon", "<reset>"), entry.replace("U+E120", "U+110000"))) {
            kotlin.test.assertFailsWith<IllegalArgumentException> { GuildEmojiCatalog.load("emojis: [$rows]".reader()) }
        }
        assertTrue(GuildEmojiCatalog.load("emojis: []".reader()).entries.isEmpty())
    }

    @DisplayName("only the exact existing pumpkin asset is admitted from non-emoji glyphs")
    @Test
    fun glyphAdmission() {
        assertTrue(service.doesEmojiExist(pumpkin.placeholder))
        assertEquals("<font:minecraft:default>\uA0A0</font>", service.emojiToFontTag(pumpkin.placeholder))
        assertFalse(service.doesEmojiExist(":halloween_icons_skull:"))
        assertFalse(service.doesEmojiExist(":alias:"))
        val wrong =
            NexoEmojiService(
                mockk<ConfigService>(),
                NexoGlyphResolver { ResolvedNexoGlyph("X", pumpkin.font, false, pumpkin.glyph) },
            )
        assertFalse(wrong.doesEmojiExist(pumpkin.placeholder))
    }

    @DisplayName("guild ownership gates selection despite wildcard personal permission")
    @Test
    fun guildOwnership() {
        every { actor.hasPermission(any<String>()) } returns true
        every { cosmetics.ownsHolidayEmoji(guildId, "PUMPKIN_KING") } returns false
        assertFalse(service.hasGuildEmojiPermission(actor, pumpkin.placeholder, guildId))
        assertFalse(service.hasGuildEmojiPermission(actor, pumpkin.placeholder, null))
        every { cosmetics.ownsHolidayEmoji(guildId, "PUMPKIN_KING") } returns true
        assertTrue(service.hasGuildEmojiPermission(actor, pumpkin.placeholder, guildId))
        val otherGuild = UUID.randomUUID()
        every { cosmetics.ownsHolidayEmoji(otherGuild, "PUMPKIN_KING") } returns false
        assertFalse(service.hasGuildEmojiPermission(actor, pumpkin.placeholder, otherGuild))
    }

    @DisplayName("the peppermint is its own guild unlock, separate from the pumpkin")
    @Test
    fun peppermint() {
        val peppermint = GuildEmojiCatalog.bundled.byKey.getValue("PEPPERMINT")
        assertTrue(service.doesEmojiExist(peppermint.placeholder))
        assertEquals("<font:minecraft:default>\uA0A2</font>", service.emojiToFontTag(peppermint.placeholder))
        every { actor.hasPermission(any<String>()) } returns true
        every { cosmetics.ownsHolidayEmoji(guildId, "PEPPERMINT") } returns false
        every { cosmetics.ownsHolidayEmoji(guildId, "PUMPKIN_KING") } returns true
        assertFalse(service.hasGuildEmojiPermission(actor, peppermint.placeholder, guildId))
        every { cosmetics.ownsHolidayEmoji(guildId, "PEPPERMINT") } returns true
        assertTrue(service.hasGuildEmojiPermission(actor, peppermint.placeholder, guildId))
        val wrong =
            NexoEmojiService(
                mockk<ConfigService>(),
                NexoGlyphResolver { ResolvedNexoGlyph("\uA0A0", peppermint.font, false, peppermint.glyph) },
            )
        assertFalse(wrong.doesEmojiExist(peppermint.placeholder))
    }
}
