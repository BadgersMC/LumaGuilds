package net.lumalyte.lg.application.services

import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHome
import net.lumalyte.lg.domain.entities.GuildHomes
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.domain.entities.RankPermission
import java.util.UUID

/**
 * Service interface for managing guild operations.
 */
interface GuildService {
    /**
     * Creates a new guild.
     *
     * @param name The name of the guild.
     * @param ownerId The ID of the player creating the guild.
     * @param banner The banner material name for the guild.
     * @return The created guild, or null if creation failed.
     */
    fun createGuild(name: String, ownerId: UUID, banner: String? = null): Guild?

    /**
     * Disbands a guild.
     *
     * @param guildId The ID of the guild to disband.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun disbandGuild(guildId: UUID, actorId: UUID): Boolean

    /**
     * Renames a guild.
     *
     * @param guildId The ID of the guild to rename.
     * @param newName The new name for the guild.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun renameGuild(guildId: UUID, newName: String, actorId: UUID): Boolean

    /**
     * Sets the banner for a guild.
     *
     * @param guildId The ID of the guild.
     * @param banner The banner ItemStack, or null to clear the banner.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setBanner(guildId: UUID, banner: org.bukkit.inventory.ItemStack?, actorId: UUID): Boolean

    /**
     * Sets the emoji for a guild.
     *
     * @param guildId The ID of the guild.
     * @param emoji The Nexo emoji placeholder (e.g., ":catsmileysmile:").
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setEmoji(guildId: UUID, emoji: String?, actorId: UUID): Boolean

    /**
     * Gets the emoji for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The emoji placeholder, or null if not set.
     */
    fun getEmoji(guildId: UUID): String?

    /**
     * Sets the tag for a guild.
     *
     * @param guildId The ID of the guild.
     * @param tag The custom tag with MiniMessage formatting (e.g., "<gradient:#FF0000:#00FF00>MyGuild").
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setTag(guildId: UUID, tag: String?, actorId: UUID): Boolean

    /**
     * Gets the tag for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The custom tag, or null if not set.
     */
    fun getTag(guildId: UUID): String?

    /**
     * Sets the description for a guild.
     *
     * @param guildId The ID of the guild.
     * @param description The description for the guild.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setDescription(guildId: UUID, description: String?, actorId: UUID): Boolean

    /**
     * Gets the description for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The description, or null if not set.
     */
    fun getDescription(guildId: UUID): String?

    /**
     * Sets a home location for a guild with a specific name.
     *
     * @param guildId The ID of the guild.
     * @param homeName The name of the home (e.g., "main", "base", "shop").
     * @param home The home location.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setHome(guildId: UUID, homeName: String, home: GuildHome, actorId: UUID): Boolean

    /**
     * Gets the default/main home location for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The default home location, or null if not set.
     */
    fun getHome(guildId: UUID): GuildHome?

    /**
     * Gets a specific home location for a guild by name.
     *
     * @param guildId The ID of the guild.
     * @param homeName The name of the home.
     * @return The home location, or null if not found.
     */
    fun getHome(guildId: UUID, homeName: String): GuildHome?

    /**
     * Gets all homes for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The guild's homes.
     */
    fun getHomes(guildId: UUID): GuildHomes

    /**
     * Gets the number of available home slots for a guild based on progression.
     *
     * @param guildId The ID of the guild.
     * @return The number of available home slots.
     */
    fun getAvailableHomeSlots(guildId: UUID): Int

    /**
     * Removes a specific home location for a guild.
     *
     * @param guildId The ID of the guild.
     * @param homeName The name of the home to remove.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun removeHome(guildId: UUID, homeName: String, actorId: UUID): Boolean

    /**
     * Removes all home locations for a guild.
     *
     * @param guildId The ID of the guild.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun removeHome(guildId: UUID, actorId: UUID): Boolean

    /**
     * Gets accessible ally homes for a guild. Both guilds must have ALLY_HOME_ACCESS perk unlocked.
     * Returns each ally's explicitly set ally home, not their regular guild home.
     *
     * @param guildId The ID of the requesting guild.
     * @return Map of ally guild name to their explicit ally home, for allies where both guilds have the perk.
     */
    fun getAllyHomes(guildId: UUID): Map<String, GuildHome>

    /** REQ-180: [slot] 2 needs the guild's second allied home (Prestige II by default). */
    fun setAllyHome(guildId: UUID, home: GuildHome, actorId: UUID, slot: Int = 1): Boolean

    fun removeAllyHome(guildId: UUID, actorId: UUID, slot: Int = 1): Boolean

    /** The guild's allied home in [slot]; slot 2 reads as absent while the guild lacks the perk. */
    fun getAllyHome(guildId: UUID, slot: Int = 1): GuildHome?

    /** REQ-180: how many allied homes the guild may keep (1, or 2 from Prestige II). */
    fun allyHomeSlots(guildId: UUID): Int = 1

