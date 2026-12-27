package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.AuditedMembers
import net.lumalyte.lg.application.persistence.CommittedMemberRankChanges
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.results.OwnerRecoveryPreview
import net.lumalyte.lg.application.results.OwnerRecoveryPreviewResult
import net.lumalyte.lg.application.results.OwnerRecoveryResult
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.DepartureReason
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.api.events.GuildMemberJoinEvent
import net.lumalyte.lg.api.events.GuildMemberRemovedEvent
import net.lumalyte.lg.api.events.GuildOwnershipTransferEvent
import net.lumalyte.lg.infrastructure.services.apollo.GuildTeamService
import net.lumalyte.lg.infrastructure.services.apollo.GuildWaypointService
import net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService
import net.lumalyte.lg.infrastructure.listeners.GuildMemberRankActivityEvent
import org.bukkit.Bukkit
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID

class MemberServiceBukkit(
    private val memberRepository: MemberRepository,
    private val rankRepository: RankRepository,
    private val guildRepository: GuildRepository,
    private val progressionRepository: net.lumalyte.lg.application.persistence.ProgressionRepository,
    private val progressionConfigService: ProgressionConfigService,
    private val historyRepository: MembershipHistoryRepository,
    private val adminOverrideService: AdminOverrideService,
    private val guildRewards: net.lumalyte.lg.application.services.GuildRewardService? = null,
    private val invalidateClaimPermissionCache: (UUID) -> Unit = {},
    // Optional integrations are resolved on demand, after guild-core construction.
    // This avoids Apollo -> GuildService -> MemberService constructor cycles.
    private val guildTeamProvider: () -> GuildTeamService? = { null },
    private val guildWaypointProvider: () -> GuildWaypointService? = { null },
    private val guildNotificationProvider: () -> GuildNotificationService? = { null },
    // REQ-190: level-based capacity. Null config (tests, partial wiring) keeps the old behaviour.
    private val memberCapacity: (() -> net.lumalyte.lg.config.MainConfig)? = null,
    private val prestigeCount: (UUID) -> Int? = { null },
    private val capacityFloors: net.lumalyte.lg.application.persistence.MemberCapacityFloors? = null,
    // REQ-194: banned players are never added. Null (tests, partial wiring) skips the check.
    private val guildBans: net.lumalyte.lg.application.persistence.GuildBanRepository? = null,
) : MemberService {

    private val logger = LoggerFactory.getLogger(MemberServiceBukkit::class.java)

    override fun getMemberLimit(guildId: UUID): Int {
        return getMemberLimits(setOf(guildId)).getValue(guildId)
    }

    override fun getMemberLimits(guildIds: Set<UUID>): Map<UUID, Int> {
        if (guildIds.isEmpty()) return emptyMap()
        val levelRewards by lazy { progressionConfigService.getProgressionConfig().getActiveLevelRewards() }
        val settings = memberCapacity?.let { runCatching { it() }.getOrNull() }
        if (settings != null && settings.guild.memberCapacity.enabled) {
            return guildIds.associateWith { guildId -> levelCapacity(guildId, settings) }
        }
        return guildIds.associateWith { guildId ->
            guildRewards?.entitlementsIfEnabled(guildId)?.let { return@associateWith it.memberCapacity }
            val progression = progressionRepository.getGuildProgression(guildId)
            var maxMembers = 10
            if (progression != null) {
                for (level in 1..progression.currentLevel) {
                    maxMembers = maxOf(maxMembers, levelRewards[level]?.members ?: 10)
                }
            }
            maxMembers
        }
    }
    
    /** REQ-190: a failed level or prestige read counts as level 1 / not prestiged. */
    private fun levelCapacity(guildId: UUID, settings: net.lumalyte.lg.config.MainConfig): Int {
        val level = runCatching { progressionRepository.getGuildProgression(guildId)?.currentLevel }.getOrNull() ?: 1
        val prestige = runCatching { prestigeCount(guildId) }.getOrNull() ?: 0
        val floor = runCatching { capacityFloors?.floor(guildId) }.getOrNull()
        return net.lumalyte.lg.domain.values.GuildMemberCapacity.limit(
            level, prestige, floor, settings.guild.memberCapacity, settings.guild.maxMembersPerGuild,
        )
    }

    override fun addMember(playerId: UUID, guildId: UUID, rankId: UUID): Member? {
        // Check if guild exists
        if (guildRepository.getById(guildId) == null) {
            logger.warn("Attempted to add member to non-existent guild: $guildId")
            return null
        }
        
        // Check if rank exists and belongs to the guild
        val rank = rankRepository.getById(rankId) ?: return null
        if (rank.guildId != guildId) {
            logger.warn("Rank $rankId doesn't belong to guild $guildId")
            return null
        }
        
        // REQ-194: banned players never join, whatever the route; an unreadable ban list refuses too.
        guildBans?.let { bans ->
            val banned = runCatching { bans.isBanned(guildId, playerId) }
                .onFailure { logger.error("Unable to read bans for guild $guildId; refusing $playerId", it) }
                .getOrDefault(true)
            if (banned) {
                logger.info("Refused to add $playerId to guild $guildId: banned")
                return null
            }
        }

        // Check if player is already a member
        if (memberRepository.isPlayerInGuild(playerId, guildId)) {
            logger.warn("Player $playerId is already a member of guild $guildId")
            return null
        }

        // Check guild member limit (progression-based)
        val currentMemberCount = memberRepository.getByGuild(guildId).size
        val maxMembers = getMemberLimit(guildId)
        if (currentMemberCount >= maxMembers) {
            logger.warn("Guild $guildId has reached member limit: $currentMemberCount/$maxMembers")
            return null
        }

        val member = Member(
            playerId = playerId,
            guildId = guildId,
            rankId = rankId,
            joinedAt = Instant.now()
        )
        
        val result = memberRepository.add(member)
        if (result) {
            invalidateClaimPermissionCache(playerId)
            logger.info("Player $playerId added to guild $guildId with rank '${rank.name}'")

            // Fire event for progression system
            Bukkit.getPluginManager().callEvent(GuildMemberJoinEvent(guildId, playerId))

            // Record membership history
            if (memberRepository !is AuditedMembers) historyRepository.openStint(playerId, guildId)

            // Update Apollo team and waypoints (if available)
            try {
                val guildTeamService = guildTeamProvider()
                guildTeamService?.onPlayerJoinGuild(playerId, guildId)

                val guildWaypointService = guildWaypointProvider()
                val player = org.bukkit.Bukkit.getPlayer(playerId)
                if (player != null) {
                    guildWaypointService?.showGuildHomeWaypoints(player)
                }
            } catch (e: Exception) {
                // Silently fail if Apollo not available
                logger.debug("Apollo update skipped: ${e.message}")
            }

            return member
        }
        
        logger.error("Failed to add player $playerId to guild $guildId")
        return null
    }
    
    override fun removeMember(playerId: UUID, guildId: UUID, actorId: UUID): Boolean {
        // Check if actor has permission to manage members
        // EXCEPTION: Players can always leave voluntarily (remove themselves)
        if (actorId != playerId && !hasPermission(actorId, guildId, RankPermission.MANAGE_MEMBERS)) {
            logger.warn("Player $actorId attempted to remove member $playerId without permission")
            return false
        }

        // Bypass is a staff session, not a removable guild membership. A staff member
        // who also belongs to this guild cannot be kicked while their bypass is active.
        if (actorId != playerId && adminOverrideService.hasOverride(playerId)) {
            logger.warn("Refused to kick staff member $playerId while admin bypass is active")
            return false
        }

        // Check if player is actually a member
        if (!memberRepository.isPlayerInGuild(playerId, guildId)) {
            logger.warn("Player $playerId is not a member of guild $guildId")
            return false
        }

        // Voluntary leave transfers ownership first. No individual removal may delete an Owner,
        // including admin override; the repository repeats this guard against persisted state.
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val rank = rankRepository.getById(member.rankId)
        if (rank == null || rank.guildId != guildId || rank.priority == 0) {
            logger.warn("Cannot remove Owner or invalid-rank member $playerId from guild $guildId (actor=$actorId)")
            return false
        }

        // REQ-197: removing someone else needs a strictly higher rank.
        if (actorId != playerId) {
            val actorRank = memberRepository.getByPlayerAndGuild(actorId, guildId)?.let { rankRepository.getById(it.rankId) }
            if (actorRank == null || actorRank.guildId != guildId || actorRank.priority >= rank.priority) {
                logger.warn("Player $actorId cannot remove $playerId from guild $guildId: not a higher rank")
                return false
            }
        }

        // GuildBanService persists the ban before removing the member.
        val reason = when {
            actorId == playerId -> DepartureReason.LEFT
            guildBans?.isBanned(guildId, playerId) == true -> DepartureReason.BANNED
            else -> DepartureReason.KICKED
        }
        val result = if (memberRepository is AuditedMembers)
            memberRepository.removeWithReason(playerId, guildId, reason, actorId)
        else memberRepository.remove(playerId, guildId)
        if (result) {
            invalidateClaimPermissionCache(playerId)
            if (memberRepository !is AuditedMembers) historyRepository.closeStint(playerId, guildId, reason)

            // Update Apollo team and waypoints (if available)
            try {
                val guildTeamService = guildTeamProvider()
                guildTeamService?.onPlayerLeaveGuild(playerId, guildId)

                val guildWaypointService = guildWaypointProvider()
                val player = org.bukkit.Bukkit.getPlayer(playerId)
                if (player != null) {
                    // Refresh waypoints to remove old guild's homes
                    guildWaypointService?.showGuildHomeWaypoints(player)
                }
            } catch (e: Exception) {
                // Silently fail if Apollo not available
                logger.debug("Apollo update skipped: ${e.message}")
            }

            // Send Apollo notification (if available)
            try {
                val notificationService = guildNotificationProvider()
                val player = org.bukkit.Bukkit.getPlayer(playerId)
                val playerName = player?.name ?: "Player"
                val wasKicked = actorId != playerId

                notificationService?.notifyMemberLeave(guildId, playerName, wasKicked)
            } catch (e: Exception) {
                // Silently fail if Apollo not available
                logger.debug("Apollo notification skipped: ${e.message}")
            }

            if (actorId == playerId) {
                logger.info("Player $playerId left guild $guildId")
            } else {
                logger.info("Player $playerId removed from guild $guildId by $actorId")
            }

            Bukkit.getPluginManager().callEvent(GuildMemberRemovedEvent(guildId, playerId, actorId, actorId != playerId))

            // Note: Party preference cleanup is handled by the PartyChatCommand's clearInvalidPartyReferences method
            // which runs periodically and cleans up preferences for disbanded parties
        }
        return result
    }
    
    override fun changeMemberRank(playerId: UUID, guildId: UUID, newRankId: UUID, actorId: UUID): Boolean =
        changeMemberRank(playerId, guildId, newRankId, actorId, announce = true)

    override fun reassignMemberBeforeRankDeletion(playerId: UUID, guildId: UUID, newRankId: UUID, actorId: UUID): Boolean =
        changeMemberRank(playerId, guildId, newRankId, actorId, announce = false)

    private fun changeMemberRank(
        playerId: UUID,
        guildId: UUID,
        newRankId: UUID,
        actorId: UUID,
        announce: Boolean,
    ): Boolean {
        val isOverride = adminOverrideService.hasOverride(actorId)
        if (actorId != playerId && adminOverrideService.hasOverride(playerId)) return false

        // Check if actor has permission to manage members
        if (!isOverride && !hasPermission(actorId, guildId, RankPermission.MANAGE_MEMBERS)) {
            logger.warn("Player $actorId attempted to change rank for member $playerId without permission")
            return false
        }

        // Check if player is a member
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId)
        if (member == null) {
            logger.warn("changeMemberRank: target $playerId is not a member of guild $guildId (actor=$actorId, override=$isOverride)")
            return false
        }
        val currentRank = rankRepository.getById(member.rankId)
        if (currentRank == null) {
            logger.warn("changeMemberRank: current rank ${member.rankId} for $playerId not found (actor=$actorId)")
            return false
        }

        // Check if new rank exists and belongs to the guild
        val newRank = rankRepository.getById(newRankId)
        if (newRank == null) {
            logger.warn("changeMemberRank: new rank $newRankId not found (actor=$actorId, override=$isOverride)")
            return false
        }
        if (newRank.guildId != guildId) {
            logger.warn("Rank $newRankId doesn't belong to guild $guildId")
            return false
        }

        // OWNER PROTECTION: even with admin override, all ownership changes must use the atomic transfer flow.
        if (newRank.priority == 0) {
            logger.warn("Cannot directly promote to owner rank - use ownership transfer instead (actor=$actorId, override=$isOverride)")
            return false
        }
        if (currentRank.priority == 0) {
            logger.warn("Cannot directly change the current owner's rank - use ownership transfer instead (actor=$actorId, override=$isOverride)")
            return false
        }

        if (!isOverride) {
            // PRIORITY CHECK: Actor must strictly outrank the target (lower priority number = higher rank)
            val actorMember = memberRepository.getByPlayerAndGuild(actorId, guildId) ?: return false
            val actorRank = rankRepository.getById(actorMember.rankId) ?: return false
            if (actorRank.priority >= currentRank.priority) {
                logger.warn("Player $actorId (priority ${actorRank.priority}) cannot manage member $playerId (priority ${currentRank.priority})")
                return false
            }

            // PRIORITY CHECK: New rank must be strictly lower than actor's rank (cannot promote to own level or above)
            if (newRank.priority <= actorRank.priority) {
                logger.warn("Player $actorId (priority ${actorRank.priority}) cannot assign rank with priority ${newRank.priority} — must be greater than actor's own priority")
                return false
            }
        } else {
            logger.info("Admin override: $actorId changing rank for $playerId to '${newRank.name}' (priority ${newRank.priority}) in guild $guildId")
        }

        val result = writeMemberRank(member, currentRank, newRank, announce)
        if (result) {
            invalidateClaimPermissionCache(playerId)
            logger.info("Player $playerId rank changed to '${newRank.name}' in guild $guildId by $actorId")

            // Send Apollo notification (if available)
            try {
                val notificationService = guildNotificationProvider()
                val actor = org.bukkit.Bukkit.getPlayer(actorId)
                val actorName = actor?.name ?: "Admin"

                // Determine if it's a promotion or demotion
                if (newRank.priority < currentRank.priority) {
                    // Lower priority number = higher rank = promotion
                    notificationService?.notifyPromotion(playerId, guildId, newRank.name, actorName)
                } else {
                    // Higher priority number = lower rank = demotion
                    notificationService?.notifyDemotion(playerId, guildId, newRank.name, actorName)
                }
            } catch (e: Exception) {
                // Silently fail if Apollo not available
                logger.debug("Apollo notification skipped: ${e.message}")
            }
        }
        return result
    }
    
    override fun getMember(playerId: UUID, guildId: UUID): Member? = 
        memberRepository.getByPlayerAndGuild(playerId, guildId)
    
    override fun getGuildMembers(guildId: UUID): Set<Member> = memberRepository.getByGuild(guildId)
    
    override fun getPlayerGuilds(playerId: UUID): Set<UUID> = memberRepository.getGuildsByPlayer(playerId)
    
    override fun getPlayerRankId(playerId: UUID, guildId: UUID): UUID? = 
        memberRepository.getRankId(playerId, guildId)
    
    override fun getMembersByRank(guildId: UUID, rankId: UUID): Set<Member> = 
        memberRepository.getByRank(guildId, rankId)
    
    override fun getMemberCount(guildId: UUID): Int = memberRepository.getMemberCount(guildId)
    
    override fun isPlayerInGuild(playerId: UUID, guildId: UUID): Boolean = 
        memberRepository.isPlayerInGuild(playerId, guildId)
    
    override fun getTotalMemberCount(): Int = memberRepository.getTotalCount()
    
    override fun promoteMember(playerId: UUID, guildId: UUID, actorId: UUID): Boolean {
        // Check if actor has permission to manage members
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_MEMBERS)) {
            logger.warn("Player $actorId attempted to promote member $playerId without permission")
            return false
        }

        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val currentRank = rankRepository.getById(member.rankId) ?: return false

        if (actorId != playerId && adminOverrideService.hasOverride(playerId)) return false
        val bypass = adminOverrideService.hasOverride(actorId)
        val actorPriority = if (bypass) -1 else {
            val actorMember = memberRepository.getByPlayerAndGuild(actorId, guildId) ?: return false
            rankRepository.getById(actorMember.rankId)?.priority ?: return false
        }
        if (actorPriority >= currentRank.priority) {
            logger.warn("Player $actorId cannot promote member $playerId at priority ${currentRank.priority}")
            return false
        }

        // Get all ranks for the guild, sorted by priority (ascending)
        val guildRanks = rankRepository.getByGuild(guildId).sortedBy { it.priority }

        // Find the next rank (lower priority number = higher rank)
        val currentIndex = guildRanks.indexOfFirst { it.id == currentRank.id }
        if (currentIndex <= 0) {
            logger.warn("Player $playerId is already at the highest rank")
            return false
        }

        val nextRank = guildRanks[currentIndex - 1]

        // OWNER PROTECTION: Prevent promoting anyone to owner rank (priority 0) - use ownership transfer instead
        if (nextRank.priority == 0) {
            logger.warn("Cannot promote to owner rank - use ownership transfer instead")
            return false
        }

        // PRIORITY CHECK: Cannot promote target to rank equal to or higher than actor's own rank
        if (nextRank.priority <= actorPriority) {
            logger.warn("Player $actorId cannot promote member $playerId to priority ${nextRank.priority} — must remain greater than actor's own priority")
            return false
        }

        val result = writeMemberRank(member, currentRank, nextRank, announce = true)
        if (result) {
            invalidateClaimPermissionCache(playerId)
            logger.info("Player $playerId promoted from '${currentRank.name}' to '${nextRank.name}' in guild $guildId by $actorId")
        }
        return result
    }
    
    override fun demoteMember(playerId: UUID, guildId: UUID, actorId: UUID): Boolean {
        // Check if actor has permission to manage members
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_MEMBERS)) {
            logger.warn("Player $actorId attempted to demote member $playerId without permission")
            return false
        }

        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val currentRank = rankRepository.getById(member.rankId) ?: return false

        // OWNER PROTECTION: Prevent owner from demoting themselves
        if (currentRank.priority == 0 && playerId == actorId) {
            logger.warn("Player $actorId (owner) attempted to demote themselves - ownership transfer required")
            return false
        }

        if (actorId != playerId && adminOverrideService.hasOverride(playerId)) return false
        // Even a bypassed admin must use the atomic ownership-transfer path.
        if (currentRank.priority == 0) return false
        val actorPriority = if (adminOverrideService.hasOverride(actorId)) -1 else {
            val actorMember = memberRepository.getByPlayerAndGuild(actorId, guildId) ?: return false
            rankRepository.getById(actorMember.rankId)?.priority ?: return false
        }
        if (actorPriority >= currentRank.priority) {
            logger.warn("Player $actorId cannot demote member $playerId at priority ${currentRank.priority}")
            return false
        }

        // Get all ranks for the guild, sorted by priority (ascending)
        val guildRanks = rankRepository.getByGuild(guildId).sortedBy { it.priority }

        // Find the next rank (higher priority number = lower rank)
        val currentIndex = guildRanks.indexOfFirst { it.id == currentRank.id }
        if (currentIndex >= guildRanks.size - 1) {
            logger.warn("Player $playerId is already at the lowest rank")
            return false
        }

        val nextRank = guildRanks[currentIndex + 1]
        val result = writeMemberRank(member, currentRank, nextRank, announce = true)
        if (result) {
            invalidateClaimPermissionCache(playerId)
            logger.info("Player $playerId demoted from '${currentRank.name}' to '${nextRank.name}' in guild $guildId by $actorId")
        }
        return result
    }

    private fun writeMemberRank(member: Member, current: Rank, next: Rank, announce: Boolean): Boolean {
        val committedRanks = memberRepository as? CommittedMemberRankChanges
        if (!announce || committedRanks == null || current.id == next.id || current.priority == next.priority ||
            current.priority <= 0 || next.priority <= 0
        ) return memberRepository.update(member.copy(rankId = next.id))

        if (!committedRanks.changeNonOwnerRank(member, current.priority, next.id, next.priority)) return false
        val direction = if (next.priority < current.priority) GuildMemberRankActivityEvent.Direction.PROMOTED
            else GuildMemberRankActivityEvent.Direction.DEMOTED
        try {
            Bukkit.getPluginManager().callEvent(
                GuildMemberRankActivityEvent(member.guildId, member.playerId, direction, !Bukkit.isPrimaryThread()),
            )
        } catch (_: IllegalStateException) {
            // A plugin shutdown or invalid event context cannot undo the committed rank change.
            logger.debug("Committed guild membership rank activity event was not dispatched")
        }
        return true
    }

    override fun transferOwnership(guildId: UUID, currentOwnerId: UUID, newOwnerId: UUID): Boolean {
        // Verify current owner is actually the owner
        val currentOwner = memberRepository.getByPlayerAndGuild(currentOwnerId, guildId) ?: run {
            logger.warn("Current owner $currentOwnerId not found in guild $guildId")
            return false
        }
        val currentOwnerRank = rankRepository.getById(currentOwner.rankId) ?: run {
            logger.warn("Current owner rank not found")
            return false
        }
        if (currentOwnerRank.priority != 0) {
            logger.warn("Player $currentOwnerId is not the owner (priority ${currentOwnerRank.priority})")
            return false
        }

        // Verify new owner exists and is a member
        val newOwner = memberRepository.getByPlayerAndGuild(newOwnerId, guildId) ?: run {
            logger.warn("New owner $newOwnerId not found in guild $guildId")
            return false
        }

        // Cannot transfer to self
        if (currentOwnerId == newOwnerId) {
            logger.warn("Cannot transfer ownership to self")
            return false
        }

        // Get all ranks sorted by priority
        val guildRanks = rankRepository.getByGuild(guildId).sortedBy { it.priority }
        if (guildRanks.size < 2) {
            logger.warn("Guild $guildId doesn't have enough ranks for ownership transfer")
            return false
        }

        val ownerRank = guildRanks.first() // Priority 0
        val secondHighestRank = guildRanks[1] // Usually co-owner

        // Atomically update both members
        try {
            if (ownerRank.id != currentOwner.rankId || secondHighestRank.priority == 0) return false
            if (!memberRepository.transferOwnership(currentOwner, newOwner, secondHighestRank.id)) {
                logger.error("Ownership transfer was not committed; both previous ranks were preserved")
                return false
            }

            invalidateClaimPermissionCache(currentOwnerId)
            invalidateClaimPermissionCache(newOwnerId)
            logger.info("Ownership of guild $guildId transferred from $currentOwnerId to $newOwnerId")
            Bukkit.getPluginManager().callEvent(GuildOwnershipTransferEvent(guildId, currentOwnerId, newOwnerId))
            return true
        } catch (e: Exception) {
            // Service operation - catching all exceptions to prevent service failure
            logger.error("Error during ownership transfer: ${e.message}", e)
            return false
        }
    }

    override fun previewOwnerRecovery(guildId: UUID, playerId: UUID): OwnerRecoveryPreviewResult =
        memberRepository.previewOwnerRecovery(guildId, playerId)

    override fun recoverOwnership(preview: OwnerRecoveryPreview): OwnerRecoveryResult {
        val result = memberRepository.recoverOwnership(preview)
        if (result is OwnerRecoveryResult.Recovered) {
            // Permission refresh is post-commit. A notification failure must not misreport a committed
            // recovery as rejected, which could encourage an unsafe retry.
            try {
                invalidateClaimPermissionCache(result.preview.member.playerId)
            } catch (error: Exception) {
                java.util.logging.Logger.getLogger("LumaGuilds").log(
                    java.util.logging.Level.SEVERE,
                    "Owner recovery committed for guild ${preview.guildId}; permission cache refresh failed",
                    error,
                )
            }
        }
        return result
    }

    override fun hasPermission(playerId: UUID, guildId: UUID, permission: RankPermission): Boolean {
        if (adminOverrideService.hasOverride(playerId)) return true
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val rank = rankRepository.getById(member.rankId) ?: return false
        // Owner (priority 0) implicitly has all permissions, even those added
        // after guild creation — avoids stale permission sets for old guilds.
        if (rank.priority == 0) return true
        return rank.permissions.contains(permission)
    }
}
