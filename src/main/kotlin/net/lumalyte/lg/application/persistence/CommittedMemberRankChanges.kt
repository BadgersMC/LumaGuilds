package net.lumalyte.lg.application.persistence

import net.lumalyte.lg.domain.entities.Member
import java.util.UUID

/** Optional durable comparison for alertable moves. Implementations confirm rank, precedence and membership at write time. */
interface CommittedMemberRankChanges {
    fun changeNonOwnerRank(
        expectedMember: Member,
        expectedPriority: Int,
        newRankId: UUID,
        newPriority: Int,
    ): Boolean
}
