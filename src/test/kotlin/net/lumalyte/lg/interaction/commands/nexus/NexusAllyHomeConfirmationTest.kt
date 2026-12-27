package net.lumalyte.lg.interaction.commands.nexus

import com.mojang.brigadier.suggestion.SuggestionProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.RelationType
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.infrastructure.services.TeleportationService
import net.lumalyte.lg.interaction.commands.GuildCommandHandlers
import net.lumalyte.lg.interaction.testListenerGuildCommandDependencies
import net.lumalyte.lg.utils.GuildHomeSafety
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** REQ-182: the unsafe override accepts terrain risk only. Guild access is always live. */
class NexusAllyHomeConfirmationTest {
    private val playerId = UUID.randomUUID()
    private val player = mockk<Player>(relaxed = true)
    private val own = Guild(UUID.randomUUID(), "Own", createdAt = Instant.EPOCH)
    private val host = Guild(UUID.randomUUID(), "Allies", createdAt = Instant.EPOCH)
    private val world = mockk<World>(relaxed = true)
    private val worldId = UUID.randomUUID()
    private val home = GuildHome(worldId, Position3D(-2, 64, 3))
    private val guilds = mockk<GuildService>(relaxed = true)
    private val lang = mockk<LangService>(relaxed = true)
    private val teleports = mockk<TeleportationService>(relaxed = true)
    private val config = MainConfig().apply { guild.homeTeleportSafetyCheck = true }
    private var now = 1_000L
    private val clock = mockk<Clock> { every { millis() } answers { now } }
    private val source = mockk<CommandSourceStack> { every { sender } returns player }
    private val guards = mutableListOf<(() -> Boolean)?>()
    private val dispatcher by lazy {
        val deps = testListenerGuildCommandDependencies().copy(
            lang = lazyOf(lang),
            guildService = lazyOf(guilds),
            configService = lazyOf(mockk<ConfigService> { every { loadConfig() } returns config }),
            relationService = lazyOf(mockk<RelationService> {
                every { getRelationType(own.id, host.id) } returns RelationType.ALLY
            }),
            teleportationService = lazyOf(teleports),
        )
        val providers = NexusGuildCommandParityTest.suggestionKeys.associateWith {
            SuggestionProvider<CommandSourceStack> { _, builder -> builder.buildFuture() }
        }
        guildDispatcher(mapOf(GuildCommandHandlers::class to GuildCommandHandlers(deps, clock)), providers).dispatcher
    }

    init {
        every { player.uniqueId } returns playerId
        every { player.hasPermission("lumaguilds.guild.allyhome") } returns true
        every { player.server.getWorld(worldId) } returns world
        every { world.uid } returns worldId
        every { world.maxHeight } returns 320
        every { world.getBlockAt(any<Location>()).type } returns Material.LAVA
        every { player.location } returns Location(world, 0.5, 80.0, 1.5)
        every { guilds.getPlayerGuilds(playerId) } returns setOf(own)
        for (guild in listOf(own, host)) {
            every { guilds.getGuildByName(guild.name) } returns guild
            every { guilds.getGuild(guild.id) } returns guild
            every { guilds.getAllyHome(guild.id, 2) } returns home
        }
        every { guilds.canUseAllyHome(playerId, own.id, host.id, 2) } returns true
        every { guilds.canUseOwnAllyHome(playerId, own.id, 2) } returns true
        every { teleports.startHomeTeleport(player, any(), any(), any()) } answers {
            guards.add(thirdArg<(() -> Boolean)?>())
            Unit
        }
    }

    private fun runRoute(arguments: String) {
        assertEquals(1, dispatcher.execute("g allyhome $arguments", source))
    }

    enum class Change { GUILD_SWITCH, ACCESS_REVOKED, SLOT_REMOVED, MOVED, WORLD_CHANGED, WORLD_UNLOADED, LOOKUP_FAILED }

    private fun change(reason: Change) {
        when (reason) {
            Change.GUILD_SWITCH -> every { guilds.getPlayerGuilds(playerId) } returns setOf(host)
            Change.ACCESS_REVOKED -> every { guilds.canUseAllyHome(playerId, own.id, host.id, 2) } returns false
            Change.SLOT_REMOVED -> every { guilds.getAllyHome(host.id, 2) } returns null
            Change.MOVED -> every { guilds.getAllyHome(host.id, 2) } returns home.copy(position = Position3D(-1, 64, 3))
            Change.WORLD_CHANGED -> every { guilds.getAllyHome(host.id, 2) } returns home.copy(worldId = UUID.randomUUID())
            Change.WORLD_UNLOADED -> every { player.server.getWorld(worldId) } returns null
            Change.LOOKUP_FAILED -> every { guilds.getAllyHome(host.id, 2) } throws IllegalStateException("unavailable")
        }
    }

