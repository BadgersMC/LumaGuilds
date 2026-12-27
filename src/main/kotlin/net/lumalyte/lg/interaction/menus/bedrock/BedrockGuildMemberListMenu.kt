package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.utils.GuildPlayerPresence
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.infrastructure.i18n.bedrock
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.interaction.menus.sortMembersByRank
import net.lumalyte.lg.utils.RankNameContent
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.ModalForm
import org.geysermc.cumulus.form.SimpleForm
import org.geysermc.cumulus.util.FormImage
import java.util.UUID
import java.util.logging.Logger

/**
 * Bedrock Edition guild member list menu using Cumulus SimpleForm
 * Displays guild members with player heads and action buttons
 */
class BedrockGuildMemberListMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    logger: Logger,
    dependencies: BedrockMenuDependencies,
) : BaseBedrockMenu(menuNavigator, player, logger, dependencies) {

    private val guildService: GuildService by services.guildService
    private val memberService: MemberService by services.memberService
    private val rankService: RankService by services.rankService
    private val lang: LangService by services.langService
    private val plugin: Plugin by services.plugin
    private var sortByRank = false

    override fun getForm(): Form {
        val config = getBedrockConfig()
        val rawMembers = memberService.getGuildMembers(guild.id)
        val members = if (sortByRank) {
            sortMembersByRank(rawMembers, rankService.listRanks(guild.id), ::getPlayerName)
        } else {
            rawMembers.toList()
        }

        return SimpleForm.builder()
            .title(lang.bedrock("bedrock.member_list.title", "guild" to guild.name))
            .content(createMemberListContent(members))
            .addButtonWithImage(
                config,
                createMemberListText(members),
                config.guildMembersIconUrl,
                config.guildMembersIconPath
            )
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.member_list.button.invite"),
                config.editIconUrl,
                config.editIconPath
            )
            .addButtonWithImage(
                config,
                if (sortByRank) {
                    lang.bedrock("bedrock.member_list.button.sort_default")
                } else {
                    lang.bedrock("bedrock.member_list.button.sort_rank")
                },
                config.editIconUrl,
                config.editIconPath
            )
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.member_list.button.refresh"),
                config.editIconUrl,
                config.editIconPath
            )
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.member_list.button.back"),
                config.backIconUrl,
                config.backIconPath
            )
            .apply {
                if (memberService.getMember(player.uniqueId, guild.id) != null) button("Lifetime roster")
            }
            .validResultHandler { response ->
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (player.isOnline) handleFormResponse(response, members)
                })
            }
            .closedOrInvalidResultHandler { _, _ ->
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (player.isOnline) navigateBack()
                })
            }
            .build()
    }

    private fun createMemberListContent(members: List<Member>): String {
        val memberCount = members.size
        val onlineCount = members.count { member ->
            try {
                GuildPlayerPresence.visible(player.server.getPlayer(member.playerId), player)
            } catch (e: Exception) {
                // Menu operation - catching all exceptions to prevent UI failure
            // Menu operation - catching all exceptions to prevent UI failure
                false
            }
        }

        return lang.bedrock(
            "bedrock.member_list.content",
            "member_count" to memberCount,
            "online_count" to onlineCount
        )
    }

    private fun createMemberListText(members: List<Member>): String {
        if (members.isEmpty()) {
            return lang.bedrock("bedrock.member_list.no_members")
        }

        val memberTexts = members.take(10).map { m ->
            val playerName = getPlayerName(m)
            val onlineStatus = if (isPlayerOnline(m)) {
                lang.bedrock("bedrock.member_list.status.online")
            } else {
                lang.bedrock("bedrock.member_list.status.offline")
            }
            val rank = rankService.getRank(m.rankId)?.name ?: lang.bedrock("bedrock.member_list.unknown")
            lang.bedrock(
                "bedrock.member_list.member_row",
                "status" to onlineStatus,
                "player" to playerName,
                "rank" to RankNameContent.miniMessage(rank),
            )
        }

        val text = memberTexts.joinToString("\n")
        return if (members.size > 10) {
            "$text\n${lang.bedrock("bedrock.member_list.more", "count" to members.size - 10)}"
        } else {
            text
        }
    }


    private fun handleFormResponse(
        response: org.geysermc.cumulus.response.SimpleFormResponse,
        members: List<Member>
    ) {
        try {
            onFormResponseReceived()

            when (response.clickedButtonId()) {
                0 -> handleMemberSelection(members) // Member list button
                1 -> handleInvitePlayer() // Invite button
                2 -> toggleRankSort() // Sort mode button
                3 -> handleRefresh() // Refresh button
                4 -> navigateBack() // Back button
                5 -> if (memberService.getMember(player.uniqueId, guild.id) != null)
                    openMenu(menuFactory.createLifetimeRoster(menuNavigator, player, guild))
            }

        } catch (e: Exception) {
            // Menu operation - catching all exceptions to prevent UI failure
            logger.warning("Error processing guild member list form response: ${e.message}")
            player.sendMessage(lang.msg("bedrock.member_list.error.processing"))
            navigateBack()
        }
    }

    private fun handleMemberSelection(members: List<Member>) {
        if (members.isEmpty()) {
            player.sendMessage(lang.msg("bedrock.member_list.empty"))
            navigateBack()
            return
        }

        val actions = mutableListOf<() -> Unit>()
        var builder = SimpleForm.builder()
            .title(lang.bedrock("bedrock.member_list.select_title", "guild" to guild.name))
            .content(lang.bedrock("bedrock.member_list.select_description"))

        val orderedMembers = if (sortByRank) {
            members
        } else {
            members.sortedBy { getPlayerName(it).lowercase() }
        }

        orderedMembers.forEach { member ->
            val name = getPlayerName(member)
            val rank = rankService.getRank(member.rankId)?.name
                ?: lang.bedrock("bedrock.member_list.unknown")
            builder = builder.button(
                lang.bedrock(
                    "bedrock.member_list.select_member",
                    "player" to name,
                    "rank" to RankNameContent.miniMessage(rank),
                ),
            )
            actions += {
                bedrockNavigator.openMenu(
                    BedrockGuildMemberDetailMenu(menuNavigator, player, guild, member, logger, dependencies = bedrockDependencies)
                )
            }
        }

        builder = builder.button(lang.bedrock("bedrock.member_list.button.back"))
        actions += { reopen() }

        val selectionForm = builder
            .validResultHandler { response ->
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (!player.isOnline) return@Runnable
                    actions.getOrNull(response.clickedButtonId())?.invoke()
                })
            }
            .closedOrInvalidResultHandler { _, _ ->
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (player.isOnline) reopen()
                })
            }
            .build()

        org.geysermc.floodgate.api.FloodgateApi.getInstance().sendForm(player.uniqueId, selectionForm)
    }

    private fun handleInvitePlayer() {
        // Check permissions
        if (!guildService.hasPermission(player.uniqueId, guild.id, RankPermission.MANAGE_MEMBERS)) {
            player.sendMessage(lang.msg("bedrock.member_list.error.permission_denied"))
            return
        }

        // Navigate to invite menu
        val inviteMenu = BedrockGuildInviteMenu(menuNavigator, player, guild, logger, dependencies = bedrockDependencies)
        openMenu(inviteMenu)
    }

    private fun toggleRankSort() {
        sortByRank = !sortByRank
        reopen()
    }

    private fun handleRefresh() {
        // Refresh the form by reopening it
        reopen()
    }

    private fun getPlayerName(member: Member): String {
        return try {
            player.server.getOfflinePlayer(member.playerId).name ?: lang.bedrock("bedrock.member_list.unknown")
        } catch (e: Exception) {
            // Menu operation - catching all exceptions to prevent UI failure
            lang.bedrock("bedrock.member_list.unknown")
        }
    }

    private fun isPlayerOnline(member: Member): Boolean {
        return try {
            GuildPlayerPresence.visible(player.server.getPlayer(member.playerId), player)
        } catch (e: Exception) {
            // Menu operation - catching all exceptions to prevent UI failure
            false
        }
    }

    override fun shouldCacheForm(): Boolean = false

    override fun handleResponse(player: Player, response: Any?) {
        // Response handling is done in the form builder's validResultHandler
        // This method is kept for interface compatibility
        onFormResponseReceived()
    }
}
