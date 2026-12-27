package net.lumalyte.lg.infrastructure.services

import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/** REQ-188: fire-and-forget webhook POST off the main thread, 10 second limit. */
class DiscordWebhookSender(
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build(),
    private val retryIfCurrent: (URI, Runnable) -> Unit = { _, action -> action.run() },
) : (String, String) -> Unit {
    private val logger = LoggerFactory.getLogger(DiscordWebhookSender::class.java)

    override fun invoke(url: String, json: String) {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(TIMEOUT)
            .header("Content-Type", "application/json")
            .header("User-Agent", "LumaGuilds")
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build()
        submit(request, retryAllowed = true)
    }

    private fun submit(request: HttpRequest, retryAllowed: Boolean) {
        client.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete { response, error ->
            when {
                error != null -> logger.warn("Discord prestige post failed ({})", error.javaClass.simpleName)
                response.statusCode() == 429 && retryAllowed -> {
                    // A rate limit is a definitive refusal. Never replay an ambiguous timeout.
                    val seconds = response.headers().firstValue("Retry-After").orElse("2").toDoubleOrNull()
                    if (seconds == null || seconds !in 0.0..300.0) {
                        logger.warn("Discord prestige post rate limited outside the retry window")
                    } else {
                        val delay = ceil(seconds * 1000).toLong().coerceAtLeast(1000)
                        logger.warn("Discord prestige post rate limited, retrying once in {} ms", delay)
                        CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS).execute {
                            retryIfCurrent(request.uri(), Runnable { submit(request, retryAllowed = false) })
                        }
                    }
                }
                response.statusCode() !in 200..299 -> logger.warn("Discord prestige post returned ${response.statusCode()}")
            }
        }
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}
