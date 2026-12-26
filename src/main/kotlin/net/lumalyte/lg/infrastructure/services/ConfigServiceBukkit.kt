package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.config.*
import net.lumalyte.lg.domain.entities.MAX_EMOJI_PERMISSION_LENGTH
import net.lumalyte.lg.domain.values.CapPeriod
import net.lumalyte.lg.domain.values.ExperiencePolicy
import net.lumalyte.lg.domain.values.ExperienceSource
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.Material
import org.bukkit.entity.EntityType
import org.slf4j.LoggerFactory
import java.util.Locale

class ConfigServiceBukkit(private val configProvider: () -> FileConfiguration): ConfigService {
    constructor(config: FileConfiguration) : this({ config })

    private val config: FileConfiguration get() = configProvider()
    private val logger = LoggerFactory.getLogger(ConfigServiceBukkit::class.java)

    override fun loadConfig(): MainConfig {
        return MainConfig(
            databaseType = config.getString("database_type", "sqlite") ?: "sqlite",
            mariadb = loadMariaDBConfig(),
            claimsEnabled = config.getBoolean("claims_enabled", true),
            partiesEnabled = config.getBoolean("parties_enabled", true),
            claimLimit = config.getInt("claim_limit"),
            claimBlockLimit = config.getInt("claim_block_limit"),
            initialClaimSize = config.getInt("initial_claim_size"),
            minimumPartitionSize = config.getInt("minimum_partition_size"),
            distanceBetweenClaims = config.getInt("distance_between_claims"),
            visualiserHideDelayPeriod = config.getDouble("visualiser_hide_delay_period"),
            visualiserRefreshPeriod = config.getDouble("visualiser_refresh_period"),
            rightClickHarvest = config.getBoolean("right_click_harvest"),
            pluginLanguage = config.getString("plugin_language") ?: "EN",
            customClaimToolModelId = config.getInt("custom_claim_tool_model_id"),
            customMoveToolModelId = config.getInt("custom_move_tool_model_id"),
            guild = loadGuildConfig(),
            teamRolePermissions = loadTeamRolePermissions(),
            bank = loadBankConfig(),
            vault = loadVaultConfig(),
            combat = loadCombatConfig(),
            chat = loadChatConfig(),
            progression = loadProgressionConfig(),
            ui = loadUIConfig(),
            party = loadPartyConfig(),
            bedrock = loadBedrockConfig(),
            webApi = loadWebApiConfig(),
            strikes = loadStrikesConfig(),
            seasonalElo = loadSeasonalEloConfig(),
            warBanner = loadWarBannerConfig(),
            discordGuildRoles = loadDiscordGuildRolesConfig(),
            discordPrestigeRoles = loadDiscordPrestigeRolesConfig(),
            guildList = loadGuildListConfig(),
            recruitment = net.lumalyte.lg.config.RecruitmentConfig(
                maximumApplications = config.getInt("recruitment.maximum_applications", 3),
                applicationDays = config.getInt("recruitment.application_days", 7),
                offerHours = config.getInt("recruitment.offer_hours", 48),
                onboardingDelaySeconds = config.getInt("recruitment.onboarding_delay_seconds", 300),
                reminderMinutes = config.getInt("recruitment.reminder_minutes", 0),
            ),
            advancementXp = net.lumalyte.lg.config.AdvancementXpConfig(
                sharedConnectionCheck = config.getBoolean("guild_advancements.shared_connection_check", true),
                gatewayPlayers = config.getInt("guild_advancements.gateway_players", 4).coerceAtLeast(0),
            ),
            chapterTwoRewardsEnabled = config.getBoolean("progression.chapter_two_rewards_enabled", true),
            chapterTwoGoldCostsEnabled = config.getBoolean("progression.chapter_two_gold_costs_enabled", false)
        )
    }

    private fun loadWarBannerConfig(): WarBannerConfig {
        return WarBannerConfig(
            rawGoldCost = config.getInt("war_banner.raw_gold_cost", 64),
            cooldownMinutes = config.getInt("war_banner.cooldown_minutes", 15),
        )
    }

    private fun loadDiscordGuildRolesConfig(): DiscordGuildRolesConfig {
        return DiscordGuildRolesConfig(
            enabled = config.getBoolean("discord.guild_roles.enabled", true),
            minimumLevel = config.getInt("discord.guild_roles.minimum_level", 50),
            roleNameFormat = string("discord.guild_roles.role_name_format", "Guild • <guild>"),
            removeOnDisable = config.getBoolean("discord.guild_roles.remove_on_disable", false),
        )
    }

    private fun loadDiscordPrestigeRolesConfig() = net.lumalyte.lg.config.DiscordPrestigeRolesConfig(
        enabled = config.getBoolean("discord.prestige_roles.enabled", false),
        roles = (1..6).mapNotNull { tier ->
            config.getString("discord.prestige_roles.tier_$tier")?.trim()?.takeIf { it.matches(Regex("\\d{5,25}")) }?.let { tier to it }
        }.toMap(),
        iconPath = string("discord.prestige_roles.icon_path", ""),
    )

    private fun loadGuildListConfig(): GuildListConfig = GuildListConfig(
            pageSize = config.getInt("guild_list.page_size", 18).coerceIn(1, 36),
        )

