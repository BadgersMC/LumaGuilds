package net.lumalyte.lg.infrastructure.persistence.claims

import co.aikar.idb.Database

import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.PlayerAccessRepository
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.domain.values.ClaimPermission
import java.sql.SQLException
import java.util.*

class PlayerAccessRepositorySQLite(private val storage: Storage<Database>): PlayerAccessRepository {
    private val playerAccess: MutableMap<UUID, MutableMap<UUID, MutableSet<ClaimPermission>>> = mutableMapOf()

    init {
        createTable()
        preload()
    }

    override fun doesPlayerHavePermission(playerId: UUID, claimId: UUID, permission: ClaimPermission): Boolean {
        return playerAccess[claimId]?.get(playerId)?.contains(permission) == true
    }

    override fun getForAllPlayersInClaim(claimId: UUID): Map<UUID, Set<ClaimPermission>> {
        return playerAccess[claimId]?.toMap() ?: emptyMap()
    }

    override fun getForPlayerInClaim(claimId: UUID, playerId: UUID): Set<ClaimPermission> {
        return playerAccess[claimId]?.get(playerId)?.toSet() ?: emptySet()
    }

    override fun getPlayersWithPermissionInClaim(claimId: UUID): Set<UUID> {
        return playerAccess[claimId]?.keys?.toSet() ?: emptySet()
    }

    override fun add(claimId: UUID, playerId: UUID, permission: ClaimPermission): Boolean {
        try {
            val inserted = storage.insertClaimSetting(
                "INSERT INTO claim_player_permissions (claim_id, player_id, permission) VALUES (?, ?, ?)",
                claimId.toString(), playerId.toString(), permission.name,
            )
            if (inserted) {
                playerAccess.getOrPut(claimId) { mutableMapOf() }.getOrPut(playerId) { mutableSetOf() }.add(permission)
            }
            return inserted
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to add permission '${permission}' for claim_id '$claimId' to " +
                    "the database. Cause: ${error.message}", error)
        }
    }

    override fun remove(claimId: UUID, playerId: UUID, permission: ClaimPermission): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_player_permissions WHERE claim_id = ? AND player_id = ? AND permission = ?",
                claimId.toString(), playerId.toString(), permission.name,
            )
            if (removed == 0) return false
            playerAccess[claimId]?.let { players ->
                players[playerId]?.let { permissions ->
                    permissions.remove(permission)
                    if (permissions.isEmpty()) players.remove(playerId)
                }
                if (players.isEmpty()) playerAccess.remove(claimId)
            }
            return true
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove permission '$permission' for player_id '$playerId' " +
                    "in claim_id '$claimId' from the database. Cause: ${error.message}", error)
        }
    }

    override fun removeByPlayer(claimId: UUID, playerId: UUID): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_player_permissions WHERE claim_id = ? AND player_id = ?",
                claimId.toString(), playerId.toString(),
            )
            if (removed == 0) return false
            playerAccess[claimId]?.let { players ->
                players.remove(playerId)
                if (players.isEmpty()) playerAccess.remove(claimId)
            }
            return true
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove permissions for player_id '$playerId' " +
                    "in claim_id '$claimId' from the database. Cause: ${error.message}", error)
        }
    }

    override fun removeByClaim(claimId: UUID): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_player_permissions WHERE claim_id = ?", claimId.toString(),
            )
            if (removed > 0) playerAccess.remove(claimId)
            return removed > 0
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove permissions for claim_id '$claimId' from the " +
                    "database. Cause: ${error.message}", error)
        }
    }

    /**
     * Creates a new table to store player permission data if it doesn't exist.
     */
    private fun createTable() {
        try {
            storage.connection.executeUpdate("CREATE TABLE IF NOT EXISTS claim_player_permissions (claim_id TEXT, " +
                    "player_id TEXT, permission TEXT, FOREIGN KEY(claim_id) REFERENCES claims(id), UNIQUE (claim_id, " +
                    "player_id, permission));")
        } catch (error: SQLException) {
            error.printStackTrace()
        }
    }

    /**
     * Fetches all player access permissions from database and saves it to memory.
     */
    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM claim_player_permissions")
        for (result in results) {
            val playerId = UUID.fromString(result.getString("player_id"))
            val claimId = UUID.fromString(result.getString("claim_id"))
            try {
                val permission = ClaimPermission.valueOf(result.getString("permission"))
                val claimPlayers = playerAccess
                    .getOrPut(claimId) { mutableMapOf(playerId to mutableSetOf()) }
                claimPlayers.getOrPut(playerId) { mutableSetOf() }.add(permission)
            }
            catch (error: IllegalArgumentException) {
                continue
            }
        }
    }
}
