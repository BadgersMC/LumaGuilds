package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.domain.values.PrestigeNumeral
import net.lumalyte.lg.infrastructure.i18n.bedrock
import net.lumalyte.lg.infrastructure.i18n.rewardStatusText

import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.ProgressionService
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.application.services.GuildRewardPurchaseService
import net.lumalyte.lg.application.services.GuildPrestigeService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.rewards.GuildRewardRead
import net.lumalyte.lg.domain.rewards.RewardOfferStatus
import net.lumalyte.lg.interaction.menus.MenuNavigator
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.CustomForm
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.SimpleForm
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.logging.Logger

/**
 * Bedrock Edition guild progression info menu using Cumulus CustomForm
 * Displays comprehensive guild level, experience, perks, and benefits information
 */
class BedrockGuildProgressionInfoMenu(
    menuNavigator: MenuNavigator,
    player: Player,
    private val guild: Guild,
    logger: Logger,
    private val adminOverrideService: AdminOverrideService? = null,
    dependencies: BedrockMenuDependencies,
    private val sourceDetails: Boolean = false,
) : BaseBedrockMenu(menuNavigator, player, logger, dependencies) {

    private val progressionService: ProgressionService by services.progressionService
    private val progressionRepository: ProgressionRepository by services.progressionRepository
    private val lang: LangService by services.langService
    private val purchases: GuildRewardPurchaseService by services.guildRewardPurchaseService
    private val prestige: GuildPrestigeService by services.guildPrestigeService
    private val members: MemberService by services.memberService
    private val serverPlugin: Plugin by services.plugin

    private fun isScopedInspector(): Boolean {
        val isMember = members.getMember(player.uniqueId, guild.id) != null
        return !isMember && adminOverrideService?.getViewedGuild(player.uniqueId) == guild.id
    }

    private fun readOnlyProgression(): Form {
        return CustomForm.builder()
            .title(lang.bedrock("bedrock.progression.title", "guild" to guild.name))
            .label(createLevelAndExperienceSection())
            .label(createSourceUsageSection())
            .label(createBenefitsSection())
            .label(createActivitySection())
            .build()
    }

    override fun getForm(): Form {
        if (sourceDetails) {
            // The shortcut owns a standalone form. A late response must not close a newer menu.
            val token = menuNavigator.currentNavigationToken()
            val respond = responseForCurrentOpening()
            fun finish() {
                Bukkit.getScheduler().runTask(serverPlugin, Runnable {
                    if (menuNavigator.isNavigationCurrent(token)) respond()
                })
            }
            val content = if (members.getMember(player.uniqueId, guild.id) != null) createSourceUsageSection()
                else lang.bedrock("menu.guild_progression.feedback.no_access")
            return CustomForm.builder()
                .title(lang.bedrock("guild_dialogs.progression.sources"))
                .label(content)
                .validResultHandler { finish() }
                .closedOrInvalidResultHandler { _, _ -> finish() }
                .build()
        }
        if (isScopedInspector()) return readOnlyProgression()
        when (val rewards = progressionService.getRewardState(guild.id)) {
            GuildRewardRead.Unavailable -> return CustomForm.builder()
                .title(lang.bedrock("chronicle.title"))
                .label(lang.bedrock("chapter_two_rewards.unavailable")).build()
            is GuildRewardRead.Available -> return rewardCatalog(rewards)
            GuildRewardRead.Disabled -> Unit
        }
        val config = getBedrockConfig()
        val progressionIcon = BedrockFormUtils.createFormImage(config, config.guildSettingsIconUrl, config.guildSettingsIconPath)

        return CustomForm.builder()
            .title(lang.bedrock("bedrock.progression.title", "guild" to guild.name))
            .apply { progressionIcon?.let { icon(it) } }
            .label(lang.bedrock("bedrock.progression.description"))
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.level")))
            .label(createLevelAndExperienceSection())
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.sources")))
            .label(createSourceUsageSection())
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.unlocked")))
            .label(createUnlockedPerksSection())
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.available")))
            .label(createAvailablePerksSection())
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.benefits")))
            .label(createBenefitsSection())
            .label(createSectionHeader(lang.bedrock("bedrock.progression.header.activity")))
            .label(createActivitySection())
            .toggle(lang.bedrock("quest_discovery.menu_name"), false)
            .validResultHandler { response ->
                Bukkit.getScheduler().runTask(serverPlugin, Runnable {
                    onFormResponseReceived()
                    if (response.asToggle(13)) openQuests() else bedrockNavigator.goBack()
                })
            }
            .closedOrInvalidResultHandler { _, _ ->
                bedrockNavigator.goBack()
            }
            .build()
    }

    private fun openQuests() {
        if (!player.isOnline) return
        if (members.getMember(player.uniqueId, guild.id) == null ||
            !player.hasPermission("lumaguilds.guild.quests")) {
            player.sendMessage(lang.msg("quest_discovery.denied"))
            return
        }
        bedrockNavigator.openMenu(menuFactory.createGuildQuestsMenu(menuNavigator, player, guild))
    }

    private fun rewardCatalog(rewards: GuildRewardRead.Available): Form {
        if (members.getMember(player.uniqueId, guild.id) == null) return CustomForm.builder()
            .title(lang.bedrock("chronicle.title"))
            .label(lang.bedrock("chapter_two_rewards.purchase.unauthorized")).build()
        val offers = rewards.entitlements.offers.toList()
        return SimpleForm.builder()
            .title(lang.bedrock("chronicle.title"))
            .content(listOf(createLevelAndExperienceSection(), createSourceUsageSection(),
                lang.bedrock("chapter_two_rewards.explanation"),
                lang.bedrock("chapter_two_rewards.capacity_bank", "capacity" to rewards.entitlements.bankCapacity),
                lang.bedrock("chapter_two_rewards.capacity_home_member", "homes" to rewards.entitlements.homeCapacity, "members" to net.lumalyte.lg.interaction.menus.memberCapacityShown(guild.id, rewards.entitlements.memberCapacity, services.memberService.value)),
                lang.bedrock("chapter_two_rewards.multipliers", "cooldown" to rewards.entitlements.homeCooldownMultiplier, "fee" to rewards.entitlements.withdrawalFeeMultiplier)
            ).joinToString("\n"))
            .apply { offers.forEach { offer -> button((listOf(
                lang.bedrock("chapter_two_rewards.name", "reward" to offer.reward.name),
                lang.bedrock("chapter_two_rewards.level_price", "level" to offer.reward.level, "price" to offer.reward.price),
                lang.rewardStatusText(offer.status)) +
                if (offer.status == RewardOfferStatus.AVAILABLE) listOf(lang.bedrock("chapter_two_rewards.purchase.select"))
                else emptyList()).joinToString("\n")) } }
            .button(prestigeButtonLabel())
            .button(lang.bedrock("hall.display.title"))
            .button(lang.bedrock("quest_discovery.menu_name"))
            .button(lang.bedrock("chapter_two_rewards.back"))
            .validResultHandler { response ->
                val index = response.clickedButtonId()
                Bukkit.getScheduler().runTask(serverPlugin, Runnable {
                    onFormResponseReceived()
                    if (!player.isOnline) return@Runnable
                    val offer = offers.getOrNull(index)
                    if (offer != null) {
                        if (offer.status != RewardOfferStatus.AVAILABLE) {
                            open()
                            return@Runnable
                        }
                        val quote = purchases.quote(player.uniqueId, guild.id, offer.reward.id)
                        if (quote == null) {
                            player.sendMessage(lang.msg("chapter_two_rewards.purchase.no_quote"))
                            open()
                        } else {
                            BedrockRewardPurchaseMenu(
                                menuNavigator, player, quote, offer.reward.name, ::open, logger,
                                dependencies = bedrockDependencies,
                            ).open()
                        }
                        return@Runnable
                    }
                    if (index == offers.size) {
                        bedrockNavigator.openMenu(
                            BedrockPrestigeSelectionMenu(menuNavigator, player, guild, logger, dependencies = bedrockDependencies)
                        )
                    } else if (index == offers.size + 1) {
                        bedrockNavigator.openMenu(BedrockHallDisplayMenu(menuNavigator, player, guild, logger, bedrockDependencies))
                    } else if (index == offers.size + 2) {
                        openQuests()
                    } else {
                        bedrockNavigator.goBack()
                    }
                })
            }
            .closedOrInvalidResultHandler { _, _ ->
                Bukkit.getScheduler().runTask(serverPlugin, Runnable {
                    onFormResponseReceived()
                    if (player.isOnline) bedrockNavigator.goBack()
                })
            }.build()
    }

    private fun prestigeButtonLabel(): String {
        val overview = prestige.overview(guild.id)
        val state = when {
            overview == null -> lang.bedrock("menu.guild_progression.prestige.state.unavailable")
            !overview.enabled -> lang.bedrock("menu.guild_progression.prestige.state.disabled")
            overview.prestigeCount >= overview.maxPrestigeCount -> lang.bedrock(
                "menu.guild_progression.prestige.state.maximum",
                "count" to PrestigeNumeral.of(overview.prestigeCount), "max" to PrestigeNumeral.of(overview.maxPrestigeCount)
            )
            overview.currentLevel < 100 -> lang.bedrock(
                "menu.guild_progression.prestige.state.level", "level" to overview.currentLevel
            )
            overview.choices.isEmpty() -> lang.bedrock("menu.guild_progression.prestige.state.no_choices")
            else -> lang.bedrock(
                "menu.guild_progression.prestige.state.ready",
                "count" to PrestigeNumeral.of(overview.prestigeCount), "max" to PrestigeNumeral.of(overview.maxPrestigeCount),
                "fee" to (overview.nextFee ?: 0L), "choices" to overview.choices.size
            )
        }
        val lines = mutableListOf(
            lang.bedrock("menu.guild_progression.prestige.name"),
            lang.bedrock("menu.guild_progression.prestige.rewards"),
            state
        )
        if (overview != null && overview.enabled && overview.currentLevel == 100 &&
            overview.prestigeCount < overview.maxPrestigeCount && overview.choices.isNotEmpty()
        ) lines += lang.bedrock("menu.guild_progression.prestige.action")
        return lines.joinToString("\n")
    }
    private fun createSectionHeader(title: String): String {
        return lang.bedrock("bedrock.progression.header.format", "title" to title)
    }

    private fun createLevelAndExperienceSection(): String {
        val progression = progressionRepository.getGuildProgression(guild.id)
        val currentLevel = progression?.currentLevel ?: guild.level
        val totalExperience = progression?.totalExperience ?: 0
        val experienceThisLevel = progression?.experienceThisLevel ?: 0
        val experienceForNextLevel = progression?.experienceForNextLevel ?: progressionService.getExperienceForNextLevel(currentLevel)

        val progressPercent = if (experienceForNextLevel > 0) {
            (experienceThisLevel.toDouble() / experienceForNextLevel.toDouble() * 100).toInt()
        } else {
            100
        }

        return when {
            progressPercent >= 75 -> lang.bedrock(
                "bedrock.progression.level.green",
                "level" to currentLevel,
                "total_experience" to totalExperience,
                "level_experience" to experienceThisLevel,
                "next_experience" to experienceForNextLevel,
                "progress" to progressPercent
            )
            progressPercent >= 50 -> lang.bedrock(
                "bedrock.progression.level.yellow",
                "level" to currentLevel,
                "total_experience" to totalExperience,
                "level_experience" to experienceThisLevel,
                "next_experience" to experienceForNextLevel,
                "progress" to progressPercent
            )
            progressPercent >= 25 -> lang.bedrock(
                "bedrock.progression.level.gold",
                "level" to currentLevel,
                "total_experience" to totalExperience,
                "level_experience" to experienceThisLevel,
                "next_experience" to experienceForNextLevel,
                "progress" to progressPercent
            )
            else -> lang.bedrock(
                "bedrock.progression.level.red",
                "level" to currentLevel,
                "total_experience" to totalExperience,
                "level_experience" to experienceThisLevel,
                "next_experience" to experienceForNextLevel,
                "progress" to progressPercent
            )
        }
    }

    private fun createUnlockedPerksSection(): String {
        val unlockedPerks = progressionService.getUnlockedPerks(guild.id)

        if (unlockedPerks.isEmpty()) {
            return lang.bedrock("bedrock.progression.perks.none")
        }

        val perkList = unlockedPerks.joinToString("\n") {
            lang.bedrock("bedrock.progression.perks.unlocked_row", "perk" to getLocalizedPerkName(it))
        }
        return perkList
    }

    private fun createSourceUsageSection(): String {
        val views = progressionService.getSourceUsage(guild.id)
            .filter { it.source != net.lumalyte.lg.domain.values.ExperienceSource.ADMIN_BONUS }
        if (views.isEmpty()) return lang.bedrock("bedrock.progression.sources.none")
        return views.joinToString("\n") { view ->
            val source = view.pool.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
            if (view.capXp == null) {
                lang.bedrock(
                    "bedrock.progression.sources.unlimited",
                    "source" to source,
                )
            } else {
                lang.bedrock(
                    "bedrock.progression.sources.capped",
                    "source" to source,
                    "used" to view.awardedXp,
                    "cap" to view.capXp,
                    "remaining" to (view.remainingXp ?: 0),
                )
            }
        }
    }

    private fun createAvailablePerksSection(): String {
        val nextLevel = (progressionRepository.getGuildProgression(guild.id)?.currentLevel ?: guild.level) + 1
        val nextLevelPerks = progressionService.getPerksForLevel(nextLevel)

        if (nextLevelPerks.isEmpty()) {
            return lang.bedrock("bedrock.progression.perks.more")
        }

        val perkList = nextLevelPerks.joinToString("\n") {
            lang.bedrock("bedrock.progression.perks.available_row", "perk" to getLocalizedPerkName(it))
        }
        return lang.bedrock("bedrock.progression.perks.next_level", "level" to nextLevel, "perks" to perkList)
    }

    private fun createBenefitsSection(): String {
        val maxClaimBlocks = progressionService.getMaxClaimBlocks(guild.id)
        val maxHomes = progressionService.getMaxHomes(guild.id)
        val bankInterestRate = progressionService.getBankInterestRate(guild.id)

        val claims = if (maxClaimBlocks >= Int.MAX_VALUE) {
            lang.bedrock("bedrock.progression.benefits.unlimited")
        } else {
            maxClaimBlocks.toString()
        }
        return lang.bedrock(
            "bedrock.progression.benefits.summary",
            "claims" to claims,
            "homes" to maxHomes,
            "interest" to (bankInterestRate * 100).toInt()
        )
    }

    private fun createActivitySection(): String {
        // Calculate this week's activity
        val weekStart = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(7, ChronoUnit.DAYS)
        val weekEnd = Instant.now()

        val activityScore = progressionService.calculateWeeklyActivityScore(guild.id, weekStart, weekEnd)
        val percentile = progressionService.getActivityPercentile(guild.id, net.lumalyte.lg.application.services.ActivityPeriod.WEEKLY)

        return lang.bedrock(
            "bedrock.progression.activity.summary",
            "activity_score" to activityScore,
            "percentile" to percentile.toInt()
        )
    }

    private fun getLocalizedPerkName(perk: net.lumalyte.lg.domain.values.PerkType): String {
        return when (perk) {
            // Claim perks
            net.lumalyte.lg.domain.values.PerkType.INCREASED_CLAIM_BLOCKS -> lang.bedrock("bedrock.progression.perk.increased_claim_blocks")
            net.lumalyte.lg.domain.values.PerkType.INCREASED_CLAIM_COUNT -> lang.bedrock("bedrock.progression.perk.increased_claim_count")
            net.lumalyte.lg.domain.values.PerkType.FASTER_CLAIM_REGEN -> lang.bedrock("bedrock.progression.perk.faster_claim_regen")

            // Bank perks
            net.lumalyte.lg.domain.values.PerkType.HIGHER_BANK_BALANCE -> lang.bedrock("bedrock.progression.perk.higher_bank_balance")
            net.lumalyte.lg.domain.values.PerkType.BANK_INTEREST -> lang.bedrock("bedrock.progression.perk.bank_interest")
            net.lumalyte.lg.domain.values.PerkType.INCREASED_BANK_LIMIT -> lang.bedrock("bedrock.progression.perk.increased_bank_limit")
            net.lumalyte.lg.domain.values.PerkType.REDUCED_WITHDRAWAL_FEES -> lang.bedrock("bedrock.progression.perk.reduced_withdrawal_fees")

            // Home perks
            net.lumalyte.lg.domain.values.PerkType.ADDITIONAL_HOMES -> lang.bedrock("bedrock.progression.perk.additional_homes")
            net.lumalyte.lg.domain.values.PerkType.TELEPORT_COOLDOWN_REDUCTION -> lang.bedrock("bedrock.progression.perk.teleport_cooldown_reduction")
            net.lumalyte.lg.domain.values.PerkType.HOME_TELEPORT_SOUND_EFFECTS -> lang.bedrock("bedrock.progression.perk.home_teleport_sound_effects")

            // Audio/Visual perks
            net.lumalyte.lg.domain.values.PerkType.SPECIAL_PARTICLES -> lang.bedrock("bedrock.progression.perk.special_particles")
            net.lumalyte.lg.domain.values.PerkType.ANNOUNCEMENT_SOUND_EFFECTS -> lang.bedrock("bedrock.progression.perk.announcement_sound_effects")
            net.lumalyte.lg.domain.values.PerkType.WAR_DECLARATION_SOUND_EFFECTS -> lang.bedrock("bedrock.progression.perk.war_declaration_sound_effects")
            net.lumalyte.lg.domain.values.PerkType.ALLY_HOME_ACCESS -> lang.bedrock("bedrock.progression.perk.ally_home_access")
        }
    }

    override fun handleResponse(player: Player, response: Any?) {
        // Handled in the form result handler
        onFormResponseReceived()
    }
}
