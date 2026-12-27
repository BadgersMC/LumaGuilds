package net.lumalyte.lg.infrastructure.persistence.claims

import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.domain.entities.Claim
import net.lumalyte.lg.domain.values.ClaimPermission
import net.lumalyte.lg.domain.values.Flag
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.infrastructure.persistence.guilds.RewardSqlTestFixture
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.Test
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaimRepositorySQLitePersistenceTest : RewardSqlTestFixture() {
    private val storage by lazy { openStorage().also(::migrateProductionSchema) }
    private val repository by lazy { ClaimRepositorySQLite(storage) }
    private val access by lazy { PlayerAccessRepositorySQLite(storage) }
    private val defaults by lazy { ClaimPermissionRepositorySQLite(storage) }
    private val flags by lazy { ClaimFlagRepositorySQLite(storage) }

    @Test
    fun `legacy SQL datetime and guild ownership survive migration and a subsequent claim edit`() {
        val saved = claim().copy(teamId = UUID.randomUUID(), creationTime = Instant.parse("2026-12-25T01:30:11Z"))
        val timestamp = if (storage.dialect == SqlDialect.MARIADB) Timestamp.from(saved.creationTime)
            else "2026-12-25 01:30:11"
        storage.connection.executeUpdate(
            "INSERT INTO claims (id, world_id, owner_id, team_id, creation_time, name, description, " +
                "position_x, position_y, position_z, icon) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            saved.id.toString(), saved.worldId.toString(), saved.playerId.toString(), saved.teamId.toString(),
            timestamp, saved.name, saved.description, saved.position.x, saved.position.y, saved.position.z, saved.icon,
        )
        migrateProductionSchema(storage)
        assertEquals(saved, repository.getById(saved.id))
        val moved = saved.copy(name = "West Farm")
        assertTrue(repository.updateIfOwnedBy(moved, saved.playerId))
        assertEquals(moved, ClaimRepositorySQLite(storage).getById(saved.id))
    }

    @Test
    fun `repository written personal claim survives reopen`() {
        val saved = claim().copy(creationTime = Instant.parse("2026-12-25T01:30:11Z"))
        assertTrue(repository.add(saved))
        assertEquals(saved, ClaimRepositorySQLite(storage).getById(saved.id))
    }

    private fun reopenedClaimId(): UUID {
        val saved = claim()
        assertTrue(repository.add(saved))
        migrateProductionSchema(storage)
        return requireNotNull(ClaimRepositorySQLite(storage).getById(saved.id)).id
    }

    @Test
    fun `saved claim flags can be added exactly once after upgrade`() {
        val id = reopenedClaimId()
        assertTrue(flags.add(id, Flag.FIRE))
        assertFalse(flags.add(id, Flag.FIRE))
        assertEquals(setOf(Flag.FIRE), ClaimFlagRepositorySQLite(storage).getByClaim(id))
    }

    @Test
    fun `saved claim default permissions can be added exactly once after upgrade`() {
        val id = reopenedClaimId()
        assertTrue(defaults.add(id, ClaimPermission.BUILD))
        assertFalse(defaults.add(id, ClaimPermission.BUILD))
        assertEquals(setOf(ClaimPermission.BUILD), ClaimPermissionRepositorySQLite(storage).getByClaim(id))
    }

    @Test
    fun `saved claim player permissions can be added exactly once after upgrade`() {
        val id = reopenedClaimId()
        val player = UUID.randomUUID()
        assertTrue(access.add(id, player, ClaimPermission.CONTAINER))
        assertFalse(access.add(id, player, ClaimPermission.CONTAINER))
        assertEquals(setOf(ClaimPermission.CONTAINER), PlayerAccessRepositorySQLite(storage).getForPlayerInClaim(id, player))
    }

    @Test
    fun `rejected claim writes do not grant permissions or enable flags in memory`() {
        val id = reopenedClaimId()
        val player = UUID.randomUUID()
        rejectClaimWrites("INSERT")
        assertFailsWith<DatabaseOperationException> { flags.add(id, Flag.FIRE) }
        assertFailsWith<DatabaseOperationException> { defaults.add(id, ClaimPermission.BUILD) }
        assertFailsWith<DatabaseOperationException> { access.add(id, player, ClaimPermission.CONTAINER) }
        assertTrue(flags.getByClaim(id).isEmpty())
        assertTrue(defaults.getByClaim(id).isEmpty())
        assertTrue(access.getForAllPlayersInClaim(id).isEmpty())
    }

    private fun rejectClaimWrites(operation: String) {
        require(operation == "INSERT" || operation == "DELETE")
        val body = if (storage.dialect == SqlDialect.MARIADB)
            "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'reject claim write'"
        else "BEGIN SELECT RAISE(ABORT, 'reject claim write'); END"
        for (table in listOf("claim_flags", "claim_default_permissions", "claim_player_permissions")) {
            storage.connection.executeUpdate("CREATE TRIGGER reject_$table BEFORE $operation ON $table $body")
        }
    }

    private fun seedClaimSettings(id: UUID, player: UUID) {
        assertTrue(flags.add(id, Flag.FIRE))
        assertTrue(defaults.add(id, ClaimPermission.BUILD))
        assertTrue(access.add(id, player, ClaimPermission.CONTAINER))
    }

    @Test
    fun `rejected individual claim deletions preserve cached flags and permissions`() {
        val id = reopenedClaimId()
        val player = UUID.randomUUID()
        seedClaimSettings(id, player)
        rejectClaimWrites("DELETE")
        assertFailsWith<DatabaseOperationException> { flags.remove(id, Flag.FIRE) }
        assertFailsWith<DatabaseOperationException> { defaults.remove(id, ClaimPermission.BUILD) }
        assertFailsWith<DatabaseOperationException> { access.remove(id, player, ClaimPermission.CONTAINER) }
        assertEquals(setOf(Flag.FIRE), flags.getByClaim(id))
        assertEquals(setOf(ClaimPermission.BUILD), defaults.getByClaim(id))
        assertEquals(setOf(ClaimPermission.CONTAINER), access.getForPlayerInClaim(id, player))
    }

    @Test
    fun `rejected bulk deletions preserve cached settings for the claim and player`() {
        val id = reopenedClaimId()
        val player = UUID.randomUUID()
        seedClaimSettings(id, player)
        rejectClaimWrites("DELETE")
        assertFailsWith<DatabaseOperationException> { access.removeByPlayer(id, player) }
        assertEquals(setOf(ClaimPermission.CONTAINER), access.getForPlayerInClaim(id, player))
        assertFailsWith<DatabaseOperationException> { flags.removeByClaim(id) }
        assertFailsWith<DatabaseOperationException> { defaults.removeByClaim(id) }
        assertFailsWith<DatabaseOperationException> { access.removeByClaim(id) }
        assertEquals(setOf(Flag.FIRE), flags.getByClaim(id))
        assertEquals(setOf(ClaimPermission.BUILD), defaults.getByClaim(id))
        assertEquals(setOf(ClaimPermission.CONTAINER), access.getForPlayerInClaim(id, player))
    }

    @Test
    fun `individual and bulk deletions respect claim and player UUIDs after reload`() {
        val id = reopenedClaimId()
        val other = reopenedClaimId()
        val player = UUID.randomUUID()
        val friend = UUID.randomUUID()
        seedClaimSettings(id, player)
        seedClaimSettings(other, player)
        assertTrue(flags.add(id, Flag.MOB))
        assertTrue(defaults.add(id, ClaimPermission.SIGN))
        assertTrue(access.add(id, player, ClaimPermission.BUILD))
        assertTrue(access.add(id, friend, ClaimPermission.SIGN))

        assertTrue(flags.remove(id, Flag.MOB))
        assertTrue(defaults.remove(id, ClaimPermission.SIGN))
        assertTrue(access.remove(id, player, ClaimPermission.BUILD))
        assertEquals(setOf(Flag.FIRE), ClaimFlagRepositorySQLite(storage).getByClaim(id))
        assertEquals(setOf(ClaimPermission.BUILD), ClaimPermissionRepositorySQLite(storage).getByClaim(id))
        assertEquals(setOf(ClaimPermission.CONTAINER), PlayerAccessRepositorySQLite(storage).getForPlayerInClaim(id, player))
        assertTrue(access.removeByPlayer(id, player))
        assertEquals(setOf(friend), PlayerAccessRepositorySQLite(storage).getPlayersWithPermissionInClaim(id))

        assertTrue(flags.removeByClaim(id))
        assertTrue(defaults.removeByClaim(id))
        assertTrue(access.removeByClaim(id))
        assertTrue(flags.getByClaim(id).isEmpty())
        assertTrue(defaults.getByClaim(id).isEmpty())
        assertTrue(access.getForAllPlayersInClaim(id).isEmpty())
        val savedFlags = ClaimFlagRepositorySQLite(storage)
        val savedDefaults = ClaimPermissionRepositorySQLite(storage)
        val savedAccess = PlayerAccessRepositorySQLite(storage)
        assertTrue(savedFlags.getByClaim(id).isEmpty())
        assertTrue(savedDefaults.getByClaim(id).isEmpty())
        assertTrue(savedAccess.getForAllPlayersInClaim(id).isEmpty())
        assertEquals(setOf(Flag.FIRE), savedFlags.getByClaim(other))
        assertEquals(setOf(ClaimPermission.BUILD), savedDefaults.getByClaim(other))
        assertEquals(setOf(ClaimPermission.CONTAINER), savedAccess.getForPlayerInClaim(other, player))
    }

    @Test
    fun `failed durable update does not mutate cached claim`() {
        val original = claim()
        assertTrue(repository.add(original))
        storage.connection.executeUpdate(
            "DELETE FROM claims WHERE id = ?",
            original.id,
        )

        val changed = original.copy(name = "Changed")
        assertFalse(repository.update(changed))
        assertEquals(original, repository.getById(original.id))
    }

    @Test
    fun `conditional owner update refuses stale ownership snapshot`() {
        val original = claim()
        val durableOwner = UUID.randomUUID()
        assertTrue(repository.add(original))
        storage.connection.executeUpdate(
            "UPDATE claims SET owner_id = ? WHERE id = ?",
            durableOwner,
            original.id,
        )

        val staleTransfer = original.copy(playerId = UUID.randomUUID())
        assertFalse(repository.updateIfOwnedBy(staleTransfer, original.playerId))
        assertEquals(original, repository.getById(original.id))
    }

    private fun claim() = Claim(
        worldId = UUID.randomUUID(),
        playerId = UUID.randomUUID(),
        position = Position3D(0, 64, 0),
        name = "Original",
    )
}
