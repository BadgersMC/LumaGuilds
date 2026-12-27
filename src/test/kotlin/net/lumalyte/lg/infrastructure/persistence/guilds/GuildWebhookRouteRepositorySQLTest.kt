package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.services.GuildWebhookCredentialCipher
import net.lumalyte.lg.infrastructure.services.GuildWebhookDestination
import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import java.sql.Connection
import java.sql.DriverManager
import java.util.Base64
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuildWebhookRouteRepositorySQLTest {
    private val guild = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val member = UUID.randomUUID()
    private val scope = GuildWebhookCredentialCipher.Scope(guild, owner, GuildWebhookStream.ACTIVITY)
    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
    private val repository = GuildWebhookRouteRepositorySQL(assertNotNull(GuildWebhookCredentialCipher.fromBase64(key)))
    private val token = "test-token-not-a-real-credential_0123456789"
    private val route = assertNotNull(GuildWebhookDestination.parse("https://discord.com/api/webhooks/123456789012345678/$token"))

    @Test
    fun readWriteAndRemovalRequireOneCurrentOwnerAndKeepCiphertext() = database { connection ->
        assertNull(repository.find(connection, scope))
        assertFalse(repository.save(connection, SqlDialect.SQLITE, scope.copy(owner = member), route))
        assertTrue(repository.save(connection, SqlDialect.SQLITE, scope, route))
        assertEquals(route.uri, repository.find(connection, scope)?.uri)
        assertNull(repository.find(connection, scope.copy(stream = GuildWebhookStream.GUILD_CHAT)))
        assertFalse(repository.remove(connection, scope.copy(owner = member)))
        connection.createStatement().use {
            it.executeQuery("SELECT credential FROM guild_discord_webhook_routes").use { row ->
                assertTrue(row.next())
                assertFalse(row.getString(1).contains(token))
            }
            it.execute("UPDATE members SET rank_id = 'owner' WHERE player_id = '" + member + "'")
        }
        assertNull(repository.find(connection, scope))
        assertFalse(repository.save(connection, SqlDialect.SQLITE, scope, route))
        assertFalse(repository.isOwner(connection, guild, owner))
        assertFalse(repository.remove(connection, scope))
        connection.committingTransaction { GuildDiscordBindings.clear(connection, guild) }
        connection.createStatement().use {
            it.executeQuery("SELECT COUNT(*) FROM guild_discord_webhook_routes").use { row ->
                assertTrue(row.next())
                assertEquals(0, row.getInt(1))
            }
        }
    }

    @Test
    fun staleOwnerCannotReadOrRotateAfterTransfer() = database { connection ->
        assertTrue(repository.save(connection, SqlDialect.SQLITE, scope, route))
        assertTrue(repository.remove(connection, scope))
        assertNull(repository.find(connection, scope))
        assertTrue(repository.save(connection, SqlDialect.SQLITE, scope, route))
        connection.createStatement().use {
            it.execute("UPDATE members SET rank_id = CASE WHEN player_id = '" + owner + "' THEN 'member' ELSE 'owner' END")
        }
        val next = scope.copy(owner = member)
        assertNull(repository.find(connection, scope))
        assertNull(repository.find(connection, next))
        assertFalse(repository.save(connection, SqlDialect.SQLITE, scope, route))
        assertTrue(repository.save(connection, SqlDialect.SQLITE, next, route))
        assertEquals(route.uri, repository.find(connection, next)?.uri)
    }

    @Test
    fun nativeMariaDbUsesScopedUpsertAndDelete() {
        val port = System.getenv("GUILD_OWNERSHIP_TEST_MARIA_PORT")?.toIntOrNull()
        org.junit.jupiter.api.Assumptions.assumeTrue(port != null, "Disposable loopback MariaDB not configured")
        DriverManager.getConnection("jdbc:mariadb://127.0.0.1:$port/webhook_route_test", "xp_test", "xp_test").use { c ->
            c.createStatement().use {
                for (table in listOf("guild_discord_webhook_routes", "members", "ranks", "guilds")) {
                    it.execute("DROP TABLE IF EXISTS " + table)
                }
                it.execute("CREATE TABLE guilds (id VARCHAR(36) PRIMARY KEY) ENGINE=InnoDB")
                it.execute("CREATE TABLE ranks (id VARCHAR(36) PRIMARY KEY, guild_id VARCHAR(36), priority INT) ENGINE=InnoDB")
                it.execute("CREATE TABLE members (player_id VARCHAR(36), guild_id VARCHAR(36), rank_id VARCHAR(36)) ENGINE=InnoDB")
                it.execute("INSERT INTO guilds VALUES ('$guild')")
                it.execute("INSERT INTO ranks VALUES ('owner', '$guild', 0), ('member', '$guild', 1)")
                it.execute("INSERT INTO members VALUES ('$owner', '$guild', 'owner'), ('$member', '$guild', 'member')")
            }
            GuildDiscordBindings.create(c)
            assertTrue(repository.isOwner(c, guild, owner))
            assertFalse(repository.isOwner(c, guild, member))
            assertFalse(repository.save(c, SqlDialect.MARIADB, scope.copy(owner = member), route))
            assertTrue(repository.save(c, SqlDialect.MARIADB, scope, route))
            val first = assertNotNull(repository.findLinked(c, guild, scope.stream))
            assertTrue(repository.isCurrent(c, first))
            val another = assertNotNull(GuildWebhookDestination.parse("https://discord.com/api/webhooks/987456789012345678/$token"))
            assertTrue(repository.save(c, SqlDialect.MARIADB, scope, another))
            assertEquals(another.uri, repository.find(c, scope)?.uri)
            assertFalse(repository.isCurrent(c, first))
            assertFalse(repository.remove(c, scope.copy(owner = member)))
            assertTrue(repository.remove(c, scope))
            assertNull(repository.find(c, scope))
        }
    }

    @Test
    fun linkedRouteRevisionInvalidatesEvenWhenTheSameUrlIsReentered() = database { connection ->
        assertNull(repository.findLinked(connection, guild, scope.stream))
        assertTrue(repository.save(connection, SqlDialect.SQLITE, scope, route))
        val first = assertNotNull(repository.findLinked(connection, guild, scope.stream))
        assertTrue(repository.isCurrent(connection, first))
        assertTrue(repository.save(connection, SqlDialect.SQLITE, scope, route))
        assertFalse(repository.isCurrent(connection, first))
        val replacement = assertNotNull(repository.findLinked(connection, guild, scope.stream))
        assertEquals(route.uri, replacement.destination.uri)
        assertTrue(repository.isCurrent(connection, replacement))
        assertTrue(repository.remove(connection, scope))
        assertFalse(repository.isCurrent(connection, replacement))
    }

    @Test
    fun inboxFailureRollsBackRouteRotationAndRemoval() = database { connection ->
        val chat = scope.copy(stream = GuildWebhookStream.GUILD_CHAT)
        assertTrue(repository.save(connection, SqlDialect.SQLITE, chat, route))
        val initial = assertNotNull(repository.findStamp(connection, guild, chat.stream))
        connection.createStatement().use {
            it.execute("INSERT INTO guild_discord_inbox VALUES ('$guild', 'rev', '123', 'gen')")
            it.execute("CREATE TRIGGER reject_inbox BEFORE DELETE ON guild_discord_inbox BEGIN SELECT RAISE(ABORT, 'fault'); END")
        }
        kotlin.test.assertFailsWith<java.sql.SQLException> { repository.save(connection, SqlDialect.SQLITE, chat, route) }
        assertEquals(initial, repository.findStamp(connection, guild, chat.stream))
        kotlin.test.assertFailsWith<java.sql.SQLException> { repository.remove(connection, chat) }
        assertEquals(initial, repository.findStamp(connection, guild, chat.stream))
        assertTrue(connection.autoCommit)
    }

    private fun database(test: (Connection) -> Unit) {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use {
                it.execute("CREATE TABLE guilds (id TEXT PRIMARY KEY)")
                it.execute("CREATE TABLE ranks (id TEXT PRIMARY KEY, guild_id TEXT, priority INT)")
                it.execute("CREATE TABLE members (player_id TEXT, guild_id TEXT, rank_id TEXT)")
                it.execute("INSERT INTO guilds VALUES ('$guild')")
                it.execute("INSERT INTO ranks VALUES ('owner', '$guild', 0), ('member', '$guild', 1)")
                it.execute("INSERT INTO members VALUES ('$owner', '$guild', 'owner'), ('$member', '$guild', 'member')")
            }
            GuildDiscordBindings.create(connection)
            test(connection)
        }
    }
}
