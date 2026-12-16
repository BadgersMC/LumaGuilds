package net.lumalyte.lg.infrastructure.persistence.guilds

import io.mockk.*
import net.lumalyte.lg.infrastructure.services.GuildAchievementRuntime
import org.mockbukkit.mockbukkit.MockBukkit
import net.lumalyte.lg.application.persistence.ExperienceAwardRepository
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.PermanentExperienceService
import net.lumalyte.lg.application.services.PlaytimeActivityService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.domain.achievements.GuildXpIntent
import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp
import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp.Confirmation
import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp.Proof
import net.lumalyte.lg.domain.entities.ExperienceAwardRequest
import net.lumalyte.lg.domain.entities.ExperienceAwardResult
import net.lumalyte.lg.domain.values.*
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import net.lumalyte.lg.infrastructure.services.ProgressionServiceBukkit
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class WinterFellOpeningXpTest {
    @TempDir lateinit var folder: Path
    private lateinit var storage: VirtualThreadSQLiteStorage
    private val start = Instant.parse("2026-12-12T20:04:00Z").toEpochMilli()
    private val proof = Proof(UUID.randomUUID(), UUID.randomUUID(), start, start + 900000, start + 900250)
    private val first = Confirmation(proof.event, proof.guild, 47_500)
    private val prior = first.copy(supplement = 50_000)
    private val slot = WinterFellOpeningXp.slot
    private val source = ExperienceSource.GUILD_ADVANCEMENT
    private val curve = ProgressionCurve(100000.0, 1.15, 150, 100)
    private lateinit var outbox: GuildXpOutboxSQL
    private val native = GuildXpIntent(proof.guild, WinterFellOpeningXp.NODE, 2500)

    @BeforeEach fun open() {
        storage = VirtualThreadSQLiteStorage(folder.toFile())
        storage.connection.executeUpdate("CREATE TABLE guilds (id TEXT PRIMARY KEY, level INTEGER NOT NULL DEFAULT 1)")
        storage.connection.executeUpdate("INSERT INTO guilds (id) VALUES (?)", proof.guild.toString())
        storage.connection.executeUpdate("CREATE TABLE guild_vault_capacity_unlocks (guild_id TEXT PRIMARY KEY, capacity_slots INTEGER NOT NULL)")
        outbox = GuildXpOutboxSQL(storage)
        outbox.page("", 1)
        ExperienceAwardRepositorySQL(storage, curve)
    }
    @AfterEach fun close() { storage.connection.close(5, TimeUnit.SECONDS) }

    // Real provider and SQL transaction. Only the ledger's clock is fixed, not the machine clock.
    private fun service(at: Long, boost: ExperienceBoost? = null): ProgressionServiceBukkit {
        val actual = ExperienceAwardRepositorySQL(storage, curve)
        val timed = object : ExperienceAwardRepository by actual {
            override fun awardAtomically(request: ExperienceAwardRequest, policy: ExperiencePolicy,
                requestedXp: Int, window: PeriodWindow?): ExperienceAwardResult =
                actual.awardAtomically(request.copy(occurredAt = Instant.ofEpochMilli(at)), policy, requestedXp, window)
        }
        return ProgressionServiceBukkit(
            progressionRepository = mockk(relaxed = true), guildRepository = mockk(relaxed = true),
            memberRepository = mockk(relaxed = true), configService = object : ConfigService {
                override fun loadConfig() = MainConfig()
            },
            progressionConfigService = mockk(relaxed = true), plugin = mockk(relaxed = true), lang = mockk(relaxed = true),
            permanentExperienceService = PermanentExperienceService(timed, object : PlaytimeActivityService {
                override fun isXpBlocked(playerId: UUID) = false
            }) { boost }, experienceAwardRepository = timed,
        )
    }

    private fun evidence(winner: Proof) = storage.connection.connection.use { WinterFellXpReceipts.read(it, winner) }
    private fun total() = storage.connection.getFirstRow(
        "SELECT total_experience FROM guild_progression WHERE guild_id=?", proof.guild.toString()
    )?.getInt("total_experience") ?: 0
    private fun payNative(at: Long = proof.reserved, event: UUID = proof.event): SystemAward {
        val intent = if (at < proof.started) outbox.stage(native) else outbox.stageOpening(native, event)
        return service(at).awardSystemExperienceOnce(proof.guild, intent.amount, source, intent.id)
            .also { if (it != SystemAward.FAILED) outbox.acknowledge(intent) }
    }
    private fun run(approval: Confirmation?, svc: ProgressionServiceBukkit = service(proof.won + 100)) =
        WinterFellOpeningXp.verifyOrSettle(approval, { proof }, ::evidence, proof.won + 100, svc::awardSystemExperienceOnce)

    @Test fun freshNativePaysOnly47500EvenAfterLostAckAndRestarts() {
        assertEquals(SystemAward.PAID_NOW, payNative())
        assertFalse(run(null).paid)
        assertEquals(2500, total())
        val real = service(proof.won + 100)
        val confirmed = WinterFellOpeningXp.verifyOrSettle(first, { proof }, ::evidence, proof.won + 100) { guild, amount, kind, tx ->
            assertEquals(SystemAward.PAID_NOW, real.awardSystemExperienceOnce(guild, amount, kind, tx))
            throw IllegalStateException("ack lost")
        }
        assertTrue(confirmed.paid)
        assertTrue(run(first).paid)
        assertEquals(SystemAward.ALREADY_PAID, payNative())
        assertEquals(50_000, total())
        assertEquals(47_500, evidence(proof).bonus?.amount)
        assertEquals(slot, evidence(proof).bonus?.id)
        // Force a cutoff after both synthetic timestamps, even if this test runs before opening day.
        val age = java.time.Duration.between(Instant.ofEpochMilli(proof.won + 100), Instant.now()).toDays().toInt()
        assertEquals(0, ProgressionRepositorySQLite(storage, mockk(relaxed = true)).deleteOldTransactions(age - 1))
        assertEquals(50_000, total())
    }

    @Test fun preexistingNativePaysExactly50000NewXpAndCannotChangeTheQuote() {
        payNative(proof.started - 86400000)
        assertEquals(50_000, run(null).supplement)
        assertThrows(IllegalStateException::class.java) { run(first) }
        val before = total()
        assertTrue(run(prior).paid)
        assertEquals(50_000, total() - before)
        assertTrue(run(prior).paid)
        assertEquals(50_000, total() - before)
    }

    @Test fun absentQueuedDelayedAndUnrelatedReceiptsHold() {
        assertThrows(IllegalStateException::class.java) { run(first) }
        outbox.stage(native)
        assertThrows(IllegalStateException::class.java) { run(first) }
        // A pre-existing unbound pending row cannot be retroactively attributed to the opener.
        outbox.stageOpening(native, proof.event)
        service(proof.reserved).awardSystemExperienceOnce(proof.guild, 2500, source, native.id)
        assertThrows(IllegalStateException::class.java) { run(first) }
        outbox.acknowledge(native)
        assertNull(evidence(proof).origin)
        assertThrows(IllegalStateException::class.java) { run(first) }
        val ev = evidence(proof).copy(origin = proof.event)
        val n = checkNotNull(ev.native)
        listOf(n.copy(at = proof.reserved - 1), n.copy(at = proof.started), n.copy(amount = 5000),
            n.copy(actor = "player"), n.copy(source = "ADMIN_BONUS"), n.copy(guild = UUID.randomUUID()),
            n.copy(id = UUID.randomUUID())).forEach { wrong ->
            assertThrows(IllegalStateException::class.java) { WinterFellOpeningXp.assess(proof, ev.copy(native = wrong)) }
        }
        assertEquals(2500, total())
    }

    @Test fun actualGuildCaptureStagesItsOwnEventThenBalancesAfterOfflineRetry() {
        val server = MockBukkit.mock()
        try {
            val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
            every { plugin.getResource("guild-achievements.json") } answers {
                javaClass.classLoader.getResourceAsStream("guild-achievements.json")
            }
            val player = spyk(server.addPlayer())
            every { player.isOnline } returns true
            every { player.saveData() } just Runs
            mockkStatic(org.bukkit.Bukkit::class)
            every { org.bukkit.Bukkit.getPlayer(player.uniqueId) } returns player
            val members = mockk<net.lumalyte.lg.application.persistence.MemberRepository>()
            every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(proof.guild)
            every { members.getByGuild(proof.guild) } returns setOf(
                net.lumalyte.lg.domain.entities.Member(player.uniqueId, proof.guild, UUID.randomUUID(), Instant.EPOCH)
            )
            val late = proof.won + 3600000
            val provider = service(late)
            fun runtime(fail: Boolean) = GuildAchievementRuntime(plugin, members, mockk(relaxed = true),
                stalls = mockk(relaxed = true),
                clock = { Instant.ofEpochMilli(if (fail) proof.reserved else late) },
                guildXp = { guild, amount, id ->
                    if (fail) SystemAward.FAILED else provider.awardSystemExperienceOnce(guild, amount, source, id)
                },
                outbox = GuildXpOutboxSQL(storage), playtimeStore = MemberPlaytimeStore.InMemory())
            runtime(true).shared(proof.guild, "KOTH_CAPTURE", receipt = "koth:${proof.event}")
            assertTrue(outbox.page("", 10).contains(native))
            assertThrows(IllegalStateException::class.java) { run(null) }
            every { player.isOnline } returns false
            runtime(false).retryGuildXp()
            assertEquals(proof.event, evidence(proof).origin)
            assertEquals(2500, total())
            val paid = WinterFellOpeningXp.verifyOrSettle(first, { proof }, ::evidence,
                late + 500, service(late + 500)::awardSystemExperienceOnce)
            assertTrue(paid.paid)
            assertEquals(50_000, total())
        } finally { unmockkAll(); MockBukkit.unmock() }
    }

    @Test fun queuedNativeSurvivesReopenAndSettlesLateOnlyForItsOwnEvent() {
        outbox.stageOpening(native, proof.event)
        val reopened = GuildXpOutboxSQL(storage)
        assertEquals(listOf(native), reopened.page("", 3))
        reopened.stageOpening(native, UUID.randomUUID())
        val delivered = proof.won + 3_600_000
        val receipt = service(delivered).awardSystemExperienceOnce(proof.guild, 2500, source, native.id)
        assertEquals(SystemAward.PAID_NOW, receipt)
        assertEquals(proof.event, evidence(proof).origin)
        assertThrows(IllegalStateException::class.java) { run(null) }
        reopened.acknowledge(native)
        assertEquals(47_500, run(null).supplement)
        assertThrows(IllegalStateException::class.java) { run(first) } // simulated provider time is still too early
        val approved = service(delivered + 500)
        repeat(2) {
            val paid = WinterFellOpeningXp.verifyOrSettle(first, { proof }, ::evidence,
                delivered + 500, approved::awardSystemExperienceOnce)
            assertTrue(paid.paid)
        }
        assertEquals(50_000, total())
        assertEquals(proof.event, evidence(proof).origin)
        assertThrows(IllegalStateException::class.java) {
            WinterFellOpeningXp.assess(proof.copy(event = UUID.randomUUID()), evidence(proof))
        }
    }

    @Test fun existingLedgerAndWrongReceiptCannotBeAttributedByReplay() {
        payNative(proof.started - 60000)
        assertNull(evidence(proof).origin)
        outbox.stageOpening(native, proof.event)
        outbox.acknowledge(native)
        assertNull(evidence(proof).origin)
        assertEquals(50_000, run(null).supplement)
        val at = Instant.ofEpochMilli(proof.reserved)
        val receipt = "koth:${proof.event}"
        assertEquals(proof.event, WinterFellOpeningXp.origin("KOTH_CAPTURE", receipt, at))
        assertNull(WinterFellOpeningXp.origin("KOTH_CONSECUTIVE_CAPTURE", receipt, at))
        assertNull(WinterFellOpeningXp.origin("KOTH_CAPTURE", "streak:${proof.event}", at))
        assertNull(WinterFellOpeningXp.origin("KOTH_CAPTURE", receipt, at.plusSeconds(86400)))
    }

    @Test fun failureBetweenWritesKeepsNativeGrantWithoutAttachingAnyOrigin() {
        // Test-only fault in the separate fixture DB; a failed origin insert must roll back the matching queue.
        storage.connection.executeUpdate("""CREATE TABLE guild_winterfell_xp_origin (
            id TEXT PRIMARY KEY, guild_id TEXT NOT NULL, event_id TEXT NOT NULL,
            amount INTEGER NOT NULL CHECK (amount < 0))""")
        assertEquals(native, outbox.stageOpening(native, proof.event))
        assertEquals(listOf(native), outbox.page("", 2))
        service(proof.reserved).awardSystemExperienceOnce(proof.guild, 2500, source, native.id)
        outbox.acknowledge(native)
        assertNull(evidence(proof).origin)
        assertThrows(IllegalStateException::class.java) { run(first) }
        assertEquals(2500, total())
    }

    @Test fun mismatchedWinnerEventOrConflictingSlotCannotPay() {
        payNative()
        assertThrows(IllegalStateException::class.java) { run(first.copy(event = UUID.randomUUID())) }
        assertThrows(IllegalStateException::class.java) { run(first.copy(guild = UUID.randomUUID())) }
        assertThrows(IllegalStateException::class.java) {
            WinterFellOpeningXp.verifyOrSettle(first, { proof }, ::evidence, proof.won + 100) { _, _, _, _ -> SystemAward.ALREADY_PAID }
        }
        val ev = evidence(proof)
        val bad = checkNotNull(ev.native).copy(id = slot, at = proof.won, amount = 50_000)
        assertThrows(IllegalStateException::class.java) { WinterFellOpeningXp.assess(proof, ev.copy(bonus = bad)) }
        assertEquals(2500, total())
    }

    @Test fun explicitBoostCannotChangeTheQuotedAmount() {
        payNative()
        val boost = ExperienceBoost(Instant.EPOCH, Instant.parse("2099-01-01T00:00:00Z"), 2.0, setOf(source))
        assertThrows(IllegalStateException::class.java) { run(first, service(proof.won + 10, boost)) }
        assertNull(evidence(proof).bonus)
        assertEquals(2500, total())
    }

    @Test fun changingWinnerOrReceiptBetweenQuoteAndWriteHolds() {
        payNative()
        val snapshot = evidence(proof)
        var reads = 0
        var writes = 0
        assertThrows(IllegalStateException::class.java) {
            WinterFellOpeningXp.verifyOrSettle(first,
                { if (++reads == 1) proof else proof.copy(guild = UUID.randomUUID()) }, ::evidence, proof.won + 100
            ) { _, _, _, _ -> writes++; SystemAward.FAILED }
        }
        reads = 0
        assertThrows(IllegalStateException::class.java) {
            WinterFellOpeningXp.verifyOrSettle(first, { proof },
                { if (++reads == 1) snapshot else snapshot.copy(pending = true) }, proof.won + 100
            ) { _, _, _, _ -> writes++; SystemAward.FAILED }
        }
        assertEquals(0, writes)
        assertEquals(2500, total())
    }

    @Test fun simultaneousRetriesUseOnePermanentSlot() {
        payNative()
        val provider = service(proof.won + 10)
        val threads = Executors.newFixedThreadPool(2)
        val bothReady = CountDownLatch(2)
        try {
            val tasks = List(2) { threads.submit<Boolean> {
                runCatching {
                    WinterFellOpeningXp.verifyOrSettle(first, { proof }, ::evidence, proof.won + 100) { g, n, kind, id ->
                        bothReady.countDown()
                        check(bothReady.await(10, TimeUnit.SECONDS))
                        provider.awardSystemExperienceOnce(g, n, kind, id)
                    }.paid
                }.getOrDefault(false)
            } }
            val results = tasks.map { it.get(20, TimeUnit.SECONDS) }
            assertEquals(0L, bothReady.count)
            assertTrue(results.any { it })
            assertTrue(run(first).paid)
            assertEquals(50_000, total())
        } finally { threads.shutdownNow() }
    }
}
