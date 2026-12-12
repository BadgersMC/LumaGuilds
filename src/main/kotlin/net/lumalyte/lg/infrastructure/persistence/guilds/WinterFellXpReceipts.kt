package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.achievements.WinterFellOpeningXp
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID

/** One snapshot of exactly two IDs plus the native outbox; never scan guild/member history. */
internal object WinterFellXpReceipts {
    private const val SQL = """
        SELECT n.id n_id, n.guild_id n_guild, n.amount n_amount, n.source n_source,
               n.timestamp n_at, n.actor_id n_actor,
               b.id b_id, b.guild_id b_guild, b.amount b_amount, b.source b_source,
               b.timestamp b_at, b.actor_id b_actor, p.id pending
        FROM guilds g
        LEFT JOIN experience_transactions n ON n.id=?
        LEFT JOIN experience_transactions b ON b.id=?
        LEFT JOIN guild_advancement_xp_pending p ON p.id=?
        WHERE g.id=? LIMIT 2
    """

    fun read(c: Connection, proof: WinterFellOpeningXp.Proof) = c.prepareStatement(SQL).use { s ->
        s.setString(1, proof.native.toString())
        s.setString(2, WinterFellOpeningXp.slot.toString())
        s.setString(3, proof.native.toString())
        s.setString(4, proof.guild.toString())
        s.executeQuery().use { r ->
            check(r.next()) { "Winning guild missing" }
            val data = WinterFellOpeningXp.Evidence(receipt(r, "n"), r.getString("pending") != null, receipt(r, "b"))
            check(!r.next())
            data
        }
    }

    private fun receipt(r: ResultSet, prefix: String): WinterFellOpeningXp.Receipt? {
        val id = r.getString("${prefix}_id") ?: return null
        return WinterFellOpeningXp.Receipt(
            UUID.fromString(id), UUID.fromString(r.getString("${prefix}_guild")), r.getInt("${prefix}_amount"),
            r.getString("${prefix}_source"), r.getString("${prefix}_at").toLong(), r.getString("${prefix}_actor"),
        )
    }
}
