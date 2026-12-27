package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.infrastructure.persistence.storage.VirtualThreadSQLiteStorage
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Both SQL rows and repository caches must survive a failed ownership change. */
internal class MemberOwnershipTransferTest {
    @TempDir var directory: Path? = null

    private fun fixture(block: (Fixture) -> Unit) {
        val storage = VirtualThreadSQLiteStorage(checkNotNull(directory).toFile())
        try {
            block(Fixture(storage))
        } finally {
            storage.connection.close()
        }
    }

    @Test fun lifetimeRosterSurvivesRemovalAndRejoin() = fixture { f ->
        val history = MembershipHistoryRepositorySQLite(f.storage)
        fun records() = history.getByGuild(f.guild).filter { it.playerId == f.next.playerId }
        assertEquals(1, records().size)
        assertTrue(f.repo.remove(f.next.playerId, f.guild))
        assertFalse(records().single().isOpen)
        val kicked = records().single().id
        assertTrue(history.note(f.guild, kicked, f.owner.playerId, "Repeated griefing"))
        assertFalse(history.note(UUID.randomUUID(), kicked, f.owner.playerId, "Wrong guild"))
        assertTrue(history.notes(UUID.randomUUID(), kicked).isEmpty())
        assertEquals("Repeated griefing", history.notes(f.guild, kicked).single().text)
        assertTrue(f.repo.add(f.next.copy(joinedAt = Instant.now())))
        MemberRepositorySQLite(f.storage)
        assertEquals(2, records().size)
        // The roster index must page players, not individual visits.
        assertEquals(2, net.lumalyte.lg.interaction.menus.RosterIndex.players(
            history.getByGuild(f.guild), setOf(f.owner.playerId, f.next.playerId), emptySet(), Instant.now()
        ) { it.toString() }.size)
        assertEquals(1, records().count { it.isOpen })
        assertFalse(history.note(f.guild, records().single { it.isOpen }.id, f.owner.playerId, "Invalid"))
        assertTrue(f.repo.removeWithReason(f.next.playerId, f.guild, net.lumalyte.lg.domain.entities.DepartureReason.BANNED, f.owner.playerId))
        val ban = history.getByGuild(f.guild).single { it.departureReason?.name == "BANNED" }
        assertEquals(f.owner.playerId, history.removedBy(f.guild, ban.id))
        assertEquals(null, history.removedBy(UUID.randomUUID(), ban.id))
        assertTrue(history.note(f.guild, ban.id, f.owner.playerId, "Ban reason"))
        assertEquals("Repeated griefing", history.notes(f.guild, kicked).single().text)
    }

    @Test fun backfillAndRollbackKeepRosterConsistent() = fixture { f ->
        val db = f.storage.connection
        val history = MembershipHistoryRepositorySQLite(f.storage)
        db.executeUpdate("DELETE FROM membership_history WHERE player_id = ?", f.next.playerId.toString())
        val restarted = MemberRepositorySQLite(f.storage)
        val restored = history.getByPlayer(f.next.playerId).single()
        assertEquals(f.next.joinedAt, restored.joinedAt)
        assertTrue(restored.recruitXpAwardedAt != null)
        db.executeUpdate("CREATE TRIGGER refuse_history BEFORE UPDATE ON membership_history BEGIN SELECT RAISE(ABORT, 'blocked'); END")
        assertFalse(restarted.remove(f.next.playerId, f.guild))
        assertTrue(MemberRepositorySQLite(f.storage).isPlayerInGuild(f.next.playerId, f.guild))
        assertTrue(history.getByPlayer(f.next.playerId).single().isOpen)
        db.executeUpdate("CREATE TRIGGER refuse_join BEFORE INSERT ON membership_history BEGIN SELECT RAISE(ABORT, 'blocked'); END")
        val newcomer = f.next.copy(playerId = UUID.randomUUID())
        assertFalse(restarted.add(newcomer))
        assertFalse(MemberRepositorySQLite(f.storage).isPlayerInGuild(newcomer.playerId, f.guild))
    }

    @Test fun directMembershipChangesRecordOneVisitPerJoin() = fixture { f ->
        val history = MembershipHistoryRepositorySQLite(f.storage)
        fun visits() = history.getByGuild(f.guild).filter { it.playerId == f.next.playerId }
        assertEquals(1, visits().count { it.isOpen })
        assertTrue(f.repo.remove(f.next.playerId, f.guild))
        assertFalse(visits().single().isOpen)
        assertTrue(f.repo.add(f.next.copy(joinedAt = Instant.now())))
        MemberRepositorySQLite(f.storage)
        assertEquals(2, visits().size)
        assertEquals(1, visits().count { it.isOpen })
    }

