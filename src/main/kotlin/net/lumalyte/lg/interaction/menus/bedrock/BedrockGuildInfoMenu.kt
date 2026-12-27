package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.utils.GuildPlayerPresence
import net.lumalyte.lg.application.services.GuildInfoPrestige
import net.lumalyte.lg.domain.values.PrestigeNumeral
import net.lumalyte.lg.infrastructure.i18n.bedrock

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.RelationType
import net.lumalyte.lg.interaction.menus.GuildInfoRelationResolver
import net.lumalyte.lg.interaction.menus.MenuNavigator
import net.lumalyte.lg.utils.GuildDescriptionContent
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.SimpleForm
import org.geysermc.cumulus.form.Form
import java.time.format.DateTimeFormatter
import java.util.logging.Logger

/**
 * Bedrock Edition guild information menu using Cumulus SimpleForm.
 * Displays guild details plus expandable ally/enemy browsers.
 */
class BedrockGuildInfoMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    logger: Logger,
    dependencies: BedrockMenuDependencies,
) : BaseBedrockMenu(menuNavigator, player, logger, dependencies) {

    private val guildService: GuildService by services.guildService
    private val memberService: MemberService by services.memberService
    private val relationService: RelationService by services.relationService
    private val warService: net.lumalyte.lg.application.services.WarService by services.warService
    private val lang: LangService by services.langService
    private val prestigeHistory: net.lumalyte.lg.application.persistence.PrestigeHistory by services.prestigeHistory

    override fun getForm(): Form {
        val config = getBedrockConfig()
        val relations = relationService.getGuildRelations(guild.id)
        val allies = GuildInfoRelationResolver.resolve(
            guild.id,
            RelationType.ALLY,
            relations,
            guildService::getGuild,
        )
        val enemies = GuildInfoRelationResolver.resolve(
            guild.id,
            RelationType.ENEMY,
            relations,
            guildService::getGuild,
        )

        val prestige = GuildInfoPrestige.of(prestigeHistory, guild.id)
        val content = listOf(
            lang.bedrock("bedrock.info.description"),
            createSectionHeader(lang.bedrock("bedrock.info.header.overview")),
            createOverviewSection(prestige),
            createSectionHeader(lang.bedrock("bedrock.info.header.prestige")),
            createPrestigeSection(prestige),
            createSectionHeader(lang.bedrock("bedrock.info.header.members")),
            createMembersSection(),
            createSectionHeader(lang.bedrock("bedrock.info.header.relations")),
            createRelationsSection(allies.map { it.guild.name }, enemies.map { it.guild.name }),
            createSectionHeader(lang.bedrock("bedrock.info.header.wars")),
            createWarSection(),
            createSectionHeader(lang.bedrock("guild_page.card.facts_header")),
            createFactsSection(),
        ).joinToString("\n\n")

        return SimpleForm.builder()
            .title(lang.bedrock("bedrock.info.title", "guild" to guild.name))
            .content(content)
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.info.button.allies", "count" to allies.size),
                config.guildMembersIconUrl,
                config.guildMembersIconPath,
            )
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.info.button.enemies", "count" to enemies.size),
                config.cancelIconUrl,
                config.cancelIconPath,
            )
            .addButtonWithImage(
                config,
                lang.bedrock("bedrock.info.button.back"),
                config.backIconUrl,
                config.backIconPath,
            )
            .validResultHandler { response ->
                onFormResponseReceived()
                when (response.clickedButtonId()) {
                    0 -> openMenu(
                        menuFactory.createGuildRelationBrowserMenu(
                            menuNavigator,
                            player,
                            guild,
                            RelationType.ALLY,
                        )
                    )
                    1 -> openMenu(
                        menuFactory.createGuildRelationBrowserMenu(
                            menuNavigator,
                            player,
                            guild,
                            RelationType.ENEMY,
                        )
                    )
                    2 -> navigateBack()
                }
            }
            .closedOrInvalidResultHandler { _, _ -> navigateBack() }
            .build()
    }

    private fun createSectionHeader(title: String): String {
        return lang.bedrock("bedrock.info.header.format", "title" to title)
    }

    private fun createPrestigeSection(prestige: GuildInfoPrestige): String = when (prestige) {
        GuildInfoPrestige.None -> lang.bedrock("bedrock.info.prestige.none")
        GuildInfoPrestige.Unavailable -> lang.bedrock("bedrock.info.prestige.unavailable")
        is GuildInfoPrestige.Prestiged -> {
            val formatter = DateTimeFormatter.ofPattern(lang.raw("bedrock.info.date_format"))
            (listOf(lang.bedrock("bedrock.info.prestige.current", "tier" to PrestigeNumeral.of(prestige.current))) +
                prestige.entries.map { entry ->
                    val tier = PrestigeNumeral.of(entry.tier)
                    val date = formatter.format(entry.appliedAt.atZone(java.time.ZoneId.systemDefault()))
                    if (entry.serverFirst) {
                        lang.bedrock("bedrock.info.prestige.entry_first", "tier" to tier, "date" to date)
                    } else {
                        lang.bedrock("bedrock.info.prestige.entry", "tier" to tier, "date" to date)
                    }
                }).joinToString("\n")
        }
    }

    private fun createOverviewSection(prestige: GuildInfoPrestige): String {
        val formatter = DateTimeFormatter.ofPattern(lang.raw("bedrock.info.date_format"))
        val foundedDate = formatter.format(guild.createdAt.atZone(java.time.ZoneId.systemDefault()))

        val description = guild.description
            ?.takeIf { it.isNotBlank() }
            ?.let(GuildDescriptionContent::plainText)
            ?: lang.bedrock("bedrock.info.value.no_description")
        val tag = guildService.getTag(guild.id) ?: lang.bedrock("bedrock.info.value.no_tag")
        val emoji = guildService.getEmoji(guild.id) ?: lang.bedrock("bedrock.info.value.no_emoji")

        // REQ-290: no guild mode line; modes are removed.
        return lang.bedrock(
            "bedrock.info.overview.basic",
            "guild" to guild.name,
            "level" to prestige.displayedLevel(guild.level),
            "emoji" to emoji,
            "description" to description,
            "tag" to tag,
            "founded" to foundedDate
        )
    }

    /** REQ-195: the same Yes/No lines as the Java guild card. */
    private fun createFactsSection(): String {
        val shop = runCatching {
            org.bukkit.Bukkit.getServicesManager().load(net.lumalyte.lg.api.GuildShopLookup::class.java)?.ownsShop(guild.id)
        }.getOrNull()
        val facts = net.lumalyte.lg.domain.values.GuildCardFacts(
            home = guild.homes.homeNames.isNotEmpty(),
            banner = guild.banner != null,
            vault = guild.vaultChestLocation != null && guild.vaultStatus == net.lumalyte.lg.domain.entities.VaultStatus.AVAILABLE,
            shop = shop,
        )
        return facts.lines().joinToString("\n") { (fact, value) ->
            net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(net.lumalyte.lg.interaction.menus.guild.GuildPageText.fact(lang, fact, value))
        }
    }

    private fun createMembersSection(): String {
        val members = memberService.getGuildMembers(guild.id)
        val totalMembers = members.size
        val onlineMembers = members.count { member ->
            try {
                GuildPlayerPresence.visible(player.server.getPlayer(member.playerId), player)
            } catch (e: Exception) {
                // Menu operation - catching all exceptions to prevent UI failure
            // Menu operation - catching all exceptions to prevent UI failure
                false
            }
        }

        return lang.bedrock("bedrock.info.members", "total" to totalMembers, "online" to onlineMembers)
    }

    private fun createRelationsSection(allies: List<String>, enemies: List<String>): String {
        val none = lang.bedrock("bedrock.info.value.no_relations")
        return lang.bedrock(
            "bedrock.info.relations",
            "allies" to allies.take(3).joinToString(", ").ifEmpty { none },
            "enemies" to enemies.take(3).joinToString(", ").ifEmpty { none },
        )
    }

    private fun createWarSection(): String {
        val activeWars = warService.getWarsForGuild(guild.id).filter { it.isActive }
        if (activeWars.isEmpty()) return lang.bedrock("bedrock.info.wars.none")
        return activeWars.joinToString("\n") { war ->
            val target = warService.killTargetFor(war)
            val opponentId = if (war.declaringGuildId == guild.id) war.defendingGuildId else war.declaringGuildId
            val opponent = guildService.getGuild(opponentId)?.name ?: opponentId.toString().take(8)
            val stats = warService.getWarStats(war.id)
            val kills = if (war.declaringGuildId == guild.id) stats.declaringGuildKills else stats.defendingGuildKills
            lang.bedrock(
                "bedrock.info.wars.entry",
                "opponent" to opponent,
                "kills" to kills,
                "target" to target,
            )
        }
    }

    override fun handleResponse(player: Player, response: Any?) {
        // This is a read-only information menu, just close it
        onFormResponseReceived()
    }
}
