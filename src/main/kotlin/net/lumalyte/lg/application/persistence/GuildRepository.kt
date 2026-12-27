package net.lumalyte.lg.application.persistence

import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildHomes
import java.util.UUID

/**
 * A repository that handles the persistence of Guilds.
 */
interface GuildRepository {
    /** Read the committed recruitment access mirror into the cache. */
    fun refreshCachedAccess(guildId: UUID) {}

    /** Change legacy access together with any persisted recruitment method. */
    fun updateAccess(guildId: UUID, isOpen: Boolean): Boolean {
        val current = getById(guildId) ?: return false
        return update(current.copy(isOpen = isOpen))
    }
    /** Read the SQL level mirror into the cache after a committed external award; never write it. */
    fun refreshCachedLevel(guildId: UUID) {}

    /** New guild admission with durable creator attribution; adapters must opt in. */
    fun addCreated(guild: Guild, creatorId: UUID): Boolean = false
    /** Explicit, adapter-supported admission override; default fails closed. */
    fun addCreatedBypassingCooldown(guild: Guild, creatorId: UUID): Boolean = false
    fun creationCooldownUntil(playerId: UUID): java.time.Instant? = null
    /** Atomically close stints, remove members/ranks/relations/homes and delete with cooldown. */
    fun removeWithCreationCooldown(guildId: UUID, policy: net.lumalyte.lg.domain.values.GuildCreationCooldown,
        deletedAt: java.time.Instant): Boolean = false
    /**
     * Gets all guilds that exist.
     *
     * @return The set of all guilds.
     */
    fun getAll(): Set<Guild>

    /**
     * Gets a guild by its id.
     *
     * @param id the unique id of the guild.
     * @return The found guild, or null if it doesn't exist.
     */
    fun getById(id: UUID): Guild?

    /**
     * Gets a guild by its name.
     *
     * @param name the name of the guild.
     * @return The found guild, or null if it doesn't exist.
     */
    fun getByName(name: String): Guild?

    /**
     * Gets all guilds that a player is a member of.
     *
     * @param playerId The id of the player to retrieve guilds for.
     * @return A set of guilds the player belongs to.
     */
    fun getByPlayer(playerId: UUID): Set<Guild>

    /**
     * Adds a new guild.
     *
     * @param guild The guild to add.
     * @return true if successful, false otherwise.
     */
    fun add(guild: Guild): Boolean

    /**
     * Updates the profile of an existing guild without changing its named homes.
     *
     * @param guild The guild to update.
     * @return true if successful, false otherwise.
     */
    fun update(guild: Guild): Boolean

    /** Persist a home change only if the caller still holds the authoritative home snapshot. */
    fun updateHomes(guildId: UUID, expected: GuildHomes, replacement: GuildHomes): Boolean = false

    /** Rename the stored key and all live access/activation/paid assignment references atomically. */
    fun renameHome(guildId: UUID, oldName: String, newName: String): Boolean = false

    /** Clears only the still-equipped emoji; implementations must preserve other guild fields. */
    fun clearEmoji(guildId: UUID, expected: String): Boolean {
        val current = getById(guildId) ?: return false
        return current.emoji != expected || update(current.copy(emoji = null))
    }

    /**
     * Sets only the GUI theme, and only while [expected] is still equipped (REQ-121).
     * Unlike [update] it never writes a stale copy of the rest of the guild.
     *
     * @return true if the theme was changed.
     */
    fun updateGuiTheme(
        guildId: UUID,
        expected: net.lumalyte.lg.utils.GuiTheme,
        theme: net.lumalyte.lg.utils.GuiTheme,
    ): Boolean {
        val current = getById(guildId) ?: return false
        return current.guiTheme == expected && update(current.copy(guiTheme = theme))
    }

    /**
     * Removes an existing guild.
     *
     * @param guildId The id of the guild to remove.
     * @return true if successful, false otherwise.
     */
    fun remove(guildId: UUID): Boolean

    /**
     * Checks if a guild name is already taken.
     *
     * @param name The name to check.
     * @return true if the name is taken, false otherwise.
     */
    fun isNameTaken(name: String): Boolean

    /**
     * Gets the total number of guilds.
     *
     * @return The total count of guilds.
     */
    fun getCount(): Int
}