    @Test fun committedTransferInvalidatesOldWebhookAndFailedTransferPreservesIt() = fixture { f ->
        val db = f.storage.connection
        db.executeUpdate(
            "INSERT INTO guild_discord_webhook_routes VALUES (?, ?, ?, ?)",
            f.guild.toString(), "GUILD_CHAT", f.owner.playerId.toString(), "fixture-only",
        )
        fun count() = db.getFirstRow(
            "SELECT COUNT(*) AS n FROM guild_discord_webhook_routes WHERE guild_id = ?", f.guild.toString(),
        )!!.getInt("n")
        val other = UUID.randomUUID()
        db.executeUpdate(
            "INSERT INTO guild_discord_webhook_routes VALUES (?, ?, ?, ?)",
            other.toString(), "ACTIVITY", f.owner.playerId.toString(), "fixture-only",
        )
        val bindings = listOf("guild_discord_inbox", "guild_discord_mod_inbox", "guild_discord_admin_inbox")
        for (table in bindings) {
            db.executeUpdate("INSERT INTO $table VALUES (?, ?, ?, ?)", f.guild.toString(), "rev", "123", "gen")
        }
        db.executeUpdate("INSERT INTO guild_discord_companion VALUES (?, ?, ?, ?, ?)",
            "123", f.guild.toString(), f.owner.playerId.toString(), "rev", 1)
        fun checkBindings(expected: Int) {
            for (table in bindings + "guild_discord_companion") {
                assertEquals(expected, db.getFirstRow("SELECT COUNT(*) AS n FROM $table WHERE guild_id = ?",
                    f.guild.toString())!!.getInt("n"), table)
            }
        }
        assertFalse(f.repo.transferOwnership(f.owner, f.next, UUID.randomUUID()))
        assertEquals(1, count())
        checkBindings(1)
        assertTrue(f.repo.transferOwnership(f.owner, f.next, f.lowerRank))
        assertEquals(0, count())
        checkBindings(0)
        assertEquals(1, db.getFirstRow(
            "SELECT COUNT(*) AS n FROM guild_discord_webhook_routes WHERE guild_id = ?", other.toString(),
        )!!.getInt("n"))
        assertTrue(f.repo.transferOwnership(f.next.copy(rankId = f.ownerRank), f.owner.copy(rankId = f.lowerRank), f.lowerRank))
        assertEquals(0, count(), "Returning to the old owner cannot reactivate the old destination")
    }

    @Test fun commitsBothRanks() {
        fixture { f ->
            assertTrue(f.repo.transferOwnership(f.owner, f.next, f.lowerRank))
            f.assertRanks(f.lowerRank, f.ownerRank)
            val restarted = MemberRepositorySQLite(f.storage)
            assertEquals(f.ownerRank, restarted.getRankId(f.next.playerId, f.guild))
            assertFalse(f.repo.transferOwnership(f.owner, f.next, f.lowerRank))
            f.assertRanks(f.lowerRank, f.ownerRank)
        }
    }

    @Test fun secondWriteRollsBack() {
        fixture { f ->
            f.storage.connection.executeUpdate(
                "CREATE TRIGGER reject_transfer BEFORE UPDATE ON members " +
                    "WHEN NEW.player_id = '${f.next.playerId}' BEGIN SELECT RAISE(ABORT, 'test fault'); END",
            )
            assertFailsWith<SQLException> { f.repo.transferOwnership(f.owner, f.next, f.lowerRank) }
            f.assertRanks(f.ownerRank, f.lowerRank)
            f.storage.connection.executeUpdate("DROP TRIGGER reject_transfer")
            assertTrue(f.repo.transferOwnership(f.owner, f.next, f.lowerRank))
            f.assertRanks(f.lowerRank, f.ownerRank)
        }
    }

    @Test fun staleTargetRollsBack() {
        fixture { f ->
            f.storage.connection.executeUpdate(
                "UPDATE members SET rank_id = ? WHERE player_id = ?",
                f.thirdRank.toString(),
                f.next.playerId.toString(),
            )
            assertFalse(f.repo.transferOwnership(f.owner, f.next, f.lowerRank))
            assertEquals(f.ownerRank, f.repo.getRankId(f.owner.playerId, f.guild))
            assertEquals(f.ownerRank.toString(), f.persisted(f.owner))
            assertEquals(f.thirdRank.toString(), f.persisted(f.next))
        }
    }

