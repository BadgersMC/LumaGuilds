package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.application.errors.DatabaseOperationException
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.domain.entities.DepartureReason
import net.lumalyte.lg.domain.entities.MembershipHistory
import net.lumalyte.lg.infrastructure.persistence.getInstant
import net.lumalyte.lg.infrastructure.persistence.getInstantNotNull
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import org.slf4j.LoggerFactory
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import net.lumalyte.lg.application.persistence.RosterNote

class MembershipHistoryRepositorySQLite(
    private val storage: Storage<Database>
) : MembershipHistoryRepository {

    private val logger = LoggerFactory.getLogger(MembershipHistoryRepositorySQLite::class.java)
    private var isInitialized = false

    internal fun ensureInitialized() {
        if (!isInitialized) {
            createTable()
            isInitialized = true
        }
    }

    private fun createTable() {
        // MariaDB gets this table and its index from MariaDBMigrations; the SQLite DDL below
        // (two statements, TEXT keys) is a syntax error there and broke every join on MariaDB.
        if (storage.dialect == net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect.MARIADB) return
        val table = """
            CREATE TABLE IF NOT EXISTS membership_history (
                id TEXT PRIMARY KEY,
                player_id TEXT NOT NULL,
                guild_id TEXT NOT NULL,
                joined_at TEXT NOT NULL,
                departed_at TEXT,
                departure_reason TEXT,
                recruit_xp_awarded_at TEXT
            )
        """.trimIndent()
        val index = "CREATE INDEX IF NOT EXISTS idx_membership_history_player ON membership_history(player_id)"
        try {
            storage.connection.executeUpdate(table)
            storage.connection.executeUpdate(index)
            logger.info("membership_history table ready")
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to create membership_history table", e)
        }
    }

    override fun removedBy(guildId: UUID, stint: UUID): UUID? =
        storage.connection.getResults(
            """SELECT r.actor_id FROM guild_roster_removals r JOIN membership_history h ON r.stint_id=?
               WHERE h.guild_id=? AND h.id=?""", stint.toString(), guildId.toString(), stint.toString()
        ).firstOrNull()?.let { UUID.fromString(it.getString("actor_id")) }

    private val noteTable by lazy {
        storage.connection.executeUpdate("""CREATE TABLE IF NOT EXISTS guild_roster_notes (
            stint_id VARCHAR(36) NOT NULL, created_at VARCHAR(64) NOT NULL,
            author_id VARCHAR(36) NOT NULL, body VARCHAR(180) NOT NULL,
            PRIMARY KEY (stint_id, created_at, author_id))""")
    }

    override fun note(guildId: UUID, stint: UUID, actor: UUID, text: String): Boolean {
        if (text.isBlank() || text.length > 180 || text.any { it.isISOControl() || it == '\u00A7' }) return false
        ensureInitialized()
        noteTable
        return storage.connection.executeUpdate(
            """INSERT INTO guild_roster_notes (stint_id, created_at, author_id, body)
               SELECT id, ?, ?, ? FROM membership_history
               WHERE guild_id = ? AND id = ? AND departure_reason IN ('KICKED','BANNED') AND departed_at IS NOT NULL""",
            Instant.now().toString(), actor.toString(), text, guildId.toString(), stint.toString()
        ) == 1
    }

    override fun notes(guildId: UUID, stint: UUID): List<RosterNote> {
        ensureInitialized()
        noteTable
        return storage.connection.getResults(
            """SELECT n.author_id, n.created_at, n.body FROM guild_roster_notes n
               JOIN membership_history h ON n.stint_id = ? WHERE h.guild_id = ? AND h.id = ?
               ORDER BY n.created_at""", stint.toString(), guildId.toString(), stint.toString()
        ).map { RosterNote(UUID.fromString(it.getString("author_id")), it.getString("body"), it.getInstantNotNull("created_at")) }
    }

    override fun openStint(playerId: UUID, guildId: UUID): Boolean {
        ensureInitialized()
        val sql = """
            INSERT INTO membership_history (id, player_id, guild_id, joined_at)
            VALUES (?, ?, ?, ?)
        """.trimIndent()
        return try {
            val rows = storage.connection.executeUpdate(
                sql,
                UUID.randomUUID().toString(),
                playerId.toString(),
                guildId.toString(),
                Instant.now().toString()
            )
            rows > 0
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to open membership stint for $playerId in $guildId", e)
        }
    }

    override fun closeStint(playerId: UUID, guildId: UUID, reason: DepartureReason): Boolean {
        ensureInitialized()
        val sql = """
            UPDATE membership_history
            SET departed_at = ?, departure_reason = ?
            WHERE player_id = ? AND guild_id = ? AND departed_at IS NULL
        """.trimIndent()
        return try {
            val rows = storage.connection.executeUpdate(
                sql,
                Instant.now().toString(),
                reason.name,
                playerId.toString(),
                guildId.toString()
            )
            rows > 0
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to close membership stint for $playerId in $guildId", e)
        }
    }

    override fun getByPlayer(playerId: UUID): List<MembershipHistory> {
        ensureInitialized()
        val sql = """
            SELECT id, player_id, guild_id, joined_at, departed_at, departure_reason, recruit_xp_awarded_at
            FROM membership_history
            WHERE player_id = ?
            ORDER BY joined_at ASC
        """.trimIndent()
        return try {
            storage.connection.getResults(sql, playerId.toString()).map { row ->
                row.toMembershipHistory()
            }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to fetch membership history for $playerId", e)
        }
    }

    override fun getByGuild(guildId: UUID): List<MembershipHistory> {
        ensureInitialized()
        return try {
            storage.connection.getResults(
                """
                SELECT id, player_id, guild_id, joined_at, departed_at, departure_reason, recruit_xp_awarded_at
                FROM membership_history
                WHERE guild_id = ?
                ORDER BY joined_at ASC
                """.trimIndent(),
                guildId.toString(),
            ).map { it.toMembershipHistory() }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to fetch membership history for guild $guildId", e)
        }
    }

    override fun getQualifiedUnawarded(joinedAtOrBefore: Instant): List<MembershipHistory> {
        ensureInitialized()
        return try {
            storage.connection.getResults(
                """
                SELECT id, player_id, guild_id, joined_at, departed_at, departure_reason, recruit_xp_awarded_at
                FROM membership_history
                WHERE departed_at IS NULL AND recruit_xp_awarded_at IS NULL AND joined_at <= ?
                ORDER BY joined_at ASC
                """.trimIndent(),
                joinedAtOrBefore.toString(),
            ).map { it.toMembershipHistory() }
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to fetch qualified recruit stints", e)
        }
    }

    override fun markRecruitXpAwarded(stintId: UUID, awardedAt: Instant): Boolean {
        ensureInitialized()
        return try {
            storage.connection.executeUpdate(
                "UPDATE membership_history SET recruit_xp_awarded_at = ? WHERE id = ? AND departed_at IS NULL AND recruit_xp_awarded_at IS NULL",
                awardedAt.toString(),
                stintId.toString(),
            ) > 0
        } catch (e: SQLException) {
            throw DatabaseOperationException("Failed to mark recruit XP for stint $stintId", e)
        }
    }

    private fun co.aikar.idb.DbRow.toMembershipHistory() = MembershipHistory(
        id = UUID.fromString(getString("id")),
        playerId = UUID.fromString(getString("player_id")),
        guildId = UUID.fromString(getString("guild_id")),
        joinedAt = getInstantNotNull("joined_at"),
        departedAt = getInstant("departed_at"),
        departureReason = getString("departure_reason")?.let { DepartureReason.valueOf(it) },
        recruitXpAwardedAt = getInstant("recruit_xp_awarded_at"),
    )
}
