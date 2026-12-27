package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.achievements.GuildXpIntent
import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp
import net.lumalyte.lg.domain.entities.ExperienceAwardRequest
import net.lumalyte.lg.domain.entities.ExperienceAwardResult
import net.lumalyte.lg.domain.entities.ExperienceTransaction
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.values.CapPeriod
import net.lumalyte.lg.domain.values.ExperiencePolicy
import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.domain.values.ProgressionCurve
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.Test
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.test.*

class GuildXpOutboxSQLTest : RewardSqlTestFixture() {
    private val guild = UUID.randomUUID()
    private val start = Instant.parse("2026-12-12T20:04:00Z").toEpochMilli()
    private val proof = WinterFellOpeningXp.Proof(UUID.randomUUID(), guild, start, start + 900_125, start + 900_375)
    private val source = ExperienceSource.GUILD_ADVANCEMENT
    private val curve = ProgressionCurve(500.0, 1.15, 150, 100)
    private val migrated by lazy {
        openStorage().also { storage ->
            migrateProductionSchema(storage)
            assertTrue(GuildRepositorySQLite(storage).add(Guild(guild, "Outbox", createdAt = Instant.ofEpochMilli(start))))
        }
    }

    @Test fun `production schema preserves native and supplemental XP across duplicate retries`() {
        val outbox = GuildXpOutboxSQL(migrated)
        val intent = GuildXpIntent(guild, WinterFellOpeningXp.NODE, 2_500)
        assertEquals(intent, outbox.stageOpening(intent, proof.event))
        if (migrated.dialect == SqlDialect.MARIADB) {
            migrated.connection.executeUpdate(
                "ALTER TABLE guild_winterfell_xp_origin CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci",
            )
        }
        val policy = ExperiencePolicy(source, source.name, 1, 0, CapPeriod.UNLIMITED, true)
        fun award(id: UUID, amount: Int, at: Long): ExperienceAwardResult {
            val request = ExperienceAwardRequest(guild, null, source, 1, Instant.ofEpochMilli(at), transactionId = id)
            return ExperienceAwardRepositorySQL(migrated, curve).awardAtomically(request, policy, amount, null)
        }
        assertIs<ExperienceAwardResult.Awarded>(award(intent.id, intent.amount, proof.won))
        outbox.acknowledge(intent)
        assertEquals(ExperienceAwardResult.Duplicate, award(intent.id, intent.amount, proof.won))
        val slot = WinterFellOpeningXp.slot
        assertIs<ExperienceAwardResult.Awarded>(award(slot, 47_500, proof.won + 2_000))
        assertEquals(ExperienceAwardResult.Duplicate, award(slot, 47_500, proof.won + 3_000))
        val evidence = migrated.connection.connection.use { WinterFellXpReceipts.read(it, proof) }
        assertEquals(proof.won, evidence.native?.at)
        assertEquals(proof.won + 2_000, evidence.bonus?.at)
        assertTrue(WinterFellOpeningXp.assess(proof, evidence).paid)
        assertEquals(50_000, migrated.connection.getFirstRow(
            "SELECT total_experience FROM guild_progression WHERE guild_id = ?", guild.toString(),
        )!!.get<Number>("total_experience").toInt())
    }

