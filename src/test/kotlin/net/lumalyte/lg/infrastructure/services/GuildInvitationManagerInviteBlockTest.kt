package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.captureNotices
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.persistence.GuildInvitationRepository
import net.lumalyte.lg.application.services.GuildBanService
import net.lumalyte.lg.application.services.InviteBlockService
import net.lumalyte.lg.domain.entities.GuildInvitation
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Regression coverage for personal invite blocking and compatibility boundaries. */
internal class GuildInvitationManagerInviteBlockTest {
    @Test
    fun onlyPersistedInvitationsPublishWithoutNames() {
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returnsMany listOf(true, false, false)
        every { repository.add(any()) } returnsMany listOf(false, true)
        GuildInvitationManager.initialize(repository, bans, blocks)
        val notices = captureNotices {
            repeat(2) { assertFalse(GuildInvitationManager.addInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME)) }
            assertTrue(GuildInvitationManager.addInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        }
        assertEquals(Triple(guild, "invites", "A guild invitation was sent."), notices.single())
    }

    private val invited = UUID.randomUUID()
    private val inviter = UUID.randomUUID()
    private val guild = UUID.randomUUID()
    private val repository = mockk<GuildInvitationRepository>(relaxed = true)
    private val bans = mockk<GuildBanService>(relaxed = true)
    private val blocks = mockk<InviteBlockService>()

    /** Clears singleton invitation state between tests. */
    @AfterEach
    fun reset() = GuildInvitationManager.initialize(mockk(relaxed = true), mockk(relaxed = true))

    /** Verifies a refused invite is never stored. */
    @Test
    fun refusedInviteNotSaved() {
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returns true
        GuildInvitationManager.initialize(repository, bans, blocks)
        assertFalse(GuildInvitationManager.addInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        assertEquals(GuildInvitationManager.Result.UNAVAILABLE,
            GuildInvitationManager.sendInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        verify(exactly = 0) { repository.add(any()) }
    }

    /** Verifies an invite that existed before the block cannot be used to join. */
    @Test
    fun olderInviteHidden() {
        every {
            repository.getByPlayer(invited)
        } returns listOf(GuildInvitation(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returns false
        GuildInvitationManager.initialize(repository, bans, blocks)
        assertEquals(guild to GUILD_NAME, GuildInvitationManager.getInviteByGuildName(invited, "wardens"))
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returns true
        assertNull(GuildInvitationManager.getInviteByGuildName(invited, "wardens"))
        assertEquals(emptyList(), GuildInvitationManager.getInvites(invited))
        every { repository.hasInvitation(invited, guild) } returns true
        every { repository.getInvitationCount(invited) } returns 1
        assertFalse(GuildInvitationManager.hasInvite(invited, guild))
        assertEquals(0, GuildInvitationManager.getInviteCount(invited))
    }

    @Test
    fun successfulInviteResolvesOptionalNotificationsOnlyAfterPersistence() {
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returns false
        every { repository.add(any()) } returns true
        var providerCalls = 0
        // Apollo's optional runtime is absent from unit tests. This still
        // verifies that the provider is invoked after persistence succeeds.
        GuildInvitationManager.initialize(repository, bans, blocks) {
            providerCalls++
            null
        }
        assertEquals(0, providerCalls)
        assertTrue(GuildInvitationManager.addInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        assertEquals(1, providerCalls)
        verify(exactly = 1) { repository.add(any()) }
    }

    @Test
    fun saveFailureAndBanAreDistinctAndNeitherNotifies() {
        every { blocks.refusesGuildInvite(invited, guild, inviter) } returns false
        every { bans.isBanned(guild, invited) } returnsMany listOf(true, false)
        every { repository.add(any()) } returns false
        var notifications = 0
        GuildInvitationManager.initialize(repository, bans, blocks) { notifications++; null }
        assertEquals(GuildInvitationManager.Result.UNAVAILABLE,
            GuildInvitationManager.sendInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        assertEquals(GuildInvitationManager.Result.SAVE_FAILED,
            GuildInvitationManager.sendInvite(guild, GUILD_NAME, invited, inviter, INVITER_NAME))
        verify(exactly = 1) { repository.add(any()) }
        assertEquals(0, notifications)
    }

    private companion object {
        const val GUILD_NAME = "Wardens"
        const val INVITER_NAME = "Inviter"
    }
}