    private fun loadSeasonalEloConfig(): SeasonalEloConfig {
        val result = SeasonalEloConfig(
            enabled = config.getBoolean("seasonal_elo.enabled", false),
            kFactor = config.getInt("seasonal_elo.k_factor", 40),
            upperDisplayRating = config.getInt("seasonal_elo.upper_display_rating", 1600),
            rematchWindowDays = config.getInt("seasonal_elo.rematch_window_days", 7),
        )
        result.settings()
        return result
    }

    private fun loadStrikesConfig(): StrikesConfig {
        return StrikesConfig(
            enabled = config.getBoolean("strikes.enabled", true),
            threshold = config.getInt("strikes.threshold", 5),
            countedTypes = config.getStringList("strikes.counted_types").ifEmpty {
                listOf("WARN", "KICK", "MUTE", "BAN")
            },
            penalties = StrikesPenaltiesConfig(
                levelReductionLevels = config.getInt("strikes.penalties.level_reduction.levels", 1),
                expReductionAmount = config.getInt("strikes.penalties.exp_reduction.amount", 1000),
                guildMuteDurationMillis = config.getLong("strikes.penalties.guild_mute.duration_ms", 24 * 3_600_000L)
            ),
            backfill = StrikesBackfillConfig(
                enabled = config.getBoolean("strikes.backfill.enabled", true),
                fallbackToCurrentGuild = config.getBoolean("strikes.backfill.fallback_to_current_guild", true)
            )
        )
    }

    private fun loadWebApiConfig(): WebApiConfig {
        return WebApiConfig(
            enabled = config.getBoolean("web_api.enabled", false),
            host = config.getString("web_api.host", "127.0.0.1") ?: "127.0.0.1",
            port = config.getInt("web_api.port", 8123),
            bearerToken = config.getString("web_api.bearer_token", "") ?: "",
            leaderboardLimitMax = config.getInt("web_api.leaderboard_limit_max", 50),
            leaderboardLimitDefault = config.getInt("web_api.leaderboard_limit_default", 10),
            topMembersPerGuild = config.getInt("web_api.top_members_per_guild", 5),
            prestigeStatues = config.getBoolean("web_api.prestige_statues", false)
        )
    }

    private fun loadMariaDBConfig(): MariaDBConfig {
        return MariaDBConfig(
            host = config.getString("mariadb.host", "localhost") ?: "localhost",
            port = config.getInt("mariadb.port", 3306),
            database = config.getString("mariadb.database", "lumaguilds") ?: "lumaguilds",
            username = config.getString("mariadb.username", "root") ?: "root",
            password = config.getString("mariadb.password", "password") ?: "password",
            pool = MariaDBPoolConfig(
                maximumPoolSize = config.getInt("mariadb.pool.maximum_pool_size", 10),
                minimumIdle = config.getInt("mariadb.pool.minimum_idle", 2),
                connectionTimeout = config.getLong("mariadb.pool.connection_timeout", 30000),
                idleTimeout = config.getLong("mariadb.pool.idle_timeout", 600000),
                maxLifetime = config.getLong("mariadb.pool.max_lifetime", 1800000)
            )
        )
    }

    private fun loadGuildConfig(): GuildConfig {
        return GuildConfig(
            maxNameLength = config.getInt("guild.max_name_length", 32),
            minNameLength = config.getInt("guild.min_name_length", 1),
            maxGuildCount = config.getInt("guild.max_guild_count", 1000),
            createGuildCost = config.getInt("guild.create_guild_cost", 0),
            homeActivationBaseCost = config.getInt("guild.home_activation_base_cost", 0),
            homeActivationScale = config.getDouble("guild.home_activation_scale", 2.0),
            creationCooldown = net.lumalyte.lg.domain.values.GuildCreationCooldown(
                config.getInt("guild.create_then_delete_window_days", 7),
                config.getInt("guild.creation_cooldown_days", 15)),
            disbandRefundPercent = config.getDouble("guild.disband_refund_percent", 0.5),
            peacefulModeEnabled = config.getBoolean("guild.peaceful_mode_enabled", true),
            modeSwitchingEnabled = config.getBoolean("guild.mode_switching_enabled", true),
            modeSwitchCooldownDays = config.getInt("guild.mode_switch_cooldown_days", 7),
            hostileModeMinimumDays = config.getInt("guild.hostile_mode_minimum_days", 7),
            peacefulModeClaimPvpDisabled = config.getBoolean("guild.peaceful_mode_claim_pvp_disabled", true),
            peacefulModePreventWars = config.getBoolean("guild.peaceful_mode_prevent_wars", true),
            peacefulGuildPvpOptIn = config.getBoolean("guild.peaceful_guild_pvp_opt_in", false),
            maxCustomRanks = config.getInt("guild.max_custom_ranks", 10),
            maxRankNameLength = config.getInt("guild.max_rank_name_length", 16),
            maxMembersPerGuild = config.getInt("guild.max_members_per_guild", 100),
            // REQ-190: invalid values fall back to the defaults rather than failing startup.
            memberCapacity = runCatching {
                net.lumalyte.lg.config.MemberCapacityConfig(
                    enabled = config.getBoolean("guild.member_capacity.enabled", true),
                    base = config.getInt("guild.member_capacity.base", 10),
                    perStep = config.getInt("guild.member_capacity.per_step", 5),
                    stepLevels = config.getInt("guild.member_capacity.step_levels", 5),
                    max = config.getInt("guild.member_capacity.max", 100),
                )
            }.getOrElse { net.lumalyte.lg.config.MemberCapacityConfig() },
            homeTeleportCooldownSeconds = config.getInt("guild.home_teleport_cooldown_seconds", 5),
            homeSetCooldownMinutes = config.getInt("guild.home_set_cooldown_minutes", 10),
            homeTeleportWarmupSeconds = config.getInt("guild.home_teleport_warmup_seconds", 3),
            homeTeleportSafetyCheck = config.getBoolean("guild.home_teleport_safety_check", true),
            bannerCopyEnabled = config.getBoolean("guild.banner_copy_enabled", true),
            bannerCopyCost = config.getInt("guild.banner_copy_cost", 100),
            bannerCopyChargeGuildBank = config.getBoolean("guild.banner_copy_charge_guild_bank", true),
            bannerCopyFree = config.getBoolean("guild.banner_copy_free", false),
            bannerCopyPhysicalCost = config.getInt("guild.banner_copy_physical_cost", 5),
            bannerCopyUseItemCost = config.getBoolean("guild.banner_copy_use_item_cost", false),
            bannerCopyItemMaterial = config.getString("guild.banner_copy_item_material", "DIAMOND") ?: "DIAMOND",
            bannerCopyItemAmount = config.getInt("guild.banner_copy_item_amount", 1),
            bannerCopyItemCustomModelData = if (config.contains("guild.banner_copy_item_custom_model_data")) {
                config.getInt("guild.banner_copy_item_custom_model_data")
            } else null,

            // War & Combat settings
            peaceAgreementSystemEnabled = config.getBoolean("guild.peace_agreement_system_enabled", false),
            dailyWarExpCost = config.getInt("guild.daily_war_exp_cost", 10),
            dailyWarMoneyCost = config.getInt("guild.daily_war_money_cost", 100),
            warFarmingCooldownHours = config.getInt("guild.war_farming_cooldown_hours", 24),
            nameFilter = loadNameFilterConfig(),
            emojiGrants = loadEmojiGrantsConfig(),
            emojiChoices = loadEmojiChoicesConfig()
        )
    }

