package net.lumalyte.lg.interaction.menus

import java.util.UUID

/**
 * REQ-190: the member cap pages show is the member service's limit (level,
 * prestige and protected floor), not the flat number in the reward snapshot.
 */
internal fun memberCapacityShown(
    guildId: UUID,
    fallback: Int,
    members: net.lumalyte.lg.application.services.MemberService,
): Int = runCatching { members.getMemberLimit(guildId) }.getOrDefault(fallback)
