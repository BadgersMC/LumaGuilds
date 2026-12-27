package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import java.sql.Connection
import java.util.UUID

/**
 * Read the complete logical guild audience from one committed DB statement. This deliberately
 * ignores staff override and online-recipient lists. It never expands an already accepted
 * message to newly allied guilds; the caller must compare the saved admission snapshot.
 */
internal class GuildWebhookAudienceSQL(private val clock: java.time.Clock = java.time.Clock.systemUTC()) {
    data class Alliance(val id: UUID, val revision: String)
    @ConsistentCopyVisibility
    data class Audience internal constructor(
        val source: UUID,
        val rank: UUID,
        val joinedAt: String,
        val alliances: Map<UUID, Alliance>,
    ) {
        val guilds: Set<UUID> get() = alliances.keys + source
    }

    fun capture(connection: Connection, sender: UUID, stream: GuildWebhookStream): Audience? {
        if (stream == GuildWebhookStream.ACTIVITY) return null
        return connection.prepareStatement(SELECT_AUDIENCE).use { statement ->
            statement.setLong(1, clock.millis())
            statement.setString(2, stream.name)
            statement.setString(3, sender.toString())
            statement.executeQuery().use { row ->
                if (!row.next()) return null
                val source = uuid(row.getString("source")) ?: return null
                val rank = uuid(row.getString("rank_id")) ?: return null
                val joinedAt = row.getString("joined_at") ?: return null
                val priority = row.getInt("rank_priority")
                if (row.wasNull() || priority < 0 || row.getString("valid_guild") == null || row.getInt("muted") != 0) return null
                val permissions = row.getString("rank_permissions").orEmpty().split(',').toSet()
                if (!allows(stream, priority, permissions)) return null

                val allies = mutableMapOf<UUID, Alliance>()
                do {
                    if (uuid(row.getString("source")) != source || uuid(row.getString("rank_id")) != rank ||
                        row.getString("joined_at") != joinedAt
                    ) return null
                    val allianceId = row.getString("alliance_id") ?: continue
                    // The domain model forbids expiry on allies. An invalid live row must not narrow consent.
                    if (row.getString("alliance_expiry") != null || row.getString("valid_ally") == null) return null
                    val ally = uuid(row.getString("ally")) ?: return null
                    val id = uuid(allianceId) ?: return null
                    val revision = row.getString("alliance_revision") ?: return null
                    if (ally == source || allies.put(ally, Alliance(id, revision)) != null) return null
                } while (row.next())
                Audience(source, rank, joinedAt, java.util.Map.copyOf(allies))
            }
        }
    }

    private fun allows(stream: GuildWebhookStream, priority: Int, permissions: Set<String>): Boolean =
        when (stream) {
            GuildWebhookStream.ACTIVITY -> false
            GuildWebhookStream.GUILD_CHAT, GuildWebhookStream.ALLY_CHAT -> true
            GuildWebhookStream.MODERATOR_CHAT -> priority == 0 ||
                RankPermission.MODERATE_CHAT.name in permissions || RankPermission.MANAGE_MEMBERS.name in permissions
            GuildWebhookStream.ADMIN_CHAT -> priority == 0 || RankPermission.GUILD_ADMIN_CHAT.name in permissions
        }

    private fun uuid(raw: String?): UUID? =
        raw?.let { runCatching { UUID.fromString(it) }.getOrNull()?.takeIf { id -> id.toString() == it } }

    private companion object {
        const val SELECT_AUDIENCE = """
            SELECT m.guild_id AS source, m.rank_id, m.joined_at, g.id AS valid_guild,
                   r.priority AS rank_priority, r.permissions AS rank_permissions,
                   a.id AS alliance_id, a.updated_at AS alliance_revision, a.expires_at AS alliance_expiry,
                   CASE WHEN a.guild_a = m.guild_id THEN a.guild_b ELSE a.guild_a END AS ally,
                   other.id AS valid_ally,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM guild_penalties p WHERE p.guild_id = m.guild_id AND p.penalty_type = 'GUILD_MUTE'
                        AND p.amount IS NOT NULL AND p.amount > 0 AND (p.created_at + p.amount) > ?
                   ) THEN 1 ELSE 0 END AS muted
            FROM members m
            LEFT JOIN guilds g ON g.id = m.guild_id
            LEFT JOIN ranks r ON r.id = m.rank_id AND r.guild_id = m.guild_id
            LEFT JOIN relations a ON ? = 'ALLY_CHAT' AND a.type = 'ALLY' AND a.status = 'ACTIVE'
                 AND (a.guild_a = m.guild_id OR a.guild_b = m.guild_id)
            LEFT JOIN guilds other ON other.id = CASE WHEN a.guild_a = m.guild_id THEN a.guild_b ELSE a.guild_a END
            WHERE m.player_id = ?
        """
    }
}
