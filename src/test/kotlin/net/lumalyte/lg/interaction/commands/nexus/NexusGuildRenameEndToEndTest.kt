package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.suggestion.SuggestionProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.interaction.commands.GuildCommandDependencies
import net.lumalyte.lg.interaction.commands.GuildCommandHandlers
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.World
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * REQ-NEXUS-CUTOVER-1 end to end: the greedy `/guild rename` route runs the real shared handler,
 * re-checks the member's current rank permission on every call, and persists through GuildService.
 */
class NexusGuildRenameEndToEndTest {

    @Test
    fun `greedy rename persists multi-word names only while the member holds the current permission`() {
        val guildService = mockk<GuildService>(relaxed = true)
        val memberService = mockk<MemberService>()
        val config = mockk<ConfigService>()
        val guild = mockk<Guild>()
        val guildId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val player = mockk<Player>(relaxed = true)
        every { player.uniqueId } returns playerId
        every { player.hasPermission(any<String>()) } returns true
        every { guild.id } returns guildId
        every { guildService.getPlayerGuilds(playerId) } returns setOf(guild)
        every { guildService.renameGuild(guildId, any(), playerId) } returns true
        every { config.loadConfig() } returns MainConfig()
        var allowed = true
        every { memberService.hasPermission(playerId, guildId, RankPermission.MANAGE_GUILD_SETTINGS) } answers { allowed }

        val handlers = GuildCommandHandlers(
            dependencies(lang = mockk(relaxed = true), guildService = guildService, memberService = memberService, config = config),
        )
        val providers = NexusGuildCommandParityTest.suggestionKeys.associateWith {
            SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
        }
        val dispatcher = guildDispatcher(
            mapOf(GuildCommandHandlers::class to handlers, LangService::class to mockk<LangService>(relaxed = true)),
            providers,
        ).dispatcher
        val source = mockk<CommandSourceStack>().also { every { it.sender } returns player }

        dispatcher.execute("guild rename Iron Order of Dawn", source)
        verify(exactly = 1) { guildService.renameGuild(guildId, "Iron Order of Dawn", playerId) }

        allowed = false // demoted between commands: authorization is current-state, not cached
        dispatcher.execute("guild rename Another Name", source)
        verify(exactly = 0) { guildService.renameGuild(guildId, "Another Name", playerId) }
    }

