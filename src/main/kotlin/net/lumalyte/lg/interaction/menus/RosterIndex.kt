package net.lumalyte.lg.interaction.menus

import net.lumalyte.lg.domain.entities.*
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal enum class RosterFilter { ALL, ACTIVE, LEFT, KICKED, BANNED, FORMER }
internal enum class RosterOrder { NEWEST, OLDEST, ALPHABETICAL }

internal data class RosterPlayer(
    val id: UUID, val name: String, val visits: List<MembershipHistory>,
    val status: RosterFilter, val total: Duration
) {
    val last: MembershipHistory get() = visits.first()
    val first: MembershipHistory get() = visits.last()
}

internal object RosterIndex {
    fun players(history: List<MembershipHistory>, active: Set<UUID>, banned: Set<UUID>,
                now: Instant, name: (UUID) -> String): List<RosterPlayer> =
        history.groupBy { it.playerId }.map { (id, records) ->
            val visits = records.sortedWith(compareByDescending<MembershipHistory> { it.joinedAt }
                .thenByDescending { it.isOpen }.thenBy { it.id })
            val status = when {
                id in active -> RosterFilter.ACTIVE
                id in banned -> RosterFilter.BANNED
                visits.first().departureReason == DepartureReason.LEFT -> RosterFilter.LEFT
                visits.first().departureReason == DepartureReason.KICKED -> RosterFilter.KICKED
                else -> RosterFilter.FORMER
            }
            // Never count an unresolved old membership as still active or double-count overlap.
            var until = now
            var total = Duration.ZERO
            for (visit in visits) {
                val end = visit.departedAt ?: if (id in active && visit == visits.first()) now else visit.joinedAt
                val span = Duration.between(visit.joinedAt, minOf(until, end))
                if (!span.isNegative) total = total.plus(span)
                until = minOf(until, visit.joinedAt)
            }
            RosterPlayer(id, name(id), visits, status, total)
        }

    fun select(players: List<RosterPlayer>, filter: RosterFilter, query: String, sort: RosterOrder) =
        players.filter { (filter == RosterFilter.ALL || filter == it.status ||
            filter == RosterFilter.FORMER && it.status != RosterFilter.ACTIVE) &&
            it.name.contains(query.trim(), ignoreCase = true) }
            .sortedWith(when (sort) {
                RosterOrder.NEWEST -> compareByDescending<RosterPlayer> { it.last.joinedAt }
                RosterOrder.OLDEST -> compareBy { it.first.joinedAt }
                RosterOrder.ALPHABETICAL -> compareBy { it.name.lowercase() }
            }.thenBy { it.id })
}
