package net.lumalyte.lg.config

import net.lumalyte.lg.domain.values.CapPeriod
import net.lumalyte.lg.domain.values.ExperiencePolicy
import net.lumalyte.lg.domain.values.ExperienceSource

data class MainConfig(
    // Database Configuration
    var databaseType: String = "sqlite",
    var mariadb: MariaDBConfig = MariaDBConfig(),

    // Core Claims Configuration
    var claimsEnabled: Boolean = true,
    var partiesEnabled: Boolean = true,
    var claimLimit: Int = 0,
    var claimBlockLimit: Int = 0,
    var initialClaimSize: Int = 0,
    var minimumPartitionSize: Int = 0,
    var distanceBetweenClaims: Int = 0,
    var visualiserHideDelayPeriod: Double = 0.0,
    var visualiserRefreshPeriod: Double = 0.0,
    var rightClickHarvest: Boolean = true,
    
    // Localization and UI
    var pluginLanguage: String = "EN",
    var customClaimToolModelId: Int = 732000,
    var customMoveToolModelId: Int = 732001,
    
    // Guild System Configuration
    var guild: GuildConfig = GuildConfig(),
    var teamRolePermissions: TeamRolePermissions = TeamRolePermissions(),
    var bank: BankConfig = BankConfig(),
    var vault: VaultConfig = VaultConfig(),
    var combat: CombatConfig = CombatConfig(),
    var chat: ChatConfig = ChatConfig(),
    var progression: ProgressionConfig = ProgressionConfig(),
    var ui: UIConfig = UIConfig(),
    var party: PartyConfig = PartyConfig(),
    var bedrock: BedrockConfig = BedrockConfig(),
    var webApi: WebApiConfig = WebApiConfig(),
    var strikes: StrikesConfig = StrikesConfig(),
    var seasonalElo: SeasonalEloConfig = SeasonalEloConfig(),
    var warBanner: WarBannerConfig = WarBannerConfig(),
    var discordGuildRoles: DiscordGuildRolesConfig = DiscordGuildRolesConfig(),
    var discordPrestigeRoles: DiscordPrestigeRolesConfig = DiscordPrestigeRolesConfig(),
    var guildList: GuildListConfig = GuildListConfig(),
    var recruitment: RecruitmentConfig = RecruitmentConfig(),
    var advancementXp: AdvancementXpConfig = AdvancementXpConfig(),
    // Runtime feature gates. Legacy staging defaults are upgraded by ConfigCompatibilityMigrator.
    var chapterTwoRewardsEnabled: Boolean = true,
    var chapterTwoGoldCostsEnabled: Boolean = false
)

/**
 * REQ-302: a guild advancement completed by a member on the same connection as another online member
 * of their guild pays no guild XP. [gatewayPlayers]: a connection shared by this many online players
 * server-wide is a gateway (proxy, Bedrock bridge, school), not one person, and never blocks; 0 = off.
 */
data class AdvancementXpConfig(
    val sharedConnectionCheck: Boolean = true,
    val gatewayPlayers: Int = 4,
)

/**
 * Guild Strikes — LiteBans punishments attributed to guilds.
 */
data class WarBannerConfig(
    // One physical stack by default; nonpositive operator overrides fail closed.
    var rawGoldCost: Int = 64,
    // Re-deploy cooldown begins at placement. Default matches the 15-minute lifetime.
    var cooldownMinutes: Int = 15,
)

data class GuildListConfig(
    var pageSize: Int = 18,
)

data class DiscordGuildRolesConfig(
    var enabled: Boolean = true,
    var minimumLevel: Int = 50,
    var roleNameFormat: String = "Guild • <guild>",
    /** REQ-299: with [enabled] off, delete the roles this server created (its own records) once. */
    var removeOnDisable: Boolean = false,
) {
    init {
        require(minimumLevel in 1..100) { "discord.guild_roles.minimum_level must be between 1 and 100" }
        require(roleNameFormat.isNotBlank()) { "discord.guild_roles.role_name_format cannot be blank" }
        require("<guild>" in roleNameFormat) {
            "discord.guild_roles.role_name_format must contain <guild>"
        }
    }
}

/**
 * REQ-298: one Discord role per prestige tier (1..6), given to the members a guild had when it first
 * reached that tier. [iconPath] is a PNG per tier ("<tier>" is replaced), relative to the server folder,
 * set as the role icon when the role has none.
 */
data class DiscordPrestigeRolesConfig(
    var enabled: Boolean = false,
    var roles: Map<Int, String> = emptyMap(),
    var iconPath: String = "",
) {
    fun role(tier: Int): String? = roles[tier]?.takeIf { it.isNotBlank() }
}

data class SeasonalEloConfig(
    var enabled: Boolean = false,
    var kFactor: Int = 40,
    var upperDisplayRating: Int = 1600,
    var rematchWindowDays: Int = 7,
) {
    fun settings() = net.lumalyte.lg.domain.values.SeasonalEloSettings(
        kFactor = kFactor,
        upperDisplayRating = upperDisplayRating,
        rematchWindowMillis = Math.multiplyExact(rematchWindowDays.toLong(), 86_400_000L),
    )
}

data class StrikesConfig(
    /** Master switch: if false, no punishments are recorded and /g strikes is disabled. */
    var enabled: Boolean = true,
    /** Punishments before a guild is "up for a penalty" (admin-triggered action). */
    var threshold: Int = 5,
    /** Which normalized punishment categories count as strikes: WARN, KICK, MUTE, BAN. */
    var countedTypes: List<String> = listOf("WARN", "KICK", "MUTE", "BAN"),
    /** Admin penalty actions available once a guild crosses the threshold. */
    var penalties: StrikesPenaltiesConfig = StrikesPenaltiesConfig(),
    /** Historical LiteBans backfill/repair policy. */
    var backfill: StrikesBackfillConfig = StrikesBackfillConfig()
)

