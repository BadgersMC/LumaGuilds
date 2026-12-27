package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.utils.RankNameContent

import co.aikar.idb.Database
import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import org.slf4j.LoggerFactory
import java.sql.SQLException
import java.util.UUID

class RankRepositorySQLite(private val storage: Storage<Database>) : RankRepository {

    private val ranks: MutableMap<UUID, Rank> = mutableMapOf()

    init {
        createRankTable()
        preload()
    }
    
    private fun createRankTable() {
        val sql = """
            CREATE TABLE IF NOT EXISTS ranks (
                id TEXT PRIMARY KEY,
                guild_id TEXT NOT NULL,
                name TEXT NOT NULL,
                priority INTEGER NOT NULL DEFAULT 0,
                permissions TEXT,
                icon TEXT,
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE
            );
        """.trimIndent()
        
        try {
            storage.connection.executeUpdate(sql)
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to create ranks table", e)
        }
    }
    
    private fun preload() {
        val sql = "SELECT * FROM ranks ORDER BY guild_id, priority"

        try {
            val results = storage.connection.getResults(sql)
            for (result in results) {
                val rank = mapResultSetToRank(result)
                ranks[rank.id] = rank
                // Self-clean: persist the parsed (cleaned) set back when the stored
                // permissions column contains values that no longer exist in the enum.
                // Atomic per-row UPDATE, converges after one boot — no operator SQL needed.
                val rawPermissions = result.getString("permissions")
                if (hasStalePermissions(rawPermissions, rank.permissions)) {
                    val cleaned = rank.permissions.joinToString(",") { it.name }
                    storage.connection.executeUpdate(
                        "UPDATE ranks SET permissions = ? WHERE id = ?",
                        cleaned,
                        rank.id.toString()
                    )
                    logger.info("Cleaned stale permissions for rank {} (stored '{}' -> '{}')", rank.id, rawPermissions, cleaned)
                }
            }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to preload ranks", e)
        }
    }
    
    private fun mapResultSetToRank(rs: co.aikar.idb.DbRow): Rank {
        val id = UUID.fromString(rs.getString("id"))
        val guildId = UUID.fromString(rs.getString("guild_id"))
        val name = rs.getString("name")
        val priority = rs.getInt("priority")
        val permissionsStr = rs.getString("permissions")
        val icon = rs.getString("icon")

        val permissions = parseRankPermissions(permissionsStr)

        return Rank(
            id = id,
            guildId = guildId,
            name = name,
            priority = priority,
            permissions = permissions,
            icon = icon
        )
    }
    
    override fun getAll(): Set<Rank> = ranks.values.toSet()
    
    override fun getById(id: UUID): Rank? = ranks[id]
    
    override fun getByGuild(guildId: UUID): Set<Rank> = ranks.values.filter { it.guildId == guildId }.toSet()
    
    override fun getByName(guildId: UUID, name: String): Rank? = 
        ranks.values.find {
            it.guildId == guildId && RankNameContent.plain(it.name)
                .equals(RankNameContent.plain(name), ignoreCase = true)
        }
    
    override fun getDefaultRank(guildId: UUID): Rank? {
        return getByGuild(guildId).maxByOrNull { it.priority }
    }
    
    override fun getHighestRank(guildId: UUID): Rank? {
        return getByGuild(guildId).minByOrNull { it.priority }
    }
    
