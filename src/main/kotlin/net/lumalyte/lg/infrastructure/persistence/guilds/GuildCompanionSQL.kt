package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.services.GuildBotAccess
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID

/** Discord server installations are independent of chat consent. Ownership changes revoke both. */
internal class GuildCompanionSQL(private val routes: GuildWebhookRouteRepositorySQL, private val policy: GuildBotAccess) {
    data class Binding(val server: String, val guild: UUID, val owner: UUID, val revision: String, val sync: Boolean)
    data class Stats(val name: String, val level: Int, val xp: Long, val balance: Long)
    data class Rank(val id: String, val name: String)

    private fun <T> Connection.rows(sql: String, vararg args: Any, read: (ResultSet) -> T) =
        prepareStatement(sql).use { s ->
            args.forEachIndexed { i, value -> s.setString(i + 1, value.toString()) }
            s.executeQuery().use { r -> buildList { while (r.next()) add(read(r)) } }
        }

    private fun Connection.change(sql: String, vararg args: Any) = prepareStatement(sql).use { s ->
        args.forEachIndexed { i, value -> s.setString(i + 1, value.toString()) }
        s.executeUpdate() == 1
    }

    fun installed(c: Connection, server: String): Binding? = c.rows(
        "SELECT guild_id, owner_id, revision, sync_roles FROM guild_discord_companion WHERE server_id=?", server,
    ) { Binding(server, UUID.fromString(it.getString(1)), UUID.fromString(it.getString(2)), it.getString(3), it.getInt(4) == 1) }
        .singleOrNull()?.takeIf { policy.allows(it.guild, it.owner) && routes.isOwner(c, it.guild, it.owner) }

    private fun membership(c: Connection, player: UUID) =
        c.rows("SELECT guild_id FROM members WHERE player_id=?", player) { UUID.fromString(it.getString(1)) }.singleOrNull()

    fun owned(c: Connection, player: UUID) = membership(c, player)?.takeIf { policy.allows(it, player) && routes.isOwner(c, it, player) }

    fun access(c: Connection, server: String, player: UUID) =
        installed(c, server)?.takeIf { membership(c, player) == it.guild }

    fun bind(c: Connection, server: String, owner: UUID): Binding? {
        val guild = owned(c, owner) ?: return null
        if (c.rows("SELECT server_id FROM guild_discord_companion WHERE server_id=? OR guild_id=?", server, guild) {
                it.getString(1)
            }.isNotEmpty()) return null
        c.change("INSERT INTO guild_discord_companion (server_id,guild_id,owner_id,revision,sync_roles) VALUES (?,?,?,?,0)",
            server, guild, owner, UUID.randomUUID())
        return access(c, server, owner)
    }

    // Compare-and-swap so old ephemeral panels cannot undo a newer setup decision.
    fun configure(c: Connection, binding: Binding, action: String): Boolean {
        if (installed(c, binding.server) != binding) return false
        val where = " WHERE server_id=? AND revision=?"
        return when (action) {
            "roles" -> {
                val next = UUID.randomUUID()
                check(c.autoCommit)
                c.autoCommit = false
                try {
                    val changed = c.change("UPDATE guild_discord_companion SET sync_roles=1-sync_roles, revision=?" + where,
                        next, binding.server, binding.revision)
                    if (changed) c.change("UPDATE guild_discord_options SET revision=?" + where, next, binding.server, binding.revision)
                    if (changed) c.change("UPDATE guild_discord_posts SET revision=? WHERE revision=?", next, binding.revision)
                    c.commit()
                    changed
                } catch (e: Exception) {
                    c.rollback()
                    throw e
                } finally {
                    c.autoCommit = true
                }
            }
            "disconnect" -> c.change("DELETE FROM guild_discord_companion" + where, binding.server, binding.revision)
            else -> false
        }
    }

    fun stats(c: Connection, guild: UUID) = c.rows(
        """SELECT g.name, COALESCE(p.current_level,g.level), COALESCE(p.total_experience,0), COALESCE(v.balance,0)
            FROM guilds g LEFT JOIN guild_progression p ON p.guild_id=?
            LEFT JOIN vault_gold v ON v.guild_id=? WHERE g.id=?""", guild, guild, guild,
    ) { Stats(it.getString(1), it.getInt(2), it.getLong(3), it.getLong(4)) }.singleOrNull()

