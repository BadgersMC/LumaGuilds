package net.lumalyte.lg.domain.achievements

import net.lumalyte.lg.domain.values.ExperienceSource
import net.lumalyte.lg.domain.values.SystemAward
import java.time.Instant
import java.util.UUID

/**
 * One global award slot: even two concurrent calls or a conflicting second event
 * cannot spend this opening twice. The slot never uses a caller-chosen grant ID.
 */
internal object WinterFellOpeningXp {
    private val open = Instant.parse("2026-12-12T20:00:00Z").toEpochMilli()
    private val zero = UUID(0, 0)
    const val NODE = "taking_the_high_ground"
    val slot: UUID = UUID.nameUUIDFromBytes("lumaguilds:koth:winterfell:20261212T2000Z:balance:v1".toByteArray(Charsets.UTF_8))

    /** Only GuildAchievementCompanions' exact KOTH_CAPTURE receipt in the launch window is eligible for binding. */
    fun origin(type: String, receipt: String?, at: Instant): UUID? {
        if (type != "KOTH_CAPTURE" || receipt == null ||
            at.toEpochMilli() !in (open + 900_000L)..(open + 2_160_000L)) return null
        return runCatching { UUID.fromString(receipt.removePrefix("koth:")) }.getOrNull()
            ?.takeIf { it != zero && receipt == "koth:$it" }
    }

    data class Proof(
        val event: UUID, val guild: UUID, val started: Long, val reserved: Long, val won: Long,
    ) {
        init {
            require(event != zero && guild != zero && started in open until open + 900_000L)
            require(reserved in (started + 900_000L)..(started + 1_200_000L))
            require(won in reserved..(reserved + 60_000L))
        }
        val native: UUID get() = GuildXpIntent.payoutId(guild, NODE)
    }

    fun parse(fields: Map<*, *>): Proof {
        fun field(key: String) = fields[key] as String
        return Proof(UUID.fromString(field("event")), UUID.fromString(field("guild")),
            field("started").toLong(), field("reserved").toLong(), field("won").toLong())
    }

    data class Receipt(
        val id: UUID, val guild: UUID, val amount: Int, val source: String, val at: Long, val actor: String?,
    )
    data class Evidence(val native: Receipt?, val pending: Boolean, val bonus: Receipt?, val origin: UUID?)
    data class Result(val proof: Proof, val supplement: Int, val paid: Boolean)
    data class Confirmation(val event: UUID, val guild: UUID, val supplement: Int)

    /** No receipt, stale queue, unknown timing or wrong owner stops the operation before any award. */
    fun assess(proof: Proof, evidence: Evidence): Result {
        check(!evidence.pending) { "Native award still pending" }
        val original = checkNotNull(evidence.native) { "No native receipt" }
        check(original.id == proof.native && original.guild == proof.guild && original.actor == null &&
            original.source == ExperienceSource.GUILD_ADVANCEMENT.name && original.amount == 2_500)
        val topUp = when {
            original.at in 1L until proof.started && evidence.origin != proof.event -> 50_000
            original.at >= proof.reserved && evidence.origin == proof.event -> 47_500
            else -> error("Native receipt cannot be assigned to this match")
        }
        evidence.bonus?.let {
            check(it.id == slot && it.guild == proof.guild && it.actor == null && it.amount == topUp &&
                it.source == ExperienceSource.GUILD_ADVANCEMENT.name && it.at >= maxOf(proof.won, original.at))
        }
        return Result(proof, topUp, evidence.bonus != null)
    }

    /** A matching committed receipt, not a response code, is the only proof of payment. */
    fun verifyOrSettle(
        confirmation: Confirmation?,
        proof: () -> Proof,
        receipts: (Proof) -> Evidence,
        now: Long = System.currentTimeMillis(),
        award: (UUID, Int, ExperienceSource, UUID) -> SystemAward,
    ): Result {
        val first = proof()
        val evidence = receipts(first)
        val quote = assess(first, evidence)
        if (confirmation == null) return quote
        check(confirmation == Confirmation(first.event, first.guild, quote.supplement))
        if (quote.paid) return quote
        check(now >= maxOf(first.won, checkNotNull(evidence.native).at))
        check(proof() == first && receipts(first) == evidence)
        try {
            // Only GUILD_ADVANCEMENT receipts survive ledger retention. A separate UUID does not consume the normal node.
            award(first.guild, quote.supplement, ExperienceSource.GUILD_ADVANCEMENT, slot)
        } catch (_: Exception) {
            // A timeout can follow the commit. Never fall back to a fresh ID.
        }
        check(proof() == first)
        val result = assess(first, receipts(first))
        check(result.paid && result.supplement == quote.supplement)
        return result
    }
}
