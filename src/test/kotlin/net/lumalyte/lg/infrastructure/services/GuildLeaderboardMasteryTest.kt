package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.persistence.*
import net.lumalyte.lg.domain.achievements.*
import net.lumalyte.lg.domain.entities.*
import org.bukkit.scheduler.BukkitScheduler
import org.bukkit.scheduler.BukkitTask
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.*

/** Exercise the timer's capture -> worker -> server-thread publication, not the legacy single-write API. */
class GuildLeaderboardMasteryTest {
    private val plugin = mockk<LumaGuilds>(relaxed = true)
    private val guilds = mockk<GuildRepository>()
    private val repo = mockk<LeaderboardRepository>()
    private val scheduler = mockk<BukkitScheduler>()
    private val timer = slot<Runnable>()
    private val worker = slot<Runnable>()
    private val main = slot<Runnable>()
    private val task = mockk<BukkitTask>()
    private val guildIds = (1L..12L).map { UUID(0, it) }
    private var levels = guildIds.mapIndexed { index, id -> Guild(id, "G${index + 1}", level = 12 - index, createdAt = Instant.EPOCH) }
    private val rows = mutableListOf<LeaderboardEntry>()
    private var rejectLevelBatch = false
    private var keepStale = false
    private var failBanner = false
    private var wealth: List<Pair<UUID, Long>> = emptyList()
    private val standings = mutableListOf<Map<UUID, Int>>()
    private val changes = mutableListOf<Set<GuildLeaderboardProjectionKey>>()
    private val service = GuildLeaderboardProjectionService(plugin, guilds,
        mockk<MemberRepository> { every { getAll() } returns emptySet() }, null,
        mockk<GuildGoldRepository> { every { getTopBalances(any()) } answers { wealth } },
        mockk<KillRepository> { every { getAllGuildKillStats() } returns emptyMap() }, repo)

    init {
        every { plugin.server.scheduler } returns scheduler
        every { plugin.isEnabled } returns true
        every { scheduler.runTaskTimer(plugin, capture(timer), 1L, any()) } returns task
        every { scheduler.runTaskAsynchronously(plugin, capture(worker)) } returns task
        every { scheduler.runTask(plugin, capture(main)) } returns task
        every { guilds.getAll() } answers { levels.toSet() }
        every { repo.getWeeklyActivityForPeriod(any(), any()) } returns emptyList()
        every { repo.getLeaderboardEntryCount(any(), any()) } answers {
            rows.count { it.leaderboardType == firstArg<ExtendedLeaderboardType>() }
        }
        every { repo.getLeaderboardEntries(any(), any(), any()) } answers {
            rows.filter { it.leaderboardType == firstArg<ExtendedLeaderboardType>() }
        }
        every { repo.deleteLeaderboardEntries(any(), any(), any()) } answers {
            val before = rows.size
            if (!keepStale) rows.removeIf { it.leaderboardType == firstArg<ExtendedLeaderboardType>() && it.entityId == secondArg<UUID>() }
            before - rows.size
        }
        every { repo.batchUpdateEntries(any()) } answers {
            val batch = firstArg<List<LeaderboardEntry>>()
            val written = if (rejectLevelBatch && batch.firstOrNull()?.leaderboardType == ExtendedLeaderboardType.GUILD_LEVEL)
                batch.dropLast(1) else batch
            written.forEach { row -> rows.removeIf { it.id == row.id }; rows += row }
            written.size
        }
        service.start({ standings += it }, {
            if (failBanner) error("simulated banner refresh failure")
            changes += it
        })
    }

    private fun tick() {
        main.clear()
        timer.captured.run()
        worker.captured.run()
        if (main.isCaptured) main.captured.run()
    }

    @Test fun `current qualifying ranks catch up existing members and promote only at thresholds without paying repeats`() {
        val subject = guildIds[9]
        fun node(id: String, limit: String) = GuildAchievement(id, null, id, emptyList(), "GUILD_LEADERBOARD_RANK", limit, 1,
            1, emptyList(), "Reputation", "LADDER", "GOAL", 0f, 0f)
        val engine = GuildAchievementEngine(listOf(node("ten", "10"), node("three", "3")))
        var record = AchievementRecord()
        fun observe(): Set<String> {
            val rank = standings.last().getValue(subject)
            val change = engine.advance(record, "GUILD_LEADERBOARD_RANK", rank.toString(), absolute = true)
            record = change.record
            return change.completed.map { it.id }.toSet()
        }
        tick()
        assertEquals((1..10).associate { guildIds[it - 1] to it }, standings.single())
        assertEquals(setOf("ten"), observe())
        tick()
        assertEquals(1, changes.size, "unchanged boards must not refresh banners")
        assertEquals(2, standings.size, "unchanged committed standings cover a later joining member")
        assertTrue(observe().isEmpty())
        // A second positive board moves this guild from #10 to #3, while levels remain unchanged.
        wealth = listOf(guildIds[10] to 30L, guildIds[11] to 20L, subject to 10L)
        tick()
        assertEquals(3, standings.last()[subject])
        assertEquals(setOf("three"), observe())
        tick()
        assertTrue(observe().isEmpty())
    }

    @Test fun `zero score placeholders and partial writes cannot qualify even if already in top three`() {
        // A real positive placement is eligible even on a small board; seven zero-score placeholders are not.
        levels = levels.take(2)
        rejectLevelBatch = true
        tick()
        assertTrue(standings.isEmpty())
        rejectLevelBatch = false
        tick()
        assertEquals(mapOf(guildIds[0] to 1, guildIds[1] to 2), standings.single())
    }

    @Test fun `broken banner cannot suppress committed mastery on main thread`() {
        failBanner = true
        tick()
        assertEquals(10, standings.single().size)
        assertTrue(changes.isEmpty())
    }

    @Test fun `stale or non-guild rows cannot justify a public position`() {
        levels = levels.take(1)
        val stale = LeaderboardEntry(leaderboardType = ExtendedLeaderboardType.GUILD_LEVEL, entityId = UUID.randomUUID(),
            entityType = EntityType.GUILD, value = 1000.0, rank = 1)
        rows += stale
        keepStale = true
        tick()
        assertTrue(standings.isEmpty())
        keepStale = false
        rows += stale.copy(id = UUID.randomUUID(), entityId = UUID.randomUUID(), entityType = EntityType.PLAYER)
        tick()
        assertTrue(standings.isEmpty())
        rows.removeIf { it.entityType == EntityType.PLAYER }
        tick()
        assertEquals(mapOf(guildIds.first() to 1), standings.single())
    }
}
