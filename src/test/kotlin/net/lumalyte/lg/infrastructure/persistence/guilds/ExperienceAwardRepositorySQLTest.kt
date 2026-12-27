package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.ExperienceAwardRequest
import net.lumalyte.lg.domain.entities.ExperienceAwardResult
import net.lumalyte.lg.domain.values.CapPeriod
import net.lumalyte.lg.domain.values.ExperiencePolicy
import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.domain.values.ProgressionCurve
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch

/** Atomic SQL contract for REQ-049 source caps. */
class ExperienceAwardRepositorySQLTest {

    @TempDir lateinit var tempDir: Path
    private lateinit var storage: VirtualThreadSQLiteStorage
    private lateinit var repository: ExperienceAwardRepositorySQL
    private val guildId = UUID.fromString("00000000-0000-0000-0000-000000000011")
    private val actorId = UUID.fromString("00000000-0000-0000-0000-000000000012")
    private val instant = Instant.parse("2026-08-28T12:00:00Z")
    private val curve = ProgressionCurve(500.0, 1.15, 150, 100)
    private val policy = ExperiencePolicy(
        ExperienceSource.MOB_KILL, "MOB_KILL", 2, 6_000, CapPeriod.DAILY, true,
    )

    @BeforeEach
    fun setUp() {
        storage = VirtualThreadSQLiteStorage(tempDir.toFile())
        storage.connection.executeUpdate("CREATE TABLE guilds (id TEXT PRIMARY KEY, level INTEGER NOT NULL DEFAULT 1)")
        storage.connection.executeUpdate(
            "CREATE TABLE guild_vault_capacity_unlocks (" +
                "guild_id TEXT PRIMARY KEY, capacity_slots INTEGER NOT NULL " +
                "CHECK (capacity_slots BETWEEN 9 AND 54 AND capacity_slots % 9 = 0), " +
                "FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE)"
        )
        storage.connection.executeUpdate("INSERT INTO guilds (id, level) VALUES (?, 1)", guildId.toString())
        repository = ExperienceAwardRepositorySQL(storage, curve)
    }

    @AfterEach
    fun tearDown() {
        storage.connection.close(5, TimeUnit.SECONDS)
    }

