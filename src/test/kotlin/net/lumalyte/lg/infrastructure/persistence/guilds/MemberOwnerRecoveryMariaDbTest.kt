package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.application.results.OwnerRecoveryRejection
import net.lumalyte.lg.application.results.OwnerRecoveryResult
import net.lumalyte.lg.infrastructure.persistence.storage.MariaDBStorage
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.sql.Timestamp
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Explicit opt-in contracts for the fixed disposable loopback database, never production.
 *
 * Codacy's FunctionSignature and MultilineExpressionWrapping conflict on expression-body placement.
 * Fitting function expressions stay beside their signatures; variable expressions remain explicitly wrapped.
 */
@Suppress("MultilineExpressionWrapping")
internal class MemberOwnerRecoveryMariaDbTest {
    @Test
    @DisplayName("Recovery succeeds once and preserves native DATETIME membership")
    fun recoveryPreservesDatetime() = fixture { f ->
        val joinedBefore = f.storedJoinedAt(f.target)
        val preview = f.preview()
        assertEquals(f.joinedAt, preview.member.joinedAt)
        assertIs<OwnerRecoveryResult.Recovered>(f.repo.recoverOwnership(preview))
        assertEquals(f.ownerRank, f.storedRank(f.target))
        assertEquals(f.ownerRank, f.repo.getRankId(f.target.playerId, f.guild))
        assertEquals(f.thirdRank, f.storedRank(f.other))
        assertEquals(joinedBefore, f.storedJoinedAt(f.target))
        assertEquals(1, f.ownerCount())
        f.assertProgressUnchanged()
        assertRejected(f.repo.recoverOwnership(preview), OwnerRecoveryRejection.ALREADY_OWNED)
        assertEquals(f.ownerRank, MemberRepositorySQLite(f.storage).getRankId(f.target.playerId, f.guild))
    }