    private fun loadNameFilterConfig(): NameFilterConfig {
        return NameFilterConfig(
            enabled = config.getBoolean("guild.name_filter.enabled", false),
            blockedPatterns = config.getStringList("guild.name_filter.blocked_patterns").ifEmpty {
                NameFilterConfig().blockedPatterns
            },
            normalization = NameFilterNormalization(
                leetMap = config.getBoolean("guild.name_filter.normalization.leet_map", true),
                collapseRepeats = config.getBoolean("guild.name_filter.normalization.collapse_repeats", true)
            )
        )
    }

    private fun loadEmojiGrantsConfig(): Map<String, String> {
        val section = config.getConfigurationSection("guild.emoji_grants") ?: return emptyMap()
        val result = mutableMapOf<String, String>()
        for (key in section.getKeys(false)) {
            val normalizedKey = key.trim().lowercase(Locale.ROOT)
            val normalizedValue = section.getString(key)?.trim()?.lowercase(Locale.ROOT) ?: continue
            if (normalizedKey.isBlank() || normalizedValue.isBlank()) continue
            if (normalizedValue.length > MAX_EMOJI_PERMISSION_LENGTH || !PERMISSION_NODE.matches(normalizedValue)) {
                logger.warn("Ignoring invalid guild emoji permission mapping for '$key'")
                continue
            }
            if (result.put(normalizedKey, normalizedValue) != null) {
                logger.warn("Duplicate guild emoji mapping after normalization for '$key'; using the last value")
            }
        }
        return result
    }

    /** REQ-216/217: guild.emoji_choices.allowed and guild.emoji_choices.guild_only. */
    private fun loadEmojiChoicesConfig(): net.lumalyte.lg.domain.values.GuildEmojiRules {
        val defaults = net.lumalyte.lg.domain.values.GuildEmojiRules()
        val allowed = if (config.isList("guild.emoji_choices.allowed")) {
            config.getStringList("guild.emoji_choices.allowed").map { it.trim().removePrefix(":").removeSuffix(":") }
                .filter { EMOJI_ID.matches(it) }.distinct()
        } else {
            defaults.allowed
        }
        val section = config.getConfigurationSection("guild.emoji_choices.guild_only")
        val guildOnly = section?.getKeys(false).orEmpty().mapNotNull { guild ->
            val emoji = section?.getString(guild)?.trim()?.removePrefix(":")?.removeSuffix(":")
            if (guild.isBlank() || emoji == null || !EMOJI_ID.matches(emoji)) {
                logger.warn("Ignoring invalid guild-only emoji for '$guild'")
                null
            } else {
                net.lumalyte.lg.domain.values.GuildEmojiRules.key(guild) to emoji
            }
        }.toMap()
        return net.lumalyte.lg.domain.values.GuildEmojiRules(allowed, guildOnly)
    }

    companion object {
        private val EMOJI_ID = Regex("^[a-z0-9_-]{1,64}$")
        private val PERMISSION_NODE = Regex("^[a-z0-9][a-z0-9_.-]*$")
    }
    
