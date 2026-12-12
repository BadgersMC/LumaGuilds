package net.lumalyte.lg.domain.achievements

import java.util.UUID

/** A new completion with a known guild and an eligibility decision made at event time. */
data class GuildXpIntent(val guild: UUID, val node: String, val amount: Int) {
    init { require(node.matches(NODE_ID) && amount in 1..1_000_000) }
    val id: UUID get() = payoutId(guild, node)

    companion object {
        private val NODE_ID = Regex("[a-z0-9_]{1,128}")
        fun payoutId(guild: UUID, node: String): UUID =
            UUID.nameUUIDFromBytes("lumaguilds:advancement-xp:$guild:$node".toByteArray(Charsets.UTF_8))
    }
}

internal interface GuildXpOutbox {
    /** First admitted amount wins. Returns the durable intent; never overwrites an existing decision. */
    fun stage(intent: GuildXpIntent): GuildXpIntent
    /** Optional event evidence never changes ordinary queue semantics on a legacy store. */
    fun stageOpening(intent: GuildXpIntent, event: UUID): GuildXpIntent = stage(intent)
    fun page(after: String, limit: Int): List<GuildXpIntent>
    /** Called only after the progression ledger confirmed this exact id. */
    fun acknowledge(intent: GuildXpIntent)
}