    @Test
    @DisplayName("Concurrent recovery across adapters produces one Owner")
    fun concurrentRecoveryIsExclusive() = fixture { f ->
        val secondRepo = MemberRepositorySQLite(f.storage)
        val previews = listOf(f.preview(), f.preview(f.other.playerId))
        val start = CountDownLatch(1)
        val attempts =
            listOf(f.repo, secondRepo).mapIndexed { index, repo ->
                CompletableFuture.supplyAsync {
                    check(start.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    repo.recoverOwnership(previews[index])
                }
            }
        start.countDown()
        val results = attempts.map { it.get(RESULT_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        assertEquals(1, results.count { it is OwnerRecoveryResult.Recovered })
        assertRejected(results.single { it is OwnerRecoveryResult.Rejected }, OwnerRecoveryRejection.ALREADY_OWNED)
        assertEquals(1, f.ownerCount())
        f.assertProgressUnchanged()
    }

    @Test
    @DisplayName("An old cache cannot remove or change the stored Owner")
    fun staleWritesPreserveOwner() = fixture { f ->
        val staleRepo = MemberRepositorySQLite(f.storage)
        val preview = f.preview()
        assertIs<OwnerRecoveryResult.Recovered>(f.repo.recoverOwnership(preview))
        assertFalse(staleRepo.remove(f.target.playerId, f.guild))
        assertFalse(staleRepo.update(f.target))
        assertFalse(staleRepo.update(f.other.copy(rankId = f.ownerRank)))
        assertEquals(f.ownerRank, f.storedRank(f.target))
        assertEquals(1, f.ownerCount())
        assertTrue(f.repo.transferOwnership(preview.member.copy(rankId = f.ownerRank), f.other, f.lowerRank))
        assertTrue(f.repo.remove(f.target.playerId, f.guild))
        assertEquals(1, f.ownerCount())
    }

    @Test
    @DisplayName("Changed native DATETIME membership invalidates the preview")
    fun staleDatetimeRejected() = fixture { f ->
        val preview = f.preview()
        f.storage.connection.executeUpdate(
            "UPDATE members SET joined_at = ? WHERE player_id = ?",
            Timestamp.from(f.joinedAt.plusSeconds(1)),
            f.target.playerId.toString(),
        )
        assertRejected(f.repo.recoverOwnership(preview), OwnerRecoveryRejection.STALE_PREVIEW)
        assertEquals(f.lowerRank, f.storedRank(f.target))
        assertEquals(0, f.ownerCount())
    }

    @Test
    @DisplayName("A failed write rolls back without publishing cache state")
    fun writeFailurePreservesState() = fixture { f ->
        val preview = f.preview()
        f.storage.connection.executeUpdate(
            "CREATE TRIGGER reject_recovery BEFORE UPDATE ON members FOR EACH ROW " +
                "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'test fault'",
        )
        assertRejected(f.repo.recoverOwnership(preview), OwnerRecoveryRejection.STORAGE_FAILURE)
        assertEquals(f.lowerRank, f.storedRank(f.target))
        assertEquals(f.lowerRank, f.repo.getRankId(f.target.playerId, f.guild))
        assertEquals(0, f.ownerCount())
        f.storage.connection.executeUpdate("DROP TRIGGER reject_recovery")
        assertIs<OwnerRecoveryResult.Recovered>(f.repo.recoverOwnership(preview))
    }

    @Test
    @DisplayName("Preview and recovery never update guild rows")
    fun guildRowsArePreserved() = fixture { f ->
        f.storage.connection.executeUpdate(
            "CREATE TRIGGER forbid_guild_update BEFORE UPDATE ON guilds FOR EACH ROW " +
                "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'guild state must not change'",
        )
        val preview = f.preview()
        assertEquals(0, f.ownerCount())
        assertIs<OwnerRecoveryResult.Recovered>(f.repo.recoverOwnership(preview))
        f.assertProgressUnchanged()
    }

    @Test
    @DisplayName("Owner recovery clears stale endpoint in the same MariaDB transaction")
    fun recoveryClearsWebhook() = fixture { f ->
        val db = f.storage.connection
        db.executeUpdate(
            "INSERT INTO guild_discord_webhook_routes VALUES (?, ?, ?, ?)",
            f.guild.toString(), "ADMIN_CHAT", f.other.playerId.toString(), "fixture-only",
        )
        db.executeUpdate("INSERT INTO guild_discord_admin_inbox VALUES (?, ?, ?, ?)",
            f.guild.toString(), "rev", "123", "generation")
        fun inboxes() = db.getFirstRow(
            "SELECT COUNT(*) AS n FROM guild_discord_admin_inbox WHERE guild_id = ?", f.guild.toString(),
        )!!.getInt("n")
        fun routes() = db.getFirstRow(
            "SELECT COUNT(*) AS n FROM guild_discord_webhook_routes WHERE guild_id = ?", f.guild.toString(),
        )!!.getInt("n")
        val preview = f.preview()
        db.executeUpdate(
            "CREATE TRIGGER reject_route_delete BEFORE DELETE ON guild_discord_webhook_routes FOR EACH ROW " +
                "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'test fault'",
        )
        try {
            assertRejected(f.repo.recoverOwnership(preview), OwnerRecoveryRejection.STORAGE_FAILURE)
            assertEquals(0, f.ownerCount())
            assertEquals(1, routes())
            assertEquals(1, inboxes())
        } finally {
            db.executeUpdate("DROP TRIGGER reject_route_delete")
        }
        assertIs<OwnerRecoveryResult.Recovered>(f.repo.recoverOwnership(preview))
        assertEquals(1, f.ownerCount())
        assertEquals(0, routes())
        assertEquals(0, inboxes())
    }

    @Test
    @DisplayName("Committed rank comparison respects native DATETIME column precision")
    fun rankMovementPreservesNativeMembershipPrecision() = fixture { f ->
        // This fixture defaults to DATETIME(6); production schemas may use DATETIME(0).
        assertFalse(f.repo.changeNonOwnerRank(f.target.copy(joinedAt = f.joinedAt.plusNanos(1000)), 1, f.thirdRank, 2))
        assertTrue(f.repo.changeNonOwnerRank(f.target, 1, f.thirdRank, 2))
        assertEquals(f.thirdRank, f.storedRank(f.target))

        f.storage.connection.executeUpdate("ALTER TABLE members MODIFY joined_at DATETIME NOT NULL")
        val nativeSeconds = MemberRepositorySQLite(f.storage)
        val newlyJoined = f.target.copy(playerId = java.util.UUID.randomUUID())
        assertTrue(nativeSeconds.add(newlyJoined))
        val joinedBefore = f.storedJoinedAt(newlyJoined)
        assertTrue(nativeSeconds.changeNonOwnerRank(newlyJoined, 1, f.thirdRank, 2))
        assertEquals(f.thirdRank, f.storedRank(newlyJoined))
        assertEquals(joinedBefore, f.storedJoinedAt(newlyJoined))
    }

    private fun fixture(block: (OwnerRecoveryFixture) -> Unit) {
        val port = System.getenv("GUILD_OWNERSHIP_TEST_MARIA_PORT")?.toIntOrNull()
        assumeTrue(port != null, "Disposable loopback MariaDB not configured")
        val storage = MariaDBStorage("127.0.0.1", checkNotNull(port), "lg_shop_xp_test", "xp_test", "xp_test")
        try {
            // This fixed test database is shared with the existing native ownership contract.
            listOf("members", "ranks", "guilds").forEach {
                storage.connection.executeUpdate("DROP TABLE IF EXISTS $it")
            }
            storage.resetMembershipHistoryFixture()
            block(OwnerRecoveryFixture(storage))
        } finally {
            storage.connection.close(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    private fun assertRejected(result: OwnerRecoveryResult, reason: OwnerRecoveryRejection) {
        assertEquals(reason, assertIs<OwnerRecoveryResult.Rejected>(result).reason)
    }

    private companion object {
        const val START_TIMEOUT_SECONDS = 5L
        const val RESULT_TIMEOUT_SECONDS = 10L
        const val CLOSE_TIMEOUT_SECONDS = 5L
    }
}
