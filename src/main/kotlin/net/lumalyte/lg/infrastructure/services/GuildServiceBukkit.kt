package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.persistence.RelationRepository
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.GuildHomeActivationService
import net.lumalyte.lg.application.persistence.GuildHomeAccessRepository
import net.lumalyte.lg.application.persistence.GuildHomeAccessState
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.GuildHomes
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.api.events.GuildBannerSetEvent
import net.lumalyte.lg.api.events.GuildBannerChangedEvent
import net.lumalyte.lg.api.events.GuildCreatedEvent
import net.lumalyte.lg.api.events.GuildDisbandedEvent
import net.lumalyte.lg.api.events.GuildRenamedEvent
import net.lumalyte.lg.api.events.GuildHomeSetEvent
import net.lumalyte.lg.api.events.GuildTrackingChangedEvent
import net.lumalyte.lg.utils.serializeToString
import net.lumalyte.lg.utils.GuildDescriptionContent
import net.lumalyte.lg.utils.GuildNameFilter
import org.bukkit.Bukkit
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID

/** Preserve existing over-cap legacy homes while refusing new names until earned capacity catches up. */
internal fun maySetGuildHome(existingCount: Int, earnedCapacity: Int, replacingExisting: Boolean): Boolean =
    replacingExisting || existingCount < earnedCapacity

