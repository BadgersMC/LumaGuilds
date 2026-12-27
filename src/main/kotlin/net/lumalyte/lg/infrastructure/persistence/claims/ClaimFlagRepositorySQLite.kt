package net.lumalyte.lg.infrastructure.persistence.claims

import co.aikar.idb.Database

import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.ClaimFlagRepository
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.domain.values.Flag
import java.sql.SQLException
import java.util.*

class ClaimFlagRepositorySQLite(private val storage: Storage<Database>): ClaimFlagRepository {
    private val flags: MutableMap<UUID, MutableSet<Flag>> = mutableMapOf()

    init {
        createTable()
        preload()
    }

    override fun doesClaimHaveFlag(claimId: UUID, flag: Flag): Boolean {
        return flags[claimId]?.contains(flag) == true
    }

    override fun getByClaim(claimId: UUID): Set<Flag> {
        return flags[claimId]?.toSet() ?: setOf()
    }

    override fun add(claimId: UUID, flag: Flag): Boolean {
        try {
            val inserted = storage.insertClaimSetting(
                "INSERT INTO claim_flags (claim_id, flag) VALUES (?, ?)", claimId.toString(), flag.name,
            )
            if (inserted) flags.getOrPut(claimId) { mutableSetOf() }.add(flag)
            return inserted
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to add flag '$flag' for claim_id '$claimId' to the database. " +
                    "Cause: ${error.message}", error)
        }
    }

    override fun remove(claimId: UUID, flag: Flag): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_flags WHERE claim_id = ? AND flag = ?", claimId.toString(), flag.name,
            )
            if (removed == 0) return false
            flags[claimId]?.let { entries ->
                entries.remove(flag)
                if (entries.isEmpty()) flags.remove(claimId)
            }
            return true
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove flag '$flag' for claim_id '$claimId' from the " +
                    "database. Cause: ${error.message}", error)
        }
    }

    override fun removeByClaim(claimId: UUID): Boolean {
        try {
            val removed = storage.connection.executeUpdate(
                "DELETE FROM claim_flags WHERE claim_id = ?", claimId.toString(),
            )
            if (removed > 0) flags.remove(claimId)
            return removed > 0
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to remove all flags for claim $claimId from the database. " +
                    "Cause: ${error.message}", error)
        }
    }

    /**
     * Creates a new table to store claim flag data if it doesn't exist.
     */
    private fun createTable() {
        try {
            storage.connection.executeUpdate(
                "CREATE TABLE IF NOT EXISTS claim_flags (claim_id TEXT, flag TEXT, FOREIGN KEY (claim_id) " +
                        "REFERENCES claims(id), UNIQUE (claim_id, flag))"
            )
        } catch (error: SQLException) {
            throw DatabaseOperationException("Failed to create 'claim_flags' table. Cause: ${error.message}", error)
        }
    }

    /**
     * Fetches all claim flags from database and saves it to memory.
     */
    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM claim_flags")
        for (result in results) {
            val claimId = UUID.fromString(result.getString("claim_id"))
            val flag = Flag.valueOf(result.getString("flag"))
            flags.getOrPut(claimId) { mutableSetOf() }.add(flag)
        }
    }
}