    fun members(c: Connection, guild: UUID) = c.rows(
        """SELECT m.player_id, r.id, r.name FROM members m JOIN ranks r ON r.guild_id=m.guild_id AND r.id=m.rank_id
            WHERE m.guild_id=? ORDER BY r.priority,m.joined_at,m.player_id""", guild,
    ) { UUID.fromString(it.getString(1)) to Rank(it.getString(2), it.getString(3)) }.toMap()

    fun lifetime(c: Connection, guild: UUID) = c.rows(
        "SELECT player_id FROM members WHERE guild_id=? UNION SELECT player_id FROM membership_history WHERE guild_id=? ORDER BY player_id",
        guild, guild,
    ) { UUID.fromString(it.getString(1)) }.toSet()

    fun departures(c: Connection, guild: UUID, page: List<UUID>): Map<UUID, String> {
        if (page.isEmpty()) return emptyMap()
        val placeholders = page.joinToString(",") { "?" }
        return c.rows(
            """SELECT h.player_id, h.departure_reason FROM membership_history h
                WHERE h.guild_id=? AND h.player_id IN ($placeholders) AND h.departed_at IS NOT NULL
                AND NOT EXISTS (SELECT 1 FROM members m WHERE m.guild_id=h.guild_id AND m.player_id=h.player_id)
                ORDER BY h.departed_at ASC""", guild, *page.toTypedArray(),
        ) {
            UUID.fromString(it.getString(1)) to when (it.getString(2)) {
                "LEFT" -> "Left"
                "KICKED" -> "Kicked"
                "BANNED" -> "Banned"
                "DISBANDED" -> "Disbanded"
                else -> "Former member"
            }
        }.toMap()
    }

    fun currentRank(c: Connection, guild: UUID, player: UUID) = c.rows(
        """SELECT r.id,r.name FROM members m JOIN ranks r ON r.guild_id=m.guild_id AND r.id=m.rank_id
            WHERE m.guild_id=? AND m.player_id=?""", guild, player,
    ) { Rank(it.getString(1), it.getString(2)) }.singleOrNull()

    // Preferences are scoped to a single installation. An unpaired server cannot
    // recover settings by pairing again, even with the same Minecraft guild.
    fun preferences(c: Connection, b: Binding) = c.rows(
        "SELECT topic,setting FROM guild_discord_options WHERE revision=? AND server_id=?", b.revision, b.server,
    ) { it.getString(1) to it.getString(2) }.toMap()

    fun subscribed(c: Connection, topic: String) = c.rows(
        """SELECT o.server_id FROM guild_discord_options o JOIN guild_discord_companion b
            ON b.server_id=o.server_id AND b.revision=o.revision WHERE o.topic=?""", topic,
    ) { it.getString(1) }.mapNotNull { installed(c, it) }

    fun preference(c: Connection, b: Binding, topic: String, value: String?): Boolean {
        if (installed(c, b.server) != b) return false
        val where = " WHERE revision=? AND topic=?"
        if (value == null) {
            c.change("DELETE FROM guild_discord_options" + where, b.revision, topic)
        } else if (topic in preferences(c, b)) {
            c.change("UPDATE guild_discord_options SET setting=?" + where, value, b.revision, topic)
        } else {
            c.change("INSERT INTO guild_discord_options (server_id,revision,topic,setting) VALUES (?,?,?,?)",
                b.server, b.revision, topic, value)
        }
        return true
    }

    fun voiceAccounts(c: Connection, room: String) = c.rows(
        "SELECT account_id FROM guild_discord_voice WHERE room_id=?", room,
    ) { it.getString(1) }

    fun trackVoice(c: Connection, room: String, account: String) = c.change(
        "INSERT INTO guild_discord_voice (room_id,account_id) VALUES (?,?)", room, account,
    )

    fun untrackVoice(c: Connection, room: String, account: String) = c.change(
        "DELETE FROM guild_discord_voice WHERE room_id=? AND account_id=?", room, account,
    )

    fun voiceRooms(c: Connection) = c.rows(
        "SELECT server_id,revision,setting FROM guild_discord_options WHERE topic='voice'",
    ) { Triple(it.getString(1), it.getString(2), it.getString(3)) }

    fun forgetRoom(c: Connection, revision: String, room: String) = c.change(
        "DELETE FROM guild_discord_options WHERE topic='voice' AND revision=? AND setting=?", revision, room,
    )

