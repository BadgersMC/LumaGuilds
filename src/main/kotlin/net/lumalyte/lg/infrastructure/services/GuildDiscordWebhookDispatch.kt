package net.lumalyte.lg.infrastructure.services

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal enum class GuildWebhookStream { ACTIVITY, GUILD_CHAT, MODERATOR_CHAT, ADMIN_CHAT, ALLY_CHAT }

/** Accept only an ordinary Discord webhook URL. Construct the actual URI from validated fields. */
internal class GuildWebhookDestination private constructor(internal val uri: URI) {
    override fun toString(): String = "GuildWebhookDestination([redacted])"

    companion object {
        private val url = Regex("https://discord\\.com/api/webhooks/([0-9]{17,20})/([A-Za-z0-9_-]{30,150})")
        fun parse(raw: String): GuildWebhookDestination? {
            val matched = url.matchEntire(raw.trim()) ?: return null
            val (id, token) = matched.destructured
            return GuildWebhookDestination(URI.create("https://discord.com/api/v10/webhooks/$id/$token?wait=true"))
        }
    }
}

/**
 * Outbound-only transport. A route is isolated by guild and stream, and replacement or removal
 * invalidates queued work. An HTTP request already accepted by Discord cannot be recalled.
 * No event body or destination is logged, and this transport never saves chat to disk.
 */
internal class GuildDiscordWebhookDispatch(
    private val deliver: (GuildWebhookDestination, String) -> GuildWebhookHttpResult,
    private val pause: (Long) -> Unit = Thread::sleep,
    private val pool: ThreadPoolExecutor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(128),
        { task -> Thread(task, "LumaGuilds guild webhooks").apply { isDaemon = true } },
    ),
) : AutoCloseable {
    private data class Key(val guild: UUID, val stream: GuildWebhookStream)
    private class Route(val destination: GuildWebhookDestination)
    private val routes = ConcurrentHashMap<Key, Route>()

    fun configure(guild: UUID, stream: GuildWebhookStream, destination: GuildWebhookDestination?) {
        val key = Key(guild, stream)
        if (destination == null) routes.remove(key) else routes[key] = Route(destination)
    }

    fun clear(guild: UUID) = GuildWebhookStream.entries.forEach { configure(guild, it, null) }

    /** Only committed activity can use the legacy single-destination entry point. */
    fun publish(guild: UUID, stream: GuildWebhookStream, text: String, stillAllowed: () -> Boolean = { true }): Boolean {
        if (stream != GuildWebhookStream.ACTIVITY) return false
        val key = Key(guild, stream)
        val route = routes[key] ?: return false
        return enqueue(route.destination, text) { routes[key] === route && stillAllowed() && routes[key] === route }
    }

    /**
     * Called only with the complete audience of a RoseChat delivery that passed chat policy.
     * A null source or audience means the integration could not resolve it, not an empty alliance.
     * The worker guard must revalidate the authoritative ownership, channel permissions, membership,
     * alliance and consent snapshot without accessing the Bukkit API from the webhook thread.
     */
    fun publishAcceptedChat(
        stream: GuildWebhookStream,
        sourceGuild: UUID?,
        audienceGuilds: Set<UUID>?,
        text: String,
        stillAllowed: (UUID, Set<UUID>) -> Boolean,
    ): Int {
        if (stream == GuildWebhookStream.ACTIVITY || sourceGuild == null || audienceGuilds == null) return 0
        val audience = java.util.Set.copyOf(audienceGuilds)
        if (sourceGuild !in audience) return 0
        if (stream != GuildWebhookStream.ALLY_CHAT && audience.size != 1) return 0

        val snapshot = audience.associate { guild ->
            val key = Key(guild, stream)
            key to (routes[key] ?: return 0)
        }
        return snapshot.count { (_, route) ->
            enqueue(route.destination, text) {
                snapshot.all { (memberKey, memberRoute) -> routes[memberKey] === memberRoute } &&
                    stillAllowed(sourceGuild, audience) &&
                    snapshot.all { (memberKey, memberRoute) -> routes[memberKey] === memberRoute }
            }
        }
    }

    /** Routes were captured before chat acceptance. The SQL guard must check every one on each attempt. */
    fun publishPrepared(
        destinations: Collection<GuildWebhookDestination>,
        text: String,
        stillAllowed: () -> Boolean,
    ): Int = destinations.distinctBy { it.uri }.count { enqueue(it, text, stillAllowed) }

    private fun enqueue(destination: GuildWebhookDestination, text: String, stillAllowed: () -> Boolean): Boolean {
        if (text.isBlank()) return false
        val clipped = text.take(1900).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
        val body = """{"allowed_mentions":{"parse":[]},"flags":4,"content":""" + jsonString(clipped) + "}"
        return try {
            pool.execute { dispatch(destination, body, stillAllowed) }
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    private fun dispatch(destination: GuildWebhookDestination, body: String, stillAllowed: () -> Boolean) {
        try {
            if (!stillAllowed()) return
            val response = deliver(destination, body)
            val delay = response.retryAfterMillis
            if (response.status == 429 && delay != null && delay in 1..10_000) {
                pause(delay)
                if (stillAllowed()) deliver(destination, body)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: java.io.IOException) {
            // An ambiguous timeout must not be replayed. Delivery cannot fail game chat.
        } catch (_: RuntimeException) {
            // HTTP implementation errors can include a destination token in their message.
        }
    }

    override fun close() {
        routes.clear()
        pool.shutdownNow()
    }

    private fun jsonString(value: String): String = buildString {
        append('"')
        value.forEach { char ->
            when {
                char == '"' || char == '\\' -> append('\\').append(char)
                char < ' ' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> append(char)
            }
        }
        append('"')
    }
}

internal data class GuildWebhookHttpResult(val status: Int, val retryAfterMillis: Long? = null)

/** Blocking by design: invoked only on the dedicated bounded dispatcher worker. */
internal class GuildWebhookHttpDelivery : (GuildWebhookDestination, String) -> GuildWebhookHttpResult {
    private val timeout = Duration.ofSeconds(5)
    private val client = HttpClient.newBuilder()
        .connectTimeout(timeout)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    override fun invoke(destination: GuildWebhookDestination, body: String): GuildWebhookHttpResult {
        val request = HttpRequest.newBuilder(destination.uri)
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .header("User-Agent", "LumaGuilds")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = client.send(request, HttpResponse.BodyHandlers.discarding())
        val delay = if (response.statusCode() == 429) {
            response.headers().firstValue("Retry-After").orElse("")
                .toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }
                ?.let { kotlin.math.ceil(it * 1000).toLong() }
        } else null
        return GuildWebhookHttpResult(response.statusCode(), delay)
    }
}