/**
 * Backfill settings for historical LiteBans punishments represented through
 * EnthusiaStaff's imported sanction projection or the legacy LiteBans fallback.
 */
data class StrikesBackfillConfig(
    /** Allow creation of missing historical rows (idempotent by LiteBans entry id). */
    var enabled: Boolean = true,
    /**
     * When membership history cannot prove which guild the player was in at the
     * punishment time (history tracking predates the punishment), fall back to
     * the player's current guild. False = skip unattributable punishments.
     */
    var fallbackToCurrentGuild: Boolean = true
)

/**
 * Admin penalty parameters — what each action does when triggered from the
 * penalty GUI.
 */
data class StrikesPenaltiesConfig(
    /** How many levels a Level Reduction removes (0 = disabled). */
    var levelReductionLevels: Int = 1,
    /** How much XP an EXP Reduction removes (0 = disabled). */
    var expReductionAmount: Int = 1000,
    /** Guild mute duration in milliseconds (0 = disabled). */
    var guildMuteDurationMillis: Long = 24 * 3_600_000L
)

data class WebApiConfig(
    var enabled: Boolean = false,
    var host: String = "127.0.0.1",
    var port: Int = 8123,
    var bearerToken: String = "",
    var leaderboardLimitMax: Int = 50,
    var leaderboardLimitDefault: Int = 10,
    var topMembersPerGuild: Int = 5,
    /** REQ-309: send each guild's Hall statue outfit in the prestige feed. */
    var prestigeStatues: Boolean = false
)

data class GuildConfig(
    // Creation and Management
    var maxNameLength: Int = 32,
    var minNameLength: Int = 1,
    var maxGuildCount: Int = 1000,
    var createGuildCost: Int = 0,
    var homeActivationBaseCost: Int = 0,
    var homeActivationScale: Double = 2.0,
    var disbandRefundPercent: Double = 0.5,
    
    // Name filtering (profanity / inappropriate content)
    var nameFilter: NameFilterConfig = NameFilterConfig(),
    
    // Mode Switching
    var peacefulModeEnabled: Boolean = true,
    var modeSwitchingEnabled: Boolean = true, // If false, guilds cannot switch between peaceful/hostile modes
    var modeSwitchCooldownDays: Int = 7,
    var hostileModeMinimumDays: Int = 7,
    var peacefulModeClaimPvpDisabled: Boolean = true,
    var peacefulModePreventWars: Boolean = true,
    var peacefulGuildPvpOptIn: Boolean = false, // If true, peaceful guilds can opt-in to PvP; if false, PvP is forced off

    // Ranks and Members
    var maxCustomRanks: Int = 10,
    var maxRankNameLength: Int = 16,
    var maxMembersPerGuild: Int = 100,
    /** REQ-190: member cap by level. */
    var memberCapacity: MemberCapacityConfig = MemberCapacityConfig(),
    
    // Home System
    var homeTeleportCooldownSeconds: Int = 5,
    var homeSetCooldownMinutes: Int = 10,
    var homeTeleportWarmupSeconds: Int = 3,
    var homeTeleportSafetyCheck: Boolean = true,

    // Banner System
    var bannerCopyEnabled: Boolean = true,
    var bannerCopyCost: Int = 100,
    var bannerCopyChargeGuildBank: Boolean = true,
    // If true, banner copies are free regardless of cost setting
    var bannerCopyFree: Boolean = false,

    // Item-based cost system for banner copies
    var bannerCopyUseItemCost: Boolean = false, // If true, use item cost instead of coin cost
    var bannerCopyItemMaterial: String = "DIAMOND", // Material name for item cost
    var bannerCopyItemAmount: Int = 1, // Amount of items required
    var bannerCopyItemCustomModelData: Int? = null, // Custom model data for the item

    // Banner Physical Currency Cost (when vault.use_physical_currency = true)
    var bannerCopyPhysicalCost: Int = 5, // Cost in physical currency items (e.g., 5 RAW_GOLD)

    // War & Combat
    var peaceAgreementSystemEnabled: Boolean = false, // If true, replaces default war ending with peace agreements
    var dailyWarExpCost: Int = 10, // EXP lost per day during war
    var dailyWarMoneyCost: Int = 100, // Money lost per day during war (virtual currency)
    var warFarmingCooldownHours: Int = 24, // Hours before guild can earn EXP after war ends
    // NOTE: Physical currency war costs are configured in vault.physical_daily_war_cost

    // Emoji Grants — map guild names to emoji permission nodes
    var emojiGrants: Map<String, String> = emptyMap(),
    // REQ-216/217: the emojis a guild may pick, and guild-only logos
    var emojiChoices: net.lumalyte.lg.domain.values.GuildEmojiRules = net.lumalyte.lg.domain.values.GuildEmojiRules(),
    val creationCooldown: net.lumalyte.lg.domain.values.GuildCreationCooldown =
        net.lumalyte.lg.domain.values.GuildCreationCooldown()
)

data class BankConfig(
    // Transaction Limits
    var minDepositAmount: Int = 1,
    var maxDepositAmount: Int = 100000,
    var maxWithdrawalPercent: Double = 0.5,
    var dailyWithdrawalLimit: Int = 50000,

    // Fees and Taxes
    var depositFeePercent: Double = 0.01,
    var withdrawalFeePercent: Double = 0.02,
    var maxDepositFee: Int = 1000,
    var maxWithdrawalFee: Int = 2000,

    // Interest and Growth
    var interestRatePercent: Double = 0.005,
    var interestCompoundPeriodHours: Int = 24,
    var maxBankBalance: Int = 1000000,

    // Audit and Security
    var auditLogRetentionDays: Int = 30,
    var suspiciousTransactionThreshold: Int = 50000,
    var autoLockSuspiciousAccounts: Boolean = false
)

