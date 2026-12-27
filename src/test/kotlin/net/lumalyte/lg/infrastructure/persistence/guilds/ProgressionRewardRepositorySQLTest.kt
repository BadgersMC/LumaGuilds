package net.lumalyte.lg.infrastructure.persistence.guilds

import io.mockk.mockk
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildProgression
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgressionRewardRepositorySQLTest : RewardSqlTestFixture() {
    @Test
    fun `direct progression saves round trip after migration and retain original creation time`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val id = UUID.randomUUID()
        val start = Instant.parse("2026-12-12T20:04:00Z")
        assertTrue(GuildRepositorySQLite(storage).add(Guild(id, "Progress", createdAt = start)))
        val repository = ProgressionRepositorySQLite(storage, mockk(relaxed = true))
        val initial = GuildProgression(id, createdAt = start, lastUpdated = start)
        assertTrue(repository.saveGuildProgression(initial))
        assertEquals(initial, repository.refreshGuildProgression(id))
        val later = start.plusSeconds(10)
        val updated = initial.copy(lastLevelUp = later, lastUpdated = later)
        assertTrue(repository.saveGuildProgression(updated))
        assertEquals(updated, repository.refreshGuildProgression(id))
        assertEquals(listOf(id to 1), repository.getRecentLevelUps(later, 10))
        assertTrue(repository.getRecentLevelUps(later.plusSeconds(1), 10).isEmpty())
    }
}
