package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.services.GuildWebhookCredentialCipher
import net.lumalyte.lg.infrastructure.services.GuildWebhookDestination
import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import java.sql.Connection
import java.util.UUID

/**
 * Stores only encrypted routes. Call reconcile/delete inside ownership change and disband
 * transactions before enrolling this store in the runtime. No credentials appear in status output.
 */
internal class GuildWebhookRouteRepositorySQL(private val cipher: GuildWebhookCredentialCipher) {
    fun isOwner(connection: Connection, guild: UUID, owner: UUID): Boolean =
        connection.prepareStatement(
            "SELECT (" + OWNER_QUERY.replace("GUILD_ID", "g.id") + ") FROM guilds g WHERE g.id = ?",
        ).use { statement ->
            statement.setString(1, owner.toString())
            statement.setString(2, guild.toString())
            statement.executeQuery().use { row -> row.next() && row.getInt(1) == 1 }
        }

    /** An admission cache can hold this without retaining the credential or its plaintext URI. */
    data class RouteStamp(
        val scope: GuildWebhookCredentialCipher.Scope,
        val revision: String,
    )

    data class LinkedRoute(
        val scope: GuildWebhookCredentialCipher.Scope,
        val destination: GuildWebhookDestination,
        val revision: String,
    )

    fun find(connection: Connection, scope: GuildWebhookCredentialCipher.Scope): GuildWebhookDestination? =
        readEncrypted(connection, scope)?.let { cipher.decrypt(scope, it) }

    fun findLinked(connection: Connection, guild: UUID, stream: GuildWebhookStream): LinkedRoute? {
        val scope = linkedScope(connection, guild, stream) ?: return null
        val credential = readEncrypted(connection, scope) ?: return null
        val destination = cipher.decrypt(scope, credential) ?: return null
        return LinkedRoute(scope, destination, revision(credential))
    }

    fun findStamp(connection: Connection, guild: UUID, stream: GuildWebhookStream): RouteStamp? {
        val scope = linkedScope(connection, guild, stream) ?: return null
        val credential = readEncrypted(connection, scope) ?: return null
        return RouteStamp(scope, revision(credential))
    }

    fun resolveStamp(connection: Connection, stamp: RouteStamp): LinkedRoute? {
        val credential = readEncrypted(connection, stamp.scope) ?: return null
        if (revision(credential) != stamp.revision) return null
        val destination = cipher.decrypt(stamp.scope, credential) ?: return null
        return LinkedRoute(stamp.scope, destination, stamp.revision)
    }

