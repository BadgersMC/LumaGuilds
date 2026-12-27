package net.lumalyte.lg.infrastructure.persistence.claims

import net.lumalyte.lg.domain.entities.Claim
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.infrastructure.persistence.guilds.RewardSqlTestFixture
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.Test
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaimRepositorySQLitePersistenceTest : RewardSqlTestFixture() {
    private val storage by lazy { openStorage().also(::migrateProductionSchema) }
    private val repository by lazy { ClaimRepositorySQLite(storage) }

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