data class VaultConfig(
    // Bank Mode Selection
    var bankMode: String = "BOTH", // VIRTUAL, PHYSICAL, or BOTH

    // Physical Vault Settings
    var vaultChestEnabled: Boolean = true,

    // Protection and Security
    var breakWarningTimeoutSeconds: Int = 5,
    var dropItemsOnExplosion: Boolean = true,
    var dropItemsOnBreak: Boolean = true,

    // Capacity Scaling
    var capacityScalingEnabled: Boolean = true,
    var baseCapacitySlots: Int = 9,
    var maxCapacitySlots: Int = 54,

    // Transaction Logging
    var transactionLogRetentionDays: Int = 30,

    // Virtual Economy Integration
    var requireEconomyPlugin: Boolean = true,
    var virtualBankFallback: Boolean = true,

    // =====================================
    // Valuable Items Configuration
    // =====================================
    // Items that trigger immediate database flush and transaction logging
    var valuableItems: List<String> = listOf(
        "NETHERITE_INGOT", "NETHERITE_BLOCK", "NETHERITE_SWORD", "NETHERITE_PICKAXE",
        "NETHERITE_AXE", "NETHERITE_SHOVEL", "NETHERITE_HOE", "NETHERITE_HELMET",
        "NETHERITE_CHESTPLATE", "NETHERITE_LEGGINGS", "NETHERITE_BOOTS",
        "DIAMOND", "DIAMOND_BLOCK", "ENCHANTED_GOLDEN_APPLE", "TOTEM_OF_UNDYING",
        "ELYTRA", "NETHER_STAR", "BEACON", "DRAGON_EGG", "TRIDENT", "MACE", "HEAVY_CORE",
        "SHULKER_BOX", "WHITE_SHULKER_BOX", "ORANGE_SHULKER_BOX", "MAGENTA_SHULKER_BOX",
        "LIGHT_BLUE_SHULKER_BOX", "YELLOW_SHULKER_BOX", "LIME_SHULKER_BOX", "PINK_SHULKER_BOX",
        "GRAY_SHULKER_BOX", "LIGHT_GRAY_SHULKER_BOX", "CYAN_SHULKER_BOX", "PURPLE_SHULKER_BOX",
        "BLUE_SHULKER_BOX", "BROWN_SHULKER_BOX", "GREEN_SHULKER_BOX", "RED_SHULKER_BOX", "BLACK_SHULKER_BOX"
    ),

    // Check if enchanted items should be considered valuable
    var valuableItemsCheckEnchantments: Boolean = true,

    // Custom model data items (format: "MATERIAL:custom_model_data")
    var valuableCustomModelDataItems: List<String> = emptyList(),

    // =====================================
    // Physical Item Currency System
    // =====================================
    // Use a single physical item as guild currency instead of Vault economy
    // When enabled, ALL transactions use this item from the guild vault chest
    // This mode requires bankMode to be "PHYSICAL" (not VIRTUAL or BOTH)
    var usePhysicalCurrency: Boolean = false,

    // The Bukkit Material to use as currency (e.g., "RAW_GOLD", "DIAMOND", "EMERALD")
    var physicalCurrencyMaterial: String = "RAW_GOLD",

    // Simple 1:1 ratio - each item = 1 currency unit
    // Example: If daily_war_cost = 10, it requires 10 RAW_GOLD items
    var physicalCurrencyItemValue: Int = 1,

    // Items must be physically in the guild vault chest (not virtual tracking)
    var physicalCurrencyRequireVaultChest: Boolean = true,

    // Physical Currency Fee Settings (flat item amounts)
    var physicalDepositFee: Int = 0,         // Fee when depositing items (0 = no fee)
    var physicalWithdrawalFee: Int = 1,      // Fee when withdrawing items
    var physicalTransactionMinimum: Int = 1, // Minimum transaction size in items

    // Physical Currency War Costs (in item amounts)
    var physicalDailyWarCost: Int = 10,        // Daily cost to maintain war (10 RAW_GOLD)
    var physicalWarDeclarationCost: Int = 100, // Cost to declare war (100 RAW_GOLD)

    // Compressable blocks - Define materials that can be compressed/uncompressed
    // Format: "COMPRESSED_MATERIAL:BASE_MATERIAL:RATIO"
    // Example: "RAW_GOLD_BLOCK:RAW_GOLD:9" means 1 RAW_GOLD_BLOCK counts as 9 RAW_GOLD
    var compressableBlocks: List<String> = listOf("RAW_GOLD_BLOCK:RAW_GOLD:9")
)

data class CombatConfig(
    // Anti-farming
    var killCooldownMinutes: Int = 5,
    var samePlayerKillLimit: Int = 3,
    var antiGriefingEnabled: Boolean = true,
    
    // War System
    var warDeclarationCooldownHours: Int = 24,
    var warFarmingCooldownHours: Int = 1,
    var warDurationHours: Int = 720, // 30-day maximum for timed wars
    var warEndGracePeriodMinutes: Int = 30,
    var maxSimultaneousWars: Int = 3,
    var warKillWinTarget: Int = 25,
    /** Largest kill objective a guild may choose for a war (REQ-230). */
    var warKillTargetMax: Int = 50,

    // Experience and Rewards
    var killExperience: Int = 10,
    var warWinExperience: Int = 500,
    var warLoseExperience: Int = 100
)

