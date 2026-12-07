package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildCosmeticUnlockService
import net.lumalyte.lg.domain.entities.HolidayGuildEmoji
import org.bukkit.entity.Player
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class HolidayGuildEmojiTest {
    private val guildId = UUID.randomUUID()
    private val cosmetics = mockk<GuildCosmeticUnlockService>()
    private val actor = mockk<Player>(relaxed = true)
    private val resolver =
        NexoGlyphResolver { name ->
            val holiday = HolidayGuildEmoji.forGlyph(name) ?: HolidayGuildEmoji.PUMPKIN_KING
            ResolvedNexoGlyph(holiday.character, holiday.font, false, name)
        }
    private val service = NexoEmojiService(mockk<ConfigService>(), resolver, cosmetics)

    @DisplayName("only the exact existing pumpkin asset is admitted from non-emoji glyphs")
    @Test
    fun glyphAdmission() {
        assertTrue(service.doesEmojiExist(HolidayGuildEmoji.PUMPKIN_KING.placeholder))
        assertEquals("<font:minecraft:default>\uA0A0</font>", service.emojiToFontTag(HolidayGuildEmoji.PUMPKIN_KING.placeholder))
        assertFalse(service.doesEmojiExist(":halloween_icons_skull:"))
        assertFalse(service.doesEmojiExist(":alias:"))
        val wrong =
            NexoEmojiService(
                mockk<ConfigService>(),
                NexoGlyphResolver { ResolvedNexoGlyph("X", HolidayGuildEmoji.PUMPKIN_KING.font, false, HolidayGuildEmoji.PUMPKIN_KING.glyph) },
            )
        assertFalse(wrong.doesEmojiExist(HolidayGuildEmoji.PUMPKIN_KING.placeholder))
    }

    @DisplayName("guild ownership gates selection despite wildcard personal permission")
    @Test
    fun guildOwnership() {
        every { actor.hasPermission(any<String>()) } returns true
        every { cosmetics.ownsHolidayEmoji(guildId, "PUMPKIN_KING") } returns false
        assertFalse(service.hasGuildEmojiPermission(actor, HolidayGuildEmoji.PUMPKIN_KING.placeholder, guildId))
        assertFalse(service.hasGuildEmojiPermission(actor, HolidayGuildEmoji.PUMPKIN_KING.placeholder, null))
        every { cosmetics.ownsHolidayEmoji(guildId, "PUMPKIN_KING") } returns true
        assertTrue(service.hasGuildEmojiPermission(actor, HolidayGuildEmoji.PUMPKIN_KING.placeholder, guildId))
        val otherGuild = UUID.randomUUID()
        every { cosmetics.ownsHolidayEmoji(otherGuild, "PUMPKIN_KING") } returns false
        assertFalse(service.hasGuildEmojiPermission(actor, HolidayGuildEmoji.PUMPKIN_KING.placeholder, otherGuild))
    }

    @DisplayName("the peppermint is its own guild unlock, separate from the pumpkin")
    @Test
    fun peppermint() {
        val peppermint = HolidayGuildEmoji.PEPPERMINT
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
