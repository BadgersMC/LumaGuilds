package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.utils.GuildPlayerPresence

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildRecruitmentPermissions
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.i18n.bedrock
import net.lumalyte.lg.infrastructure.services.GuildInvitationManager
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.SimpleForm
import java.util.logging.Logger

/**
 * Bedrock Edition guild invite confirmation menu using Cumulus SimpleForm
 */
@Suppress("StringLiteralDuplication") // LocaleContractTest requires literal argument names at each translation call.
class BedrockGuildInviteConfirmationMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    private val targetPlayer: Player,
    logger: Logger,
    dependencies: BedrockMenuDependencies,
) : BaseBedrockMenu(menuNavigator, player, logger, dependencies) {
    private val guildService: GuildService by services.guildService
    private val memberService: MemberService by services.memberService
    private val lang: LangService by services.langService
    private val plugin: Plugin by services.plugin

    override fun getForm(): Form {
        return SimpleForm.builder()
            .title(lang.bedrock("bedrock.invite_confirmation.title"))
            .content(
                lang.bedrock(
                    "bedrock.invite_confirmation.content",
                    "guild" to guild.name,
                    "player" to targetPlayer.name,
                ),
            )
            .button(lang.bedrock("bedrock.invite_confirmation.button.send"))
            .button(lang.bedrock("bedrock.invite_confirmation.button.cancel"))
            .validResultHandler { response ->
                Bukkit.getScheduler().runTask(
                    plugin,
                    Runnable {
                        if (player.isOnline) {
                            onFormResponseReceived()
                            when (response.clickedButtonId()) {
                                0 -> sendInvite()
                                1 ->
                                    bedrockNavigator.createBackHandler {
                                        player.sendMessage(lang.msg("bedrock.invite_confirmation.feedback.cancelled"))
                                    }.run()
                            }
                        }
                    },
                )
            }
            .closedOrInvalidResultHandler(
                bedrockNavigator.createBackHandler {
                    player.sendMessage(lang.msg("bedrock.invite_confirmation.feedback.cancelled"))
                },
            )
            .build()
    }

    private fun sendInvite() {
        if (!GuildPlayerPresence.visible(targetPlayer, player)) {
            player.sendMessage(lang.msg("command.migrated.guild.invite.player_is_not_online", "target_player_name" to targetPlayer.name))
            return
        }
        val currentGuild = guildService.getGuild(guild.id)
        if (currentGuild == null ||
            !GuildRecruitmentPermissions.canInvite(memberService, player.uniqueId, guild.id)
        ) {
            player.sendMessage(lang.msg("command.migrated.guild.invite.you_don_t_have_permission_to_invite"))
            return
        }
        // Check if player is already in a guild
        if (memberService.isPlayerInGuild(targetPlayer.uniqueId, guild.id)) {
            player.sendMessage(
                lang.msg("bedrock.invite_confirmation.feedback.already_member", "player" to targetPlayer.name),
            )
            menuNavigator.openMenu(menuFactory.createGuildInviteMenu(menuNavigator, player, guild))
            return
        }

        val result =
            GuildInvitationManager.sendInvite(
                guildId = guild.id,
                guildName = currentGuild.name,
                invitedPlayerId = targetPlayer.uniqueId,
                inviterPlayerId = player.uniqueId,
                inviterName = player.name,
            )
        when (result) {
            GuildInvitationManager.Result.UNAVAILABLE -> {
                player.sendMessage(lang.msg("bedrock.invite_confirmation.feedback.unavailable"))
                return
            }
            GuildInvitationManager.Result.SAVE_FAILED -> {
                player.sendMessage(lang.msg("bedrock.invite_confirmation.feedback.failed"))
                return
            }
            GuildInvitationManager.Result.SENT -> Unit
        }

        // Send invitation message
        player.sendMessage(lang.msg("bedrock.invite_confirmation.feedback.sent", "player" to targetPlayer.name))
        player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.5f)

        targetPlayer.sendMessage(lang.msg("menu.common.blank"))
        targetPlayer.sendMessage(lang.msg("bedrock.invite_confirmation.notification.title"))
        targetPlayer.sendMessage(
            lang.msg(
                "bedrock.invite_confirmation.notification.invited",
                "player" to player.name,
                "guild" to currentGuild.name,
            ),
        )
        targetPlayer.sendMessage(lang.msg("menu.common.blank"))
        targetPlayer.sendMessage(lang.msg("bedrock.invite_confirmation.notification.accept", "guild" to currentGuild.name))
        targetPlayer.sendMessage(lang.msg("bedrock.invite_confirmation.notification.decline", "guild" to currentGuild.name))
        targetPlayer.sendMessage(lang.msg("menu.common.blank"))
        targetPlayer.playSound(targetPlayer.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f)

        // Return to member management menu
        bedrockNavigator.goBack()
    }

    override fun handleResponse(player: Player, response: Any?) {
        // Response handling is done in the form builder's validResultHandler
        // This method is kept for interface compatibility
    }
}
