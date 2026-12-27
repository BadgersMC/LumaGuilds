package net.lumalyte.lg.infrastructure.placeholders

import net.lumalyte.lg.utils.GuildPlayerPresence
import net.lumalyte.lg.utils.RankNameContent

import net.lumalyte.lg.application.persistence.LeaderboardRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.*
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.infrastructure.services.NexoEmojiService
import net.lumalyte.lg.infrastructure.persistence.migrations.ChapterReadSQL
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import co.aikar.idb.Database
import net.lumalyte.lg.utils.ColorCodeUtils
import net.lumalyte.lg.domain.values.GuildLevelBoard
import net.lumalyte.lg.application.persistence.PrestigeHistory
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Explicit lazy collaborators for [LumaGuildsExpansion] (REQ-NEXUS-DI-1..3); each resolves on first use. */
data class LumaGuildsExpansionDependencies(
    val guildService: Lazy<GuildService>,
    val memberService: Lazy<MemberService>,
    val bankService: Lazy<BankService>,
    val killService: Lazy<KillService>,
    val rankService: Lazy<RankService>,
    val warService: Lazy<WarService>,
    val relationService: Lazy<RelationService>,
    val progressionRepository: Lazy<ProgressionRepository>,
    val progressionService: Lazy<ProgressionService>,
    val configService: Lazy<ConfigService>,
    val leaderboardRepository: Lazy<LeaderboardRepository>,
    val nexoEmojiService: Lazy<NexoEmojiService>,
    val questService: Lazy<QuestService>,
    val storage: Lazy<Storage<Database>>,
    val seasonalElo: Lazy<net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator>,
    val prestigeHistory: Lazy<PrestigeHistory>,
    val prestigeStandings: Lazy<net.lumalyte.lg.application.services.GuildPrestigeStandings>,
)

/**
 * PlaceholderAPI expansion for LumaGuilds plugin.
 * Provides placeholders for guild information in chat, scoreboards, and other plugins.
 *
 * Available placeholders:
 * - %lumaguilds_guild_name% - Player's guild name
 * - %lumaguilds_guild_tag% - Player's guild tag, MiniMessage rendered to legacy §-codes (chat-safe)
 * - %lumaguilds_guild_tag_minimessage% - Player's guild tag normalized to MiniMessage (proxy/MiniMessage-safe, e.g. Velocitab)
 * - %lumaguilds_guild_prestige_badge_minimessage% - Prestige badge as MiniMessage (Velocitab-safe)
 * - %lumaguilds_guild_tag_raw% - Raw tag string as stored (may contain MiniMessage tags)
 * - %lumaguilds_guild_tag_plain% - Tag with all formatting stripped
 * - %lumaguilds_guild_emoji% - Player's guild emoji (converted to %nexo_<emoji>% format for backend tab/scoreboard/chat)
 * - %lumaguilds_guild_emoji_minimessage% - Player's guild emoji as Nexo glyph tag (<glyph:emoji>) for MiniMessage formatters (Velocitab via NexoProxy)
 * - %lumaguilds_guild_emoji_font% - Player's guild emoji as raw font fragment (<font:<glyphfont>><char></font>) for MiniMessage consumers without glyph-tag support (UnlimitedNameTags, IC-DiscordSRV-Addon playerlist, Velocitab via PapiProxyBridge)
 * - %lumaguilds_guild_level% - Player's guild level
 * - %lumaguilds_guild_balance% - Player's guild bank balance
 * - %lumaguilds_guild_members% - Player's guild member count
 * - %lumaguilds_guild_rank% - Player's rank in guild
 * - %lumaguilds_guild_mode% - Player's guild mode (Peaceful/Hostile)
 * - %lumaguilds_has_guild% - Whether player has a guild (true/false)
 * - %lumaguilds_guild_kills% - Player's guild total kills
 * - %lumaguilds_guild_deaths% - Player's guild total deaths
 * - %lumaguilds_guild_kdr% - Player's guild K/D ratio
 * - %lumaguilds_rel_<player>_status% - Relationship with another player (🔴 enemy, 🔵 ally, 🟢 teammate, ⚪ truce, blank neutral)
 *
 * Progression detail (player's guild):
 * - %lumaguilds_guild_age_days% - Days since guild creation
 * - %lumaguilds_guild_xp_total% - Total experience earned
 * - %lumaguilds_guild_xp_this_level% - Experience earned in current level
 * - %lumaguilds_guild_xp_next_level% - Experience needed to complete current level
 * - %lumaguilds_guild_xp_to_next% - Experience remaining to level up
 * - %lumaguilds_guild_xp_progress_pct% - Percent progress through current level (e.g. "62.5")
 * - %lumaguilds_guild_online_members% - Member count currently online
 *
 * Player's guild rank in each leaderboard (returns "" if not in top 25):
 * - %lumaguilds_guild_rank_level%
 * - %lumaguilds_guild_rank_balance%
 * - %lumaguilds_guild_rank_activity%
 * - %lumaguilds_guild_rank_members%
 * - %lumaguilds_guild_rank_age%
 *
 * Global:
 * - %lumaguilds_guild_total_count% - Total guild count on the server
 * - %lumaguilds_permanent_level% - Permanent progression level
 * - %lumaguilds_permanent_xp% - Total permanent experience
 * - %lumaguilds_permanent_xp_to_next% - Experience remaining to next level
 * - %lumaguilds_source_<name>_used% - Current period XP used by source pool
 * - %lumaguilds_source_<name>_remaining% - Current period XP remaining, empty when unlimited
 *
 * Top-N leaderboard (cached 30s, top 25):
 *   Format: %lumaguilds_top_<category>_<rank>_<field>%
 *   category = level | balance | activity | members | age
 *   rank     = 1..25 (1-based)
 *   field    = name | tag | tag_mm | tag_plain | id | value | level | members |
 *              balance | activity | age_days | emoji
 *   Examples:
 *     %lumaguilds_top_balance_1_name%
 *     %lumaguilds_top_level_3_value%
 *     %lumaguilds_top_activity_2_members%
 */