    @ParameterizedTest
    @EnumSource(Change::class)
    fun `unsafe ally home revalidates the original visit before starting a countdown`(reason: Change) {
        runRoute("Allies 2")
        assertTrue(guards.isEmpty())
        change(reason)
        runRoute("${host.id} confirm")
        assertTrue(guards.isEmpty(), "must reject $reason before starting")
        verify { lang.msg("notification.teleport.no_longer_allowed") }
    }

    @ParameterizedTest
    @EnumSource(Change::class)
    fun `unsafe ally home repeats the checks at the final tick`(reason: Change) {
        runRoute("Allies 2")
        runRoute("confirm")
        val check = assertNotNull(guards.single())
        assertTrue(check())
        change(reason)
        assertFalse(check(), "must reject $reason on the final tick")
    }

    @Test
    fun `confirmation is bound to the requested host and can only be used once`() {
        runRoute("Allies 2")
        verify { lang.msg("command.guild.home.safety.confirm", "confirm_command" to "/guild allyhome ${host.id} 2 confirm") }
        runRoute("${own.id} confirm")
        runRoute("${host.id} 1 confirm")
        assertTrue(guards.isEmpty())
        runRoute("Allies confirm")
        runRoute("confirm")
        assertTrue(assertNotNull(guards.single())())
        verify(exactly = 1) {
            teleports.startHomeTeleport(player, match { it.x == -1.5 && it.y == 64.0 && it.z == 3.5 }, any(), any())
        }
        verify(exactly = 0) { guilds.canUseAllyHome(playerId, own.id, host.id, 1) }
    }

    @Test
    fun `an unsafe own ally home uses own access on confirmation and final tick`() {
        runRoute("Own 2")
        every { guilds.canUseOwnAllyHome(playerId, own.id, 2) } returns false
        runRoute("confirm")
        assertTrue(guards.isEmpty())
        every { guilds.canUseOwnAllyHome(playerId, own.id, 2) } returns true
        runRoute("Own 2")
        runRoute("${own.id} confirm")
        val check = assertNotNull(guards.single())
        assertTrue(check())
        every { guilds.canUseOwnAllyHome(playerId, own.id, 2) } returns false
        assertFalse(check())
        verify(exactly = 0) { guilds.canUseAllyHome(any(), any(), any(), any()) }
    }

    @Test
    fun `unrelated sethome and guild home prompts remain separate from ally travel`() {
        val other = Location(null, 8.0, 70.0, 5.0)
        GuildHomeSafety.checkAndRemember(player, other)
        runRoute("confirm")
        assertTrue(guards.isEmpty())
        assertEquals(other, GuildHomeSafety.consumePending(player))

        GuildHomeSafety.checkAndRemember(player, other, own.id, "mine")
        runRoute("Allies 2")
        assertEquals("mine", GuildHomeSafety.consumePendingGuildHome(player)?.homeName)
        assertNull(GuildHomeSafety.consumePending(player))
        runRoute("confirm")
        assertTrue(assertNotNull(guards.single())())
    }

    @Test
    fun `an expired terrain confirmation cannot start or finish travel`() {
        runRoute("Allies 2")
        now += 10_000
        runRoute("${host.id} 2 confirm")
        assertTrue(guards.isEmpty())

        runRoute("Allies 2")
        now += 9_999
        runRoute("${host.id} 2 confirm")
        val check = assertNotNull(guards.single())
        assertTrue(check())
        now++
        assertFalse(check())
    }

    @Test
    fun `a confirmation preserves an active teleport and rechecks the command permission at completion`() {
        runRoute("Allies 2")
        every { teleports.hasActiveTeleport(playerId) } returns true
        runRoute("confirm")
        assertTrue(guards.isEmpty())
        every { teleports.hasActiveTeleport(playerId) } returns false
        runRoute("confirm")
        val check = assertNotNull(guards.single())
        assertTrue(check())
        every { player.hasPermission("lumaguilds.guild.allyhome") } returns false
        assertFalse(check())
    }

    @Test
    fun `safe visits also reject a relocated destination during countdown`() {
        config.guild.homeTeleportSafetyCheck = false
        runRoute("Allies 2")
        val check = assertNotNull(guards.single())
        assertTrue(check())
        change(Change.MOVED)
        assertFalse(check())
    }
}