    override fun add(rank: Rank): Boolean {
        val sql = """
            INSERT INTO ranks (id, guild_id, name, priority, permissions, icon)
            VALUES (?, ?, ?, ?, ?, ?)
        """.trimIndent()

        return try {
            val permissionsStr = rank.permissions.joinToString(",") { it.name }
            val rowsAffected = storage.connection.executeUpdate(sql,
                rank.id.toString(),
                rank.guildId.toString(),
                rank.name,
                rank.priority,
                permissionsStr,
                rank.icon
            )
            if (rowsAffected > 0) {
                ranks[rank.id] = rank
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    override fun update(rank: Rank): Boolean {
        val sql = """
            UPDATE ranks SET name = ?, priority = ?, permissions = ?, icon = ?
            WHERE id = ?
        """.trimIndent()

        return try {
            val permissionsStr = rank.permissions.joinToString(",") { it.name }
            val rowsAffected = storage.connection.executeUpdate(sql,
                rank.name,
                rank.priority,
                permissionsStr,
                rank.icon,
                rank.id.toString()
            )
            if (rowsAffected > 0) {
                ranks[rank.id] = rank
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    override fun migrateAndRemove(
        source: Rank,
        target: Rank,
        members: net.lumalyte.lg.application.persistence.MemberRepository,
        expected: Set<net.lumalyte.lg.domain.entities.Member>,
    ): Boolean {
        if (ranks[source.id] != source || ranks[target.id] != target) return false
        if (members !is MemberRepositorySQLite || !members.migrateRank(source, target, expected)) return false
        ranks.remove(source.id)
        return true
    }

    override fun remove(rankId: UUID): Boolean {
        val sql = "DELETE FROM ranks WHERE id = ?"
        
        return try {
            val rowsAffected = storage.connection.executeUpdate(sql, rankId.toString())
            if (rowsAffected > 0) {
                ranks.remove(rankId)
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    override fun removeByGuild(guildId: UUID): Boolean {
        val sql = "DELETE FROM ranks WHERE guild_id = ?"
        
        return try {
            val rowsAffected = storage.connection.executeUpdate(sql, guildId.toString())
            // A parent deletion may already have cascaded the rows; still evict cached ranks.
            ranks.entries.removeIf { it.value.guildId == guildId }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    override fun isNameTaken(guildId: UUID, name: String): Boolean = getByName(guildId, name) != null

    override fun getNextPriority(guildId: UUID): Int {
        val existingRanks = getByGuild(guildId)
        return if (existingRanks.isEmpty()) 0 else existingRanks.maxOf { it.priority } + 1
    }

    override fun getCountByGuild(guildId: UUID): Int = getByGuild(guildId).size

    companion object {
        private val logger = LoggerFactory.getLogger(RankRepositorySQLite::class.java)

        /**
         * Parses a stored `permissions` column into enum values, skipping unknown names.
         *
         * Self-heals enum/DB drift: permission values removed from [RankPermission]
         * (e.g. `EXPORT_BANK_DATA` after the CSV export removal, #90) remain in live
         * rank rows and must not crash preload. Unknown names are dropped with a warning;
         * the cleaned set is persisted the next time the rank is saved.
         */
        fun parseRankPermissions(permissionsStr: String?): Set<RankPermission> {
            if (permissionsStr.isNullOrBlank()) return emptySet()
            return permissionsStr.split(",")
                .filter { it.isNotBlank() }
                .mapNotNull { raw ->
                    val name = raw.trim()
                    try {
                        RankPermission.valueOf(name)
                    } catch (e: IllegalArgumentException) {
                        logger.warn("Unknown rank permission '$name' in DB — ignoring (cleaned on next rank save)")
                        null
                    }
                }
                .toSet()
        }

        /**
         * True when the stored `permissions` column contains values not present in
         * [RankPermission] — i.e. the row needs its cleaned set written back.
         * Order and duplicates in the stored string do not count as stale.
         */
        fun hasStalePermissions(permissionsStr: String?, parsed: Set<RankPermission>): Boolean {
            if (permissionsStr.isNullOrBlank()) return false
            val storedTokens = permissionsStr.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
            return storedTokens != parsed.map { it.name }.toSet()
        }
    }

    override fun swapPriorities(rankAId: UUID, rankBId: UUID): Boolean {
        val rankA = ranks[rankAId] ?: return false
        val rankB = ranks[rankBId] ?: return false
        if (rankA.guildId != rankB.guildId) return false
        val tempPriority = Int.MAX_VALUE
        val sql = "UPDATE ranks SET priority = ? WHERE id = ?"
        return try {
            val committed = storage.connection.createTransaction { stmt ->
                val n1 = stmt.executeUpdateQuery(sql, tempPriority, rankAId.toString())
                val n2 = stmt.executeUpdateQuery(sql, rankA.priority, rankBId.toString())
                val n3 = stmt.executeUpdateQuery(sql, rankB.priority, rankAId.toString())
                if (n1 != 1 || n2 != 1 || n3 != 1) {
                    println("ERROR [RankRepositorySQLite] swapPriorities row counts unexpected (n1=$n1 n2=$n2 n3=$n3) — rolling back")
                    false
                } else true
            }
            if (committed) {
                ranks[rankAId] = rankA.copy(priority = rankB.priority)
                ranks[rankBId] = rankB.copy(priority = rankA.priority)
                true
            } else {
                println("ERROR [RankRepositorySQLite] swapPriorities($rankAId, $rankBId): transaction did not commit")
                false
            }
        } catch (e: java.sql.SQLException) {
            println("ERROR [RankRepositorySQLite] swapPriorities($rankAId, $rankBId) failed: ${e.message}")
            false
        }
    }
    override fun evictGuild(guildId: UUID) {
        ranks.entries.removeIf { it.value.guildId == guildId }
    }
}
