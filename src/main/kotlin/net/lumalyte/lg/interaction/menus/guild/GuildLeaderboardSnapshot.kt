package net.lumalyte.lg.interaction.menus.guild

import net.lumalyte.lg.utils.GuildPlayerPresence
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.values.GuildLevelBoard
import net.lumalyte.lg.domain.values.PrestigeNumeral
import org.bukkit.Bukkit
import org.bukkit.entity.Player

internal data class GuildLeaderboardEntry(val guild: Guild, val rank: Int, val score: Int, val members: Int, val prestige: Int = 0) {
    fun prestigeDetail(tab: Int, levelLabel: String): String =
        PrestigeNumeral.of(prestige) + if (tab == 0) " · $levelLabel ${GuildLevelBoard.cycleLevel(guild.level)}" else ""
}

internal data class GuildLeaderboardSnapshot(val page: Int, val pages: Int, val rows: List<GuildLeaderboardEntry>)

/** Both native presentations share sorting, page bounds, and viewer-visible online counts. */
internal class GuildLeaderboardSource(
    private val guilds: GuildService,
    private val members: MemberService,
    private val quests: QuestService,
    /** REQ-284: each guild's prestige count; guilds that never prestiged are absent. */
    private val prestige: () -> Map<java.util.UUID, Int> = { emptyMap() },
) {
    fun snapshot(player: Player, tab: Int, requestedPage: Int): GuildLeaderboardSnapshot {
        val all = guilds.getAllGuilds()
        val tiers = runCatching(prestige).getOrDefault(emptyMap())
        val wins = if (tab == 1) quests.recordedWins() else emptyMap()
        val scores = all.associate { guild -> guild.id to when (tab) {
            0 -> guild.level
            1 -> wins[guild.id] ?: 0
            else -> members.getGuildMembers(guild.id).count { member ->
                GuildPlayerPresence.visible(Bukkit.getPlayer(member.playerId), player)
            }
        } }
        val sorted = all.sortedWith(order(tab, scores, tiers))
        val pages = maxOf(1, (sorted.size + 3) / 4)
        val page = requestedPage.coerceIn(0, pages - 1)
        return GuildLeaderboardSnapshot(page, pages, sorted.drop(page * 4).take(4).mapIndexed { index, guild ->
            val tier = tiers[guild.id] ?: 0
            GuildLeaderboardEntry(guild, page * 4 + index + 1, score(tab, scores.getValue(guild.id), tier),
                members.getMemberCount(guild.id), tier)
        })
    }

    /** REQ-285: the guild's place on the level standings (#1 first) and how many guilds there are. */
    fun levelStanding(guildId: java.util.UUID): Pair<Int, Int>? {
        val all = guilds.getAllGuilds()
        val tiers = runCatching(prestige).getOrDefault(emptyMap())
        val sorted = all.sortedWith(order(0, all.associate { it.id to it.level }, tiers))
        val index = sorted.indexOfFirst { it.id == guildId }
        return if (index < 0) null else (index + 1) to sorted.size
    }

    companion object {
        private fun score(tab: Int, current: Int, prestige: Int): Int =
            if (tab == 0) GuildLevelBoard.score(current, prestige) else current

        internal fun order(tab: Int, scores: Map<java.util.UUID, Int>, tiers: Map<java.util.UUID, Int>): Comparator<Guild> =
            if (tab == 0) GuildLevelBoard.order(scores, tiers)
            else compareByDescending<Guild> { scores[it.id] ?: 0 }
                .thenBy { it.name.lowercase() }.thenBy { it.id.toString() }

    }
}