    @Test
    fun `ally home confirmation and main home use the shared cooldown service`() {
        val lang = mockk<LangService>(relaxed = true)
        val guilds = mockk<GuildService>(relaxed = true)
        val config = mockk<ConfigService>()
        val settings = MainConfig().apply {
            guild.homeTeleportCooldownSeconds = 120
            guild.homeTeleportSafetyCheck = true
        }
        every { config.loadConfig() } returns settings
        val deps = dependencies(lang, guilds, mockk(), config)
        val playerId = UUID.randomUUID()
        val player = mockk<Player>(relaxed = true)
        every { player.uniqueId } returns playerId
        every { player.hasPermission(any<String>()) } returns true
        val guildId = UUID.randomUUID()
        val guild = mockk<Guild> { every { id } returns guildId }
        every { guilds.getPlayerGuilds(playerId) } returns setOf(guild)
        every { guilds.getGuildByName("Own") } returns guild
        every { guilds.canUseOwnAllyHome(playerId, guildId, 1) } returns true
        val worldId = UUID.randomUUID()
        val world = mockk<World>(relaxed = true)
        every { world.uid } returns worldId
        val server = mockk<Server>()
        every { player.server } returns server
        every { server.getWorld(worldId) } returns world
        every { player.location } returns Location(world, 0.0, 64.0, 0.0)
        every { world.maxHeight } returns 320
        every { world.getBlockAt(any<Location>()).type } returns org.bukkit.Material.LAVA
        every { guilds.getAllyHome(guildId, 1) } returns GuildHome(worldId, Position3D(4, 64, 5))
        every { guilds.getHome(guildId, "main") } returns GuildHome(worldId, Position3D(1, 64, 3))
        every { deps.guildHomeActivationService.value.isActive(guildId, "main") } returns true
        every { guilds.canUseHome(playerId, guildId, "main") } returns true
        every { deps.progressionService.value.getHomeCooldownMultiplier(guildId) } returns 1.0
        val teleports = deps.teleportationService.value
        var coolingDown = false
        every { teleports.startHomeTeleport(player, any(), any(), any()) } answers {
            val recheck = thirdArg<(() -> Boolean)?>()
            kotlin.test.assertTrue(requireNotNull(recheck)(), "home must still match the saved world and position")
            if (coolingDown) player.sendMessage(net.kyori.adventure.text.Component.text("cooldown"))
            else coolingDown = true
        }
        val providers = NexusGuildCommandParityTest.suggestionKeys.associateWith {
            SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
        }
        val dispatcher = guildDispatcher(mapOf(GuildCommandHandlers::class to GuildCommandHandlers(deps)), providers).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        kotlin.test.assertEquals(1, dispatcher.execute("g allyhome Own", source))
        verify(exactly = 0) { teleports.startHomeTeleport(player, any(), any(), any()) }
        kotlin.test.assertEquals(1, dispatcher.execute("g allyhome confirm", source))
        settings.guild.homeTeleportSafetyCheck = false
        kotlin.test.assertEquals(1, dispatcher.execute("guild home", source))
        verify(exactly = 2) { teleports.startHomeTeleport(player, any(), any(), any()) }
        verify(exactly = 0) { teleports.startTeleport(player, any(), any()) }
        verify { player.sendMessage(net.kyori.adventure.text.Component.text("cooldown")) }
    }
    @Test
    fun `rename home dispatches quoted exact source and keeps existing permission and lock checks`() {
        val player = mockk<Player>(relaxed = true)
        val guilds = mockk<GuildService>(relaxed = true)
        val playerId = UUID.randomUUID()
        val guildId = UUID.randomUUID()
        val homeName = "East Wing"
        val home = GuildHome(UUID.randomUUID(), Position3D(1, 64, 3))
        val guild = net.lumalyte.lg.domain.entities.Guild(
            guildId, "Homes", createdAt = java.time.Instant.EPOCH,
            homes = net.lumalyte.lg.domain.entities.GuildHomes(mapOf(homeName to home)),
        )
        every { player.uniqueId } returns playerId
        var commandAllowed = false
        every { player.hasPermission("lumaguilds.guild.sethome") } answers { commandAllowed }
        every { guilds.getPlayerGuilds(playerId) } returns setOf(guild)
        var manageHome = false
        every { guilds.hasPermission(playerId, guildId, RankPermission.MANAGE_HOME) } answers { manageHome }
        var locked = false
        every { guilds.isHomeLocked(guildId, homeName) } answers { locked }
        every { guilds.renameHome(guildId, homeName, "new_base", playerId) } returns true
        val deps = dependencies(mockk(relaxed = true), guilds, mockk(), mockk())
        val providers = NexusGuildCommandParityTest.suggestionKeys.associateWith {
            SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
        }
        val dispatcher = guildDispatcher(
            mapOf(GuildCommandHandlers::class to GuildCommandHandlers(deps), LangService::class to deps.lang.value),
            providers,
        ).dispatcher
        val source = mockk<CommandSourceStack> { every { sender } returns player }
        val cmd = "g renamehome \"East Wing\" new_base"
        org.junit.jupiter.api.assertThrows<com.mojang.brigadier.exceptions.CommandSyntaxException> {
            dispatcher.execute(cmd, source)
        }
        commandAllowed = true
        dispatcher.execute(cmd, source)
        manageHome = true
        locked = true
        dispatcher.execute(cmd, source)
        locked = false
        dispatcher.execute("g renamehome \"east wing\" new_base", source)
        verify(exactly = 0) { guilds.renameHome(any(), any(), any(), any()) }
        dispatcher.execute(cmd, source)
        verify(exactly = 1) { guilds.renameHome(guildId, homeName, "new_base", playerId) }
    }