    private fun loadBankConfig(): BankConfig {
        return BankConfig(
            minDepositAmount = config.getInt("bank.min_deposit_amount", 1),
            maxDepositAmount = config.getInt("bank.max_deposit_amount", 100000),
            maxWithdrawalPercent = config.getDouble("bank.max_withdrawal_percent", 0.5),
            dailyWithdrawalLimit = config.getInt("bank.daily_withdrawal_limit", 50000),
            depositFeePercent = config.getDouble("bank.deposit_fee_percent", 0.01),
            withdrawalFeePercent = config.getDouble("bank.withdrawal_fee_percent", 0.02),
            maxDepositFee = config.getInt("bank.max_deposit_fee", 1000),
            maxWithdrawalFee = config.getInt("bank.max_withdrawal_fee", 2000),
            interestRatePercent = config.getDouble("bank.interest_rate_percent", 0.005),
            interestCompoundPeriodHours = config.getInt("bank.interest_compound_period_hours", 24),
            maxBankBalance = config.getInt("bank.max_bank_balance", 1000000),
            auditLogRetentionDays = config.getInt("bank.audit_log_retention_days", 30),
            suspiciousTransactionThreshold = config.getInt("bank.suspicious_transaction_threshold", 50000),
            autoLockSuspiciousAccounts = config.getBoolean("bank.auto_lock_suspicious_accounts", false)
        )
    }
    
    /**
     * Null-safe string read (moves the `?: default` branch out of declarative loaders
     * so static-analysis complexity stays bounded for large config sections).
     */
    private fun string(key: String, default: String): String = config.getString(key, default) ?: default

    private fun loadVaultConfig(): VaultConfig {
        return VaultConfig(
            bankMode = string("vault.bank_mode", "BOTH"),
            vaultChestEnabled = config.getBoolean("vault.vault_chest_enabled", true),
            breakWarningTimeoutSeconds = config.getInt("vault.break_warning_timeout_seconds", 5),
            dropItemsOnExplosion = config.getBoolean("vault.drop_items_on_explosion", true),
            dropItemsOnBreak = config.getBoolean("vault.drop_items_on_break", true),
            capacityScalingEnabled = config.getBoolean("vault.capacity_scaling_enabled", true),
            baseCapacitySlots = config.getInt("vault.base_capacity_slots", 9),
            maxCapacitySlots = config.getInt("vault.max_capacity_slots", 54),
            requireEconomyPlugin = config.getBoolean("vault.require_economy_plugin", true),
            virtualBankFallback = config.getBoolean("vault.virtual_bank_fallback", true),
            transactionLogRetentionDays = config.getInt("vault.transaction_log_retention_days", 30),
            valuableItems = config.getStringList("vault.valuable_items").ifEmpty { VaultConfig().valuableItems },
            valuableItemsCheckEnchantments = config.getBoolean("vault.valuable_items_check_enchantments", true),
            valuableCustomModelDataItems = config.getStringList("vault.valuable_custom_model_data_items"),
            usePhysicalCurrency = config.getBoolean("vault.use_physical_currency", false),
            physicalCurrencyMaterial = string("vault.physical_currency_material", "RAW_GOLD"),
            physicalCurrencyItemValue = config.getInt("vault.physical_currency_item_value", 1),
            physicalCurrencyRequireVaultChest = config.getBoolean("vault.physical_currency_require_vault_chest", true),
            physicalDepositFee = config.getInt("vault.physical_deposit_fee", 0),
            physicalWithdrawalFee = config.getInt("vault.physical_withdrawal_fee", 1),
            physicalTransactionMinimum = config.getInt("vault.physical_transaction_minimum", 1),
            physicalDailyWarCost = config.getInt("vault.physical_daily_war_cost", 10),
            physicalWarDeclarationCost = config.getInt("vault.physical_war_declaration_cost", 100),
            compressableBlocks = config.getStringList("vault.compressable_blocks")
        )
    }

