package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.achievements.GuildXpIntent
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.*

class GuildXpOutboxSQLTest : RewardSqlTestFixture() {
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