    @Test fun `production schema reads an existing opening receipt without rewriting it`() {
        val outbox = GuildXpOutboxSQL(migrated)
        outbox.page("", 1)
        if (migrated.dialect == SqlDialect.MARIADB) {
            migrated.connection.executeUpdate("ALTER TABLE experience_transactions MODIFY COLUMN timestamp DATETIME NOT NULL")
        }
        val at = Instant.ofEpochMilli(start - 60_000)
        val stored = if (migrated.dialect == SqlDialect.MARIADB) Timestamp.from(at) else at.toEpochMilli()
        migrated.connection.executeUpdate(
            "INSERT INTO experience_transactions (id, guild_id, amount, source, timestamp) VALUES (?, ?, ?, ?, ?)",
            proof.native.toString(), guild.toString(), 2_500, source.name, stored,
        )
        migrateProductionSchema(migrated)
        val policy = ExperiencePolicy(source, source.name, 1, 0, CapPeriod.UNLIMITED, true)
        val bonus = ExperienceAwardRequest(guild, null, source, 1, Instant.ofEpochMilli(proof.won),
            transactionId = WinterFellOpeningXp.slot)
        assertIs<ExperienceAwardResult.Awarded>(
            ExperienceAwardRepositorySQL(migrated, curve).awardAtomically(bonus, policy, 50_000, null),
        )
        migrateProductionSchema(migrated)
        val evidence = migrated.connection.connection.use { WinterFellXpReceipts.read(it, proof) }
        assertEquals(proof.won, evidence.bonus?.at)
        assertEquals(at.toEpochMilli(), evidence.native?.at)
        assertEquals(50_000, WinterFellOpeningXp.assess(proof, evidence).supplement)
    }

    @Test fun `legacy epoch ledgers still preserve subsecond XP receipts after migration`() {
        val storage = openStorage()
        ExperienceAwardRepositorySQL(storage, curve)
        if (storage.dialect == SqlDialect.MARIADB) {
            storage.connection.executeUpdate(
                "ALTER TABLE guild_progression CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci",
            )
        }
        migrateProductionSchema(storage)
        assertTrue(GuildRepositorySQLite(storage).add(Guild(guild, "Legacy", createdAt = Instant.ofEpochMilli(start))))
        GuildXpOutboxSQL(storage).page("", 1)
        val policy = ExperiencePolicy(source, source.name, 1, 0, CapPeriod.UNLIMITED, true)
        val native = ExperienceAwardRequest(guild, null, source, 1, Instant.ofEpochMilli(proof.won),
            transactionId = proof.native)
        val awards = ExperienceAwardRepositorySQL(storage, curve)
        assertIs<ExperienceAwardResult.Awarded>(awards.awardAtomically(native, policy, 2_500, null))
        assertEquals(ExperienceAwardResult.Duplicate, awards.awardAtomically(native, policy, 2_500, null))
        assertEquals(proof.won, storage.connection.connection.use { WinterFellXpReceipts.read(it, proof) }.native?.at)
        assertEquals(proof.won, storage.connection.getFirstRow(
            "SELECT timestamp FROM experience_transactions WHERE id = ?", proof.native.toString(),
        )!!.get<Number>("timestamp").toLong())
    }

    @Test fun `history and retention distinguish old ordinary XP from permanent and recent receipts`() {
        val repository = ProgressionRepositorySQLite(migrated, io.mockk.mockk(relaxed = true))
        val now = Instant.ofEpochMilli(System.currentTimeMillis())
        val past = now.minusSeconds(100L * 24 * 60 * 60)
        val native = ExperienceTransaction(guildId = guild, amount = 2_500, source = source, timestamp = past)
        val old = ExperienceTransaction(guildId = guild, amount = 1, source = ExperienceSource.MOB_KILL, timestamp = past)
        val recent = old.copy(id = UUID.randomUUID(), timestamp = now)
        listOf(native, old, recent).forEach { assertTrue(repository.recordExperienceTransaction(it)) }
        assertEquals(1, repository.deleteOldTransactions(90))
        assertEquals(listOf(recent, native), repository.getExperienceTransactions(guild, 10))
    }

    @Test fun `pending transaction survives reset and another backend retains the earned amount`() {
        val first = GuildXpOutboxSQL(openStorage())
        val intent = GuildXpIntent(UUID.randomUUID(), "to_the_victor", 450)
        assertEquals(intent, first.stage(intent))
        val second = GuildXpOutboxSQL(openStorage())
        assertEquals(intent, second.stage(intent.copy(amount = 777)))
        assertEquals(listOf(intent), second.page("", 1))
        second.acknowledge(intent.copy(amount = 777))
        assertEquals(listOf(intent), first.page("", 1))
        second.acknowledge(intent)
        assertTrue(first.page("", 1).isEmpty())
    }
}