    /**
     * REQ-180: every allied home a guild's members can see, both slots of each ally
     * with the perk, in ally-name then slot order.
     */
    fun getAllyHomeEntries(guildId: UUID): List<AllyHomeEntry> =
        getAllyHomes(guildId).map { (name, home) -> AllyHomeEntry(getGuildByName(name)?.id, name, 1, home) }

    /** REQ-182: the host's rank picks and blocked players. */
    fun allyHomeAccess(hostGuildId: UUID): net.lumalyte.lg.domain.values.AllyHomeAccess =
        net.lumalyte.lg.domain.values.AllyHomeAccess()

    /** REQ-182: `null` admits every rank of [visitorGuildId] again. Needs Manage home. */
    fun setAllyHomeVisitorRanks(hostGuildId: UUID, visitorGuildId: UUID, rankIds: Set<UUID>?, actorId: UUID): Boolean = false

    /** REQ-183: per ally, this guild's own ranks that may visit it (no entry: rank permissions decide). */
    fun allyHomeOutboundRanks(guildId: UUID): Map<UUID, Set<UUID>> = emptyMap()

    /** REQ-183: `null` returns that ally to rank permissions. Needs Manage home. */
    fun setAllyHomeOutboundRanks(guildId: UUID, allyGuildId: UUID, rankIds: Set<UUID>?, actorId: UUID): Boolean = false

    /** REQ-182: blocks or unblocks one player from the host's allied homes. Needs Manage home. */
    fun setAllyHomeBlocked(hostGuildId: UUID, playerId: UUID, blocked: Boolean, actorId: UUID): Boolean = false

    /**
     * Sets the mode for a guild (Peaceful/Hostile).
     *
     * @param guildId The ID of the guild.
     * @param mode The new mode.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setMode(guildId: UUID, mode: GuildMode, actorId: UUID): Boolean

    /**
     * Gets the mode for a guild.
     *
     * @param guildId The ID of the guild.
     * @return The current mode.
     */
    fun getMode(guildId: UUID): GuildMode

    /**
     * Gets a guild by ID.
     *
     * @param guildId The ID of the guild.
     * @return The guild, or null if not found.
     */
    fun getGuild(guildId: UUID): Guild?

    /**
     * Gets a guild by name.
     *
     * @param name The name of the guild.
     * @return The guild, or null if not found.
     */
    fun getGuildByName(name: String): Guild?

    /**
     * Gets all guilds that a player is a member of.
     *
     * @param playerId The ID of the player.
     * @return A set of guilds the player belongs to.
     */
    fun getPlayerGuilds(playerId: UUID): Set<Guild>

    /**
     * Checks if a player is a member of a specific guild.
     *
     * @param playerId The ID of the player.
     * @param guildId The ID of the guild.
     * @return true if the player is a member, false otherwise.
     */
    fun isPlayerInGuild(playerId: UUID, guildId: UUID): Boolean

    /**
     * Checks if a player has permission to perform an action in a guild.
     *
     * @param playerId The ID of the player.
     * @param guildId The ID of the guild.
     * @param permission The permission to check.
     * @return true if the player has permission, false otherwise.
     */
    fun hasPermission(playerId: UUID, guildId: UUID, permission: net.lumalyte.lg.domain.entities.RankPermission): Boolean

    /**
     * Gets the total number of guilds.
     *
     * @return The total count of guilds.
     */
    fun getGuildCount(): Int

    /**
     * Gets all guilds in the system.
     *
     * @return A set of all guilds.
     */
    fun getAllGuilds(): Set<Guild>

    /**
     * Sets the open/closed status for a guild.
     *
     * @param guildId The ID of the guild.
     * @param isOpen true if the guild should be open (anyone can join), false for invite-only.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setOpen(guildId: UUID, isOpen: Boolean, actorId: UUID): Boolean

    /**
     * Enables or disables join fee requirements for a guild.
     *
     * @param guildId The ID of the guild.
     * @param enabled true to enable join fee requirements, false to disable.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setJoinFeeEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean

    /**
     * Sets the join fee amount for a guild.
     *
     * @param guildId The ID of the guild.
     * @param amount The join fee amount (must be non-negative).
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setJoinFeeAmount(guildId: UUID, amount: Int, actorId: UUID): Boolean

    /**
     * Gets the current join fee settings for a guild.
     *
     * @param guildId The ID of the guild.
     * @return A pair of (joinFeeEnabled, joinFeeAmount), or null if guild not found.
     */
    fun getJoinFeeSettings(guildId: UUID): Pair<Boolean, Int>?

    /**
     * Enables or disables bannerman rendering (guild banner on player backs) for a guild.
     * Requires MANAGE_BANNER permission on the actor.
     *
     * @param guildId The ID of the guild.
     * @param enabled true to enable bannerman, false to disable.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise (guild not found or lacks permission).
     */
    fun setBannermanEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean

