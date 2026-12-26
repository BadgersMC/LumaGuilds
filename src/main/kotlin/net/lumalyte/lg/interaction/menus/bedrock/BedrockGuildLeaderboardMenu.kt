package net.lumalyte.lg.interaction.menus.bedrock

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.i18n.bedrock
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.interaction.menus.guild.RecruitmentResponseSession
import net.lumalyte.lg.interaction.menus.guild.GuildLeaderboardSource
import net.lumalyte.lg.interaction.menus.guild.LeaderboardBadges
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.SimpleForm
import java.util.logging.Logger

/** Same ranking snapshot as Java, presented through native Cumulus controls. */
internal class BedrockGuildLeaderboardMenu(
    navigator: MenuNavigator, player: Player, private val own: Guild?, logger: Logger,
    dependencies: BedrockMenuDependencies,
) : BaseBedrockMenu(navigator, player, logger, dependencies) {
    private val guilds: GuildService by services.guildService
    private val members: MemberService by services.memberService
    private val quests: QuestService by services.questService
    private val lang: LangService by services.langService
    private val plugin: Plugin by services.plugin
    private var tab = 0
    private var page = 0
    private val responses = RecruitmentResponseSession {
        val token = navigator.currentNavigationToken()
        val guard: () -> Boolean = { navigator.isNavigationCurrent(token) }
        guard
    }

    override fun getForm(): Form {
        val valid = responses.begin()
        val actions = mutableListOf<() -> Unit>()
        val builder = SimpleForm.builder().title(lang.bedrock("dialog_v2.leaderboard"))
        fun action(label: String, callback: () -> Unit) {
            builder.button(label)
            actions += callback
        }
        if (own != null && members.getMember(player.uniqueId, own.id) == null) {
            builder.content(lang.bedrock("command.migrated.guild.rename.you_are_not_in_a_guild"))
            action(lang.bedrock("recruitment.dialog.back")) { bedrockNavigator.goBack() }
        } else {
            populateRankings(builder, ::action)
        }
        fun submit(callback: () -> Unit) {
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (player.isOnline && valid()) {
                    onFormResponseReceived()
                    if (own == null || members.getMember(player.uniqueId, own.id) != null) callback()
                    else bedrockNavigator.goBack()
                }
            })
        }
        return builder.validResultHandler { result ->
            submit { actions.getOrNull(result.clickedButtonId())?.invoke() }
        }.closedOrInvalidResultHandler { _, _ -> submit { bedrockNavigator.goBack() } }.build()
    }

    private fun populateRankings(
        builder: SimpleForm.Builder,
        action: (String, () -> Unit) -> Unit,
    ) {
        val snapshot = GuildLeaderboardSource(guilds, members, quests) {
            services.prestigeHistory.value.standings().associate { it.guildId to it.prestige }
        }.snapshot(player, tab, page)
        page = snapshot.page
        builder.content("${page + 1}/${snapshot.pages} · " + lang.bedrock("dialog_v2.guild_rankings"))
        val labels = listOf(
            lang.bedrock("dialog_v2.rank_level"),
            lang.bedrock("dialog_v2.rank_wins"),
            lang.bedrock("dialog_v2.sort_online"),
        )
        labels.forEachIndexed { index, label ->
            action((if (tab == index) "[" else "") + label + if (tab == index) "]" else "") {
                tab = index; page = 0; open()
            }
        }
        val badges = LeaderboardBadges.forPage(snapshot, services)
        snapshot.rows.forEach { row ->
            val name = "#${row.rank} ${row.guild.name}${if (row.guild.id == own?.id) " (you)" else ""}"
            action(badges.bedrockName(name, row.prestige) + "\n" +
                "${row.score} ${labels[tab]} · ${row.members} ${lang.bedrock("dialog_v2.members")}" +
                (if (row.prestige > 0) " · Prestige ${row.prestigeDetail(tab, labels.first())}" else "")) {
                menuNavigator.openMenu(BedrockGuildRecruitmentMenu(menuNavigator, player, logger, row.guild.id, dependencies = bedrockDependencies))
            }
        }
        if (page > 0) action(lang.bedrock("recruitment.previous")) { page--; open() }
        if (page + 1 < snapshot.pages) action(lang.bedrock("recruitment.next")) { page++; open() }
        action(lang.bedrock("recruitment.dialog.back")) { bedrockNavigator.goBack() }
    }

    override fun handleResponse(player: Player, response: Any?) = Unit
}
