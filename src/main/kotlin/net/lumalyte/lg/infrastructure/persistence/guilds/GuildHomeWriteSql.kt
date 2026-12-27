package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.application.persistence.GuildHomeAccessState
import net.lumalyte.lg.infrastructure.persistence.migrations.GuildHomeAccessGrantSchema
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import java.sql.Connection
import java.util.UUID

/** Serialize reconcile and rename before reading the mutable set of home names. */
internal fun lockNamedHomeGuild(connection: Connection, dialect: SqlDialect, guildId: UUID): Boolean {
    if (dialect == SqlDialect.SQLITE) {
        // Take the SQLite writer lock before entering any read snapshot.
        return connection.prepareStatement("UPDATE guilds SET id = id WHERE id = ?").use {
            it.setString(1, guildId.toString())
            it.executeUpdate() == 1
        }
    }
    return connection.prepareStatement("SELECT id FROM guilds WHERE id = ? FOR UPDATE").use {
        it.setString(1, guildId.toString())
        it.executeQuery().use { rows -> rows.next() }
    }
}

internal fun readGuildHomeAccessState(connection: Connection, guildId: UUID, homeName: String): GuildHomeAccessState {
    val ready = connection.prepareStatement(
        "SELECT state FROM ${GuildHomeAccessGrantSchema.POLICY} WHERE guild_id = ?",
    ).use {
        it.setString(1, guildId.toString())
        it.executeQuery().use { rows -> rows.next() && rows.getString(1) == "READY" }
    }
    if (!ready) return GuildHomeAccessState.UNRECONCILED
    return connection.prepareStatement(
        "SELECT state FROM ${GuildHomeAccessGrantSchema.GRANTS} WHERE guild_id = ? AND home_name = ?",
    ).use {
        it.setString(1, guildId.toString())
        it.setString(2, homeName)
        it.executeQuery().use { rows ->
            if (rows.next()) GuildHomeAccessState.valueOf(rows.getString(1))
            else GuildHomeAccessState.REVIEW_REQUIRED
        }
    }
}
