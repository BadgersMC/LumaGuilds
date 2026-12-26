package net.lumalyte.lg.infrastructure.persistence.guilds

import java.time.Instant
import java.util.UUID
import kotlin.test.*
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.GuildHomes
import net.lumalyte.lg.domain.values.Position3D
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.Test

class GuildHomeSnapshotSQLTest : RewardSqlTestFixture() {
    private val old = Guild(UUID.randomUUID(), "HomeProbe", createdAt = Instant.now())
    private val main = GuildHome(UUID.randomUUID(), Position3D(5, 70, 10))
    private val farm = main.copy(position = Position3D(20, 64, 30), allowedRankIds = setOf(UUID.randomUUID()))
    private val homes = GuildHomes(mapOf("main" to main, "farm" to farm))

    @Test fun `unrelated stale write preserves locations and access after reload`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val repo = GuildRepositorySQLite(storage)
        assertTrue(repo.add(old.copy(homes = homes)))
        assertTrue(repo.update(old.copy(description = "Changed")))
        val saved = GuildRepositorySQLite(storage).getById(old.id)!!
        assertEquals("Changed", saved.description)
        assertEquals(homes, saved.homes)
        assertEquals(homes, repo.getById(old.id)!!.homes)
    }

    @Test fun `stale home edits fail and stale general writes cannot resurrect removed homes`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val repo = GuildRepositorySQLite(storage)
        assertTrue(repo.add(old))
        assertTrue(repo.updateHomes(old.id, GuildHomes.EMPTY, homes))
        val both = repo.getById(old.id)!!
        val remaining = homes.withoutHome("main")
        assertTrue(repo.updateHomes(old.id, homes, remaining))
        assertFalse(repo.updateHomes(old.id, homes, GuildHomes.EMPTY))
        assertTrue(repo.update(both.copy(description = "After removal")))
        assertEquals(remaining, GuildRepositorySQLite(storage).getById(old.id)!!.homes)
        assertTrue(repo.updateHomes(old.id, remaining, GuildHomes.EMPTY))
        assertTrue(repo.update(both.copy(description = "After clear")))
        assertEquals(GuildHomes.EMPTY, repo.getById(old.id)!!.homes)
        assertEquals(GuildHomes.EMPTY, GuildRepositorySQLite(storage).getById(old.id)!!.homes)
    }

    @Test fun `failed home insert rolls back the legacy fallback and cache`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val repo = GuildRepositorySQLite(storage)
        assertTrue(repo.add(old))
        val body = if (storage.dialect == SqlDialect.MARIADB)
            "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'injected failure'"
        else "BEGIN SELECT RAISE(ABORT, 'injected failure'); END"
        storage.connection.executeUpdate("CREATE TRIGGER reject_home_insert BEFORE INSERT ON guild_homes $body")
        assertFalse(repo.updateHomes(old.id, GuildHomes.EMPTY, homes))
        assertEquals(GuildHomes.EMPTY, repo.getById(old.id)!!.homes)
        assertEquals(GuildHomes.EMPTY, GuildRepositorySQLite(storage).getById(old.id)!!.homes)
    }
}