    /**
     * Gets whether bannerman rendering is enabled for a guild.
     *
     * @param guildId The ID of the guild.
     * @return true if enabled; false if disabled or guild not found.
     */
    fun getBannermanEnabled(guildId: UUID): Boolean

    /**
     * Enables or disables Lunar Client location tracking (Apollo teams/waypoints) for a guild.
     *
     * @param guildId The ID of the guild.
     * @param enabled true to enable tracking, false to opt out.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setTrackingEnabled(guildId: UUID, enabled: Boolean, actorId: UUID): Boolean

    /**
     * Activates or deactivates the emergency bank freeze for a guild.
     * When frozen, all deposits and withdrawals are blocked until unfrozen.
     *
     * @param guildId The ID of the guild.
     * @param frozen true to freeze the bank, false to unfreeze.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setBankFrozen(guildId: UUID, frozen: Boolean, actorId: UUID): Boolean

    /**
     * Checks whether a player may teleport to the named home. Returns true when:
     * - the player is in the guild, AND
     * - the player's rank is the highest-priority (Owner) rank, OR
     * - the player's rank id is in `home.allowedRankIds`.
     */
    fun canUseHome(playerId: UUID, guildId: UUID, homeName: String): Boolean

    /** Rename a managed location without purchasing or moving it. */
    fun renameHome(guildId: UUID, oldName: String, newName: String, actorId: UUID): Boolean = false

    /**
     * Lock state is independent of saved coordinates and separately paid activation.
     * Pre-reconciliation homes stay accessible until a verified per-guild READY transition.
     */
    fun getHomeAccessState(guildId: UUID, homeName: String):
        net.lumalyte.lg.application.persistence.GuildHomeAccessState =
        net.lumalyte.lg.application.persistence.GuildHomeAccessState.UNRECONCILED

    fun isHomeLocked(guildId: UUID, homeName: String): Boolean =
        getHomeAccessState(guildId, homeName).locked

    fun canCreateNewHome(guildId: UUID): Boolean =
        getHomes(guildId).size < getAvailableHomeSlots(guildId)

    /** Use one already-paid Outpost grant to restore a locked saved location, without charging gold. */
    fun restoreLockedOutpost(guildId: UUID, homeName: String, actorId: UUID): Boolean = false

    /**
     * Checks whether a player may teleport to another guild's ally-home. Returns true when:
     * - player is in `sourceGuildId`, AND
     * - target guild has an ally-home set, AND
     * - source guild is in target.allyHomeAllowedGuilds (inbound), AND
     * - (player's rank in source is Owner) OR (rank has USE_ALLY_HOMES permission), AND
     * - the target's own rules admit the player's rank and do not block the player (REQ-182).
     * [slot] picks the target's first or second allied home (REQ-180).
     */
    fun canUseAllyHome(playerId: UUID, sourceGuildId: UUID, targetGuildId: UUID, slot: Int = 1): Boolean

    /**
     * Checks whether a player may teleport to their OWN guild's ally-home. Returns true when:
     * - the player is a member of the guild, AND
     * - the guild has an ally-home set, AND
     * - (player's rank is the highest-priority Owner rank) OR (rank has USE_ALLY_HOMES permission).
     *
     * This is distinct from [canUseAllyHome], which gates teleporting to an *allied* guild's
     * ally-home and therefore requires an active alliance between two different guilds.
     */
    fun canUseOwnAllyHome(playerId: UUID, guildId: UUID, slot: Int = 1): Boolean

    /**
     * Updates the rank whitelist for a named home. Caller must have MANAGE_HOME.
     */
    fun setHomeAllowedRanks(guildId: UUID, homeName: String, allowedRankIds: Set<UUID>, actorId: UUID): Boolean

    /**
     * Updates the inbound allow-list of guilds whose members may teleport to this guild's
     * ally-home. Caller must have MANAGE_HOME.
     */
    fun setAllyHomeAllowedGuilds(guildId: UUID, allowedGuildIds: Set<UUID>, actorId: UUID): Boolean

    /**
     * Changes the GUI background theme for all guild menus.
     * The theme is rendered as a Nexo font-glyph overlay; the glyph
     * must be defined in the Nexo resource pack configuration.
     *
     * @param guildId The ID of the guild.
     * @param theme The new theme.
     * @param actorId The ID of the player performing the action.
     * @return true if successful, false otherwise.
     */
    fun setGuiTheme(guildId: UUID, theme: net.lumalyte.lg.utils.GuiTheme, actorId: UUID): Boolean
}

/** REQ-180: one allied home a guild's members can see. [guildId] is null if the guild vanished. */
data class AllyHomeEntry(val guildId: UUID?, val guildName: String, val slot: Int, val home: GuildHome)