data class ChatConfig(
    // Rate Limiting
    var announceCooldownMinutes: Int = 30,
    var pingCooldownMinutes: Int = 5,
    var maxMessageLength: Int = 256,
    
    // Channels
    var defaultChannelVisibility: Boolean = true,
    var allyChatEnabled: Boolean = true,
    var partyChatEnabled: Boolean = true,
    var guildChatEnabled: Boolean = true,
    
    // Emojis and Formatting
    var enableEmojis: Boolean = true,
    var emojiPermissionPrefix: String = "lumaguilds.emoji",
    var maxEmojisPerMessage: Int = 5,
    var coloredChatEnabled: Boolean = true
)


data class UIConfig(
    // Menu Items with Custom Model Data
    var guildMenuItem: MenuItemConfig = MenuItemConfig("BANNER", "Guild", 732100),
    var bankMenuItem: MenuItemConfig = MenuItemConfig("GOLD_INGOT", "Bank", 732101),
    var rankMenuItem: MenuItemConfig = MenuItemConfig("GOLDEN_HELMET", "Ranks", 732102),
    var relationMenuItem: MenuItemConfig = MenuItemConfig("COMPASS", "Relations", 732103),
    var warMenuItem: MenuItemConfig = MenuItemConfig("DIAMOND_SWORD", "Wars", 732104),
    var modeMenuItem: MenuItemConfig = MenuItemConfig("SHIELD", "Mode", 732105),
    var homeMenuItem: MenuItemConfig = MenuItemConfig("BED", "Home", 732106),
    var leaderboardMenuItem: MenuItemConfig = MenuItemConfig("ITEM_FRAME", "Leaderboards", 732107),
    var chatMenuItem: MenuItemConfig = MenuItemConfig("WRITABLE_BOOK", "Chat", 732108),
    var partyMenuItem: MenuItemConfig = MenuItemConfig("CAKE", "Party", 732109),
    
    // Navigation Items
    var backButton: MenuItemConfig = MenuItemConfig("ARROW", "Back", 732200),
    var nextButton: MenuItemConfig = MenuItemConfig("ARROW", "Next", 732201),
    var confirmButton: MenuItemConfig = MenuItemConfig("EMERALD", "Confirm", 732202),
    var cancelButton: MenuItemConfig = MenuItemConfig("REDSTONE", "Cancel", 732203),
    var closeButton: MenuItemConfig = MenuItemConfig("BARRIER", "Close", 732204),
    
    // Status Indicators
    var onlineIndicator: MenuItemConfig = MenuItemConfig("LIME_DYE", "Online", 732300),
    var offlineIndicator: MenuItemConfig = MenuItemConfig("GRAY_DYE", "Offline", 732301),
    var peacefulModeIndicator: MenuItemConfig = MenuItemConfig("WHITE_BANNER", "Peaceful", 732302),
    var hostileModeIndicator: MenuItemConfig = MenuItemConfig("RED_BANNER", "Hostile", 732303),
    
    // Rank Indicators
    var ownerIcon: MenuItemConfig = MenuItemConfig("GOLDEN_CROWN", "Owner", 732400),
    var coOwnerIcon: MenuItemConfig = MenuItemConfig("GOLDEN_HELMET", "Co-Owner", 732401),
    var adminIcon: MenuItemConfig = MenuItemConfig("IRON_HELMET", "Admin", 732402),
    var modIcon: MenuItemConfig = MenuItemConfig("LEATHER_HELMET", "Mod", 732403),
    var memberIcon: MenuItemConfig = MenuItemConfig("PLAYER_HEAD", "Member", 732404),
    
    // Menu Settings
    var menuSize: Int = 54,
    var enableMenuAnimations: Boolean = true,
    var menuUpdateIntervalTicks: Int = 20
)

data class MenuItemConfig(
    val material: String,
    val name: String,
    val customModelData: Int? = null,
    val enchanted: Boolean = false
)

data class TeamRolePermissions(
    var roleMappings: Map<String, Set<String>> = defaultRoleMappings(),
    var defaultPermissions: Set<String> = setOf("VIEW"),
    var cacheInvalidationDelaySeconds: Int = 5
) {
    companion object {
        fun defaultRoleMappings(): Map<String, Set<String>> = mapOf(
            "Owner" to setOf("BUILD", "HARVEST", "CONTAINER", "DISPLAY", "VEHICLE", "SIGN", "REDSTONE", "DOOR", "TRADE", "HUSBANDRY", "DETONATE", "EVENT", "SLEEP", "VIEW"),
            "Co-Owner" to setOf("BUILD", "HARVEST", "CONTAINER", "DISPLAY", "VEHICLE", "SIGN", "REDSTONE", "DOOR", "TRADE", "HUSBANDRY", "DETONATE", "EVENT", "SLEEP", "VIEW"),
            "Admin" to setOf("BUILD", "HARVEST", "CONTAINER", "DISPLAY", "VEHICLE", "SIGN", "REDSTONE", "DOOR", "TRADE", "HUSBANDRY", "VIEW"),
            "Mod" to setOf("BUILD", "HARVEST", "CONTAINER", "DISPLAY", "VEHICLE", "SIGN", "VIEW"),
            "Member" to setOf("HARVEST", "CONTAINER", "VIEW")
        )
    }
}

