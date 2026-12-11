package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.application.services.GuildBanService
import net.lumalyte.lg.domain.entities.GuildInvitation
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** REQ-194: a banned player gets no invites from that guild. */
internal class GuildInvitationManagerBanTest {
    private val invited = UUID.randomUUID()
    private val guild = UUID.randomUUID()
    private val repository = mockk<GuildInvitationRepository>(relaxed = true)

    @AfterEach
    fun reset() {
        GuildInvitationManager.initialize(mockk(relaxed = true), mockk(relaxed = true))
    }

    @Test
    fun snapshotReadsCacheBeforeDispatchAndKeepsTheOriginatingBanService() {
        val old = mockk<GuildBanService>()
        val other = UUID.randomUUID()
        val cached = mutableListOf(
            GuildInvitation(guild, "Violet", invited, UUID.randomUUID(), "One"),
            GuildInvitation(other, "Amber", invited, UUID.randomUUID(), "Two"),
        )
        every { repository.getByPlayer(invited) } returns cached
        every { old.isBanned(guild, invited) } returns true
        every { old.isBanned(other, invited) } returns false
        GuildInvitationManager.initialize(repository, old)
        val lookup = GuildInvitationManager.snapshotInviteLookup(invited)
        verify(exactly = 1) { repository.getByPlayer(invited) }
        verify(exactly = 0) { old.isBanned(any(), any()) }
        cached.clear()
        val replacement = mockk<GuildBanService>()
        GuildInvitationManager.initialize(mockk(relaxed = true), replacement)
        assertEquals(listOf(other to "Amber"), lookup())
        verify(exactly = 0) { replacement.isBanned(any(), any()) }
    }

    @Test
    fun `invites to a banned player are refused and older ones hidden`() {
        val bans = mockk<GuildBanService>()
        every { bans.isBanned(guild, invited) } returns true
        GuildInvitationManager.initialize(repository, bans)
        assertFalse(GuildInvitationManager.addInvite(guild, "Vibe", invited, UUID.randomUUID(), "Kaelith"))
        verify(exactly = 0) { repository.add(any()) }

        every { repository.getByPlayer(invited) } returns listOf(GuildInvitation(guild, "Vibe", invited, UUID.randomUUID(), "Kaelith"))
        assertEquals(emptyList(), GuildInvitationManager.getInvites(invited))
        assertEquals(null, GuildInvitationManager.getInviteByGuildName(invited, "Vibe"))
        assertFalse(GuildInvitationManager.hasInvite(invited, guild))
        assertEquals(0, GuildInvitationManager.getInviteCount(invited))

        // Reinitialization uses the current runtime policy, not a stale callback.
        val currentBans = mockk<GuildBanService>()
        every { currentBans.isBanned(guild, invited) } returns false
        GuildInvitationManager.initialize(repository, currentBans)
        assertEquals(guild to "Vibe", GuildInvitationManager.getInviteByGuildName(invited, "Vibe"))
    }
}
