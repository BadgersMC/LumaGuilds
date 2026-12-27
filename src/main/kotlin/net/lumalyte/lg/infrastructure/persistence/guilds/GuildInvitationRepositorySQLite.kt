package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.domain.entities.GuildInvitation
import net.lumalyte.lg.domain.entities.GuildInvitationLeaderboardEntry
import net.lumalyte.lg.infrastructure.persistence.getInstantNotNull
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

class GuildInvitationRepositorySQLite(private val storage: Storage<Database>) : GuildInvitationRepository {
    private val logger = Logger.getLogger(javaClass.name)
    private fun GuildInvitation.active(at: Instant) = timestamp.isAfter(at.minusSeconds(86400))

    private val invitations: MutableMap<Pair<UUID, UUID>, GuildInvitation> = mutableMapOf() // (playerId, guildId) -> Invitation

    init {
        // Table creation is handled by SQLiteMigrations (version 11)
        preload()
    }

    private fun preload() {
        val sql = "SELECT * FROM guild_invitations"

        try {
            val results = storage.connection.getResults(sql)
            for (result in results) {
                val invitation = mapResultSetToInvitation(result)
                invitations[Pair(invitation.invitedPlayerId, invitation.guildId)] = invitation
            }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to preload guild invitations", e)
        }
    }

    private fun mapResultSetToInvitation(rs: co.aikar.idb.DbRow): GuildInvitation {
        val guildId = UUID.fromString(rs.getString("guild_id"))
        val guildName = rs.getString("guild_name")
        val invitedPlayerId = UUID.fromString(rs.getString("invited_player_id"))
        val inviterPlayerId = UUID.fromString(rs.getString("inviter_player_id"))
        val inviterName = rs.getString("inviter_name")
        val timestamp = rs.getInstantNotNull("timestamp")

        return GuildInvitation(
            guildId = guildId,
            guildName = guildName,
            invitedPlayerId = invitedPlayerId,
            inviterPlayerId = inviterPlayerId,
            inviterName = inviterName,
            timestamp = timestamp
        )
    }

    override fun getByPlayer(playerId: UUID): List<GuildInvitation> {
        val now = Instant.now()
        return invitations.values.filter { it.invitedPlayerId == playerId && it.active(now) }.sortedBy { it.timestamp }
    }

    override fun getByPlayerAndGuild(playerId: UUID, guildId: UUID): GuildInvitation? =
        invitations[Pair(playerId, guildId)]?.takeIf { it.active(Instant.now()) }

    @Synchronized
    override fun add(invitation: GuildInvitation): Boolean = try {
        val key = invitation.invitedPlayerId to invitation.guildId
        val previous = invitations[key]
        val renewal = previous?.active(invitation.timestamp) == true
        val pendingSql = if (previous == null) """
            INSERT INTO guild_invitations (guild_name, inviter_player_id, inviter_name, timestamp, invited_player_id, guild_id)
            VALUES (?, ?, ?, ?, ?, ?)
        """.trimIndent() else """
            UPDATE guild_invitations SET guild_name = ?, inviter_player_id = ?, inviter_name = ?, timestamp = ?
            WHERE invited_player_id = ? AND guild_id = ?
        """.trimIndent()
        val historySql = """
            INSERT INTO guild_invitation_history (id, guild_id, inviter_player_id, invited_player_id, sent_at)
            VALUES (?, ?, ?, ?, ?)
        """.trimIndent()

        storage.connection.getConnection().use { connection ->
            val sqlite = connection.metaData.databaseProductName.equals("SQLite", ignoreCase = true)
            val previousAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                val pendingRows = connection.prepareStatement(pendingSql).use { statement ->
                    statement.setString(1, invitation.guildName)
                    statement.setString(2, invitation.inviterPlayerId.toString())
                    statement.setString(3, invitation.inviterName)
                    if (sqlite) statement.setString(4, invitation.timestamp.toString())
                    else statement.setTimestamp(4, java.sql.Timestamp.from(invitation.timestamp))
                    statement.setString(5, invitation.invitedPlayerId.toString())
                    statement.setString(6, invitation.guildId.toString())
                    statement.executeUpdate()
                }
                check(pendingRows == 1) { "Pending invitation write affected $pendingRows rows" }

                // A reminder refreshes delivery details but keeps the original officer's credit.
                if (!renewal) connection.prepareStatement(historySql).use { statement ->
                    statement.setString(1, UUID.randomUUID().toString())
                    statement.setString(2, invitation.guildId.toString())
                    statement.setString(3, invitation.inviterPlayerId.toString())
                    statement.setString(4, invitation.invitedPlayerId.toString())
                    statement.setLong(5, invitation.timestamp.toEpochMilli())
                    check(statement.executeUpdate() == 1) { "Invitation history insert failed" }
                }
                connection.commit()
            } catch (error: Exception) {
                runCatching { connection.rollback() }.onFailure(error::addSuppressed)
                throw error
            } finally {
                runCatching { connection.autoCommit = previousAutoCommit }
            }
        }