    fun activityGuilds(connection: Connection): List<UUID> =
        connection.prepareStatement("SELECT guild_id FROM " + TABLE + " WHERE stream = ?").use { statement ->
            statement.setString(1, GuildWebhookStream.ACTIVITY.name)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        runCatching { UUID.fromString(rows.getString(1)) }.getOrNull()?.let(::add)
                    }
                }
            }
        }

    private fun linkedScope(connection: Connection, guild: UUID, stream: GuildWebhookStream): GuildWebhookCredentialCipher.Scope? {
        val owner = connection.prepareStatement("SELECT owner_id FROM " + TABLE + " WHERE guild_id = ? AND stream = ?")
            .use { statement ->
                statement.setString(1, guild.toString())
                statement.setString(2, stream.name)
                statement.executeQuery().use { row ->
                    if (row.next()) runCatching { UUID.fromString(row.getString(1)) }.getOrNull() else null
                }
            } ?: return null
        return GuildWebhookCredentialCipher.Scope(guild, owner, stream)
    }

    fun isCurrent(connection: Connection, route: LinkedRoute): Boolean =
        readEncrypted(connection, route.scope)?.let { revision(it) == route.revision } == true

    private fun revision(encrypted: String): String = java.util.HexFormat.of().formatHex(
        java.security.MessageDigest.getInstance("SHA-256").digest(encrypted.encodeToByteArray()),
    )

    private fun readEncrypted(connection: Connection, scope: GuildWebhookCredentialCipher.Scope): String? {
        return connection.prepareStatement(READ_SQL).use { statement ->
            statement.setString(1, scope.guild.toString())
            statement.setString(2, scope.stream.name)
            statement.setString(3, scope.owner.toString())
            statement.setString(4, scope.owner.toString())
            statement.executeQuery().use { row ->
                if (!row.next()) null else row.getString(1)
            }
        }
    }

    fun save(
        connection: Connection,
        dialect: SqlDialect,
        scope: GuildWebhookCredentialCipher.Scope,
        destination: GuildWebhookDestination,
    ): Boolean {
        val conflict = if (dialect == SqlDialect.MARIADB) {
            "ON DUPLICATE KEY UPDATE owner_id = VALUES(owner_id), credential = VALUES(credential)"
        } else {
            "ON CONFLICT(guild_id, stream) DO UPDATE SET owner_id = excluded.owner_id, credential = excluded.credential"
        }
        return connection.prepareStatement(WRITE_SQL + conflict).use { statement ->
            statement.setString(1, scope.guild.toString())
            statement.setString(2, scope.stream.name)
            statement.setString(3, scope.owner.toString())
            statement.setString(4, cipher.encrypt(scope, destination))
            statement.setString(5, scope.guild.toString())
            statement.setString(6, scope.owner.toString())
            statement.executeUpdate() > 0
        }
    }

    fun remove(connection: Connection, scope: GuildWebhookCredentialCipher.Scope): Boolean =
        connection.prepareStatement(REMOVE_SQL).use { statement ->
            statement.setString(1, scope.guild.toString())
            statement.setString(2, scope.stream.name)
            statement.setString(3, scope.owner.toString())
            statement.setString(4, scope.owner.toString())
            statement.executeUpdate() == 1
        }

    companion object {
        const val TABLE = "guild_discord_webhook_routes"

        private const val OWNER_QUERY =
            "SELECT CASE WHEN COUNT(*) = 1 AND MAX(m.player_id) = ? THEN 1 ELSE 0 END " +
                "FROM members m JOIN ranks r ON r.id = m.rank_id AND r.guild_id = m.guild_id " +
                "WHERE m.guild_id = GUILD_ID AND r.priority = 0"

        private val READ_SQL = "SELECT w.credential FROM " + TABLE + " w " +
            "WHERE w.guild_id = ? AND w.stream = ? AND w.owner_id = ? AND (" +
            OWNER_QUERY.replace("GUILD_ID", "w.guild_id") + ") = 1"

        private val WRITE_SQL = "INSERT INTO " + TABLE + " (guild_id, stream, owner_id, credential) " +
            "SELECT ?, ?, ?, ? FROM guilds g WHERE g.id = ? AND (" +
            OWNER_QUERY.replace("GUILD_ID", "g.id") + ") = 1 "

        private val REMOVE_SQL = "DELETE FROM " + TABLE + " WHERE guild_id = ? AND stream = ? AND owner_id = ? AND (" +
            OWNER_QUERY.replace("GUILD_ID", TABLE + ".guild_id") + ") = 1"

        fun create(connection: Connection) {
            connection.createStatement().use { statement ->
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS " + TABLE + " (" +
                        "guild_id VARCHAR(36) NOT NULL, stream VARCHAR(24) NOT NULL, " +
                        "owner_id VARCHAR(36) NOT NULL, credential VARCHAR(400) NOT NULL, " +
                        "PRIMARY KEY (guild_id, stream))",
                )
            }
        }

        fun clear(connection: Connection, guild: UUID) {
            connection.prepareStatement("DELETE FROM " + TABLE + " WHERE guild_id = ?").use { statement ->
                statement.setString(1, guild.toString())
                statement.executeUpdate()
            }
        }
    }
}