    fun contributors(c: Connection, guild: UUID) = c.rows(
        """SELECT t.actor_id, SUM(CASE WHEN t.type='DEPOSIT' THEN t.amount
            ELSE -1 * (t.amount + t.fee) END) AS net_gold
            FROM bank_transactions t JOIN members m ON m.guild_id=t.guild_id AND m.player_id=t.actor_id
            WHERE t.guild_id=? AND t.type IN ('DEPOSIT','WITHDRAWAL')
            GROUP BY t.actor_id HAVING SUM(CASE WHEN t.type='DEPOSIT' THEN t.amount
            ELSE -1 * (t.amount + t.fee) END)>0 ORDER BY net_gold DESC,t.actor_id LIMIT 10""", guild,
    ) { UUID.fromString(it.getString(1)) to it.getLong(2) }

    fun history(c: Connection, guild: UUID, page: Int) = c.rows(
        """SELECT player_id,joined_at,departed_at,departure_reason FROM membership_history
           WHERE guild_id=? ORDER BY joined_at DESC,player_id,departed_at LIMIT 13 OFFSET ${page.coerceIn(0, 100000) * 12}""", guild,
    ) {
        val end = it.getString(3)
        val reason = when (it.getString(4)) {
            "LEFT" -> "Left"
            "KICKED" -> "Kicked"
            "BANNED" -> "Banned"
            "DISBANDED" -> "Disbanded"
            else -> "Departed"
        }
        UUID.fromString(it.getString(1)) to ("Joined " + (it.getString(2)?.take(10) ?: "unknown") +
            if (end == null) " • Current" else " • $reason " + end.take(10))
    }

    fun servers(c: Connection) = c.rows(
        "SELECT server_id FROM guild_discord_companion WHERE sync_roles=1 UNION SELECT server_id FROM guild_discord_grants",
    ) { it.getString(1) }

    fun roles(c: Connection, server: String) = c.rows(
        "SELECT rank_id,role_id FROM guild_discord_roles WHERE server_id=?", server,
    ) { it.getString(1) to it.getString(2) }.toMap()

    fun remember(c: Connection, server: String, rank: String, role: String) = c.change(
        "INSERT INTO guild_discord_roles (server_id,rank_id,role_id) VALUES (?,?,?)", server, rank, role,
    )

    fun dropRole(c: Connection, server: String, role: String) = c.change(
        "DELETE FROM guild_discord_roles WHERE server_id=? AND role_id=?", server, role,
    )

    fun grants(c: Connection, server: String) = c.rows(
        "SELECT account_id,role_id FROM guild_discord_grants WHERE server_id=?", server,
    ) { it.getString(1) to it.getString(2) }.toSet()

    fun track(c: Connection, server: String, account: String, role: String) = c.change(
        "INSERT INTO guild_discord_grants (server_id,account_id,role_id) VALUES (?,?,?)", server, account, role,
    )

    fun forget(c: Connection, server: String, account: String, role: String) = c.change(
        "DELETE FROM guild_discord_grants WHERE server_id=? AND account_id=? AND role_id=?", server, account, role,
    )

    data class Post(val id: UUID, val kind: String, val title: String, val due: Long, val yes: Int, val no: Int)
    data class Audit(val actor: UUID, val action: String, val target: UUID, val result: String, val time: Long)

    fun beginAudit(c: Connection, b: Binding, actor: UUID, action: String, target: UUID): UUID {
        check(access(c, b.server, actor) == b)
        val id = UUID.randomUUID()
        check(c.change("INSERT INTO guild_discord_audit (id,guild_id,actor_id,action_name,target_id,result,created_at) " +
            "VALUES (?,?,?,?,?,'pending',?)", id, b.guild, actor, action, target, System.currentTimeMillis()))
        return id
    }

    fun finishAudit(c: Connection, id: UUID, result: String) =
        c.change("UPDATE guild_discord_audit SET result=? WHERE id=? AND result='pending'", result, id)

    fun audit(c: Connection, b: Binding, page: Int) = c.rows(
        "SELECT actor_id,action_name,target_id,result,created_at FROM guild_discord_audit " +
            "WHERE guild_id=? ORDER BY created_at DESC,id LIMIT 9 OFFSET " + page.coerceIn(0, 10000) * 8, b.guild,
    ) { Audit(UUID.fromString(it.getString(1)), it.getString(2), UUID.fromString(it.getString(3)), it.getString(4), it.getLong(5)) }

    fun createPost(c: Connection, b: Binding, actor: UUID, kind: String, title: String, now: Long, due: Long): UUID {
        require(kind in setOf("poll", "event") && title.isNotBlank() && title.length <= 120 && due > now)
        check(access(c, b.server, actor) == b)
        val id = UUID.randomUUID()
        check(c.change("INSERT INTO guild_discord_posts (id,revision,kind,title,created_at,due_at,announced) " +
            "VALUES (?,?,?,?,?,?,0)", id, b.revision, kind, title, now, due))
        return id
    }

