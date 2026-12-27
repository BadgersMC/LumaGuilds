package net.lumalyte.lg.infrastructure.web.handlers

import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.application.persistence.LeaderboardRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.persistence.RewardOwnershipRepository
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.GuildBannerService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.LeaderboardService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.config.WebApiConfig
import net.lumalyte.lg.domain.entities.LeaderboardPeriod
import net.lumalyte.lg.domain.entities.GuildMode
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.rewards.RewardOwnershipRead
import net.lumalyte.lg.infrastructure.web.dto.BannerDto
import net.lumalyte.lg.infrastructure.web.dto.BannerPatternDto
import net.lumalyte.lg.infrastructure.web.dto.GuildLeaderboardEntryDto
import net.lumalyte.lg.infrastructure.web.dto.GuildLeaderboardResponse
import net.lumalyte.lg.infrastructure.web.dto.GuildDirectoryPageDto
import net.lumalyte.lg.infrastructure.web.dto.GuildRankMembersDto
import net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator
import net.lumalyte.lg.utils.RankNameContent
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.UUID

class GuildLeaderboardHandler(
    private val leaderboardService: LeaderboardService,
    private val guildService: GuildService,
    private val memberService: MemberService,
    private val rankService: RankService,
    private val bannerService: GuildBannerService,
    private val progressionRepository: ProgressionRepository,
    private val leaderboardRepository: LeaderboardRepository,
    private val bankService: BankService,
    private val rewardOwnershipRepository: RewardOwnershipRepository,
    private val seasonalElo: SeasonalEloCoordinator,
    private val config: WebApiConfig
) {
    private val miniMessage = MiniMessage.miniMessage()
    private val plainSerializer = PlainTextComponentSerializer.plainText()

    enum class Category(val id: String) {
        LEVEL("level"),
        BALANCE("balance"),
        ACTIVITY("activity"),
        MEMBERS("members"),
        AGE("age");

        companion object {
            fun parse(raw: String?): Category {
                if (raw.isNullOrBlank()) return LEVEL
                val v = raw.lowercase()
                return entries.firstOrNull { it.id == v } ?: LEVEL
            }
        }
    }

    fun build(typeParam: String?, periodParam: String?, limitParam: String?): GuildLeaderboardResponse {
        val category = Category.parse(typeParam)
        val requestedPeriod = parsePeriod(periodParam)
        val effectivePeriod = effectivePeriodFor(category, requestedPeriod)
        val limit = parseLimit(limitParam)

        val ranked = rankGuilds(category, effectivePeriod, limit)

        // Build entries first (some may be null if a guild lookup fails),
        // then assign sequential ranks so we never return gaps like 1, 3, 4.
        var nextRank = 1
        val entries = ranked.mapNotNull { (guildId, score) ->
            buildEntry(guildId, nextRank, score)?.also { nextRank++ }
        }

        return GuildLeaderboardResponse(
            type = category.id,
            period = effectivePeriod.name,
            generatedAt = Instant.now().toString(),
            count = entries.size,
            entries = entries
        )
    }

    private data class DirectoryCapture(val revision: String, val generatedAt: Instant, val entries: List<GuildLeaderboardEntryDto>)
    private val maxRoster = 200
    private val directoryCaptures = LinkedHashMap<String, DirectoryCapture>()

    /** Freeze a bounded capture for pagination. Source reads are not a database transaction. */
    @Synchronized
    fun buildDirectoryPage(offset: Int, limit: Int, revision: String? = null): GuildDirectoryPageDto {
        require(offset >= 0 && limit in 1..50)
        val now = Instant.now()
        directoryCaptures.entries.removeIf { it.value.generatedAt.plusSeconds(30).isBefore(now) }
        val capture = if (offset == 0 && revision == null) {
            directoryCaptures.values.lastOrNull()?.takeIf { it.generatedAt.plusSeconds(10).isAfter(now) } ?: run {
                val guilds = guildService.getAllGuilds().sortedBy { it.id.toString() }
                check(guilds.size <= 1000) { "Directory exceeds capture limit" }
                val entries = guilds.mapIndexed { index, guild ->
                    val entry = requireNotNull(buildEntry(guild.id, index + 1, 0.0)) { "Guild disappeared during directory read" }
                    val roster = memberService.getGuildMembers(guild.id)
                    check(roster.size == entry.memberCount) { "Guild membership changed during directory read" }
                    if (roster.size > maxRoster) entry else entry.copy(
                        memberUuids = roster.map { it.playerId.toString() }.sorted(),
                        memberRanks = memberRanks(guild.id, roster)
                    )
                }
                val bytes = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
                val id = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                DirectoryCapture(id, now, entries).also {
                    while (directoryCaptures.size >= 4) directoryCaptures.remove(directoryCaptures.keys.first())
                    directoryCaptures[id] = it
                }
            }
        } else {
            require(revision != null && revision.matches(Regex("[0-9a-f]{64}")))
            checkNotNull(directoryCaptures[revision]) { "Directory capture expired" }
        }
        require(offset <= capture.entries.size)
        val page = capture.entries.drop(offset).take(limit)
        val next = (offset + page.size).takeIf { it < capture.entries.size }
        return GuildDirectoryPageDto(capture.generatedAt.toString(), capture.revision, capture.entries.size, offset, next, page)
    }

    /**
     * Returns the period actually applied for a category. Only ACTIVITY varies
     * by period today (weekly activity tracking); the others are point-in-time
     * snapshots, so we always report ALL_TIME for them regardless of input.
     */
    private fun effectivePeriodFor(category: Category, requested: LeaderboardPeriod): LeaderboardPeriod =
        when (category) {
            Category.ACTIVITY -> if (requested == LeaderboardPeriod.ALL_TIME) LeaderboardPeriod.WEEKLY else requested
            Category.LEVEL,
            Category.BALANCE,
            Category.MEMBERS,
            Category.AGE -> LeaderboardPeriod.ALL_TIME
        }

    private fun rankGuilds(
        category: Category,
        period: LeaderboardPeriod,
        limit: Int
    ): List<Pair<UUID, Double>> {
        return when (category) {
            Category.LEVEL -> {
                guildService.getAllGuilds()
                    .map { g ->
                        val xp = progressionRepository.getGuildProgression(g.id)?.totalExperience ?: 0
                        // composite: level dominates, xp tie-breaks
                        g.id to (g.level * 1_000_000.0 + xp)
                    }
                    .sortedByDescending { it.second }
                    .take(limit)
            }
            Category.BALANCE -> {
                guildService.getAllGuilds()
                    .map { g -> g.id to safeBalance(g.id) }
                    .sortedByDescending { it.second }
                    .take(limit)
            }
            Category.ACTIVITY -> {
                // Currently only weekly activity is tracked; map any non-ALL_TIME
                // period onto the current week for now. Daily/monthly variants
                // can be added when the repository supports them.
                val weekStart = activityWindowStart(period)
                leaderboardRepository.getWeeklyActivityForPeriod(weekStart, 1000)
                    .map { it.guildId to it.totalScore.toDouble() }
                    .sortedByDescending { it.second }
                    .take(limit)
            }
            Category.MEMBERS -> {
                guildService.getAllGuilds()
                    .map { g -> g.id to memberService.getGuildMembers(g.id).size.toDouble() }
                    .sortedByDescending { it.second }
                    .take(limit)
            }
            Category.AGE -> {
                guildService.getAllGuilds()
                    .sortedBy { it.createdAt }
                    .take(limit)
                    .map { it.id to it.createdAt.epochSecond.toDouble() }
            }
        }
    }

    private fun activityWindowStart(period: LeaderboardPeriod): Instant = when (period) {
        // Today the underlying tracking is week-bucketed, so every variant maps
        // to the current week start. This indirection keeps the call site honest
        // about what period it asked for.
        LeaderboardPeriod.WEEKLY,
        LeaderboardPeriod.DAILY,
        LeaderboardPeriod.MONTHLY,
        LeaderboardPeriod.ALL_TIME -> currentWeekStart()
    }

    /** Every rank in order, empty ones included. A member whose rank is gone is left out, never guessed. */
    private fun memberRanks(guildId: UUID, roster: Collection<Member>): List<GuildRankMembersDto>? =
        try {
            val holders = roster.groupBy({ it.rankId }, { it.playerId.toString() })
            rankService.listRanks(guildId)
                .sortedWith(compareBy({ it.priority }, { it.id.toString() }))
                .map { rank ->
                    GuildRankMembersDto(
                        name = RankNameContent.plain(rank.name).trim().ifEmpty { "Rank" },
                        priority = rank.priority,
                        memberUuids = holders[rank.id].orEmpty().sorted()
                    )
                }
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("GuildLeaderboardHandler:memberRanks", e)
            null
        }

    private fun buildEntry(guildId: UUID, rank: Int, score: Double): GuildLeaderboardEntryDto? {
        val guild = guildService.getGuild(guildId) ?: return null
        val progression = progressionRepository.getGuildProgression(guild.id)
        val members = memberService.getGuildMembers(guild.id)
        val topMembers = members
            .sortedBy { it.joinedAt }
            .take(config.topMembersPerGuild)
            .map { it.playerId.toString() }

        val banner = bannerService.getGuildBanner(guild.id)?.designData?.let { design ->
            BannerDto(
                baseColor = design.baseColor.name,
                baseColorHex = design.baseColor.hexCode,
                patterns = design.patterns.map {
                    BannerPatternDto(
                        type = it.type,
                        color = it.color.name,
                        colorHex = it.color.hexCode
                    )
                }
            )
        }

        val balance = safeBalance(guild.id).toInt()
        val activityScore = currentWeekActivityScore(guild.id)

        return GuildLeaderboardEntryDto(
            rank = rank,
            id = guild.id.toString(),
            name = guild.name,
            tag = guild.tag,
            tagPlain = guild.tag?.let { stripFormatting(it) },
            level = guild.level,
            totalExperience = progression?.totalExperience ?: 0,
            experienceThisLevel = progression?.experienceThisLevel ?: 0,
            experienceForNextLevel = progression?.experienceForNextLevel ?: 0,
            memberCount = members.size,
            bankBalance = balance,
            activityScore = activityScore,
            topMemberUuids = topMembers,
            banner = banner,
            createdAt = guild.createdAt.toString(),
            score = score,
            prestige = try {
                (rewardOwnershipRepository.read(guild.id) as? RewardOwnershipRead.Found)
                    ?.snapshot?.ownership?.prestigeCount
            } catch (_: Exception) { null },
            peaceful = guild.mode == GuildMode.PEACEFUL,
            seasonalElo = try { seasonalElo.recordedCurrentRating(guild.id) } catch (_: Exception) { null }
        )
    }

    private fun safeBalance(guildId: UUID): Double =
        try { bankService.getBalance(guildId).toDouble() } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("GuildLeaderboardHandler:197", e); 0.0 }

    private fun currentWeekActivityScore(guildId: UUID): Int =
        try {
            leaderboardService.getWeeklyActivity(guildId, currentWeekStart())?.totalScore ?: 0
        } catch (e: Exception) { net.lumalyte.lg.application.logging.SwallowedErrors.log("GuildLeaderboardHandler:202", e); 0 }

    private fun currentWeekStart(): Instant =
        ZonedDateTime.now(ZoneOffset.UTC)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .truncatedTo(ChronoUnit.DAYS)
            .toInstant()

    private fun stripFormatting(tag: String): String =
        try {
            plainSerializer.serialize(miniMessage.deserialize(tag))
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("GuildLeaderboardHandler:213", e)
            tag
        }

    private fun parsePeriod(raw: String?): LeaderboardPeriod {
        if (raw.isNullOrBlank()) return LeaderboardPeriod.ALL_TIME
        return runCatching { LeaderboardPeriod.valueOf(raw.uppercase()) }
            .getOrDefault(LeaderboardPeriod.ALL_TIME)
    }

    private fun parseLimit(raw: String?): Int {
        val requested = raw?.toIntOrNull() ?: config.leaderboardLimitDefault
        return requested.coerceIn(1, config.leaderboardLimitMax)
    }
}
