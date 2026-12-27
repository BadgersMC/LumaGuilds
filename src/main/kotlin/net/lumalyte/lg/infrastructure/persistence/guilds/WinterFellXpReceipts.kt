package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.util.UUID

/** One snapshot of exactly two IDs plus the native outbox; never scan guild/member history. */
internal object WinterFellXpReceipts {
    private const val SQL = """
        SELECT n.id n_id, n.guild_id n_guild, n.amount n_amount, n.source n_source,
               n.timestamp n_at, n.actor_id n_actor,
               b.id b_id, b.guild_id b_guild, b.amount b_amount, b.source b_source,
               b.timestamp b_at, b.actor_id b_actor, p.id pending, /*ORIGIN*/
        FROM guilds g
        LEFT JOIN experience_transactions n ON n.id=?
        LEFT JOIN experience_transactions b ON b.id=?
        LEFT JOIN guild_advancement_xp_pending p ON p.id=?
        /*RELATION*/
        WHERE g.id=? LIMIT 2
    """

    private fun hasOriginTable(c: Connection): Boolean {
        // An older lifetime receipt does not require an opener table. Reads must remain side-effect free.
        return c.metaData.getTables(c.catalog, null, "guild_winterfell_xp_origin", arrayOf("TABLE")).use { tables ->
            var found = false
            while (tables.next()) if (tables.getString("TABLE_NAME").equals("guild_winterfell_xp_origin", true)) found = true
            found
        }
    }

    // Bind the native ID separately so each index uses its own table's collation.
    private fun query(hasOrigin: Boolean): String =
        if (hasOrigin) SQL.replace("/*ORIGIN*/", "o.event_id origin, o.guild_id owner_id, o.amount units")
            .replace("/*RELATION*/", "LEFT JOIN guild_winterfell_xp_origin o ON o.id=? AND n.id IS NOT NULL")
        else SQL.replace("/*ORIGIN*/", "NULL origin")

    fun read(c: Connection, proof: WinterFellOpeningXp.Proof) = read(c, proof, hasOriginTable(c))

    private fun read(c: Connection, proof: WinterFellOpeningXp.Proof, hasOrigin: Boolean) =
        c.prepareStatement(query(hasOrigin)).use { s ->
            s.setString(1, proof.native.toString())
            s.setString(2, WinterFellOpeningXp.slot.toString())
            s.setString(3, proof.native.toString())
            if (hasOrigin) s.setString(4, proof.native.toString())
            s.setString(if (hasOrigin) 5 else 4, proof.guild.toString())
            s.executeQuery().use { r ->
                check(r.next()) { "Winning guild missing" }
                val origin = r.getString("origin")?.let {
                    check(r.getString("owner_id") == proof.guild.toString() && r.getInt("units") == 2500)
                    UUID.fromString(it)
                }
                val data = WinterFellOpeningXp.Evidence(receipt(r, "n"), r.getString("pending") != null, receipt(r, "b"), origin)
                check(!r.next())
                data
            }
        }

    private fun receipt(r: ResultSet, prefix: String): WinterFellOpeningXp.Receipt? {
        val id = r.getString("${prefix}_id") ?: return null
        val at = when (val raw = r.getObject("${prefix}_at")) {
            is Timestamp -> raw.time
            is Number -> raw.toLong()
            else -> raw.toString().toLong()
        }
        return WinterFellOpeningXp.Receipt(
            UUID.fromString(id), UUID.fromString(r.getString("${prefix}_guild")), r.getInt("${prefix}_amount"),
            r.getString("${prefix}_source"), at, r.getString("${prefix}_actor"),
        )
    }
}
