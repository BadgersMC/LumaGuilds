package net.lumalyte.lg.infrastructure.web.handlers

import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.GuildBannerService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.HallThemeService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.domain.rewards.HallDisplay
import net.lumalyte.lg.infrastructure.web.dto.BannerDto
import net.lumalyte.lg.infrastructure.web.dto.BannerPatternDto
import org.bukkit.Bukkit
import java.time.Instant
import java.util.UUID

/** REQ-301: the live guild details behind [PrestigeHallFeed]. */
class PrestigeHallGuildsBukkit(
    private val guildService: GuildService,
    private val memberService: MemberService,
    private val progression: ProgressionRepository,
    private val banners: GuildBannerService,
    private val themes: HallThemeService,
    private val ranks: RankService,
) : PrestigeHallFeed.Guilds {
    private val miniMessage = MiniMessage.miniMessage()
    private val plain = PlainTextComponentSerializer.plainText()

    override fun name(guildId: UUID): String? = guildService.getGuild(guildId)?.name

    override fun tag(guildId: UUID): String? = guildService.getGuild(guildId)?.tag?.let { tag ->
        runCatching { plain.serialize(miniMessage.deserialize(tag)) }.getOrDefault(tag)
    }

    override fun level(guildId: UUID): Int = progression.getGuildProgression(guildId)?.currentLevel ?: 1

    override fun members(guildId: UUID): Map<UUID, Instant> =
        memberService.getGuildMembers(guildId).associate { it.playerId to it.joinedAt }

    override fun banner(guildId: UUID): BannerDto? = banners.getGuildBanner(guildId)?.designData?.let { design ->
        BannerDto(
            baseColor = design.baseColor.name,
            baseColorHex = design.baseColor.hexCode,
            patterns = design.patterns.map { BannerPatternDto(it.type, it.color.name, it.color.hexCode) },
        )
    }

    override fun display(guildId: UUID): HallDisplay? = themes.display(guildId)

    /** The member the in-game statue falls back to: the first one holding the guild's highest rank. */
    override fun owner(guildId: UUID): UUID? = ranks.getHighestRank(guildId)?.let { top ->
        memberService.getGuildMembers(guildId).firstOrNull { it.rankId == top.id }?.playerId
    }

    override fun playerName(playerId: UUID): String? = Bukkit.getOfflinePlayer(playerId).name
}
