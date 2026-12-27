package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.GuildInvitation
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.*

class GuildInvitationContractTest : RewardSqlTestFixture() {
    @Test
    fun refreshAndExpiredReplacementSurviveReopen() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val guild = UUID.randomUUID()
        storage.connection.executeUpdate(
            "INSERT INTO guilds (id, name, created_at) VALUES (?, ?, CURRENT_TIMESTAMP)", guild.toString(), "Oak"
        )
        val target = UUID.randomUUID()
        val now = Instant.ofEpochSecond(Instant.now().epochSecond)
        val old = GuildInvitation(guildId = guild, guildName = "Oak", invitedPlayerId = target,
            inviterPlayerId = UUID.randomUUID(), inviterName = "First", timestamp = now.minusSeconds(90000))
        val fresh = old.copy(timestamp = now.minusSeconds(1200), inviterPlayerId = UUID.randomUUID(), inviterName = "Next")
        val reminder = old.copy(timestamp = now)
        val repo = GuildInvitationRepositorySQLite(storage)
        assertTrue(repo.add(old))
        assertNull(repo.getByPlayerAndGuild(target, guild))
        assertTrue(repo.add(fresh))
        assertTrue(repo.add(reminder))
        val stale = old.copy(invitedPlayerId = UUID.randomUUID())
        assertTrue(repo.add(stale))
        closeStorage(storage)
        val second = openStorage()
        val reopened = GuildInvitationRepositorySQLite(second)
        assertEquals(reminder, reopened.getByPlayerAndGuild(target, guild))
        assertTrue(reopened.getByPlayer(stale.invitedPlayerId).isEmpty())
        assertEquals(1, reopened.removeOlderThan(now.epochSecond - 86400))
        val reloaded = GuildInvitationRepositorySQLite(second)
        assertEquals(listOf(reminder), reloaded.getByPlayer(target))
        assertEquals(3, reloaded.getSentInvitationCount(guild))
        assertEquals(mapOf(old.inviterPlayerId to 2, fresh.inviterPlayerId to 1),
            reloaded.getInvitationLeaderboard(guild, 10).associate { it.inviterPlayerId to it.inviteCount })
    }
}
