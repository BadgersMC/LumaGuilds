package net.lumalyte.lg.infrastructure.persistence.guilds

import java.sql.Connection
import java.util.UUID

/** Owner-scoped bindings must expire even when Discord delivery is disabled. */
internal object GuildDiscordBindings {
    private val inboxes = listOf("guild_discord_inbox", "guild_discord_mod_inbox", "guild_discord_admin_inbox")
    private val bindings = inboxes + listOf("guild_discord_companion", "guild_discord_webhook_routes")

    fun create(connection: Connection) {
        connection.createStatement().use { statement ->
            for (table in inboxes) {
                statement.execute("""CREATE TABLE IF NOT EXISTS $table (
                    guild_id VARCHAR(36) PRIMARY KEY, revision VARCHAR(64) NOT NULL,
                    channel_id VARCHAR(20) NOT NULL UNIQUE, generation VARCHAR(36) NOT NULL)""")
            }
            statement.execute("""CREATE TABLE IF NOT EXISTS guild_discord_companion (
                server_id VARCHAR(20) PRIMARY KEY, guild_id VARCHAR(36) NOT NULL UNIQUE, owner_id VARCHAR(36) NOT NULL,
                revision VARCHAR(36) NOT NULL, sync_roles INTEGER NOT NULL)""")
            statement.execute("""CREATE TABLE IF NOT EXISTS guild_discord_webhook_routes (
                guild_id VARCHAR(36) NOT NULL, stream VARCHAR(24) NOT NULL,
                owner_id VARCHAR(36) NOT NULL, credential VARCHAR(400) NOT NULL,
                PRIMARY KEY (guild_id, stream))""")
        }
    }

    // Keep grant records available for asynchronous revocation. Do no DDL inside this transaction.
    fun clear(connection: Connection, guild: UUID) {
        check(!connection.autoCommit) { "Discord cleanup requires the ownership or deletion transaction" }
        for (table in bindings) {
            connection.prepareStatement("DELETE FROM $table WHERE guild_id = ?").use {
                it.setString(1, guild.toString())
                it.executeUpdate()
            }
        }
    }
}
