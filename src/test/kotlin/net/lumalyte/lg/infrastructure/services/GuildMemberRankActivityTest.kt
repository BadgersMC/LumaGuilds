package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.captureNotices
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import net.lumalyte.lg.application.persistence.CommittedMemberRankChanges
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.infrastructure.listeners.GuildMemberRankActivityEvent
import net.lumalyte.lg.infrastructure.listeners.GuildWebhookActivityListener
import org.bukkit.Bukkit
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class GuildMemberRankActivityTest {
    @Test
    fun companionOutageDoesNotInterruptPrivateWebhookRouting() {
        val guild = UUID.randomUUID()
        val published = mutableListOf<Pair<UUID, String>>()
        val listener = GuildWebhookActivityListener({ id, text -> published += id to text }, { error("unexpected lookup") })
        val notices = captureNotices {
            listener.rankChanged(GuildMemberRankActivityEvent(
                guild, UUID.randomUUID(), GuildMemberRankActivityEvent.Direction.DEMOTED, asynchronous = true,
            ))
            listener.level(net.lumalyte.lg.api.events.GuildLevelUpEvent(guild, 12))
            listener.prestige(net.lumalyte.lg.api.events.GuildPrestigeEvent(
                guild, UUID.randomUUID(), 1, "private-reward", java.time.Instant.EPOCH, false,
            ))
        }
        assertEquals(listOf("members", "progress", "progress"), notices.map { it.second })
        assertEquals(listOf("A player was demoted in the guild.", "The guild reached level 12.",
            "The guild reached Prestige I."), notices.map { it.third })
        assertEquals(notices.map { it.first to it.third }, published)
    }

    private interface DurableMembers : MemberRepository, CommittedMemberRankChanges

    private class Fixture {
        val guild = UUID.randomUUID()
        val actor = UUID.randomUUID()
        val player = UUID.randomUUID()
        val owner = Rank(UUID.randomUUID(), guild, "Owner", 0)
        val officer = Rank(UUID.randomUUID(), guild, "Private Officer Label", 1)
        val member = Rank(UUID.randomUUID(), guild, "Private Member Label", 2)
        val samePriority = Rank(UUID.randomUUID(), guild, "Equal Role Alias", 2)
        val initial = Member(player, guild, member.id, Instant.EPOCH)
        var current = initial
        var writesAllowed = true
        val members = mockk<DurableMembers>()
        val ranks = mockk<RankRepository>()
        val override = mockk<AdminOverrideService>()
        val manager = mockk<PluginManager>()
        val notices = mutableListOf<Pair<UUID, String>>()
        val listener = GuildWebhookActivityListener(
            publish = { guildId, text -> notices += guildId to text },
            cachedPlayerName = { playerId -> if (playerId == player) "Raven" else error("actor name must not be read") },
        )
        val service = MemberServiceBukkit(members, ranks, mockk(), mockk(), mockk(), mockk(), override)

        init {
            every { override.hasOverride(actor) } returns true
            every { override.hasOverride(player) } returns false
            every { members.getByPlayerAndGuild(player, guild) } answers { current }
            for (rank in listOf(owner, officer, member, samePriority)) {
                every { ranks.getById(rank.id) } returns rank
            }
            every { ranks.getByGuild(guild) } returns setOf(owner, officer, member)
            every { members.changeNonOwnerRank(any(), any(), any(), any()) } answers {
                val old = firstArg<Member>()
                if (writesAllowed && old == current) {
                    current = current.copy(rankId = thirdArg())
                    true
                } else false
            }
            every { members.update(any()) } answers {
                current = firstArg()
                true
            }
            every { manager.callEvent(any<GuildMemberRankActivityEvent>()) } answers {
                val event = firstArg<GuildMemberRankActivityEvent>()
                assertEquals(guild, event.guildId)
                assertEquals(player, event.playerId)
                when (event.direction) {
                    GuildMemberRankActivityEvent.Direction.PROMOTED -> assertEquals(officer.id, current.rankId)
                    GuildMemberRankActivityEvent.Direction.DEMOTED -> assertEquals(member.id, current.rankId)
                }
                listener.rankChanged(event)
            }
        }
    }

    private fun fixture(test: (Fixture) -> Unit) {
        mockkStatic(Bukkit::class)
        try {
            val f = Fixture()
            every { Bukkit.getPluginManager() } returns f.manager
            every { Bukkit.isPrimaryThread() } returns true
            test(f)
        } finally {
            unmockkStatic(Bukkit::class)
        }
    }

    @Test
    fun successfulDirectSelectionAndStepOperationsAlertExactlyOncePerCommittedChange() = fixture { f ->
        assertTrue(f.service.changeMemberRank(f.player, f.guild, f.officer.id, f.actor))
        assertTrue(f.service.demoteMember(f.player, f.guild, f.actor))
        assertTrue(f.service.promoteMember(f.player, f.guild, f.actor))
        assertTrue(f.service.changeMemberRank(f.player, f.guild, f.member.id, f.actor))
        assertEquals(listOf(
            f.guild to "Raven was promoted in the guild.",
            f.guild to "Raven was demoted in the guild.",
            f.guild to "Raven was promoted in the guild.",
            f.guild to "Raven was demoted in the guild.",
        ), f.notices)
        verify(exactly = 0) { f.members.update(any()) }
    }

    @Test
    fun rejectedUnchangedEqualPriorityAndRankDeletionReassignmentsAreSilent() = fixture { f ->
        f.writesAllowed = false
        assertFalse(f.service.changeMemberRank(f.player, f.guild, f.officer.id, f.actor))
        assertFalse(f.service.changeMemberRank(f.player, f.guild, f.owner.id, f.actor))
        assertTrue(f.service.changeMemberRank(f.player, f.guild, f.member.id, f.actor))
        assertTrue(f.service.changeMemberRank(f.player, f.guild, f.samePriority.id, f.actor))
        assertTrue(f.service.reassignMemberBeforeRankDeletion(f.player, f.guild, f.officer.id, f.actor))
        assertEquals(emptyList(), f.notices)
        verify(exactly = 1) { f.members.changeNonOwnerRank(any(), any(), any(), any()) }
        verify(exactly = 3) { f.members.update(any()) }
    }

    @Test
    fun backgroundActivityStaysPrivateAndAvoidsNameLookupOffTheServerThread() {
        val guild = UUID.randomUUID()
        val published = mutableListOf<Pair<UUID, String>>()
        val listener = GuildWebhookActivityListener(
            publish = { id, text -> published += id to text },
            cachedPlayerName = { error("not safe off the server thread") },
        )
        listener.rankChanged(GuildMemberRankActivityEvent(
            guild, UUID.randomUUID(), GuildMemberRankActivityEvent.Direction.DEMOTED, asynchronous = true,
        ))
        assertEquals(listOf(guild to "A player was demoted in the guild."), published)
    }
}
