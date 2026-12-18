package net.lumalyte.lg.di.runtime

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.services.DiscordGuildRoleSyncSummary
import net.lumalyte.lg.config.DiscordGuildRolesConfig
import net.lumalyte.lg.config.MainConfig
import org.bukkit.scheduler.BukkitScheduler
import org.bukkit.scheduler.BukkitTask
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger
import kotlin.test.Test

class DiscordGuildRoleCleanupScheduleTest {
    private val scheduler = mockk<BukkitScheduler>()
    private val task = mockk<BukkitTask>(relaxed = true)
    private val cleanupLogger = mockk<Logger>(relaxed = true)
    private val plugin = mockk<LumaGuilds>(relaxed = true) {
        every { server.scheduler } returns scheduler
        every { logger } returns cleanupLogger
    }
    private val graph = mockk<GuildRuntimeGraph>(relaxed = true)
    private val callback = slot<Runnable>()
    private val shutdown = RuntimeShutdown { _, error -> throw error }

    private fun start(removeOnDisable: Boolean) {
        every { graph.configService.loadConfig() } returns MainConfig(
            discordGuildRoles = DiscordGuildRolesConfig(enabled = false, removeOnDisable = removeOnDisable),
        )
        every { scheduler.runTaskTimer(plugin, capture(callback), 300L, 300L) } returns task
        GuildScheduleRegistration(plugin, graph, mockk(), shutdown).startDiscordReconciliation()
    }

    @Test fun waitsForGatewayThenRunsOptedInCleanupOnce() {
        every { graph.discordGuildRoleGateway.isAvailable() } returnsMany listOf(false, true)
        every { graph.guildDiscordRoleService.removeAllManaged() } returns
            CompletableFuture.completedFuture(DiscordGuildRoleSyncSummary())
        start(removeOnDisable = true)
        callback.captured.run()
        verify(exactly = 0) { graph.guildDiscordRoleService.removeAllManaged() }
        callback.captured.run()
        verify(exactly = 1) { task.cancel() }
        verify(exactly = 1) { graph.guildDiscordRoleService.removeAllManaged() }
    }

    @Test fun reportsPartialCleanupAsAWarningRatherThanSuccess() {
        val completion = CompletableFuture<DiscordGuildRoleSyncSummary>()
        every { graph.discordGuildRoleGateway.isAvailable() } returns true
        every { graph.guildDiscordRoleService.removeAllManaged() } returns completion
        start(removeOnDisable = true)
        callback.captured.run()
        completion.complete(DiscordGuildRoleSyncSummary(failures = 1))
        verify(exactly = 1) { cleanupLogger.warning("Managed Discord guild-role cleanup completed with 1 failure(s)") }
        verify(exactly = 0) { plugin.logColored(any()) }
    }

    @Test fun disabledWithoutOptInDoesNotScheduleOrResolveDiscord() {
        start(removeOnDisable = false)
        verify(exactly = 0) { scheduler.runTaskTimer(plugin, any<Runnable>(), any(), any()) }
        verify(exactly = 0) { graph.discordGuildRoleGateway }
    }

    @Test fun unavailableGatewayStopsPollingAfterFortyChecks() {
        every { graph.discordGuildRoleGateway.isAvailable() } returns false
        start(removeOnDisable = true)
        repeat(41) { callback.captured.run() }
        verify(exactly = 40) { graph.discordGuildRoleGateway.isAvailable() }
        verify(exactly = 1) { task.cancel() }
        verify(exactly = 0) { graph.guildDiscordRoleService.removeAllManaged() }
    }
}