class GuildServiceBukkit(
    private val guildRepository: GuildRepository,
    private val rankRepository: RankRepository,
    private val memberRepository: MemberRepository,
    private val rankService: net.lumalyte.lg.application.services.RankService,
    private val memberService: net.lumalyte.lg.application.services.MemberService,
    private val nexoEmojiService: NexoEmojiService,
    private val vaultService: net.lumalyte.lg.application.services.GuildVaultService,
    private val hologramService: net.lumalyte.lg.infrastructure.services.VaultHologramService,
    private val relationRepository: RelationRepository,
    private val historyRepository: MembershipHistoryRepository,
    private val adminOverrideService: net.lumalyte.lg.application.services.AdminOverrideService,
    private val homeActivationService: GuildHomeActivationService,
    // Null (tests, partial wiring) fails closed: holiday themes stay locked.
    private val themeAccess: net.lumalyte.lg.application.services.GuildCosmeticUnlockService? = null,
    // REQ-180/REQ-182. Null (tests, partial wiring): one allied home, no host rules.
    private val allyHomeAccess: net.lumalyte.lg.application.persistence.AllyHomeAccessRepository? = null,
    private val prestigePerks: net.lumalyte.lg.application.services.GuildPrestigePerks? = null,
    // Whether a guild owns Allied Waypoints. Null: ask the progression service.
    private val allyHomesUnlocked: ((UUID) -> Boolean)? = null,
    // REQ-194: a disbanded guild's bans are dropped.
    private val guildBans: net.lumalyte.lg.application.persistence.GuildBanRepository? = null,
    // Mandatory at runtime: missing v51 wiring must never silently bypass a locked home.
    private val homeAccess: GuildHomeAccessRepository,
    // Providers are evaluated only when needed: Bannerman and progression
    // ultimately depend on GuildService, so eager injection would form a cycle.
    private val configServiceProvider: () -> ConfigService = { error("ConfigService provider not registered") },
    private val rewardServiceProvider: () -> net.lumalyte.lg.application.services.GuildRewardService =
        { error("GuildRewardService provider not registered") },
    private val progressionServiceProvider: () -> net.lumalyte.lg.application.services.ProgressionService =
        { error("ProgressionService provider not registered") },
    private val onSecondVaultDisband: (UUID) -> Unit = {},
    private val onHallDisband: (UUID) -> Unit = {},
    private val onBannermanBannerChanged: (UUID) -> Unit =
        { error("Bannerman banner callback not registered") },
) : GuildService {
    private fun hasAlliedWaypoints(guildId: UUID): Boolean = runCatching {
        allyHomesUnlocked?.invoke(guildId)
            ?: progressionServiceProvider().hasPerkUnlocked(guildId, net.lumalyte.lg.domain.values.PerkType.ALLY_HOME_ACCESS)
    }.getOrDefault(false)


    private val logger = LoggerFactory.getLogger(GuildServiceBukkit::class.java)
    private val configService get() = configServiceProvider()
    private val rewardService get() = rewardServiceProvider()


    private fun isGuildNameValid(name: String): Boolean {
        if (name.isBlank() || name.length > 32) return false
        if (!GuildNameFilter.hasAllowedCharacters(name)) return false
        val filterConfig = configService.loadConfig().guild.nameFilter
        if (GuildNameFilter.checkName(name, filterConfig) != null) return false
        return true
    }

    override fun createGuild(name: String, ownerId: UUID, banner: String?): Guild? {
        // Validate guild name
        if (!isGuildNameValid(name)) {
            logger.warn("Invalid guild name: $name")
            return null
        }
        
        // Check if name is already taken
        if (guildRepository.isNameTaken(name)) {
            logger.warn("Guild name already taken: $name")
            return null
        }
        
        // Create guild
        val guildId = UUID.randomUUID()
        val guild = Guild(
            id = guildId,
            name = name,
            banner = banner,
            homes = GuildHomes.EMPTY,
            level = 1,
            bankBalance = 0,
            mode = GuildMode.HOSTILE,
            modeChangedAt = null,
            createdAt = Instant.now()
        )
        
        val bypassCooldown = Bukkit.getPlayer(ownerId)?.hasPermission("lumaguilds.guild.creationcooldown.bypass") == true
        val admitted = if (bypassCooldown) guildRepository.addCreatedBypassingCooldown(guild, ownerId)
            else guildRepository.addCreated(guild, ownerId)
        if (admitted) {
            try {
                check(rankService.createDefaultRanks(guildId, ownerId)) {
                    "Failed to create default ranks for guild $guildId"
                }
                val highestRank = rankRepository.getHighestRank(guildId)
                checkNotNull(highestRank) { "New guild $guildId has no owner rank" }
                check(highestRank.priority == 0 && highestRank.guildId == guildId) {
                    "Invalid owner rank for new guild $guildId"
                }
                checkNotNull(memberService.addMember(ownerId, guildId, highestRank.id)) {
                    "Could not establish owner membership for new guild $guildId"
                }

                // Fire event to create default guild channels (decoupled)
                Bukkit.getPluginManager().callEvent(GuildCreatedEvent(guild, ownerId))

                logger.info("Created guild: $name with owner: $ownerId")
                return guild
            } catch (error: Exception) {
                logger.error("Guild creation setup failed for guild $guildId, owner $ownerId", error)
                // A member write may have succeeded before a later observer/history failure.
                // Never refund or delete that uncertain, established membership automatically.
                if (memberRepository.getByPlayerAndGuild(ownerId, guildId) != null) throw error
                if (!guildRepository.remove(guildId)) throw error
                rankRepository.removeByGuild(guildId)
                return null
            }
        }

        logger.error("Failed to create guild: $name")
        return null
    }

    override fun disbandGuild(guildId: UUID, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // System UUID for admin/console operations
        val systemUuid = UUID.fromString("00000000-0000-0000-0000-000000000000")

        // Check if actor has permission to disband guild (bypass for system/admin operations)
        if (actorId != systemUuid && !hasPermission(actorId, guildId, RankPermission.MANAGE_RANKS)) {
            logger.warn("Player $actorId attempted to disband guild $guildId without permission")
            return false
        }

        val deletionPolicy = configService.loadConfig().guild.creationCooldown

        // Capture member IDs and active ally/enemy relations before removal so the
        // disbandment event survives FK cascades/cache eviction with complete notification context.
        val memberIds = memberService.getGuildMembers(guildId).map { it.playerId }.toSet()
        val relatedGuilds = runCatching {
            relationRepository.getByGuild(guildId)
                .asSequence()
                .filter { relation ->
                    relation.isActive() &&
                        (relation.type == net.lumalyte.lg.domain.entities.RelationType.ALLY ||
                            relation.type == net.lumalyte.lg.domain.entities.RelationType.ENEMY)
                }
                .associate { relation ->
                    relation.getOtherGuild(guildId) to relation.type
                }
        }.onFailure {
            logger.warn("Failed to capture relation snapshot before disbanding guild $guildId", it)
        }.getOrDefault(emptyMap())
        val vaultLocation = vaultService.getVaultLocation(guild)
        val vaultCleanup = try {
            if (vaultLocation != null) vaultService.prepareDisband(guild) else null
        } catch (error: Exception) {
            logger.warn("Failed to prepare vault cleanup for guild $guildId", error)
            return false
        }

        // Remove guild
        val result = guildRepository.removeWithCreationCooldown(guildId,
            deletionPolicy, Instant.now())
        if (result) {
            memberRepository.evictGuild(guildId)
            rankRepository.evictGuild(guildId)
            relationRepository.evictGuild(guildId)
            runCatching { allyHomeAccess?.deleteGuild(guildId) } // REQ-180/182: best effort; rules are inert once the guild is gone
            runCatching { guildBans?.removeGuild(guildId) } // REQ-194: best effort; bans of a gone guild block nothing
            // Clean up vault chest and hologram if exists
            if (vaultLocation != null && vaultCleanup != null) {
                // Remove hologram first
                hologramService.removeHologram(vaultLocation)
                logger.info("Removed vault hologram for disbanded guild ${guild.name}")

                // Remove vault chest and data (with items dropped)
                when (val removeResult = vaultCleanup()) {
                    is net.lumalyte.lg.application.services.VaultResult.Success -> {
                        logger.info("Removed vault chest for disbanded guild ${guild.name}")
                    }
                    is net.lumalyte.lg.application.services.VaultResult.Failure -> {
                        logger.warn("Failed to remove vault chest during disbandment: ${removeResult.message}")
                    }
                }
            }

            // REQ-246: the second vault's items drop at its chest and its records go, like the main vault.
            runCatching {
                onSecondVaultDisband(guildId)
            }.onFailure { logger.warn("Failed to clear the second vault of guild $guildId", it) }
            // REQ-260: a disbanded guild's Hall themes and display go with it.
            runCatching {
                onHallDisband(guildId)
            }

            logger.info("Guild $guildId disbanded by $actorId")
            val disbandedEvent = GuildDisbandedEvent(guild, memberIds, actorId)
            disbandedEvent.attachRelatedGuilds(relatedGuilds)
            Bukkit.getPluginManager().callEvent(disbandedEvent)
        }
        return result
    }
    
    override fun renameGuild(guildId: UUID, newName: String, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check if actor has permission to rename the guild (bypassed for admin override)
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            logger.warn("Player $actorId attempted to rename guild $guildId without MANAGE_GUILD_SETTINGS permission")
            return false
        }

        // Validate new name
        if (!isGuildNameValid(newName)) {
            logger.warn("Invalid guild name: $newName")
            return false
        }

        // Check if new name is already taken (skip if renaming to the same name, case-insensitive)
        if (!guild.name.equals(newName, ignoreCase = true) && guildRepository.isNameTaken(newName)) {
            logger.warn("Guild name already taken: $newName")
            return false
        }

        val updatedGuild = guild.copy(name = newName)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId renamed to '$newName' by $actorId")
            Bukkit.getPluginManager().callEvent(GuildRenamedEvent(guildId, guild.name, newName))
        }
        return result
    }
    
    override fun setBanner(guildId: UUID, banner: org.bukkit.inventory.ItemStack?, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check if actor has permission to set banner
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_BANNER)) {
            logger.warn("Player $actorId attempted to set banner for guild $guildId without permission")
            return false
        }

        // Serialize the ItemStack to string for database storage
        val bannerData = banner?.serializeToString()
        val updatedGuild = guild.copy(banner = bannerData)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            val bannerText = if (banner != null) "${banner.type.name} with patterns" else "cleared (default white banner)"
            logger.info("Guild $guildId banner set to '$bannerText' by $actorId")
            Bukkit.getPluginManager().callEvent(GuildBannerSetEvent(guildId, actorId))
            Bukkit.getPluginManager().callEvent(GuildBannerChangedEvent(guildId, banner != null))

        }
        return result
    }

    override fun setEmoji(guildId: UUID, emoji: String?, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false
        
        // Check if actor has permission to set emoji
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_EMOJI)) {
            logger.warn("Player $actorId attempted to set emoji for guild $guildId without permission")
            return false
        }
        
        // If emoji is provided, validate format and permissions
        emoji?.let { emojiValue ->
            // Validate emoji format
            if (!nexoEmojiService.isValidEmojiFormat(emojiValue)) {
                logger.warn("Invalid emoji format: $emojiValue")
                return false
            }
            if (!nexoEmojiService.doesEmojiExist(emojiValue)) {
                logger.warn("Unknown or non-emoji glyph: $emojiValue")
                return false
            }
            
            // Check if player has specific emoji permission
            val player = Bukkit.getPlayer(actorId)
            if (player == null) {
                logger.warn("Player $actorId not found online")
                return false
            }
            
            if (!nexoEmojiService.hasGuildEmojiPermission(player, emojiValue, guildId)) {
                logger.warn("Player ${player.name} does not have permission to use emoji: $emojiValue")
                return false
            }
        }
        
        val updatedGuild = guild.copy(emoji = emoji)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId emoji set to '$emoji' by $actorId")
        }
        return result
    }
    
    override fun getEmoji(guildId: UUID): String? {
        return guildRepository.getById(guildId)?.emoji
    }

    override fun setTag(guildId: UUID, tag: String?, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check if actor has permission to set tag
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_EMOJI)) { // Reuse emoji permission for tags
            logger.warn("Player $actorId attempted to set tag for guild $guildId without permission")
            return false
        }

        // If tag is provided, validate MiniMessage format
        tag?.let { tagValue ->
            // Reject interactive MiniMessage event tags (click/hover/insertion) — defense in depth
            net.lumalyte.lg.utils.GuildTagValidator.validationFailure(tagValue, configService.loadConfig().guild.nameFilter)?.let { failure ->
                logger.warn("Rejected guild tag for guild $guildId: $failure")
                return false
            }
            // Validate tag format using MiniMessage
            try {
                // We'll add MiniMessage validation in the next step
                // For now, just do basic length validation
                val visibleChars = countVisibleCharacters(tagValue)
                if (visibleChars > 32) {
                    logger.warn("Tag too long: $visibleChars visible characters (max 32)")
                    return false
                }
            } catch (e: Exception) {
            // Non-critical operation - catching all exceptions to prevent service failure
                // Tag validation - catching parsing/format errors
                logger.warn("Invalid tag format: $tagValue - ${e.message}")
                return false
            }
        }

        val updatedGuild = guild.copy(tag = tag)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId tag set to '$tag' by $actorId")
        }
        return result
    }

    override fun getTag(guildId: UUID): String? {
        return guildRepository.getById(guildId)?.tag
    }

    override fun setDescription(guildId: UUID, description: String?, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check if actor has permission to set description
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_DESCRIPTION)) {
            logger.warn("Player $actorId attempted to set description for guild $guildId without permission")
            return false
        }

        GuildDescriptionContent.validationFailure(description)?.let { failure ->
            logger.warn("Rejected guild description for guild $guildId: $failure")
            return false
        }

        val updatedGuild = guild.copy(description = description)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId description set by $actorId")
        }
        return result
    }

    override fun getDescription(guildId: UUID): String? {
        return guildRepository.getById(guildId)?.description
    }
    
    @Synchronized
    override fun renameHome(guildId: UUID, oldName: String, newName: String, actorId: UUID): Boolean {
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) return false
        val guild = guildRepository.getById(guildId) ?: return false
        if (!guild.homes.canRename(oldName, newName) || isHomeLocked(guildId, oldName)) return false
        return guildRepository.renameHome(guildId, oldName, newName)
    }

    @Synchronized
    override fun setHome(guildId: UUID, homeName: String, home: GuildHome, actorId: UUID): Boolean {
        try {
            val guild = guildRepository.getById(guildId) ?: return false

            // Guild home management is distinct from member management.
            if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
                logger.warn("Player $actorId attempted to set home for guild $guildId without permission")
                return false
            }

            // Existing legacy locations remain untouched until an exact-name, audited
            // reconciliation. A new empty guild can safely initialize a READY ledger.
            val alreadySaved = guild.homes.homes.containsKey(homeName)
            if (!alreadySaved && guild.homes.size == 0) homeAccess.prepareEmptyGuild(guildId)
            if (alreadySaved && isHomeLocked(guildId, homeName)) return false
            val availableSlots = getAvailableHomeSlots(guildId)
            val currentHomes = guild.homes.size
            val managed = homeAccess.isManaged(guildId) == true
            val allowedCapacity = if (alreadySaved) true else if (managed) {
                currentHomes < 16 && homeAccess.canGrantNewHome(guildId, availableSlots) == true
            } else maySetGuildHome(currentHomes, availableSlots, replacingExisting = false)
            if (!allowedCapacity) {
                logger.warn("Player $actorId attempted to set home for guild $guildId but no eligible free slot remains")
                return false
            }

            // Home locations are independent of claims, including Nether/End and unclaimed land.
            val existing = guild.homes.getHome(homeName)
            val effectiveAllowed = if (existing != null) {
                existing.allowedRankIds
            } else {
                val ownerRank = rankRepository.getHighestRank(guildId)
                if (ownerRank != null) setOf(ownerRank.id) else emptySet()
            }
            val effectiveHome = home.copy(allowedRankIds = effectiveAllowed)
            val updatedHomes = guild.homes.withHome(homeName, effectiveHome)
            val result = guildRepository.updateHomes(guild.id, guild.homes, updatedHomes)
            if (!result) return false
            if (!alreadySaved && managed && homeAccess.grantNewHome(guildId, homeName, availableSlots) != true) {
                // Do not discard the saved coordinates if a second DB write fails.
                // The location remains inaccessible until an audited repair; the
                // activation/payment callback receives FALSE and compensates.
                logger.error("Guild $guildId saved '$homeName' but could not issue its free access grant")
                return false
            }
            logger.info("Guild $guildId home '$homeName' set to ${home.position} in world ${home.worldId} by $actorId")
            Bukkit.getPluginManager().callEvent(GuildHomeSetEvent(guildId, actorId))
            return true
        } catch (e: Exception) {
            // Non-critical operation - catching all exceptions to prevent service failure
            logger.error("Error setting home for guild $guildId", e)
            return false
        }
    }
    
    override fun getHome(guildId: UUID): GuildHome? {
        return guildRepository.getById(guildId)?.homes?.defaultHome
    }

    override fun getHome(guildId: UUID, homeName: String): GuildHome? {
        return guildRepository.getById(guildId)?.homes?.getHome(homeName)
    }

    override fun getHomes(guildId: UUID): GuildHomes {
        return guildRepository.getById(guildId)?.homes ?: GuildHomes.EMPTY
    }

    override fun getHomeAccessState(guildId: UUID, homeName: String): GuildHomeAccessState =
        homeAccess.state(guildId, homeName)

    override fun canCreateNewHome(guildId: UUID): Boolean {
        val saved = guildRepository.getById(guildId)?.homes ?: return false
        if (saved.size >= 16) return false
        if (saved.size == 0) homeAccess.prepareEmptyGuild(guildId)
        return if (homeAccess.isManaged(guildId) == true) {
            homeAccess.canGrantNewHome(guildId, getAvailableHomeSlots(guildId))
        } else saved.size < getAvailableHomeSlots(guildId)
    }

    @Synchronized
    override fun restoreLockedOutpost(guildId: UUID, homeName: String, actorId: UUID): Boolean {
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) return false
        if (guildRepository.getById(guildId)?.homes?.getHome(homeName) == null) return false
        if (getHomeAccessState(guildId, homeName) != GuildHomeAccessState.LOCKED_PREMATURE) return false
        val restored = homeAccess.assignAnyPaidOutpost(guildId, homeName) == true
        if (restored) Bukkit.getPluginManager().callEvent(GuildHomeSetEvent(guildId, actorId))
        return restored
    }

    override fun getAvailableHomeSlots(guildId: UUID): Int {
        return try {
            val guild = guildRepository.getById(guildId) ?: return 0
            if (configService.loadConfig().chapterTwoRewardsEnabled) {
                when (val state = rewardService.read(guildId)) {
                    is net.lumalyte.lg.domain.rewards.GuildRewardRead.Available -> state.entitlements.homeCapacity
                    net.lumalyte.lg.domain.rewards.GuildRewardRead.Disabled -> legacyHomeSlots(guild.level)
                    net.lumalyte.lg.domain.rewards.GuildRewardRead.Unavailable -> 0
                }
            } else {
                legacyHomeSlots(guild.level)
            }
        } catch (e: Exception) {
            logger.error("Error calculating available home slots for guild $guildId", e)
            0
        }
    }

    private fun legacyHomeSlots(level: Int): Int {
        val additionalSlots = when {
            level >= 30 -> 5
            level >= 20 -> 3
            level >= 15 -> 2
            level >= 7 -> 1
            else -> 0
        }
        return 1 + additionalSlots
    }

    @Synchronized
    override fun removeHome(guildId: UUID, homeName: String, actorId: UUID): Boolean {
        try {
            val guild = guildRepository.getById(guildId) ?: return false

            // Guild home removal requires MANAGE_HOME, not member management.
            if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
                logger.warn("Player $actorId attempted to remove home for guild $guildId without permission")
                return false
            }

            // Check if the specific home exists
            if (!guild.homes.homes.containsKey(homeName)) {
                logger.warn("Player $actorId attempted to remove home '$homeName' for guild $guildId but it doesn't exist")
                return false
            }

            val updatedHomes = guild.homes.withoutHome(homeName)
            val result = guildRepository.updateHomes(guild.id, guild.homes, updatedHomes)
            if (result) {
                homeActivationService.removeActivation(guildId, homeName)
                if (homeAccess.isManaged(guildId) == true && homeAccess.removeGrant(guildId, homeName).not()) {
                    logger.error("Guild $guildId removed '$homeName' but its access grant needs audit")
                    return false
                }
                logger.info("Guild $guildId home '$homeName' removed by $actorId")
            }
            return result
        } catch (e: Exception) {
            // Non-critical operation - catching all exceptions to prevent service failure
            logger.error("Error removing home for guild $guildId", e)
            return false
        }
    }

    @Synchronized
    override fun removeHome(guildId: UUID, actorId: UUID): Boolean {
        try {
            val guild = guildRepository.getById(guildId) ?: return false

            // Guild home removal requires MANAGE_HOME, not member management.
            if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
                logger.warn("Player $actorId attempted to remove home for guild $guildId without permission")
                return false
            }

            // Check if any homes exist
            if (!guild.homes.hasHomes()) {
                logger.warn("Player $actorId attempted to remove homes for guild $guildId but no homes were set")
                return false
            }

            val result = guildRepository.updateHomes(guild.id, guild.homes, GuildHomes.EMPTY)
            if (result) {
                homeActivationService.removeAllActivations(guildId)
                if (homeAccess.isManaged(guildId) == true && homeAccess.removeAllGrants(guildId).not()) {
                    logger.error("Guild $guildId cleared homes but access grants need audit")
                    return false
                }
                logger.info("Guild $guildId all homes removed by $actorId")
            }
            return result
        } catch (e: Exception) {
            // Non-critical operation - catching all exceptions to prevent service failure
            logger.error("Error removing all homes for guild $guildId", e)
            return false
        }
    }
    
    override fun getAllyHomes(guildId: UUID): Map<String, GuildHome> {
        try {
            val guild = guildRepository.getById(guildId) ?: return emptyMap()

            // Check if requesting guild has the perk
            if (!hasAlliedWaypoints(guildId)) return emptyMap()

            // Get active ally relations
            val allyRelations = relationRepository.getByGuildAndType(
                guildId, net.lumalyte.lg.domain.entities.RelationType.ALLY
            ).filter { it.isActive() }

            val result = mutableMapOf<String, GuildHome>()
            for (relation in allyRelations) {
                val allyGuildId = relation.getOtherGuild(guildId)

                // Ally must also have the perk unlocked (mutual requirement)
                if (!hasAlliedWaypoints(allyGuildId)) continue

                val allyGuild = guildRepository.getById(allyGuildId) ?: continue
                val allyHome = allyGuild.allyHome ?: continue
                result[allyGuild.name] = allyHome
            }
            return result
        } catch (e: Exception) {
            logger.error("Error getting ally homes for guild $guildId", e)
            return emptyMap()
        }
    }

    override fun setAllyHome(guildId: UUID, home: GuildHome, actorId: UUID, slot: Int): Boolean {
        try {
            val guild = guildRepository.getById(guildId) ?: return false
            if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
                logger.warn("Player $actorId attempted to set ally home for guild $guildId without permission")
                return false
            }
            if (!hasAlliedWaypoints(guildId)) return false
            if (slot != 1) {
                if (slot != 2 || allyHomeSlots(guildId) < 2) return false
                return allyHomeAccess?.setSecondHome(guildId, home) ?: false
            }
            val updatedGuild = guild.copy(allyHome = home)
            val result = guildRepository.update(updatedGuild)
            if (result) {
                logger.info("Guild $guildId ally home set by $actorId")
            }
            return result
        } catch (e: Exception) {
            logger.error("Error setting ally home for guild $guildId", e)
            return false
        }
    }

    override fun removeAllyHome(guildId: UUID, actorId: UUID, slot: Int): Boolean {
        try {
            val guild = guildRepository.getById(guildId) ?: return false
            if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
                logger.warn("Player $actorId attempted to remove ally home for guild $guildId without permission")
                return false
            }
            if (slot != 1) {
                // Removing is allowed even after losing the perk, so nothing lingers.
                if (slot != 2 || allyHomeAccess?.secondHome(guildId) == null) return false
                return allyHomeAccess.setSecondHome(guildId, null)
            }
            if (guild.allyHome == null) return false
            val updatedGuild = guild.copy(allyHome = null)
            val result = guildRepository.update(updatedGuild)
            if (result) {
                logger.info("Guild $guildId ally home removed by $actorId")
            }
            return result
        } catch (e: Exception) {
            logger.error("Error removing ally home for guild $guildId", e)
            return false
        }
    }

    override fun getAllyHome(guildId: UUID, slot: Int): GuildHome? = when (slot) {
        1 -> guildRepository.getById(guildId)?.allyHome
        2 -> if (allyHomeSlots(guildId) >= 2) allyHomeAccess?.secondHome(guildId) else null
        else -> null
    }

    override fun allyHomeSlots(guildId: UUID): Int =
        if (allyHomeAccess == null) 1 else runCatching { prestigePerks?.allyHomeSlots(guildId) }.getOrNull() ?: 1

    // Each slot is listed on its own, so an ally with only a second allied home still shows.
    override fun getAllyHomeEntries(guildId: UUID): List<net.lumalyte.lg.application.services.AllyHomeEntry> = try {
        if (guildRepository.getById(guildId) == null || !hasAlliedWaypoints(guildId)) {
            emptyList()
        } else {
            relationRepository.getByGuildAndType(guildId, net.lumalyte.lg.domain.entities.RelationType.ALLY)
                .filter { it.isActive() }
                .mapNotNull { guildRepository.getById(it.getOtherGuild(guildId)) }
                .filter { hasAlliedWaypoints(it.id) }
                .distinctBy { it.id }
                .sortedBy { it.name.lowercase() }
                .flatMap { ally ->
                    (1..2).mapNotNull { slot ->
                        getAllyHome(ally.id, slot)
                            ?.let { net.lumalyte.lg.application.services.AllyHomeEntry(ally.id, ally.name, slot, it) }
                    }
                }
        }
    } catch (e: Exception) {
        logger.error("Error listing ally homes for guild $guildId", e)
        emptyList()
    }

    override fun allyHomeAccess(hostGuildId: UUID): net.lumalyte.lg.domain.values.AllyHomeAccess =
        allyHomeAccess?.access(hostGuildId) ?: net.lumalyte.lg.domain.values.AllyHomeAccess()

    override fun setAllyHomeVisitorRanks(hostGuildId: UUID, visitorGuildId: UUID, rankIds: Set<UUID>?, actorId: UUID): Boolean {
        if (!hasPermission(actorId, hostGuildId, RankPermission.MANAGE_HOME)) return false
        return allyHomeAccess?.setVisitorRanks(hostGuildId, visitorGuildId, rankIds) ?: false
    }

    override fun allyHomeOutboundRanks(guildId: UUID): Map<UUID, Set<UUID>> =
        allyHomeAccess?.outboundRanks(guildId) ?: emptyMap()

    override fun setAllyHomeOutboundRanks(guildId: UUID, allyGuildId: UUID, rankIds: Set<UUID>?, actorId: UUID): Boolean {
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) return false
        return allyHomeAccess?.setOutboundRanks(guildId, allyGuildId, rankIds) ?: false
    }

    override fun setAllyHomeBlocked(hostGuildId: UUID, playerId: UUID, blocked: Boolean, actorId: UUID): Boolean {
        if (!hasPermission(actorId, hostGuildId, RankPermission.MANAGE_HOME)) return false
        return allyHomeAccess?.setBlocked(hostGuildId, playerId, blocked) ?: false
    }

    override fun setMode(guildId: UUID, mode: GuildMode, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false
        
        // Check if actor has permission to change mode
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_MODE)) {
            logger.warn("Player $actorId attempted to change mode for guild $guildId without permission")
            return false
        }
        
        val updatedGuild = guild.copy(
            mode = mode,
            modeChangedAt = Instant.now()
        )
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId mode changed to ${mode.name} by $actorId")
        }
        return result
    }
    
    override fun getMode(guildId: UUID): GuildMode {
        return guildRepository.getById(guildId)?.mode ?: GuildMode.HOSTILE
    }
    
    override fun getGuild(guildId: UUID): Guild? = guildRepository.getById(guildId)
    
    override fun getGuildByName(name: String): Guild? = guildRepository.getByName(name)
    
    override fun getPlayerGuilds(playerId: UUID): Set<Guild> {
        val guildIds = memberRepository.getGuildsByPlayer(playerId)
        return guildIds.mapNotNull { guildRepository.getById(it) }.toSet()
    }
    
    override fun isPlayerInGuild(playerId: UUID, guildId: UUID): Boolean = 
        memberRepository.isPlayerInGuild(playerId, guildId)
    
    override fun hasPermission(playerId: UUID, guildId: UUID, permission: RankPermission): Boolean {
        if (adminOverrideService.hasOverride(playerId)) return true
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val rank = rankRepository.getById(member.rankId) ?: return false
        // Owner (priority 0) implicitly has all permissions.
        if (rank.priority == 0) return true
        return rank.permissions.contains(permission)
    }
    
    override fun getGuildCount(): Int = guildRepository.getCount()

    override fun getAllGuilds(): Set<Guild> = guildRepository.getAll()

    override fun setOpen(guildId: UUID, isOpen: Boolean, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check permission
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            return false
        }

        return guildRepository.updateAccess(guild.id, isOpen)
    }

    override fun setJoinFeeEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Check permission
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            logger.warn("Player $actorId attempted to set join fee enabled for guild $guildId without permission")
            return false
        }

        val updatedGuild = guild.copy(joinFeeEnabled = enabled)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId join fee ${if (enabled) "enabled" else "disabled"} by $actorId")
        }
        return result
    }

    override fun setJoinFeeAmount(guildId: UUID, amount: Int, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        // Validate amount
        if (amount < 0) {
            logger.warn("Invalid join fee amount: $amount (must be non-negative)")
            return false
        }

        // Check permission
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            logger.warn("Player $actorId attempted to set join fee amount for guild $guildId without permission")
            return false
        }

        val updatedGuild = guild.copy(joinFeeAmount = amount)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId join fee amount set to $amount by $actorId")
        }
        return result
    }

    override fun getJoinFeeSettings(guildId: UUID): Pair<Boolean, Int>? {
        val guild = guildRepository.getById(guildId) ?: return null
        return Pair(guild.joinFeeEnabled, guild.joinFeeAmount)
    }

    override fun setBannermanEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_BANNER)) {
            logger.warn("Player $actorId attempted to toggle bannerman on guild $guildId without permission")
            return false
        }

        val updated = guild.copy(bannermanEnabled = enabled)
        val result = guildRepository.update(updated)
        if (result) {
            logger.info("Guild $guildId bannerman ${if (enabled) "enabled" else "disabled"} by $actorId")
        }
        return result
    }

    override fun getBannermanEnabled(guildId: UUID): Boolean {
        return guildRepository.getById(guildId)?.bannermanEnabled ?: false
    }

    override fun setTrackingEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            return false
        }

        val updatedGuild = guild.copy(trackingEnabled = enabled)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            Bukkit.getPluginManager().callEvent(GuildTrackingChangedEvent(guildId, enabled))
        }
        return result
    }

    override fun canUseHome(playerId: UUID, guildId: UUID, homeName: String): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false
        val home = guild.homes.getHome(homeName) ?: return false
        if (isHomeLocked(guildId, homeName)) return false
        if (!homeActivationService.isActive(guildId, homeName)) return false
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val ownerRank = rankRepository.getHighestRank(guildId)
        if (ownerRank != null && member.rankId == ownerRank.id) return true
        return member.rankId in home.allowedRankIds
    }

    override fun setGuiTheme(guildId: UUID, theme: net.lumalyte.lg.utils.GuiTheme, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            return false
        }
        // REQ-121: holiday themes are applied only once the guild has earned them.
        if (theme.requiresUnlock && themeAccess?.isThemeAvailable(guildId, theme) != true) {
            return false
        }
        return guildRepository.updateGuiTheme(guildId, guild.guiTheme, theme)
    }

    override fun canUseAllyHome(playerId: UUID, sourceGuildId: UUID, targetGuildId: UUID, slot: Int): Boolean {
        if (guildRepository.getById(sourceGuildId) == null) return false
        val targetGuild = guildRepository.getById(targetGuildId) ?: return false
        if (!hasAlliedWaypoints(sourceGuildId) || !hasAlliedWaypoints(targetGuildId)) return false
        if (getAllyHome(targetGuildId, slot) == null) return false
        if (sourceGuildId !in targetGuild.allyHomeAllowedGuilds) return false
        // Guard against stale or manually-injected whitelist entries: the two guilds must
        // currently be actively allied, not merely whitelisted from a prior alliance.
        val activeAlliance = relationRepository
            .getByGuildAndType(sourceGuildId, net.lumalyte.lg.domain.entities.RelationType.ALLY)
            .any { rel -> rel.isActive() && (rel.guildA == targetGuildId || rel.guildB == targetGuildId) }
        if (!activeAlliance) return false
        val member = memberRepository.getByPlayerAndGuild(playerId, sourceGuildId) ?: return false
        val rank = rankRepository.getById(member.rankId) ?: return false
        // REQ-182: the host's own rank picks and blocks apply to every visitor, owners included.
        if (!allyHomeAccess(targetGuildId).admits(sourceGuildId, rank.id, playerId)) return false
        val ownerRank = rankRepository.getHighestRank(sourceGuildId)
        // REQ-183: the visitor's own guild may pick its ranks for this ally.
        return net.lumalyte.lg.domain.values.AllyHomeOutbound.allows(
            pick = allyHomeOutboundRanks(sourceGuildId)[targetGuildId],
            rankId = rank.id,
            isOwner = ownerRank != null && rank.id == ownerRank.id,
            hasUsePermission = RankPermission.USE_ALLY_HOMES in rank.permissions,
        )
    }

    override fun canUseOwnAllyHome(playerId: UUID, guildId: UUID, slot: Int): Boolean {
        guildRepository.getById(guildId) ?: return false
        if (!hasAlliedWaypoints(guildId)) return false
        if (getAllyHome(guildId, slot) == null) return false
        val member = memberRepository.getByPlayerAndGuild(playerId, guildId) ?: return false
        val rank = rankRepository.getById(member.rankId) ?: return false
        // Guild owner (highest-priority rank) always has access; otherwise gate on USE_ALLY_HOMES.
        val ownerRank = rankRepository.getHighestRank(guildId)
        if (ownerRank != null && rank.id == ownerRank.id) return true
        return RankPermission.USE_ALLY_HOMES in rank.permissions
    }

    @Synchronized
    override fun setHomeAllowedRanks(
        guildId: UUID, homeName: String, allowedRankIds: Set<UUID>, actorId: UUID
    ): Boolean {
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
            logger.warn("Player $actorId attempted to set home rank whitelist for guild $guildId without MANAGE_HOME")
            return false
        }
        val guild = guildRepository.getById(guildId) ?: return false
        val home = guild.homes.getHome(homeName) ?: return false
        if (isHomeLocked(guildId, homeName)) return false
        // Drop any rank IDs that don't belong to this guild — keeps persisted whitelist clean
        // for downstream iteration/display and rejects malicious or buggy callers.
        val validIds = rankRepository.getByGuild(guildId).map { it.id }.toSet()
        val sanitized = allowedRankIds.filter { it in validIds }.toSet()
        val rejected = allowedRankIds - sanitized
        if (rejected.isNotEmpty()) {
            logger.warn("setHomeAllowedRanks: dropping ${rejected.size} non-guild rank id(s) for guild $guildId home '$homeName': $rejected")
        }
        val updatedHome = home.copy(allowedRankIds = sanitized)
        return guildRepository.updateHomes(guild.id, guild.homes, guild.homes.withHome(homeName, updatedHome))
    }

    override fun setAllyHomeAllowedGuilds(
        guildId: UUID, allowedGuildIds: Set<UUID>, actorId: UUID
    ): Boolean {
        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_HOME)) {
            logger.warn("Player $actorId attempted to set ally-home guild whitelist for guild $guildId without MANAGE_HOME")
            return false
        }
        val guild = guildRepository.getById(guildId) ?: return false
        // Filter to real, currently-existing guilds; canUseAllyHome additionally checks the
        // active-ALLY relation at teleport time so phantom IDs are inert, but persisting them
        // pollutes the table over time.
        val sanitized = allowedGuildIds.filter { it != guildId && guildRepository.getById(it) != null }.toSet()
        val rejected = allowedGuildIds - sanitized
        if (rejected.isNotEmpty()) {
            logger.warn("setAllyHomeAllowedGuilds: dropping ${rejected.size} unknown/self guild id(s) for guild $guildId: $rejected")
        }
        val updatedGuild = guild.copy(allyHomeAllowedGuilds = sanitized)
        return guildRepository.update(updatedGuild)
    }

    override fun setBankFrozen(guildId: UUID, frozen: Boolean, actorId: UUID): Boolean {
        val guild = guildRepository.getById(guildId) ?: return false

        if (!hasPermission(actorId, guildId, RankPermission.MANAGE_GUILD_SETTINGS)) {
            logger.warn("Player $actorId attempted to set bank freeze for guild $guildId without MANAGE_GUILD_SETTINGS permission")
            return false
        }

        val updatedGuild = guild.copy(bankFrozen = frozen)
        val result = guildRepository.update(updatedGuild)
        if (result) {
            logger.info("Guild $guildId bank freeze set to $frozen by $actorId")
        }
        return result
    }

    /**
     * Counts visible characters in a tag, excluding formatting codes.
     * MiniMessage tags like <color>, <gradient>, etc. are excluded from the count.
     *
     * @param tag The tag string to count characters in.
     * @return The number of visible characters.
     */
    private fun countVisibleCharacters(tag: String): Int {
        // Remove MiniMessage tags using regex
        // This is a simplified approach - a full MiniMessage parser would be more accurate
        val withoutTags = tag
            .replace(Regex("<[^>]*>"), "")  // Remove all <tag> elements
            .replace(Regex("&[0-9a-fk-or]"), "")  // Remove legacy color codes
            .replace(Regex("§[0-9a-fk-or]"), "")  // Remove section sign color codes

        return withoutTags.length
    }
}
