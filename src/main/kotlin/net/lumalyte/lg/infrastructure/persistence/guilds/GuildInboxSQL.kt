package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL.RouteStamp
import net.lumalyte.lg.infrastructure.services.GuildBotAccess
import java.sql.Connection
import java.util.UUID

/** A binding is consent to one channel for exactly one encrypted route revision. */
internal class GuildInboxSQL(private val routes: GuildWebhookRouteRepositorySQL, private val policy: GuildBotAccess) {
    val companionStore = GuildCompanionSQL(routes, policy)
    private val audience = GuildWebhookAudienceSQL()
    data class Admission(val route: RouteStamp, val generation: String, val member: GuildWebhookAudienceSQL.Audience)

    private fun bindings(c: Connection): Map<String, Pair<GuildWebhookStream, String>> = buildMap {
        c.createStatement().use { s ->
            for ((stream, table) in tables) {
                s.executeQuery("SELECT channel_id, generation FROM $table").use { rows ->
                    while (rows.next()) {
                        check(put(rows.getString(1), stream to rows.getString(2)) == null)
                    }
                }
            }
        }
    }

    fun channels(c: Connection) = bindings(c).mapValues { it.value.second }

    fun status(c: Connection, stamp: RouteStamp): String? = c.prepareStatement(
        "SELECT channel_id FROM ${tables.getValue(stamp.scope.stream)} WHERE guild_id = ? AND revision = ?",
    ).use { s ->
        s.setString(1, stamp.scope.guild.toString())
        s.setString(2, stamp.revision)
        s.executeQuery().use { if (it.next()) it.getString(1) else null }
    }

    fun enable(c: Connection, stamp: RouteStamp, channel: String): Boolean {
        check(c.autoCommit) { "Inbox changes require a standalone connection" }
        return c.committingTransaction { replaceChannel(c, stamp, channel) }
    }

    private fun replaceChannel(c: Connection, stamp: RouteStamp, channel: String): Boolean {
        val guild = stamp.scope.guild
        if (!policy.allows(guild, stamp.scope.owner) || stamp.scope.stream !in tables ||
            !channel.matches(Regex("[0-9]{17,20}")) || routes.findStamp(c, guild, stamp.scope.stream) != stamp
        ) return false
        if (status(c, stamp) == channel) return true
        if (channel in channels(c)) return false
        GuildDiscordBindings.clearInbox(c, guild, stamp.scope.stream)
        return c.prepareStatement(
            "INSERT INTO ${tables.getValue(stamp.scope.stream)} (guild_id, revision, channel_id, generation) VALUES (?, ?, ?, ?)",
        ).use { s ->
            s.setString(1, guild.toString())
            s.setString(2, stamp.revision)
            s.setString(3, channel)
            s.setString(4, UUID.randomUUID().toString())
            check(s.executeUpdate() == 1) { "Expected one channel binding" }
            true
        }
    }

    fun disable(c: Connection, stamp: RouteStamp) {
        c.prepareStatement("DELETE FROM ${tables.getValue(stamp.scope.stream)} WHERE guild_id = ? AND revision = ?").use { s ->
            s.setString(1, stamp.scope.guild.toString())
            s.setString(2, stamp.revision)
            s.executeUpdate()
        }
    }

    fun admit(c: Connection, channel: String, player: UUID): Admission? {
        val (stream, generation) = c.prepareStatement(lookup).use { statement ->
            for (index in 1..tables.size) statement.setString(index, channel)
            statement.executeQuery().use { rows ->
                if (!rows.next()) return null
                val match = GuildWebhookStream.valueOf(rows.getString(1)) to rows.getString(2)
                if (rows.next()) return null
                match
            }
        }
        val member = audience.capture(c, player, stream) ?: return null
        val stamp = routes.findStamp(c, member.source, stream) ?: return null
        if (!policy.allows(stamp.scope.guild, stamp.scope.owner) || status(c, stamp) != channel) return null
        return Admission(stamp, generation, member)
    }

    companion object {
        private val tables = GuildDiscordBindings.inboxes
        private val lookup = tables.entries.joinToString(" UNION ALL ") { (stream, table) ->
            "SELECT '$stream', generation FROM $table WHERE channel_id = ?"
        }

        fun supports(stream: GuildWebhookStream?) = stream != null && stream in tables
    }
}