    fun respond(c: Connection, b: Binding, actor: UUID, id: UUID, yes: Boolean, now: Long): Boolean {
        if (access(c, b.server, actor) != b) return false
        // Commands run on the single companion queue. A changed choice replaces the existing vote.
        val open = "SELECT id FROM guild_discord_posts WHERE id=? AND revision=? AND due_at>?"
        val value = if (yes) 1 else 0
        if (c.rows("SELECT choice FROM guild_discord_responses WHERE post_id=? AND user_id=?", id, actor) {
                it.getInt(1)
            }.isEmpty()) {
            return c.change("INSERT INTO guild_discord_responses (user_id,choice,post_id) SELECT ?,?,id " +
                "FROM guild_discord_posts WHERE id=? AND revision=? AND due_at>?", actor, value, id, b.revision, now)
        }
        if (c.rows(open, id, b.revision, now) { it.getString(1) }.isEmpty()) return false
        c.change("UPDATE guild_discord_responses SET choice=? WHERE post_id=? AND user_id=?", value, id, actor)
        return true
    }

    private val totals = """SELECT p.id,p.kind,p.title,p.due_at,
        (SELECT COUNT(*) FROM guild_discord_responses r WHERE r.post_id=p.id AND r.choice=1),
        (SELECT COUNT(*) FROM guild_discord_responses r WHERE r.post_id=p.id AND r.choice=0)
        FROM guild_discord_posts p WHERE p.revision=? """

    private fun post(r: ResultSet) = Post(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3),
        r.getLong(4), r.getInt(5), r.getInt(6))

    fun posts(c: Connection, b: Binding, kind: String, page: Int) = c.rows(
        totals + "AND kind=? ORDER BY created_at DESC,id LIMIT 2 OFFSET " + page.coerceIn(0, 10000),
        b.revision, kind, read = ::post)

    fun due(c: Connection, b: Binding, now: Long) = c.rows(
        totals + "AND announced=0 AND due_at<=? AND due_at>? ORDER BY due_at LIMIT 10",
        b.revision, now, now - 600, read = ::post)

    fun claimPost(c: Connection, b: Binding, id: UUID, now: Long) = c.change(
        "UPDATE guild_discord_posts SET announced=1 WHERE revision=? AND id=? AND announced=0 AND due_at<=?",
        b.revision, id, now)

    companion object {
        fun create(c: Connection) = c.createStatement().use { s ->
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_companion (
                server_id VARCHAR(20) PRIMARY KEY, guild_id VARCHAR(36) NOT NULL UNIQUE, owner_id VARCHAR(36) NOT NULL,
                revision VARCHAR(36) NOT NULL, sync_roles INTEGER NOT NULL)""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_posts (
                id VARCHAR(36) PRIMARY KEY, revision VARCHAR(36) NOT NULL, kind VARCHAR(8) NOT NULL,
                title VARCHAR(120) NOT NULL, created_at BIGINT NOT NULL, due_at BIGINT NOT NULL, announced INTEGER NOT NULL)""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_responses (
                post_id VARCHAR(36) NOT NULL, user_id VARCHAR(36) NOT NULL, choice INTEGER NOT NULL,
                PRIMARY KEY(post_id,user_id))""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_audit (
                id VARCHAR(36) PRIMARY KEY, guild_id VARCHAR(36) NOT NULL, actor_id VARCHAR(36) NOT NULL,
                action_name VARCHAR(16) NOT NULL, target_id VARCHAR(36) NOT NULL,
                result VARCHAR(16) NOT NULL, created_at BIGINT NOT NULL)""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_voice (
                room_id VARCHAR(20) NOT NULL, account_id VARCHAR(20) NOT NULL, PRIMARY KEY(room_id,account_id))""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_options (
                server_id VARCHAR(20) NOT NULL, revision VARCHAR(36) NOT NULL, topic VARCHAR(24) NOT NULL,
                setting VARCHAR(120) NOT NULL, PRIMARY KEY(revision,topic))""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_roles (
                server_id VARCHAR(20) NOT NULL, rank_id VARCHAR(36) NOT NULL, role_id VARCHAR(20) NOT NULL UNIQUE,
                PRIMARY KEY(server_id,rank_id))""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_grants (
                server_id VARCHAR(20) NOT NULL, account_id VARCHAR(20) NOT NULL, role_id VARCHAR(20) NOT NULL,
                PRIMARY KEY(server_id,account_id,role_id))""")
            Unit
        }
    }
}