data class PartyConfig(
    // Party Creation
    var maxPartyNameLength: Int = 32,
    var minPartyNameLength: Int = 1,
    var defaultPartyDurationHours: Int = 24,
    var maxSimultaneousPartiesPerGuild: Int = 3,

    // Party Chat
    var partyChatEnabled: Boolean = true,
    var partyChatPriority: Int = 100,
    var chatInputListenerPriority: String = "HIGHEST", // HIGHEST, HIGH, NORMAL, LOW, LOWEST
    var partyChatListenerPriority: String = "LOWEST", // Event priority for party chat auto-routing after /pc switch (LOWEST = runs first, before ChatControl)

    // Role Restrictions
    var allowRoleRestrictions: Boolean = true,
    var defaultToAllMembers: Boolean = true
)

/** REQ-154 member credits. Disabled unless an operator enables them. */
data class PrestigeMemberCreditsConfig(
    var enabled: Boolean = false,
    var minTenureHours: Long = 24,
    var commands: List<String> = emptyList(),
    var firstReachCommands: List<String> = emptyList(),
)

/** REQ-164 prestige fanfare switches. */
data class PrestigeFanfareConfig(
    var enabled: Boolean = true,
    var serverWide: Boolean = true,
    var memberTitle: Boolean = true,
    /** REQ-251: members on Java with the pack see the animated rank-up instead of the plain title. */
    var memberAnimation: Boolean = true,
)

/** Uncoloured fallback; the shipped config.yml carries the coloured badges. */
val DEFAULT_PRESTIGE_BADGES = listOf("", "✦I", "✦II", "✦III", "✦IV", "✦V", "✦VI")

data class PrestigeConfig(
    var enabled: Boolean = true,
    var maxCount: Int = 6,
    // REQ-178: 20% below the original 10k/20k/30k fees (Fain, 2026-11-09).
    var fees: List<Long> = listOf(8_000L, 16_000L, 24_000L, 24_000L, 24_000L, 24_000L),
    var memberCredits: PrestigeMemberCreditsConfig = PrestigeMemberCreditsConfig(),
    /** REQ-155 placeholder badges; index 0 is "no prestige". */
    var badges: List<String> = DEFAULT_PRESTIGE_BADGES,
    var fanfare: PrestigeFanfareConfig = PrestigeFanfareConfig(),
    var carryOver: PrestigeCarryOverConfig = PrestigeCarryOverConfig(),
    var perks: PrestigePerksConfig = PrestigePerksConfig(),
    var discord: net.lumalyte.lg.application.services.PrestigeDiscordSettings =
        net.lumalyte.lg.application.services.PrestigeDiscordSettings(),
) {
    init {
        require(maxCount in 1..6) { "Prestige lifetime maximum must be between 1 and 6" }
        require(fees.size >= maxCount && fees.take(maxCount).all { it > 0 }) {
            "Prestige fees must define a positive fee for every allowed prestige"
        }
    }

    fun feeFor(currentPrestigeCount: Int): Long {
        require(currentPrestigeCount in 0 until maxCount)
        return fees[currentPrestigeCount]
    }
}

/** REQ-180, REQ-181: the prestige tier at which each practical perk unlocks. */
data class PrestigePerksConfig(
    val secondAllyHomeTier: Int = 2,
    val extraStallTier: Int = 3,
    /** REQ-242: the tier that unlocks a second guild vault. */
    val secondVaultTier: Int = 6,
)

/** REQ-175: XP earned past level 100 can start the next climb, up to the start of [landingLevel]. */
data class PrestigeCarryOverConfig(
    var enabled: Boolean = false,
    var landingLevel: Int = 5,
) {
    init {
        require(landingLevel in 1..99) { "Prestige carry-over landing level must be between 1 and 99" }
    }
}

/** REQ-178: every guild earns [multiplier] times activity XP on [days] in [zone]. */
data class WeekendBoostConfig(
    val enabled: Boolean = true,
    val multiplier: Double = 2.0,
    val days: Set<java.time.DayOfWeek> = setOf(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY),
    val zone: java.time.ZoneId = java.time.ZoneId.of("America/New_York"),
) {
    init {
        require(multiplier.isFinite() && multiplier >= 1.0) { "Weekend XP multiplier must be at least 1" }
    }
}

data class ProgressionConfig(
    var maxLevel: Int = 100,
    val prestige: PrestigeConfig = PrestigeConfig(),
    val shopXp: net.lumalyte.lg.domain.values.GuildShopXpPolicy = net.lumalyte.lg.domain.values.GuildShopXpPolicy(),

    // Experience values for different activities
    var bankDepositXpPer100: Int = 1,
    var memberJoinedXp: Int = 50,
    var playerKillXp: Int = 25,
    var mobKillXp: Int = 2,
    var cropBreakXp: Int = 1,
    var blockBreakXp: Int = 1,
    var blockPlaceXp: Int = 1,
    var craftingXp: Int = 2,
    var smeltingXp: Int = 2,
    var brewingXp: Int = 3,
    var fishingXp: Int = 3,
    var enchantingXp: Int = 10,
    var claimCreatedXp: Int = 100,
    var warWonXp: Int = 500,

    // Rate limiting settings
    var xpCooldownMs: Long = 5000L,
    var maxXpPerBatch: Int = 50,

    // Leveling curve settings
    var baseXp: Double = 500.0,
    var levelExponent: Double = 1.15,
    var linearBonusPerLevel: Int = 150,

    val sourcePolicies: Map<ExperienceSource, ExperiencePolicy> = ChapterTwoExperiencePolicies.defaults(),
    val materialPools: Map<String, Set<String>> = ChapterTwoTargetPools.defaultMaterials(),
    val entityPools: Map<String, Set<String>> = ChapterTwoTargetPools.defaultEntities(),

    // Experience transaction retention
    // 0 in either field disables the cleanup task entirely.
    var transactionRetentionDays: Int = 90,
    var transactionCleanupIntervalHours: Int = 24,
    val xpBoost: net.lumalyte.lg.domain.values.ExperienceBoost? = null,
    val weekendBoost: WeekendBoostConfig = WeekendBoostConfig()
)

