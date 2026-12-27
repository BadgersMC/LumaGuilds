package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.services.GuildRecruitmentService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import net.lumalyte.lg.domain.recruitment.ApplicationStatus
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.UUID

internal object CompanionManagement {
    fun permits(rank: Rank, permission: RankPermission) = rank.priority == 0 || permission in rank.permissions

    fun destination(action: String, actor: Rank, target: Rank, ranks: List<Rank>): Rank? {
        require(actor.guildId == target.guildId && permits(actor, RankPermission.MANAGE_MEMBERS))
        require(target.priority > actor.priority && target.priority > 0)
        val same = ranks.filter { it.guildId == actor.guildId }
        val next = when (action) {
            "kick" -> return null
            "promote" -> same.filter { it.priority < target.priority }.maxByOrNull { it.priority }
            "demote" -> same.filter { it.priority > target.priority }.minByOrNull { it.priority }
            else -> error("Unknown operation")
        }
        require(next != null && next.priority > actor.priority && next.priority > 0)
        return same.single { it.priority == next.priority }
    }

    fun eventTime(input: String, now: Long): Long {
        val format = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT)
        return LocalDateTime.parse(input, format).toEpochSecond(ZoneOffset.UTC).also {
            require(it > now && it <= now + 365L * 86400)
        }
    }
}

// Only invoked on the server thread. Never borrow a staff override for a Discord action.
internal class CompanionServices(
    private val members: MemberService,
    private val ranks: RankRepository,
    private val recruitment: GuildRecruitmentService,
) {
    fun guilds(id: UUID) = members.getPlayerGuilds(id).toSet()

    fun canChat(guild: UUID, id: UUID, stream: GuildWebhookStream): Boolean {
        val rank = members.getMember(id, guild)?.let { ranks.getById(it.rankId) } ?: return false
        if (rank.guildId != guild) return false
        return when (stream) {
            GuildWebhookStream.ADMIN_CHAT -> rank.priority == 0 || RankPermission.GUILD_ADMIN_CHAT in rank.permissions
            GuildWebhookStream.MODERATOR_CHAT -> rank.priority == 0 ||
                RankPermission.MODERATE_CHAT in rank.permissions || RankPermission.MANAGE_MEMBERS in rank.permissions
            else -> false
        }
    }

    private fun rank(b: Binding, id: UUID) = members.getMember(id, b.guild)?.let { ranks.getById(it.rankId) }
        ?.takeIf { it.guildId == b.guild && (it.priority == 0) == (id == b.owner) }

    fun allowed(b: Binding, actor: UUID, permission: RankPermission) =
        rank(b, b.owner) != null && rank(b, actor)?.let { CompanionManagement.permits(it, permission) } == true

    fun applications(b: Binding, actor: UUID) = recruitment.inbox(actor, b.guild).filter {
        it.guildId == b.guild && it.status == ApplicationStatus.SUBMITTED
    }

    data class Change(val action: String, val actor: net.lumalyte.lg.domain.entities.Member,
        val target: net.lumalyte.lg.domain.entities.Member, val next: Rank?)

    fun preview(b: Binding, actor: UUID, target: UUID, action: String): Change {
        require(actor != target && target != b.owner && rank(b, b.owner) != null)
        val next = CompanionManagement.destination(action, requireNotNull(rank(b, actor)),
            requireNotNull(rank(b, target)), ranks.getByGuild(b.guild).toList())
        return Change(action, requireNotNull(members.getMember(actor, b.guild)),
            requireNotNull(members.getMember(target, b.guild)), next)
    }

    fun apply(b: Binding, actor: UUID, change: Change): Boolean {
        val target = change.target.playerId
        if (preview(b, actor, target, change.action) != change) return false
        return if (change.action == "kick") members.removeMember(target, b.guild, actor)
        else members.changeMemberRank(target, b.guild, requireNotNull(change.next).id, actor)
    }

    fun decide(b: Binding, actor: UUID, id: UUID, accept: Boolean): Boolean {
        if (!allowed(b, actor, RankPermission.MANAGE_RECRUITMENT) ||
            applications(b, actor).none { it.id == id }) return false
        recruitment.review(actor, id, accept, if (accept) "" else "Declined by guild recruitment")
        return true
    }
}
