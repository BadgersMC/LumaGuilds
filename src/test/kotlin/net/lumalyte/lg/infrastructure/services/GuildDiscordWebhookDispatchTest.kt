package net.lumalyte.lg.infrastructure.services

import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuildDiscordWebhookDispatchTest {
    private val guild = UUID.randomUUID()
    private val otherGuild = UUID.randomUUID()
    private val token = "test-token-not-a-real-credential_0123456789"
    private val url = "https://discord.com/api/webhooks/123456789012345678/$token"
    private val route = assertNotNull(GuildWebhookDestination.parse(url))

    @Test
    fun replacementDuringRateLimitBlocksRetryAndQueuedMessages() {
        val original = Any()
        var channel = original
        val guard = net.lumalyte.lg.di.runtime.PrivateChannelGuard(mapOf("guild" to original)) { channel }
        val sent = LinkedBlockingQueue<String>()
        val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        GuildDiscordWebhookDispatch(
            deliver = { _, text -> sent.add(text); GuildWebhookHttpResult(429, 1) },
            pause = { channel = Any() },
            pool = worker,
            verifyChannels = guard::verify,
        ).use { dispatch ->
            assertEquals(1, dispatch.publishPrepared(listOf(route), "first") { true })
            assertEquals(1, dispatch.publishPrepared(listOf(route), "second") { true })
            worker.submit {}.get(5, TimeUnit.SECONDS)
            assertFalse(guard.active())
            assertEquals(1, sent.size)
            assertTrue("first" in sent.single())
        }
    }

    @Test
    fun acceptsOnlyCanonicalDiscordAndRedactsToken() {
        assertEquals("discord.com", route.uri.host)
        assertFalse(route.toString().contains(token))
        for (invalid in listOf(
            url.replace("https:", "http:"), url.replace("discord.com", "discord.com.example.org"),
            url.replace("discord.com", "discord.com@127.0.0.1"),
            url.replace("discord.com", "discord.com:8443"), "$url?thread_id=42", "$url#x",
            url.replace("/api/", "/somewhere/"), url.replace(token, "invalid"),
        )) assertNull(GuildWebhookDestination.parse(invalid))
    }

    @Test
    fun optInIsIsolatedByGuildAndStreamAndSuppressesMentions() {
        val posted = LinkedBlockingQueue<String>()
        GuildDiscordWebhookDispatch({ _, body -> posted.add(body); GuildWebhookHttpResult(200) }).use { bridge ->
            assertFalse(bridge.publish(guild, GuildWebhookStream.ACTIVITY, "off"))
            bridge.configure(guild, GuildWebhookStream.ACTIVITY, route)
            assertFalse(bridge.publish(otherGuild, GuildWebhookStream.ACTIVITY, "other guild"))
            GuildWebhookStream.entries.filter { it != GuildWebhookStream.ACTIVITY }.forEach { stream ->
                assertFalse(bridge.publish(guild, stream, "chat off"))
            }
            assertTrue(bridge.publish(guild, GuildWebhookStream.ACTIVITY, "test @everyone\n\"quoted\""))
            assertEquals(
                """{"allowed_mentions":{"parse":[]},"flags":4,"content":"test @everyone\u000a\"quoted\""}""",
                posted.poll(3, TimeUnit.SECONDS),
            )
        }
    }

    @Test
    fun replacingEndpointDropsQueuedWorkRatherThanForwardingToNewChannel() {
        val pool = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        val hold = CountDownLatch(1)
        pool.execute { hold.await(3, TimeUnit.SECONDS) }
        val posted = LinkedBlockingQueue<GuildWebhookDestination>()
        GuildDiscordWebhookDispatch(
            deliver = { actual, _ -> posted.add(actual); GuildWebhookHttpResult(200) }, pool = pool,
        ).use { bridge ->
            bridge.configure(guild, GuildWebhookStream.GUILD_CHAT, route)
            assertEquals(1, bridge.publishAcceptedChat(GuildWebhookStream.GUILD_CHAT, guild, setOf(guild), "stale") { _, _ -> true })
            val replacement = assertNotNull(GuildWebhookDestination.parse(url.replace("123456789", "987654321")))
            bridge.configure(guild, GuildWebhookStream.GUILD_CHAT, replacement)
            assertEquals(1, bridge.publishAcceptedChat(GuildWebhookStream.GUILD_CHAT, guild, setOf(guild), "new") { _, _ -> true })
            hold.countDown()
            assertEquals(replacement, posted.poll(3, TimeUnit.SECONDS))
            assertNull(posted.poll())
        }
    }

    @Test
    fun queuedAllyRetryStopsWhenConsentChanges() {
        val pool = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        val shared = java.util.concurrent.atomic.AtomicBoolean(true)
        var calls = 0
        GuildDiscordWebhookDispatch(
            deliver = { _, _ -> calls++; GuildWebhookHttpResult(429, 10) },
            pause = { shared.set(false) }, pool = pool,
        ).use { bridge ->
            bridge.configure(guild, GuildWebhookStream.ALLY_CHAT, route)
            assertEquals(1, bridge.publishAcceptedChat(GuildWebhookStream.ALLY_CHAT, guild, setOf(guild), "message") { _, _ -> shared.get() })
            pool.submit {}.get(3, TimeUnit.SECONDS)
            assertEquals(1, calls)
        }
    }

    @Test
    fun ambiguousSourceOrAudienceAndWrongStreamFailClosed() {
        GuildDiscordWebhookDispatch({ _, _ -> error("Invalid message escaped") }).use { bridge ->
            for (stream in GuildWebhookStream.entries) bridge.configure(guild, stream, route)
            fun chat(stream: GuildWebhookStream, source: UUID?, audience: Set<UUID>?): Int =
                bridge.publishAcceptedChat(stream, source, audience, "message") { _, _ -> true }
            assertEquals(0, chat(GuildWebhookStream.GUILD_CHAT, null, setOf(guild)))
            assertEquals(0, chat(GuildWebhookStream.GUILD_CHAT, guild, null))
            assertEquals(0, chat(GuildWebhookStream.GUILD_CHAT, guild, setOf(otherGuild)))
            assertEquals(0, chat(GuildWebhookStream.GUILD_CHAT, guild, setOf(guild, otherGuild)))
            assertEquals(0, chat(GuildWebhookStream.ACTIVITY, guild, setOf(guild)))
            for (stream in GuildWebhookStream.entries.filter { it != GuildWebhookStream.ACTIVITY }) {
                assertFalse(bridge.publish(guild, stream, "Direct chat publish"))
            }
        }
    }

    @Test
    fun guildModeratorAndAdminRequireTheirOwnOptIn() {
        val posted = LinkedBlockingQueue<GuildWebhookDestination>()
        val modRoute = assertNotNull(GuildWebhookDestination.parse(url.replace("123456789", "987654321")))
        GuildDiscordWebhookDispatch({ actual, _ -> posted.add(actual); GuildWebhookHttpResult(200) }).use { bridge ->
            bridge.configure(guild, GuildWebhookStream.GUILD_CHAT, route)
            bridge.configure(guild, GuildWebhookStream.MODERATOR_CHAT, modRoute)
            fun chat(stream: GuildWebhookStream): Int =
                bridge.publishAcceptedChat(stream, guild, setOf(guild), "message") { _, _ -> true }
            assertEquals(0, chat(GuildWebhookStream.ADMIN_CHAT))
            assertEquals(1, chat(GuildWebhookStream.MODERATOR_CHAT))
            assertEquals(1, chat(GuildWebhookStream.GUILD_CHAT))
            assertEquals(modRoute, posted.poll(3, TimeUnit.SECONDS))
            assertEquals(route, posted.poll(3, TimeUnit.SECONDS))
        }
    }

    @Test
    fun unconfiguredAlliesDoNotBlockTheSourceAndChangesInvalidateCapturedRoutes() {
        val pool = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        val hold = CountDownLatch(1)
        pool.execute { hold.await(3, TimeUnit.SECONDS) }
        val posted = LinkedBlockingQueue<GuildWebhookDestination>()
        val otherRoute = assertNotNull(GuildWebhookDestination.parse(url.replace("123456789", "987654321")))
        GuildDiscordWebhookDispatch(
            deliver = { actual, _ -> posted.add(actual); GuildWebhookHttpResult(200) }, pool = pool,
        ).use { bridge ->
            val audience = mutableSetOf(guild, otherGuild)
            fun chat(): Int = bridge.publishAcceptedChat(GuildWebhookStream.ALLY_CHAT, guild, audience, "message") { source, captured ->
                source == guild && captured == setOf(guild, otherGuild)
            }
            assertEquals(0, chat())
            bridge.configure(guild, GuildWebhookStream.ALLY_CHAT, route)
            assertEquals(1, chat())
            bridge.configure(otherGuild, GuildWebhookStream.ALLY_CHAT, otherRoute)
            assertEquals(2, chat())
            bridge.configure(otherGuild, GuildWebhookStream.ALLY_CHAT, null)
            bridge.configure(otherGuild, GuildWebhookStream.ALLY_CHAT, otherRoute)
            assertEquals(2, chat())
            audience.clear()
            hold.countDown()
            pool.submit {}.get(3, TimeUnit.SECONDS)
            assertEquals(3, posted.size)
            assertEquals(2, posted.count { it == route })
            assertEquals(setOf(route, otherRoute), posted.toSet())
        }
    }

    @Test
    fun disconnectingAnAllyDuringRetryCancelsAllRemainingCopies() {
        val pool = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        var calls = 0
        lateinit var bridge: GuildDiscordWebhookDispatch
        bridge = GuildDiscordWebhookDispatch(
            deliver = { _, _ -> calls++; GuildWebhookHttpResult(429, 10) },
            pause = { bridge.configure(otherGuild, GuildWebhookStream.ALLY_CHAT, null) },
            pool = pool,
        )
        bridge.use {
            bridge.configure(guild, GuildWebhookStream.ALLY_CHAT, route)
            bridge.configure(otherGuild, GuildWebhookStream.ALLY_CHAT, route)
            assertEquals(2, bridge.publishAcceptedChat(
                GuildWebhookStream.ALLY_CHAT, guild, setOf(guild, otherGuild), "message",
            ) { _, _ -> true })
            pool.submit {}.get(3, TimeUnit.SECONDS)
            assertEquals(1, calls)
        }
    }

    @Test
    fun rateLimitRetriesOnceButAmbiguousIoFailureDoesNotRetry() {
        val pool = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        var calls = 0
        val delays = mutableListOf<Long>()
        GuildDiscordWebhookDispatch(
            deliver = { _, _ ->
                calls++
                when (calls) {
                    1, 2 -> GuildWebhookHttpResult(429, 10)
                    else -> throw IOException("test")
                }
            },
            pause = { delays.add(it) }, pool = pool,
        ).use { bridge ->
            bridge.configure(guild, GuildWebhookStream.ACTIVITY, route)
            assertTrue(bridge.publish(guild, GuildWebhookStream.ACTIVITY, "rate limit"))
            assertTrue(bridge.publish(guild, GuildWebhookStream.ACTIVITY, "io"))
            pool.submit {}.get(3, TimeUnit.SECONDS)
            assertEquals(3, calls)
            assertEquals(listOf(10L), delays)
        }
    }
}