object ChapterTwoExperiencePolicies {
    fun defaults(): Map<ExperienceSource, ExperiencePolicy> {
        val policies = ExperienceSource.entries.associateWith { source ->
            ExperiencePolicy(source, source.defaultPool, 0, 0, CapPeriod.UNLIMITED, false)
        }.toMutableMap()

        fun enabled(source: ExperienceSource, award: Int, cap: Int, period: CapPeriod, pool: String = source.defaultPool) {
            policies[source] = ExperiencePolicy(source, pool, award, cap, period, true)
        }

        enabled(ExperienceSource.BANK_DEPOSIT, 1, 500, CapPeriod.DAILY)
        enabled(ExperienceSource.QUALIFIED_RECRUIT, 1_000, 5_000, CapPeriod.WEEKLY)
        enabled(ExperienceSource.PRE_CAP_WAR_WIN, 10_000, 20_000, CapPeriod.WEEKLY)
        enabled(ExperienceSource.PLAYER_KILL, 100, 6_000, CapPeriod.DAILY)
        enabled(ExperienceSource.MOB_KILL, 2, 6_000, CapPeriod.DAILY)
        enabled(ExperienceSource.CROP_BREAK, 5, 12_000, CapPeriod.DAILY)
        enabled(ExperienceSource.BLOCK_BREAK, 2, 12_000, CapPeriod.DAILY)
        enabled(ExperienceSource.BLOCK_PLACE, 3, 13_500, CapPeriod.DAILY)
        enabled(ExperienceSource.SMELTING, 5, 9_000, CapPeriod.DAILY)
        enabled(ExperienceSource.BREWING, 30, 9_000, CapPeriod.DAILY)
        enabled(ExperienceSource.FISHING, 25, 11_250, CapPeriod.DAILY)
        enabled(ExperienceSource.ENCHANTING, 75, 11_250, CapPeriod.DAILY)
        enabled(ExperienceSource.EXPLORATION_MILESTONE, 50, 11_250, CapPeriod.DAILY)

        enabled(ExperienceSource.COAL_ORE, 5, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.COPPER_ORE, 5, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.IRON_ORE, 8, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.LAPIS_ORE, 8, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.REDSTONE_ORE, 8, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.GOLD_ORE, 10, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.NETHER_QUARTZ_ORE, 10, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.DIAMOND_ORE, 20, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.EMERALD_ORE, 20, 18_000, CapPeriod.DAILY)
        enabled(ExperienceSource.ANCIENT_DEBRIS, 40, 18_000, CapPeriod.DAILY)

        enabled(ExperienceSource.CRAFT_COMMON, 1, 12_000, CapPeriod.DAILY)
        enabled(ExperienceSource.CRAFT_UTILITY, 5, 12_000, CapPeriod.DAILY)
        enabled(ExperienceSource.CRAFT_EQUIPMENT, 10, 12_000, CapPeriod.DAILY)
        enabled(ExperienceSource.CRAFT_RARE, 20, 12_000, CapPeriod.DAILY)

        enabled(ExperienceSource.ENDER_DRAGON_KILL, 1_200, 12_000, CapPeriod.WEEKLY)
        enabled(ExperienceSource.WITHER_KILL, 700, 10_500, CapPeriod.WEEKLY)
        enabled(ExperienceSource.ELDER_GUARDIAN_KILL, 500, 7_500, CapPeriod.WEEKLY)
        enabled(ExperienceSource.WARDEN_KILL, 600, 6_000, CapPeriod.WEEKLY)

        enabled(ExperienceSource.WEEKLY_ACTIVITY, 1, 0, CapPeriod.UNLIMITED)
        enabled(ExperienceSource.GUILD_ADVANCEMENT, 1, 0, CapPeriod.UNLIMITED)
        enabled(ExperienceSource.ADMIN_BONUS, 1, 0, CapPeriod.UNLIMITED)
        return policies.toMap()
    }
}

object ChapterTwoTargetPools {
    fun defaultMaterials(): Map<String, Set<String>> = mapOf(
        // REQ-257: natural ground, stone and logs players actually dig and chop.
        "common_break" to setOf(
            "GRASS_BLOCK", "DIRT", "COARSE_DIRT", "PODZOL", "MYCELIUM", "ROOTED_DIRT", "MUD", "CLAY", "MOSS_BLOCK", "STONE", "DEEPSLATE", "TUFF", "ANDESITE", "DIORITE", "GRANITE", "CALCITE", "SANDSTONE", "RED_SANDSTONE", "SAND", "RED_SAND", "GRAVEL", "SNOW_BLOCK", "NETHERRACK", "SOUL_SAND", "SOUL_SOIL", "BLACKSTONE", "BASALT", "END_STONE", "OAK_LOG", "SPRUCE_LOG", "BIRCH_LOG", "JUNGLE_LOG", "ACACIA_LOG", "DARK_OAK_LOG", "MANGROVE_LOG", "CHERRY_LOG", "PALE_OAK_LOG", "CRIMSON_STEM", "WARPED_STEM",
        ),
        "common_place" to setOf("DIRT", "STONE", "COBBLESTONE", "OAK_PLANKS", "SPRUCE_PLANKS", "BRICKS"),
        "common_craft" to setOf("STICK", "TORCH", "CHEST", "CRAFTING_TABLE"),
        "utility_craft" to setOf("BUCKET", "COMPASS", "CLOCK", "FISHING_ROD"),
        "equipment_craft" to setOf("IRON_PICKAXE", "IRON_SWORD", "DIAMOND_PICKAXE", "DIAMOND_SWORD"),
        "rare_craft" to setOf("BEACON", "ENDER_CHEST", "ENCHANTING_TABLE"),
    )

