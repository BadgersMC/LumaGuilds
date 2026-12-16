package net.lumalyte.lg.domain.entities

import java.time.Instant
import java.util.UUID

enum class DepartureReason { LEFT, KICKED, DISBANDED, BANNED }

data class MembershipHistory(
    val id: UUID,
    val playerId: UUID,
    val guildId: UUID,
    val joinedAt: Instant,
    val departedAt: Instant? = null,
    val departureReason: DepartureReason? = null,
    val recruitXpAwardedAt: Instant? = null,
) {
    val isOpen: Boolean get() = departedAt == null
}
