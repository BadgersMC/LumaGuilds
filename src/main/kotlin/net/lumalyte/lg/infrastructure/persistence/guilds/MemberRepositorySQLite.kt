package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.AuditedMembers
import net.lumalyte.lg.application.persistence.CommittedMemberRankChanges
import net.lumalyte.lg.domain.entities.DepartureReason
import java.sql.Connection
import net.lumalyte.lg.application.results.OwnerRecoveryPreview
import net.lumalyte.lg.application.results.OwnerRecoveryPreviewResult
import net.lumalyte.lg.application.results.OwnerRecoveryResult
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.infrastructure.persistence.getInstantNotNull
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.slf4j.LoggerFactory
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MemberRepositorySQLite(private val storage: Storage<Database>) : AuditedMembers, CommittedMemberRankChanges {
    @Synchronized
    internal fun migrateRank(
        source: net.lumalyte.lg.domain.entities.Rank,
        target: net.lumalyte.lg.domain.entities.Rank,
        expected: Set<Member>,
    ): Boolean {
        if (source.guildId != target.guildId || source.id == target.id ||
            source.priority <= 0 || target.priority <= 0 || expected.isEmpty()) return false
        val guildId = source.guildId.toString()
        val oldId = source.id.toString()
        val newId = target.id.toString()
        if (expected.any { it.guildId != source.guildId || it.rankId != source.id }) return false
        val committed = try {
            val joined = rankChangeJoinedAtParameter
            storage.connection.createTransaction { stmt ->
                val moved = expected.all { member ->
                    stmt.executeUpdateQuery(
                        """UPDATE members SET rank_id = ?
                           WHERE guild_id = ? AND rank_id = ? AND player_id = ? AND joined_at = $joined
                           AND EXISTS (SELECT 1 FROM ranks WHERE id = ? AND guild_id = ? AND priority = ?)""",
                        newId, guildId, oldId, member.playerId.toString(), persistedJoinedAt(member.joinedAt),
                        newId, guildId, target.priority,
                    ) == 1
                }
                moved && stmt.executeUpdateQuery(
                    """DELETE FROM ranks WHERE id = ? AND guild_id = ? AND priority = ?
                       AND NOT EXISTS (SELECT 1 FROM members WHERE rank_id = ?)""",
                    oldId, guildId, source.priority, oldId,
                ) == 1
            }
        } catch (error: SQLException) {
            logger.warn("Rank migration failed for {}", source.id, error)
            false
        }
        if (committed) expected.forEach { members[it.playerId to it.guildId] = it.copy(rankId = target.id) }
        return committed
    }

    private val logger = LoggerFactory.getLogger(MemberRepositorySQLite::class.java)

    private fun persistedJoinedAt(instant: Instant): Any =
        if (storage.dialect == SqlDialect.MARIADB) java.sql.Timestamp.from(instant) else instant.toString()
    
    // MariaDB's membership column can be native DATETIME(0) or DATETIME(6).
    // Compare at its actual precision (fresh in-memory memberships can retain nanoseconds).
    private val rankChangeJoinedAtParameter: String by lazy {
        if (storage.dialect != SqlDialect.MARIADB) "?"
        else storage.connection.connection.use { db ->
            db.prepareStatement(
                "SELECT DATETIME_PRECISION FROM INFORMATION_SCHEMA.COLUMNS " +
                    "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'members' AND COLUMN_NAME = 'joined_at'",
            ).use { statement ->
                statement.executeQuery().use { result ->
                    if (!result.next()) throw SQLException("Missing native membership timestamp column")
                    val precision = result.getInt(1)
                    if (result.wasNull() || precision !in 0..6) {
                        throw SQLException("Unsupported native membership timestamp precision")
                    }
                    "CAST(? AS DATETIME($precision))"
                }
            }
        }
    }

    private val members = ConcurrentHashMap<Pair<UUID, UUID>, Member>() // (playerId, guildId) -> Member
    
    init {
        createMemberTable()
        storage.connection.connection.use(GuildDiscordBindings::create)
        MembershipHistoryRepositorySQLite(storage).ensureInitialized()
        storage.connection.executeUpdate("""CREATE TABLE IF NOT EXISTS guild_roster_removals (
            stint_id VARCHAR(36) PRIMARY KEY, actor_id VARCHAR(36) NOT NULL)""")
        preload()
        // Recover current members missing a stint without paying recruit XP retroactively.
        val missing = if (members.isEmpty()) emptyList() else storage.connection.connection.use { db ->
            // Membership history and members can have different MariaDB collations on upgrades.
            val binary = if (storage.dialect == SqlDialect.MARIADB) "BINARY " else ""
            db.prepareStatement("""SELECT m.player_id, m.guild_id FROM members m WHERE NOT EXISTS (
                SELECT 1 FROM membership_history h WHERE h.guild_id = ${binary}m.guild_id AND h.player_id = ${binary}m.player_id
                AND h.departed_at IS NULL)""").use { query ->
                query.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) members[UUID.fromString(rows.getString(1)) to UUID.fromString(rows.getString(2))]?.let { add(it) }
                    }
                }
            }
        }
        if (missing.isNotEmpty()) transaction { db ->
            missing.forEach { db.openHistory(it, true) }
        }
    }

    private fun <T> transaction(action: (Connection) -> T): T = storage.connection.connection.use { db ->
        db.autoCommit = false
        try {
            action(db).also { db.commit() }
        } catch (error: Throwable) {
            db.rollback()
            throw error
        }
    }

    private fun Connection.openHistory(member: Member, recovered: Boolean) {
        prepareStatement("""INSERT INTO membership_history
            (id, player_id, guild_id, joined_at, recruit_xp_awarded_at) VALUES (?, ?, ?, ?, ?)""").use {
            it.setString(1, UUID.randomUUID().toString())
            it.setString(2, member.playerId.toString())
            it.setString(3, member.guildId.toString())
            it.setString(4, member.joinedAt.toString())
            it.setString(5, if (recovered) Instant.now().toString() else null)
            it.executeUpdate()
        }
    }

    private fun Connection.closeHistory(guildId: UUID, playerId: UUID?, reason: DepartureReason, actor: UUID? = null) {
        if (actor != null && playerId != null && reason in setOf(DepartureReason.KICKED, DepartureReason.BANNED)) {
            prepareStatement("""INSERT INTO guild_roster_removals (stint_id, actor_id)
                SELECT id, ? FROM membership_history WHERE guild_id=? AND player_id=? AND departed_at IS NULL""").use {
                it.setString(1, actor.toString())
                it.setString(2, guildId.toString())
                it.setString(3, playerId.toString())
                it.executeUpdate()
            }
        }
        val filter = if (playerId == null) "" else " AND player_id = ?"
        prepareStatement("""UPDATE membership_history SET departed_at = ?, departure_reason = ?
            WHERE guild_id = ? AND departed_at IS NULL$filter""").use {
            it.setString(1, Instant.now().toString())
            it.setString(2, reason.name)
            it.setString(3, guildId.toString())
            if (playerId != null) it.setString(4, playerId.toString())
            if (it.executeUpdate() == 0 && playerId != null) throw SQLException("Missing open membership history")
        }
    }
    
    private fun createMemberTable() {
        val sql = """
            CREATE TABLE IF NOT EXISTS members (
                player_id TEXT NOT NULL,
                guild_id TEXT NOT NULL,
                rank_id TEXT NOT NULL,
                joined_at TEXT NOT NULL,
                PRIMARY KEY (player_id, guild_id),
                FOREIGN KEY (guild_id) REFERENCES guilds(id) ON DELETE CASCADE,
                FOREIGN KEY (rank_id) REFERENCES ranks(id) ON DELETE CASCADE
            );
        """.trimIndent()
        
        try {
            storage.connection.executeUpdate(sql)
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to create members table", e)
        }
    }
    
    private fun preload() {
        val sql = "SELECT * FROM members"
        
        try {
            val results = storage.connection.getResults(sql)
            for (result in results) {
                val member = mapResultSetToMember(result)
                members[Pair(member.playerId, member.guildId)] = member
            }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to preload members", e)
        }
    }
    
    private fun mapResultSetToMember(rs: co.aikar.idb.DbRow): Member {
        val playerId = UUID.fromString(rs.getString("player_id"))
        val guildId = UUID.fromString(rs.getString("guild_id"))
        val rankId = UUID.fromString(rs.getString("rank_id"))
        val joinedAt = rs.getInstantNotNull("joined_at")

        return Member(
            playerId = playerId,
            guildId = guildId,
            rankId = rankId,
            joinedAt = joinedAt
        )
    }
    
    override fun getAll(): Set<Member> = members.values.toSet()
    
    override fun getByPlayerAndGuild(playerId: UUID, guildId: UUID): Member? = 
        members[Pair(playerId, guildId)]
    
    override fun getByGuild(guildId: UUID): Set<Member> = 
        members.values.filter { it.guildId == guildId }.toSet()
    
    override fun getGuildsByPlayer(playerId: UUID): Set<UUID> = 
        members.values.filter { it.playerId == playerId }.map { it.guildId }.toSet()
    
    override fun getRankId(playerId: UUID, guildId: UUID): UUID? = 
        getByPlayerAndGuild(playerId, guildId)?.rankId
    
    override fun getByRank(guildId: UUID, rankId: UUID): Set<Member> = 
        members.values.filter { it.guildId == guildId && it.rankId == rankId }.toSet()
    
    override fun getMemberCount(guildId: UUID): Int = getByGuild(guildId).size
    
    @Synchronized
    override fun add(member: Member): Boolean {
        val sql = """
            INSERT INTO members (player_id, guild_id, rank_id, joined_at)
            VALUES (?, ?, ?, ?)
        """.trimIndent()
        
        return try {
            val rowsAffected = transaction { db ->
                db.prepareStatement(sql).use {
                    it.setString(1, member.playerId.toString())
                    it.setString(2, member.guildId.toString())
                    it.setString(3, member.rankId.toString())
                    it.setObject(4, persistedJoinedAt(member.joinedAt))
                    it.executeUpdate()
                }.also { if (it > 0) db.openHistory(member, false) }
            }
            if (rowsAffected > 0) {
                members[Pair(member.playerId, member.guildId)] = member
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            logger.error("Failed to persist member {} in guild {}", member.playerId, member.guildId, e)
            false
        }
    }
    
    @Synchronized
    override fun transferOwnership(current: Member, next: Member, demotedRankId: UUID): Boolean {
        if (current.guildId != next.guildId || current.playerId == next.playerId ||
            current.rankId == next.rankId
        ) {
            return false
        }
        val committed = MemberOwnershipTransferSQL(storage).transfer(current, next, demotedRankId)
        if (committed) {
            members[Pair(current.playerId, current.guildId)] = current.copy(rankId = demotedRankId)
            members[Pair(next.playerId, next.guildId)] = next.copy(rankId = current.rankId)
        }
        return committed
    }

    override fun previewOwnerRecovery(guildId: UUID, playerId: UUID): OwnerRecoveryPreviewResult =
        MemberOwnerRecoverySQL(storage).preview(guildId, playerId)

    @Synchronized
    override fun recoverOwnership(preview: OwnerRecoveryPreview): OwnerRecoveryResult {
        val result = MemberOwnerRecoverySQL(storage).recover(preview)
        if (result is OwnerRecoveryResult.Recovered) {
            val recovered = preview.member.copy(rankId = preview.ownerRankId)
            members[Pair(recovered.playerId, recovered.guildId)] = recovered
        }
        return result
    }

    @Synchronized
    override fun update(member: Member): Boolean {
        val sql = """
            UPDATE members SET rank_id = ?, joined_at = ?
            WHERE player_id = ? AND guild_id = ?
                AND EXISTS (
                    SELECT 1 FROM ranks current_rank
                    WHERE current_rank.id = members.rank_id AND current_rank.guild_id = members.guild_id
                        AND current_rank.priority >= 0
                        AND (current_rank.priority > 0 OR current_rank.id = ?)
                )
                AND EXISTS (
                    SELECT 1 FROM ranks next_rank
                    WHERE next_rank.id = ? AND next_rank.guild_id = members.guild_id
                        AND next_rank.priority >= 0
                        AND (next_rank.priority > 0 OR next_rank.id = members.rank_id)
                )
        """.trimIndent()
        
        return try {
            val rowsAffected = storage.connection.executeUpdate(sql,
                member.rankId.toString(),
                persistedJoinedAt(member.joinedAt),
                member.playerId.toString(),
                member.guildId.toString(),
                member.rankId.toString(),
                member.rankId.toString(),
            )
            if (rowsAffected > 0) {
                members[Pair(member.playerId, member.guildId)] = member
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    @Synchronized
    override fun changeNonOwnerRank(
        expectedMember: Member,
        expectedPriority: Int,
        newRankId: UUID,
        newPriority: Int,
    ): Boolean {
        if (expectedPriority <= 0 || newPriority <= 0 || expectedPriority == newPriority ||
            expectedMember.rankId == newRankId
        ) return false
        return try {
            val joinedAt = rankChangeJoinedAtParameter
            val sql = """
            UPDATE members SET rank_id = ?
            WHERE player_id = ? AND guild_id = ? AND rank_id = ? AND joined_at = $joinedAt
                AND EXISTS (
                    SELECT 1 FROM ranks old_rank
                    WHERE old_rank.id = members.rank_id AND old_rank.guild_id = members.guild_id
                        AND old_rank.priority = ?
                )
                AND EXISTS (
                    SELECT 1 FROM ranks new_rank
                    WHERE new_rank.id = ? AND new_rank.guild_id = members.guild_id
                        AND new_rank.priority = ?
                )
            """.trimIndent()
            val committed = storage.connection.executeUpdate(
                sql, newRankId.toString(), expectedMember.playerId.toString(), expectedMember.guildId.toString(),
                expectedMember.rankId.toString(), persistedJoinedAt(expectedMember.joinedAt), expectedPriority,
                newRankId.toString(), newPriority,
            ) == 1
            if (committed) {
                members[expectedMember.playerId to expectedMember.guildId] = expectedMember.copy(rankId = newRankId)
            }
            committed
        } catch (_: SQLException) {
            false
        }
    }

    @Synchronized
    override fun remove(playerId: UUID, guildId: UUID): Boolean =
        removeWithReason(playerId, guildId, DepartureReason.KICKED)

    @Synchronized
    override fun removeWithReason(playerId: UUID, guildId: UUID, reason: DepartureReason, actor: UUID?): Boolean {
        // Check the stored rank in the deleting statement: a concurrent recovery/transfer
        // must not turn an already-approved non-Owner removal into an Owner deletion.
        val sql = """
            DELETE FROM members WHERE player_id = ? AND guild_id = ?
                AND EXISTS (
                    SELECT 1 FROM ranks
                    WHERE ranks.id = members.rank_id AND ranks.guild_id = members.guild_id AND ranks.priority > 0
                )
        """.trimIndent()
        
        return try {
            val rowsAffected = transaction { db ->
                db.prepareStatement(sql).use {
                    it.setString(1, playerId.toString())
                    it.setString(2, guildId.toString())
                    it.executeUpdate()
                }.also { if (it > 0) db.closeHistory(guildId, playerId, reason, actor) }
            }
            if (rowsAffected > 0) {
                members.remove(Pair(playerId, guildId))
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    @Synchronized
    override fun removeByGuild(guildId: UUID): Boolean {
        val sql = "DELETE FROM members WHERE guild_id = ?"
        
        return try {
            val rowsAffected = transaction { db ->
                db.prepareStatement(sql).use {
                    it.setString(1, guildId.toString())
                    it.executeUpdate()
                }.also { if (it > 0) db.closeHistory(guildId, null, DepartureReason.DISBANDED) }
            }
            if (rowsAffected > 0) {
                members.entries.removeIf { it.value.guildId == guildId }
            }
            rowsAffected > 0
        } catch (e: SQLException) {
            false
        }
    }
    
    override fun isPlayerInGuild(playerId: UUID, guildId: UUID): Boolean = 
        getByPlayerAndGuild(playerId, guildId) != null
    
    override fun getTotalCount(): Int = members.size

    @Synchronized
    override fun evictGuild(guildId: UUID) {
        members.entries.removeIf { it.value.guildId == guildId }
    }
}
