package net.lumalyte.lg.infrastructure.persistence.claims

import co.aikar.idb.Database

import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.domain.values.ClaimPermission
import net.lumalyte.lg.application.persistence.ClaimPermissionRepository
import java.sql.SQLException
import java.util.*

class ClaimPermissionRepositorySQLite(private val storage: Storage<Database>): ClaimPermissionRepository {
    private val permissions: MutableMap<UUID, MutableSet<ClaimPermission>> = mutableMapOf()

    init {
        createTable()
        preload()
    }

    override fun doesClaimHavePermission(claimId: UUID, permission: ClaimPermission): Boolean {
        return permissions[claimId]?.contains(permission) == true
    }

    override fun getByClaim(claimId: UUID): Set<ClaimPermission> {
        return permissions[claimId]?.toSet() ?: setOf()
    }

    override fun add(claimId: UUID, permission: ClaimPermission): Boolean {
        try {
            val inserted = storage.insertClaimSetting(
                "INSERT INTO claim_default_permissions (claim_id, permission) VALUES (?, ?)",
                claimId.toString(), permission.name,
            )
            if (inserted) permissions.getOrPut(claimId) { mutableSetOf() }.add(permission)
            return inserted
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to add permission '$permission' for claim_id '$claimId' to the " +
                    "database. Cause: ${error.message}", error)
        }
    }

    override fun remove(claimId: UUID, permission: ClaimPermission): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_default_permissions WHERE claim_id = ? AND permission = ?", claimId.toString(), permission.name,
            )
            if (removed == 0) return false
            permissions[claimId]?.let { entries ->
                entries.remove(permission)
                if (entries.isEmpty()) permissions.remove(claimId)
            }
            return true
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove permission '$permission' for claim_id '$claimId' from " +
                    "the database. Cause: ${error.message}", error)
        }
    }

    override fun removeByClaim(claimId: UUID): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_default_permissions WHERE claim_id = ?", claimId.toString(),
            )
            if (removed > 0) permissions.remove(claimId)
            return removed > 0
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove all permissions for claim_id $claimId from the " +
                    "database. Cause: ${error.message}", error)
        }
    }

    /**
     * Creates a new table to store player permission data if it doesn't exist.
     */
    private fun createTable() {
        try {
            storage.connection.executeUpdate("CREATE TABLE IF NOT EXISTS claim_default_permissions (claim_id TEXT, " +
                    "permission TEXT, FOREIGN KEY(claim_id) REFERENCES claims(id), UNIQUE (claim_id, permission))")
        } catch (error: SQLException) {
            error.printStackTrace()
        }
    }

    /**
     * Fetches all player access permissions from database and saves it to memory.
     */
    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM claim_default_permissions")
        for (result in results) {
            try {
                val permission = ClaimPermission.valueOf(result.getString("permission"))
                permissions.getOrPut(UUID.fromString(result.getString("claim_id"))) { mutableSetOf() }.add(permission)
            }
            catch (error: IllegalArgumentException) {
                continue
            }
        }
    }
}
