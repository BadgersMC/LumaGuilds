package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.GuildNotices
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.application.services.GuildBanService
import net.lumalyte.lg.application.services.InviteBlockService
import net.lumalyte.lg.domain.entities.GuildInvitation
import net.lumalyte.lg.infrastructure.services.apollo.GuildNotificationService
import java.time.Instant
import java.util.UUID

/**
 * Manages pending guild invitations with database persistence.
 * This is a static wrapper around the repository for backwards compatibility.
 */
object GuildInvitationManager {

    private lateinit var repository: GuildInvitationRepository

    private var inviteBlocks: InviteBlockService? = null
    // Resolved per notification, never cached across plugin reloads.
    private var notifications: () -> GuildNotificationService? = { null }

    // A runtime cannot be initialized without the persisted guild-ban policy (REQ-194).
    private lateinit var guildBans: GuildBanService

    /**
     * Initialize the manager with the repository and an optional integration provider.
     * The provider is evaluated only after an invitation has been persisted.
     */
    fun initialize(
        repo: GuildInvitationRepository,
        bans: GuildBanService,
        blocks: InviteBlockService? = null,
        notificationProvider: () -> GuildNotificationService? = { null }
    ) {
        repository = repo
        guildBans = bans
        inviteBlocks = blocks
        notifications = notificationProvider
    }

    enum class Result { SENT, UNAVAILABLE, SAVE_FAILED }

    fun addInvite(
        guildId: UUID,
        guildName: String,
        invitedPlayerId: UUID,
        inviterPlayerId: UUID,
        inviterName: String
    ): Boolean = sendInvite(guildId, guildName, invitedPlayerId, inviterPlayerId, inviterName) == Result.SENT

    fun sendInvite(
        guildId: UUID,
        guildName: String,
        invitedPlayerId: UUID,
        inviterPlayerId: UUID,
        inviterName: String
    ): Result {
        // Every guild invite passes here: refused, without saying why, when the invited player blocked the inviter or
        // a member of the guild (and when the blocks could not be loaded).
        if (inviteBlocks?.refusesGuildInvite(invitedPlayerId, guildId, inviterPlayerId) == true) return Result.UNAVAILABLE
        if (guildBans.isBanned(guildId, invitedPlayerId)) return Result.UNAVAILABLE

        val invitation = GuildInvitation(
            guildId = guildId,
            guildName = guildName,
            invitedPlayerId = invitedPlayerId,
            inviterPlayerId = inviterPlayerId,
            inviterName = inviterName
        )

        if (!repository.add(invitation)) return Result.SAVE_FAILED
        GuildNotices.send(guildId, "invites", "A guild invitation was sent.")

        try {
            val notificationService = notifications()
            notificationService?.notifyGuildInvite(invitedPlayerId, guildName, inviterName)
        } catch (_: Exception) {
            // Apollo is optional; durable invitation persistence already succeeded.
        }
        return Result.SENT
    }

    /**
     * Get all pending invites for a player
     */
    fun getInvites(playerId: UUID): List<Pair<UUID, String>> = snapshotInviteLookup(playerId)()

    /**
     * Capture the pending-invite and membership caches on their owning thread. Only the detached
     * IDs/names and this runtime's persisted ban policy cross to a suggestion worker.
     */
    internal fun snapshotInviteLookup(playerId: UUID): () -> List<Pair<UUID, String>> {
        val candidates = repository.getByPlayer(playerId)
            .filterNot { inviteBlocks?.refusesGuildInvite(playerId, it.guildId, it.inviterPlayerId) == true }
            .map { it.guildId to it.guildName }
        val policy = guildBans
        return { candidates.filterNot { (guildId, _) -> policy.isBanned(guildId, playerId) } }
    }

    /**
     * Get a specific invite by guild name for a player
     */
    fun getInviteByGuildName(playerId: UUID, guildName: String): Pair<UUID, String>? {
        return repository.getByPlayer(playerId)
            .firstOrNull { it.guildName.equals(guildName, ignoreCase = true) }
            ?.takeUnless { inviteBlocks?.refusesGuildInvite(playerId, it.guildId, it.inviterPlayerId) == true }
            ?.takeUnless { guildBans.isBanned(it.guildId, playerId) }
            ?.let { it.guildId to it.guildName }
    }

    /**
     * Remove a specific invite
     */
    fun removeInvite(playerId: UUID, guildId: UUID) {
        repository.remove(playerId, guildId)
    }

    /**
     * Remove all invites for a player
     */
    fun clearInvites(playerId: UUID) {
        repository.removeAllForPlayer(playerId)
    }

    /**
     * Check if player has a pending invite from a specific guild
     */
    fun hasInvite(playerId: UUID, guildId: UUID): Boolean {
        return getInvites(playerId).any { it.first == guildId }
    }

    /**
     * Get the number of pending invites for a player
     */
    fun getInviteCount(playerId: UUID): Int {
        return getInvites(playerId).size
    }

    /**
     * Clean up old invites (older than 24 hours)
     */
    fun cleanupOldInvites() {
        val oneDayAgo = Instant.now().minusSeconds(86400)
        repository.removeOlderThan(oneDayAgo.epochSecond)
    }
}
