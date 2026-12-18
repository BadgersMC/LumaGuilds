package net.lumalyte.lg.interaction.commands

import net.lumalyte.lg.application.services.GuildBanService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.application.services.accessibleHomeNames
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.entities.RelationType
import net.lumalyte.lg.infrastructure.services.GuildInvitationManager
import net.lumalyte.lg.infrastructure.services.NexoEmojiService
import net.lumalyte.lg.utils.ColorCodeUtils
import net.lumalyte.lg.utils.GuildResolver
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.UUID

/** Only the read closure is submitted to IO; resolve uses Bukkit and must run on the server thread. */
internal class GuildBanLookup(
    val read: () -> List<UUID>,
    val resolve: (List<UUID>) -> List<String>,
)

/** Server-thread completion sources. Only detached repository reads leave the server thread. */
internal class GuildCommandCompletions(
    guildService: Lazy<GuildService>,
    memberService: Lazy<MemberService>,
    relationService: Lazy<RelationService>,
    nexoEmojiService: Lazy<NexoEmojiService>,
    guildBanService: Lazy<GuildBanService>,
    private val offlineName: (UUID) -> String? = { Bukkit.getOfflinePlayer(it).name },
) {
    private val guildService by guildService
    private val memberService by memberService
    private val relationService by relationService
    private val nexoEmojiService by nexoEmojiService
    private val guildBanService by guildBanService

    /** `@allplayers`: every online player name. */
    fun allPlayers(): List<String> = Bukkit.getOnlinePlayers().map { it.name }

    /** ACF built-in `@players`: online players visible to the sender. */
    fun visiblePlayers(sender: CommandSender): List<String> =
        Bukkit.getOnlinePlayers().filter { sender !is Player || sender.canSee(it) }.map { it.name }

    /** `@guildmembers`: other members of the player's guild, including offline names. */
    fun guildMembers(player: Player): List<String> {
        val guild = guildService.getPlayerGuilds(player.uniqueId).firstOrNull() ?: return emptyList()
        return memberService.getGuildMembers(guild.id)
            .filter { it.playerId != player.uniqueId }
            .mapNotNull { offlineName(it.playerId) }
    }

    /** REQ-194: match the unban handler's guild selection and the service's moderation check. */
    fun snapshotBans(player: Player): GuildBanLookup? {
        val guildId = managedGuild(player) ?: return null
        val bans = guildBanService
        return GuildBanLookup(
            read = { bans.bans(guildId).map { it.playerId } },
            resolve = { ids ->
                // The player may have changed guilds or lost access while the query ran.
                if (managedGuild(player) != guildId) emptyList()
                else ids.mapNotNull(offlineName).distinct().ifEmpty { listOf("<player>") }
            },
        )
    }

    private fun managedGuild(player: Player): UUID? {
        if (!player.isOnline || !player.hasPermission("lumaguilds.guild.ban")) return null
        val id = player.uniqueId
        val guildId = guildService.getPlayerGuilds(id).firstOrNull()?.id ?: return null
        return guildId.takeIf { memberService.hasPermission(id, it, RankPermission.MANAGE_MEMBERS) }
    }

    /** `@guilds`. */
    fun guilds(): List<String> = GuildResolver.suggestions(guildService)

    /** Snapshot on the server thread; execute the returned policy lookup on the runtime's IO dispatcher. */
    fun snapshotPendingInvites(playerId: UUID): () -> List<String> {
        val lookup = GuildInvitationManager.snapshotInviteLookup(playerId)
        return {
            lookup().map { (_, name) -> ColorCodeUtils.stripAllFormatting(name).trim() }
                .filter { it.isNotBlank() }.distinct().sorted()
        }
    }

    /** `@guildsorplayers`: guild names or online player names (used by `/g info`). */
    fun guildsOrPlayers(): List<String> {
        val guildNames = GuildResolver.suggestions(guildService)
        val playerNames = Bukkit.getOnlinePlayers().mapNotNull { it.name }
        return (guildNames + playerNames).distinct().sorted()
    }

    /**
     * `@allyguilds`: ally-homes the player may teleport to — the own guild's (gated by
     * canUseOwnAllyHome) plus every active ALLY with an ally-home passing canUseAllyHome.
     */
    fun allyGuilds(player: Player): List<String> {
        val sourceGuild = guildService.getPlayerGuilds(player.uniqueId).firstOrNull() ?: return emptyList()
        val results = mutableListOf<String>()
        val actor = player.uniqueId
        val ownFirst = sourceGuild.allyHome != null && guildService.canUseOwnAllyHome(actor, sourceGuild.id, 1)
        if (ownFirst || guildService.canUseOwnAllyHome(actor, sourceGuild.id, 2)) {
            results.add(sourceGuild.name)
        }
        relationService.getGuildRelationsByType(sourceGuild.id, RelationType.ALLY).mapNotNullTo(results) { rel ->
            val other = guildService.getGuild(rel.getOtherGuild(sourceGuild.id)) ?: return@mapNotNullTo null
            val first = other.allyHome != null && guildService.canUseAllyHome(actor, sourceGuild.id, other.id, 1)
            other.name.takeIf { first || guildService.canUseAllyHome(actor, sourceGuild.id, other.id, 2) }
        }
        return results.distinct().sorted()
    }

    fun setHomeNames(player: Player): List<String> = guildHomes(player).sorted() + "<name>"

    /** `@guildhomes`: every home of the player's guild. */
    fun guildHomes(player: Player): List<String> {
        val guild = guildService.getPlayerGuilds(player.uniqueId).firstOrNull() ?: return emptyList()
        return guildService.getHomes(guild.id).homeNames.toList()
    }

    /** `@guildaccessiblehomes`: homes the player's current rank may use (server-thread caches). */
    fun accessibleHomes(player: Player): List<String> {
        val guild = guildService.getPlayerGuilds(player.uniqueId).firstOrNull() ?: return emptyList()
        return guildService.accessibleHomeNames(player.uniqueId, guild.id)
    }

    /** `@unlockedemojis`: `:name:` for every emoji the player may use. */
    fun unlockedEmojis(player: Player): List<String> {
        val guildId = guildService.getPlayerGuilds(player.uniqueId).firstOrNull()?.id
        return nexoEmojiService.getPlayerUnlockedEmojis(player, guildId).map { ":$it:" }
    }

    companion object {
        val ON_OFF = listOf("on", "off")
        val ON_OFF_TOGGLE = listOf("on", "off", "toggle")
        val GUILD_MODES = listOf("peaceful", "hostile")
    }
}