    private fun loadBedrockConfig(): BedrockConfig {
        return BedrockConfig(
            bedrockMenusEnabled = config.getBoolean("bedrock.bedrock_menus_enabled", true),
            forceBedrockMenus = config.getBoolean("bedrock.force_bedrock_menus", false),
            fallbackToJavaMenus = config.getBoolean("bedrock.fallback_to_java_menus", true),
            fallbackOnFloodgateUnavailable = config.getBoolean("bedrock.fallback_on_floodgate_unavailable", true),
            fallbackOnCumulusUnavailable = config.getBoolean("bedrock.fallback_on_cumulus_unavailable", true),
            javaMenuVanillaIcons = config.getBoolean("bedrock.java_menu_vanilla_icons", false),
            javaMenuPlainTitles = config.getBoolean("bedrock.java_menu_plain_titles", false),
            formCacheEnabled = config.getBoolean("bedrock.form_cache_enabled", true),
            formCacheSize = config.getInt("bedrock.form_cache_size", 100),
            formCacheExpirationMinutes = config.getInt("bedrock.form_cache_expiration_minutes", 30),
            maxFormButtons = config.getInt("bedrock.max_form_buttons", 8),
            formTimeoutSeconds = config.getInt("bedrock.form_timeout_seconds", 300),
            enableBedrockConfirmations = config.getBoolean("bedrock.enable_bedrock_confirmations", true),
            enableBedrockSelections = config.getBoolean("bedrock.enable_bedrock_selections", true),
            enableBedrockCustomForms = config.getBoolean("bedrock.enable_bedrock_custom_forms", true),
            imageSource = runCatching { ImageSource.valueOf(string("bedrock.image_source", "URL")) }
                .getOrDefault(ImageSource.URL),
            defaultButtonImageUrl = string("bedrock.default_button_image_url", ""),
            defaultButtonImagePath = string("bedrock.default_button_image_path", "textures/ui/icon.png"),
            guildMembersIconUrl = string("bedrock.guild_members_icon_url", ""),
            guildMembersIconPath = string("bedrock.guild_members_icon_path", "textures/ui/members.png"),
            guildSettingsIconUrl = string("bedrock.guild_settings_icon_url", ""),
            guildSettingsIconPath = string("bedrock.guild_settings_icon_path", "textures/ui/settings.png"),
            guildBankIconUrl = string("bedrock.guild_bank_icon_url", ""),
            guildBankIconPath = string("bedrock.guild_bank_icon_path", "textures/ui/bank.png"),
            guildStallsIconUrl = string("bedrock.guild_stalls_icon_url", ""),
            guildStallsIconPath = string("bedrock.guild_stalls_icon_path", "textures/ui/stall.png"),
            guildWarsIconUrl = string("bedrock.guild_wars_icon_url", ""),
            guildWarsIconPath = string("bedrock.guild_wars_icon_path", "textures/ui/wars.png"),
            guildHomeIconUrl = string("bedrock.guild_home_icon_url", ""),
            guildHomeIconPath = string("bedrock.guild_home_icon_path", "textures/ui/home.png"),
            guildTagIconUrl = string("bedrock.guild_tag_icon_url", ""),
            guildTagIconPath = string("bedrock.guild_tag_icon_path", "textures/ui/tag.png"),
            confirmIconUrl = string("bedrock.confirm_icon_url", ""),
            confirmIconPath = string("bedrock.confirm_icon_path", "textures/ui/confirm.png"),
            cancelIconUrl = string("bedrock.cancel_icon_url", ""),
            cancelIconPath = string("bedrock.cancel_icon_path", "textures/ui/cancel.png"),
            backIconUrl = string("bedrock.back_icon_url", ""),
            backIconPath = string("bedrock.back_icon_path", "textures/ui/back.png"),
            closeIconUrl = string("bedrock.close_icon_url", ""),
            closeIconPath = string("bedrock.close_icon_path", "textures/ui/close.png"),
            editIconUrl = string("bedrock.edit_icon_url", ""),
            editIconPath = string("bedrock.edit_icon_path", "textures/ui/edit.png"),
            deleteIconUrl = string("bedrock.delete_icon_url", ""),
            deleteIconPath = string("bedrock.delete_icon_path", "textures/ui/delete.png"),
            debugBedrockMenus = config.getBoolean("bedrock.debug_bedrock_menus", false),
            logFormInteractions = config.getBoolean("bedrock.log_form_interactions", false)
        )
    }

    private fun loadCombatConfig(): CombatConfig {
        return CombatConfig(
            killCooldownMinutes = config.getInt("combat.kill_cooldown_minutes", 5),
            samePlayerKillLimit = config.getInt("combat.same_player_kill_limit", 3),
            antiGriefingEnabled = config.getBoolean("combat.anti_griefing_enabled", true),
            warDeclarationCooldownHours = config.getInt("combat.war_declaration_cooldown_hours", 24),
            warFarmingCooldownHours = config.getInt(
                "combat.war_farming_cooldown_hours",
                // Legacy key: existing deployments set guild.war_farming_cooldown_hours.
                config.getInt("guild.war_farming_cooldown_hours", 1)
            ),
            warDurationHours = config.getInt("combat.war_duration_hours", 720),
            warEndGracePeriodMinutes = config.getInt("combat.war_end_grace_period_minutes", 30),
            maxSimultaneousWars = config.getInt("combat.max_simultaneous_wars", 3),
            warKillWinTarget = config.getInt("combat.war_kill_win_target", 25).also {
                require(it > 0) { "combat.war_kill_win_target must be positive" }
            },
            warKillTargetMax = config.getInt("combat.war_kill_target_max", 50).also {
                require(it > 0) { "combat.war_kill_target_max must be positive" }
            },
            killExperience = config.getInt("combat.kill_experience", 10),
            warWinExperience = config.getInt("combat.war_win_experience", 500),
            warLoseExperience = config.getInt("combat.war_lose_experience", 100)
        )
    }
    
    private fun loadChatConfig(): ChatConfig {
        return ChatConfig(
            announceCooldownMinutes = config.getInt("chat.announce_cooldown_minutes", 30),
            pingCooldownMinutes = config.getInt("chat.ping_cooldown_minutes", 5),
            maxMessageLength = config.getInt("chat.max_message_length", 256),
            defaultChannelVisibility = config.getBoolean("chat.default_channel_visibility", true),
            allyChatEnabled = config.getBoolean("chat.ally_chat_enabled", true),
            partyChatEnabled = config.getBoolean("chat.party_chat_enabled", true),
            guildChatEnabled = config.getBoolean("chat.guild_chat_enabled", true),
            enableEmojis = config.getBoolean("chat.enable_emojis", true),
            emojiPermissionPrefix = config.getString("chat.emoji_permission_prefix") ?: "lumaguilds.emoji",
            maxEmojisPerMessage = config.getInt("chat.max_emojis_per_message", 5),
            coloredChatEnabled = config.getBoolean("chat.colored_chat_enabled", true)
        )
    }
    