    @Test
    fun `retention keeps the durable advancement receipt and prevents an overdue payout replay`() {
        val past = Instant.now().minusSeconds(100L * 24 * 60 * 60)
        val milestone = request().copy(source = ExperienceSource.GUILD_ADVANCEMENT, occurredAt = past)
        val awardPolicy = ExperiencePolicy(
            ExperienceSource.GUILD_ADVANCEMENT, "GUILD_ADVANCEMENT", 1, 0, CapPeriod.UNLIMITED, true,
        )
        val oldOrdinary = request().copy(occurredAt = past)
        val recentOrdinary = request().copy(occurredAt = Instant.now())
        repository.awardAtomically(milestone, awardPolicy, 25, null)
        repository.awardAtomically(oldOrdinary, policy, 2, policy.windowContaining(past))
        repository.awardAtomically(recentOrdinary, policy, 2, policy.windowContaining(recentOrdinary.occurredAt))

        val cleanup = ProgressionRepositorySQLite(
            storage, io.mockk.mockk<net.lumalyte.lg.application.services.ConfigService>(relaxed = true),
        )
        assertEquals(1, cleanup.deleteOldTransactions(90))
        assertEquals(2, rowCount("experience_transactions"))
        val restarted = ExperienceAwardRepositorySQL(storage, curve)
        assertEquals(
            ExperienceAwardResult.Duplicate,
            restarted.awardAtomically(milestone.copy(occurredAt = Instant.now()), awardPolicy, 25, null),
        )
        assertEquals(29, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
    }

    @Test
    fun `award waits for another writer before reading its transaction snapshot`() {
        storage.connection.executeUpdate("CREATE TABLE unrelated_writer (value INTEGER)")
        storage.connection.connection.use { blocker ->
            blocker.autoCommit = false
            blocker.createStatement().use { it.executeUpdate("INSERT INTO unrelated_writer VALUES (1)") }
            val started = CountDownLatch(1)
            val award = CompletableFuture.supplyAsync {
                started.countDown()
                repository.awardAtomically(request(), policy, 2, policy.windowContaining(instant))
            }
            check(started.await(5, TimeUnit.SECONDS))
            try {
                Thread.sleep(250)
                assertFalse(award.isDone, "Writer contention must wait rather than fail on read-to-write upgrade")
            } finally {
                blocker.commit()
            }
            assertEquals(ExperienceAwardResult.Awarded(2, 2, true), award.get(5, TimeUnit.SECONDS))
        }
        assertEquals(2, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
    }

    @Test
    fun `concurrent awards preserve cap progression and idempotency across repository instances`() {
        val secondRepository = ExperienceAwardRepositorySQL(storage, curve)
        val capped = policy.copy(capXp = 12)
        val start = CountDownLatch(1)
        val requests = List(12) { request() }
        val awards = requests.mapIndexed { index, request ->
            CompletableFuture.supplyAsync {
                start.await()
                val target = if (index % 2 == 0) repository else secondRepository
                target.awardAtomically(request, capped, 2, capped.windowContaining(instant))
            }
        }
        start.countDown()
        val results = awards.map { it.get(10, TimeUnit.SECONDS) }
        assertEquals(6, results.filterIsInstance<ExperienceAwardResult.Awarded>().size)
        assertEquals(6, results.filterIsInstance<ExperienceAwardResult.NoAllowance>().size)
        assertEquals(12, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(12, intValue("SELECT awarded_xp AS value FROM guild_experience_source_usage WHERE guild_id = ?", guildId))
        assertEquals(6, rowCount("experience_transactions"))
        requests.forEach { secondRepository.awardAtomically(it, capped, 2, capped.windowContaining(instant)) }
        assertEquals(6, rowCount("experience_transactions"))
    }

    @Test
    fun `concurrent unlimited awards do not lose experience or grant duplicate requests`() {
        val unlimited = ExperiencePolicy(
            ExperienceSource.WEEKLY_ACTIVITY, "WEEKLY_ACTIVITY", 1, 0, CapPeriod.UNLIMITED, true,
        )
        val requests = List(8) { request().copy(source = ExperienceSource.WEEKLY_ACTIVITY) }
        val start = CountDownLatch(1)
        val awards = (requests + requests).map { request ->
            CompletableFuture.supplyAsync {
                start.await()
                repository.awardAtomically(request, unlimited, 2, null)
            }
        }
        start.countDown()
        val results = awards.map { it.get(10, TimeUnit.SECONDS) }
        assertEquals(8, results.filterIsInstance<ExperienceAwardResult.Awarded>().size)
        assertEquals(8, results.count { it == ExperienceAwardResult.Duplicate })
        assertEquals(16, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(8, rowCount("experience_transactions"))
        assertEquals(0, rowCount("guild_experience_source_usage"))
    }

    @Test
    fun `progression cap usage audit and guild level commit together`() {
        val result = repository.awardAtomically(request(), policy, 2, policy.windowContaining(instant))

        assertEquals(ExperienceAwardResult.Awarded(2, 2, true), result)
        assertEquals(2, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(2, intValue("SELECT awarded_xp AS value FROM guild_experience_source_usage WHERE guild_id = ?", guildId))
        assertEquals(mapOf("MOB_KILL" to 2), repository.getAwardedXpByPool(guildId, instant))
        assertEquals(2, intValue("SELECT amount AS value FROM experience_transactions WHERE guild_id = ?", guildId))
        assertEquals(1, intValue("SELECT level AS value FROM guilds WHERE id = ?", guildId))
    }

    @Test
    fun `final award is clipped to remaining source allowance`() {
        seedUsage(5_999)

        val result = repository.awardAtomically(request(), policy, 2, policy.windowContaining(instant))

        assertEquals(ExperienceAwardResult.Awarded(1, 6_000, true), result)
        assertEquals(1, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(6_000, intValue("SELECT awarded_xp AS value FROM guild_experience_source_usage WHERE guild_id = ?", guildId))
        assertEquals(1, intValue("SELECT amount AS value FROM experience_transactions WHERE guild_id = ?", guildId))
    }

    @Test
    fun `exhausted source changes no progression or audit row`() {
        seedUsage(6_000)

        val result = repository.awardAtomically(request(), policy, 2, policy.windowContaining(instant))

        assertEquals(ExperienceAwardResult.NoAllowance(6_000, 6_000), result)
        assertEquals(0, rowCount("guild_progression"))
        assertEquals(0, rowCount("experience_transactions"))
    }

    @Test
    fun `unlimited award writes progression and audit without usage row`() {
        val weekly = ExperiencePolicy(
            ExperienceSource.WEEKLY_ACTIVITY, "WEEKLY_ACTIVITY", 1, 0, CapPeriod.UNLIMITED, true,
        )

        val result = repository.awardAtomically(
            request().copy(actorId = null, source = ExperienceSource.WEEKLY_ACTIVITY, units = 25_000),
            weekly,
            25_000,
            null,
        )

        assertEquals(ExperienceAwardResult.Awarded(25_000, 25_000, false, leveledUpTo = 7), result)
        assertEquals(25_000, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(0, rowCount("guild_experience_source_usage"))
    }

    @Test
    fun `audit failure rolls back usage progression and guild level`() {
        storage.connection.executeUpdate(
            "CREATE TRIGGER reject_xp_audit BEFORE INSERT ON experience_transactions BEGIN SELECT RAISE(ABORT, 'audit rejected'); END"
        )

        assertThrows(SQLException::class.java) {
            repository.awardAtomically(request(), policy, 2, policy.windowContaining(instant))
        }

        assertEquals(0, rowCount("guild_progression"))
        assertEquals(0, rowCount("guild_experience_source_usage"))
        assertEquals(0, rowCount("experience_transactions"))
        assertEquals(1, intValue("SELECT level AS value FROM guilds WHERE id = ?", guildId))
    }

    @Test
    fun `curve provider is evaluated for every award after reload`() {
        var activeCurve = ProgressionCurve(500.0, 1.15, 150, 1)
        repository = ExperienceAwardRepositorySQL(storage) { activeCurve }

        repository.awardAtomically(request(), policy, 6_000, policy.windowContaining(instant))
        assertEquals(1, intValue("SELECT current_level AS value FROM guild_progression WHERE guild_id = ?", guildId))

        val secondGuild = UUID.randomUUID()
        storage.connection.executeUpdate("INSERT INTO guilds (id, level) VALUES (?, 1)", secondGuild.toString())
        activeCurve = curve
        repository.awardAtomically(
            request().copy(guildId = secondGuild), policy, 6_000, policy.windowContaining(instant),
        )
        assertEquals(true, intValue("SELECT current_level AS value FROM guild_progression WHERE guild_id = ?", secondGuild) > 1)
    }

    @Test
    fun `repository rejects mismatched request and policy source`() {
        assertThrows(IllegalArgumentException::class.java) {
            repository.awardAtomically(
                request().copy(source = ExperienceSource.DIAMOND_ORE),
                policy,
                2,
                policy.windowContaining(instant),
            )
        }
        assertEquals(0, rowCount("guild_experience_source_usage"))
    }

    @Test
    fun `replayed idempotent request grants experience once`() {
        val request = request().copy(transactionId = UUID.randomUUID())

        val first = repository.awardAtomically(request, policy, 2, policy.windowContaining(instant))
        val replay = repository.awardAtomically(request, policy, 2, policy.windowContaining(instant))

        assertEquals(ExperienceAwardResult.Awarded(2, 2, true), first)
        assertEquals(ExperienceAwardResult.Duplicate, replay)
        assertEquals(2, intValue("SELECT total_experience AS value FROM guild_progression WHERE guild_id = ?", guildId))
        assertEquals(1, rowCount("experience_transactions"))
    }

    private fun request() = ExperienceAwardRequest(
        guildId, actorId, ExperienceSource.MOB_KILL, 1, instant, eligible = true,
    )

    private fun seedUsage(amount: Int) {
        val window = requireNotNull(policy.windowContaining(instant))
        storage.connection.executeUpdate(
            "INSERT INTO guild_experience_source_usage (guild_id, source_pool, period_start, period_end, awarded_xp) VALUES (?, ?, ?, ?, ?)",
            guildId.toString(), policy.pool, window.startInclusive.toEpochMilli(), window.endExclusive.toEpochMilli(), amount,
        )
    }

    private fun intValue(sql: String, guildId: UUID): Int =
        storage.connection.getFirstRow(sql, guildId.toString())!!.getInt("value")

    private fun rowCount(table: String): Int =
        storage.connection.getFirstRow("SELECT COUNT(*) AS value FROM $table")!!.getInt("value")
}
