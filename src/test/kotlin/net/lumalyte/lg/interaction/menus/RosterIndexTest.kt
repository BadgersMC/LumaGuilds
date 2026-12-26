package net.lumalyte.lg.interaction.menus

import net.lumalyte.lg.domain.entities.DepartureReason
import net.lumalyte.lg.domain.entities.MembershipHistory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class RosterIndexTest {
    private val guild = UUID.randomUUID()
    private val alice = UUID.randomUUID()
    private val bob = UUID.randomUUID()
    private fun visit(id: UUID, start: Long, end: Long? = null, reason: DepartureReason? = null) =
        MembershipHistory(UUID.randomUUID(), id, guild, Instant.ofEpochSecond(start),
            end?.let { Instant.ofEpochSecond(it) }, reason)

    @Test fun rejoiningPreservesHistoryAndExcludesGapsAndOverlaps() {
        val rows = listOf(visit(alice, 1, 3, DepartureReason.LEFT), visit(alice, 8),
            visit(alice, 5, 9, DepartureReason.KICKED))
        val player = RosterIndex.players(rows, setOf(alice), emptySet(), Instant.ofEpochSecond(10)) { "Alice" }.single()
        assertEquals(RosterFilter.ACTIVE, player.status)
        assertEquals(listOf(rows[1], rows[2], rows[0]), player.visits)
        assertEquals(Duration.ofSeconds(7), player.total)
    }

    @Test fun unbanKeepsPriorBanAndFormerFilterIncludesKicks() {
        val rows = listOf(visit(alice, 1, 3, DepartureReason.BANNED), visit(bob, 2, 4, DepartureReason.KICKED))
        fun index(bans: Set<UUID>) = RosterIndex.players(rows, emptySet(), bans, Instant.ofEpochSecond(10)) {
            if (it == alice) "Alice" else "Bob"
        }
        val players = index(setOf(alice))
        assertEquals(alice, RosterIndex.select(players, RosterFilter.BANNED, " LIC ", RosterOrder.NEWEST).single().id)
        assertEquals(listOf(bob, alice), RosterIndex.select(players, RosterFilter.FORMER, "", RosterOrder.NEWEST).map { it.id })
        assertEquals(listOf(alice, bob), RosterIndex.select(players, RosterFilter.ALL, "", RosterOrder.ALPHABETICAL).map { it.id })
        val former = index(emptySet()).single { it.id == alice }
        assertEquals(RosterFilter.FORMER, former.status)
        assertEquals(DepartureReason.BANNED, former.last.departureReason)
    }
}
