package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.utils.RankNameContent

import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.persistence.RankClaimPermissionProfileRepository
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.application.services.PriorityDirection
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import org.slf4j.LoggerFactory
import java.util.UUID

class RankServiceBukkit(
    private val rankRepository: RankRepository,
    private val memberRepository: MemberRepository,
    private val guildRepository: GuildRepository,
    private val memberService: net.lumalyte.lg.application.services.MemberService,
    private val rankClaimPermissionProfiles: RankClaimPermissionProfileRepository,
    private val invalidateClaimPermissionCacheForPlayer: (UUID) -> Unit = {},
    private val invalidateClaimPermissionCacheForGuild: (UUID) -> Unit = {},
    private val adminOverrideService: AdminOverrideService? = null,
) : RankService {
    
    private val logger = LoggerFactory.getLogger(RankServiceBukkit::class.java)

    private fun rollbackCreatedRanks(ranks: Collection<Rank>) {
        ranks.toList().asReversed().forEach { rank ->
            if (!rankRepository.remove(rank.id)) {
                logger.error("Failed to roll back rank {} after claim-permission profile failure", rank.id)
            }
            runCatching { rankClaimPermissionProfiles.remove(rank.id) }
                .onFailure {
                    logger.warn("Failed to clear claim-permission profile while rolling back rank ${rank.id}", it)
                }
        }
    }
    
    private fun hasBypass(playerId: UUID): Boolean = adminOverrideService?.hasOverride(playerId) == true

    private fun canEditRank(actorId: UUID, rank: Rank): Boolean {
        if (hasBypass(actorId)) return true
        val actor = getPlayerRank(actorId, rank.guildId) ?: return false
        return actor.priority == 0 || actor.priority < rank.priority
    }

    private fun canGrant(actorId: UUID, guildId: UUID, permissions: Set<RankPermission>): Boolean {
        if (hasBypass(actorId)) return true
        val actor = getPlayerRank(actorId, guildId) ?: return false
        return actor.priority == 0 || actor.permissions.containsAll(permissions)
    }

    override fun listRanks(guildId: UUID): Set<Rank> = rankRepository.getByGuild(guildId)
    
    override fun addRank(guildId: UUID, name: String, permissions: Set<RankPermission>, actorId: UUID): Rank? {
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to add rank to guild $guildId without permission")
            return null
        }
        
        if (!canGrant(actorId, guildId, permissions)) return null

        // Validate rank name
        if (!RankNameContent.valid(name)) {
            logger.warn("Invalid rank name: $name")
            return null
        }
        
        // Check if name is already taken in this guild
        if (rankRepository.isNameTaken(guildId, name)) {
            logger.warn("Rank name already taken in guild: $name")
            return null
        }
        
        // Create rank
        val rankId = UUID.randomUUID()
        val priority = rankRepository.getNextPriority(guildId)
        // Admins can create ranks in guilds they do not belong to.
        if (!hasBypass(actorId)) {
            val actorRank = getPlayerRank(actorId, guildId) ?: return null
            if (priority <= actorRank.priority) return null
        }
        val rank = Rank(
            id = rankId,
            guildId = guildId,
            name = name,
            priority = priority,
            permissions = permissions
        )
        
        val result = rankRepository.add(rank)
        if (result) {
            try {
                rankClaimPermissionProfiles.getOrCreate(rank.id, rank.name)
            } catch (error: Exception) {
                logger.error("Failed to establish claim-permission profile for new rank ${rank.id}", error)
                rollbackCreatedRanks(listOf(rank))
                return null
            }
            invalidateClaimPermissionCacheForGuild(guildId)
            logger.info("Added rank '$name' to guild $guildId by $actorId")
            return rank
        }
        
        logger.error("Failed to add rank '$name' to guild $guildId")
        return null
    }
    
    override fun renameRank(rankId: UUID, newName: String, actorId: UUID): Boolean {
        val rank = rankRepository.getById(rankId) ?: return false
        if (!canEditRank(actorId, rank)) return false
        
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to rename rank $rankId without permission")
            return false
        }
        
        // Validate new name
        if (!RankNameContent.valid(newName)) {
            logger.warn("Invalid rank name: $newName")
            return false
        }
        
        // Check if new name is already taken in this guild
        if (rankRepository.getByName(rank.guildId, newName)?.id?.let { it != rank.id } == true) {
            logger.warn("Rank name already taken in guild: $newName")
            return false
        }
        
        // Freeze the legacy config identity against this stable rank ID before
        // changing its display name. If persistence fails, abort rather than silently
        // changing the permissions that will apply after the rename.
        try {
            rankClaimPermissionProfiles.getOrCreate(rank.id, rank.name)
        } catch (error: Exception) {
            logger.error("Failed to preserve claim-permission profile before renaming rank $rankId", error)
            return false
        }

        val updatedRank = rank.copy(name = newName)
        val result = rankRepository.update(updatedRank)
        if (result) {
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Rank $rankId renamed to '$newName' by $actorId")
        }
        return result
    }
    
    override fun migrateAndDeleteRank(
        rankId: UUID,
        targetId: UUID,
        actorId: UUID,
        expected: Set<net.lumalyte.lg.domain.entities.Member>,
    ): Boolean {
        val source = rankRepository.getById(rankId) ?: return false
        val target = rankRepository.getById(targetId) ?: return false
        val guild = source.guildId
        if (source.priority <= 0 || target.priority <= 0 || target.guildId != guild || rankId == targetId ||
            !canEditRank(actorId, source) || !canEditRank(actorId, target) ||
            !hasPermission(actorId, guild, RankPermission.MANAGE_RANKS) ||
            !hasPermission(actorId, guild, RankPermission.MANAGE_MEMBERS) ||
            expected.isEmpty() || expected.any { it.playerId == actorId || hasBypass(it.playerId) } ||
            memberRepository.getByRank(guild, rankId) != expected) return false
        if (!rankRepository.migrateAndRemove(source, target, memberRepository, expected)) return false
        runCatching { rankClaimPermissionProfiles.remove(rankId) }
            .onFailure { logger.warn("Failed to clear deleted rank profile $rankId", it) }
        invalidateClaimPermissionCacheForGuild(guild)
        logger.info("Rank $rankId deleted by $actorId after moving ${expected.size} members to $targetId")
        return true
    }

    override fun deleteRank(rankId: UUID, actorId: UUID): Boolean {
        val rank = rankRepository.getById(rankId) ?: return false
        if (!canEditRank(actorId, rank)) return false
        if (rank.priority == 0) return false
        
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to delete rank $rankId without permission")
            return false
        }
        
        // Check if rank is in use by any members
        val membersWithRank = memberRepository.getByRank(rank.guildId, rankId)
        if (membersWithRank.isNotEmpty()) {
            logger.warn("Cannot delete rank $rankId - it has ${membersWithRank.size} members")
            return false
        }
        
        val result = rankRepository.remove(rankId)
        if (result) {
            // Normally removed by FK cascade; clear the repository cache as well.
            runCatching { rankClaimPermissionProfiles.remove(rankId) }
                .onFailure { logger.warn("Failed to clear claim-permission profile cache for deleted rank $rankId", it) }
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Rank $rankId deleted by $actorId")
        }
        return result
    }
    
    override fun setRankPermissions(rankId: UUID, permissions: Set<RankPermission>, actorId: UUID): Boolean {
        val rank = rankRepository.getById(rankId) ?: return false
        if (!canEditRank(actorId, rank)) return false
        if (!canGrant(actorId, rank.guildId, permissions - rank.permissions)) return false
        
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to set permissions for rank $rankId without permission")
            return false
        }
        
        val updatedRank = rank.copy(permissions = permissions)
        val result = rankRepository.update(updatedRank)
        if (result) {
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Permissions for rank $rankId set by $actorId: ${permissions.map { it.name }}")
        }
        return result
    }
    
    override fun addRankPermission(rankId: UUID, permission: RankPermission, actorId: UUID): Boolean {
        val rank = rankRepository.getById(rankId) ?: return false
        if (!canEditRank(actorId, rank)) return false
        if (!canGrant(actorId, rank.guildId, setOf(permission))) return false
        
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to add permission to rank $rankId without permission")
            return false
        }
        
        if (rank.permissions.contains(permission)) {
            logger.warn("Rank $rankId already has permission ${permission.name}")
            return false
        }
        
        val updatedPermissions = rank.permissions + permission
        val updatedRank = rank.copy(permissions = updatedPermissions)
        val result = rankRepository.update(updatedRank)
        if (result) {
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Permission ${permission.name} added to rank $rankId by $actorId")
        }
        return result
    }
    
    override fun removeRankPermission(rankId: UUID, permission: RankPermission, actorId: UUID): Boolean {
        val rank = rankRepository.getById(rankId) ?: return false
        if (!canEditRank(actorId, rank)) return false
        
        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to remove permission from rank $rankId without permission")
            return false
        }
        
        if (!rank.permissions.contains(permission)) {
            logger.warn("Rank $rankId doesn't have permission ${permission.name}")
            return false
        }
        
        val updatedPermissions = rank.permissions - permission
        val updatedRank = rank.copy(permissions = updatedPermissions)
        val result = rankRepository.update(updatedRank)
        if (result) {
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Permission ${permission.name} removed from rank $rankId by $actorId")
        }
        return result
    }
    
    override fun assignRank(playerId: UUID, guildId: UUID, rankId: UUID, actorId: UUID): Boolean {
        // Check if actor has permission to manage members
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_MEMBERS)) {
            logger.warn("Player $actorId attempted to assign rank to player $playerId without permission")
            return false
        }
        
        // Check if rank exists and belongs to the guild
        val rank = rankRepository.getById(rankId) ?: return false
        if (rank.guildId != guildId) {
            logger.warn("Rank $rankId doesn't belong to guild $guildId")
            return false
        }
        
        val bypass = hasBypass(actorId)
        // A guild cannot kick or demote another staff member while their bypass is active.
        if (playerId != actorId && hasBypass(playerId)) return false
        val actorRank = if (bypass) null else getPlayerRank(actorId, guildId) ?: return false
        if (!bypass && (playerId == actorId || rank.priority <= requireNotNull(actorRank).priority)) return false
        // Ownership must move through MemberService.transferOwnership, never ordinary assignment.
        if (rank.priority == 0) return false

        // Check if player is already a member
        val existingMember = memberRepository.getByPlayerAndGuild(playerId, guildId)
        if (existingMember != null) {
            val currentRank = rankRepository.getById(existingMember.rankId) ?: return false
            if (currentRank.priority == 0 || (!bypass && currentRank.priority <= requireNotNull(actorRank).priority)) return false
            // Update existing member's rank
            val updatedMember = existingMember.copy(rankId = rankId)
            val result = memberRepository.update(updatedMember)
            if (result) {
                invalidateClaimPermissionCacheForPlayer(playerId)
                logger.info("Player $playerId rank changed to '${rank.name}' in guild $guildId by $actorId")
            }
            return result
        } else {
            // Add new member
            val member = memberService.addMember(playerId, guildId, rankId)
            if (member != null) {
                logger.info("Player $playerId added to guild $guildId with rank '${rank.name}' by $actorId")
                return true
            }
            return false
        }
    }
    
    override fun getPlayerRank(playerId: UUID, guildId: UUID): Rank? {
        val rankId = memberRepository.getRankId(playerId, guildId) ?: return null
        return rankRepository.getById(rankId)
    }
    
    override fun getRank(rankId: UUID): Rank? = rankRepository.getById(rankId)
    
    override fun getRankByName(guildId: UUID, name: String): Rank? = rankRepository.getByName(guildId, name)
    
    override fun getDefaultRank(guildId: UUID): Rank? = rankRepository.getDefaultRank(guildId)
    
    override fun getHighestRank(guildId: UUID): Rank? = rankRepository.getHighestRank(guildId)
    
    override fun hasPermission(playerId: UUID, guildId: UUID, permission: RankPermission): Boolean {
        if (hasBypass(playerId)) return true
        val rank = getPlayerRank(playerId, guildId) ?: return false
        // Owner (priority 0) implicitly has all permissions.
        if (rank.priority == 0) return true
        return rank.permissions.contains(permission)
    }
    
    override fun getRankCount(guildId: UUID): Int = rankRepository.getCountByGuild(guildId)

    override fun updateRank(rank: Rank, actorId: UUID): Boolean {
        // Check if rank exists
        val existingRank = rankRepository.getById(rank.id) ?: return false
        if (!canEditRank(actorId, existingRank)) return false
        if (existingRank.priority != rank.priority) return false
        if (!canGrant(actorId, rank.guildId, rank.permissions - existingRank.permissions)) return false

        // Validate that the rank belongs to the same guild
        if (existingRank.guildId != rank.guildId) {
            logger.warn("Cannot update rank ${rank.id} - guild mismatch")
            return false
        }

        // Check if actor has permission to manage ranks
        if (!hasPermission(actorId, rank.guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to update rank ${rank.id} without permission")
            return false
        }

        if (existingRank.name != rank.name) {
            if (!RankNameContent.valid(rank.name)) return false
            if (rankRepository.getByName(rank.guildId, rank.name)?.id?.let { it != rank.id } == true) return false
            try {
                rankClaimPermissionProfiles.getOrCreate(existingRank.id, existingRank.name)
            } catch (error: Exception) {
                logger.error(
                    "Failed to preserve claim-permission profile before updating rank ${rank.id}",
                    error,
                )
                return false
            }
        }

        val result = rankRepository.update(rank)
        if (result) {
            invalidateClaimPermissionCacheForGuild(rank.guildId)
            logger.info("Rank ${rank.id} updated by $actorId: name='${rank.name}', permissions=${rank.permissions.size}, icon='${rank.icon}'")
        }
        return result
    }

    override fun createDefaultRanks(guildId: UUID, ownerId: UUID): Boolean {
        val defaultRanks = listOf(
            Rank(UUID.randomUUID(), guildId, "Owner", 0, RankPermission.values().toSet()),
            Rank(UUID.randomUUID(), guildId, "Co-Owner", 1, setOf(
                RankPermission.MANAGE_RANKS,
                RankPermission.MANAGE_MEMBERS,
                RankPermission.MANAGE_BANNER,
                RankPermission.MANAGE_HOME,
                RankPermission.MANAGE_MODE,
                RankPermission.MANAGE_RELATIONS,
                RankPermission.DECLARE_WAR,
                RankPermission.PLACE_WAR_BANNER,
                RankPermission.DEPOSIT_TO_BANK,
                RankPermission.WITHDRAW_FROM_BANK,
                RankPermission.VIEW_BANK_TRANSACTIONS,
                RankPermission.SEND_ANNOUNCEMENTS,
                RankPermission.SEND_PINGS,
                RankPermission.MANAGE_CLAIMS,
                RankPermission.MANAGE_FLAGS,
                RankPermission.MANAGE_PERMISSIONS
            )),
            Rank(UUID.randomUUID(), guildId, "Admin", 2, setOf(
                RankPermission.MANAGE_MEMBERS,
                RankPermission.MANAGE_BANNER,
                RankPermission.MANAGE_HOME,
                RankPermission.MANAGE_RELATIONS,
                RankPermission.DECLARE_WAR,
                RankPermission.PLACE_WAR_BANNER,
                RankPermission.DEPOSIT_TO_BANK,
                RankPermission.VIEW_BANK_TRANSACTIONS,
                RankPermission.SEND_ANNOUNCEMENTS,
                RankPermission.SEND_PINGS,
                RankPermission.MANAGE_CLAIMS,
                RankPermission.MANAGE_FLAGS
            )),
            Rank(UUID.randomUUID(), guildId, "Mod", 3, setOf(
                RankPermission.MANAGE_MEMBERS,
                RankPermission.DEPOSIT_TO_BANK,
                RankPermission.VIEW_BANK_TRANSACTIONS,
                RankPermission.SEND_ANNOUNCEMENTS,
                RankPermission.MANAGE_CLAIMS
            )),
            Rank(UUID.randomUUID(), guildId, "Member", 4, setOf(
                RankPermission.VIEW_BANK_TRANSACTIONS
            ))
        )
        
        val createdRanks = mutableListOf<Rank>()
        for (rank in defaultRanks) {
            if (!rankRepository.add(rank)) {
                logger.error("Failed to create default rank: ${rank.name}")
                rollbackCreatedRanks(createdRanks)
                return false
            }
            createdRanks += rank
            try {
                rankClaimPermissionProfiles.getOrCreate(rank.id, rank.name)
            } catch (error: Exception) {
                logger.error(
                    "Failed to establish claim-permission profile for default rank ${rank.id}",
                    error,
                )
                rollbackCreatedRanks(createdRanks)
                return false
            }
        }
        
        logger.info("Created default ranks for guild $guildId")
        return true
    }

    override fun moveRankPriority(rankId: UUID, direction: PriorityDirection, actorId: UUID): Boolean {
        val target = rankRepository.getById(rankId) ?: return false
        if (!hasPermission(actorId, target.guildId, RankPermission.MANAGE_RANKS)) {
            return false
        }
        // Owner is a structural rank; its priority must not be swapped, even by bypass.
        if (target.priority == 0) return false
        val actorPriority = if (hasBypass(actorId)) -1 else
            getPlayerRank(actorId, target.guildId)?.priority ?: return false
        if (actorPriority >= target.priority) return false
        val siblings = rankRepository.getByGuild(target.guildId).sortedBy { it.priority }
        val idx = siblings.indexOfFirst { it.id == target.id }
        val neighborIdx = when (direction) {
            PriorityDirection.UP -> idx - 1
            PriorityDirection.DOWN -> idx + 1
        }
        if (neighborIdx !in siblings.indices) return false
        val neighbor = siblings[neighborIdx]
        // Block swap when the adjacent rank is at or above the actor's priority — otherwise
        // an actor at priority 1 could shove a rank UP into their own slot.
        if (neighbor.priority == 0 || neighbor.priority <= actorPriority) return false
        val result = rankRepository.swapPriorities(target.id, neighbor.id)
        if (result) invalidateClaimPermissionCacheForGuild(target.guildId)
        return result
    }
}
