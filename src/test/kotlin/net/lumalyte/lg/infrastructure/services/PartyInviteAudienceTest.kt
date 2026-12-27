package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.persistence.PartyRepository
import net.lumalyte.lg.application.persistence.PartyRequestRepository
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Party
import net.lumalyte.lg.domain.entities.PartyStatus
import net.lumalyte.lg.domain.entities.RankPermission
import org.bukkit.Bukkit
import org.bukkit.Server
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

internal class PartyInviteAudienceTest {
    private val parties = mockk<PartyRepository>(relaxed = true)
    private val requests = mockk<PartyRequestRepository>(relaxed = true)
    private val members = mockk<MemberService>()
    private val guilds = mockk<GuildService>()
    private val lang = mockk<LangService>()
    private val inviter = Guild(UUID.randomUUID(), "Inviter", createdAt = Instant.EPOCH)
    private val invited = Guild(UUID.randomUUID(), "Invited", createdAt = Instant.EPOCH)
    private val thirdGuild = UUID.randomUUID()
    private val actor = UUID.randomUUID()
    private val senderMember = UUID.randomUUID()
    private val receiverMember = UUID.randomUUID()
    private val sharedMember = UUID.randomUUID()
    private val offline = UUID.randomUUID()
    private val announcement = Component.text("Inviter invited Invited to a party")
    private val online = listOf(actor, senderMember, receiverMember, sharedMember, UUID.randomUUID(), UUID.randomUUID())
        .associateWith { mockk<Player>(relaxed = true) }

    private val service = PartyServiceBukkit(parties, requests, members, guilds, lang)

    @BeforeEach
    fun setUp() {
        mockkStatic(Bukkit::class)
        val server = mockk<Server>()
        every { Bukkit.getServer() } returns server
        every { server.onlinePlayers } returns online.values
        every { Bukkit.getPlayer(any<UUID>()) } answers { online[firstArg<UUID>()] }
        every { members.hasPermission(actor, inviter.id, RankPermission.MANAGE_RELATIONS) } returns true
        every { members.getGuildMembers(inviter.id) } returns roster(inviter.id, actor, senderMember, sharedMember, offline)
        every { members.getGuildMembers(invited.id) } returns roster(invited.id, receiverMember, sharedMember)
        every { guilds.getGuild(inviter.id) } returns inviter
        every { guilds.getGuild(invited.id) } returns invited
        every { requests.findActiveRequestBetweenGuilds(inviter.id, invited.id) } returns null
        every { parties.findPartyByGuilds(setOf(inviter.id, invited.id)) } returns null
        every { requests.add(any()) } returns true
        every {
            lang.msg("party.notification.invitation_broadcast", "from_guild" to inviter.name, "to_guild" to invited.name)
        } returns announcement
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Bukkit::class)

    @Test
    fun directRequestNotifiesBothRostersOnly() {
        assertNotNull(service.sendPartyRequest(inviter.id, invited.id, actor, null))
        verifyAudience()
    }

    @Test
    fun existingPartyDoesNotExpandInviteAudience() {
        val party = Party(
            UUID.randomUUID(), "Raid", setOf(inviter.id, thirdGuild), actor, PartyStatus.ACTIVE, Instant.now(),
        )
        every { parties.getById(party.id) } returns party
        assertNotNull(service.inviteToParty(party.id, inviter.id, invited.id, actor))
        verifyAudience()
        verify(exactly = 0) { members.getGuildMembers(thirdGuild) }
    }

    @Test
    fun rejectedRequestNotifiesNobody() {
        every { requests.add(any()) } returns false
        assertNull(service.sendPartyRequest(inviter.id, invited.id, actor, null))
        verify(exactly = 1) { requests.add(any()) }
        online.values.forEach { player -> verify(exactly = 0) { player.sendMessage(announcement) } }
    }

    private fun verifyAudience() {
        val recipients = setOf(actor, senderMember, receiverMember, sharedMember)
        online.forEach { (id, player) ->
            verify(exactly = if (id in recipients) 1 else 0) { player.sendMessage(announcement) }
        }
    }

    private fun roster(guildId: UUID, vararg ids: UUID): Set<Member> =
        ids.mapTo(mutableSetOf()) { Member(it, guildId, UUID.randomUUID(), Instant.EPOCH) }
}