    fun defaultEntities(): Map<String, Set<String>> = mapOf(
        // REQ-257: every hostile mob except the bosses, which have their own sources; neutral mobs stay out.
        "normal_mobs" to setOf(
            "ZOMBIE", "ZOMBIE_VILLAGER", "HUSK", "DROWNED", "SKELETON", "STRAY", "BOGGED", "WITHER_SKELETON", "CREEPER", "SPIDER", "CAVE_SPIDER", "ENDERMAN", "ENDERMITE", "SILVERFISH", "WITCH", "SLIME", "MAGMA_CUBE", "BLAZE", "GHAST", "PHANTOM", "GUARDIAN", "PILLAGER", "VINDICATOR", "EVOKER", "RAVAGER", "VEX", "HOGLIN", "ZOGLIN", "PIGLIN_BRUTE", "SHULKER", "BREEZE", "CREAKING",
        ),
    )
}

data class BedrockConfig(
    // Enable/Disable Bedrock menu system
    var bedrockMenusEnabled: Boolean = true,
    var forceBedrockMenus: Boolean = false, // If true, Java players also get Bedrock menus

    // Fallback behavior
    var fallbackToJavaMenus: Boolean = true, // If Bedrock menus fail, fallback to Java
    var fallbackOnFloodgateUnavailable: Boolean = true,
    var fallbackOnCumulusUnavailable: Boolean = true,

    // Java chest menus seen by Bedrock players (opt-in: Geyser custom-item mappings may already
    // draw the lg_ icons and menu art for Bedrock, and these would override them)
    var javaMenuVanillaIcons: Boolean = false, // send vanilla items instead of Nexo menu icons
    var javaMenuPlainTitles: Boolean = false, // drop the font-glyph background from themed titles

    // Performance tuning
    var formCacheEnabled: Boolean = true,
    var formCacheSize: Int = 100,
    var formCacheExpirationMinutes: Int = 30,
    var maxFormButtons: Int = 8, // Maximum buttons per SimpleForm page
    var formTimeoutSeconds: Int = 300, // 5 minutes

    // Menu-specific settings
    var enableBedrockConfirmations: Boolean = true,
    var enableBedrockSelections: Boolean = true,
    var enableBedrockCustomForms: Boolean = true,

    // Image configuration
    var imageSource: ImageSource = ImageSource.URL, // URL or RESOURCE_PACK
    // Empty URL = text-only button (no external image dependency; via.placeholder.com is dead since 2023)
    var defaultButtonImageUrl: String = "",
    var defaultButtonImagePath: String = "textures/ui/icon.png",

    // Guild-specific images
    var guildMembersIconUrl: String = "",
    var guildMembersIconPath: String = "textures/ui/members.png",
    var guildSettingsIconUrl: String = "",
    var guildSettingsIconPath: String = "textures/ui/settings.png",
    var guildBankIconUrl: String = "",
    var guildBankIconPath: String = "textures/ui/bank.png",
    var guildWarsIconUrl: String = "",
    var guildWarsIconPath: String = "textures/ui/wars.png",
    var guildHomeIconUrl: String = "",
    var guildHomeIconPath: String = "textures/ui/home.png",
    var guildTagIconUrl: String = "",
    var guildTagIconPath: String = "textures/ui/tag.png",

    // Action-specific images
    var confirmIconUrl: String = "",
    var confirmIconPath: String = "textures/ui/confirm.png",
    var cancelIconUrl: String = "",
    var cancelIconPath: String = "textures/ui/cancel.png",
    var backIconUrl: String = "",
    var backIconPath: String = "textures/ui/back.png",
    var closeIconUrl: String = "",
    var closeIconPath: String = "textures/ui/close.png",
    var editIconUrl: String = "",
    var editIconPath: String = "textures/ui/edit.png",
    var deleteIconUrl: String = "",
    var deleteIconPath: String = "textures/ui/delete.png",

    // Debug and logging
    var debugBedrockMenus: Boolean = false,
    var logFormInteractions: Boolean = false,

    // Independent stall art; existing bank settings remain authoritative for the bank.
    var guildStallsIconUrl: String = "",
    var guildStallsIconPath: String = "textures/ui/stall.png"
)

data class MariaDBConfig(
    var host: String = "localhost",
    var port: Int = 3306,
    var database: String = "lumaguilds",
    var username: String = "root",
    var password: String = "password",
    var pool: MariaDBPoolConfig = MariaDBPoolConfig()
)

data class MariaDBPoolConfig(
    var maximumPoolSize: Int = 10,
    var minimumIdle: Int = 2,
    var connectionTimeout: Long = 30000,
    var idleTimeout: Long = 600000,
    var maxLifetime: Long = 1800000
)

enum class ImageSource {
    URL, RESOURCE_PACK
}

