package net.lumalyte.lg.di.runtime

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import net.kyori.adventure.text.Component
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.api.GuildLookup
import net.lumalyte.lg.api.GuildMenuTitleLookup
import net.lumalyte.lg.api.GuildPrestigePerkLookup
import net.lumalyte.lg.application.services.DurableInviteBlockService
import net.lumalyte.lg.application.services.GuildPrestigePerks
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.services.GuildMenuTitleLookupBukkit
import net.lumalyte.lg.infrastructure.services.nexoGlyph
import net.lumalyte.lg.utils.GuiTheme
import org.bukkit.Bukkit
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.ServicesManager
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * REQ-NEXUS-CUTOVER-2/3: external Bukkit contracts are published once each, backed by the active
 * graph's singletons; the durable invite gate closes before services are unregistered.
 */
class GuildServicePublicationTest {
    private val registrations = mutableListOf<Pair<Class<*>, Any>>()
    private val services = mockk<ServicesManager> {
        every { register(any<Class<Any>>(), any(), any(), any()) } answers {
            assertEquals(ServicePriority.Normal, arg<ServicePriority>(3))
            registrations += arg<Class<*>>(0) to arg<Any>(1)
        }
    }
    private val plugin = mockk<LumaGuilds> {
        every { server } returns mockk<Server> { every { servicesManager } returns this@GuildServicePublicationTest.services }
    }
    private val guildService = mockk<GuildService>(relaxed = true)
    private val memberService = mockk<MemberService>(relaxed = true)
    private val durable = mockk<DurableInviteBlockService>(relaxed = true)
    private val perks = mockk<GuildPrestigePerks>()
    private val graph = mockk<GuildRuntimeGraph>(relaxed = true) {
        every { guildService } returns this@GuildServicePublicationTest.guildService
        every { memberService } returns this@GuildServicePublicationTest.memberService
        every { durableInviteBlockService } returns durable
        every { guildPrestigePerks } returns perks
    }

    @ParameterizedTest
    @EnumSource(SqlDialect::class)
    fun `each external contract is published exactly once from graph singletons`(dialect: SqlDialect) {
        publishGuildServices(plugin, graph, dialect, RuntimeShutdown { _, _ -> })

        val expected = listOfNotNull(
            "GuildLookup", "GuildShopXpApi", "GuildVisualLookup", "GuildAllianceLookup", "GuildCosmeticUnlocks",
            "GuildMenuTitleLookup", "GuildPrestigePerkLookup",
            "GuildInviteBlocks", "GuildInviteBlocksV2".takeIf { dialect == SqlDialect.SQLITE },
        )
        assertEquals(expected, registrations.map { it.first.simpleName })

        val player = UUID.randomUUID()
        val lookup = registrations.single { it.first == GuildLookup::class.java }.second as GuildLookup
        lookup.getPlayerGuildIds(player)
        verify(exactly = 1) { memberService.getPlayerGuilds(player) }

        val (titleType, titleLookup) = registrations.single { it.first == GuildMenuTitleLookup::class.java }
        assertIs<GuildMenuTitleLookupBukkit>(titleLookup)

        val guild = UUID.randomUUID()
        every { perks.extraGuildStalls(guild) } returns 2
        val (perkType, perkLookup) = registrations.single { it.first == GuildPrestigePerkLookup::class.java }
        // Market calls through the public service interface, not the concrete implementation.
        assertEquals(2, perkType.getMethod("extraGuildStalls", UUID::class.java).invoke(perkLookup, guild))
        verify(exactly = 1) { perks.extraGuildStalls(guild) }

        val viewer = mockk<Player>()
        every { guildService.getGuild(guild) } returns mockk { every { guiTheme } returns GuiTheme.FROSTBOUND }
        mockkStatic(Bukkit::class)
        mockkStatic(::nexoGlyph)
        try {
            every { Bukkit.getPlayer(player) } returns viewer
            every { Bukkit.getServer() } returns mockk {
                every { pluginManager.isPluginEnabled("Nexo") } returns true
            }
            every { nexoGlyph("guild_bg_frostbound_3_row") } returns Component.text("\uE001")
            every { graph.platformDetectionService.isBedrockPlayer(viewer) } returns false
            val title = titleType.getMethod(
                "title", UUID::class.java, UUID::class.java, Int::class.javaPrimitiveType, String::class.java,
            )
            assertEquals(
                "<shift:-8><glyph:guild_bg_frostbound_3_row><shift:-162>Guild Market",
                title.invoke(titleLookup, guild, player, 3, "Guild Market"),
            )

            every { graph.platformDetectionService.isBedrockPlayer(viewer) } returns true
            assertNull(title.invoke(titleLookup, guild, player, 3, "Guild Market"))
        } finally {
            unmockkStatic(::nexoGlyph)
            unmockkStatic(Bukkit::class)
        }
    }

    @ParameterizedTest
    @EnumSource(SqlDialect::class)
    fun `durable invite gate closes once and before services unregister`(dialect: SqlDialect) {
        val order = mutableListOf<String>()
        every { durable.close() } answers { order += "invite gate" }
        val shutdown = RuntimeShutdown { _, _ -> }
        shutdown.register(ShutdownStage.SERVICES, "services") { order += "unregister services" }

        publishGuildServices(plugin, graph, dialect, shutdown)
        shutdown.close()
        shutdown.close()

        assertEquals(listOf("invite gate", "unregister services"), order)
    }
}