    /** REQ-178: bad day names or time zones fall back to the defaults instead of failing startup. */
    private fun loadWeekendBoost(): net.lumalyte.lg.config.WeekendBoostConfig {
        val defaults = net.lumalyte.lg.config.WeekendBoostConfig()
        val prefix = "progression.weekend_boost"
        val days = config.getStringList("$prefix.days")
            .mapNotNull { runCatching { java.time.DayOfWeek.valueOf(it.trim().uppercase(Locale.ROOT)) }.getOrNull() }
            .toSet().ifEmpty { defaults.days }
        val zone = config.getString("$prefix.timezone")?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
            ?: defaults.zone
        val multiplier = config.getDouble("$prefix.multiplier", defaults.multiplier).takeIf { it.isFinite() && it >= 1.0 }
            ?: defaults.multiplier
        return net.lumalyte.lg.config.WeekendBoostConfig(
            enabled = config.getBoolean("$prefix.enabled", defaults.enabled),
            multiplier = multiplier,
            days = days,
            zone = zone,
        )
    }

    private fun loadExperienceBoost(): net.lumalyte.lg.domain.values.ExperienceBoost? {
        if (!config.getBoolean("progression.xp_boost.enabled", false)) return null
        val prefix = "progression.xp_boost"
        val sources = if (config.contains("$prefix.sources")) config.getStringList("$prefix.sources").map {
            ExperienceSource.valueOf(it.uppercase(Locale.ROOT))
        }.toSet() else ExperienceSource.entries.filterNot { it == ExperienceSource.ADMIN_BONUS || it == ExperienceSource.GUILD_ADVANCEMENT }.toSet()
        return net.lumalyte.lg.domain.values.ExperienceBoost(
            java.time.Instant.parse(requireNotNull(config.getString("$prefix.starts_at")) { "XP boost starts_at is required" }),
            java.time.Instant.parse(requireNotNull(config.getString("$prefix.ends_at")) { "XP boost ends_at is required" }),
            config.getDouble("$prefix.multiplier", 2.0), sources)
    }

    private fun loadProgressionConfig(): ProgressionConfig {
        val prestigeMax = config.getInt("progression.prestige.max_count", 6).coerceIn(1, 6)
        val prestigeFees = config.getLongList("progression.prestige.fees").ifEmpty {
            listOf(8_000L, 16_000L, 24_000L, 24_000L, 24_000L, 24_000L)
        }
        return ProgressionConfig(
            maxLevel = config.getInt("progression.max_level", 100).coerceIn(1, 100),
            prestige = net.lumalyte.lg.config.PrestigeConfig(
                enabled = config.getBoolean("progression.prestige.enabled", false),
                maxCount = prestigeMax,
                fees = prestigeFees,
                memberCredits = net.lumalyte.lg.config.PrestigeMemberCreditsConfig(
                    enabled = config.getBoolean("progression.prestige.member_credits.enabled", false),
                    minTenureHours = config.getLong("progression.prestige.member_credits.min_tenure_hours", 24L)
                        .coerceAtLeast(0L),
                    commands = config.getStringList("progression.prestige.member_credits.commands"),
                    firstReachCommands = config.getStringList("progression.prestige.member_credits.first_reach_commands"),
                ),
                // REQ-155: seven entries (index 0 = none); & colour codes become section signs.
                // REQ-175: off unless the operator turns it on; landing level clamped to 1-99.
                carryOver = net.lumalyte.lg.config.PrestigeCarryOverConfig(
                    enabled = config.getBoolean("progression.prestige.carry_over.enabled", false),
                    landingLevel = config.getInt("progression.prestige.carry_over.landing_level", 5).coerceIn(1, 99),
                ),
                // REQ-180, REQ-181: a tier of 0 or less gives the perk to every guild.
                perks = net.lumalyte.lg.config.PrestigePerksConfig(
                    secondAllyHomeTier = config.getInt("progression.prestige.perks.second_ally_home_tier", 2),
                    extraStallTier = config.getInt("progression.prestige.perks.extra_stall_tier", 3),
                    secondVaultTier = config.getInt("progression.prestige.perks.second_vault_tier", 6),
                ),
                // REQ-188: Discord webhook post; off unless enabled with a URL.
                discord = net.lumalyte.lg.application.services.PrestigeDiscordSettings(
                    enabled = config.getBoolean("progression.prestige.discord.enabled", false),
                    webhookUrl = config.getString("progression.prestige.discord.webhook_url", "") ?: "",
                    username = config.getString("progression.prestige.discord.username", "Enthusia") ?: "Enthusia",
                    avatarUrl = config.getString("progression.prestige.discord.avatar_url", "") ?: "",
                ),
                fanfare = net.lumalyte.lg.config.PrestigeFanfareConfig(
                    enabled = config.getBoolean("progression.prestige.fanfare.enabled", true),
                    serverWide = config.getBoolean("progression.prestige.fanfare.server_wide", true),
                    memberTitle = config.getBoolean("progression.prestige.fanfare.member_title", true),
                    memberAnimation = config.getBoolean("progression.prestige.fanfare.member_animation", true),
                ),
                badges = config.getStringList("progression.prestige.badges")
                    .takeIf { it.size >= 7 }
                    ?.map { org.bukkit.ChatColor.translateAlternateColorCodes('&', it) }
                    ?: net.lumalyte.lg.config.DEFAULT_PRESTIGE_BADGES,
            ),

            // Experience values for different activities
            bankDepositXpPer100 = config.getInt("progression.bank_deposit_xp_per_100", 1),
            memberJoinedXp = config.getInt("progression.member_joined_xp", 50),
            playerKillXp = config.getInt("progression.player_kill_xp", 25),
            mobKillXp = config.getInt("progression.mob_kill_xp", 2),
            cropBreakXp = config.getInt("progression.crop_break_xp", 1),
            blockBreakXp = config.getInt("progression.block_break_xp", 1),
            blockPlaceXp = config.getInt("progression.block_place_xp", 1),
            craftingXp = config.getInt("progression.crafting_xp", 2),
            smeltingXp = config.getInt("progression.smelting_xp", 2),
            brewingXp = config.getInt("progression.brewing_xp", 3),
            fishingXp = config.getInt("progression.fishing_xp", 3),
            enchantingXp = config.getInt("progression.enchanting_xp", 10),
            claimCreatedXp = config.getInt("progression.claim_created_xp", 100),
            warWonXp = config.getInt("progression.war_won_xp", 500),
            
            // Rate limiting settings
            xpCooldownMs = config.getLong("progression.xp_cooldown_ms", 5000L),
            maxXpPerBatch = config.getInt("progression.max_xp_per_batch", 50),
            
            // Leveling curve settings
            baseXp = config.getDouble("progression.base_xp", 500.0),
            levelExponent = config.getDouble("progression.level_exponent", 1.15),
            linearBonusPerLevel = config.getInt("progression.linear_bonus_per_level", 150),
            shopXp = net.lumalyte.lg.domain.values.GuildShopXpPolicy(
                enabled = config.getBoolean("progression.shop_xp.enabled", false),
                xpPerSale = config.getInt("progression.shop_xp.xp_per_sale", 5),
                guildDailyCap = config.getInt("progression.shop_xp.guild_daily_cap", 500),
                buyerDailyCap = config.getInt("progression.shop_xp.buyer_daily_cap", 50),
                pairCooldownSeconds = config.getLong("progression.shop_xp.pair_cooldown_seconds", 300),
            ),
            sourcePolicies = loadExperiencePolicies(),
            xpBoost = loadExperienceBoost(),
            weekendBoost = loadWeekendBoost(),
            materialPools = loadMaterialPools(),
            entityPools = loadEntityPools(),

            // Experience transaction retention
            transactionRetentionDays = config.getInt("progression.transaction_retention_days", 90),
            transactionCleanupIntervalHours = config.getInt("progression.transaction_cleanup_interval_hours", 24)
        )
    }