    @Test fun foreignRankRejected() {
        fixture { f ->
            assertFalse(f.repo.transferOwnership(f.owner, f.next, UUID.randomUUID()))
            f.assertRanks(f.ownerRank, f.lowerRank)
            assertFalse(f.repo.transferOwnership(f.owner, f.owner, f.lowerRank))
        }
    }

    @Test fun committedRankMovementRequiresMatchingMembershipAndBothStoredPriorities() = fixture { f ->
        assertFalse(f.repo.changeNonOwnerRank(f.owner, 0, f.lowerRank, 1))
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.ownerRank, 0))
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.lowerRank, 1))
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, UUID.randomUUID(), 2))
        assertFalse(f.repo.changeNonOwnerRank(f.next.copy(joinedAt = Instant.EPOCH.plusSeconds(1)), 1, f.thirdRank, 2))
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.thirdRank, 3))
        assertTrue(f.repo.changeNonOwnerRank(f.next, 1, f.thirdRank, 2))
        f.assertRanks(f.ownerRank, f.thirdRank)
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.thirdRank, 2))
        assertEquals(f.next.joinedAt, f.repo.getByPlayerAndGuild(f.next.playerId, f.guild)?.joinedAt)
        assertTrue(f.repo.changeNonOwnerRank(f.next.copy(rankId = f.thirdRank), 2, f.lowerRank, 1))
        f.assertRanks(f.ownerRank, f.lowerRank)
    }

    @Test fun concurrentRankDefinitionEditCannotTurnAConfirmedPromotionIntoAnotherMovement() = fixture { f ->
        f.storage.connection.executeUpdate(
            "UPDATE ranks SET priority = 3 WHERE id = ?", f.lowerRank.toString(),
        )
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.thirdRank, 2))
        f.assertRanks(f.ownerRank, f.lowerRank)
    }

    @Test fun rejectedRankWriteLeavesStoredAndCachedMembershipUnchanged() = fixture { f ->
        f.storage.connection.executeUpdate(
            "CREATE TRIGGER reject_rank_change BEFORE UPDATE ON members BEGIN SELECT RAISE(ABORT, 'fixture fault'); END",
        )
        assertFalse(f.repo.changeNonOwnerRank(f.next, 1, f.thirdRank, 2))
        f.assertRanks(f.ownerRank, f.lowerRank)
    }

    private class Fixture(val storage: VirtualThreadSQLiteStorage) {
        val guild = UUID.randomUUID()
        val ownerRank = UUID.randomUUID()
        val lowerRank = UUID.randomUUID()
        val thirdRank = UUID.randomUUID()
        val owner = Member(UUID.randomUUID(), guild, ownerRank, Instant.EPOCH)
        val next = Member(UUID.randomUUID(), guild, lowerRank, Instant.EPOCH)
        val repo: MemberRepositorySQLite

        init {
            createSchema()
            repo = MemberRepositorySQLite(storage)
            check(repo.add(owner))
            check(repo.add(next))
        }

        private fun createSchema() {
            storage.connection.executeUpdate("CREATE TABLE guilds (id TEXT PRIMARY KEY)")
            storage.connection.executeUpdate("INSERT INTO guilds VALUES (?)", guild.toString())
            storage.connection.executeUpdate("CREATE TABLE ranks (id TEXT PRIMARY KEY, guild_id TEXT, priority INT)")
            listOf(ownerRank, lowerRank, thirdRank).forEachIndexed { priority, id ->
                insertRank(id, priority)
            }
        }

        fun persisted(member: Member): String {
            return storage.connection
                .getResults(
                    "SELECT rank_id FROM members WHERE player_id = ? AND guild_id = ?",
                    member.playerId.toString(),
                    guild.toString(),
                )
                .single()
                .getString("rank_id")
        }

        private fun insertRank(id: UUID, priority: Int) {
            storage.connection.executeUpdate(
                "INSERT INTO ranks VALUES (?, ?, ?)",
                id.toString(),
                guild.toString(),
                priority,
            )
        }

        fun assertRanks(current: UUID, successor: UUID) {
            assertEquals(current, repo.getRankId(owner.playerId, guild))
            assertEquals(successor, repo.getRankId(next.playerId, guild))
            assertEquals(current.toString(), persisted(owner))
            assertEquals(successor.toString(), persisted(next))
        }
    }
}
