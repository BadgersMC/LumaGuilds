package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.infrastructure.i18n.bedrock

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.PartyService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Party
import net.lumalyte.lg.domain.entities.PartyStatus
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.CustomForm
import org.geysermc.cumulus.form.Form
import java.time.Duration
import java.util.UUID
import java.util.logging.Logger

/**
 * Bedrock Edition party creation menu using Cumulus CustomForm
 * Creates a party with a name and the first guild to invite (REQ-207: parties are always between guilds)
 */
class BedrockPartyCreationMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    logger: Logger,
    dependencies: BedrockMenuDependencies,
) : BaseBedrockMenu(menuNavigator, player, logger, dependencies) {

    private val partyService: PartyService by services.partyService
    private val configService: ConfigService by services.configService
    private val guildRepository: GuildRepository by services.guildRepository
    private val lang: LangService by services.langService

    override fun getForm(): Form {
        if (!partyService.canManageParties(player.uniqueId, guild.id)) {
            return CustomForm.builder()
                .title(lang.bedrock("bedrock.party.creation.title"))
                .label(lang.bedrock("bedrock.party.creation.no_permission"))
                .validResultHandler { _ -> bedrockNavigator.goBack() }
                .closedOrInvalidResultHandler { _, _ -> bedrockNavigator.goBack() }
                .build()
        }

        val config = getBedrockConfig()
        val partyIcon = BedrockFormUtils.createFormImage(config, config.guildSettingsIconUrl, config.guildSettingsIconPath)

        // Check if parties are enabled
        val mainConfig = configService.loadConfig()
        if (!mainConfig.partiesEnabled) {
            return CustomForm.builder()
                .title(lang.bedrock("bedrock.party.creation.title"))
                .label(lang.bedrock("bedrock.party.creation.disabled"))
                .validResultHandler { _ ->
                    bedrockNavigator.goBack()
                }
                .build()
        }

        // Get list of guilds for multi-guild parties
        val allGuilds = guildRepository.getAll().filter { it.id != guild.id }
        val guildNames = allGuilds.map { it.name }

        return CustomForm.builder()
            .title(lang.bedrock("bedrock.party.creation.guild_title", "guild" to guild.name))
            .apply { partyIcon?.let { icon(it) } }
            .label(lang.bedrock("bedrock.party.creation.description"))
            .input(
                lang.bedrock("bedrock.party.creation.name.label"),
                lang.bedrock("bedrock.party.creation.name.placeholder"),
                ""
            )
            .apply {
                if (guildNames.isNotEmpty()) {
                    label(lang.bedrock("bedrock.party.creation.invite_other"))
                    dropdown(
                        lang.bedrock("bedrock.party.creation.select_guild"),
                        listOf(lang.bedrock("bedrock.party.creation.none")) + guildNames
                    )
                }
            }
            .validResultHandler { response ->
                val partyName = response.asInput(1)?.trim() ?: ""

                // Get selected guild if any
                val selectedGuildIndex = if (guildNames.isNotEmpty()) response.asDropdown(3) else 0
                val selectedGuild = if (selectedGuildIndex > 0 && guildNames.isNotEmpty()) {
                    allGuilds.getOrNull(selectedGuildIndex - 1)
                } else null

                handlePartyCreation(partyName, selectedGuild)
            }
            .closedOrInvalidResultHandler { _, _ ->
                bedrockNavigator.goBack()
            }
            .build()
    }

    private fun handlePartyCreation(partyName: String, invitedGuild: Guild?) {
        if (!partyService.canManageParties(player.uniqueId, guild.id)) {
            player.sendMessage(lang.msg("bedrock.party.creation.no_permission"))
            bedrockNavigator.goBack()
            return
        }

        // Validate party name
        if (partyName.length > 32) {
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.name_too_long"))
            bedrockNavigator.goBack()
            return
        }

        // Build guild set
        val guildIds = mutableSetOf(guild.id)
        if (invitedGuild != null) {
            guildIds.add(invitedGuild.id)
        }

        // Validate party name (no spaces allowed)
        if (partyName.contains(" ")) {
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.name_spaces"))
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.name_hint"))
            bedrockNavigator.goBack()
            return
        }

        // Check if we have enough guilds for public party
        if (guildIds.size < 2) {
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.need_guilds"))
            bedrockNavigator.goBack()
            return
        }

        // Create the party
        val partyConfig = configService.loadConfig().party
        val expiresAt = java.time.Instant.now().plus(Duration.ofHours(partyConfig.defaultPartyDurationHours.toLong()))

        val party = Party(
            id = UUID.randomUUID(),
            name = partyName.ifBlank { null },
            guildIds = setOf(guild.id),
            shared = true,
            leaderId = player.uniqueId,
            status = PartyStatus.ACTIVE,
            createdAt = java.time.Instant.now(),
            expiresAt = expiresAt,
            restrictedRoles = null
        )

        val createdParty = partyService.createParty(party)

        if (createdParty != null) {
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.created"))
            if (partyName.isNotBlank()) {
                player.sendMessage(lang.msg("bedrock.party.creation.feedback.name_set", "party" to partyName))
            }
            if (invitedGuild != null) {
                val request = partyService.inviteToParty(createdParty.id, guild.id, invitedGuild.id, player.uniqueId)
                if (request != null) {
                    player.sendMessage(lang.msg("bedrock.party.creation.feedback.invited", "guild" to invitedGuild.name))
                } else {
                    player.sendMessage(lang.msg("menu.party.creation.feedback.invite_failed", "guild" to invitedGuild.name))
                }
            }
            bedrockNavigator.goBack()
        } else {
            player.sendMessage(lang.msg("bedrock.party.creation.feedback.failed"))
            bedrockNavigator.goBack()
        }
    }

    override fun handleResponse(player: Player, response: Any?) {
        // Handled in the form result handler
        onFormResponseReceived()
    }
}
