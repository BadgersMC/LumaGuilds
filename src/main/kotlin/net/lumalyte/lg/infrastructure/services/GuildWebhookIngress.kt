package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.function.Consumer
import java.util.function.Supplier

/** Optional private relay. No production sink is installed by the setup preview. */
internal class GuildWebhookIngress(
    private val relay: GuildWebhookRelay,
    private val lookup: ThreadPoolExecutor = ThreadPoolExecutor(
        2, 2, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(16),
        { task -> Thread(task, "LumaGuilds private chat admission").apply { isDaemon = true } },
    ),
    private val policyAllows: () -> Boolean = { true },
    private val clock: Clock = Clock.systemUTC(),
) : AutoCloseable {
    private val activityRoutes = ConcurrentHashMap<UUID, GuildWebhookRouteRepositorySQL.RouteStamp>()

    fun isAvailable(): Boolean = !lookup.isShutdown && policyAllows()
    fun admission(
        message: UUID,
        sender: UUID,
        stream: GuildWebhookStream,
        source: UUID,
        guilds: Set<UUID>,
    ): Supplier<Consumer<String>?> {
        if (!isAvailable()) return Supplier { null }
        val audience = java.util.Set.copyOf(guilds)
        return Supplier {
            if (!isAvailable()) return@Supplier null
            val ticket = try {
                lookup.submit<GuildWebhookRelay.Pending?> { relay.prepare(message, sender, stream, source, audience) }
            } catch (_: RejectedExecutionException) {
                return@Supplier null
            }
            val pending = try {
                ticket.get(35, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                ticket.cancel(true)
                Thread.currentThread().interrupt()
                null
            } catch (_: TimeoutException) {
                ticket.cancel(true)
                null
            } catch (_: ExecutionException) {
                null
            }
            pending?.let { Consumer { echo ->
                if (isAvailable()) {
                    val visible = GuildWebhookChatText.fromEcho(echo)
                    if (visible.isNotBlank()) relay.accepted(it, message, sender, visible, ::isAvailable)
                }
            } }
        }
    }

    fun primeActivityRoutes() = activityWork {
        relay.activityGuilds().forEach { guild -> refreshActivityStamp(guild) }
    }

    fun activityRouteChanged(guild: UUID) {
        activityRoutes.remove(guild)
        activityWork { refreshActivityStamp(guild) }
    }

    fun committedActivity(guild: UUID, summary: String) {
        if (summary.isBlank() || !isAvailable()) return
        // This read is nonblocking and precedes queue admission; a late lookup never
        // chooses the destination for this event. A cold/stale binding is fail closed.
        val admitted = activityRoutes[guild]
        val expiresAt = clock.instant().plusSeconds(30)
        activityWork {
            val current = refreshActivityStamp(guild)
            if (admitted != null && admitted == current) {
                relay.committedActivity(admitted, summary, expiresAt, ::isAvailable)
            }
        }
    }

    private fun refreshActivityStamp(guild: UUID): GuildWebhookRouteRepositorySQL.RouteStamp? {
        if (!isAvailable()) return null
        val current = relay.activityStamp(guild)
        if (current == null) activityRoutes.remove(guild)
        else if (isAvailable()) activityRoutes[guild] = current
        return current
    }

    private fun activityWork(action: () -> Unit) {
        if (lookup.isShutdown) return
        try {
            lookup.execute { if (isAvailable()) action() }
        } catch (_: RejectedExecutionException) {
            // Drop rather than backlogging events or blocking the server thread.
        }
    }

    override fun close() {
        lookup.shutdownNow()
        activityRoutes.clear()
    }
}