    private fun loadExperiencePolicies(): Map<ExperienceSource, ExperiencePolicy> {
        val policies = ChapterTwoExperiencePolicies.defaults().mapValues { (source, default) ->
            val path = "progression.sources.${source.name.lowercase(Locale.ROOT)}"
            val periodName = config.getString("$path.period", default.period.name)
                ?.uppercase(Locale.ROOT)
                ?: default.period.name
            val period = runCatching { CapPeriod.valueOf(periodName) }.getOrElse {
                throw IllegalArgumentException("Invalid cap period '$periodName' for ${source.name}")
            }
            ExperiencePolicy(
                source = source,
                pool = config.getString("$path.pool", default.pool)?.trim().orEmpty(),
                awardXp = config.getInt("$path.award_xp", default.awardXp),
                capXp = config.getInt("$path.cap_xp", default.capXp),
                period = period,
                enabled = config.getBoolean("$path.enabled", default.enabled),
            )
        }.toMap()
        policies.values.filter { it.enabled && it.isCapped }.groupBy { it.pool }.forEach { (pool, members) ->
            val contracts = members.map { it.capXp to it.period }.distinct()
            require(contracts.size == 1) {
                "Shared XP pool '$pool' must use one cap_xp and period contract"
            }
        }
        return policies
    }

    private fun loadMaterialPools(): Map<String, Set<String>> =
        loadTargetPools("progression.targets.materials", ChapterTwoTargetPools.defaultMaterials()) { raw ->
            Material.matchMaterial(raw)?.name
                ?: throw IllegalArgumentException("Unknown vanilla material '$raw'")
        }

    private fun loadEntityPools(): Map<String, Set<String>> =
        loadTargetPools("progression.targets.entities", ChapterTwoTargetPools.defaultEntities()) { raw ->
            val enumName = raw.substringAfter(':').uppercase(Locale.ROOT)
            runCatching { EntityType.valueOf(enumName) }.getOrElse {
                throw IllegalArgumentException("Unknown vanilla entity '$raw'")
            }.name
        }

    private fun loadTargetPools(
        root: String,
        defaults: Map<String, Set<String>>,
        normalize: (String) -> String,
    ): Map<String, Set<String>> {
        val configuredKeys = config.getConfigurationSection(root)?.getKeys(false).orEmpty()
        return (defaults.keys + configuredKeys).associateWith { key ->
            val path = "$root.$key"
            val rawValues = if (config.contains(path)) config.getStringList(path) else defaults[key].orEmpty().toList()
            require(rawValues.isNotEmpty()) { "Target pool '$key' must not be empty" }
            rawValues.map(normalize).toSet()
        }
    }
    
