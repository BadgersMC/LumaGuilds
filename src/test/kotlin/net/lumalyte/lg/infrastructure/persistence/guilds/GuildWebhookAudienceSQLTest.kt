package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GuildWebhookAudienceSQLTest {
    private val repository = GuildWebhookAudienceSQL()
    private val source = UUID.randomUUID()
    private val ally = UUID.randomUUID()
    private val third = UUID.randomUUID()
    private val sender = UUID.randomUUID()
    private val rank = UUID.randomUUID()
    private val relation = UUID.randomUUID()

    @Test
    fun distinctStreamsRequireExplicitStoredGuildRole() = fixture { c ->
        assertNotNull(read(c, GuildWebhookStream.GUILD_CHAT))
        assertNull(read(c, GuildWebhookStream.MODERATOR_CHAT))
        assertNull(read(c, GuildWebhookStream.ADMIN_CHAT))
        c.exec("UPDATE ranks SET permissions = 'MANAGE_MEMBERS,MANAGE_INTEGRATIONS'")
        assertNotNull(read(c, GuildWebhookStream.MODERATOR_CHAT))
        assertNull(read(c, GuildWebhookStream.ADMIN_CHAT))
        c.exec("UPDATE ranks SET permissions = 'GUILD_ADMIN_CHAT'")
        assertNotNull(read(c, GuildWebhookStream.ADMIN_CHAT))
        assertNull(read(c, GuildWebhookStream.MODERATOR_CHAT))
        c.exec("UPDATE ranks SET permissions = '', priority = 0")
        assertNotNull(read(c, GuildWebhookStream.ADMIN_CHAT))
        assertNull(read(c, GuildWebhookStream.ACTIVITY))
        c.exec("INSERT INTO guild_penalties VALUES ('$source', 'GUILD_MUTE', 600000, ${System.currentTimeMillis()})")
        assertNull(read(c, GuildWebhookStream.GUILD_CHAT))
        assertNull(read(c, GuildWebhookStream.ADMIN_CHAT))
    }

    @Test
    fun offlineAllyIsIncludedAndChangedRelationCannotReuseOldAudience() = fixture { c ->
        c.exec("INSERT INTO relations VALUES ('$relation', '$ally', '$source', 'ALLY', 'ACTIVE', 'revision1', NULL)")
        val captured = assertNotNull(read(c, GuildWebhookStream.ALLY_CHAT))
        assertEquals(setOf(source, ally), captured.guilds)
        assertEquals(setOf(source), read(c, GuildWebhookStream.GUILD_CHAT)?.guilds)
        c.exec("UPDATE relations SET updated_at = 'revision2'")
        assertNotEquals(captured, read(c, GuildWebhookStream.ALLY_CHAT))
        c.exec("UPDATE relations SET status = 'PENDING'")
        assertEquals(setOf(source), read(c, GuildWebhookStream.ALLY_CHAT)?.guilds)
        c.exec("UPDATE relations SET status = 'ACTIVE', expires_at = 'tampered'")
        assertNull(read(c, GuildWebhookStream.ALLY_CHAT))
    }

    @Test
    fun secondMembershipOrInvalidRankCannotSilentlySelectASource() = fixture { c ->
        val secondRank = UUID.randomUUID()
        c.exec("INSERT INTO ranks VALUES ('$secondRank', '$third', 1, '')")
        c.exec("INSERT INTO members VALUES ('$sender', '$third', '$secondRank', 'join2')")
        assertNull(read(c, GuildWebhookStream.GUILD_CHAT))
        assertNull(read(c, GuildWebhookStream.ALLY_CHAT))
        c.exec("DELETE FROM members WHERE guild_id = '$third'")
        val first = assertNotNull(read(c, GuildWebhookStream.GUILD_CHAT))
        c.exec("UPDATE members SET joined_at = 'rejoined'")
        assertNotEquals(first, read(c, GuildWebhookStream.GUILD_CHAT))
        c.exec("UPDATE ranks SET guild_id = '$third'")
        assertNull(read(c, GuildWebhookStream.GUILD_CHAT))
    }

    @Test
    fun nativeMariaDbResolvesOneSourceAndTracksCommittedAllyChange() {
        val port = System.getenv("GUILD_OWNERSHIP_TEST_MARIA_PORT")?.toIntOrNull()
        org.junit.jupiter.api.Assumptions.assumeTrue(port != null, "Disposable loopback MariaDB not configured")
        DriverManager.getConnection("jdbc:mariadb://127.0.0.1:$port/webhook_audience_test", "xp_test", "xp_test").use { c ->
            c.exec("CREATE TABLE guilds (id VARCHAR(36) PRIMARY KEY)")
            c.exec("CREATE TABLE guild_penalties (guild_id VARCHAR(36), penalty_type VARCHAR(32), amount BIGINT, created_at BIGINT)")
            c.exec("CREATE TABLE ranks (id VARCHAR(36) PRIMARY KEY, guild_id VARCHAR(36), priority INT, permissions TEXT)")
            c.exec("CREATE TABLE members (player_id VARCHAR(36), guild_id VARCHAR(36), rank_id VARCHAR(36), joined_at DATETIME)")
            c.exec("CREATE TABLE relations (id VARCHAR(36) PRIMARY KEY, guild_a VARCHAR(36), guild_b VARCHAR(36), type VARCHAR(16), status VARCHAR(16), updated_at DATETIME, expires_at DATETIME)")
            c.exec("INSERT INTO guilds VALUES ('$source'), ('$ally')")
            c.exec("INSERT INTO ranks VALUES ('$rank', '$source', 1, 'MODERATE_CHAT')")
            c.exec("INSERT INTO members VALUES ('$sender', '$source', '$rank', '2026-12-17 10:00:00')")
            c.exec("INSERT INTO relations VALUES ('$relation', '$source', '$ally', 'ALLY', 'ACTIVE', '2026-12-17 10:00:00', NULL)")
            val atAcceptance = assertNotNull(read(c, GuildWebhookStream.ALLY_CHAT))
            assertEquals(setOf(source, ally), atAcceptance.guilds)
            assertNotNull(read(c, GuildWebhookStream.MODERATOR_CHAT))
            assertNull(read(c, GuildWebhookStream.ADMIN_CHAT))
            c.exec("UPDATE relations SET status = 'PENDING', updated_at = '2026-12-17 10:01:00'")
            assertEquals(setOf(source), read(c, GuildWebhookStream.ALLY_CHAT)?.guilds)
        }
    }

    private fun read(c: Connection, stream: GuildWebhookStream) = repository.capture(c, sender, stream)

    private fun fixture(test: (Connection) -> Unit) {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            c.exec("CREATE TABLE guilds (id TEXT PRIMARY KEY)")
            c.exec("CREATE TABLE guild_penalties (guild_id TEXT, penalty_type TEXT, amount BIGINT, created_at BIGINT)")
            c.exec("CREATE TABLE ranks (id TEXT PRIMARY KEY, guild_id TEXT, priority INT, permissions TEXT)")
            c.exec("CREATE TABLE members (player_id TEXT, guild_id TEXT, rank_id TEXT, joined_at TEXT)")
            c.exec("CREATE TABLE relations (id TEXT PRIMARY KEY, guild_a TEXT, guild_b TEXT, type TEXT, status TEXT, updated_at TEXT, expires_at TEXT)")
            c.exec("INSERT INTO guilds VALUES ('$source'), ('$ally'), ('$third')")
            c.exec("INSERT INTO ranks VALUES ('$rank', '$source', 1, '')")
            c.exec("INSERT INTO members VALUES ('$sender', '$source', '$rank', 'join')")
            test(c)
        }
    }

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }
}
