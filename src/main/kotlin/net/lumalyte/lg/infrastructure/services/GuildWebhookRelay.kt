package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookAudienceSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import java.sql.Connection
import java.sql.SQLException
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Binds a local accepted message to the committed audience and encrypted route revisions
 * captured immediately before its sender echo. Neither setup nor this relay installs a sink.
 * Use a dedicated worker and bounded JDBC timeouts when integrating the RoseChat callback.
 */
internal class GuildWebhookRelay(
    private val openConnection: () -> Connection,
    private val audiences: GuildWebhookAudienceSQL,
    private val routes: GuildWebhookRouteRepositorySQL,
    private val dispatch: GuildDiscordWebhookDispatch,
    private val clock: Clock = Clock.systemUTC(),
) {
    class Pending internal constructor(
        internal val message: UUID,
        internal val sender: UUID,
        internal val stream: GuildWebhookStream,
        internal val audience: GuildWebhookAudienceSQL.Audience,
        internal val destinations: List<GuildWebhookRouteRepositorySQL.LinkedRoute>,
        internal val expiresAt: Instant,
    ) {
        internal val used = AtomicBoolean(false)
    }

    fun prepare(
        message: UUID,
        sender: UUID,
        stream: GuildWebhookStream,
        expectedSource: UUID,
        expectedGuilds: Set<UUID>,
    ): Pending? = read { connection ->
        val audience = audiences.capture(connection, sender, stream) ?: return@read null
        if (audience.source != expectedSource || audience.guilds != expectedGuilds) return@read null
        // Only the source can authorize export. Unconfigured allies are not destinations.
        val origin = routes.findLinked(connection, audience.source, stream) ?: return@read null
        val initial = listOf(origin) + audience.alliances.keys.mapNotNull { routes.findLinked(connection, it, stream) }
        if (audiences.capture(connection, sender, stream) != audience ||
            initial.any { !routes.isCurrent(connection, it) }
        ) return@read null
        Pending(message, sender, stream, audience, java.util.List.copyOf(initial), clock.instant().plusSeconds(30))
    }

    fun accepted(pending: Pending, message: UUID, sender: UUID, text: String, enabled: () -> Boolean = { true }): Int {
        if (pending.message != message || pending.sender != sender || text.isBlank() ||
            !pending.expiresAt.isAfter(clock.instant()) || !pending.used.compareAndSet(false, true)
        ) return 0
        return dispatch.publishPrepared(pending.destinations.map { it.destination }, text) {
            enabled() && pending.expiresAt.isAfter(clock.instant()) && read { connection ->
                val stillCurrent = audiences.capture(connection, sender, pending.stream) == pending.audience &&
                    pending.destinations.all { routes.isCurrent(connection, it) }
                stillCurrent && audiences.capture(connection, sender, pending.stream) == pending.audience
            } == true && enabled()
        }
    }

    fun activityGuilds(): List<UUID> = read { routes.activityGuilds(it) }.orEmpty()

    fun activityStamp(guild: UUID): GuildWebhookRouteRepositorySQL.RouteStamp? =
        read { routes.findStamp(it, guild, GuildWebhookStream.ACTIVITY) }

    fun committedActivity(
        stamp: GuildWebhookRouteRepositorySQL.RouteStamp,
        summary: String,
        expiresAt: Instant,
        enabled: () -> Boolean = { true },
    ): Int {
        if (stamp.scope.stream != GuildWebhookStream.ACTIVITY || summary.isBlank() ||
            !expiresAt.isAfter(clock.instant()) || !enabled()
        ) return 0
        val route = read { routes.resolveStamp(it, stamp) } ?: return 0
        return dispatch.publishPrepared(listOf(route.destination), summary) {
            enabled() && expiresAt.isAfter(clock.instant()) && read { routes.isCurrent(it, route) } == true && enabled()
        }
    }

    private fun <T> read(action: (Connection) -> T): T? = try {
        openConnection().use(action)
    } catch (_: SQLException) {
        null
    }
}
