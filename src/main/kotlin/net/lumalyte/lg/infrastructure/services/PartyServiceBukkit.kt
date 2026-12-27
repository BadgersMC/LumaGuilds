package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.PartyRepository
import net.lumalyte.lg.application.persistence.PartyRequestRepository
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.PartyService
import net.lumalyte.lg.domain.entities.*
import net.badgersmc.nexus.i18n.LangService
import org.bukkit.Bukkit
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.util.UUID

private const val MINIMUM_PARTY_GUILDS = 2

class PartyServiceBukkit(
    private val partyRepository: PartyRepository,
    private val partyRequestRepository: PartyRequestRepository,
    private val memberService: MemberService,
    private val guildService: net.lumalyte.lg.application.services.GuildService,
    private val lang: LangService
) : PartyService {
    
    private val logger = LoggerFactory.getLogger(PartyServiceBukkit::class.java)

    init {
        reconcileAppliedAcceptances()
    }

    private fun hasAppliedAcceptance(request: PartyRequest): Boolean {
        val destination = request.partyId?.let(partyRepository::getById) ?: return false
        return !destination.isPrivateParty() && destination.includesGuild(request.fromGuildId) &&
            destination.includesGuild(request.toGuildId)
    }

    /** A party update may have committed just before its request status write failed. */
    private fun reconcileAppliedAcceptances() {
        try {
            partyRequestRepository.getRequestsByStatus(PartyRequestStatus.PENDING).forEach { request ->
                if (hasAppliedAcceptance(request)) {
                    if (!partyRequestRepository.update(request.copy(status = PartyRequestStatus.ACCEPTED))) {
                        logger.warn("Could not reconcile applied party request ${request.id}")
                    }
                }
            }
        } catch (e: Exception) {
            logger.error("Could not reconcile applied party acceptances", e)
        }
    }

    override fun createParty(party: Party, suppressBroadcast: Boolean): Party? {
        try {
            // Validate party name (no spaces allowed - prevents command conflicts)
            if (party.name?.contains(" ") == true) {
                logger.warn("Cannot create party with spaces in name: ${party.name}")
                return null
            }

            // Validate that the party has at least 1 guild
            if (party.guildIds.isEmpty()) {
                logger.warn("Cannot create party with no guilds")
                return null
            }

            // REQ-207: parties are only for talking between guilds. A party only one guild
            // can ever join is refused; guild, ally and mod chat use RoseChat channels.
            if (party.isPrivateParty()) {
                logger.warn("Cannot create single-guild party ${party.name}")
                return null
            }

            // Validate that the leader has permission to manage parties for their guild
            val leaderGuildId = memberService.getPlayerGuilds(party.leaderId).firstOrNull()
            if (leaderGuildId == null || !canManageParties(party.leaderId, leaderGuildId)) {
                logger.warn("Player ${party.leaderId} does not have permission to create parties")
                return null
            }

            // A guild may only be in one multi-guild party at a time. Old single-guild
            // parties (Guild_Chat, ...) that were not ended yet don't count.
            for (guildId in party.guildIds) {
                val inMultiGuildParty = partyRepository.getActivePartiesByGuild(guildId)
                    .any { !it.isPrivateParty() }
                if (inMultiGuildParty) {
                    logger.warn("Guild $guildId is already in an active multi-guild party")
                    return null
                }
            }

            // Create the party
            return if (partyRepository.add(party)) {
                logger.info("Party ${party.id} created with ${party.guildIds.size} guilds by player ${party.leaderId}")

                // Broadcast party creation message (unless suppressed)
                if (!suppressBroadcast) {
                    val leaderPlayer = Bukkit.getServer().getPlayer(party.leaderId)
                    val leaderName = leaderPlayer?.name ?: "Unknown"

                    // Get guild names for the message
                    val guildNames = party.guildIds.mapNotNull { guildId ->
                        guildService.getGuild(guildId)?.name
                    }

                    if (guildNames.isNotEmpty()) {
                        val partyMessage = if (guildNames.size == 1) {
                            lang.msg("party.notification.created_single", "guild" to guildNames.first(), "leader" to leaderName)
                        } else {
                            lang.msg("party.notification.created_multiple", "guilds" to guildNames.joinToString(", "), "leader" to leaderName)
                        }

                        // Send to all online players using ChatUtils for emoji sanitization
                        net.lumalyte.lg.utils.ChatUtils.broadcastMessage(partyMessage)
                    }
                }

                party
            } else {
                logger.error("Failed to create party ${party.id}")
                null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error creating party", e)
            return null
        }
    }

    override fun sendPartyRequest(fromGuildId: UUID, toGuildId: UUID, requesterId: UUID, message: String?): PartyRequest? =
        sendPartyRequestInternal(fromGuildId, toGuildId, requesterId, message, null)

    private fun sendPartyRequestInternal(fromGuildId: UUID, toGuildId: UUID, requesterId: UUID, message: String?, partyId: UUID?): PartyRequest? {
        try {
            // Validate requester has permission
            if (!canManageParties(requesterId, fromGuildId)) {
                logger.warn("Player $requesterId does not have permission to send party requests for guild $fromGuildId")
                return null
            }
            
            // Check if request already exists
            val existingRequest = partyRequestRepository.findActiveRequestBetweenGuilds(fromGuildId, toGuildId)
            if (existingRequest != null) {
                logger.warn("Active party request already exists between guilds $fromGuildId and $toGuildId")
                return null
            }
            
            // Check if guilds are already in a party together
            val existingParty = partyRepository.findPartyByGuilds(setOf(fromGuildId, toGuildId))
            if (existingParty != null) {
                logger.warn("Guilds $fromGuildId and $toGuildId are already in a party together")
                return null
            }
            
            // Create party request
            val request = PartyRequest.create(fromGuildId, toGuildId, requesterId, message).copy(partyId = partyId)
            
            return if (partyRequestRepository.add(request)) {
                logger.info("Party request sent from guild $fromGuildId to guild $toGuildId by player $requesterId")

                val fromGuild = guildService.getGuild(fromGuildId)
                val toGuild = guildService.getGuild(toGuildId)
                if (fromGuild != null && toGuild != null) {
                    val inviteMessage = lang.msg(
                        "party.notification.invitation_broadcast",
                        "from_guild" to fromGuild.name,
                        "to_guild" to toGuild.name,
                    )

                    // Notify only the two guild rosters, once per online player.
                    val recipients = (memberService.getGuildMembers(fromGuildId) + memberService.getGuildMembers(toGuildId))
                        .mapTo(mutableSetOf()) { it.playerId }
                    recipients.forEach { playerId -> Bukkit.getPlayer(playerId)?.sendMessage(inviteMessage) }
                }

                request
            } else {
                logger.error("Failed to save party request")
                null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error sending party request", e)
            return null
        }
    }
    
    @Synchronized
    override fun acceptPartyRequest(requestId: UUID, acceptingGuildId: UUID, accepterId: UUID): Party? {
        try {
            // Validate accepter has permission
            if (!canManageParties(accepterId, acceptingGuildId)) {
                logger.warn("Player $accepterId does not have permission to accept party requests for guild $acceptingGuildId")
                return null
            }
            
            val request = partyRequestRepository.getById(requestId)
            if (request == null) {
                logger.warn("Party request $requestId not found")
                return null
            }
            
            // Validate request is for this guild and is valid
            if (request.toGuildId != acceptingGuildId) {
                logger.warn("Guild $acceptingGuildId cannot accept request $requestId (not addressed to them)")
                return null
            }
            
            if (!request.isValid()) {
                logger.warn("Party request $requestId is no longer valid")
                return null
            }
            
            // Check if there's an existing party involving the requesting guild
            val existingParties = partyRepository.getActivePartiesByGuild(request.fromGuildId)
            val existingParty = if (request.partyId != null) {
                val intended = partyRepository.getById(request.partyId)
                if (intended == null || !intended.isActive() || intended.isPrivateParty() || !intended.includesGuild(request.fromGuildId)) {
                    logger.warn("Party request $requestId no longer has its original active party")
                    return null
                }
                intended
            } else existingParties.firstOrNull { !it.isPrivateParty() }
            if (existingParty != null && !existingParty.includesGuild(acceptingGuildId) && existingParty.guildIds.size >= 10) return null
            if (existingParties.any { !it.isPrivateParty() && it.id != existingParty?.id }) return null
            if (partyRepository.getActivePartiesByGuild(acceptingGuildId).any {
                    !it.isPrivateParty() && it.id != existingParty?.id
                }) return null
            
            val party = if (existingParty != null) {
                // Add accepting guild to existing party
                val updatedGuildIds = existingParty.guildIds + acceptingGuildId
                existingParty.copy(guildIds = updatedGuildIds)
            } else {
                // Create new party
                Party(
                    id = UUID.randomUUID(),
                    guildIds = setOf(request.fromGuildId, acceptingGuildId),
                    leaderId = request.requesterId,
                    createdAt = Instant.now()
                )
            }
            
            // Persist membership before marking accepted; a retry repairs an interrupted status update.
            val success = if (existingParty != null) {
                partyRepository.update(party)
            } else {
                partyRepository.add(party)
            }
            
            return if (success && partyRequestRepository.update(request.copy(status = PartyRequestStatus.ACCEPTED))) {
                logger.info("Party request $requestId accepted by guild $acceptingGuildId")
                party
            } else {
                logger.error("Failed to save party")
                null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error accepting party request", e)
            return null
        }
    }
    
    @Synchronized
    override fun rejectPartyRequest(requestId: UUID, rejectingGuildId: UUID, rejecterId: UUID): Boolean {
        try {
            // Validate rejecter has permission
            if (!canManageParties(rejecterId, rejectingGuildId)) {
                logger.warn("Player $rejecterId does not have permission to reject party requests for guild $rejectingGuildId")
                return false
            }
            
            val request = partyRequestRepository.getById(requestId)
            if (request == null) {
                logger.warn("Party request $requestId not found")
                return false
            }
            
            // Validate request is for this guild
            if (request.toGuildId != rejectingGuildId) {
                logger.warn("Guild $rejectingGuildId cannot reject request $requestId (not addressed to them)")
                return false
            }

            if (!request.isValid() || hasAppliedAcceptance(request)) return false
            
            // Update request status
            val rejectedRequest = request.copy(status = PartyRequestStatus.REJECTED)
            val success = partyRequestRepository.update(rejectedRequest)
            
            if (success) {
                logger.info("Party request $requestId rejected by guild $rejectingGuildId")
            }
            
            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error rejecting party request", e)
            return false
        }
    }
    
    @Synchronized
    override fun cancelPartyRequest(requestId: UUID, cancellingGuildId: UUID, cancellerId: UUID): Boolean {
        try {
            // Validate canceller has permission
            if (!canManageParties(cancellerId, cancellingGuildId)) {
                logger.warn("Player $cancellerId does not have permission to cancel party requests for guild $cancellingGuildId")
                return false
            }
            
            val request = partyRequestRepository.getById(requestId)
            if (request == null) {
                logger.warn("Party request $requestId not found")
                return false
            }
            
            // Validate request is from this guild
            if (request.fromGuildId != cancellingGuildId) {
                logger.warn("Guild $cancellingGuildId cannot cancel request $requestId (not their request)")
                return false
            }

            if (!request.isValid() || hasAppliedAcceptance(request)) return false
            
            // Remove the request
            val success = partyRequestRepository.remove(requestId)
            
            if (success) {
                logger.info("Party request $requestId cancelled by guild $cancellingGuildId")
            }
            
            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error cancelling party request", e)
            return false
        }
    }
    
    override fun inviteToParty(partyId: UUID, inviterGuildId: UUID, targetGuildId: UUID, inviterId: UUID): PartyRequest? {
        try {
            // Validate inviter has permission
            if (!canManageParties(inviterId, inviterGuildId)) {
                logger.warn("Player $inviterId does not have permission to invite to parties for guild $inviterGuildId")
                return null
            }
            
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return null
            }
            if (party.isPrivateParty()) {
                logger.warn("Cannot invite another guild to a private party or internal channel")
                return null
            }
            
            // Validate inviter's guild is in the party
            if (!party.includesGuild(inviterGuildId)) {
                logger.warn("Guild $inviterGuildId is not part of party $partyId")
                return null
            }
            
            // Check if target guild is already in the party
            if (party.includesGuild(targetGuildId)) {
                logger.warn("Guild $targetGuildId is already part of party $partyId")
                return null
            }
            
            // Send party request
            return sendPartyRequestInternal(inviterGuildId, targetGuildId, inviterId, "Invitation to join party", partyId)
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error inviting guild to party", e)
            return null
        }
    }
    
    override fun leaveParty(partyId: UUID, guildId: UUID, actorId: UUID): Party? {
        try {
            // Validate actor has permission
            if (!canManageParties(actorId, guildId)) {
                logger.warn("Player $actorId does not have permission to leave parties for guild $guildId")
                return null
            }
            
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return null
            }
            
            // Validate guild is in the party
            if (!party.includesGuild(guildId)) {
                logger.warn("Guild $guildId is not part of party $partyId")
                return null
            }
            
            val remainingGuilds = party.guildIds - guildId
            
            return if (remainingGuilds.size < 2) {
                // Dissolve party if less than 2 guilds remain
                val dissolvedParty = party.copy(status = PartyStatus.DISSOLVED)
                partyRepository.update(dissolvedParty)
                logger.info("Party $partyId dissolved as guild $guildId left (insufficient guilds remaining)")
                null
            } else {
                // Update party with remaining guilds
                val updatedParty = party.copy(guildIds = remainingGuilds)
                val success = partyRepository.update(updatedParty)
                
                if (success) {
                    logger.info("Guild $guildId left party $partyId")
                    updatedParty
                } else {
                    logger.error("Failed to update party after guild left")
                    null
                }
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error leaving party", e)
            return null
        }
    }
    
    override fun dissolveParty(partyId: UUID, dissolverId: UUID): Boolean {
        try {
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return false
            }
            
            // Check if dissolver is the party leader or has permission in any participating guild
            var hasPermission = false
            if (party.leaderId == dissolverId) {
                hasPermission = true
            } else {
                // Check if player has party management permission in any participating guild
                for (guildId in party.guildIds) {
                    if (canManageParties(dissolverId, guildId)) {
                        hasPermission = true
                        break
                    }
                }
            }
            
            if (!hasPermission) {
                logger.warn("Player $dissolverId does not have permission to dissolve party $partyId")
                return false
            }
            
            // Dissolve party
            val dissolvedParty = party.copy(status = PartyStatus.DISSOLVED)
            val success = partyRepository.update(dissolvedParty)
            
            if (success) {
                logger.info("Party $partyId dissolved by player $dissolverId")
            }
            
            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error dissolving party", e)
            return false
        }
    }
    
    override fun removeGuildFromPartyAsSystem(partyId: UUID, guildId: UUID): Party? {
        return try {
            val party = fetchActivePartyWithGuild(partyId, guildId) ?: return null
            val remainingGuilds = party.guildIds - guildId
            if (remainingGuilds.size < MINIMUM_PARTY_GUILDS) {
                dissolvePartyAfterRemoval(party, guildId)
            } else {
                updatePartyAfterRemoval(party, remainingGuilds, guildId)
            }
        } catch (e: Exception) {
            logger.error("Error removing guild from party (system)", e)
            null
        }
    }

    private fun fetchActivePartyWithGuild(partyId: UUID, guildId: UUID): Party? {
        val party = partyRepository.getById(partyId)
        if (party == null || !party.isActive()) {
            logger.warn("Party $partyId not found or not active")
            return null
        }
        if (!party.includesGuild(guildId)) {
            logger.warn("Guild $guildId is not part of party $partyId")
            return null
        }
        return party
    }

    private fun dissolvePartyAfterRemoval(party: Party, removedGuildId: UUID): Party? {
        val dissolved = party.copy(status = PartyStatus.DISSOLVED)
        return if (partyRepository.update(dissolved)) {
            logger.info(
                "Party ${party.id} dissolved (system): guild $removedGuildId removed, " +
                    "insufficient guilds remaining",
            )
            null
        } else {
            logger.error("Failed to dissolve party ${party.id} after system guild removal")
            party
        }
    }

    private fun updatePartyAfterRemoval(
        party: Party,
        remainingGuilds: Set<UUID>,
        removedGuildId: UUID,
    ): Party? {
        val updatedParty = party.copy(guildIds = remainingGuilds)
        return if (partyRepository.update(updatedParty)) {
            logger.info("Guild $removedGuildId removed from party ${party.id} (system)")
            updatedParty
        } else {
            logger.error("Failed to update party ${party.id} after system guild removal")
            null
        }
    }

    override fun getParty(partyId: UUID): Party? = partyRepository.getById(partyId)

    override fun getActivePartiesForGuild(guildId: UUID): Set<Party> {
        return partyRepository.getActivePartiesByGuild(guildId)
    }
    
    override fun getActivePartyForPlayer(playerId: UUID): Party? {
        val guilds = memberService.getPlayerGuilds(playerId)
        
        for (guildId in guilds) {
            val parties = partyRepository.getActivePartiesByGuild(guildId)
            if (parties.isNotEmpty()) {
                return parties.first() // Return first active party found
            }
        }
        
        return null
    }
    
    override fun getPendingRequestsForGuild(guildId: UUID): Set<PartyRequest> {
        // REQ-220: the cleanup task marks expired requests later; never offer one meanwhile.
        return partyRequestRepository.getPendingRequestsForGuild(guildId).filterTo(mutableSetOf()) { it.isValid() }
    }
    
    override fun getPendingRequestsFromGuild(guildId: UUID): Set<PartyRequest> {
        // REQ-220: the cleanup task marks expired requests later; never offer one meanwhile.
        return partyRequestRepository.getPendingRequestsFromGuild(guildId).filterTo(mutableSetOf()) { it.isValid() }
    }
    
    override fun canManageParties(playerId: UUID, guildId: UUID): Boolean {
        return memberService.hasPermission(playerId, guildId, RankPermission.MANAGE_RELATIONS)
    }
    
    @Synchronized
    override fun processExpiredItems(): Int {
        var processedCount = 0
        
        try {
            reconcileAppliedAcceptances()
            // Process expired party requests
            val expiredRequests = partyRequestRepository.getExpiredRequests()
            for (request in expiredRequests) {
                if (hasAppliedAcceptance(request)) continue
                val expiredRequest = request.copy(status = PartyRequestStatus.EXPIRED)
                if (partyRequestRepository.update(expiredRequest)) {
                    processedCount++
                    logger.info("Party request ${request.id} marked as expired")
                }
            }
            
            // Process expired parties
            val expiredParties = partyRepository.getExpiredParties()
            for (party in expiredParties) {
                val expiredParty = party.copy(status = PartyStatus.EXPIRED)
                if (partyRepository.update(expiredParty)) {
                    processedCount++
                    logger.info("Party ${party.id} marked as expired")
                }
            }
            
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error processing expired party items", e)
        }
        
        return processedCount
    }
    
    override fun setPartyName(partyId: UUID, name: String?, actorId: UUID): Boolean {
        try {
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return false
            }
            
            // Check if actor has permission in any participating guild
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }
            
            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to name party $partyId")
                return false
            }
            
            val updatedParty = party.copy(name = name)
            val success = partyRepository.update(updatedParty)
            
            if (success) {
                logger.info("Party $partyId name set to '$name' by player $actorId")
            }
            
            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error setting party name", e)
            return false
        }
    }
    
    override fun setPartyExpiration(partyId: UUID, duration: Duration, actorId: UUID): Boolean {
        try {
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return false
            }
            
            // Check if actor has permission in any participating guild
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }
            
            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to set expiration for party $partyId")
                return false
            }
            
            val expiresAt = Instant.now().plus(duration)
            val updatedParty = party.copy(expiresAt = expiresAt)
            val success = partyRepository.update(updatedParty)
            
            if (success) {
                logger.info("Party $partyId expiration set to $expiresAt by player $actorId")
            }
            
            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error setting party expiration", e)
            return false
        }
    }
    
    override fun getOnlinePartyMembers(partyId: UUID): Set<UUID> {
        val party = partyRepository.getById(partyId)
        if (party == null || !party.isActive()) {
            return emptySet()
        }
        
        val onlineMembers = mutableSetOf<UUID>()
        
        for (guildId in party.guildIds) {
            val guildMembers = memberService.getGuildMembers(guildId)
            for (member in guildMembers) {
                val player = Bukkit.getPlayer(member.playerId)
                if (player != null && player.isOnline) {
                    onlineMembers.add(member.playerId)
                }
            }
        }
        
        return onlineMembers
    }

    override fun setPartyRoleRestrictions(partyId: UUID, restrictedRoles: Set<UUID>?, actorId: UUID): Boolean {
        try {
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                logger.warn("Party $partyId not found or not active")
                return false
            }

            // Check if actor has permission in any participating guild
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to set role restrictions for party $partyId")
                return false
            }

            val updatedParty = party.copy(restrictedRoles = restrictedRoles)
            val success = partyRepository.update(updatedParty)

            if (success) {
                logger.info("Party $partyId role restrictions set by player $actorId: ${restrictedRoles?.size ?: 0} roles")
            }

            return success
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error setting party role restrictions", e)
            return false
        }
    }

    override fun canPlayerJoinParty(partyId: UUID, playerId: UUID): Boolean {
        try {
            val party = partyRepository.getById(partyId)
            if (party == null || !party.isActive()) {
                return false
            }

            // Check if player is a member of any participating guild
            var playerGuildId: UUID? = null
            var playerRankId: UUID? = null

            for (guildId in party.guildIds) {
                val member = memberService.getMember(playerId, guildId)
                if (member != null) {
                    playerGuildId = guildId
                    playerRankId = member.rankId
                    break
                }
            }

            // If player is not in any participating guild, they can't join
            // This also guarantees playerRankId is not null
            if (playerGuildId == null || playerRankId == null) {
                return false
            }

            // Check role restrictions
            return party.canPlayerJoin(playerRankId)
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error checking if player can join party", e)
            return false
        }
    }

    override fun mutePlayer(partyId: UUID, targetPlayerId: UUID, actorId: UUID, duration: Duration?): Party? {
        try {
            // Get party from repository
            val party = partyRepository.getById(partyId)
            if (party == null) {
                logger.warn("Party $partyId not found")
                return null
            }

            // Verify actor has MANAGE_RELATIONS permission in at least one guild in the party
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to mute players in party $partyId")
                return null
            }

            // Verify target is not party leader
            if (targetPlayerId == party.leaderId) {
                logger.warn("Cannot mute party leader $targetPlayerId in party $partyId")
                return null
            }

            // Verify actor is not attempting to mute themselves
            if (actorId == targetPlayerId) {
                logger.warn("Player $actorId attempted to mute themselves in party $partyId")
                return null
            }

            // Calculate mute expiration
            val muteExpiration = duration?.let { Instant.now().plus(it) }

            // Create updated Party with new mutedPlayers map
            val updatedMutedPlayers = party.mutedPlayers.toMutableMap()
            updatedMutedPlayers[targetPlayerId] = muteExpiration
            val updatedParty = party.copy(mutedPlayers = updatedMutedPlayers)

            // Update repository
            val success = partyRepository.update(updatedParty)

            if (success) {
                // Log moderation action
                val durationType = if (muteExpiration == null) "permanent" else "until $muteExpiration"
                logger.info("Player $targetPlayerId muted in party $partyId by $actorId ($durationType)")
                return updatedParty
            } else {
                logger.error("Failed to update party $partyId with mute information")
                return null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error muting player $targetPlayerId in party $partyId", e)
            return null
        }
    }

    override fun unmutePlayer(partyId: UUID, targetPlayerId: UUID, actorId: UUID): Party? {
        try {
            // Get party from repository
            val party = partyRepository.getById(partyId)
            if (party == null) {
                logger.warn("Party $partyId not found")
                return null
            }

            // Verify actor has MANAGE_RELATIONS permission
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to unmute players in party $partyId")
                return null
            }

            // Create updated Party with target removed from mutedPlayers map
            val updatedMutedPlayers = party.mutedPlayers.toMutableMap()
            updatedMutedPlayers.remove(targetPlayerId)
            val updatedParty = party.copy(mutedPlayers = updatedMutedPlayers)

            // Update repository
            val success = partyRepository.update(updatedParty)

            if (success) {
                // Log unmute action
                logger.info("Player $targetPlayerId unmuted in party $partyId by $actorId")
                return updatedParty
            } else {
                logger.error("Failed to update party $partyId with unmute information")
                return null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error unmuting player $targetPlayerId in party $partyId", e)
            return null
        }
    }

    override fun banPlayer(partyId: UUID, targetPlayerId: UUID, actorId: UUID): Party? {
        try {
            // Get party from repository
            val party = partyRepository.getById(partyId)
            if (party == null) {
                logger.warn("Party $partyId not found")
                return null
            }

            // Verify actor has MANAGE_RELATIONS permission
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to ban players in party $partyId")
                return null
            }

            // Verify target is not party leader
            if (targetPlayerId == party.leaderId) {
                logger.warn("Cannot ban party leader $targetPlayerId in party $partyId")
                return null
            }

            // Verify actor is not attempting to ban themselves
            if (actorId == targetPlayerId) {
                logger.warn("Player $actorId attempted to ban themselves in party $partyId")
                return null
            }

            // Create updated Party with target added to bannedPlayers set
            val updatedBannedPlayers = party.bannedPlayers.toMutableSet()
            updatedBannedPlayers.add(targetPlayerId)

            // Remove from mutedPlayers if present (ban supersedes mute)
            val updatedMutedPlayers = party.mutedPlayers.toMutableMap()
            updatedMutedPlayers.remove(targetPlayerId)

            val updatedParty = party.copy(
                bannedPlayers = updatedBannedPlayers,
                mutedPlayers = updatedMutedPlayers
            )

            // Update repository
            val success = partyRepository.update(updatedParty)

            if (success) {
                // Log ban action
                logger.info("Player $targetPlayerId banned from party $partyId by $actorId")
                return updatedParty
            } else {
                logger.error("Failed to update party $partyId with ban information")
                return null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error banning player $targetPlayerId in party $partyId", e)
            return null
        }
    }

    override fun unbanPlayer(partyId: UUID, targetPlayerId: UUID, actorId: UUID): Party? {
        try {
            // Get party from repository
            val party = partyRepository.getById(partyId)
            if (party == null) {
                logger.warn("Party $partyId not found")
                return null
            }

            // Verify actor has MANAGE_RELATIONS permission
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to unban players in party $partyId")
                return null
            }

            // Create updated Party with target removed from bannedPlayers set
            val updatedBannedPlayers = party.bannedPlayers.toMutableSet()
            updatedBannedPlayers.remove(targetPlayerId)
            val updatedParty = party.copy(bannedPlayers = updatedBannedPlayers)

            // Update repository
            val success = partyRepository.update(updatedParty)

            if (success) {
                // Log unban action
                logger.info("Player $targetPlayerId unbanned from party $partyId by $actorId")
                return updatedParty
            } else {
                logger.error("Failed to update party $partyId with unban information")
                return null
            }
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error unbanning player $targetPlayerId in party $partyId", e)
            return null
        }
    }

    override fun kickPlayer(partyId: UUID, targetPlayerId: UUID, actorId: UUID): Party? {
        try {
            // Get party from repository
            val party = partyRepository.getById(partyId)
            if (party == null) {
                logger.warn("Party $partyId not found")
                return null
            }

            // Verify actor has MANAGE_RELATIONS permission
            var hasPermission = false
            for (guildId in party.guildIds) {
                if (canManageParties(actorId, guildId)) {
                    hasPermission = true
                    break
                }
            }

            if (!hasPermission) {
                logger.warn("Player $actorId does not have permission to kick players in party $partyId")
                return null
            }

            // Verify target is not party leader
            if (targetPlayerId == party.leaderId) {
                logger.warn("Cannot kick party leader $targetPlayerId from party $partyId")
                return null
            }

            // Verify actor is not attempting to kick themselves
            if (actorId == targetPlayerId) {
                logger.warn("Player $actorId attempted to kick themselves from party $partyId")
                return null
            }

            // Check if party is single-guild (private party)
            val isPrivateParty = party.isPrivateParty()

            // For both single-guild and multi-guild parties: ban player to prevent re-access
            val result = banPlayer(partyId, targetPlayerId, actorId)

            if (result != null) {
                // Log kick action
                val partyType = if (isPrivateParty) "single-guild channel" else "multi-guild party"
                logger.info("Player $targetPlayerId kicked from $partyType $partyId by $actorId")

                // Notify target player they were kicked
                val targetPlayer = Bukkit.getPlayer(targetPlayerId)
                if (targetPlayer != null && targetPlayer.isOnline) {
                    val partyName = party.name ?: lang.raw("party.notification.unnamed")
                    targetPlayer.sendMessage(lang.msg("party.notification.kicked", "party" to partyName))
                }
            }

            return result
        } catch (e: Exception) {
            // In-memory operation - catching runtime exceptions from state validation
            logger.error("Error kicking player $targetPlayerId from party $partyId", e)
            return null
        }
    }

    override fun getAllPartiesForGuild(guildId: UUID): Set<Party> {
        return partyRepository.getAllPartiesForGuild(guildId)
    }
}
