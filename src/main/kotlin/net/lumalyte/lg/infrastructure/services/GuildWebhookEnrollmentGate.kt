package net.lumalyte.lg.infrastructure.services

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Single-use enrollment for private native forms. Use [ownerAllowed] at presentation and submission,
 * and have the persistent write revalidate ownership within SQL. Never use chat or command arguments.
 */
internal class GuildWebhookEnrollmentGate(
    private val ownerAllowed: (GuildWebhookCredentialCipher.Scope) -> Boolean,
    private val clock: Clock = Clock.systemUTC(),
    private val lifetime: Duration = Duration.ofMinutes(2),
) {
    internal class Ticket internal constructor(
        val scope: GuildWebhookCredentialCipher.Scope,
        internal val expiresAt: Instant,
    )

    internal enum class Status { SAVED, INVALID_DESTINATION, EXPIRED_OR_NOT_OWNER, NOT_SAVED }

    private val pending = ConcurrentHashMap<UUID, Ticket>()

    fun begin(scope: GuildWebhookCredentialCipher.Scope): Ticket? {
        if (!ownerAllowed(scope)) return null
        val now = clock.instant()
        pending.values.removeIf { !it.expiresAt.isAfter(now) }
        return Ticket(scope, now.plus(lifetime)).also { pending[scope.owner] = it }
    }

    fun cancel(ticket: Ticket, viewer: UUID) {
        if (viewer == ticket.scope.owner) pending.remove(viewer, ticket)
    }

    fun isCurrent(ticket: Ticket): Boolean =
        pending[ticket.scope.owner] === ticket && ticket.expiresAt.isAfter(clock.instant()) && ownerAllowed(ticket.scope)

    /** Disconnect invalidates only this owner/guild/stream, even when no route was stored. */
    fun invalidateScope(scope: GuildWebhookCredentialCipher.Scope) {
        pending.computeIfPresent(scope.owner) { _, ticket -> ticket.takeUnless { it.scope == scope } }
    }

    fun invalidateGuild(guild: UUID) {
        pending.values.removeIf { it.scope.guild == guild }
    }

    fun submit(
        ticket: Ticket,
        viewer: UUID,
        input: String,
        saveIfOwner: (GuildWebhookCredentialCipher.Scope, GuildWebhookDestination) -> Boolean,
    ): Status {
        val scope = ticket.scope
        if (viewer != scope.owner || !pending.remove(viewer, ticket) ||
            !ticket.expiresAt.isAfter(clock.instant()) || !ownerAllowed(scope)
        ) {
            return Status.EXPIRED_OR_NOT_OWNER
        }
        val destination = GuildWebhookDestination.parse(input) ?: return Status.INVALID_DESTINATION
        return if (saveIfOwner(scope, destination)) Status.SAVED else Status.NOT_SAVED
    }
}