class LumaGuildsExpansion(
    dependencies: LumaGuildsExpansionDependencies,
) : PlaceholderExpansion() {

    private val guildService: GuildService by dependencies.guildService
    private val memberService: MemberService by dependencies.memberService
    private val bankService: BankService by dependencies.bankService
    private val killService: KillService by dependencies.killService
    private val rankService: RankService by dependencies.rankService
    private val warService: WarService by dependencies.warService
    private val relationService: RelationService by dependencies.relationService
    private val progressionRepository: ProgressionRepository by dependencies.progressionRepository
    private val progressionService: ProgressionService by dependencies.progressionService
    private val configService: ConfigService by dependencies.configService
    private val leaderboardRepository: LeaderboardRepository by dependencies.leaderboardRepository
    private val nexoEmojiService: NexoEmojiService by dependencies.nexoEmojiService
    private val questService: QuestService by dependencies.questService
    private val storage: Storage<Database> by dependencies.storage
    private val seasonalElo: net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator by dependencies.seasonalElo
    private val prestigeHistory by dependencies.prestigeHistory
    private val prestigeStandings: net.lumalyte.lg.application.services.GuildPrestigeStandings by dependencies.prestigeStandings

    // loadConfig() rebuilds the whole config, so badge settings share the 30s cache cycle.
    private data class CachedPrestigeSettings(val expiresAt: Instant, val badges: List<String>, val maxCount: Int)
    @Volatile private var prestigeSettingsCache: CachedPrestigeSettings? = null

    private val miniMessage = MiniMessage.miniMessage()
    private val plainSerializer = PlainTextComponentSerializer.plainText()
    private val legacySerializer = LegacyComponentSerializer.legacySection()

    // --- Top leaderboard cache (30s TTL) ---
    private data class CachedTop(val expiresAt: Instant, val rows: List<TopRow>)
    private data class TopRow(val guildId: UUID, val value: Double, val levelTier: Int? = null)
    private val topCache = ConcurrentHashMap<String, CachedTop>()
    private val topCacheTtlSeconds = 30L
    private data class CachedQuestState(
        val expiresAt: Instant,
        val weekId: String?,
        val progress: Map<String, net.lumalyte.lg.domain.entities.GuildQuestProgress>,
        val bonusAwarded: Boolean
    )
    private val questCache = ConcurrentHashMap<UUID, CachedQuestState>()
    private val questTopCache = ConcurrentHashMap<String, Pair<Instant, List<net.lumalyte.lg.domain.entities.GuildQuestProgress>>>()
    private val questRankCache = ConcurrentHashMap<String, Pair<Instant, String>>()

    override fun getIdentifier(): String = "lumaguilds"

    override fun getAuthor(): String = "LumaGuilds Team"

    override fun getVersion(): String = "1.0.0"

    override fun persist(): Boolean = true

    override fun canRegister(): Boolean = true

    override fun onPlaceholderRequest(player: Player?, identifier: String): String? {
        val ident = identifier.lowercase()

        // Global placeholders — no player required
        when {
            ident == "guild_total_count" -> return safeGuildCount()
            ident.startsWith("chapter_") -> return handleChapterPlaceholder(ident)
            ident.startsWith("top_") -> return handleTopPlaceholder(ident)
            ident in PERMANENT_PLACEHOLDERS && player == null -> return "0"
            ident.startsWith("source_") && player == null -> return if (ident.endsWith("_used")) "0" else ""
            ident.startsWith("guild_weekly_") -> {
                val guildId = player?.uniqueId?.let { memberService.getPlayerGuilds(it).firstOrNull() }
                return handleWeeklyQuestPlaceholder(ident, guildId)
            }
        }

        if (player == null) return null

        val playerId = player.uniqueId

        // Check if player has a guild
        val playerGuilds = memberService.getPlayerGuilds(playerId)
        val guildId = playerGuilds.firstOrNull() ?: return when (identifier) {
            "has_guild" -> "false"
            else -> "" // Return empty string for other placeholders if no guild
        }

        // Get guild information
        val guild = guildService.getGuild(guildId) ?: return ""
        // REQ-190: the member cap comes from the member service, not the flat reward number.
        if (ident == "guild_reward_member_capacity") {
            return runCatching { memberService.getMemberLimit(guildId).toString() }.getOrDefault("")
        }
        if (ident.startsWith("guild_reward_")) return RewardPlaceholder.value(ident, progressionService.getRewardState(guildId))
        if (ident.startsWith("source_")) return sourceUsagePlaceholder(guildId, ident)
        if (ident.startsWith("guild_prestige")) {
            val settings = prestigeSettings()
            return PrestigePlaceholder.value(ident, safePrestigeStanding(guildId), settings.badges, settings.maxCount) { nexoEmojiService.glyphFont(it) }
        }

        return when (identifier.lowercase()) {
            // Basic guild info
            "guild_name" -> guild.name
            "guild_tag" -> renderTagAsLegacy(guild)
            "guild_tag_minimessage" -> renderTagAsMiniMessage(guild)
            "guild_tag_raw" -> guild.tag ?: "§6${guild.name}"
            "guild_tag_plain" -> renderTagAsPlain(guild)
            "guild_emoji" -> convertEmojiToNexoPlaceholder(guild.emoji)
            "guild_emoji_minimessage" -> nexoEmojiService.emojiToGlyphTag(guild.emoji)
            "guild_emoji_font" -> nexoEmojiService.emojiToFontTag(guild.emoji)
            "guild_level" -> guild.level.toString()
            "guild_seasonal_elo" -> safeSeasonalElo(guildId)?.rating?.toString() ?: ""
            "guild_seasonal_level" -> safeSeasonalElo(guildId)?.displayLevel?.toString() ?: ""
            "guild_seasonal_rank" -> safeSeasonalElo(guildId)?.rank?.toString() ?: ""
            "guild_rating_eligible" -> (safeSeasonalElo(guildId)?.eligible ?: false).toString()
            // BankService.getBalance resolves to the unified guild balance (store B: vault gold),
            // the single source of truth shared by /g bal, /g baltop, /g menu -> Bank and the vault.
            "guild_balance" -> safeBalance(guildId).toString()
            "guild_mode" -> guild.mode.toString()
            "has_guild" -> "true"

            // Age and progression detail
            "guild_age_days" -> Duration.between(guild.createdAt, Instant.now()).toDays().toString()
            "guild_xp_total" -> safeProgression(guildId)?.totalExperience?.toString() ?: "0"
            "guild_xp_this_level" -> safeProgression(guildId)?.experienceThisLevel?.toString() ?: "0"
            "guild_xp_next_level" -> safeProgression(guildId)?.experienceForNextLevel?.toString() ?: "0"
            "guild_xp_to_next" -> safeProgression(guildId)?.experienceToNextLevel?.toString() ?: "0"
            "guild_xp_progress_pct" -> {
                val p = safeProgression(guildId)
                if (p != null) String.format(Locale.ROOT, "%.1f", p.levelProgress * 100.0) else "0.0"
            }
            "permanent_level" -> safeProgression(guildId)?.currentLevel?.toString() ?: guild.level.toString()
            "permanent_xp" -> safeProgression(guildId)?.totalExperience?.toString() ?: "0"
            "permanent_xp_to_next" -> safeProgression(guildId)?.experienceToNextLevel?.toString() ?: "0"

            // This player's guild rank within each leaderboard
            "guild_rank_level" -> rankInTop("level", guildId)
            "guild_rank_balance" -> rankInTop("balance", guildId)
            "guild_rank_activity" -> rankInTop("activity", guildId)
            "guild_rank_members" -> rankInTop("members", guildId)
            "guild_rank_age" -> rankInTop("age", guildId)
            "guild_rank_prestige" -> rankInTop("prestige", guildId)

            // Online member count
            "guild_online_members" -> {
                try {
                    memberService.getGuildMembers(guildId).count {
                        GuildPlayerPresence.visible(Bukkit.getPlayer(it.playerId))
                    }.toString()
                } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:236", e); "0" }
            }

            // Member info
            "guild_members" -> memberService.getMemberCount(guildId).toString()
            "guild_rank" -> {
                val rankId = memberService.getPlayerRankId(playerId, guildId)
                if (rankId != null) {
                    val rank = rankService.getRank(rankId)
                    rank?.name?.let(RankNameContent::legacy) ?: "Unknown"
                } else {
                    "Unknown"
                }
            }

            // Kill stats
            "guild_kills" -> {
                try {
                    val killStats = killService.getGuildKillStats(guildId)
                    killStats.totalKills.toString()
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0"
                }
            }

            "guild_deaths" -> {
                try {
                    val killStats = killService.getGuildKillStats(guildId)
                    killStats.totalDeaths.toString()
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0"
                }
            }

            "guild_kdr" -> {
                try {
                    val killStats = killService.getGuildKillStats(guildId)
                    String.format("%.2f", killStats.killDeathRatio)
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0.00"
                }
            }

            // War stats
            "guild_wars_total" -> {
                try {
                    warService.getWarHistory(guildId, Int.MAX_VALUE).size.toString()
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0"
                }
            }

            "guild_wars_active" -> {
                try {
                    warService.getWarsForGuild(guildId).filter { it.isActive }.size.toString()
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0"
                }
            }

            // Performance stats
            "guild_efficiency" -> {
                try {
                    val killStats = killService.getGuildKillStats(guildId)
                    val totalActions = killStats.totalKills + killStats.totalDeaths
                    if (totalActions > 0) {
                        String.format("%.1f%%", (killStats.totalKills.toDouble() / totalActions) * 100)
                    } else {
                        "0.0%"
                    }
                } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
                    "0.0%"
                }
            }

            // Formatted display (combines multiple fields)
            "guild_display" -> {
                val parts = mutableListOf<String>()

                // Add emoji if available (convert to Nexo format)
                guild.emoji?.let {
                    val nexoEmoji = convertEmojiToNexoPlaceholder(it)
                    if (nexoEmoji.isNotEmpty()) {
                        parts.add(nexoEmoji)
                    }
                }

                // Add tag if available, otherwise name in gold
                parts.add(renderTagAsLegacy(guild))

                // Add level
                parts.add("[${guild.level}]")

                parts.joinToString(" ")
            }

            // Chat format (for use in chat plugins)
            "guild_chat_format" -> {
                val emoji = convertEmojiToNexoPlaceholder(guild.emoji)
                val tag = renderTagAsLegacy(guild)
                if (emoji.isNotEmpty()) {
                    "$emoji $tag"
                } else {
                    tag
                }
            }

            else -> {
                // Handle relational placeholders: %lumaguilds_rel_<player>_status%
                if (identifier.startsWith("rel_", ignoreCase = true)) {
                    return handleRelationalPlaceholder(player, identifier)
                }
                null // Placeholder not found
            }
        }
    }

    private fun handleWeeklyQuestPlaceholder(identifier: String, guildId: UUID?): String {
        return try {
            handleWeeklyQuestPlaceholderUnsafe(identifier, guildId)
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:362", e)
            ""
        }
    }

    private fun handleWeeklyQuestPlaceholderUnsafe(identifier: String, guildId: UUID?): String {
        val active = questService.activeQuestSet()
        if (identifier == "guild_weekly_quests_available") {
            return (active != null && active.startsAt <= Instant.now() && active.endsAt > Instant.now() && active.quests.isNotEmpty()).toString()
        }
        if (identifier == "guild_weekly_quests_time_remaining") return net.lumalyte.lg.utils.QuestDisplayFormatter.duration(questService.timeRemaining())
        if (identifier == "guild_weekly_quests_count" || identifier == "guild_weekly_quests_total") {
            return active?.quests?.size?.toString() ?: "0"
        }
        if (identifier == "guild_weekly_quests_bonus_exp") return questService.fullSetBonusExperience.toString()
        val state = guildId?.let(::cachedQuestState)
        if (identifier == "guild_weekly_quests_bonus_awarded") return (state?.bonusAwarded ?: false).toString()

        val progress = state?.progress.orEmpty()
        if (identifier == "guild_weekly_quests_completed") {
            return active?.quests?.count { quest ->
                quest.targetCount > 0 && (progress[quest.id]?.currentCount ?: 0) >= quest.targetCount
            }?.toString() ?: "0"
        }
        if (identifier == "guild_weekly_quests_all_completed") {
            val milestones = active?.quests?.filter { it.targetCount > 0 }.orEmpty()
            return (milestones.isNotEmpty() && milestones.all { (progress[it.id]?.currentCount ?: 0) >= it.targetCount }).toString()
        }

        val match = WEEKLY_QUEST_PATTERN.matchEntire(identifier) ?: return ""
        val index = match.groupValues[1].toIntOrNull()?.minus(1) ?: return ""
        val field = match.groupValues[2]
        val quest = active?.quests?.getOrNull(index) ?: return ""
        val topMatch = Regex("top_(\\d+)_(guild|score)").matchEntire(field)
        if (topMatch != null) {
            val position = topMatch.groupValues[1].toIntOrNull()?.takeIf { it in 1..100 } ?: return ""
            val key = "${active.weekId}:${quest.id}"
            val now = Instant.now()
            val rows = questTopCache[key]?.takeIf { it.first > now }?.second ?: run {
                // Bound storage to the active week and keep hologram polling off the full leaderboard path.
                questTopCache.keys.removeIf { !it.startsWith("${active.weekId}:") }
                questService.leaderboardFor(quest.id, 100).also { questTopCache[key] = now.plusSeconds(30) to it }
            }
            val row = rows.getOrNull(position - 1) ?: return ""
            return if (topMatch.groupValues[2] == "score") row.currentCount.toString()
                else guildService.getGuild(row.guildId)?.name.orEmpty()
        }
        val current = progress[quest.id]
        val count = current?.currentCount ?: 0
        val percentage = if (quest.targetCount > 0) ((count.coerceAtMost(quest.targetCount) * 100) / quest.targetCount) else 0
        return when (field) {
            "name" -> net.lumalyte.lg.utils.QuestDisplayFormatter.name(quest)
            "description" -> net.lumalyte.lg.utils.QuestDisplayFormatter.description(quest)
            "action" -> quest.action.name
            "target" -> quest.target.id
            "required" -> quest.targetCount.toString()
            "progress", "score" -> count.toString()
            "rank" -> guildId?.let { id ->
                val key = "${active.weekId}:${quest.id}:$id"
                val now = Instant.now()
                questRankCache[key]?.takeIf { it.first > now }?.second ?: run {
                    questRankCache.keys.removeIf { !it.startsWith("${active.weekId}:") }
                    questService.rankFor(id, quest.id)?.toString().orEmpty().also {
                        questRankCache[key] = now.plusSeconds(30) to it
                    }
                }
            }.orEmpty()
            "progress_percent" -> percentage.toString()
            "completed" -> (quest.targetCount > 0 && count >= quest.targetCount).toString()
            "claimed" -> (current?.claimed == true).toString()
            "reward_exp" -> quest.experienceReward.toString()
            else -> ""
        }
    }

    private fun cachedQuestState(guildId: UUID): CachedQuestState {
        val now = Instant.now()
        val weekId = questService.activeQuestSet()?.weekId
        questCache[guildId]?.takeIf { it.expiresAt.isAfter(now) && it.weekId == weekId }?.let { return it }
        return CachedQuestState(
            now.plusSeconds(topCacheTtlSeconds),
            weekId,
            questService.guildProgress(guildId).associateBy { it.questId },
            questService.isWeeklyBonusAwarded(guildId)
        ).also { questCache[guildId] = it }
    }

    /**
     * Handles relational placeholders for guild relationships
     * Format: %lumaguilds_rel_<playername>_status%
     * Returns: "🔴" for enemy (at war), "🔵" for ally, "🟢" for teammate (same guild), "⚪" for truce, "" for neutral
     */
    private fun handleRelationalPlaceholder(player: Player?, params: String): String? {
        if (player == null) return ""

        // Parse the relational placeholder: rel_<playername>_status
        val parts = params.split("_")
        if (parts.size < 3 || parts[0].lowercase() != "rel" || parts.last().lowercase() != "status") {
            return null // Invalid format
        }

        // Extract player name (everything between "rel_" and "_status")
        val otherPlayerName = parts.drop(1).dropLast(1).joinToString("_")

        // Find the other player by name
        val otherPlayer = Bukkit.getPlayer(otherPlayerName)?.takeIf { GuildPlayerPresence.visible(it, player) }
        if (otherPlayer == null) return "" // Player not online

        // Get guild IDs for both players
        val playerGuilds = memberService.getPlayerGuilds(player.uniqueId)
        val otherGuilds = memberService.getPlayerGuilds(otherPlayer.uniqueId)

        val playerGuildId = playerGuilds.firstOrNull()
        val otherGuildId = otherGuilds.firstOrNull()

        // If either player is not in a guild, they're neutral
        if (playerGuildId == null || otherGuildId == null) return ""

        // Same guild = teammate (green dot)
        if (playerGuildId == otherGuildId) return "🟢"

        // Check relations between guilds
        try {
            val relation = relationService.getRelation(playerGuildId, otherGuildId)
            // Only render the indicator for active relations; a PENDING ally request must
            // not be rendered as accepted, and an EXPIRED truce/enemy must not be rendered.
            if (relation != null && relation.isActive()) {
                return when (relation.type) {
                    net.lumalyte.lg.domain.entities.RelationType.ENEMY -> "🔴"  // Enemy/War
                    net.lumalyte.lg.domain.entities.RelationType.ALLY -> "🔵"   // Ally
                    net.lumalyte.lg.domain.entities.RelationType.TRUCE -> "⚪"  // Truce
                    net.lumalyte.lg.domain.entities.RelationType.NEUTRAL -> ""  // Neutral
                }
            }
        } catch (e: Exception) {
                    // PlaceholderAPI requires safe fallback - service errors must not bubble up
            // Relation service error, return neutral
        }

        // Default to neutral (no relation)
        return ""
    }

    /**
     * Formats large numbers with K/M suffixes for display
     */
    private fun formatNumber(number: Long): String {
        return when {
            number >= 1_000_000L -> "${number / 1_000_000L}M"
            number >= 1_000L -> "${number / 1_000L}K"
            else -> number.toString()
        }
    }

    /**
     * Converts emoji from Discord format (:emoji:) to Nexo placeholder format (%nexo_emoji%)
     * Examples:
     * - ":clown:" -> "%nexo_clown%"
     * - ":fire:" -> "%nexo_fire%"
     * - null or empty -> ""
     */
    private fun convertEmojiToNexoPlaceholder(emoji: String?): String {
        return nexoEmojiService.emojiToNexoPlaceholder(emoji)
    }

    // -----------------------------------------------------------------
    // Top-N leaderboard placeholders
    // Format: top_<category>_<rank>_<field>
    //   category: level | balance | activity | members | age
    //   rank: 1..N (1-based)
    //   field: name | raw_name | tag | tag_mm | tag_plain | id | value | level | members |
    //          balance | activity | age_days | emoji | emoji_mm
    // Examples: top_balance_1_name, top_level_3_value, top_activity_2_members
    // -----------------------------------------------------------------
    private fun handleTopPlaceholder(ident: String): String {
        val parts = ident.split("_")
        // expected: ["top", category, rank, field...]; field may have underscores
        if (parts.size < 4) return ""
        val category = parts[1]
        val rank = parts[2].toIntOrNull() ?: return ""
        if (rank < 1) return ""
        val field = parts.drop(3).joinToString("_")
        if (category !in TOP_CATEGORIES) return ""

        val rows = getTop(category)
        val row = rows.getOrNull(rank - 1) ?: return ""
        val guild = guildService.getGuild(row.guildId) ?: return ""

        return formatTopField(guild, row, field)
    }

    private fun formatTopField(guild: Guild, row: TopRow, field: String): String = when (field) {
        "name" -> {
            val tier = row.levelTier ?: 0
            if (tier == 0) guild.name else {
                val raw = PrestigePlaceholder.badge(tier, prestigeSettings().badges)
                val icon = stripFormatting(ColorCodeUtils.toMiniMessage(raw)).trim()
                if (icon.isBlank()) guild.name else {
                    // Bare Hangul codepoints render as letters in the client's default font.
                    val badge = PrestigePlaceholder.withFonts(icon) { nexoEmojiService.glyphFont(it) }
                    val label = when {
                        badge != icon -> "<white>$badge</white>"
                        icon.any { it in '\uB025'..'\uB02A' } -> "✦" + PrestigePlaceholder.roman(tier)
                        else -> icon
                    }
                    "${guild.name} $label"
                }
            }
        }
        "raw_name" -> guild.name
        "tag" -> guild.tag ?: "§6${guild.name}"
        "tag_mm" -> renderTagAsMiniMessage(guild)
        "tag_plain" -> guild.tag?.let { stripFormatting(it) } ?: guild.name
        "id" -> guild.id.toString()
        "value" -> formatScore(row.value)
        "level" -> if (row.levelTier != null) formatScore(row.value) else guild.level.toString()
        "members" -> safeMemberCount(guild.id).toString()
        "balance" -> safeBalance(guild.id).toString()
        "activity" -> safeWeeklyActivityScore(guild.id).toString()
        "age_days" -> Duration.between(guild.createdAt, Instant.now()).toDays().toString()
        "emoji" -> convertEmojiToNexoPlaceholder(guild.emoji)
        "emoji_mm" -> nexoEmojiService.emojiToGlyphTag(guild.emoji)
        "prestige" -> safePrestigeStanding(guild.id)?.tier?.toString() ?: ""
        "prestige_roman" -> safePrestigeStanding(guild.id)?.let { PrestigePlaceholder.roman(it.tier) } ?: ""
        "prestige_badge" -> safePrestigeStanding(guild.id)?.let { PrestigePlaceholder.badge(it.tier, prestigeSettings().badges) } ?: ""
        else -> ""
    }

    private fun safePrestigeStanding(guildId: UUID) = runCatching { prestigeStandings.standing(guildId) }.getOrNull()

    private fun prestigeSettings(): CachedPrestigeSettings {
        val now = Instant.now()
        prestigeSettingsCache?.takeIf { it.expiresAt.isAfter(now) }?.let { return it }
        val prestige = runCatching { configService.loadConfig().progression.prestige }.getOrNull()
        return CachedPrestigeSettings(
            now.plusSeconds(topCacheTtlSeconds),
            prestige?.badges ?: net.lumalyte.lg.config.DEFAULT_PRESTIGE_BADGES,
            prestige?.maxCount ?: 6,
        ).also { prestigeSettingsCache = it }
    }

    private fun formatScore(score: Double): String {
        // age category stores epochSecond — render the level/balance/etc as integer where sensible
        return if (score % 1.0 == 0.0) score.toLong().toString() else String.format(Locale.ROOT, "%.1f", score)
    }

    private fun rankInTop(category: String, guildId: UUID): String {
        val rows = getTop(category)
        val idx = rows.indexOfFirst { it.guildId == guildId }
        return if (idx >= 0) (idx + 1).toString() else ""
    }

    private fun getTop(category: String): List<TopRow> {
        val now = Instant.now()
        val cached = topCache[category]
        if (cached != null && cached.expiresAt.isAfter(now)) return cached.rows
        val computed = try { computeTop(category) } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:601", e); emptyList() }
        topCache[category] = CachedTop(now.plusSeconds(topCacheTtlSeconds), computed)
        return computed
    }

    private fun computeTop(category: String): List<TopRow> {
        val limit = TOP_CACHE_LIMIT
        return when (category) {
            "level" -> {
                val all = guildService.getAllGuilds()
                val tiers = runCatching {
                    prestigeHistory.standings().associate { it.guildId to it.prestige }
                }.onFailure { net.lumalyte.lg.application.logging.SwallowedErrors.log("level standings", it) }
                    .getOrNull().orEmpty()
                val levels = all.associate { it.id to it.level }
                all.sortedWith(GuildLevelBoard.order(levels, tiers)).take(limit).map { guild ->
                    val tier = tiers[guild.id] ?: 0
                    TopRow(guild.id, GuildLevelBoard.score(guild.level, tier).toDouble(), tier)
                }
            }
            // REQ-156: tier first, then current-run level and XP; value is the tier.
            "prestige" -> guildService.getAllGuilds()
                .map { g ->
                    val xp = progressionRepository.getGuildProgression(g.id)?.totalExperience ?: 0
                    Triple(g.id, safePrestigeStanding(g.id)?.tier ?: 0, g.level * 1_000_000.0 + xp)
                }
                .sortedWith(compareByDescending<Triple<UUID, Int, Double>> { it.second }.thenByDescending { it.third })
                .take(limit)
                .map { TopRow(it.first, it.second.toDouble()) }
            "balance" -> guildService.getAllGuilds()
                .map { g -> TopRow(g.id, safeBalance(g.id).toDouble()) }
                .sortedByDescending { it.value }
                .take(limit)
            "activity" -> leaderboardRepository
                .getWeeklyActivityForPeriod(currentWeekStart(), 1000)
                .map { TopRow(it.guildId, it.totalScore.toDouble()) }
                .sortedByDescending { it.value }
                .take(limit)
            "members" -> guildService.getAllGuilds()
                .map { g -> TopRow(g.id, safeMemberCount(g.id).toDouble()) }
                .sortedByDescending { it.value }
                .take(limit)
            "age" -> guildService.getAllGuilds()
                .sortedBy { it.createdAt }
                .take(limit)
                .map { TopRow(it.id, it.createdAt.epochSecond.toDouble()) }
            else -> emptyList()
        }
    }

    private fun safeProgression(guildId: UUID) =
        try { progressionRepository.getGuildProgression(guildId) } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:647", e); null }

    private fun safeSeasonalElo(guildId: UUID) =
        try { seasonalElo.view(guildId) } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:650", e); null }

    private fun sourceUsagePlaceholder(guildId: UUID, identifier: String): String {
        return try {
            sourceUsageValue(
                identifier,
                progressionService.getSourceUsage(guildId),
                configService.loadConfig().progression.sourcePolicies,
            )
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:659", e)
            ""
        }
    }

    private fun safeBalance(guildId: UUID): Int =
        try { bankService.getBalance(guildId) } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:665", e); 0 }

    private fun safeMemberCount(guildId: UUID): Int =
        try { memberService.getMemberCount(guildId) } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:668", e); 0 }

    private fun safeWeeklyActivityScore(guildId: UUID): Int =
        try {
            leaderboardRepository.getWeeklyActivity(guildId, currentWeekStart())?.totalScore ?: 0
        } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:673", e); 0 }

    private fun handleChapterPlaceholder(identifier: String): String {
        return try {
            storage.connection.connection.use { connection ->
                val chapter = ChapterReadSQL(connection).current() ?: return ""
                when (identifier) {
                    "chapter_id" -> chapter.id
                    "chapter_name" -> chapter.name
                    "chapter_phase" -> chapter.phase
                    "chapter_start" -> chapter.startIso()
                    "chapter_end" -> chapter.endIso()
                    "chapter_time_remaining" -> chapter.timeRemainingText(System.currentTimeMillis())
                    else -> ""
                }
            }
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:689", e)
            ""
        }
    }

    private fun safeGuildCount(): String =
        try { guildService.getAllGuilds().size.toString() } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:695", e); "0" }

    private fun stripFormatting(tag: String): String =
        try {
            plainSerializer.serialize(miniMessage.deserialize(tag))
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:700", e)
            tag
        }

    /**
     * Converts a guild's tag (which may use MiniMessage syntax) into a chat-renderable
     * legacy string with section-sign color codes. Falls back to the §-prefixed name
     * when the guild has no custom tag.
     *
     * Used by placeholders consumed by chat plugins like RoseChat that don't parse
     * MiniMessage on their own.
     */
    private fun renderTagAsLegacy(guild: Guild): String {
        val raw = guild.tag ?: return "§6${guild.name}"
        return try {
            legacySerializer.serialize(miniMessage.deserialize(raw))
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:716", e)
            raw
        }
    }

    private fun renderTagAsPlain(guild: Guild): String {
        val raw = guild.tag ?: return guild.name
        return try {
            plainSerializer.serialize(miniMessage.deserialize(raw))
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("LumaGuildsExpansion:725", e)
            raw
        }
    }

    /**
     * Converts a guild's tag (stored as MiniMessage or legacy `&`/`§` codes) into
     * MiniMessage syntax for consumers whose formatter only parses MiniMessage —
     * e.g. Velocitab's MINIMESSAGE formatter on the proxy (resolved via PapiProxyBridge).
     * Falls back to a `<gold>`-colored guild name when the guild has no custom tag.
     * The name is serialized as literal text so any `<`/`>` inside it is escaped,
     * never parsed as MiniMessage markup.
     */
    private fun renderTagAsMiniMessage(guild: Guild): String {
        val raw = guild.tag ?: return miniMessage.serialize(
            Component.text(guild.name).color(NamedTextColor.GOLD),
        )
        return ColorCodeUtils.toMiniMessage(raw)
    }

    private fun currentWeekStart(): Instant =
        ZonedDateTime.now(ZoneOffset.UTC)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .truncatedTo(ChronoUnit.DAYS)
            .toInstant()

    companion object {
        private const val TOP_CACHE_LIMIT = 25
        private val TOP_CATEGORIES = setOf("level", "balance", "activity", "members", "age", "prestige")
        private val WEEKLY_QUEST_PATTERN = Regex("guild_weekly_quest_(\\d+)_(.+)")
        private val SOURCE_USAGE_PATTERN = Regex("source_(.+)_(used|remaining)")
        private val PERMANENT_PLACEHOLDERS = setOf("permanent_level", "permanent_xp", "permanent_xp_to_next")

        internal fun sourceUsageValue(
            identifier: String,
            views: List<SourceUsageView>,
            policies: Map<net.lumalyte.lg.domain.values.ExperienceSource, net.lumalyte.lg.domain.values.ExperiencePolicy>,
        ): String {
            val match = SOURCE_USAGE_PATTERN.matchEntire(identifier) ?: return ""
            val source = runCatching {
                net.lumalyte.lg.domain.values.ExperienceSource.valueOf(match.groupValues[1].uppercase())
            }.getOrNull() ?: return ""
            val policy = policies[source] ?: return ""
            val view = views.firstOrNull { it.pool == policy.pool } ?: return "0"
            return when (match.groupValues[2]) {
                "used" -> view.awardedXp.toString()
                "remaining" -> view.remainingXp?.toString() ?: ""
                else -> ""
            }
        }
    }
}