    @Test
    fun `setallyhome reports the actual blocker before reading location or saving`() {
        val lang = mockk<LangService>(relaxed = true)
        val guilds = mockk<GuildService>(relaxed = true)
        val deps = dependencies(lang, guilds, mockk(), mockk(relaxed = true))
        val player = mockk<Player>(relaxed = true)
        val playerId = UUID.randomUUID()
        val guildId = UUID.randomUUID()
        val guild = mockk<Guild> { every { id } returns guildId }
        every { player.uniqueId } returns playerId
        every { player.hasPermission(any<String>()) } returns true
        every { guilds.getPlayerGuilds(playerId) } returns setOf(guild)
        val handlers = GuildCommandHandlers(deps)
        val dispatcher = guildDispatcher(
            mapOf(GuildCommandHandlers::class to handlers, LangService::class to lang),
            NexusGuildCommandParityTest.suggestionKeys.associateWith {
                SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
            },
        ).dispatcher
        val source = mockk<CommandSourceStack>().also { every { it.sender } returns player }
        every { guilds.getAllyHome(guildId, any()) } returns null

        fun attempt(suffix: String = "") = dispatcher.execute("guild setallyhome$suffix", source)
        val perk = net.lumalyte.lg.domain.values.PerkType.ALLY_HOME_ACCESS
        val rewards = deps.progressionService.value
        attempt(" 2")
        verify { lang.msg("command.guild.allyhome.second_locked") }
        verify(exactly = 0) { guilds.hasPermission(any(), any(), any()) }
        attempt()
        verify { lang.msg("menu.ally_home_access.permission_denied") }
        verify(exactly = 0) { rewards.hasPerkUnlocked(any(), any()) }
        every { guilds.hasPermission(playerId, guildId, RankPermission.MANAGE_HOME) } returns true
        attempt()
        verify { lang.msg("menu.allied_homes.locked.feedback_v2") }
        every { rewards.hasPerkUnlocked(guildId, perk) } throws IllegalStateException("offline")
        attempt()
        verify(exactly = 1) { lang.msg("command.migrated.guild.setallyhome.save_failed") }
        verify(exactly = 0) { player.location }
        verify(exactly = 0) { guilds.setAllyHome(any(), any(), any(), any()) }

        val world = mockk<World>()
        every { world.uid } returns UUID.randomUUID()
        every { player.location } returns Location(world, 0.0, 64.0, 0.0)
        every { rewards.hasPerkUnlocked(guildId, perk) } returns true
        attempt()
        verify(exactly = 1) { guilds.setAllyHome(guildId, any(), playerId, 1) }
        verify(exactly = 2) { lang.msg("command.migrated.guild.setallyhome.save_failed") }
        every { guilds.allyHomeSlots(guildId) } returns 2
        every { guilds.setAllyHome(guildId, any(), playerId, 2) } returns true
        attempt(" 2")
        verify { lang.msg("command.guild.allyhome.second_set") }
    }

    private fun dependencies(
        lang: LangService,
        guildService: GuildService,
        memberService: MemberService,
        config: ConfigService,
    ) = GuildCommandDependencies(
        lang = lazyOf(lang),
        guildService = lazyOf(guildService),
        lfgService = lazy { mockk(relaxed = true) },
        guildRepository = lazy { mockk(relaxed = true) },
        rankService = lazy { mockk(relaxed = true) },
        chatRankSettings = lazy { mockk(relaxed = true) },
        memberService = lazyOf(memberService),
        inviteBlocks = lazy { mockk(relaxed = true) },
        vaultService = lazy { mockk(relaxed = true) },
        warService = lazy { mockk(relaxed = true) },
        configService = lazyOf(config),
        menuFactory = lazy { mockk(relaxed = true) },
        progressionService = lazy { mockk(relaxed = true) },
        historyRepository = lazy { mockk(relaxed = true) },
        guildChatListener = lazy { mockk(relaxed = true) },
        adminOverrideService = lazy { mockk(relaxed = true) },
        teleportationService = lazy { mockk(relaxed = true) },
        bannermanListeners = lazy { mockk(relaxed = true) },
        strikeService = lazy { mockk(relaxed = true) },
        bankService = lazy { mockk(relaxed = true) },
        guildCostService = lazy { mockk(relaxed = true) },
        guildHomeActivationService = lazy { mockk(relaxed = true) },
        warBannerService = lazy { mockk(relaxed = true) },
        guildLoginNotificationService = lazy { mockk(relaxed = true) },
        relationService = lazy { mockk(relaxed = true) },
        nexoEmojiService = lazy { mockk(relaxed = true) },
        guildRecruitmentService = lazy { mockk(relaxed = true) },
    )
}
