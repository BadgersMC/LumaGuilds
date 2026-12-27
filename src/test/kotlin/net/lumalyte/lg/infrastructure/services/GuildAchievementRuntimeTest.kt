package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.values.SystemAward
import io.mockk.*
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import org.bukkit.NamespacedKey
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.util.UUID
import kotlin.test.*

internal class GuildAchievementRuntimeTest : net.lumalyte.lg.infrastructure.persistence.guilds.RewardSqlTestFixture() {
    private fun sqlOutbox() = net.lumalyte.lg.infrastructure.persistence.guilds.GuildXpOutboxSQL(openStorage())
    @AfterEach fun cleanup() { unmockkAll(); MockBukkit.unmock() }

    @Test fun `initial projection waits until after the vanilla join reset`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val player = spyk(server.addPlayer())
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        val guild = UUID.randomUUID()
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        every { members.getByGuild(guild) } returns emptySet()
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns null
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(guild, player.uniqueId) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        val runtime = GuildAchievementRuntime(plugin, members, progression, stalls, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        runtime.initializeAfterJoin(player)
        assertTrue(runtime.read(player)!!.progress.isEmpty())
        server.scheduler.performTicks(19L)
        assertTrue(runtime.read(player)!!.progress.isEmpty())
        server.scheduler.performTicks(2L)
        assertEquals(1, runtime.read(player)!!.progress["guilds_root"])
        verify(exactly = 0) { player.giveExp(any<Int>()) }
    }

