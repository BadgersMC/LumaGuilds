package net.lumalyte.lg.di.runtime

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.lumalyte.lg.LumaGuilds
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class GuildScheduleRollbackTest {
    @ParameterizedTest
    @ValueSource(strings = ["vault", "projection", "banners", "achievements"])
    fun `rollback cleans a partially started service once`(failingService: String) {
        val graph = mockk<GuildRuntimeGraph>(relaxed = true)
        val plugin = mockk<LumaGuilds>(relaxed = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        every { graph.scope } returns scope
        every { graph.virtualDispatcher } returns Dispatchers.Unconfined
        val autoSave = graph.vaultAutoSaveService
        val achievements = graph.guildAchievementRuntime
        val failure = IllegalStateException("incomplete service start")
        val projection = graph.guildLeaderboardProjectionService
        val banners = graph.spawnBannerService
        when (failingService) {
            "vault" -> every { autoSave.start() } throws failure
            "projection" -> every { projection.start(any(), any()) } throws failure
            "banners" -> every { banners.start() } throws failure
            else -> every { achievements.start() } throws failure
        }

        val shutdown = RuntimeShutdown { _, error -> throw error }
        try {
            val schedules = GuildScheduleRegistration(plugin, graph, mockk(), shutdown)
            assertSame(failure, assertFailsWith<IllegalStateException> { schedules.start() })
            assertTrue(shutdown.close())
            assertFalse(shutdown.close())
            verify(exactly = 1) { autoSave.stop() }
            verify(exactly = if (failingService == "vault") 0 else 1) { projection.stop() }
            verify(exactly = if (failingService in setOf("vault", "projection")) 0 else 1) { banners.stop() }
            verify(exactly = if (failingService == "achievements") 1 else 0) { achievements.stop() }
        } finally {
            shutdown.close()
            scope.cancel()
        }
    }
}