        invitations[key] = invitation
        true
    } catch (error: Exception) {
        logger.log(Level.SEVERE, "Guild invitation write failed for guild ${invitation.guildId}", error)
        false
    }

    override fun remove(playerId: UUID, guildId: UUID): Boolean {
        val sql = "DELETE FROM guild_invitations WHERE invited_player_id = ? AND guild_id = ?"

        return try {
            val rowsAffected = storage.connection.executeUpdate(sql, playerId.toString(), guildId.toString())
            if (rowsAffected > 0) {
                invitations.remove(Pair(playerId, guildId))
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }

    override fun removeAllForPlayer(playerId: UUID): Boolean {
        val sql = "DELETE FROM guild_invitations WHERE invited_player_id = ?"

        return try {
            val rowsAffected = storage.connection.executeUpdate(sql, playerId.toString())
            if (rowsAffected > 0) {
                invitations.keys.removeAll { it.first == playerId }
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }

    override fun removeAllForGuild(guildId: UUID): Boolean {
        val sql = "DELETE FROM guild_invitations WHERE guild_id = ?"

        return try {
            val rowsAffected = storage.connection.executeUpdate(sql, guildId.toString())
            if (rowsAffected > 0) {
                invitations.keys.removeAll { it.second == guildId }
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }

    override fun hasInvitation(playerId: UUID, guildId: UUID): Boolean =
        getByPlayerAndGuild(playerId, guildId) != null

    override fun getInvitationCount(playerId: UUID): Int =
        getByPlayer(playerId).size

    @Synchronized
    override fun removeOlderThan(olderThan: Long): Int {
        val cutoffTime = Instant.ofEpochSecond(olderThan)
        if (invitations.values.none { it.timestamp.isBefore(cutoffTime) }) return 0
        return try {
            val rowsAffected = storage.connection.getConnection().use { connection ->
                val sqlite = connection.metaData.databaseProductName.equals("SQLite", ignoreCase = true)
                // Both ISO-8601 and legacy SQLite DATETIME values are accepted on preload.
                // Normalize the separator and ignore fractional seconds at the whole-second cutoff.
                val sql = if (sqlite) "DELETE FROM guild_invitations WHERE replace(substr(timestamp, 1, 19), ' ', 'T') < ?"
                    else "DELETE FROM guild_invitations WHERE timestamp < ?"
                connection.prepareStatement(sql).use { statement ->
                    if (sqlite) statement.setString(1, cutoffTime.toString().take(19))
                    else statement.setTimestamp(1, java.sql.Timestamp.from(cutoffTime))
                    statement.executeUpdate()
                }
            }
            invitations.entries.removeIf { it.value.timestamp.isBefore(cutoffTime) }
            rowsAffected
        } catch (e: SQLException) {
            logger.log(Level.WARNING, "Expired guild invitation cleanup failed", e)
            0
        }
    }

    override fun getInvitationLeaderboard(guildId: UUID, limit: Int): List<GuildInvitationLeaderboardEntry> {
        if (limit <= 0) return emptyList()
        return storage.connection.getResults(
            """
            SELECT inviter_player_id, COUNT(*) AS invite_count
            FROM guild_invitation_history
            WHERE guild_id = ?
            GROUP BY inviter_player_id
            ORDER BY invite_count DESC, inviter_player_id ASC
            LIMIT ?
            """.trimIndent(),
            guildId.toString(),
            limit
        ).map { row ->
            GuildInvitationLeaderboardEntry(
                inviterPlayerId = UUID.fromString(row.getString("inviter_player_id")),
                inviteCount = row.getInt("invite_count")
            )
        }
    }

    override fun getInvitationLeaderboardPage(
        guildId: UUID,
        offset: Int,
        limit: Int
    ): List<GuildInvitationLeaderboardEntry> {
        if (limit <= 0) return emptyList()
        return storage.connection.getResults(
            """
            SELECT inviter_player_id, COUNT(*) AS invite_count
            FROM guild_invitation_history
            WHERE guild_id = ?
            GROUP BY inviter_player_id
            ORDER BY invite_count DESC, inviter_player_id ASC
            LIMIT ? OFFSET ?
            """.trimIndent(),
            guildId.toString(),
            limit,
            offset.coerceAtLeast(0)
        ).map { row ->
            GuildInvitationLeaderboardEntry(
                inviterPlayerId = UUID.fromString(row.getString("inviter_player_id")),
                inviteCount = row.getInt("invite_count")
            )
        }
    }

    override fun getInvitationLeaderboardInviterCount(guildId: UUID): Int =
        storage.connection.getFirstRow(
            "SELECT COUNT(DISTINCT inviter_player_id) AS total FROM guild_invitation_history WHERE guild_id = ?",
            guildId.toString()
        )?.getInt("total") ?: 0

    override fun getSentInvitationCount(guildId: UUID): Int =
        storage.connection.getFirstRow(
            "SELECT COUNT(*) AS total FROM guild_invitation_history WHERE guild_id = ?",
            guildId.toString()
        )?.getInt("total") ?: 0
}