    @Test fun `existing owned stall qualifies once but unavailable unowned and stale results do not`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val player = spyk(server.addPlayer())
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        mockkStatic(org.bukkit.Bukkit::class)
        every { org.bukkit.Bukkit.getPlayer(player.uniqueId) } returns player
        val guild = UUID.randomUUID()
        var memberships = setOf(guild)
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } answers { memberships }
        every { members.getByGuild(guild) } returns setOf(net.lumalyte.lg.domain.entities.Member(
            player.uniqueId, guild, UUID.randomUUID(), java.time.Instant.EPOCH))
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        var next = java.util.concurrent.CompletableFuture<net.lumalyte.lg.application.services.StallReadResult>()
        every { stalls.read(guild, player.uniqueId) } answers { next }
        val runtime = GuildAchievementRuntime(plugin, members, mockk(), stalls, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        fun result(state: String) = net.lumalyte.lg.application.services.StallReadResult.Available(listOf(
            net.lumalyte.lg.application.services.GuildStallInfo("stall", "region", "world", state, 1, 60, null, null, null, emptyList())))
        fun complete(value: net.lumalyte.lg.application.services.StallReadResult) {
            runtime.refreshStallOwnership(player, guild)
            next.complete(value)
            server.scheduler.performOneTick()
            next = java.util.concurrent.CompletableFuture()
        }
        complete(net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        complete(result("UNOWNED"))
        assertNull(runtime.read(player)!!.progress["prime_real_estate"])
        runtime.refreshStallOwnership(player, guild)
        memberships = emptySet()
        next.complete(result("OWNED"))
        server.scheduler.performOneTick()
        assertNull(runtime.read(player)!!.progress["prime_real_estate"])
        memberships = setOf(guild)
        next = java.util.concurrent.CompletableFuture()
        complete(result("GRACE"))
        complete(result("OWNED"))
        assertEquals(1, runtime.read(player)!!.progress["prime_real_estate"])
        assertTrue("prime_real_estate" in runtime.read(player)!!.rewarded)
        verify(exactly = 0) { player.giveExp(any<Int>()) }
    }

    @Test fun `completion and track survive a new runtime without paying again`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers {
            javaClass.classLoader.getResourceAsStream("guild-achievements.json")
        }
        val player = spyk(server.addPlayer())
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        var paid = 0
        every { player.giveExp(any<Int>()) } answers { paid += firstArg<Int>() }
        val guild = UUID.randomUUID()
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        val progress = mockk<ProgressionRepository>()
        val first = GuildAchievementRuntime(plugin, members, progress, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        first.signal(player, "GUILD_WAR_WON", receipt = "war-123")
        assertEquals(300, paid)
        assertTrue(first.track(player, "to_the_victor"))
        val reopened = GuildAchievementRuntime(plugin, members, progress, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        assertEquals("to_the_victor", reopened.read(player)!!.tracked)
        reopened.signal(player, "GUILD_WAR_WON", receipt = "war-123")
        reopened.signal(player, "GUILD_WAR_WON", receipt = "war-456")
        assertEquals(300, paid)
        assertEquals(reopened.engine.definitions.size, reopened.engine.definitions.map { it.x to it.y }.distinct().size,
            "Vanilla advancement frames must not overlap")
    }

    @Test fun `malformed saved data is preserved and awards fail closed`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val player = spyk(server.addPlayer())
        every { player.isOnline } returns true
        val key = NamespacedKey(plugin, "guild_achievements_v1")
        player.persistentDataContainer.set(key, PersistentDataType.STRING, "invalid retained data")
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(UUID.randomUUID())
        val subject = GuildAchievementRuntime(plugin, members, mockk(), outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        subject.signal(player, "GUILD_WAR_WON")
        assertNull(subject.read(player))
        assertEquals("invalid retained data", player.persistentDataContainer.get(key, PersistentDataType.STRING))
        verify(exactly = 0) { player.giveExp(any<Int>()) }
    }

    @Test fun `joining checks member count and guild age`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val player = spyk(server.addPlayer())
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        val guild = UUID.randomUUID()
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        every { members.getByGuild(guild) } returns (1..26).map {
            net.lumalyte.lg.domain.entities.Member(UUID.randomUUID(), guild, UUID.randomUUID(), java.time.Instant.EPOCH)
        }.toSet()
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns null
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(guild, player.uniqueId) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        val now = java.time.Instant.parse("2026-11-13T00:00:00Z")
        val runtime = GuildAchievementRuntime(plugin, members, progression, stalls,
            createdAt = { if (it == guild) now.minus(java.time.Duration.ofDays(200)).plusSeconds(60) else null }, clock = { now }, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        runtime.initialize(player)
        val record = runtime.read(player)!!
        val byGoal = { req: String -> runtime.engine.definitions.filter { it.requirement == req }.associate { it.goal to it.id } }
        val count = byGoal("GUILD_MEMBER_COUNT")
        assertTrue(count.getValue(10) in record.rewarded && count.getValue(25) in record.rewarded)
        assertFalse(count.getValue(50) in record.rewarded)
        assertEquals(26, record.progress[count.getValue(50)])
        val age = byGoal("GUILD_AGE_DAYS")
        assertTrue(age.getValue(30) in record.rewarded && age.getValue(180) in record.rewarded)
        assertEquals(199, record.progress[age.getValue(365)])
    }

    @Test fun `combined playtime uses stored values for offline members and never reads their stats`() {
        val server = MockBukkit.mock()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        // Bukkit.getPlayer returns the server's own player, so the statistic is set before spying.
        val player = spyk(server.addPlayer().apply { setStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE, 72_000 * 400) })
        every { player.isOnline } returns true
        every { player.saveData() } just Runs
        val guild = UUID.randomUUID()
        val offline = UUID.randomUUID()
        val leaver = UUID.randomUUID()
        val roster = mutableSetOf(player.uniqueId, offline, leaver)
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        every { members.getByGuild(guild) } answers { roster.map {
            net.lumalyte.lg.domain.entities.Member(it, guild, UUID.randomUUID(), java.time.Instant.EPOCH)
        }.toSet() }
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns null
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(any(), any()) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        val store = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory(
            mutableMapOf(offline to 72_000L * 700, leaver to 72_000L * 5_000))
        mockkStatic(org.bukkit.Bukkit::class)
        val runtime = GuildAchievementRuntime(plugin, members, progression, stalls, outbox = sqlOutbox(), playtimeStore = store)
        val goal = runtime.engine.definitions.first { it.requirement == "GUILD_COMBINED_PLAYTIME" && it.goal == 10_000 }
        runtime.initialize(player)
        assertEquals(6_100, runtime.read(player)!!.progress[goal.id])
        // Progress keeps its best value; the guild's total itself follows the roster.
        roster -= leaver
        assertEquals(1_100, GuildAchievementRuntime.playHours(runtime.playtime.memberTicks(guild)!!))
        verify(exactly = 0) { org.bukkit.Bukkit.getOfflinePlayer(any<UUID>()) }
        assertEquals(72_000L * 400, store.loadAll()[player.uniqueId])
    }

    @Test fun `combined play hours have no 1000 hour ceiling`() {
        assertEquals(100_001, GuildAchievementRuntime.playHours(listOf(100_001L * 72_000L)))
        assertEquals(Int.MAX_VALUE, GuildAchievementRuntime.playHours(listOf(Long.MAX_VALUE / 2, Long.MAX_VALUE / 2)))
    }

    class Winner(val id: UUID, val mode: String = "GUILD")
    data class Snapshot(val eventId: UUID, val winner: Winner?, val privateTest: Boolean = false, val arenaId: String = "koth2")
    class CaptureEvent(val snapshot: Snapshot, val lifecycle: String = "COMPLETED") : org.bukkit.event.Event() {
        override fun getHandlers() = org.bukkit.event.HandlerList()
    }

    @Test fun `public guild victories pay once per round with durable retries even without members online`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val paid = mutableListOf<Paid>()
        var accept = false
        val queue = sqlOutbox()
        val runtime = xpRuntime(server, guild, emptyList(), null, paid, { accept }, queue)
        val plugin = MockBukkit.createMockPlugin("TestKothCompanion")
        val hook = GuildAchievementCompanions(plugin, runtime)
        val callback = hook.javaClass.getDeclaredMethod("completedKoth", org.bukkit.event.Event::class.java)
        callback.isAccessible = true
        val first = Snapshot(UUID.randomUUID(), Winner(guild))
        callback.invoke(hook, CaptureEvent(first, "CANCELLED"))
        callback.invoke(hook, CaptureEvent(first.copy(privateTest = true)))
        callback.invoke(hook, CaptureEvent(first.copy(winner = null)))
        callback.invoke(hook, CaptureEvent(first.copy(winner = Winner(guild, "SOLO"))))
        assertTrue(paid.isEmpty())
        callback.invoke(hook, CaptureEvent(first))
        assertEquals(1, queue.page("", 8).size)
        accept = true
        xpRuntime(server, guild, emptyList(), null, paid, pending = queue).retryGuildXp()
        assertEquals(paid.first(), paid.last())
        assertTrue(queue.page("", 8).isEmpty())
        callback.invoke(hook, CaptureEvent(first))
        repeat(3) { callback.invoke(hook, CaptureEvent(first.copy(eventId = UUID.randomUUID()))) }
        assertEquals(5, paid.size)
        assertEquals(4, paid.map { it.tx }.distinct().size)
        assertTrue(paid.all { it.guild == guild && it.amount == 50_000 })
        val key = "koth.guild-win-xp"
        for (invalid in listOf(0, -1, 1_000_001, "invalid", 2.5)) {
            plugin.config.set(key, invalid)
            callback.invoke(hook, CaptureEvent(first.copy(eventId = UUID.randomUUID())))
        }
        assertEquals(5, paid.size)
        plugin.config.set(key, 12345)
        callback.invoke(hook, CaptureEvent(first.copy(eventId = UUID.randomUUID())))
        assertEquals(12345, paid.single { it.amount != 50_000 }.amount)
    }

    @Test fun ledgerFailureSurvivesDatabaseReopen() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val attempts = mutableListOf<Paid>()
        val runtime = xpRuntime(server, guild, listOf(player), null, attempts, accept = { false })
        runtime.signal(player, "GUILD_WAR_WON", receipt = "war-pending")
        val paid = attempts.single()
        val stored = openStorage().connection.connection.use { c ->
            if (!c.metaData.getTables(null, null, "guild_advancement_xp_pending", null).use { it.next() }) return@use null
            c.prepareStatement("SELECT amount FROM guild_advancement_xp_pending WHERE id=? AND guild_id=?").use { q ->
                q.setString(1, paid.tx.toString())
                q.setString(2, guild.toString())
                q.executeQuery().use { if (it.next()) it.getInt(1) else null }
            }
        }
        assertEquals(paid.amount, stored)
    }

    private data class Paid(val guild: UUID, val amount: Int, val tx: UUID)

    private fun xpRuntime(server: org.mockbukkit.mockbukkit.ServerMock, guild: UUID, players: List<org.bukkit.entity.Player>,
                          level: Int?, paid: MutableList<Paid>, accept: () -> Boolean = { true },
                          pending: net.lumalyte.lg.domain.achievements.GuildXpOutbox = sqlOutbox(),
                          award: ((UUID) -> SystemAward)? = null,
                          eligibility: (org.bukkit.entity.Player, UUID) -> net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision =
                              { _, _ -> net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.ELIGIBLE }): GuildAchievementRuntime {
        val plugin = spyk(server.pluginManager.getPlugin("LumaGuilds") as? org.bukkit.plugin.java.JavaPlugin
            ?: MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val members = mockk<MemberRepository>()
        every { members.getAll() } returns emptySet()
        players.forEach { every { members.getGuildsByPlayer(it.uniqueId) } returns setOf(guild) }
        every { members.getByGuild(guild) } returns emptySet()
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns level?.let {
            mockk<net.lumalyte.lg.domain.entities.GuildProgression> { every { currentLevel } returns it }
        }
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(any(), any()) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        return GuildAchievementRuntime(plugin, members, progression, stalls,
            guildXp = { g, amount, tx -> paid += Paid(g, amount, tx); award?.invoke(tx) ?: outcome(accept()) }, outbox = pending, playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory(),
            xpEligibility = eligibility)
    }

    private fun outcome(accepted: Boolean): SystemAward = SystemAward.FAILED.takeUnless { accepted } ?: SystemAward.PAID_NOW

    private fun onlinePlayer(server: org.mockbukkit.mockbukkit.ServerMock) = spyk(server.addPlayer()).also {
        every { it.isOnline } returns true
        every { it.saveData() } just Runs
    }

    @Test fun `a completed advancement pays its guild XP with one payout ID per guild`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val a = onlinePlayer(server); val b = onlinePlayer(server)
        val paid = mutableListOf<Paid>()
        val runtime = xpRuntime(server, guild, listOf(a, b), null, paid)
        runtime.signal(a, "GUILD_WAR_WON", receipt = "war-1")
        runtime.signal(b, "GUILD_WAR_WON", receipt = "war-1")
        val victor = runtime.engine.definitions.first { it.id == "to_the_victor" }
        val tx = GuildAchievementRuntime.payoutId(guild, "to_the_victor")
        // The second member's completion is skipped in memory; across restarts the XP ledger rejects the same ID.
        assertEquals(listOf(Paid(guild, victor.guildXp, tx)), paid)
        assertEquals(tx, GuildAchievementRuntime.payoutId(guild, "to_the_victor"))
        assertNotEquals(GuildAchievementRuntime.payoutId(UUID.randomUUID(), "to_the_victor"), tx)
        verify(exactly = 0) { a.giveExp(0) }
    }

    @Test fun `REQ-302 an alt on a shared connection earns no guild XP and the next member still can`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val alt = onlinePlayer(server); val other = onlinePlayer(server)
        val messages = mutableListOf<String>()
        every { alt.sendMessage(any<net.kyori.adventure.text.Component>()) } answers {
            messages += net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(firstArg())
        }
        val paid = mutableListOf<Paid>()
        val runtime = xpRuntime(server, guild, listOf(alt, other), null, paid) { player, _ ->
            if (player.uniqueId == alt.uniqueId) net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.SHARED
            else net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.ELIGIBLE
        }
        runtime.signal(alt, "GUILD_WAR_WON", receipt = "war-1")
        runtime.retryGuildXp()
        assertEquals(emptyList<Paid>(), paid)
        assertTrue(messages.any { "same connection" in it }, messages.toString())
        assertFalse(messages.any { "guild XP" in it && it.startsWith("+") })

        runtime.signal(other, "GUILD_WAR_WON", receipt = "war-1")
        val victor = runtime.engine.definitions.first { it.id == "to_the_victor" }
        assertEquals(listOf(Paid(guild, victor.guildXp, GuildAchievementRuntime.payoutId(guild, "to_the_victor"))), paid)
    }

    @Test fun `REQ-302 an unreadable connection still pays`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val paid = mutableListOf<Paid>()
        val runtime = xpRuntime(server, guild, listOf(player), null, paid) { _, _ ->
            net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.UNKNOWN
        }
        runtime.signal(player, "GUILD_WAR_WON", receipt = "war-1")
        assertEquals(1, paid.size)
    }

    @Test fun `guilds already at a level are paid once even when members had already completed it`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val paid = mutableListOf<Paid>()
        val runtime = xpRuntime(server, guild, listOf(player), 30, paid)
        // An older record that completed level 10 before guild XP rewards existed.
        player.persistentDataContainer.set(NamespacedKey("lumaguilds", "guild_achievements_v1"), PersistentDataType.STRING,
            """{"schema":1,"progress":{"expanding_the_empire":1},"rewarded":["expanding_the_empire"],"receipts":[],"tracked":null}""")
        runtime.initialize(player)
        runtime.initialize(player)
        val ids = paid.map { it.tx }
        assertTrue(GuildAchievementRuntime.payoutId(guild, "expanding_the_empire") in ids)
        assertTrue(GuildAchievementRuntime.payoutId(guild, "rising_banner") in ids)
        assertFalse(GuildAchievementRuntime.payoutId(guild, "seasoned_house") in ids)
        assertEquals(ids.size, ids.distinct().size, "Each guild-wide payout is attempted once per runtime")
    }

    @Test fun `a refused payout is retried later`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val paid = mutableListOf<Paid>()
        var accept = false
        val runtime = xpRuntime(server, guild, listOf(player), 10, paid, accept = { accept })
        val tx = GuildAchievementRuntime.payoutId(guild, "expanding_the_empire")
        runtime.initialize(player)
        val refused = paid.count { it.tx == tx }
        assertTrue(refused >= 1)
        accept = true
        runtime.initialize(player)
        assertEquals(refused + 1, paid.count { it.tx == tx })
        runtime.initialize(player)
        assertEquals(refused + 1, paid.count { it.tx == tx }, "A confirmed payout is not attempted again")
    }

    @Test fun `only the guild's first completion is announced to the server`() {
        assertTrue(GuildAchievementRuntime.broadcasts(SystemAward.PAID_NOW, joining = true))
        assertTrue(GuildAchievementRuntime.broadcasts(SystemAward.PAID_NOW, joining = false))
        assertFalse(GuildAchievementRuntime.broadcasts(SystemAward.ALREADY_PAID, joining = false))
        assertFalse(GuildAchievementRuntime.broadcasts(SystemAward.ALREADY_PAID, joining = true))
        // No reward to tell first from later: quiet on join, announced during play.
        assertFalse(GuildAchievementRuntime.broadcasts(null, joining = true))
        assertTrue(GuildAchievementRuntime.broadcasts(null, joining = false))
        // An unconfirmed payout must never announce guild XP.
        assertFalse(GuildAchievementRuntime.broadcasts(SystemAward.FAILED, joining = false))
        assertFalse(GuildAchievementRuntime.broadcasts(SystemAward.FAILED, joining = true))
    }

    @Test fun `failed war completion stays private and recovers from shared SQL after restart without replaying personal XP`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val attempts = mutableListOf<Paid>()
        val messages = mutableListOf<String>()
        every { player.sendMessage(any<net.kyori.adventure.text.Component>()) } answers {
            messages += net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(firstArg())
        }
        val first = xpRuntime(server, guild, listOf(player), null, attempts, accept = { false })
        first.signal(player, "GUILD_WAR_WON", receipt = "war-first")
        first.signal(player, "GUILD_WAR_WON", receipt = "war-first")
        val intent = sqlOutbox().page("", 8).single()
        assertEquals(GuildAchievementRuntime.payoutId(guild, "to_the_victor"), intent.id)
        assertTrue("to_the_victor" in first.read(player)!!.rewarded)
        assertTrue(messages.any { "guild XP pending" in it })
        assertFalse(messages.any { "earned this earlier" in it || it.startsWith("+") && "guild XP" in it })
        assertEquals(1, attempts.size)
        val reopened = xpRuntime(server, guild, emptyList(), null, attempts)
        // Exercise real timer registration and tick it with no connected guild members.
        mockkStatic(org.bukkit.Bukkit::class)
        every { org.bukkit.Bukkit.getOnlinePlayers() } returns emptyList()
        reopened.start()
        server.scheduler.performTicks(101)
        reopened.retryGuildXp()
        assertEquals(listOf(intent.id, intent.id), attempts.map { it.tx })
        assertTrue(sqlOutbox().page("", 8).isEmpty())
        verify(exactly = 1) { player.giveExp(300) }
    }

    @Test fun `lost ledger acknowledgement and retained legacy history cannot pay twice`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val attempts = mutableListOf<Paid>()
        val storage = openStorage()
        storage.connection.executeUpdate("CREATE TABLE guilds (id VARCHAR(36) PRIMARY KEY, level INT NOT NULL DEFAULT 1)")
        storage.connection.executeUpdate("INSERT INTO guilds (id) VALUES (?)", guild.toString())
        storage.connection.executeUpdate("CREATE TABLE guild_vault_capacity_unlocks (guild_id VARCHAR(36) PRIMARY KEY, capacity_slots INT NOT NULL)")
        val ledger = net.lumalyte.lg.infrastructure.persistence.guilds.ExperienceAwardRepositorySQL(storage,
            net.lumalyte.lg.domain.values.ProgressionCurve(500.0, 1.15, 150, 100))
        val source = net.lumalyte.lg.domain.values.ExperienceSource.GUILD_ADVANCEMENT
        val policy = net.lumalyte.lg.domain.values.ExperiencePolicy(source, source.defaultPool, 1, 0,
            net.lumalyte.lg.domain.values.CapPeriod.UNLIMITED, true)
        fun applyToLedger(id: UUID): net.lumalyte.lg.domain.entities.ExperienceAwardResult {
            val paid = attempts.last()
            return ledger.awardAtomically(net.lumalyte.lg.domain.entities.ExperienceAwardRequest(
                paid.guild, null, source, paid.amount, java.time.Instant.now(), transactionId = id), policy, paid.amount, null)
        }
        val first = xpRuntime(server, guild, listOf(player), null, attempts, award = { id ->
            check(applyToLedger(id) is net.lumalyte.lg.domain.entities.ExperienceAwardResult.Awarded)
            error("acknowledgement lost after commit")
        })
        first.signal(player, "GUILD_WAR_WON", receipt = "first-war")
        val expected = GuildAchievementRuntime.payoutId(guild, "to_the_victor")
        val reopened = xpRuntime(server, guild, listOf(player), null, attempts, award = { id ->
            check(applyToLedger(id) == net.lumalyte.lg.domain.entities.ExperienceAwardResult.Duplicate)
            SystemAward.ALREADY_PAID
        })
        reopened.retryGuildXp()
        val legacy = onlinePlayer(server)
        legacy.persistentDataContainer.set(NamespacedKey("lumaguilds", "guild_achievements_v1"), PersistentDataType.STRING,
            """{"schema":1,"progress":{"to_the_victor":1},"rewarded":["to_the_victor"],"receipts":[]}""")
        val other = UUID.randomUUID()
        val later = xpRuntime(server, other, listOf(legacy), null, attempts)
        later.initialize(legacy)
        later.signal(legacy, "GUILD_WAR_WON", receipt = "next-war")
        later.retryGuildXp()
        assertEquals(2500, storage.connection.getFirstRow("SELECT total_experience FROM guild_progression WHERE guild_id = ?",
            guild.toString())!!.getInt("total_experience"))
        assertEquals(1, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM experience_transactions")!!.getInt("n"))
        assertEquals(listOf(expected, expected), attempts.map { it.tx })
        assertTrue(sqlOutbox().page("", 8).isEmpty())
    }

    @Test fun `outbox outage saves exact decision with personal XP and later admission does not guess current guild`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val attempts = mutableListOf<Paid>()
        val down = mockk<net.lumalyte.lg.domain.achievements.GuildXpOutbox>()
        every { down.stage(any()) } throws IllegalStateException("unavailable")
        val first = xpRuntime(server, guild, listOf(player), null, attempts, pending = down)
        first.signal(player, "GUILD_WAR_WON", receipt = "war-1")
        assertEquals(guild, first.read(player)!!.pendingGuildXp.single().guild)
        verify(exactly = 1) { player.giveExp(300) }
        val laterGuild = UUID.randomUUID()
        val reopened = xpRuntime(server, laterGuild, listOf(player), null, attempts)
        mockkStatic(org.bukkit.Bukkit::class)
        every { org.bukkit.Bukkit.getPlayer(player.uniqueId) } returns player
        reopened.initialize(player)
        reopened.retryGuildXp()
        assertTrue(reopened.read(player)!!.pendingGuildXp.isEmpty())
        assertEquals(listOf(GuildAchievementRuntime.payoutId(guild, "to_the_victor")), attempts.map { it.tx })
        verify(exactly = 1) { player.giveExp(300) }
    }

    @Test fun `retry pass is bounded and an unresolved early page does not starve later guilds`() {
        val server = MockBukkit.mock()
        val outbox = sqlOutbox()
        repeat(10) { outbox.stage(net.lumalyte.lg.domain.achievements.GuildXpIntent(UUID.randomUUID(), "to_the_victor", 25)) }
        val expected = outbox.page("", 10)
        val attempts = mutableListOf<Paid>()
        val runtime = xpRuntime(server, UUID.randomUUID(), emptyList(), null, attempts, accept = { false })
        runtime.retryGuildXp()
        assertEquals(expected.take(8).map { it.id }, attempts.map { it.tx })
        runtime.retryGuildXp()
        assertEquals(expected.map { it.id }, attempts.map { it.tx })
        runtime.retryGuildXp()
        assertEquals(18, attempts.size)
    }

    @Test fun `a member catching up on join is told privately that the guild earned it earlier`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        every { members.getByGuild(guild) } returns emptySet()
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns
            mockk<net.lumalyte.lg.domain.entities.GuildProgression> { every { currentLevel } returns 10 }
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(any(), any()) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        val runtime = GuildAchievementRuntime(plugin, members, progression, stalls,
            guildXp = { _, _, _ -> SystemAward.ALREADY_PAID }, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        runtime.initialize(player)
        val said = generateSequence { (player as org.mockbukkit.mockbukkit.entity.PlayerMock).nextComponentMessage() }
            .map { net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it) }.toList()
        assertTrue(said.any { "Expanding the Empire" in it && "earlier" in it }, said.toString())
    }

    @Test fun `old milestones a guild already qualifies for stay private for a newly joining member`() {
        val server = MockBukkit.mock()
        val guild = UUID.randomUUID()
        val player = onlinePlayer(server)
        val ledger = mutableSetOf<UUID>()
        val plugin = spyk(MockBukkit.createMockPlugin("LumaGuilds"))
        every { plugin.getResource("guild-achievements.json") } answers { javaClass.classLoader.getResourceAsStream("guild-achievements.json") }
        val members = mockk<MemberRepository>()
        every { members.getGuildsByPlayer(player.uniqueId) } returns setOf(guild)
        every { members.getByGuild(guild) } returns emptySet()
        val progression = mockk<ProgressionRepository>()
        every { progression.getGuildProgression(guild) } returns
            mockk<net.lumalyte.lg.domain.entities.GuildProgression> { every { currentLevel } returns 10 }
        val stalls = mockk<net.lumalyte.lg.application.services.GuildStallReadService>()
        every { stalls.read(any(), any()) } returns java.util.concurrent.CompletableFuture.completedFuture(
            net.lumalyte.lg.application.services.StallReadResult.Unavailable)
        // A real-ledger fake: the first attempt for an ID pays, later attempts are duplicates.
        val runtime = GuildAchievementRuntime(plugin, members, progression, stalls,
            guildXp = { _, _, id -> if (ledger.add(id)) SystemAward.PAID_NOW else SystemAward.ALREADY_PAID }, outbox = sqlOutbox(), playtimeStore = net.lumalyte.lg.domain.values.MemberPlaytimeStore.InMemory())
        runtime.initialize(player)
        val said = generateSequence { (player as org.mockbukkit.mockbukkit.entity.PlayerMock).nextComponentMessage() }
            .map { net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it) }.toList()
        assertTrue(said.any { "Expanding the Empire" in it && "earlier" in it }, said.toString())
        assertTrue(GuildAchievementRuntime.payoutId(guild, "expanding_the_empire") in ledger)
    }
}
