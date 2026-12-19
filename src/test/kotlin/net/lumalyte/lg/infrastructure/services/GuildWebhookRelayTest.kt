package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookAudienceSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuildWebhookRelayTest {
    @TempDir lateinit var dir: Path
    private val source = UUID.randomUUID()
    private val ally = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val allyOwner = UUID.randomUUID()
    private val sender = UUID.randomUUID()
    private val message = UUID.randomUUID()
    private val token = "secret_not_for_network_use_0123456789"
    private val sourceUrl = "https://discord.com/api/webhooks/12345678901234567/$token"
    private val allyUrl = "https://discord.com/api/webhooks/22345678901234567/$token"
    private val cipher = assertNotNull(GuildWebhookCredentialCipher.fromBase64(
        Base64.getEncoder().encodeToString(ByteArray(32) { 37 }),
    ))
    private val routes = GuildWebhookRouteRepositorySQL(cipher)
    private fun connect() = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("webhook.sqlite"))

    @Test
    fun allyAcceptanceNeedsBothIndependentRoutesAndCannotBeReplayed() {
        fixture { relay, calls, pool ->
            val stream = GuildWebhookStream.ALLY_CHAT
            save(source, owner, stream, sourceUrl)
            assertNull(prepare(relay, stream))
            save(ally, allyOwner, stream, allyUrl)
            val pending = assertNotNull(prepare(relay, stream))
            assertEquals(0, relay.accepted(pending, UUID.randomUUID(), sender, "wrong"))
            assertEquals(2, relay.accepted(pending, message, sender, "approved relay"))
            assertEquals(0, relay.accepted(pending, message, sender, "replay"))
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(2, calls.size)
            assertTrue(calls.all { "approved relay" in it && token !in it && "replay" !in it })
        }
    }

    @Test
    fun sameUrlRotationAfterAdmissionInvalidatesAllQueuedAllyCopies() {
        fixture { relay, calls, pool ->
            val stream = GuildWebhookStream.ALLY_CHAT
            save(source, owner, stream, sourceUrl)
            save(ally, allyOwner, stream, allyUrl)
            val pending = assertNotNull(prepare(relay, stream))
            val hold = CountDownLatch(1)
            pool.execute { hold.await(5, TimeUnit.SECONDS) }
            assertEquals(2, relay.accepted(pending, message, sender, "not sent"))
            save(ally, allyOwner, stream, allyUrl)
            hold.countDown()
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertTrue(calls.isEmpty())
        }
    }

    @Test
    fun guildAdminIsNotTheModeratorAndRankRevocationBlocksRetry() {
        fixture(mutateAfter429 = {
            exec("UPDATE ranks SET permissions = '' WHERE priority = 1")
        }) { relay, calls, pool ->
            val stream = GuildWebhookStream.MODERATOR_CHAT
            save(source, owner, stream, sourceUrl)
            save(source, owner, GuildWebhookStream.ADMIN_CHAT, allyUrl)
            assertNull(prepare(relay, GuildWebhookStream.ADMIN_CHAT))
            assertEquals(1, relay.accepted(assertNotNull(prepare(relay, stream)), message, sender, "mod"))
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(1, calls.size)
            assertNull(prepare(relay, stream))
        }
    }

    @Test
    fun committedActivityUsesOnlyItsRouteAndChecksRevocation() {
        fixture { relay, calls, pool ->
            save(source, owner, GuildWebhookStream.GUILD_CHAT, sourceUrl)
            assertNull(relay.activityStamp(source))
            save(source, owner, GuildWebhookStream.ACTIVITY, allyUrl)
            assertEquals(listOf(source), relay.activityGuilds())
            val admitted = assertNotNull(relay.activityStamp(source))
            assertEquals(1, relay.committedActivity(admitted, "activity", Instant.now().plusSeconds(30)))
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(1, calls.size)
            assertTrue(calls.single().contains("activity"))
        }
    }

    @Test
    fun queuedActivityDoesNotFollowNewOwnerOrRoute() {
        fixture { relay, calls, pool ->
            val stream = GuildWebhookStream.ACTIVITY
            save(source, owner, stream, sourceUrl)
            val lookup = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
            GuildWebhookIngress(relay, lookup).use { ingress ->
                ingress.primeActivityRoutes()
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                val hold = CountDownLatch(1)
                lookup.execute { hold.await(5, TimeUnit.SECONDS) }
                try {
                    ingress.committedActivity(source, "old queued activity")
                    connect().use { c -> GuildWebhookRouteRepositorySQL.clear(c, source) }
                    exec("DELETE FROM members WHERE player_id = '$owner'")
                    exec("INSERT INTO members VALUES ('$allyOwner', '$source', 'owner', 'transfer')")
                    save(source, allyOwner, stream, allyUrl)
                } finally {
                    hold.countDown()
                }
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                pool.submit {}.get(5, TimeUnit.SECONDS)
                assertTrue(calls.isEmpty())

                ingress.committedActivity(source, "new activity after rebinding")
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                pool.submit {}.get(5, TimeUnit.SECONDS)
                assertEquals(1, calls.size)
                assertTrue(calls.single().contains("new activity after rebinding"))
            }
        }
    }

    @Test
    fun queuedActivityWithoutKnownBindingCannotFollowNewOptIn() {
        fixture { relay, calls, pool ->
            val lookup = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
            GuildWebhookIngress(relay, lookup).use { ingress ->
                val hold = CountDownLatch(1)
                lookup.execute { hold.await(5, TimeUnit.SECONDS) }
                try {
                    ingress.committedActivity(source, "older unopted activity")
                    save(source, owner, GuildWebhookStream.ACTIVITY, sourceUrl)
                } finally {
                    hold.countDown()
                }
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                pool.submit {}.get(5, TimeUnit.SECONDS)
                assertTrue(calls.isEmpty())
                ingress.committedActivity(source, "new opted-in activity")
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                pool.submit {}.get(5, TimeUnit.SECONDS)
                assertEquals(1, calls.size)
                assertTrue(calls.single().contains("new opted-in activity"))
            }
        }
    }

    @Test
    fun durableDisconnectRevokesActivityAlreadyWaitingInDispatcher() {
        fixture { relay, calls, pool ->
            val stream = GuildWebhookStream.ACTIVITY
            save(source, owner, stream, sourceUrl)
            val admitted = assertNotNull(relay.activityStamp(source))
            val hold = CountDownLatch(1)
            pool.execute { hold.await(5, TimeUnit.SECONDS) }
            try {
                assertEquals(1, relay.committedActivity(admitted, "must not be delivered", Instant.now().plusSeconds(30)))
                connect().use { c -> assertTrue(routes.remove(c, admitted.scope)) }
                // Reconnect with the same owner and URL but a different encrypted row revision.
                save(source, owner, stream, sourceUrl)
            } finally {
                hold.countDown()
            }
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertTrue(calls.isEmpty())
        }
    }

    private fun prepare(relay: GuildWebhookRelay, stream: GuildWebhookStream) = relay.prepare(
        message, sender, stream, source, if (stream == GuildWebhookStream.ALLY_CHAT) setOf(source, ally) else setOf(source),
    )

    private fun exec(sql: String) {
        connect().use { c -> c.createStatement().use { it.execute(sql) } }
    }

    private fun save(guild: UUID, currentOwner: UUID, stream: GuildWebhookStream, url: String) {
        connect().use { c ->
            assertTrue(routes.save(c, SqlDialect.SQLITE, GuildWebhookCredentialCipher.Scope(guild, currentOwner, stream),
                assertNotNull(GuildWebhookDestination.parse(url))))
        }
    }

    private fun fixture(
        mutateAfter429: (() -> Unit)? = null,
        test: (GuildWebhookRelay, LinkedBlockingQueue<String>, ThreadPoolExecutor) -> Unit,
    ) {
        exec("CREATE TABLE guilds (id TEXT PRIMARY KEY)")
        exec("CREATE TABLE guild_penalties (guild_id TEXT, penalty_type TEXT, amount BIGINT, created_at BIGINT)")
        exec("CREATE TABLE ranks (id TEXT PRIMARY KEY, guild_id TEXT, priority INT, permissions TEXT)")
        exec("CREATE TABLE members (player_id TEXT, guild_id TEXT, rank_id TEXT, joined_at TEXT)")
        exec("CREATE TABLE relations (id TEXT PRIMARY KEY, guild_a TEXT, guild_b TEXT, type TEXT, status TEXT, updated_at TEXT, expires_at TEXT)")
        connect().use { GuildWebhookRouteRepositorySQL.create(it) }
        val moderator = UUID.randomUUID()
        exec("INSERT INTO guilds VALUES ('$source'), ('$ally')")
        exec("INSERT INTO ranks VALUES ('owner', '$source', 0, ''), ('allyOwner', '$ally', 0, ''), ('$moderator', '$source', 1, 'MODERATE_CHAT')")
        exec("INSERT INTO members VALUES ('$owner', '$source', 'owner', 'join'), ('$allyOwner', '$ally', 'allyOwner', 'join'), ('$sender', '$source', '$moderator', 'join')")
        exec("INSERT INTO relations VALUES ('${UUID.randomUUID()}', '$ally', '$source', 'ALLY', 'ACTIVE', 'revision', NULL)")
        val calls = LinkedBlockingQueue<String>()
        val pool = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        GuildDiscordWebhookDispatch(
            deliver = { _, text ->
                calls.add(text)
                if (mutateAfter429 != null) GuildWebhookHttpResult(429, 1) else GuildWebhookHttpResult(204)
            },
            pause = { mutateAfter429?.invoke() ?: Unit },
            pool = pool,
        ).use { dispatch -> test(GuildWebhookRelay(::connect, GuildWebhookAudienceSQL(), routes, dispatch), calls, pool) }
    }
}