data class NameFilterConfig(
    var enabled: Boolean = false,
    // Regex patterns to block. Applied after normalization. Use \b for word boundaries.
    var blockedPatterns: List<String> = listOf(
        "\\bn[i1]gg[3e]r",
        "\\bf[a@4]gg?[0o]t",
        "\\btr[a@4]nn?[y1]",
        "\\bf[a@4]g",
        "\\bsh[i1]t",
        "\\b([a@4][s\\$]{2})\\b",
        "\\bb[i1]tch",
        "\\bcunt",
        "\\bd[i1]ck",
        "\\bwh[0o]r[3e]",
        "\\bsl[uü]t",
        "\\bk[y1]ke",
        "\\bch[i1]nk",
        "\\bw[0o]p",
        "\\bg[0o]ok",
        "\\br[3e]t[a@4]rd",
        "\\bh[i1]tl[3e]r",
        "\\bn[a@4][z\\$][i1]",
        "\\bp[3e]d[0o]",
        "\\br[a@4]p[3e]",
        // Geopolitical
        "\\bj[3e]w\\b",
        "\\b[i1][s\\$]r[a@4][3e]l\\b",
        "\\bp[a@4]l[3e][s\\$]t[i1]n[3e]\\b",
        "\\bh[a@4]m[a@4][s\\$]\\b",
        "\\b[i1]nt[i1]f[a@4]d[a@4]\\b",
        "\\bz[i1][0o]n[i1][s\\$]t\\b",
        "\\bh[3e]zb[0o]ll[a@4]h\\b",
        "\\bp[uü]t[i1]n\\b",
        "\\br[uü][s\\$][s\\$][i1][a@4]\\b",
        "\\b[a@4]p[a@4]rth[3e][i1]d\\b",
        "\\bg[3e]n[0o]c[i1]d[3e]\\b",
        // US politics
        "\\btr[uü]mp\\b",
        "\\bb[i1]d[3e]n\\b",
        "\\bm[a@4]g[a@4]\\b",
        "\\bw[0o]k[3e]\\b",
        "\\bl[i1]bt[a@4]rd\\b",
        "\\bk[a@4]m[a@4]l[a@4]\\b",
        "\\bd[3e][s\\$][a@4]nt[i1][s\\$]\\b",
        "\\bh[a@4]rr[i1][s\\$]\\b",
        "\\b[0o]b[a@4]m[a@4]\\b",
        "\\bcl[i1]nt[0o]n\\b",
        // Atrocity figures / orgs
        "\\b[i1]df\\b",
        "\\b[s\\$]t[a@4]l[i1]n\\b",
        "\\bm[a@4][0o]\\b",
        "\\bp[0o]l p[0o]t\\b",
        "\\bm[uü][s\\$][s\\$][0o]l[i1]n[i1]\\b",
        "\\bfr[a@4]nc[0o]\\b",
        "\\bp[i1]n[0o]ch[3e]t\\b",
        "\\bm[i1]l[0o][s\\$][3e]v[i1]c\\b",
        "\\bb[i1]n l[a@4]d[3e]n\\b",
        "\\b[i1][s\\$][i1][s\\$]\\b",
        "\\b[a@4]l q[a@4][3e]d[a@4]\\b",
        "\\bt[a@4]l[i1]b[a@4]n\\b",
        "\\bkkk\\b",
        "\\bk[uü] kl[uü]x\\b",
        "\\b[h#]a[s\\$][s\\$][a@4]n\\b",
        // Atrocity groups / regimes
        "\\bw[a@4]ff[3e]n [s\\$][s\\$]\\b",
        "\\bw[3e]hrm[a@4]cht\\b",
        "\\bg[3e][s\\$]t[a@4]p[0o]\\b",
        "\\bkmh?[3e]r r[0o][uü]g[3e]\\b",
        "\\b[i1]nt[3e]r[a@4]h[a@4]mw[3e]\\b",
        "\\bj[a@4]nj[a@4]w[3e]{2}d\\b",
        "\\bb[0o]k[0o] h[a@4]r[a@4]m\\b",
        "\\b[s\\$][3e]nd[3e]r[0o] l[uü]m[i1]n[0o][s\\$][0o]\\b",
        "\\b[uü][s\\$]t[a@4][s\\$]h[a@4]\\b",
        "\\br[3e]d [a@4]rmy\\b",
        "\\bp[3e][0o]pl[3e][s\\$]? [a@4]rmy\\b",
        "\\bbl[a@4]ck [s\\$][3e]pt[3e]mb[3e]r\\b",
        "\\br[3e]d br[i1]g[a@4]d[3e]\\b",
        "\\bbr[i1]g[a@4]t[3e] r[0o][s\\$]{2}[3e]\\b",
        "\\bb[a@4]{2}d[3e]r m[3e][i1]nh[0o]f\\b",
        "\\bch[3e]k[a@4]\\b",
        "\\bnkvd\\b",
        "\\bkgb\\b",
        "\\b[s\\$]t[a@4][s\\$][i1]\\b",
        "\\b[s\\$][a@4]v[a@4]k\\b",
        "\\b[i1]mp[3e]r[i1][a@4]l [a@4]rmy\\b",
        "\\br[3e]d [a@4]rmy f[a@4]ct[i1][0o]n\\b",
        "\\b[s\\$]h[i1]n[i1]ng p[a@4]th\\b",
        "\\b[a@4][uü]m [s\\$]h[i1]nr[i1]ky[0o]\\b",
        "\\b[3e][i1]n[s\\$][a@4]tzgr[uü]pp[3e]n\\b",
        "\\b[uü]n[i1]t 731\\b"
    ),
    var normalization: NameFilterNormalization = NameFilterNormalization()
)

data class NameFilterNormalization(
    // Map leet-speak characters: @→a, 1→i, 0→o, $→s, 3→e, 4→a, etc.
    var leetMap: Boolean = true,
    // Collapse repeated characters: "heeelllooo" → "hello"
    var collapseRepeats: Boolean = true
)

/** REQ-190: `base + per_step x floor(level / step_levels)`, at most [max]. */
data class MemberCapacityConfig(
    val enabled: Boolean = true,
    val base: Int = 10,
    val perStep: Int = 5,
    val stepLevels: Int = 5,
    val max: Int = 100,
) {
    init {
        require(base >= 1 && perStep >= 0 && stepLevels >= 1 && max >= base) { "Invalid member capacity settings" }
    }
}