    private fun loadUIConfig(): UIConfig {
        return UIConfig(
            guildMenuItem = loadMenuItemConfig("ui.guild_menu_item", "BANNER", "Guild", 732100),
            bankMenuItem = loadMenuItemConfig("ui.bank_menu_item", "GOLD_INGOT", "Bank", 732101),
            rankMenuItem = loadMenuItemConfig("ui.rank_menu_item", "GOLDEN_HELMET", "Ranks", 732102),
            relationMenuItem = loadMenuItemConfig("ui.relation_menu_item", "COMPASS", "Relations", 732103),
            warMenuItem = loadMenuItemConfig("ui.war_menu_item", "DIAMOND_SWORD", "Wars", 732104),
            modeMenuItem = loadMenuItemConfig("ui.mode_menu_item", "SHIELD", "Mode", 732105),
            homeMenuItem = loadMenuItemConfig("ui.home_menu_item", "BED", "Home", 732106),
            leaderboardMenuItem = loadMenuItemConfig("ui.leaderboard_menu_item", "ITEM_FRAME", "Leaderboards", 732107),
            chatMenuItem = loadMenuItemConfig("ui.chat_menu_item", "WRITABLE_BOOK", "Chat", 732108),
            partyMenuItem = loadMenuItemConfig("ui.party_menu_item", "CAKE", "Party", 732109),
            backButton = loadMenuItemConfig("ui.back_button", "ARROW", "Back", 732200),
            nextButton = loadMenuItemConfig("ui.next_button", "ARROW", "Next", 732201),
            confirmButton = loadMenuItemConfig("ui.confirm_button", "EMERALD", "Confirm", 732202),
            cancelButton = loadMenuItemConfig("ui.cancel_button", "REDSTONE", "Cancel", 732203),
            closeButton = loadMenuItemConfig("ui.close_button", "BARRIER", "Close", 732204),
            onlineIndicator = loadMenuItemConfig("ui.online_indicator", "LIME_DYE", "Online", 732300),
            offlineIndicator = loadMenuItemConfig("ui.offline_indicator", "GRAY_DYE", "Offline", 732301),
            peacefulModeIndicator = loadMenuItemConfig("ui.peaceful_mode_indicator", "WHITE_BANNER", "Peaceful", 732302),
            hostileModeIndicator = loadMenuItemConfig("ui.hostile_mode_indicator", "RED_BANNER", "Hostile", 732303),
            ownerIcon = loadMenuItemConfig("ui.owner_icon", "GOLDEN_CROWN", "Owner", 732400),
            coOwnerIcon = loadMenuItemConfig("ui.co_owner_icon", "GOLDEN_HELMET", "Co-Owner", 732401),
            adminIcon = loadMenuItemConfig("ui.admin_icon", "IRON_HELMET", "Admin", 732402),
            modIcon = loadMenuItemConfig("ui.mod_icon", "LEATHER_HELMET", "Mod", 732403),
            memberIcon = loadMenuItemConfig("ui.member_icon", "PLAYER_HEAD", "Member", 732404),
            menuSize = config.getInt("ui.menu_size", 54),
            enableMenuAnimations = config.getBoolean("ui.enable_menu_animations", true),
            menuUpdateIntervalTicks = config.getInt("ui.menu_update_interval_ticks", 20)
        )
    }
    
    private fun loadMenuItemConfig(path: String, defaultMaterial: String, defaultName: String, defaultModelData: Int): MenuItemConfig {
        return MenuItemConfig(
            material = config.getString("$path.material") ?: defaultMaterial,
            name = config.getString("$path.name") ?: defaultName,
            customModelData = if (config.contains("$path.custom_model_data")) config.getInt("$path.custom_model_data") else defaultModelData,
            enchanted = config.getBoolean("$path.enchanted", false)
        )
    }
    
    private fun loadTeamRolePermissions(): TeamRolePermissions {
        val teamSection = config.getConfigurationSection("team_role_permissions")
        if (teamSection == null) {
            return TeamRolePermissions()
        }
        
        val roleMappings = mutableMapOf<String, Set<String>>()
        val rolesSection = teamSection.getConfigurationSection("roles")
        if (rolesSection != null) {
            for (roleName in rolesSection.getKeys(false)) {
                val permissions = rolesSection.getStringList(roleName).toSet()
                roleMappings[roleName] = permissions
            }
        }
        
        val defaultPermissions = teamSection.getStringList("default_permissions").toSet()
        val cacheDelay = teamSection.getInt("cache_invalidation_delay_seconds", 5)
        
        return TeamRolePermissions(
            roleMappings = roleMappings.ifEmpty { TeamRolePermissions.defaultRoleMappings() },
            defaultPermissions = defaultPermissions.ifEmpty { setOf("VIEW") },
            cacheInvalidationDelaySeconds = cacheDelay
        )
    }

    private fun loadPartyConfig(): PartyConfig {
        return PartyConfig(
            maxPartyNameLength = config.getInt("party.max_party_name_length", 32),
            minPartyNameLength = config.getInt("party.min_party_name_length", 1),
            defaultPartyDurationHours = config.getInt("party.default_party_duration_hours", 24),
            maxSimultaneousPartiesPerGuild = config.getInt("party.max_simultaneous_parties_per_guild", 3),
            partyChatEnabled = config.getBoolean("party.party_chat_enabled", true),
            partyChatPriority = config.getInt("party.party_chat_priority", 100),
            chatInputListenerPriority = config.getString("party.chat_input_listener_priority") ?: "HIGHEST",
            partyChatListenerPriority = config.getString("party.party_chat_listener_priority") ?: "LOWEST",
            allowRoleRestrictions = config.getBoolean("party.allow_role_restrictions", true),
            defaultToAllMembers = config.getBoolean("party.default_to_all_members", true)
        )
    }
}
