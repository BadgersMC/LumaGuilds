package net.lumalyte.lg.infrastructure.persistence.guilds

import co.aikar.idb.Database
import net.lumalyte.lg.domain.achievements.GuildXpIntent
import net.lumalyte.lg.domain.achievements.GuildXpOutbox
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import java.sql.ResultSet
import java.util.UUID

/** Same database as the XP ledger; concurrent workers can retry because the ledger deduplicates the ID. */
internal class GuildXpOutboxSQL(private val storage: Storage<Database>) : GuildXpOutbox {
    private val db by lazy {
        storage.connection.also { it.executeUpdate("CREATE TABLE IF NOT EXISTS guild_advancement_xp_pending (" +
            "id VARCHAR(36) PRIMARY KEY, guild_id VARCHAR(36) NOT NULL, node_id VARCHAR(128) NOT NULL, amount INT NOT NULL)") }
    }
    private val insert = "INSERT INTO guild_advancement_xp_pending (id, guild_id, node_id, amount) VALUES (?, ?, ?, ?) " +
        if (storage.dialect == SqlDialect.MARIADB) "ON DUPLICATE KEY UPDATE id = VALUES(id)"
        else "ON CONFLICT(id) DO NOTHING"

    override fun stage(intent: GuildXpIntent): GuildXpIntent = db.connection.use { c ->
        c.autoCommit = false
        try {
            c.prepareStatement(insert).use { s ->
                s.setString(1, intent.id.toString()); s.setString(2, intent.guild.toString())
                s.setString(3, intent.node); s.setInt(4, intent.amount); s.executeUpdate()
            }
            val stored = c.prepareStatement("SELECT * FROM guild_advancement_xp_pending WHERE id = ?").use { s ->
                s.setString(1, intent.id.toString())
                s.executeQuery().use { r -> check(r.next()); row(r) }
            }
            check(stored.guild == intent.guild && stored.node == intent.node)
            c.commit()
            stored
        } catch (e: Exception) { c.rollback(); throw e }
    }

    override fun page(after: String, limit: Int): List<GuildXpIntent> {
        require(limit in 1..32)
        return db.connection.use { c ->
            c.prepareStatement("SELECT * FROM guild_advancement_xp_pending WHERE id > ? ORDER BY id LIMIT ?").use { s ->
                s.setString(1, after); s.setInt(2, limit)
                s.executeQuery().use { r -> buildList { while (r.next()) add(row(r)) } }
            }
        }
    }

    override fun acknowledge(intent: GuildXpIntent) {
        db.executeUpdate("DELETE FROM guild_advancement_xp_pending WHERE id = ? AND guild_id = ? AND node_id = ? AND amount = ?",
            intent.id.toString(), intent.guild.toString(), intent.node, intent.amount)
    }

    private fun row(r: ResultSet) = GuildXpIntent(UUID.fromString(r.getString("guild_id")), r.getString("node_id"),
        r.getInt("amount")).also { check(it.id.toString() == r.getString("id")) }
}
