package net.lumalyte.lg.interaction.menus.recruitment.join.bedrock

import net.lumalyte.lg.infrastructure.i18n.bedrock

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.LfgJoinResult
import net.lumalyte.lg.application.services.LfgService
import net.lumalyte.lg.application.services.PhysicalCurrencyService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.interaction.menus.bedrock.BaseBedrockMenu
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.SimpleForm
import org.koin.core.component.inject
import java.util.logging.Logger

/**
 * Bedrock Edition menu showing join requirements for a guild via LFG.
 * Displays join fee details and allows the player to confirm joining.
 */
class BedrockJoinRequirementsMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    logger: Logger
) : BaseBedrockMenu(menuNavigator, player, logger) {

    private val lfgService: LfgService by inject()
    private val configService: ConfigService by inject()
    private val physicalCurrencyService: PhysicalCurrencyService by inject()
    private val bankService: BankService by inject()
    private val lang: LangService by inject()

    override fun getForm(): Form {
        val requirement = lfgService.getJoinRequirement(guild)
        val canJoinResult = lfgService.canJoinGuild(player.uniqueId, guild)
        val canJoin = canJoinResult is LfgJoinResult.Success

        val content = buildFormContent(requirement, canJoinResult)

        val builder = SimpleForm.builder()
            .title(lang.bedrock("bedrock.join_requirements.title", "guild" to guild.name))
            .content(content)

        if (canJoin) {
            builder.button(lang.bedrock("bedrock.join_requirements.button.join"))
        }
        builder.button(lang.bedrock("bedrock.join_requirements.button.cancel"))

        return builder
            .validResultHandler { response ->
                onFormResponseReceived()
                val buttonId = response.clickedButtonId()

                if (canJoin && buttonId == 0) {
                    processJoin()
                } else {
                    player.sendMessage(lang.msg("bedrock.join_requirements.feedback.cancelled"))
                    openLfgBrowser()
                }
            }
            .closedOrInvalidResultHandler { _, _ ->
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.cancelled"))
                openLfgBrowser()
            }
            .build()
    }

    private fun buildFormContent(
        requirement: net.lumalyte.lg.domain.values.JoinRequirement?,
        canJoinResult: LfgJoinResult
    ): String {
        val sb = StringBuilder()

        // Guild info section
        val isPeaceful = guild.mode == GuildMode.PEACEFUL
        val modeText = if (isPeaceful) {
            lang.bedrock("bedrock.join_requirements.mode.peaceful")
        } else {
            lang.bedrock("bedrock.join_requirements.mode.hostile")
        }

        sb.appendLine(lang.bedrock("bedrock.join_requirements.guild.header", "guild" to guild.name))
        sb.appendLine(lang.bedrock("bedrock.join_requirements.guild.level", "level" to guild.level))
        sb.appendLine(lang.bedrock("bedrock.join_requirements.guild.mode", "mode" to modeText))
        sb.appendLine()

        // Join requirement section
        if (requirement != null) {
            val playerBalance = if (requirement.isPhysicalCurrency) {
                physicalCurrencyService.calculatePlayerInventoryValue(player.uniqueId)
            } else {
                bankService.getPlayerBalance(player.uniqueId)
            }

            val hasEnough = playerBalance >= requirement.amount
            val currencyDisplayName = formatCurrencyName(requirement.currencyName)

            sb.appendLine(lang.bedrock("bedrock.join_requirements.fee.header"))
            sb.appendLine(lang.bedrock("bedrock.join_requirements.fee.required", "amount" to requirement.amount, "currency" to currencyDisplayName))
            sb.appendLine(lang.bedrock("bedrock.join_requirements.fee.balance", "balance" to playerBalance, "currency" to currencyDisplayName))
            sb.appendLine()

            if (hasEnough) {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.fee.sufficient"))
            } else {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.fee.insufficient"))
            }
        } else {
            sb.appendLine(lang.bedrock("bedrock.join_requirements.no_fee.title"))
            sb.appendLine(lang.bedrock("bedrock.join_requirements.no_fee.description"))
        }

        // Status section
        sb.appendLine()
        when (canJoinResult) {
            is LfgJoinResult.PaymentRejected, is LfgJoinResult.PaymentRefunded, is LfgJoinResult.PaymentUncertain ->
                sb.appendLine(paymentStatus(canJoinResult))
            is LfgJoinResult.Success -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.ready"))
            }
            is LfgJoinResult.InsufficientFunds -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.insufficient", "required" to canJoinResult.required, "currency" to canJoinResult.currencyType))
            }
            is LfgJoinResult.GuildFull -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.full"))
            }
            is LfgJoinResult.AlreadyInGuild -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.already_in_guild"))
            }
            is LfgJoinResult.VaultUnavailable -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.vault_unavailable"))
            }
            is LfgJoinResult.Error -> {
                sb.appendLine(lang.bedrock("bedrock.join_requirements.status.error", "error" to canJoinResult.message))
            }
        }

        return sb.toString()
    }

    private fun paymentStatus(result: LfgJoinResult): String {
        val message = net.lumalyte.lg.interaction.menus.recruitment.feedback.recruitmentAdmissionFeedback(lang, result)
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(message)
    }

    private fun processJoin() {
        val result = lfgService.joinGuild(player.uniqueId, guild)

        when (result) {
            is LfgJoinResult.PaymentRejected, is LfgJoinResult.PaymentRefunded, is LfgJoinResult.PaymentUncertain -> {
                player.sendMessage(net.lumalyte.lg.interaction.menus.recruitment.feedback.recruitmentAdmissionFeedback(lang, result))
                openLfgBrowser()
            }
            is LfgJoinResult.Success -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.success", "guild" to guild.name))
                player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f)
                bedrockNavigator.openMenu(
                    menuFactory.createGuildControlPanelMenu(menuNavigator, player, guild)
                )
            }
            is LfgJoinResult.InsufficientFunds -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.insufficient", "required" to result.required, "currency" to result.currencyType, "current" to result.current))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                openLfgBrowser()
            }
            is LfgJoinResult.GuildFull -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.full"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                openLfgBrowser()
            }
            is LfgJoinResult.AlreadyInGuild -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.already_member"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                openLfgBrowser()
            }
            is LfgJoinResult.VaultUnavailable -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.vault_unavailable"))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                openLfgBrowser()
            }
            is LfgJoinResult.Error -> {
                player.sendMessage(lang.msg("bedrock.join_requirements.feedback.error", "error" to result.message))
                player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f)
                openLfgBrowser()
            }
        }
    }

    private fun formatCurrencyName(name: String): String {
        return name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
    }

    private fun openLfgBrowser() {
        bedrockNavigator.openMenu(menuFactory.createLfgBrowserMenu(menuNavigator, player))
    }

    override fun handleResponse(player: Player, response: Any?) {
        // Response handling is done in the form builder's validResultHandler
    }
}
