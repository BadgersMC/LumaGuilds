package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.DepartureReason
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue


class RankMigrationSQLTest : RewardSqlTestFixture() {
    @Test
    fun `reopening a mixed collation roster keeps one stint and its scoped removal notes`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        if (storage.dialect == SqlDialect.MARIADB) {
            storage.connection.executeUpdate(
                "ALTER TABLE membership_history CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci",
            )
        }
        val guild = UUID.randomUUID()
        val rank = Rank(UUID.randomUUID(), guild, "Visitor", 1, emptySet())
        val player = UUID.randomUUID()
        val actor = UUID.randomUUID()
        GuildRepositorySQLite(storage).add(Guild(guild, "Roster", createdAt = Instant.now()))
        RankRepositorySQLite(storage).add(rank)
        assertTrue(MemberRepositorySQLite(storage).add(Member(player, guild, rank.id, Instant.now())))
        val history = MembershipHistoryRepositorySQLite(storage)
        val stint = history.getByPlayer(player).single().id
        val reopened = MemberRepositorySQLite(storage)
        assertEquals(stint, history.getByPlayer(player).single().id)
        assertTrue(reopened.removeWithReason(player, guild, DepartureReason.KICKED, actor))
        assertEquals(actor, history.removedBy(guild, stint))
        assertTrue(history.note(guild, stint, actor, "Review"))
        assertEquals(1, history.notes(guild, stint).size)
        val other = UUID.randomUUID()
        assertNull(history.removedBy(other, stint))
        assertTrue(history.notes(other, stint).isEmpty())
    }

    @Test
    fun `stale second member rolls back the first and a current snapshot commits both caches`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val ranks = RankRepositorySQLite(storage)
        val members = MemberRepositorySQLite(storage)
        val guild = UUID.randomUUID()
        GuildRepositorySQLite(storage).add(Guild(guild, "Team", createdAt = Instant.now()))
        val old = Rank(UUID.randomUUID(), guild, "Old", 1, emptySet())
        val next = Rank(UUID.randomUUID(), guild, "Next", 2, emptySet())
        ranks.add(old)
        ranks.add(next)
        val a = Member(UUID.randomUUID(), guild, old.id, Instant.now())
        val b = Member(UUID.randomUUID(), guild, old.id, Instant.now())
        members.add(a)
        members.add(b)
        // Compare stored timestamps at the precision supported by the active database.
        val persisted = MemberRepositorySQLite(storage).getByRank(guild, old.id)
        assertEquals(setOf(a.playerId, b.playerId), persisted.map { it.playerId }.toSet())
        kotlin.test.assertFalse(ranks.migrateAndRemove(old, next, members, linkedSetOf(a, b.copy(joinedAt = Instant.EPOCH))))
        kotlin.test.assertFalse(ranks.migrateAndRemove(old, next, members, setOf(a)))
        assertEquals(setOf(a, b), members.getByRank(guild, old.id))
        assertEquals(persisted, MemberRepositorySQLite(storage).getByRank(guild, old.id))
        kotlin.test.assertTrue(ranks.migrateAndRemove(old, next, members, setOf(a, b)))
        assertNull(ranks.getById(old.id))
        assertNull(RankRepositorySQLite(storage).getById(old.id))
        assertEquals(2, members.getByRank(guild, next.id).size)
        assertEquals(persisted.map { it.copy(rankId = next.id) }.toSet(), MemberRepositorySQLite(storage).getByRank(guild, next.id))
    }
}
