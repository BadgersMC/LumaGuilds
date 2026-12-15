package net.lumalyte.lg.infrastructure.placeholders

import io.mockk.every
import io.mockk.mockk
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.values.GuildEmojiRules
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.services.NexoEmojiService
import net.lumalyte.lg.infrastructure.services.NexoGlyphResolver
import net.lumalyte.lg.infrastructure.services.ResolvedNexoGlyph
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

/** Regression coverage for guild emoji validation and display. */
internal class GuildEmojiPlaceholderSafetyTest {
    /** Releases the test dependency container. */
    @AfterEach
    fun cleanup() {
        stopKoin()
    }

    /** Saved menu glyphs are hidden by each real PAPI emoji field while the guild name survives. */
    @Test
    fun omitsSavedMenuGlyphs() {
        val player = configuredPlayer()
        val expansion = LumaGuildsExpansion()
        listOf("guild_emoji", "guild_emoji_minimessage", "guild_emoji_font").forEach {
            assertEquals("", expansion.onPlaceholderRequest(player, it))
        }
        assertEquals("Vegas", expansion.onPlaceholderRequest(player, "guild_name"))
    }

    @Test
    fun rendersGuildLogoAliasesOnTabAndNametags() {
        val player = configuredPlayer("Asgard", ":asgard:")
        val expansion = LumaGuildsExpansion()
        assertEquals(":asgard:", expansion.onPlaceholderRequest(player, "guild_tag_raw"))
        assertEquals("<font:nexo:default>\uE7F1</font>", expansion.onPlaceholderRequest(player, "guild_tag_minimessage"))
    }

    @Test
    fun keepsOtherGuildLogosLiteral() {
        val player = configuredPlayer("Vegas", ":asgard:")
        assertEquals(":asgard:", LumaGuildsExpansion().onPlaceholderRequest(player, "guild_tag_minimessage"))
    }

    @Test
    fun keepsColorsAndCountsTheLogoAsOneGradientCharacter() {
        for (tag in listOf("&6:asgard_logo:Gold", "<gradient:red:blue>A:asgard:B</gradient>")) {
            val player = configuredPlayer("Asgard", tag)
            val result = LumaGuildsExpansion().onPlaceholderRequest(player, "guild_tag_minimessage")!!
            val expected = net.lumalyte.lg.utils.ColorCodeUtils.toMiniMessage(
                tag.replace(":asgard_logo:", "\uE7F1").replace(":asgard:", "\uE7F1"),
            )
            assertEquals(expected.replace("\uE7F1", "<font:nexo:default>\uE7F1</font>"), result)
        }
    }

    private fun configuredPlayer(name: String = "Vegas", tag: String? = null): Player {
        stopKoin()
        val guildId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val player = mockk<Player>()
        every { player.uniqueId } returns playerId
        val memberService = mockk<MemberService>()
        every { memberService.getPlayerGuilds(playerId) } returns setOf(guildId)
        val guildService = mockk<GuildService>()
        val guild = Guild(guildId, name, tag = tag, emoji = ":guild_bg_enthusia_6_row:", createdAt = Instant.EPOCH)
        every { guildService.getGuild(guildId) } returns guild
        val menuGlyph = ResolvedNexoGlyph("ꐘ", "nexo:default", false)
        val config = mockk<ConfigService>()
        every { config.loadConfig().guild.emojiChoices } returns GuildEmojiRules(guildOnly = mapOf("asgard" to "asgard_logo"))
        val emojiService = NexoEmojiService(config, NexoGlyphResolver {
            if (it == "asgard" || it == "asgard_logo") ResolvedNexoGlyph("\uE7F1", "nexo:default", true, "asgard_logo")
            else menuGlyph
        })
        configureServices(guildService, memberService, emojiService)
        return player
    }

    private fun configureServices(
        guildService: GuildService,
        memberService: MemberService,
        emojiService: NexoEmojiService,
    ) {
        startKoin {
            modules(
                module {
                    single<GuildService> { guildService }
                    single<MemberService> { memberService }
                    single<NexoEmojiService> { emojiService }
                },
            )
        }
    }
}
