package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.infrastructure.persistence.guilds.GuildInboxSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildDiscordBindings
import net.lumalyte.lg.infrastructure.persistence.guilds.committingTransaction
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
import kotlin.test.assertFalse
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
    fun allyAcceptanceSnapshotsOnlyOptedInDestinationsAndCannotBeReplayed() {
        fixture { relay, calls, pool ->
            val stream = GuildWebhookStream.ALLY_CHAT
            save(source, owner, stream, sourceUrl)
            val own = assertNotNull(prepare(relay, stream))
            assertEquals(1, relay.accepted(own, message, sender, "local only"))
            pool.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(1, calls.size)
            calls.clear()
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
                    connect().use { c -> c.committingTransaction { GuildDiscordBindings.clear(c, source) } }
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

    @Test
    fun guildBotPilotUsesStableGuildOrOwnerIdsAndFailsClosed() {
        for (value in listOf("", "all\ninvalid", "guild=Enthusiast", "owner=FainNeito", "owner=$owner\nbad")) {
            assertFalse(GuildBotAccess.parse(value).allows(source, owner))
        }
        val policy = GuildBotAccess.parse("guild=$source\nowner=$allyOwner")
        assertTrue(policy.allows(source, owner))
        assertTrue(policy.allows(ally, allyOwner))
        assertFalse(policy.allows(ally, owner))
        assertTrue(GuildBotAccess.parse("all").allows(ally, owner))
    }

    @Test
    fun pilotBlocksExistingAndNewBotAccessButPreservesOutboundWebhook() {
        fixture { _, _, _ ->
            val stream = GuildWebhookStream.GUILD_CHAT
            save(source, owner, stream, sourceUrl)
            connect().use { c ->
                val allowed = GuildInboxSQL(routes, GuildBotAccess.parse("owner=$owner"))
                val blocked = GuildInboxSQL(routes, GuildBotAccess.parse("guild=$ally"))
                val server = "123456789012345678"
                val channel = "123456789012345679"
                val stamp = assertNotNull(routes.findStamp(c, source, stream))
                assertNull(blocked.companionStore.owned(c, owner))
                assertNull(blocked.companionStore.bind(c, server, owner))
                assertFalse(blocked.enable(c, stamp, channel))
                val paired = assertNotNull(allowed.companionStore.bind(c, server, owner))
                assertTrue(allowed.enable(c, stamp, channel))
                assertNotNull(allowed.admit(c, channel, sender))
                assertNull(blocked.admit(c, channel, sender))
                assertNull(blocked.companionStore.access(c, server, sender))
                assertNull(blocked.companionStore.installed(c, server))
                assertFalse(blocked.companionStore.configure(c, paired, "roles"))
                assertNotNull(routes.resolveStamp(c, stamp))
            }
        }
    }

    @Test
    fun companionActivitiesUseOneResponsePerMemberAndRespectPairing() {
        fixture { _, _, _ ->
            connect().use { c ->
                val db = GuildInboxSQL(routes, GuildBotAccess.parse("all")).companionStore
                val server = "123456789012345678"
                val b = assertNotNull(db.bind(c, server, owner))
                val poll = db.createPost(c, b, owner, "poll", "Battle?", 100, 200)
                assertFalse(db.respond(c, b, allyOwner, poll, true, 101))
                assertTrue(db.respond(c, b, sender, poll, true, 101))
                assertTrue(db.respond(c, b, sender, poll, false, 102))
                assertFalse(db.respond(c, b, sender, poll, true, 200))
                val result = db.posts(c, b, "poll", 0).single()
                assertEquals(0, result.yes)
                assertEquals(1, result.no)
                val event = db.createPost(c, b, owner, "event", "Raid", 110, 220)
                assertTrue(db.due(c, b, 199).isEmpty())
                assertEquals(listOf(poll), db.due(c, b, 200).map { it.id })
                assertTrue(db.claimPost(c, b, poll, 200))
                assertFalse(db.claimPost(c, b, poll, 201))
                assertFalse(db.claimPost(c, b, event, 201))
                val ticket = db.beginAudit(c, b, owner, "kick", sender)
                assertTrue(db.finishAudit(c, ticket, "done"))
                assertFalse(db.finishAudit(c, ticket, "failed"))
                assertEquals("done", db.audit(c, b, 0).single().result)
                assertTrue(db.configure(c, b, "roles"))
                val updated = assertNotNull(db.installed(c, server))
                assertEquals(event, db.due(c, updated, 222).single().id)
                assertFalse(db.respond(c, b, sender, event, true, 215))
                assertTrue(db.configure(c, updated, "disconnect"))
                val again = assertNotNull(db.bind(c, server, owner))
                assertTrue(db.posts(c, again, "poll", 0).isEmpty())
                assertFalse(db.respond(c, again, sender, event, true, 215))
            }
        }
    }

    @Test
    fun companionScopesMembershipAndRevokesOnTransfer() {
        fixture { _, _, _ ->
            connect().use { c ->
                val db = GuildInboxSQL(routes, GuildBotAccess.parse("all")).companionStore
                val server = "123456789012345678"
                assertNull(db.bind(c, server, sender))
                val binding = assertNotNull(db.bind(c, server, owner))
                assertFalse(binding.sync)
                assertNull(db.bind(c, server, allyOwner))
                assertNull(db.bind(c, "223456789012345678", owner))
                assertNull(db.access(c, server, allyOwner))
                assertEquals(binding, db.access(c, server, sender))
                assertTrue(db.trackVoice(c, "room", "linked"))
                assertTrue(db.voiceAccounts(c, "other").isEmpty())
                assertEquals(listOf("linked"), db.voiceAccounts(c, "room"))
                assertTrue(db.untrackVoice(c, "room", "linked"))
                assertTrue(db.voiceAccounts(c, "room").isEmpty())
                assertTrue(db.preferences(c, binding).isEmpty())
                assertTrue(db.preference(c, binding, "bank", "111"))
                assertEquals(listOf(binding), db.subscribed(c, "bank"))
                assertTrue(db.configure(c, binding, "roles"))
                assertFalse(db.configure(c, binding, "roles"))
                val enabled = assertNotNull(db.access(c, server, owner))
                assertTrue(enabled.sync)
                assertEquals("111", db.preferences(c, enabled)["bank"])
                assertFalse(db.preference(c, binding, "bank", "222"))
                db.remember(c, server, "rank", "role")
                db.track(c, server, "account", "role")
                assertEquals("role", db.roles(c, server)["rank"])
                c.committingTransaction { GuildDiscordBindings.clear(c, source) }
                assertNull(db.access(c, server, owner))
                assertFalse(db.configure(c, enabled, "roles"))
                assertTrue(db.subscribed(c, "bank").isEmpty())
                assertTrue(db.preferences(c, assertNotNull(db.bind(c, server, owner))).isEmpty())
                assertEquals(setOf("account" to "role"), db.grants(c, server))
                db.forget(c, server, "account", "role")
                assertTrue(db.grants(c, server).isEmpty())
            }
        }
    }

    @Test
    fun companionReadsProgressionVaultAndDeduplicatedHistory() {
        fixture { _, _, _ ->
            connect().use { c ->
                val db = GuildInboxSQL(routes, GuildBotAccess.parse("all")).companionStore
                c.createStatement().use { sql ->
                    sql.execute("ALTER TABLE guilds ADD COLUMN level INT DEFAULT 1")
                    sql.execute("ALTER TABLE guilds ADD COLUMN name TEXT DEFAULT 'Example'")
                    sql.execute("ALTER TABLE ranks ADD COLUMN name TEXT DEFAULT 'Member'")
                    sql.execute("CREATE TABLE guild_progression(guild_id TEXT, current_level INT, total_experience BIGINT)")
                    sql.execute("INSERT INTO guild_progression VALUES ('$source', 7, 456)")
                    sql.execute("CREATE TABLE vault_gold(guild_id TEXT, balance BIGINT)")
                    sql.execute("INSERT INTO vault_gold VALUES ('$source', 987)")
                    sql.execute("CREATE TABLE membership_history(guild_id TEXT, player_id TEXT, departed_at TEXT, departure_reason TEXT)")
                    sql.execute("INSERT INTO membership_history VALUES ('$source','$sender','3','KICKED')," +
                        "('$source','$allyOwner','1','LEFT'),('$source','$allyOwner','2','KICKED'),('$ally','$source','1','BANNED')")
                }
                c.createStatement().use { sql ->
                    sql.execute("ALTER TABLE membership_history ADD COLUMN joined_at TEXT DEFAULT '2026-12-01'")
                    sql.execute("CREATE TABLE bank_transactions(guild_id TEXT, actor_id TEXT,type TEXT,amount INT,fee INT)")
                    sql.execute("INSERT INTO bank_transactions VALUES ('$source','$sender','DEPOSIT',100,0)," +
                        "('$source','$sender','WITHDRAWAL',20,5),('$ally','$sender','DEPOSIT',500,0)," +
                        "('$source','$allyOwner','DEPOSIT',500,0)")
                }
                assertEquals(listOf(sender to 75L), db.contributors(c, source))
                assertEquals(3, db.history(c, source, 0).size)
                assertTrue(db.history(c, source, 0).any { it.second.contains("Kicked") })
                val stats = assertNotNull(db.stats(c, source))
                assertEquals(987L, stats.balance)
                assertEquals(7, stats.level)
                assertEquals(456L, stats.xp)
                assertEquals(setOf(owner, sender), db.members(c, source).keys)
                assertEquals(setOf(owner, sender, allyOwner), db.lifetime(c, source))
                assertEquals(mapOf(allyOwner to "Kicked"), db.departures(c, source, listOf(allyOwner, sender)))
                assertTrue(db.departures(c, source, emptyList()).isEmpty())
            }
        }
    }

    @Test
    fun inboundNeedsActiveRouteConsentAndCurrentUnmutedMember() {
        fixture { _, _, _ ->
            val stream = GuildWebhookStream.GUILD_CHAT
            val channel = "123456789012345678"
            save(source, owner, stream, sourceUrl)
            connect().use { c ->
                val inbound = GuildInboxSQL(routes, GuildBotAccess.parse("all"))
                val stamp = assertNotNull(routes.findStamp(c, source, stream))
                assertNull(inbound.admit(c, channel, sender))
                assertTrue(inbound.enable(c, stamp, channel))
                val admitted = assertNotNull(inbound.admit(c, channel, sender))
                assertEquals(source, admitted.route.scope.guild)
                assertTrue(channel in inbound.channels(c))
                assertEquals(channel, inbound.status(c, stamp))
                exec("DELETE FROM members WHERE player_id = '$sender'")
                assertNull(inbound.admit(c, channel, sender))
                exec("INSERT INTO members VALUES ('$sender', '$source', '${admitted.member.rank}', 'rejoined')")
                assertTrue(inbound.admit(c, channel, sender) != admitted)
                assertNull(inbound.admit(c, channel, allyOwner))
                assertNull(inbound.admit(c, "223456789012345678", sender))
                exec("INSERT INTO guild_penalties VALUES ('$source', 'GUILD_MUTE', 60000, '${System.currentTimeMillis()}')")
                assertNull(inbound.admit(c, channel, sender))
                exec("DELETE FROM guild_penalties")
                inbound.disable(c, stamp)
                assertNull(inbound.admit(c, channel, sender))
                assertTrue(inbound.enable(c, stamp, channel))
                assertTrue(inbound.admit(c, channel, sender)?.generation != admitted.generation)
                save(source, owner, stream, sourceUrl)
                assertNull(inbound.admit(c, channel, sender))
                assertTrue(!inbound.enable(c, stamp, channel))
            }
        }
    }

    @Test
    fun privateStreamsRequireDistinctChannelsAndCurrentRanks() {
        fixture { _, _, _ ->
            val stream = GuildWebhookStream.GUILD_CHAT
            val channel = "123456789012345678"
            save(source, owner, stream, sourceUrl)
            save(ally, allyOwner, stream, allyUrl)
            save(source, owner, GuildWebhookStream.ADMIN_CHAT, allyUrl)
            connect().use { c ->
                val inbound = GuildInboxSQL(routes, GuildBotAccess.parse("all"))
                val stamp = assertNotNull(routes.findStamp(c, source, stream))
                val admin = assertNotNull(routes.findStamp(c, source, GuildWebhookStream.ADMIN_CHAT))
                val mod = GuildWebhookStream.MODERATOR_CHAT
                save(source, owner, mod, sourceUrl)
                val moderatorRoute = assertNotNull(routes.findStamp(c, source, mod))
                val privateAdmin = "323456789012345678"
                val privateMod = "423456789012345678"
                assertTrue(inbound.enable(c, admin, privateAdmin))
                assertTrue(!inbound.enable(c, stamp, privateAdmin))
                assertTrue(inbound.enable(c, moderatorRoute, privateMod))
                assertNull(inbound.admit(c, privateAdmin, sender))
                assertEquals(mod, assertNotNull(inbound.admit(c, privateMod, sender)).route.scope.stream)
                exec("UPDATE ranks SET permissions = 'GUILD_ADMIN_CHAT' WHERE priority = 1")
                assertNull(inbound.admit(c, privateMod, sender))
                assertEquals(GuildWebhookStream.ADMIN_CHAT, assertNotNull(inbound.admit(c, privateAdmin, sender)).route.scope.stream)
                assertTrue(inbound.enable(c, stamp, channel))
                assertTrue(!inbound.enable(c, admin, channel))
                assertTrue(!inbound.enable(c, assertNotNull(routes.findStamp(c, ally, stream)), channel))
                save(source, owner, GuildWebhookStream.ADMIN_CHAT, allyUrl)
                assertNull(inbound.admit(c, privateAdmin, sender))
                assertEquals(privateMod, inbound.status(c, moderatorRoute))
                inbound.disable(c, moderatorRoute)
                assertNull(inbound.status(c, moderatorRoute))
                assertNotNull(inbound.admit(c, channel, sender))
                assertNull(inbound.admit(c, channel, allyOwner))
                c.committingTransaction { GuildDiscordBindings.clear(c, source) }
                assertNull(inbound.admit(c, channel, sender))
                assertTrue(inbound.channels(c).isEmpty())
            }
        }
    }

    @Test
    fun failedInboxReplacementPreservesExistingChannelAndGeneration() {
        fixture { _, _, _ ->
            val stream = GuildWebhookStream.GUILD_CHAT
            save(source, owner, stream, sourceUrl)
            connect().use { c ->
                val inbox = GuildInboxSQL(routes, GuildBotAccess.parse("all"))
                val stamp = assertNotNull(routes.findStamp(c, source, stream))
                val old = "123456789012345678"
                assertTrue(inbox.enable(c, stamp, old))
                val before = assertNotNull(inbox.admit(c, old, sender))
                exec("CREATE TRIGGER fail_insert BEFORE INSERT ON guild_discord_inbox BEGIN SELECT RAISE(ABORT, 'fault'); END")
                kotlin.test.assertFailsWith<java.sql.SQLException> { inbox.enable(c, stamp, "223456789012345678") }
                assertEquals(before, inbox.admit(c, old, sender))
                assertTrue(c.autoCommit)
            }
        }
    }

    @Test
    fun activityWhilePolicyIsOffCannotBeSentAfterReactivation() {
        fixture { relay, calls, pool ->
            save(source, owner, GuildWebhookStream.ACTIVITY, sourceUrl)
            val allowed = java.util.concurrent.atomic.AtomicBoolean(true)
            val lookup = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
            GuildWebhookIngress(relay, lookup, allowed::get).use { ingress ->
                ingress.primeActivityRoutes()
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                val hold = CountDownLatch(1)
                lookup.execute { hold.await(5, TimeUnit.SECONDS) }
                try {
                    allowed.set(false)
                    ingress.committedActivity(source, "disabled activity")
                    allowed.set(true)
                } finally {
                    hold.countDown()
                }
                ingress.committedActivity(source, "allowed activity")
                lookup.submit {}.get(5, TimeUnit.SECONDS)
                pool.submit {}.get(5, TimeUnit.SECONDS)
                assertEquals(1, calls.size)
                assertTrue("allowed activity" in calls.single())
            }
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
        connect().use { GuildDiscordBindings.create(it) }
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
