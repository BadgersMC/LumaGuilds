package net.lumalyte.lg.infrastructure.services

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GuildWebhookEnrollmentGateTest {
    private val scope = GuildWebhookCredentialCipher.Scope(UUID.randomUUID(), UUID.randomUUID(), GuildWebhookStream.ADMIN_CHAT)
    private val url = "https://discord.com/api/webhooks/123456789012345678/sample-not-a-real-credential-0123456789"
    private val saved = mutableListOf<GuildWebhookCredentialCipher.Scope>()

    @Test
    fun ownerOnlyAndExactlyOneSubmission() {
        val gate = GuildWebhookEnrollmentGate({ it == scope })
        assertNull(gate.begin(scope.copy(owner = UUID.randomUUID())))
        val ticket = assertNotNull(gate.begin(scope))
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER, gate.submit(ticket, UUID.randomUUID(), url, ::record))
        assertEquals(GuildWebhookEnrollmentGate.Status.SAVED, gate.submit(ticket, scope.owner, url, ::record))
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER, gate.submit(ticket, scope.owner, url, ::record))
        assertEquals(listOf(scope), saved)
    }

    @Test
    fun previewNeverSurvivesReplacementOrLossOfOwnership() {
        var ownerAllowed = true
        val gate = GuildWebhookEnrollmentGate({ ownerAllowed })
        val old = assertNotNull(gate.begin(scope))
        val current = assertNotNull(gate.begin(scope))
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER, gate.submit(old, scope.owner, url, ::record))
        ownerAllowed = false
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER, gate.submit(current, scope.owner, url, ::record))
        assertEquals(emptyList(), saved)
    }

    @Test
    fun staleAndInvalidInputsNeverReachStorage() {
        val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        val expired = GuildWebhookEnrollmentGate({ true }, clock, Duration.ZERO)
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER,
            expired.submit(assertNotNull(expired.begin(scope)), scope.owner, url, ::record))
        val live = GuildWebhookEnrollmentGate({ true }, clock)
        assertEquals(GuildWebhookEnrollmentGate.Status.INVALID_DESTINATION,
            live.submit(assertNotNull(live.begin(scope)), scope.owner, "not a Discord webhook", ::record))
        val invalidated = assertNotNull(live.begin(scope))
        live.invalidateGuild(scope.guild)
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER,
            live.submit(invalidated, scope.owner, url, ::record))
        assertEquals(emptyList(), saved)
    }

    @Test
    fun disconnectRevokesOnlyItsPendingFormEvenBeforeItRenders() {
        val gate = GuildWebhookEnrollmentGate({ true })
        val pending = assertNotNull(gate.begin(scope))
        gate.invalidateScope(scope.copy(stream = GuildWebhookStream.GUILD_CHAT))
        gate.invalidateScope(scope.copy(guild = UUID.randomUUID()))
        assertTrue(gate.isCurrent(pending))

        gate.invalidateScope(scope)
        assertFalse(gate.isCurrent(pending))
        assertEquals(GuildWebhookEnrollmentGate.Status.EXPIRED_OR_NOT_OWNER, gate.submit(pending, scope.owner, url, ::record))
        assertTrue(saved.isEmpty())

        val reopened = assertNotNull(gate.begin(scope))
        assertEquals(GuildWebhookEnrollmentGate.Status.SAVED, gate.submit(reopened, scope.owner, url, ::record))
        assertEquals(listOf(scope), saved)
    }

    private fun record(scope: GuildWebhookCredentialCipher.Scope, @Suppress("UNUSED_PARAMETER") route: GuildWebhookDestination): Boolean {
        saved.add(scope)
        return true
    }
}
