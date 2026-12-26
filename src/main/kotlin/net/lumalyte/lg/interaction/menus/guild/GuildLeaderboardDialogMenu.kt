package net.lumalyte.lg.interaction.menus.guild

import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.format.NamedTextColor
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.i18n.gui
import net.lumalyte.lg.infrastructure.services.GuildDialogItem
import net.lumalyte.lg.infrastructure.services.GuildDialogPage
import net.lumalyte.lg.infrastructure.services.GuildMenuDialog
import net.lumalyte.lg.infrastructure.services.GuildDialogPresenter
import net.lumalyte.lg.interaction.menus.GuildBannerItemResolver
import net.lumalyte.lg.interaction.menus.Menu
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.entity.Player
import net.lumalyte.lg.utils.GuiTheme

internal class GuildLeaderboardDialogMenu(
    private val navigator: MenuNavigator,
    private val player: Player,
    private var own: Guild?,
    private val guilds: GuildService,
    private val members: MemberService,
    private val quests: QuestService,
    private val lang: LangService,
    private val dialog: GuildDialogPresenter = GuildMenuDialog(),
    private val openRecruitment: ((Guild) -> Unit)? = null,
    private val services: net.lumalyte.lg.interaction.menus.MenuServices? = null,
    private val prestige: () -> Map<java.util.UUID, Int> = { emptyMap() },
) : Menu {
    private var tab = 0
    private var page = 0

    override fun open() {
        own = own?.let { guilds.getGuild(it.id) ?: it }
        val ownGuild = own
        if (ownGuild != null && members.getMember(player.uniqueId, ownGuild.id) == null) {
            navigator.goBack()
            return
        }
        val snapshot = GuildLeaderboardSource(guilds, members, quests, prestige).snapshot(player, tab, page)
        val pages = snapshot.pages
        page = snapshot.page
        val badges = LeaderboardBadges.forPage(snapshot, services)
        val cards =
            snapshot.rows.map { row ->
                val guild = row.guild
                val rank = row.rank
                val lines =
                    listOf(
                        badges.javaName(Component.text(
                            "#$rank ${guild.name}${if (guild.id == ownGuild?.id) " (you)" else ""}",
                            if (guild.id == ownGuild?.id) NamedTextColor.GREEN else NamedTextColor.GOLD,
                        ), row.prestige),
                        // REQ-284: prestige rides on the members line, so the card keeps its two lines.
                        Component.text("${row.members} ${lang.raw("dialog_v2.members")}").let { line ->
                            if (row.prestige > 0) line.append(lang.gui("dialog_v2.leaderboard_prestige",
                                "tier" to row.prestigeDetail(tab, lang.raw("dialog_v2.rank_level")))) else line
                        },
                    )
                GuildDialogItem(
                    GuildBannerItemResolver.resolveForDisplay(guild),
                    Component.join(JoinConfiguration.newlines(), lines),
                    lines,
                    referenceAction(Component.text(guild.name), "lg_nav_info") {
                        checkNotNull(openRecruitment) { "Leaderboard recruitment navigation was not bound" }(guild)
                    },
                    rightLines = listOf(Component.text(row.score.toString()), when (tab) {
                        0 -> lang.gui("dialog_v2.rank_level")
                        1 -> lang.gui("dialog_v2.rank_wins")
                        else -> lang.gui("dialog_v2.sort_online")
                    }),
                )
            }
        val controls =
            buildList {
                if (page > 0) {
                    add(
                        referenceAction(lang.gui("recruitment.previous"), "lg_page_prev") {
                            page--
                            open()
                        },
                    )
                }
                if (page + 1 < pages) {
                    add(
                        referenceAction(lang.gui("recruitment.next"), "lg_page_next") {
                            page++
                            open()
                        },
                    )
                }
            }
        val token = navigator.currentNavigationToken()
        dialog.show(
            player,
            GuildDialogPage(
                lang.gui("dialog_v2.leaderboard"),
                cards,
                controls,
                if (navigator.hasParent()) {
                    referenceAction(lang.gui("recruitment.dialog.back"), "lg_back", navigator::goBack)
                } else {
                    referenceAction(lang.gui("dialog_v2.close_menu"), "lg_close", navigator::goBack)
                },
                theme = ownGuild?.guiTheme ?: GuiTheme.DEFAULT,
                columns = 2,
                framedHeading = true,
                subtitle =
                    Component.text(
                        "${page + 1}/$pages · ${lang.raw(
                            if (tab == 1) "dialog_v2.recorded_wins" else "dialog_v2.guild_rankings",
                        )}",
                    ),
                bodyActions =
                    listOf("dialog_v2.rank_level", "dialog_v2.rank_wins", "dialog_v2.sort_online").mapIndexed {
                            index,
                            key,
                        ->
                        val name = lang.raw(key)
                        referenceAction(Component.text(if (tab == index) "[$name]" else name), "lg_sort") {
                            tab = index
                            page = 0
                            open()
                        }
                    },
            ),
            {
                player.isOnline && navigator.isNavigationCurrent(token) &&
                    (ownGuild == null || members.getMember(player.uniqueId, ownGuild.id) != null)
            },
        ) { player.sendMessage(lang.msg("recruitment.feedback.failed")) }
    }
}
