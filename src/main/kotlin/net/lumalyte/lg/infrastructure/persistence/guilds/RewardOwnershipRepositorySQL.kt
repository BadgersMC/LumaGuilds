package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.application.persistence.RewardOwnershipRepository
import net.lumalyte.lg.domain.rewards.RewardCatalog
import net.lumalyte.lg.domain.rewards.RewardEntitlementResolver
import net.lumalyte.lg.domain.rewards.RewardOwnership
import net.lumalyte.lg.domain.rewards.RewardOwnershipRead
import net.lumalyte.lg.domain.rewards.RewardOwnershipSnapshot
import net.lumalyte.lg.domain.rewards.RewardOwnershipWrite
import net.lumalyte.lg.infrastructure.persistence.migrations.OutpostAcquisitionSchema
import net.lumalyte.lg.infrastructure.persistence.migrations.LegacyAllyHomeRewardSchema
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.Connection
import java.sql.SQLException
import java.util.UUID

/** New tables only. Not registered at startup until the atomic purchase/migration integration. */
class RewardOwnershipRepositorySQL(
    private val storage: Storage<Database>,
    private val catalog: RewardCatalog
) : RewardOwnershipRepository {
    private val resolver = RewardEntitlementResolver(catalog)

    init {
        val engine = if (storage.dialect == SqlDialect.MARIADB) " ENGINE=InnoDB" else ""
        storage.connection.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("""CREATE TABLE IF NOT EXISTS guild_reward_accounts (
                    guild_id VARCHAR(36) PRIMARY KEY,
                    version BIGINT NOT NULL,
                    initial_home_capacity INTEGER NOT NULL,
                    prestige_count INTEGER NOT NULL
                )$engine""")
                statement.execute("""CREATE TABLE IF NOT EXISTS guild_reward_ownership (
                    guild_id VARCHAR(36) NOT NULL,
                    reward_id VARCHAR(64) NOT NULL,
                    permanent BOOLEAN NOT NULL,
                    PRIMARY KEY (guild_id, reward_id)
                )$engine""")
            }
            // Also supports isolated repository tests that do not run plugin migrations.
            OutpostAcquisitionSchema.create(connection, storage.dialect == SqlDialect.MARIADB)
            LegacyAllyHomeRewardSchema.create(connection, storage.dialect == SqlDialect.MARIADB)
        }
    }

    override fun read(guildId: UUID): RewardOwnershipRead = try {
        storage.connection.connection.use { connection -> transaction(connection) {
            readSnapshot(connection, guildId)?.let { RewardOwnershipRead.Found(it) } ?: RewardOwnershipRead.Missing
        } }
    } catch (error: Exception) {
        RewardOwnershipRead.Failed(error.message ?: error.javaClass.simpleName)
    }

    override fun initialize(guildId: UUID, initialHomeCapacity: Int): RewardOwnershipWrite = try {
        storage.connection.connection.use { connection -> transaction(connection) {
            insertAccount(connection, guildId, initialHomeCapacity)
            require(!hasOrphanedRewardState(connection, guildId)) {
                "Orphaned reward/prestige state needs recovery"
            }
            RewardOwnershipWrite.Saved(requireNotNull(readSnapshot(connection, guildId)))
        } }
    } catch (error: SQLException) {
        if (error.errorCode == 19 || error.errorCode == 1062 || error.sqlState == "23505") RewardOwnershipWrite.Conflict
        else RewardOwnershipWrite.Failed(error.message ?: "SQL initialization failed")
    } catch (error: Exception) {
        RewardOwnershipWrite.Failed(error.message ?: error.javaClass.simpleName)
    }

    /**
     * Repairs the production invariant that every live guild has exactly one reward account.
     *
     * The operation is idempotent and transactional. Existing accounts are never modified.
     * If orphaned reward rows exist for a missing account, the entire reconciliation aborts
     * instead of guessing ownership state.
     */
    fun reconcileMissingGuildAccounts(): Int =
        storage.connection.connection.use { connection -> transaction(connection) {
            val missing = mutableListOf<Pair<UUID, Int>>()
            val missingAccountsSql =
                "SELECT g.id, " +
                    "(SELECT COUNT(*) FROM guild_homes h WHERE h.guild_id = g.id) AS home_count " +
                    "FROM guilds g " +
                    "LEFT JOIN guild_reward_accounts a ON a.guild_id = g.id " +
                    "WHERE a.guild_id IS NULL " +
                    "ORDER BY g.id"
            connection.prepareStatement(missingAccountsSql).use { statement ->
                statement.executeQuery().use { rows ->
                    while (rows.next()) {
                        missing += UUID.fromString(rows.getString("id")) to
                            maxOf(1, rows.getInt("home_count"))
                    }
                }
            }

            missing.forEach { (guildId, initialHomeCapacity) ->
                require(!hasOrphanedRewardState(connection, guildId)) {
                    "Guild $guildId has orphaned reward/prestige history and cannot be auto-repaired"
                }
                insertAccount(connection, guildId, initialHomeCapacity)
            }
            missing.size
        } }

    override fun save(guildId: UUID, expectedVersion: Long, ownership: RewardOwnership): RewardOwnershipWrite = try {
        storage.connection.connection.use { connection -> transaction(connection) {
            saveInTransaction(connection, guildId, expectedVersion, ownership)
        } }
    } catch (error: Exception) {
        RewardOwnershipWrite.Failed(error.message ?: error.javaClass.simpleName)
    }

    internal fun saveInTransaction(connection: Connection, guildId: UUID, expectedVersion: Long,
        ownership: RewardOwnership, allowPaidAcquisition: Boolean = false): RewardOwnershipWrite {
        check(!connection.autoCommit)
        require(expectedVersion >= 0)
        val version = Math.addExact(expectedVersion, 1)
        resolver.resolve(100, ownership)
        // Acquire the database write/row lock before reading. No read-to-write lock upgrade.
        val changed = connection.prepareStatement("UPDATE guild_reward_accounts SET version = ? WHERE guild_id = ? AND version = ?").use {
            it.setLong(1, version)
            it.setString(2, guildId.toString())
            it.setLong(3, expectedVersion)
            it.executeUpdate()
        }
        if (changed != 1) return RewardOwnershipWrite.Conflict
        val old = requireNotNull(readSnapshot(connection, guildId)).ownership
        if (!allowPaidAcquisition) require(old.activeOutpostsByPrestige == ownership.activeOutpostsByPrestige) {
            "Paid Outposts require an atomic gold purchase"
        }
        resolver.validateTransition(old, ownership)
        connection.prepareStatement("UPDATE guild_reward_accounts SET prestige_count = ?, base_home_slots_earned = ? WHERE guild_id = ?").use {
            it.setInt(1, ownership.prestigeCount)
            it.setInt(2, ownership.baseHomeSlotsEarned)
            it.setString(3, guildId.toString())
            check(it.executeUpdate() == 1)
        }
        connection.prepareStatement("DELETE FROM guild_reward_ownership WHERE guild_id = ?").use {
            it.setString(1, guildId.toString())
            it.executeUpdate()
        }
        connection.prepareStatement("INSERT INTO guild_reward_ownership (guild_id, reward_id, permanent) VALUES (?, ?, ?)").use { statement ->
            (ownership.currentRun + ownership.permanent).sorted().forEach { id ->
                statement.setString(1, guildId.toString())
                statement.setString(2, id)
                statement.setBoolean(3, id in ownership.permanent)
                statement.addBatch()
            }
            statement.executeBatch()
        }
        // Permanent status is canonical when an ID appeared in both input sets.
        return RewardOwnershipWrite.Saved(RewardOwnershipSnapshot(version,
            ownership.copy(currentRun = ownership.currentRun - ownership.permanent)))
    }

    /**
     * REQ-185: a staff lowering of the prestige count. Each prestige keeps exactly
     * one reward, so the kept rewards of the removed tiers ([dropped]) go too. It
     * bypasses the normal transition rules on purpose; the caller records it.
     */
    internal fun lowerPrestigeInTransaction(
        connection: Connection,
        guildId: UUID,
        expectedVersion: Long,
        count: Int,
        dropped: Set<String>,
    ): Boolean {
        check(!connection.autoCommit)
        val bumped = connection.prepareStatement(
            "UPDATE guild_reward_accounts SET version = ?, prestige_count = ? WHERE guild_id = ? AND version = ?"
        ).use {
            it.setLong(1, Math.addExact(expectedVersion, 1))
            it.setInt(2, count)
            it.setString(3, guildId.toString())
            it.setLong(4, expectedVersion)
            it.executeUpdate() == 1
        }
        if (!bumped) return false
        connection.prepareStatement("DELETE FROM guild_reward_ownership WHERE guild_id = ? AND reward_id = ? AND permanent = ?")
            .use { statement ->
                dropped.forEach { id ->
                    statement.setString(1, guildId.toString())
                    statement.setString(2, id)
                    statement.setBoolean(3, true)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
        // Validates the result: the count must again match the kept selections.
        resolver.resolve(100, requireNotNull(readSnapshot(connection, guildId)).ownership)
        return true
    }

    internal fun readSnapshot(connection: Connection, guildId: UUID): RewardOwnershipSnapshot? {
        val account = connection.prepareStatement(
            """SELECT version, initial_home_capacity, prestige_count, base_home_slots_earned,
                EXISTS (SELECT 1 FROM guild_legacy_ally_home_rewards r WHERE r.guild_id = ?) AS legacy_ally_homes
                FROM guild_reward_accounts WHERE guild_id = ?"""
        ).use {
            it.setString(1, guildId.toString())
            it.setString(2, guildId.toString())
            it.executeQuery().use { rows ->
                if (!rows.next()) {
                    require(!hasOrphanedRewardState(connection, guildId)) {
                        "Orphaned reward/prestige state needs recovery"
                    }
                    return null
                }
                Account(
                    rows.getLong("version"), rows.getInt("initial_home_capacity"),
                    rows.getInt("prestige_count"), rows.getInt("base_home_slots_earned"),
                    rows.getBoolean("legacy_ally_homes"),
                )
            }
        }
        val current = mutableSetOf<String>()
        val permanent = mutableSetOf<String>()
        connection.prepareStatement("SELECT reward_id, permanent FROM guild_reward_ownership WHERE guild_id = ? ORDER BY reward_id").use {
            it.setString(1, guildId.toString())
            it.executeQuery().use { rows ->
                while (rows.next()) {
                    val flag = rows.getInt("permanent")
                    require(!rows.wasNull() && flag in 0..1) { "Invalid permanence value" }
                    val id = requireNotNull(rows.getString("reward_id"))
                    (if (flag == 1) permanent else current).add(id)
                }
            }
        }
        val activeOutposts = mutableMapOf<Int, String>()
        connection.prepareStatement(
            "SELECT prestige_rank, reward_id FROM guild_outpost_acquisitions WHERE guild_id = ? ORDER BY prestige_rank"
        ).use {
            it.setString(1, guildId.toString())
            it.executeQuery().use { rows ->
                while (rows.next()) {
                    check(activeOutposts.put(rows.getInt("prestige_rank"), rows.getString("reward_id")) == null) {
                        "Duplicate Outpost acquisition prestige rank"
                    }
                }
            }
        }
        val earnedBase = EarnedBaseHomeSlots.resolve(
            connection, guildId, account.baseHomeSlotsEarned, account.prestigeCount
        )
        val ownership = RewardOwnership(current, permanent, account.initialHomeCapacity,
            account.prestigeCount, earnedBase, activeOutposts,
            homeOutpostAuditPending = !GuildHomeOutpostPurchasePolicy.isReady(connection, guildId),
            legacyAllyHomes = account.legacyAllyHomes)
        resolver.resolve(100, ownership) // Unknown IDs or invalid permanence never turn into empty state.
        return RewardOwnershipSnapshot(account.version, ownership)
    }

    private data class Account(
        val version: Long,
        val initialHomeCapacity: Int,
        val prestigeCount: Int,
        val baseHomeSlotsEarned: Int,
        val legacyAllyHomes: Boolean,
    )

    private fun insertAccount(connection: Connection, guildId: UUID, initialHomeCapacity: Int) {
        require(initialHomeCapacity >= 1)
        val baseSlots = EarnedBaseHomeSlots.initial(connection, guildId)
        connection.prepareStatement(
            "INSERT INTO guild_reward_accounts (guild_id, version, initial_home_capacity, prestige_count, base_home_slots_earned) VALUES (?, 0, ?, 0, ?)"
        ).use {
            it.setString(1, guildId.toString())
            it.setInt(2, initialHomeCapacity)
            it.setInt(3, baseSlots)
            check(it.executeUpdate() == 1) { "Failed to initialize reward account for guild $guildId" }
        }
    }

    private fun hasOwnedRewards(connection: Connection, guildId: UUID): Boolean =
        connection.prepareStatement("SELECT 1 FROM guild_reward_ownership WHERE guild_id = ? LIMIT 1").use {
            it.setString(1, guildId.toString())
            it.executeQuery().use { rows -> rows.next() }
        }

    private fun hasOrphanedRewardState(connection: Connection, guildId: UUID): Boolean =
        hasOwnedRewards(connection, guildId) ||
            hasAppliedRewardPurchase(connection, guildId) ||
            hasAppliedPrestige(connection, guildId) ||
            hasOutpostAcquisition(connection, guildId)

    private fun hasOutpostAcquisition(connection: Connection, guildId: UUID): Boolean =
        tableExists(connection, "guild_outpost_acquisitions") &&
            connection.prepareStatement(
                "SELECT 1 FROM guild_outpost_acquisitions WHERE guild_id = ? LIMIT 1"
            ).use {
                it.setString(1, guildId.toString())
                it.executeQuery().use { rows -> rows.next() }
            }

    private fun hasAppliedRewardPurchase(connection: Connection, guildId: UUID): Boolean =
        tableExists(connection, "guild_reward_purchases") &&
            connection.prepareStatement(
                "SELECT 1 FROM guild_reward_purchases WHERE guild_id = ? AND outcome = 'APPLIED' LIMIT 1",
            ).use {
                it.setString(1, guildId.toString())
                it.executeQuery().use { rows -> rows.next() }
            }

    private fun hasAppliedPrestige(connection: Connection, guildId: UUID): Boolean =
        tableExists(connection, "guild_prestige_transactions") &&
            connection.prepareStatement(
                "SELECT 1 FROM guild_prestige_transactions WHERE guild_id = ? AND outcome = 'APPLIED' LIMIT 1",
            ).use {
                it.setString(1, guildId.toString())
                it.executeQuery().use { rows -> rows.next() }
            }

    private fun tableExists(connection: Connection, table: String): Boolean =
        connection.metaData.getTables(connection.catalog, null, "%", arrayOf("TABLE")).use { tables ->
            generateSequence { if (tables.next()) tables.getString("TABLE_NAME") else null }
                .any { it.equals(table, ignoreCase = true) }
        }

    private fun <T> transaction(connection: Connection, block: () -> T): T {
        val autoCommit = connection.autoCommit
        connection.autoCommit = false
        return try {
            block().also { connection.commit() }
        } catch (error: Exception) {
            connection.rollback()
            throw error
        } finally {
            connection.autoCommit = autoCommit
        }
    }
}
